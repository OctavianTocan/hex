"""Recover consecutive training clauses without joining across held-out text.

Usage: python3 scripts/own/dialog/documents.py DATA DEST
DATA has the same public sources and splits as phrases.py. Multiple clauses
from one message are separated by a period token. Keep raw text out of assets.
"""
from collections import Counter
import gzip
import json
from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from phrases import clean, sources, work

dest = Path(sys.argv[2])
dest.mkdir(exist_ok=True, parents=True)
# When a clause is repeated, assign it to its first occurrence only.
seen = {lang: set() for lang in sources}
threads = {lang: [] for lang in sources}
with gzip.open(work / 'oasst2.gz', 'rt') as source:
    for line in source:
        m = json.loads(line)
        lang = m['lang']
        if (lang not in threads or not m['review_result'] or m['deleted'] or m['synthetic']
                or any(m['labels'].get(k, {}).get('value', 0) > .15 for k in
                       ('spam', 'pii', 'not_appropriate', 'sexual_content', 'hate_speech', 'violence', 'toxicity'))):
            continue
        rows = list(clean(m['text'], lang))
        if len(rows) > 1:
            threads[lang].append(rows)
for lang in sources:
    allowed = set((work / f'{lang}.train').read_text().splitlines())
    used = seen[lang]
    docs = clauses = 0
    with (dest / f'{lang}.docs').open('w') as stream:
        for rows in threads[lang]:
            group = []
            for row in rows + [None]:
                if row in allowed and row not in used:
                    group.append(row)
                    used.add(row)
                elif group:
                    print(' . '.join(group), file=stream)
                    clauses += len(group)
                    docs += 1
                    group = []
        for line in (work / f'{lang}.train').open():
            if line.rstrip() not in used:
                stream.write(line)
    print(lang, 'training clauses', len(allowed), 'links to earlier clauses', clauses - docs, flush=True)
    del allowed
