"""What the model wrote, compared with what it should do. Used by the notebook and by evaluate.py."""
import re

_TOKEN = re.compile(r'<\|"\|>(.*?)<\|"\|>|([{}\[\],:])|([^{}\[\],:<]+)', re.S)


def calls(raw):
    """[(name, arguments)] out of <|tool_call>call:move{to:<|"|>yesterday<|"|>}<tool_call|>."""
    return [(name, _value(_TOKEN.findall(body))) for name, body in re.findall(r'call:(\w+)(\{.*?\})(?=<tool_call\|>|$|<\|tool_call>)', raw, re.S)]


def _value(tokens):
    text, mark, bare = tokens.pop(0)
    if mark == '{':
        out = {}
        while tokens and tokens[0][1] != '}':
            if tokens[0][1] == ',':
                tokens.pop(0)
                continue
            key = tokens.pop(0)
            tokens.pop(0)   # the colon
            out[key[2].strip() or key[0]] = _value(tokens)
        if tokens: tokens.pop(0)
        return out
    if mark == '[':
        out = []
        while tokens and tokens[0][1] != ']':
            if tokens[0][1] == ',': tokens.pop(0)
            else: out.append(_value(tokens))
        if tokens: tokens.pop(0)
        return out
    if text or not bare: return text
    bare = bare.strip()
    try: return float(bare)
    except ValueError: return {'true': True, 'false': False}.get(bare, bare)


def _show(v):
    if isinstance(v, dict): return '{' + ','.join(f'{k}:{_show(v[k])}' for k in sorted(v)) + '}'
    if isinstance(v, list): return '[' + ','.join(map(_show, v)) + ']'
    return f'{v:g}' if isinstance(v, (int, float)) and not isinstance(v, bool) else str(v)


def line(found):
    """One line for a list of calls: move to=yesterday what=food."""
    return ' + '.join(' '.join([name] + [f'{k}={_show(v)}' for k, v in sorted((args if isinstance(args, dict) else {}).items())]) for name, args in found)


def right(test, wrote):
    """True when it is what the test wants. wrote: the line of its calls, or its words."""
    if 'kcal' in test:
        said = re.search(r'kcal=(\d+)', wrote)
        return bool(said) and abs(int(said[1]) - test['kcal']) <= max(25, 0.25 * test['kcal'])
    return bool(re.search(test['want'], wrote.strip(), re.I))


def table(tests, results):
    """{step: [right, all]} for a list of True and False."""
    out = {}
    for test, ok in zip(tests, results):
        row = out.setdefault(test['step'], [0, 0])
        row[0] += ok
        row[1] += 1
    return out
