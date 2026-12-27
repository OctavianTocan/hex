"""Reconstruct prior clauses of each reviewed public message for the held-out benchmark."""
import gzip
import json
from pathlib import Path
import sys
from contextlib import ExitStack
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from phrases import clean, sources, work

dest = Path(sys.argv[2])
split = sys.argv[3] if len(sys.argv) > 3 else "held"
if split not in ("dev", "held"):
    raise ValueError(split)
with ExitStack() as stack:
    held = {k:set((work / (k + "." + split)).read_text().splitlines()) for k in sources}
    files = {k:stack.enter_context((dest / (k + "." + split + ".drafts")).open("w")) for k in sources}
    with gzip.open(work / "oasst2.gz", "rt") as source:
        for line in source:
            m = json.loads(line)
            lang = m["lang"]
            if (lang not in files or not m["review_result"] or m["deleted"] or m["synthetic"]
                or any(m["labels"].get(k, {}).get("value", 0) > .15 for k in
                       ("spam", "pii", "not_appropriate", "sexual_content", "hate_speech", "violence", "toxicity"))):
                continue
            previous = ""
            for row in clean(m["text"],lang):
                if row in held[lang] and len(previous.split()) >= 16 and row not in previous:
                    print(previous, row, sep="\t", file=files[lang])
                    held[lang].remove(row)
                previous = (previous + row + ". ")[-2048:]
