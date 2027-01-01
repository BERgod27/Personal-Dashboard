"""Trains a LoRA for Gemma 4 E2B on data.json, for the notebook (one NVIDIA card, 15 GB is enough).

  python train.py --out <folder>          trains, or goes on where it stopped, and then does the test

The folder gets lora.safetensors, which merge.py puts into the model, and result.json with the answers to the test.
"""
import argparse
import json
import math
import pathlib
import random
import time

import torch
from huggingface_hub import hf_hub_download
from peft import LoraConfig, get_peft_model, get_peft_model_state_dict, set_peft_model_state_dict
from safetensors.torch import save_file
from transformers import AutoTokenizer, Gemma4ForConditionalGeneration

import phone
import score

# Where the structure and the tokenizer come from. The weights are those of the file that the app pins in LocalModel.kt.
MODEL, REVISION = 'google/gemma-4-E2B-it-qat-q4_0-unquantized', 'main'
PHONE = ('litert-community/gemma-4-E2B-it-litert-lm', 'gemma-4-E2B-it.litertlm', 'c6a1202a829ddd234650c1adaebfa7215c935c8b')
HERE = pathlib.Path(__file__).parent
TARGETS = r'.*language_model\.layers\.\d+\.(self_attn\.(q|k|v|o)_proj|mlp\.(gate|up|down)_proj)'


def load(path, device):
    model = Gemma4ForConditionalGeneration.from_pretrained(path, revision=None if pathlib.Path(path).is_dir() else REVISION, dtype=torch.bfloat16, device_map=device, attn_implementation={'text_config': 'sdpa'})
    # Only text here: what sees and hears would take up memory.
    for part in ('vision_tower', 'embed_vision', 'audio_tower', 'embed_audio'):
        if hasattr(model.model, part): setattr(model.model, part, None)
    model.requires_grad_(False)
    return model


class Half:
    """A T4 is only fast with 16-bit floats that end at 65504, and sums inside Gemma go over that: those stay in 32 bits."""
    def __init__(self, model, device):
        self.device = device.split(':')[0]
        self.small = self.device == 'cuda' and not torch.cuda.is_bf16_supported(including_emulation=False)
        self.dtype = torch.float16 if self.small else torch.bfloat16
        model.get_input_embeddings().register_forward_hook(lambda _, __, out: out.float())
    def __call__(self): return torch.autocast(self.device, self.dtype)


