"""Train the offline phrase models from public text. See scripts/own/README.md for the inputs.
Pass a directory outside the checkout containing the compressed corpora. No private text is used.
"""
import bz2
import gzip
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import unicodedata

sources = dict(en="eng", es="spa", de="deu", fr="fra", pt="por")
word = re.compile(r"[^\W\d_]+(?:'[^\W\d_]+)*", re.UNICODE)
avoid = {"tom", "mary", "boston", "thomas", "tatoeba", "sami", "layla", "maria", "maría",
         "tokyo", "john", "australia", "toms", "tom's", "mary's", "alice", "french", "france"}
assets = Path(__file__).resolve().parents[2] / "android/app/src/main/assets"
work = Path(sys.argv[1]).resolve()

def lines(lang, people):
    with bz2.open(work / (sources[lang] + ".bz2"), "rt") as f:
        for line in f:
            _, _, text, author, *_ = line.split("\t")
            if author not in ("", r"\N"):
                people.add(author)
                yield text
    # Keep only reviewed human messages. Never include ids or other metadata.
    with gzip.open(work / "oasst2.gz", "rt") as f:
        for line in f:
            m = json.loads(line)
            if (m["lang"] == lang and m["review_result"] and not m["deleted"] and not m["synthetic"]
                and not any(m["labels"].get(k, {}).get("value", 0) > .15 for k in
                            ("spam", "pii", "not_appropriate", "sexual_content", "hate_speech", "violence", "toxicity"))):
                yield m["text"]

def clean(text, lang):
    text = unicodedata.normalize("NFC", text.replace("’", "'"))
    for chunk in re.split(r"[^'\w ]+", text):
        raw = chunk.split()
        if not 3 <= len(raw) <= 48:
            continue
        tokens = [w.lower() for w in raw]
        if any(w in avoid or not word.fullmatch(w) or len(w) > 24 for w in tokens):
            continue
        # Avoid learning names from examples. German nouns are capitalised.
        if lang != "de" and any(w[0].isupper() and w != "I" and not w.startswith("I'") for w in raw[1:]):
            continue
        yield " ".join(tokens)

def prepare(lang):
    seen = set()
    authors = set()
    with (work / f"{lang}.train").open("w") as train, (work / f"{lang}.dev").open("w") as dev, \
            (work / f"{lang}.held").open("w") as held:
        for text in lines(lang, authors):
            for chunk in clean(text, lang):
                key = hashlib.blake2b(chunk.encode(), digest_size=8).digest()
                if key in seen:
                    continue
                seen.add(key)
                dest = held if key[0] < 13 else dev if key[0] < 26 else train
                print(chunk, file=dest)
    (work / f"{lang}.authors").write_text("\n".join(sorted(authors)) + "\n")
    print(lang, len(seen), "distinct clauses", flush=True)

if __name__ == "__main__":
    if "--prepare" in sys.argv:
        from concurrent.futures import ProcessPoolExecutor
        with ProcessPoolExecutor(max_workers=4) as pool:
            list(pool.map(prepare, sources))
    else:
        for source, table, suffix in (("phrases", "phrases", "dat"), ("conversations", "dialog", "bin")):
            trainer = work / f"train-{source}"
            subprocess.run(["c++", "-std=c++17", "-O3", Path(__file__).with_name(source + ".cpp"),
                            "-o", trainer], check=True)
            for lang in sources:
                with (work / f"{lang}.train").open("rb") as f:
                    subprocess.run([trainer, assets / f"nets/{table}-{lang}.{suffix}"], stdin=f, check=True)
        credits = set()
        for lang in sources:
            credits.update((work / f"{lang}.authors").read_text().splitlines())
        (assets / "licenses/phrase-sources.txt").write_text(
            "Phrase model training data\n\n"
            "Tatoeba contributors, CC BY 2.0 FR. Sentences were filtered, normalised and aggregated into phrase counts.\n"
            "https://tatoeba.org/en/downloads\nhttps://creativecommons.org/licenses/by/2.0/fr/\n\n"
            "OpenAssistant contributors, OASST2, Apache 2.0 (see apache-2.0.txt). Reviewed messages were filtered, "
            "normalised and aggregated into phrase counts.\nhttps://huggingface.co/datasets/OpenAssistant/oasst2\n\n"
            "Tatoeba contributors by username\n" + ", ".join(sorted(credits, key=lambda a: (a.lower(), a))) + "\n")
