"""Turns FUTO Swipe's encoder, English decoder and sentence model (ExecuTorch files) into plain lists of half floats, which own/prediction/Nets.kt reads.
Only the form changes: float32 to float16, matrices by input first. Needs executorch and numpy.
Run: nets.py encoder.pte decoder.pte context_lm.pte vocab.txt out/"""
import os, re, shutil, sys
import numpy as np
from executorch.exir._serialize._program import deserialize_pte_binary

def constants(path):
    r = deserialize_pte_binary(open(path, 'rb').read())
    p, store = r.program, r.named_data
    found = {}
    for key, entry in store.pte_data.items():
        i = entry if isinstance(entry, int) else getattr(entry, 'buffer_index', getattr(entry, 'buffer_idx', None))
        b = store.buffers[i]
        found[re.sub(r'_[0-9a-f]{64}$', '', key).removeprefix('p_')] = np.frombuffer(bytes(getattr(b, 'buffer', b)), '<f4')
    plan = p.execution_plan[0]
    tensors = {i: np.frombuffer(bytes(p.constant_buffer[v.val.data_buffer_idx].storage), '<f4', int(np.prod(v.val.sizes))).reshape(v.val.sizes)
               for i, v in enumerate(plan.values) if type(v.val).__name__ == 'Tensor' and v.val.data_buffer_idx and v.val.scalar_type == 6}
    return found, tensors, p

def write(path, arrays):
    with open(path, 'wb') as f:
        for a in arrays: f.write(np.ascontiguousarray(a).astype('<f2').tobytes())

def encoder(path):
    c, t, _ = constants(path)
    g = lambda n, *s: c['encoder_' + n].reshape(s)
    out = [g('savgol_d1_x_weight', 7), g('savgol_d2_x_weight', 7),
           g('backbone_input_conv_weight', 128, 7, 8).transpose(1, 2, 0), g('backbone_input_conv_bias', 128)]
    for b in range(5):
        n = f'backbone_blocks_{b}_'
        out += [g(n + 'dwconv_weight', 7, 128), g(n + 'dwconv_bias', 128),
                g(n + 'pwconv1_weight', 512, 128).T, g(n + 'pwconv1_bias', 512), t[2 * b].reshape(256), t[2 * b + 1].reshape(256),
                g(n + 'pwconv2_weight', 128, 256).T, g(n + 'pwconv2_bias', 128),
                g(n + 'se_fc1_weight', 32, 128).T, g(n + 'se_fc1_bias', 32), g(n + 'se_fc2_weight', 128, 32).T, g(n + 'se_fc2_bias', 128)]
    out += [g('adapter_0_weight', 256, 2, 128).transpose(1, 2, 0), g('adapter_0_bias', 256),
            g('spatial_head_lambda_proj_weight', 1, 256).T, g('spatial_head_lambda_proj_bias', 1),
            g('spatial_head_coeff_proj_weight', 64, 256).T, g('spatial_head_coeff_proj_bias', 64)]
    return out

def decoder(path):
    c, t, _ = constants(path)
    g = lambda n, *s: c['decoder_' + n].reshape(s)
    first, second, third, fourth = [t[i].reshape(256) for i in sorted(t)][:4]
    out = [g('input_proj_weight', 256, 92).T, g('input_proj_bias', 256), first, second]
    for b in range(8):
        n = f'blocks_{b}_'
        out += [g(n + 'project_down_weight', 64, 256).T, g(n + 'project_down_bias', 64), g(n + 'memory_weight', 15, 64),
                g(n + 'project_up_weight', 256, 64).T, g(n + 'project_up_bias', 256)]
    return out + [third, fourth, g('ctc_head_weight', 27, 256).T, g('ctc_head_bias', 27)]

def sentence(path):
    c, t, p = constants(path)
    emb = [q for q in p.execution_plan if q.name == 'get_embeddings'][0]
    table = lambda i: np.frombuffer(bytes(p.constant_buffer[emb.values[i].val.data_buffer_idx].storage), '<f4', int(np.prod(emb.values[i].val.sizes)))
    g = lambda n, *s: c['model_' + n].reshape(s)
    # The model counts its words from 1 and keeps 0 for none; here they count from 0, as the lines of the word list do.
    meaning, common = np.roll(t[1], -1, 0), np.roll(table(1), -1)
    common[-1] = -50
    out = [g('embed_proj_weight', 256, 16).T, g('embed_proj_bias', 256), t[0][0][:16], t[3], t[4]]
    for b in range(12):
        n = f'trunk_blocks_{b}_'
        out += [g(n + 'project_down_weight', 64, 256).T, g(n + 'project_down_bias', 64), g(n + 'memory_weight', 16, 64),
                g(n + 'project_up_weight', 256, 64).T, g(n + 'project_up_bias', 256)]
    # A word that isn't on the list gets the average meaning of such words.
    return out + [t[5], t[6], g('output_proj_weight', 16, 256).T, g('output_proj_bias', 16), 2 * t[2].mean(0), meaning, common]

if __name__ == '__main__':
    swipe, letters, context, words, to = sys.argv[1:]
    os.makedirs(to, exist_ok=True)
    write(to + '/swipe.f16', encoder(swipe))
    write(to + '/letters.f16', decoder(letters))
    write(to + '/sentence.f16', sentence(context))
    shutil.copy(words, to + '/sentence.txt')
