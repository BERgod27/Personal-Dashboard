"""Puts a LoRA from train.py into the app's own model file, which the phone already has.

  python graft.py <the app's model.litertlm> lora.safetensors <new .litertlm> [tutor-lesson.bin]

Nothing in the file moves. The graph is written again at the end, with the two small layers of the LoRA beside each layer
that was trained, and the header points there. The weights stay where they are, and as they are.

tutor-lesson.bin is what the app carries (android/app/src/main/assets, read by Lesson.kt), to do the same on the phone:
8 letters for its name, the size of the finished file, and zipped: the header, where the rest goes, the graph, and the
numbers of the LoRA with the first bytes of all of them together, then the second ones and so on, which zips better.
"""
import gzip
import hashlib
import pathlib
import re
import shutil
import struct
import sys

import flatbuffers
import numpy as np
from litert_lm_builder import litertlm_header_schema_py_generated as header, tflite_schema_py_generated as tflite
from safetensors import safe_open

header.VDataCreator = header.VdataCreator   # a slip in the generated file
NAMES = {'q_einsum': 'self_attn.q_proj', 'k_einsum': 'self_attn.k_proj', 'v_einsum': 'self_attn.v_proj', 'attn_vec_einsum': 'self_attn.o_proj',
         'gating_einsum1': 'mlp.gate_proj', 'gating_einsum2': 'mlp.up_proj', 'linear': 'mlp.down_proj'}
ADD, DEQUANTIZE, FULLY_CONNECTED, RESHAPE, QUANTIZE, FLOAT32, INT32 = 0, 6, 9, 22, 114, 0, 2


def sections(data):
    end, = struct.unpack('<Q', bytes(data[24:32]))
    parts = header.LiteRTLMMetaDataT.InitFromObj(header.LiteRTLMMetaData.GetRootAs(bytes(data[32:end]), 0)).sectionMetadata.objects
    return end, [(p, {i.key.decode(): getattr(i.value, 'value', None) for i in p.items}) for p in parts]


def graph_of(data):
    return next((p, about) for p, about in sections(data)[1] if about.get('model_type') == b'tf_lite_prefill_decode' and p.dataType == header.AnySectionDataType.TFLiteModel)


def read_lora(path):
    with safe_open(path, 'np') as f:
        size = float(f.metadata()['alpha']) / float(f.metadata()['rank'])
        found = {re.sub(r'^.*language_model\.layers\.|\.weight$', '', k): f.get_tensor(k).astype(np.float32) for k in f.keys()}
    return {k[:-len('.lora_A')]: (found[k], found[k[:-1] + 'B'] * size) for k in found if k.endswith('.lora_A')}


def trained_layer(name):
    """'3.self_attn.q_proj' for the weights of an official layer, or None."""
    found = re.search(r'/layer_(\d+)/.*?/(\w+)/[\w,]+->\w+/dot_general', name.decode())
    return f'{found[1]}.{NAMES[found[2]]}' if found and found[2] in NAMES else None


