"""Small local recurrent language models. Run after documents.py.

A frequent word takes one prediction. Other words are grouped by spelling,
so an unfinished prefix only needs the matching leaves of the classifier.
Only quantized weights and the public training vocabulary go into an APK.
"""
import argparse
from collections import Counter, defaultdict
from pathlib import Path
import math
import os
import random
import struct
import time

import numpy as np
import torch
from torch import nn
import torch.nn.functional as F

parser = argparse.ArgumentParser()
parser.add_argument("work", type=Path)
parser.add_argument("data", type=Path)
parser.add_argument("lang")
parser.add_argument("--threads", type=int, default=3)
parser.add_argument("--epochs", type=int, default=8)
parser.add_argument("--batch", type=int, default=4096)
args = parser.parse_args()
torch.set_num_threads(args.threads)
torch.set_num_interop_threads(1)
torch.manual_seed(172)
rng = np.random.default_rng(832)
clock = time.monotonic()
def report(*s):
    print(args.lang, round(time.monotonic()-clock, 1), *s, flush=True)

common, width, groups = 256, 64, 224
count = common + width * groups
hidden = 64
embedding = 48
leaf = 32
# 0 is an unknown word, 1 a sentence break. A sentence end competes with any continuation.
freq = Counter()
path = args.work / (args.lang + '.docs')
for s in path.open():
    freq.update(s.split())
del freq['.']
voc = ['<unk>', '.'] + [s for s, _ in freq.most_common(count-2)]
voc[common:] = sorted(voc[common:])
assert len(voc) == count
index = {s:i for i,s in enumerate(voc)}

def prepare(lines):
    buckets = defaultdict(list)
    for line in lines:
        doc = [1] + [index.get(w, 0) for w in line.split()] + [1]
        for j in range(0, len(doc)-1, 128):
            ids = doc[j:j+129]
            size = len(ids) - 1
            if size > 1:
                length = size if size <= 14 else ((size+7)//8)*8 if size <= 48 else ((size+15)//16)*16
                buckets[length].append(ids + [-1]*(length+1-len(ids)))
    return {k:np.asarray(v,dtype=np.int32) for k,v in buckets.items()}

train = prepare(path.open())
# Only development data is used for model selection.
valid = prepare(line for j,line in enumerate((args.data / (args.lang + '.dev')).open()) if j % 4 == 2)
report('words', count, 'positions',sum(int((v[:,1:]>=0).sum()) for v in train.values()))
def batches(data, shuffle):
    jobs = []
    for k in sorted(data):
        v = data[k]
        order = rng.permutation(len(v)) if shuffle else np.arange(len(v))
        batch = max(1,args.batch // k)
        for start in range(0,len(v), batch):
            jobs.append((k, order[start:start+batch]))
    if shuffle: rng.shuffle(jobs)
    for k, ii in jobs:
        yield torch.from_numpy(data[k][ii]).long()

class Memory(nn.Module):
    def __init__(self):
        super().__init__()
        self.inp = nn.Embedding(count, embedding)
        self.rnn = nn.GRU(embedding, hidden, batch_first=True)
        self.head = nn.Linear(hidden, common+groups)
        self.narrow = nn.Linear(hidden, leaf)
        self.rows = nn.Parameter(torch.randn(groups,width,leaf) * .06)
        self.bias = nn.Parameter(torch.zeros(groups, width))
        self.drop = nn.Dropout(.12)

    def forward(self, batch):
        x, y = batch[:,:-1],batch[:,1:].reshape(-1)
        h, _ = self.rnn(self.drop(self.inp(x.clamp_min(0))))
        h = self.drop(h.reshape(-1,hidden))
        major = torch.where(y < common, y, common + (y-common)//width)
        loss = F.cross_entropy(self.head(h), major, ignore_index=-1, reduction='sum')
        rare = (y >= common).nonzero().flatten()
        minor = y[rare] - common
        i = minor // width
        features = self.narrow(h[rare])
        logits = torch.bmm(self.rows.index_select(0, i), features.unsqueeze(2)).squeeze(2) + self.bias[i]
        total = loss + F.cross_entropy(logits, minor % width, reduction='sum')
        return total, int((y >= 0).sum())

net = Memory()
def export():
    out = args.work / 'nets' / f'memory-{args.lang}.bin'
    out.parent.mkdir(exist_ok=True)
    with out.with_suffix('.tmp').open('wb') as f:
        f.write(struct.pack('<7i',0x314D5848,common,groups,width,embedding,hidden,leaf))
        for word in voc:
            raw = word.encode('utf8')
            f.write(bytes([len(raw)])); f.write(raw)
        def matrix(values):
            array = values.detach().cpu().numpy()
            step = np.maximum(1e-8, np.abs(array).max(axis=-1, keepdims=True)/127)
            f.write(step.astype('<f4').tobytes())
            f.write(np.rint(array/step).clip(-127,127).astype(np.int8).tobytes())
        def vector(values):
            f.write(values.detach().cpu().numpy().astype('<f4').tobytes())
        matrix(net.inp.weight)
        matrix(net.rnn.weight_ih_l0)
        vector(net.rnn.bias_ih_l0)
        matrix(net.rnn.weight_hh_l0)
        vector(net.rnn.bias_hh_l0)
        matrix(net.head.weight)
        vector(net.head.bias)
        matrix(net.narrow.weight)
        vector(net.narrow.bias)
        matrix(net.rows)
        vector(net.bias)
    os.replace(out.with_suffix('.tmp'),out)

optimizer = torch.optim.AdamW(net.parameters(),lr=.004, weight_decay=.003, fused=True)
best = float('inf')
for epoch in range(args.epochs):
    net.train()
    rate = .004 * min(1.,.2 + 1.6*(args.epochs-1-epoch)/args.epochs)
    for pg in optimizer.param_groups: pg['lr']=rate
    total=weight=0
    for step, batch in enumerate(batches(train,True)):
        optimizer.zero_grad(set_to_none=True)
        loss, n = net(batch)
        weight += n
        total += loss.item()
        (loss/n).backward()
        nn.utils.clip_grad_norm_(net.parameters(),1.)
        optimizer.step()
        if step in (60,500) and epoch == 0: report('step',step,weight,'nll',round(total/weight,4))
    net.eval()
    with torch.no_grad():
        value = examples = 0
        for batch in batches(valid, False):
            loss, n = net(batch)
            value += loss.item()
            examples += n
    score=value/examples
    report('epoch',epoch+1, 'train',round(total/weight,5), 'development',round(score,5), 'perplexity',round(math.exp(score),3))
    if score < best:
        export()
        best=score
