"""Builds assets/packs/packs.tsv from scripts/own/packs/*.txt and checks every entry.

Usage: python3 -I scripts/own/packs.py [--try SENTENCES.txt LANG]

A source has `name:`, `group:`, `lang:` (* when left out) and `near:` lines, and `asks: 1` when all of it needs a `near` word, as names that
are words too do. Then come entries split by semicolons:
    written                  its own spelling: "github" becomes "GitHub"
    written<heard|heard      and what a speech model writes for it
    keep: a, b               a line of its own: phrases that stay, although a shorter entry fits into them
    heard=written            a pair whose result is not the entry itself
    written<                 only near one of the pack's `near` words, whatever the checks say
Anything that is ordinary speech too is marked to need a `near` word: decided here by h4x's own word model, so a list
can't quietly rewrite normal sentences. The lists are h4x's own work; names belong to their owners."""
import json
import re
import struct
import sys
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'android/app/src/main/assets'
TOKEN = re.compile(r"[^\W_]+(?:['’][^\W_]+)*")
# Web and mail addresses stay as they are.
ADDRESS = re.compile(r'\S*(?:://|@)\S*|www\.\S+', re.I)
MOST = 6
READ = {'common', 'comun_es'}
REACH = 25


class Model:
    """Reads an .hextm: how common a word is and which words follow each other, in nats."""
    def __init__(self, lang):
        d = self.d = (ASSETS / f'typing/{lang}.hextm').read_bytes()
        i = self.i = lambda at: struct.unpack_from('<i', d, at)[0]
        self.n, pairs, _, alphabet = i(8), i(12), i(16), i(20)
        chars = {d[28 + 8 * k + 4]: chr(i(28 + 8 * k)) for k in range(alphabet)}
        starts = 28 + 8 * alphabet
        self.uni = starts + 4 * (self.n + 1)
        self.rows = (self.uni + self.n + 3) & -4
        self.seconds = self.rows + 4 * (self.n + 1)
        self.bi = self.seconds + 4 * pairs
        blob = self.bi + pairs
        self.id = {}
        for w in range(self.n):
            self.id[''.join(chars[c] for c in d[blob + i(starts + 4 * w):blob + i(starts + 4 * w + 4)])] = w
        self.caps = {}
        for line in (ASSETS / f'typing/{lang}.capitals').read_text().splitlines():
            word, share = line.split('\t')
            self.caps[word] = int(share)

    def cost(self, word):
        w = self.id.get(word)
        return 99 if w is None else self.d[self.uni + w] * .125

    def pair(self, a, b):
        a, b = self.id.get(a), self.id.get(b)
        if a is None or b is None:
            return False
        return any(self.i(self.seconds + 4 * k) == b for k in range(self.i(self.rows + 4 * a), self.i(self.rows + 4 * a + 4)))


def key(text):
    return [unicodedata.normalize('NFC', t.lower()).replace('’', "'") for t in TOKEN.findall(text)]


def parse(path):
    pack = {'id': path.stem, 'lang': '*', 'near': [], 'rows': [], 'terms': []}
    for line in path.read_text().splitlines():
        head = re.match(r'(name|group|lang|near|keep|asks): (.*)', line)
        if head and head[1] == 'keep':
            # Right as it is, although a shorter entry would fit into it.
            pack['keep'] = [k.strip() for k in head[2].split(',')]
            continue
        if head:
            pack[head[1]] = [w.strip().lower() for w in head[2].split(',')] if head[1] == 'near' else head[2]
            continue
        for entry in filter(None, (e.strip() for e in line.split(';'))):
            written, asked, heards = entry.partition('<')
            written = written.strip()
            if '=' in written:
                heard, written = (x.strip() for x in written.split('=', 1))
                pack['rows'].append((written, heard, False))
                continue
            pack['terms'].append(written)
            pack['rows'].append((written, None, bool(asked) and not heards))
            for heard in filter(None, (h.strip() for h in heards.split('|'))):
                said, pair, result = heard.partition('=')
                pack['rows'].append((result.strip() if pair else written, said.strip(), False))
    return pack