def graft(model, lora):
    codes = {c.builtinCode: i for i, c in enumerate(model.operatorCodes)}
    kind = lambda o: model.operatorCodes[o.opcodeIndex].builtinCode
    buffers, used = {}, set()
    def buffer(key, value):
        if key not in buffers:
            b = tflite.BufferT()
            b.data = np.frombuffer(value.tobytes(), np.uint8)
            model.buffers.append(b)
            buffers[key] = len(model.buffers) - 1
        return buffers[key]
    for signature in model.signatureDefs:
        graph = model.subgraphs[signature.subgraphIndex]
        makes = {int(t): o for o in graph.operators for t in o.outputs}
        takes = {}
        for o in graph.operators:
            for t in o.inputs: takes.setdefault(int(t), []).append(o)
        def tensor(name, shape, type=FLOAT32, at=0):
            t = tflite.TensorT()
            t.name, t.shape, t.type, t.buffer, t.hasRank = name.encode(), [int(n) for n in shape], type, at, True
            graph.tensors.append(t)
            return len(graph.tensors) - 1
        def operator(code, inputs, output, options=None, options_type=0):
            o = tflite.OperatorT()
            o.opcodeIndex, o.inputs, o.outputs, o.builtinOptions, o.builtinOptionsType = codes[code], inputs, [output], options, options_type
            return o
        after = {}
        for o in graph.operators:
            layer = kind(o) == FULLY_CONNECTED and trained_layer(graph.tensors[o.inputs[1]].name)
            if not layer: continue
            down, up = lora[layer]
            used.add(layer)
            assert list(graph.tensors[o.inputs[1]].shape) == [up.shape[0], down.shape[1]], layer
            before = makes[int(o.inputs[0])]
            if kind(before) == RESHAPE: before = makes[int(before.inputs[0])]
            assert kind(before) == QUANTIZE, (layer, kind(before))
            # What comes out is made a float again, sometimes after a new shape. The LoRA is added to that.
            last, = takes[int(o.outputs[0])]
            if kind(last) == RESHAPE: last, = takes[int(last.outputs[0])]
            assert kind(last) == DEQUANTIZE, (layer, kind(last))
            out, shape = int(last.outputs[0]), [int(n) for n in graph.tensors[int(o.outputs[0])].shape]
            full = [int(n) for n in graph.tensors[out].shape]
            def small(name, weight, x, wide):
                w = tensor(f'lora/{layer}/{name}', weight.shape, at=buffer((layer, name), weight))
                y = tensor(f'lora/{layer}/{name}/out', shape[:-1] + [wide])
                options = tflite.FullyConnectedOptionsT()
                options.keepNumDims = True
                return operator(FULLY_CONNECTED, [x, w, -1], y, options, tflite.BuiltinOptions.FullyConnectedOptions), y
            def shaped(name, x, to):
                if [int(n) for n in graph.tensors[x].shape] == to: return x
                y = tensor(f'lora/{layer}/{name}', to)
                new.append(operator(RESHAPE, [x, tensor(f'lora/{layer}/{name}/shape', [len(to)], INT32, buffer(tuple(to), np.array(to, np.int32)))], y))
                return y
            new = []
            first, y = small('down', down, shaped('in', int(before.inputs[0]), shape[:-1] + [down.shape[1]]), down.shape[0])
            second, y = small('up', up, y, up.shape[0])
            new += [first, second]
            y = shaped('out', y, full)
            total = tensor(f'lora/{layer}/sum', full)
            for t in takes.get(out, []): t.inputs = [total if int(i) == out else int(i) for i in t.inputs]
            graph.outputs = [total if int(i) == out else int(i) for i in graph.outputs]
            new.append(operator(ADD, [out, y], total, tflite.AddOptionsT(), tflite.BuiltinOptions.AddOptions))
            after[id(last)] = new
        graph.operators = [n for o in graph.operators for n in [o] + after.get(id(o), [])]
    assert used == set(lora), set(lora) - used
    return set(buffers.values())


def written(model, last):
    """The graph, with the buffers in `last` behind it on round addresses."""
    def pack():
        b = flatbuffers.Builder(1 << 26)
        b.Finish(model.Pack(b), b'TFL3')
        return bytes(b.Output())
    data = {i: model.buffers[i].data.tobytes() for i in sorted(last)}
    for i, d in data.items(): model.buffers[i].data, model.buffers[i].offset, model.buffers[i].size = None, 1 << 30, len(d)
    at = len(pack()) + 127 & ~63
    places = {}
    for i, d in data.items():
        model.buffers[i].offset = places[i] = at
        at += len(d) + 63 & ~63
    out = bytearray(at)
    head = pack()
    out[:len(head)] = head
    for i, d in data.items(): out[places[i]:places[i] + len(d)] = d
    return bytes(out), min(places.values())


if __name__ == '__main__':
    source, lora, out = map(pathlib.Path, sys.argv[1:4])
    data = np.memmap(source, np.uint8, 'r')
    part, about = graph_of(data)
    model = tflite.ModelT.InitFromObj(tflite.Model.GetRootAsModel(bytes(data[part.beginOffset:part.endOffset]), 0))
    new, numbers = written(model, graft(model, read_lora(lora)))
    begin = len(data) + 16383 & ~16383
    end = sections(data)[0]
    head = bytes(data[:end])
    for was, now in ((struct.pack('<Q', part.beginOffset), struct.pack('<Q', begin)), (struct.pack('<Q', part.endOffset), struct.pack('<Q', begin + len(new))), (about['sha256'], hashlib.sha256(new).hexdigest().encode())):
        assert head.count(was) == 1, was
        head = head.replace(was, now)
    shutil.copyfile(source, out)
    with open(out, 'r+b') as f:
        f.write(head)
        f.seek(begin)
        f.write(new)
    print(f'{out}: {len(new) / 1e6:.1f} MB behind the {len(data) / 1e9:.2f} GB that were there')
    if len(sys.argv) > 4:
        numbers_end = len(new) + (-len(new) % 4)
        planes = np.frombuffer(new[numbers:].ljust(numbers_end - numbers, b'\0'), np.uint8).reshape(-1, 4).T.tobytes()
        whole = struct.pack('>i', len(head)) + head + struct.pack('>qi', begin, numbers) + new[:numbers] + struct.pack('>i', len(planes)) + planes
        packed = gzip.compress(whole, 9, mtime=0)
        pathlib.Path(sys.argv[4]).write_bytes(hashlib.sha256(packed).hexdigest()[:8].encode() + struct.pack('>q', begin + numbers_end) + packed)
        print(f'{sys.argv[4]}: {len(packed) / 1e6:.1f} MB')
