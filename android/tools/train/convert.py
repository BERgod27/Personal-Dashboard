"""Puts Google's weights and a LoRA from train.py into one file for the phone.

  python convert.py <folder of the model> <new .litertlm> [--lora lora.safetensors] [--merge]

Needs: pip install litert-torch==0.12.0 litert-lm-builder==0.21.0 transformers==5.27.1 tf-nightly, 12 GB of memory, 45 GB of disk.

Google's weights already sit on the 16 steps of a 4-bit number, in blocks of 32. Two things follow:
- the steps are read off the weights here (the quantizer's own choice falls between them and rounds everything again);
- the LoRA stays beside them as two small layers. Added to the weights and rounded (--merge), most of it would be gone.
"""
import argparse
import os
import pathlib
import re
import shutil
import tempfile

import numpy as np
import torch
import litert_torch
from ai_edge_litert import schema_py_generated as schema
import flatbuffers
from litert_quantizer import quantizer, recipe
from litert_quantizer.algorithms.uniform_quantize import common_quantize, naive_min_max_quantize, uniform_quantize_tensor
from litert_quantizer.qtyping import TFLOperationName as Op
from litert_torch.generative.export_hf import export
from litert_torch.generative.export_hf.core import export_lib, quantization
from safetensors import safe_open

BLOCK, TABLE = 32, 'model.language_model.embed_tokens_per_layer.weight'


def steps(rows):
    """The size of one step for each block of 32: an eighth of the largest number when that fits best, or a seventh."""
    blocks = rows.reshape(len(rows), -1, BLOCK)
    top = np.maximum(np.abs(blocks).max(-1), 1e-9)
    def miss(step): return np.square(blocks - np.clip(np.rint(blocks / step[..., None]), -8, 7) * step[..., None]).sum(-1)
    return np.where(miss(top / 8) <= miss(top / 7), top / 8, top / 7).astype(np.float32)


def read_steps_off_weights():
    choose, own = naive_min_max_quantize.get_tensor_quant_params, uniform_quantize_tensor.tensor_zp_scale_from_min_max
    now = {}
    def params(op_info, config, tensor_content=None, tensor_qsv=None):
        now['weights'] = tensor_content
        return choose(op_info, config, tensor_content, tensor_qsv)
    def scale(low, high, bits, symmetric, granularity, *more, **named):
        zero, size = own(low, high, bits, symmetric, granularity, *more, **named)
        w = now.get('weights')
        if bits == 4 and w is not None and w.ndim == 2 and uniform_quantize_tensor.extract_block_size_from_granularity(granularity) == BLOCK:
            found = np.concatenate([steps(np.asarray(w[i:i + 4096])) for i in range(0, len(w), 4096)])
            assert found.size == size.size, (found.shape, size.shape)
            size = found.reshape(size.shape)
        return zero, size
    naive_min_max_quantize.get_tensor_quant_params = params
    uniform_quantize_tensor.tensor_zp_scale_from_min_max = scale


def quantize(path, _=None, **__):
    """4 bits in blocks of 32. The layers of the per-layer table get 8, as in Google's own recipe, and the LoRA stays as it is."""
    out = path.removesuffix('.tflite') + '_quantized.tflite'
    q = quantizer.Quantizer(path)
    q.load_quantization_recipe(
        recipe.dynamic_wi4b32_afp32(operation_name=Op.EMBEDDING_LOOKUP) + recipe.dynamic_wi4b32_afp32(operation_name=Op.FULLY_CONNECTED)
        + recipe.dynamic_wi8c_afp32(regex='per_layer', operation_name=Op.FULLY_CONNECTED)
        + [{'regex': 'lora', 'operation': 'FULLY_CONNECTED', 'algorithm_key': 'no_quantize'}])
    q.quantize(serialize_to_path=out)
    os.remove(path)
    return out


