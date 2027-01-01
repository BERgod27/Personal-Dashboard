"""The weights in the app's own model file, under the names that transformers uses. So the training starts from exactly
the model that is on the phone, which Google publishes only in that format."""
import numpy as np
import torch
from graft import FULLY_CONNECTED, header, sections, tflite, trained_layer

COMPOSITE, MULTIPLY, INT2, INT4, INT8 = 206, 18, 19, 17, 9
MORE = {'per_layer_embedding_gate': 'per_layer_input_gate', 'per_layer_embedding_projection': 'per_layer_projection'}


class Part:
    def __init__(self, data, kind):
        at = {(about.get('model_type'), p.dataType): p for p, about in sections(data)[1]}
        graph, more = at[kind, header.AnySectionDataType.TFLiteModel], at[kind, header.AnySectionDataType.TFLiteWeights]
        self.model = tflite.ModelT.InitFromObj(tflite.Model.GetRootAsModel(bytes(data[graph.beginOffset:graph.endOffset]), 0))
        self.graph, self.data = self.model.subgraphs[self.model.signatureDefs[0].subgraphIndex], data[more.beginOffset:more.endOffset]
        self.shared = at[b'tf_lite_embedder', header.AnySectionDataType.TFLiteWeights]   # the table of the words is used twice
        self.shared = data[self.shared.beginOffset:self.shared.endOffset]
        self.outside = {e.id: e for e in self.model.externalBuffers}

    def kind(self, o): return self.model.operatorCodes[o.opcodeIndex].builtinCode

    def number(self, i):
        """A constant that is not a weight of a layer."""
        t = self.graph.tensors[i]
        d = self.model.buffers[t.buffer].data if i >= 0 and t.buffer and t.type == 0 else None
        return None if d is None else np.frombuffer(d.tobytes(), np.float32)

    def weights(self, t, rows=None):
        """The rows of a tensor, as the numbers that its 2, 4 or 8 bits stand for."""
        e, wide, high = self.outside[t.externalBuffer], int(t.shape[1]), int(t.shape[0])
        first, last = rows or (0, high)
        each = {INT2: 4, INT4: 2, INT8: 1}[t.type]
        data = self.shared if self.model.externalBufferGroups[e.group].name.endswith(b':tf_lite_embedder') else self.data
        b = np.asarray(data[e.offset + first * wide // each:e.offset + last * wide // each])
        bits = 8 // each
        q = b.view(np.int8) if each == 1 else ((np.stack([b >> bits * i for i in range(each)], -1).reshape(-1) & 2 ** bits - 1).astype(np.int8) + 2 ** (bits - 1) & 2 ** bits - 1) - 2 ** (bits - 1)
        size = np.broadcast_to(np.asarray(t.quantization.scale, np.float32), high)[first:last]
        return q.reshape(last - first, wide).astype(np.float32) * size[:, None]


def rounded(x, step, zero):
    """As the phone rounds the numbers between layers to 8 bits, and cuts off what doesn't fit. Training looks past the rounding."""
    low, high = (-128 - zero) * step, (127 - zero) * step
    cut = x.clamp(low, high)
    return cut + (torch.round(cut.detach() / step) * step - cut.detach()).to(x.dtype)


def put_in(model, path):
    """Gives a Gemma4ForConditionalGeneration these weights, and the rounding around its layers."""
    data = np.memmap(path, np.uint8, 'r')
    main, words, tables = (Part(data, k) for k in (b'tf_lite_prefill_decode', b'tf_lite_embedder', b'tf_lite_per_layer_embedder'))
    text, done = model.model.language_model, set()
    def put(name, numbers, rows=None, columns=None):
        to = text.get_parameter(name) if name in names else text.get_buffer(name)
        to = to.data[slice(*rows) if rows else slice(None)]
        if columns: to = to[:, slice(*columns)]
        assert to.numel() == numbers.size, (name, to.shape, numbers.shape)
        to.copy_(torch.from_numpy(np.array(numbers)).view(to.shape))
        done.add(name)
    names = dict(text.named_parameters())
    def round_around(name, o):
        def of(i):
            q = main.graph.tensors[int(i)].quantization
            return float(q.scale[0]), int(q.zeroPoint[0]) if q.zeroPoint is not None else 0
        if main.graph.tensors[int(o.inputs[0])].type != INT8: return   # the last layer works with the numbers as they are
        (a, b), (c, d) = of(o.inputs[0]), of(o.outputs[0])
        module = text.get_submodule(name.removesuffix('.weight')) if name != 'lm_head' else model.lm_head
        module.register_forward_pre_hook(lambda _, x: (rounded(x[0].float(), a, b).to(x[0].dtype),))
        module.register_forward_hook(lambda _, __, y: rounded(y.float(), c, d))

    layer, norms, gate = None, [], None
    def finish(layer):
        own = ['input_layernorm', 'self_attn.q_norm', 'self_attn.k_norm', None, 'post_attention_layernorm', 'pre_feedforward_layernorm', 'post_feedforward_layernorm', 'post_per_layer_input_norm']
        if f'layers.{layer}.self_attn.k_norm.weight' not in names: own[2:4] = []
        assert len(norms) == len(own), (layer, len(norms))
        for name, n in zip(own, norms):
            if name: put(f'layers.{layer}.{name}.weight', n)
        norms.clear()
    for o in main.graph.operators:
        numbers = [n for n in map(main.number, map(int, o.inputs)) if n is not None]
        if main.kind(o) == COMPOSITE and numbers:
            if layer is None and numbers[0].size == text.config.hidden_size_per_layer_input: put('per_layer_projection_norm.weight', numbers[0])
            else: norms.append(numbers[0])
        elif main.kind(o) == MULTIPLY and numbers and numbers[0].size == 1:
            if gate is not None: gate.register_forward_hook(lambda _, __, y, size=float(numbers[0][0]): y * size)   # a part of this layer's size is kept apart
            elif layer is not None and len(norms) > 1:
                put(f'layers.{layer}.layer_scalar', numbers[0])
                finish(layer)
            gate = None
        elif main.kind(o) == FULLY_CONNECTED:
            t = main.graph.tensors[int(o.inputs[1])]
            name, found = t.name.decode(), trained_layer(t.name)
            more = next((v for k, v in MORE.items() if f'/{k}/' in name), None)
            if found or more:
                layer = int(name.split('/layer_')[1].split('/')[0])
                name = f'layers.{found}.weight' if found else f'layers.{layer}.{more}.weight'
                put(name, main.weights(t))
                round_around(name, o)
                gate = text.get_submodule(name.removesuffix('.weight')) if more == 'per_layer_input_gate' else None
            elif 'per_layer_model_projection' in name:
                put('per_layer_model_projection.weight', main.weights(t))
                round_around('per_layer_model_projection.weight', o)
            else: round_around('lm_head', o)
    last, = norms
    put('norm.weight', last)
    t, = (t for t in words.graph.tensors if t.externalBuffer)
    for i in range(0, len(text.embed_tokens.weight), 16384): put('embed_tokens.weight', words.weights(t, (i, i + 16384)), (i, i + 16384))
    layers = [t for t in tables.graph.tensors if t.externalBuffer]
    for n, t in enumerate(layers):
        for i in range(0, t.shape[0], 32768): put('embed_tokens_per_layer.weight', tables.weights(t, (i, i + 32768)), (i, i + 32768), (256 * n, 256 * (n + 1)))
    assert not set(names) - done, set(names) - done
