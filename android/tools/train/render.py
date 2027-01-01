"""Writes data.json for the notebook: the examples in the words and signs that the model reads and writes.

What comes before a message (the instructions and the tools) is asked from the app's own engine, so that the training
text is the text that the phone gives the model.

  node examples.mjs > /tmp/examples.json
  python render.py /tmp/examples.json <gemma-4-E2B-it.litertlm>     (needs litert-lm)
"""
import json
import pathlib
import sys

import litert_lm

import score

HERE = pathlib.Path(__file__).parent


class Declared(litert_lm.Tool):
    def __init__(self, tool): self.tool = tool
    def get_tool_description(self): return {'type': 'function', 'function': self.tool}
    def execute(self, param): raise NotImplementedError


def conversation(engine, setup):
    """As Gemma.kt starts one."""
    return engine.create_conversation(
        system_message=setup['system'], tools=[Declared(t) for t in setup['tools']], automatic_tool_calling=False, max_output_tokens=400,
        sampler_config=litert_lm.SamplerConfig(top_k=1, top_p=1.0, temperature=1.0), thinking_config=litert_lm.ThinkingConfig(enable_thinking=False))


def engine(path):
    litert_lm.set_min_log_severity(litert_lm.LogSeverity.ERROR)
    return litert_lm.Engine(str(path), backend=litert_lm.Backend.CPU(), max_num_tokens=2048, cache_dir='/tmp')


def written(v):
    if isinstance(v, dict): return '{' + ','.join(f'{k}:{written(v[k])}' for k in sorted(v)) + '}'
    if isinstance(v, list): return '[' + ','.join(map(written, v)) + ']'
    if isinstance(v, bool): return str(v).lower()
    return f'<|"|>{v}<|"|>' if isinstance(v, str) else f'{v:g}' if isinstance(v, float) else str(v)


if __name__ == '__main__':
    made = json.loads(pathlib.Path(sys.argv[1]).read_text())
    before, after = {}, None
    with engine(sys.argv[2]) as running:
        for step, setup in made['setups'].items():
            with conversation(running, setup) as talk:
                text = talk.render_message_to_string({'role': 'user', 'content': '@@'})
            before[step], after = text.split('@@')
    train = []
    for x in made['train']:
        calls = x.get('calls')
        answer = ''.join(f'<|tool_call>call:{c["name"]}{written(c["arguments"])}<tool_call|>' for c in calls) if calls else x['answer']
        if calls: assert score.line(score.calls(answer)) == score.line([(c['name'], c['arguments']) for c in calls]), answer
        train.append({'step': x['step'], 'text': x['text'], 'answer': answer + '<turn|>'})
    (HERE / 'data.json').write_text(json.dumps({'before': before, 'after': after, 'train': train, 'test': made['test'], 'today': json.loads((HERE / 'today.json').read_text())}, ensure_ascii=False, indent=0) + '\n')
    print({step: len(text) for step, text in before.items()}, repr(after), len(train))
