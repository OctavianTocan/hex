"""Fit the context combiner on dev, then set its cutoffs on separate dev clauses.

Run as fit_context.py WORK en [es ...]. Only the final Android replay reads
the held-out targets. One wrong early suggestion consumes a word's opportunity.
"""
from pathlib import Path
import struct
import sys
import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier

work = Path(sys.argv[1])


class Calibration:
    def __init__(self, examples, features, confidence, mask):
        a = np.flatnonzero(mask)
        prob = confidence[a]
        value = prob * (features[a, 4] - 1) * np.where(features[a, 3] > 1, 1.16, 1.)
        order = np.lexsort((-value, features[a, 0], examples[a, 1]))
        indices = a[order]
        rows = examples[indices]
        x = features[indices]
        self.point = rows[:, 1].astype(int)
        self.members = rows[:, 3].astype(bool)
        self.length = x[:, 4].astype(int)
        self.prefix = x[:, 0].astype(int)
        self.previous = x[:, 7] == 1
        self.phrase = x[:, 3] > 1
        self.merit = prob[order] * np.minimum(1000, 720 + 40 * self.length)
        # Repeated renderings of the same wrong alternative count once per word.
        self.keys = (self.point.astype(np.int64) << 32) + rows[:, 2]

    def score(self, phrase=0, word=0, previous=False):
        selected = self.previous if previous else self.merit >= np.where(self.phrase, phrase, word)
        idx = np.flatnonzero(selected)
        if not len(idx):
            return 0, 0, 0, 0, 0, 0
        distinct = len(np.unique(self.keys[selected & ~self.members]))
        first = idx[np.r_[True, np.diff(self.point[idx]) != 0]]
        hits = miss = net = phrases = phrase_net = stop = 0
        for i in first:
            at = self.point[i] + self.prefix[i]
            if at < stop:
                continue
            if self.members[i]:
                saved = int(self.length[i]) - 1
                hits += 1
                net += saved
                stop = at + saved + 1
                if self.phrase[i]:
                    phrases += 1
                    phrase_net += saved
            else:
                miss += 1
        return net, hits, miss, distinct, phrases, phrase_net

    def choose(self, fallback):
        before = self.score(previous=True)
        if before[2] < 35:
            # Very few long messages in some languages. Prefer being quiet
            # over learning a threshold from a handful of lucky hits.
            return max(570, fallback[0]), max(780, fallback[1])
        def within(score):
            return score[2] <= before[2] * .985 and score[3] <= before[3] * 1.05
        best = -1
        pick = fallback
        for w in (710, 750, 770, 790, 810, 830, 850, 870, 890, 910, 940):
            lo, hi = 270, 820
            while hi-lo > 2:
                mid = (lo + hi) // 2
                if within(self.score(mid, w)):
                    hi = mid
                else:
                    lo = mid
            result = self.score(hi, w)
            # Credit a full phrase separately so short endings cannot hide
            # a regression in the text the user can read ahead.
            retained = min(result[5] / max(1, before[5]), result[4] / max(1, before[4]))
            objective = result[0] + 1.5 * result[5] + min(1.02, retained) * before[0] * 16
            if within(result) and objective > best:
                best = objective
                pick = hi, w
        print("previous", before, "cutoffs", pick, "new", self.score(*pick), flush=True)
        return pick


for lang in sys.argv[2:]:
    rows = np.fromfile(work / f'{lang}.context.rows', dtype='>i4').reshape(-1, 66)
    features = rows[:, 4:].view('>f4').astype(np.float32)
    hold = rows[:, 0] % 4 == 0
    net = HistGradientBoostingClassifier(max_iter=118, max_leaf_nodes=24, min_samples_leaf=65,
        learning_rate=.115, l2_regularization=1.5, early_stopping=False, random_state=8)
    print(lang, 'fitting', len(rows), 'proposals', flush=True)
    net.fit(features[~hold], rows[~hold, 3])
    sub, x = rows[hold], features[hold]
    confidence = net.predict_proba(x)[:, 1]
    np.savez(work / f'{lang}.scores.npz', x=x, rows=sub[:, :4], probs=confidence)
    draft = x[:, 26] == 0
    opener = x[:, 44] != 0
    short = Calibration(sub, x, confidence, ~draft & ~opener)
    normal, word = short.choose((580, 820))
    long = Calibration(sub, x, confidence, draft & ~opener)
    context, context_word = long.choose((normal, word))
    print(lang, 'clause', normal, word, 'draft', context, context_word, 'previous', long.score(previous=True),
          'new', long.score(context, context_word), flush=True)
    print('openers', Calibration(sub, x, confidence, opener).score(590, 790), flush=True)
    with (work / 'nets' / f'wide-{lang}.bin').open('wb') as out:
        out.write(struct.pack('>iiiifi', word, context, context_word, normal, net._baseline_prediction.item(), net.n_iter_))
        for tree, in net._predictors:
            out.write(struct.pack('>i', len(tree.nodes)))
            for nd in tree.nodes:
                out.write(struct.pack('>ifii', -1 if nd['is_leaf'] else nd['feature_idx'],
                    nd['value'] if nd['is_leaf'] else nd['num_threshold'], nd['left'], nd['right']))
