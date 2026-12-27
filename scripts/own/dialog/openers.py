"""Small first-word completion table, using the same normalized training split as dialog."""
import collections
from pathlib import Path
import sys
import re

def build(source, target):
    starts=collections.Counter()
    with source.open() as handle:
        for line in handle:
            words=line.split()
            if len(words) >= 2:
                starts[tuple(words[:2])] += 1
    total=collections.Counter()
    best={}
    for pair,count in starts.most_common():
        for n in range(2,min(len(pair[0]), 9)+1):
            prefix=pair[0][:n]
            total[prefix]+=count
            best.setdefault(prefix, pair)
    with target.open('w') as out:
        for key,pair in sorted(best.items()):
            freq=starts[pair]
            value=' '.join(pair)
            if (freq < 24 or freq * 100 < total[key] * 38 or len(value) < len(key)+4
                    or not all(re.fullmatch(r"[^\W\d_]+",word) for word in pair)):
                continue
            print(key, value, freq*100//total[key], sep='\t',file=out)

if __name__ == '__main__':
    for lang in ('en','es','de','fr','pt'):
        build(Path(sys.argv[1])/(lang+'.train'),Path(sys.argv[2])/('start-'+lang+'.tsv'))