def build():
    models = {lang: Model(lang) for lang in ('en', 'es')}
    packs, wrong = [], []
    for path in sorted((Path(__file__).parent / 'packs').glob('*.txt')):
        pack = parse(path)
        rows = {}
        for written, heard, forced in pack['rows']:
            own = heard is None
            tokens = key(written if own else heard)
            if own:
                # A small word is right as it is, and a sign that the key loses ("C++") can't be told from the word without it.
                if written == written.lower() and not re.search(r"[-'’]|[^\x00-\x7f]", written) or re.search(r'^\W|\W$|[+#@&()/]', written):
                    continue
            if not tokens or len(tokens) > MOST:
                wrong.append((pack['id'], written, heard, 'nothing to hear' if not tokens else 'too long')); continue
            if not own and written == heard:
                wrong.append((pack['id'], written, heard, 'changes nothing')); continue
            target = key(written)
            if not own and len(tokens) < len(target) and target[:len(tokens)] == tokens:
                wrong.append((pack['id'], written, heard, 'the start of its own result')); continue
            asks = [models[pack['lang']]] if pack['lang'] in models else list(models.values())
            # 0 anywhere, 1 with a related word nearby, 2 with two: a name that is an ordinary word in small letters.
            near = max(int(forced), int(pack.get('asks', 0)))
            for m in asks:
                if len(tokens) == 1:
                    # A name that is nearly always one may get its capital anywhere.
                    if own:
                        # "Sem", "Poe" and "Apu" are names as well as initials.
                        if len(tokens[0]) <= 4 and written.upper() == written and re.search('[aeiou]', tokens[0]):
                            near = max(near, 1)
                        near = max(near, 2 if m.cost(tokens[0]) < 99 and m.caps.get(tokens[0], 0) < 80 else 0)
                    else:
                        near = max(near, int(m.cost(tokens[0]) < 13.5))
                else:
                    costs = [m.cost(t) for t in tokens]
                    said = all(m.pair(a, b) for a, b in zip(tokens, tokens[1:]))
                    if max(costs) < 11 and (len(tokens) == 2 or said) or said and max(costs) < 13:
                        near = max(near, 2 if own else 1)
            # Mix-ups are wrong in every sentence and were read one by one: they have no field of their own to ask for.
            if not pack['near']:
                if near and pack['id'] not in READ:
                    if own:
                        continue
                    wrong.append((pack['id'], written, heard, 'ordinary words, and no subject to ask for')); continue
                near = 0
            k = ' '.join(tokens)
            if k in rows and rows[k][0] != written:
                wrong.append((pack['id'], written, heard, f'already {rows[k][0]}')); continue
            rows[k] = (written, max(near, rows.get(k, ('', 0))[1]))
        for right in pack.get('keep', []):
            rows[' '.join(key(right))] = (right, 0)
        pack['rules'] = rows
        packs.append(pack)
    return packs, wrong


