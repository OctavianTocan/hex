"""Whether an app and its native libraries still find each other once names were shortened and unused code was taken out: every
function that C++ calls by name is in the app, and every native function of the app is in a library.
    native_names.py APP.apk DEXDUMP"""
import pathlib, re, subprocess, sys, tempfile, zipfile

apk, dexdump = sys.argv[1:]
cpp = pathlib.Path(__file__).resolve().parents[3] / 'android/app/src/main/cpp'
mine = 'Lly/anoma/hex/'
have, native, exported = set(), set(), set()
with tempfile.TemporaryDirectory() as folder, zipfile.ZipFile(apk) as package:
    for name in package.namelist():
        if name.endswith('.dex'):
            path = package.extract(name, folder)
            owner = method = None
            for line in subprocess.Popen([dexdump, path], stdout=subprocess.PIPE, text=True, errors='replace').stdout:
                if m := re.match(r"\s+#\d+\s+: \(in (L.*;)\)", line): owner, method = m[1], None
                elif m := re.match(r"\s+name\s+: '(.*)'", line): method = m[1]
                elif m := re.match(r"\s+type\s+: '(.*)'", line): kind = m[1]
                elif (m := re.match(r"\s+access\s+: 0x[0-9a-f]+ \((.*)\)", line)) and owner and method:
                    if 'ABSTRACT' not in m[1]: have.add((method, kind))
                    if 'NATIVE' in m[1] and owner.startswith(mine): native.add((owner[1:-1], method))
        elif name.startswith('lib/'):
            table = subprocess.run(['readelf', '--dyn-syms', '-W', package.extract(name, folder)], capture_output=True, text=True).stdout
            exported |= set(re.findall(r'\bJava_\w+', table))
if not native or not exported: sys.exit('Nothing was read from the app.')
wrong = []
for file in [*cpp.glob('*.cpp'), *cpp.glob('*.h'), *cpp.glob('ears/app/*.cpp')]:
    for name, kind in re.findall(r'Get(?:Static)?MethodID\([^;]*?"([^"]+)",\s*"([^"]+)"\)', file.read_text(errors='replace')):
        if (name, kind) not in have: wrong.append(f'{file.name} calls {name}{kind}, which is not in the app (proguard-rules.pro)')
mangle = lambda text: ''.join(c if c.isascii() and c.isalnum() else {'/': '_', '_': '_1'}.get(c, f'_0{ord(c):04x}') for c in text)
for owner, method in sorted(native):
    if not any(one == (want := f'Java_{mangle(owner)}_{mangle(method)}') or one.startswith(want + '__') for one in exported):
        wrong.append(f'{owner}.{method} is in no library')
if wrong: sys.exit('\n'.join(wrong))
print(f'{len(native)} native functions and what they call back are all there.')
