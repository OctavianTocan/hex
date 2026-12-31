"""Whether h4x reads a settings file as TOML says: every text made of a few of TOML's pieces, read by the app's own code and by
Python's tomllib.
    toml.py CLASSPATH JAVA PIECES
CLASSPATH is the file run.sh wrote. What h4x takes must mean the same to tomllib, and what only one of them takes must be one of the
differences named below."""
import collections, itertools, multiprocessing, os, re, subprocess, sys, tempfile, tomllib

classpath, java, length = open(sys.argv[1]).read().strip(), sys.argv[2], int(sys.argv[3])
PARTS = os.cpu_count() * 3 // 4
SETS = {  # what stands before the pieces, the pieces, and how many more than asked
    'whole files': ('', ['a', 'b', '.', '=', '[', ']', '"', "'", '\n', ' ', '#', '1', 'true', ',', '\\'], 0),
    'values': ('a=', ['1', '0', '-', '+', '_', 'e', '.', 'true', 'x', '"', "'", '[', ']', ',', '{', '}', '\n', ' ', '#', '\\', ':'], 0),
    'text': ('a="', ['\\', 'u', 'U', '0041', '00', 'D800', '+041', 'n', '"', "'", '\n', '\t', 'é', '😀', '\x7f', '\x00', '\r'], 0),
}
# h4x is stricter: these need a kind of value that settings don't have.
MORE = re.compile(r'''\[\[|\{|"""|\'\'\'|0[xob]|[0-9_][.eE]|\d-\d|\d:\d|inf|nan''')


def plain(text):
    return ''.join(c if c.isascii() and c.isalnum() else ''.join(f'%{unit:x};' for unit in units(c)) for c in text)


def units(c):
    raw = c.encode('utf-16-be', 'surrogatepass')
    return [int.from_bytes(raw[i:i + 2], 'big') for i in range(0, len(raw), 2)]


class Other(Exception):
    pass


def flat(table, before=''):
    for key, value in table.items():
        path = before + key
        if isinstance(value, dict): yield from flat(value, path + '.')
        elif isinstance(value, bool): yield f'{plain(path)}=b{str(value).lower()}'
        elif isinstance(value, int):
            if not -2 ** 63 <= value < 2 ** 63: raise Other
            yield f'{plain(path)}=i{value}'
        elif isinstance(value, str): yield f'{plain(path)}=s{plain(value)}'
        elif isinstance(value, list) and all(isinstance(one, str) for one in value): yield f'{plain(path)}=l' + ','.join(map(plain, value))
        else: raise Other


def ours(folder, before, pieces, size, part):
    write = lambda name, text: open(os.path.join(folder, name), 'w', newline='', encoding='utf-8').write(text) and os.path.join(folder, name)
    return subprocess.Popen([java, '-Xmx1g', '-XX:+UseSerialGC', '-cp', classpath, 'ly.anoma.hex.verify.Settings', 'texts',
        write('pieces', '\x01'.join(pieces)), write('before', before) or os.path.join(folder, 'before'), str(size), str(part), str(PARTS)], stdout=subprocess.PIPE, text=True, encoding='utf-8')


def compare(name, size, part, folder):
    before, pieces, _ = SETS[name]
    kinds, wrong = collections.Counter(), []
    run = ours(folder, before, pieces, size, part)
    for at in itertools.product(range(len(pieces)), repeat=size):
        if (at[0] * len(pieces) + (at[1] if size > 1 else 0)) % PARTS != part: continue
        text = before + ''.join(pieces[i] for i in at)
        line = run.stdout.readline().rstrip('\n')
        try: other = '+' + ' '.join(sorted(flat(tomllib.loads(text))))
        except Other: other = '?'
        except tomllib.TOMLDecodeError as problem: other, why = '-', str(problem)
        kind = None
        if line == other: kind = 'the same'
        elif line == '-' and other == '?': kind = 'a kind of value settings don’t have'
        elif line == '-' and re.search(r'\\[ex]', text): kind = 'an escape that only TOML 1.1 has'
        elif line == '-' and MORE.search(text): kind = 'written in a way settings don’t have'
        elif line.startswith('+') and other == '-':
            if '\r' in text.replace('\r\n', '\n') or re.search('[\x00-\x08\x0b-\x1f\x7f]', text): kind = 'h4x also takes control characters'
            elif re.search('Cannot (overwrite|declare|mutate)|Trailing comma|Unescaped', why) and 'Cannot' in why: kind = 'h4x also takes a section and a value of one name'
        if kind is None:
            wrong.append((text, line, other)); kind = 'WRONG'
        kinds[kind] += 1
    if run.stdout.readline() or run.wait(): wrong.append(('', 'the two lists differ in length', ''))
    return kinds, wrong


def main():
    from concurrent.futures import ProcessPoolExecutor
    kinds, wrong = collections.Counter(), []
    with tempfile.TemporaryDirectory(dir=os.path.dirname(os.path.abspath(sys.argv[1]))) as folder, ProcessPoolExecutor(PARTS, multiprocessing.get_context('fork')) as pool:
        jobs = []
        for number, (name, (_, _, more)) in enumerate(SETS.items()):
            for size in range(1, length + more + 1):
                for part in range(PARTS):
                    os.makedirs(own := os.path.join(folder, f'{number}-{size}-{part}')); jobs.append(pool.submit(compare, name, size, part, own))
        for job in jobs:
            k, w = job.result(); kinds += k; wrong += w
    for kind, count in kinds.most_common(): print(f'{count:>10} {kind}')
    seen = set()
    for text, line, other in sorted(wrong, key=lambda one: (len(one[0]), one[0])):
        key = (line[:1], other[:1], re.sub('[ab1 ]', '', text)[:4])
        if key in seen: continue
        seen.add(key); print(f'WRONG {text!r}: h4x {line}, tomllib {other}')
    sys.exit(bool(wrong))


if __name__ == '__main__': main()