class Index:
    """The same as VocabularyPacks.Index in Kotlin."""
    def __init__(self, packs, lang):
        self.rules = {}
        # As a pack for just this language writes a word, one for all of them leaves it.
        right = {' '.join(key(w)) for p in packs if p['lang'] == lang for w in [*p['terms'], *(w for w, _ in p['rules'].values())]}
        for p in packs:
            if p['lang'] not in ('*', lang):
                continue
            for k, (written, near) in p['rules'].items():
                if p['lang'] != lang and k in right:
                    continue
                self.rules.setdefault(k, {}).setdefault(written, []).append((set(p['near']), near))

    def pick(self, k, around):
        found = self.rules.get(k)
        if not found:
            return None
        sure, close = [], []
        for written, needs in found.items():
            score = len(set().union(*(n for n, _ in needs)) & around)
            if score and score >= min(least for _, least in needs):
                close.append((score, written))
            elif any(least == 0 for _, least in needs):
                sure.append(written)
        if close:
            best = max(s for s, _ in close)
            top = [w for s, w in close if s == best]
            return top[0] if len(top) == 1 else None
        return sure[0] if len(sure) == 1 else None

    def apply(self, text):
        for _ in range(MOST):
            new = self.once(text)
            if new == text:
                break
            text = new
        return text

    def once(self, text):
        toks = [(m.start(), m.end(), unicodedata.normalize('NFC', m[0].lower()).replace('’', "'")) for m in TOKEN.finditer(text)]
        addresses = [m.span() for m in ADDRESS.finditer(text)]
        out, copied, i = [], 0, 0
        while i < len(toks):
            hit = None
            for n in range(min(MOST, len(toks) - i), 0, -1):
                if any(text[toks[k][1]:toks[k + 1][0]].strip(' \t') not in ('', '-') and text[toks[k][1]:toks[k + 1][0]] != '.' for k in range(i, i + n - 1)):
                    continue
                if any(toks[i][0] < b and toks[i + n - 1][1] > a for a, b in addresses):
                    continue
                words = [t[2] for t in toks[i:i + n]]
                around = {t[2] for t in toks[max(0, i - REACH):i] + toks[i + n:i + n + REACH]}
                w = self.pick(' '.join(words), around)
                tail = ''
                if w is None and words[-1].endswith("'s"):
                    w = self.pick(' '.join(words[:-1] + [words[-1][:-2]]), around)
                    tail = text[toks[i + n - 1][1] - 2:toks[i + n - 1][1]]
                if w is not None:
                    hit = (n, w, tail); break
            if not hit:
                i += 1; continue
            n, w, tail = hit
            a, b = toks[i][0], toks[i + n - 1][1]
            if text[a:b].replace('’', "'") == w + tail.replace('’', "'"):
                i += n; continue
            if text[a].isupper() and w[0].islower() and w[1:] == w[1:].lower():
                w = w[0].upper() + w[1:]
            out += [text[copied:a], w, tail]
            copied = b; i += n
        return ''.join(out) + text[copied:]


if __name__ == '__main__':
    packs, wrong = build()
    for w in wrong:
        print('WRONG', *w)
    if len(sys.argv) == 4:
        index = Index(packs, sys.argv[3])
        n = 0
        for line in open(sys.argv[2]):
            line = line.rstrip('\n'); n += 1
            new = index.apply(line)
            if new != line:
                print(f'{line}\n  -> {new}')
            assert index.apply(new) == new, ('not settled', line, new, index.apply(new))
        print(n, 'sentences')
        sys.exit()
    if wrong:
        sys.exit(1)
    unsettled = 0
    for lang in ('en', 'es'):
        index = Index(packs, lang)
        for p in packs:
            for k, (written, _) in p['rules'].items():
                # In Spanish an English pack only brings names: its small words may well have a Spanish form.
                if p['lang'] == lang or p['lang'] == '*' and (lang == 'en' or written != written.lower()):
                    settled = index.apply(written + ' ' + ' '.join(p['near'][:3]))
                    if not settled.startswith(written):
                        print('WRONG', p['id'], written, 'becomes', settled); unsettled += 1
                    once = index.apply(k + ' ' + ' '.join(p['near'][:3]))
                    if index.apply(once) != once:
                        print('WRONG', p['id'], once, 'becomes', index.apply(once)); unsettled += 1
    if unsettled:
        sys.exit(1)
    lines = ['# Made by scripts/own/packs.py. P id lang group name; N near words; T terms to know while typing; heard, written, needs near.']
    total = near = 0
    for p in packs:
        lines.append('\t'.join(['P', p['id'], p['lang'], p['group'], p['name']]))
        if p['near']:
            lines.append('N\t' + ' '.join(k for w in p['near'] for k in key(w)))
        lines.append('T\t' + '\t'.join(dict.fromkeys(p['terms'])))
        for k, (written, asks) in p['rules'].items():
            lines.append(f"{k}\t{written}\t{int(asks)}"); total += 1; near += asks > 0
        print(p['id'], p['lang'], len(dict.fromkeys(p['terms'])), 'terms', len(p['rules']), 'rules', sum(a > 0 for _, a in p['rules'].values()), 'need context')
    out = ASSETS / 'packs/packs.tsv'
    out.parent.mkdir(exist_ok=True)
    out.write_text('\n'.join(lines) + '\n')
    print(len(packs), 'packs', sum(len(set(p['terms'])) for p in packs), 'terms', total, 'rules', near, 'need context', out.stat().st_size, 'bytes')