class Table(torch.nn.Module):
    """What the exporter makes of the per-layer table, with few rows."""
    def __init__(self, rows, wide, layers):
        super().__init__()
        self.table, self.layers = torch.nn.Embedding(rows, wide), layers
    def forward(self, token_ids):
        ids = torch.maximum(token_ids, torch.tensor(0, dtype=torch.int32))
        return {'embeddings': (self.table(ids) * (self.table.embedding_dim // self.layers) ** 0.5).reshape(*ids.shape, self.layers, -1)}


def per_layer_table(source, out, lengths, layers):
    """Twice 4.7 GB of numbers don't fit in memory, so: the same small model with 64 rows, then the real rows written one part at a time."""
    with safe_open(source / 'model.safetensors', 'pt') as weights:
        real = weights.get_slice(TABLE)
        many, wide = real.get_shape()
        small = str(out) + '.small.tflite'
        module, ids = Table(64, wide, layers).eval(), lambda n: {'token_ids': torch.ones((1, n), dtype=torch.int32)}
        made = litert_torch.signature('decode_per_layer_embedder', module, sample_kwargs=ids(1))
        for n in lengths: made = made.signature(f'prefill_per_layer_embedder_{n}', module, sample_kwargs=ids(n))
        made.convert(strict_export=False).export(small)
        small = quantize(small)
        file = pathlib.Path(small).read_bytes()
        model = schema.ModelT.InitFromObj(schema.Model.GetRootAsModel(file, 0))
        big, sizes = None, None
        for graph in model.subgraphs:
            for t in graph.tensors:
                if list(t.shape) == [64, wide]:
                    t.shape, big = [many, wide], t.buffer
                    scales = graph.tensors[t.quantization.details.scales]
                    assert list(scales.shape) == [64, wide // BLOCK] and scales.type == schema.TensorType.FLOAT16
                    scales.shape, sizes = [many, wide // BLOCK], scales.buffer
        where = {big: many * wide // 2, sizes: many * wide // BLOCK * 2}
        for i, b in enumerate(model.buffers):
            if i not in where and b.offset and b.offset > 1:
                b.data, b.offset, b.size = np.frombuffer(file, np.uint8, b.size, b.offset), 0, 0
        def head():
            b = flatbuffers.Builder(1 << 20)
            b.Finish(model.Pack(b), b'TFL3')
            return bytes(b.Output())
        for i, size in where.items(): model.buffers[i].data, model.buffers[i].offset, model.buffers[i].size = None, 1 << 30, size
        at = len(head()) + 4096 & ~4095
        for i, size in where.items():
            model.buffers[i].offset = at
            at += size + 4095 & ~4095
        start = head()
        np.memmap(out, np.uint8, 'w+', shape=(at,)).flush()
        whole = np.memmap(out, np.uint8, 'r+')
        whole[:len(start)] = np.frombuffer(start, np.uint8)
        for i in range(0, many, 4096):
            rows = real[i:i + 4096].float().numpy()
            size = np.maximum(steps(rows).astype(np.float16), np.finfo(np.float16).tiny)
            numbers = np.clip(np.rint(rows.reshape(len(rows), -1, BLOCK) / size[..., None].astype(np.float32)), -8, 7).astype(np.int8).reshape(-1)
            packed = (numbers[::2] & 15 | (numbers[1::2] & 15) << 4).astype(np.uint8)
            a, b = model.buffers[big].offset + i * wide // 2, model.buffers[sizes].offset + i * (wide // BLOCK) * 2
            whole[a:a + len(packed)] = packed
            whole[b:b + size.nbytes] = np.frombuffer(size.tobytes(), np.uint8)
        whole.flush()
    os.remove(small)
    return str(out)


class Small(torch.nn.Linear):
    def __init__(self, weight):
        super().__init__(weight.shape[1], weight.shape[0], bias=False, device='meta', dtype=torch.float32)
        self.real = [weight]
    def load_export_weight(self, loader, prefix, name): return self.real[0] if name == 'weight' else None


class WithLora(torch.nn.Module):
    """A layer of the model with its LoRA: two small layers beside it, or added to its weights. Nothing of the model is in memory before the exporter asks for it."""
    def __init__(self, wide, high, dtype, down, up, merge):
        super().__init__()
        self.in_features, self.out_features, self.bias, self.merge, self.change = wide, high, None, merge, (down, up)
        self.weight = torch.nn.Parameter(torch.empty(high, wide, device='meta', dtype=dtype), requires_grad=False)
        if not merge: self.lora_down, self.lora_up = Small(down), Small(up)

    def forward(self, x):
        out = torch.nn.functional.linear(x, self.weight)
        return out if self.merge else out + self.lora_up(self.lora_down(x))

    def load_export_weight(self, loader, prefix, name):
        if name == 'weight' and self.merge: return loader(f'{prefix}.weight').float() + self.change[1] @ self.change[0]

    @classmethod
    def fuse_linear_modules(cls, parts):
        """The exporter makes one layer of those that read the same, such as q, k and v. So do their LoRAs."""
        parts = list(parts.values())
        return cls(parts[0].in_features, sum(p.out_features for p in parts), parts[0].weight.dtype, torch.cat([p.change[0] for p in parts]), torch.block_diag(*[p.change[1] for p in parts]), parts[0].merge)


def put_lora_in(model, path, merge):
    with safe_open(path, 'pt') as f:
        size = float(f.metadata()['alpha']) / float(f.metadata()['rank'])
        found = {re.sub(r'^.*language_model\.', '', k): f.get_tensor(k) for k in f.keys()}
    layers = {re.sub(r'^.*?(?=layers\.\d+\.)', '', name): name for name, _ in model.named_modules() if re.search(r'layers\.\d+\.(self_attn|mlp)\.\w+_proj$', name) and not re.search('vision|audio', name)}
    wanted, done = {k.rsplit('.lora_', 1)[0] for k in found}, 0
    for name in sorted(wanted):
        # Layers that share another layer's keys and values have none of their own after loading.
        if name not in layers:
            print('not in the model for the phone:', name)
            continue
        owner, _, last = layers[name].rpartition('.')
        owner = model.get_submodule(owner)
        was, down, up = getattr(owner, last), found[f'{name}.lora_A.weight'].float(), found[f'{name}.lora_B.weight'].float() * size
        setattr(owner, last, WithLora(was.in_features, was.out_features, was.weight.dtype, down, up, merge))
        done += 1
    print(f'LoRA in {done} layers')


if __name__ == '__main__':
    a = argparse.ArgumentParser()
    a.add_argument('model', type=pathlib.Path)
    a.add_argument('out', type=pathlib.Path)
    a.add_argument('--lora', type=pathlib.Path)
    a.add_argument('--merge', action='store_true')
    a.add_argument('--template', default='litert-community/gemma-4-E2B-it-litert-lm')
    a = a.parse_args()
    lengths = [128, 1024]
    work = pathlib.Path(tempfile.mkdtemp(dir=a.out.parent))
    read_steps_off_weights()
    table = a.out.parent / 'per_layer_embedder.tflite'   # the same for every LoRA, so it is kept
    if not table.exists():
        per_layer_table(a.model, work / 'table.tflite', lengths, 35)
        (work / 'table.tflite').rename(table)
        print('per-layer table', table.stat().st_size, flush=True)

    quantization.quantize_model = quantize
    quantization.maybe_quantize_model = lambda path, _: quantize(path)
    def more(source, config, made):
        return __import__('dataclasses').replace(made, additional_model_paths={'per_layer_embedder': str(table)})
    export_lib.export_additional_models = more
    if a.lora:
        load = export_lib.load_model
        def with_lora(*args, **named):
            source = load(*args, **named)
            put_lora_in(source.model, a.lora, a.merge)
            return source
        export_lib.load_model = with_lora
    export.export(model=str(a.model), output_dir=str(work / 'out'), task='text_generation', quantization_recipe='dynamic_wi4b32_afp32', externalize_embedder=True, jinja_chat_template_override=a.template,
                  cache_length=2048, prefill_lengths=lengths, bundle_litert_lm=True, keep_temporary_files=False, use_v2=True, delete_in_memory_params=True)
    made = next((work / 'out').glob('*.litertlm'))
    made.rename(a.out)
    shutil.rmtree(work)
    print(a.out, a.out.stat().st_size)
