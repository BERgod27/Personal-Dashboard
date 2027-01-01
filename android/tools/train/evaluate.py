"""Asks a model in the phone's format the messages of the test: python evaluate.py <model.litertlm> [out.json] [step,step]"""
import json
import pathlib
import sys
import time

import render
import score

if __name__ == '__main__':
    data = json.loads((render.HERE / 'data.json').read_text())
    made = json.loads(pathlib.Path('/tmp/examples.json').read_text())['setups']
    steps = sys.argv[3].split(',') if len(sys.argv) > 3 else list(made)
    tests = sorted((t for t in data['test'] if t['step'] in steps), key=lambda t: t['step'])
    results, rows, began = [], [], time.time()
    with render.engine(sys.argv[1]) as running:
        bases = {}
        for t in tests:
            if t['step'] not in bases: bases[t['step']] = render.conversation(running, made[t['step']])
            with bases[t['step']].clone() as talk: answer = talk.send_message(t['text'])
            found = [(c['function']['name'], c['function']['arguments']) for c in answer.get('tool_calls') or []]
            wrote = score.line(found) or ''.join(p.get('text', '') for p in answer.get('content') or [])
            results.append(score.right(t, wrote))
            rows.append({'step': t['step'], 'message': t['message'], 'wrote': wrote, 'right': results[-1]})
            if not results[-1]: print(f"  wrong, {t['step']}: {t['message']}  ->  {wrote[:150]!r}", flush=True)
        for base in bases.values(): base.close()
    print(score.table(tests, results), f'{sum(results)} of {len(results)}, {time.time() - began:.0f} s')
    if len(sys.argv) > 2: pathlib.Path(sys.argv[2]).write_text(json.dumps(rows, ensure_ascii=False, indent=0))