def main():
    a = argparse.ArgumentParser()
    a.add_argument('--out', type=pathlib.Path, required=True)
    a.add_argument('--model', default=MODEL)
    a.add_argument('--phone', help="the app's model file, when it is here already")
    a.add_argument('--epochs', type=float, default=2)
    a.add_argument('--rank', type=int, default=8)
    a.add_argument('--rate', type=float, default=1e-4)
    a.add_argument('--together', type=int, default=8, help='examples for each step')
    a.add_argument('--limit', type=int, help='only so many examples and tests, to try it out')
    a = a.parse_args()
    a.out.mkdir(parents=True, exist_ok=True)
    device = 'cuda' if torch.cuda.is_available() else 'cpu'
    data = json.loads((HERE / 'data.json').read_text())
    tokenizer = AutoTokenizer.from_pretrained(a.model)
    def tokens(text): return tokenizer(text, add_special_tokens=False)['input_ids']
    def prompt(x): return [tokenizer.bos_token_id] + tokens(data['before'][x['step']] + x['text'] + data['after'])

    began = time.time()
    model = load(a.model, device)
    phone.put_in(model, a.phone or hf_hub_download(PHONE[0], PHONE[1], revision=PHONE[2]))
    half = Half(model, device)
    model = get_peft_model(model, LoraConfig(r=a.rank, lora_alpha=2 * a.rank, lora_dropout=0.05, target_modules=TARGETS), autocast_adapter_dtype=True)
    lora = [p for p in model.parameters() if p.requires_grad]
    for p in lora: p.data = p.data.float()
    print(f'The model is there ({time.time() - began:.0f} s). {len(lora) // 2} layers, {sum(p.numel() for p in lora) / 1e6:.1f} million numbers to train, on {torch.cuda.get_device_name() if device == "cuda" else "a processor"}.', flush=True)

    train, tests = data['train'], data['test']
    if a.limit: train, tests = random.Random(1).sample(train, a.limit), random.Random(1).sample(tests, a.limit)
    examples = [(prompt(x), tokens(x['answer'])) for x in train]
    order = []
    for n in range(math.ceil(a.epochs)): order += random.Random(n).sample(range(len(examples)), len(examples))
    order = order[:int(len(examples) * a.epochs)]
    steps = [order[i:i + a.together] for i in range(0, len(order), a.together)]

    optimizer = torch.optim.AdamW(lora, lr=a.rate, weight_decay=0.01)
    warm = max(1, len(steps) // 20)
    schedule = torch.optim.lr_scheduler.LambdaLR(optimizer, lambda n: min(1, (n + 1) / warm) * (0.1 + 0.45 * (1 + math.cos(math.pi * min(1, n / len(steps))))))
    scaler = torch.amp.GradScaler(half.device, enabled=half.small)
    first, kept = 0, a.out / 'unfinished.pt'
    if kept.exists():
        was = torch.load(kept, map_location='cpu', weights_only=True)
        set_peft_model_state_dict(model, was['lora'])
        optimizer.load_state_dict(was['optimizer'])
        schedule.load_state_dict(was['schedule'])
        scaler.load_state_dict(was['scaler'])
        first = was['step']
        print(f'Going on from step {first} of {len(steps)}.')

    def keep(step):
        new = kept.with_suffix('.new')
        torch.save({'lora': get_peft_model_state_dict(model), 'optimizer': optimizer.state_dict(), 'schedule': schedule.state_dict(), 'scaler': scaler.state_dict(), 'step': step}, new)
        new.replace(kept)

    model.gradient_checkpointing_enable(gradient_checkpointing_kwargs={'use_reentrant': False})
    model.train()
    began, lately = time.time(), []
    for n in range(first, len(steps)):
        total = sum(len(examples[i][1]) for i in steps[n])
        loss_here = 0.0
        for i in steps[n]:
            before, answer = examples[i]
            ids = torch.tensor([before + answer], device=device)
            # Only the answer counts, and only its places need the 262 144 scores.
            places = torch.arange(len(before) - 1, ids.shape[1] - 1, device=device)
            with half():
                logits = model(input_ids=ids, use_cache=False, logits_to_keep=places).logits[0]
            loss = torch.nn.functional.cross_entropy(logits.float(), ids[0, len(before):], reduction='sum') / total
            scaler.scale(loss).backward()
            loss_here += loss.item()
        scaler.unscale_(optimizer)
        torch.nn.utils.clip_grad_norm_(lora, 1.0)
        scaler.step(optimizer)
        scaler.update()
        optimizer.zero_grad(set_to_none=True)
        schedule.step()
        if not math.isfinite(loss_here): raise SystemExit(f'Step {n + 1} gave no number. Send this message to Claude.')
        lately = (lately + [loss_here])[-10:]
        if (n + 1) % 5 == 0 or n + 1 == len(steps):
            left = (time.time() - began) / (n + 1 - first) * (len(steps) - n - 1)
            print(f'step {n + 1} of {len(steps)}, error {sum(lately) / len(lately):.3f}, {left / 60:.0f} min left', flush=True)
        if (n + 1) % 20 == 0: keep(n + 1)
    keep(len(steps))
    save_file({k: v.half().contiguous().cpu() for k, v in get_peft_model_state_dict(model).items()}, a.out / 'lora.safetensors', metadata={'rank': str(a.rank), 'alpha': str(2 * a.rank), 'model': a.model})
    print('Trained. Now the test, with messages that it has not seen.', flush=True)

    model.gradient_checkpointing_disable()
    model.eval()
    model.config.use_cache = True
    stop, rows = tokenizer.convert_tokens_to_ids('<turn|>'), []
    for n, t in enumerate(tests):
        ids = torch.tensor([prompt(t)], device=device)
        with torch.no_grad(), half():
            out = model.generate(input_ids=ids, attention_mask=torch.ones_like(ids), max_new_tokens=160, do_sample=False, eos_token_id=[stop, tokenizer.eos_token_id], pad_token_id=tokenizer.pad_token_id)
        raw = tokenizer.decode(out[0, ids.shape[1]:], skip_special_tokens=False).split('<turn|>')[0]
        wrote = score.line(score.calls(raw)) or raw
        rows.append({'step': t['step'], 'message': t['message'], 'wrote': wrote, 'right': score.right(t, wrote)})
        if (n + 1) % 20 == 0: print(f'{n + 1} of {len(tests)} tested', flush=True)
    (a.out / 'result.json').write_text(json.dumps(rows, ensure_ascii=False, indent=0))
    now = score.table(tests, [r['right'] for r in rows])
    for step, (ok, of) in now.items(): print(f'{step:6} {ok} of {of}' + (f'   (the model in the app today: {data["today"][step]})' if not a.limit else ''))


if __name__ == '__main__':
    main()
