#!/usr/bin/env python3
"""Writes the skill's list of settings from the app's own (own/config/SettingsSchema.kt). Run it after changing a setting."""
import pathlib, re, sys

root = pathlib.Path(__file__).resolve().parents[2]
code = root / 'android/app/src/main/java/ly/anoma/hex'
files = {p: p.read_text() for p in sorted(code.rglob('*.kt'))}
schema = files[code / 'own/config/SettingsSchema.kt']
body = schema[schema.index('private fun build('):]


def plain(name):
    return re.sub(r'([a-z0-9])([A-Z])', r'\1_\2', name).lower()


def split(text, generics=True):
    """The parts between the commas that stand outside of any bracket or string."""
    parts, depth, quoted, part = [], 0, False, ''
    for i, c in enumerate(text):
        if c == '"' and text[i - 1:i] != '\\': quoted = not quoted
        if not quoted and c in ('([{<' if generics else '([{'): depth += 1
        if not quoted and c in (')]}>' if generics else ')]}') and text[i - 1:i + 1] != '->': depth -= 1
        if not quoted and depth < 0: break
        if c == ',' and depth == 0 and not quoted: parts.append(part.strip()); part = ''
        else: part += c
    return parts + [part.strip()] if part.strip() else parts


enums = {}
def enum(name):
    if name not in enums:
        for text in files.values():
            found = re.search(r'^(?:internal |private )?enum class ' + name + r'\b[^{]*\{', text, re.M)
            if not found: continue
            rest = re.sub(r'/\*.*?\*/|//[^\n]*', '', text[found.end():found.end() + 40000], flags=re.S)
            # Up to the ; that ends the entries, or the closing bracket.
            depth, end = 0, 0
            for end, c in enumerate(rest):
                if c in '({[': depth += 1
                if c in ')}]': depth -= 1
                if depth < 0 or c == ';' and depth == 0: break
            enums[name] = [(m[1], m[0]) for m in (re.match(r'(\w+).*', p, re.S) for p in split(rest[:end], generics=False)) if m]
            break
        else: sys.exit('No enum ' + name)
    return enums[name]
def names(name): return [plain(n) for n, _ in enum(name)]
def strings(name): return [re.search(r'\("([^"]*)"', whole)[1] for _, whole in enum(name)]


def number(text):
    """A number, a range or a constant of the app."""
    text = text.strip()
    if re.fullmatch(r'-?\d+', text): return int(text)
    if '..' in text and '(' not in text: return tuple(number(t) for t in text.split('..'))
    if text == 'HoldDelay.Custom.millis.toInt()': return number('KeyboardMetrics.HOLD_MS')
    owner, name = text.split('.')
    for source in files.values():
        for start in re.finditer(r'(?:object|class) ' + owner + r'\b', source):
            found = re.search(r'val ' + name + r'(?::\s*\w+)?\s*=\s*([\w.\-]+)', source[start.start():])
            if found: return number(found[1].removesuffix('L'))
    sys.exit('No constant ' + text)


def takes(text):
    """What a value may be, in words, and its names in the order they are stored."""
    if (m := re.match(r'(percent|millis)\((.*)\)$', text)):
        low, high = number(m[2]); return f'{low} to {high} ' + ('percent' if m[1] == 'percent' else 'milliseconds'), None
    if (m := re.match(r'Takes\.Number\((.*),\s*"(.*)"\)$', text)):
        low, high = number(m[1]); return f'{low} to {high}' + (' ' + m[2] if m[2] else ''), None
    if (m := re.match(r'(?:named|numbered)<(\w+)>\(\)$', text)): return None, names(m[1])
    if (m := re.match(r'options\((.*)\)$', text)): return None, [t.strip('"') for t in split(m[1])]
    if 'Themes.plain' in text: return 'a theme’s id. The guide shared from the app lists them', None
    if 'Models.AUTOMATIC_BACKUP' in text: return '`"none"`, `"automatic"` or a speech model’s id. The guide shared from the app lists them', None
    if 'Models.all' in text: return '`"automatic"` or a speech model’s id. The guide shared from the app lists them', None
    if 'TwoLanguages.all' in text:
        return None, ['automatic', 'none'] + re.findall(r'"(\w+)"', re.search(r'val all = listOf\((.*?)\)', files[code / 'own/keyboard/TwoLanguages.kt'])[1])
    if 'WordMove.entries' in text: return None, ['none' if n == 'still' else n for n in names('WordMove')]
    if 'Spoken.entries' in text: return None, ['automatic'] + ['nb' if k == 'no' else k for k in strings('Spoken')]
    if 'SmartFont.entries' in text: return None, ['none'] + strings('SmartFont')
    if 'DictationLanguage.entries' in text: return None, ['automatic'] + strings('DictationLanguage')
    if 'writers' in text: return None, ['automatic'] + [n for n in names('Writer') if 'filter' not in text or n != 'loqira']
    if 'Takes.Order(AnywhereAction.recorders' in text:
        source = files[code / 'own/anywhere/AnywhereLook.kt']
        excluded = re.search(r'val recorders get\(\) = entries\.filter \{ it != (\w+) \}', source)
        if not excluded: sys.exit('Unrecognized Anywhere recording shortcut subset')
        selected = [n for n in names('AnywhereAction') if n != plain(excluded[1])]
        return 'a list, in order, of ' + ', '.join(f'`"{n}"`' for n in selected) + '. What is left out is hidden', None
    if (m := re.match(r'Takes\.Order\((\w+)\.entries', text)): return 'a list, in order, of ' + ', '.join(f'`"{n}"`' for n in names(m[1])) + '. What is left out is hidden', None
    if (m := re.match(r'Takes\.Choice\((\w+)\.entries\.associate \{ (plain\()?it\.key', text)): return None, [plain(k) if m[2] else k for k in strings(m[1])]
    if (m := re.match(r'Takes\.Choice\(mapOf\((.*)\)\)$', text)): return None, re.findall(r'"(\w+)" to', m[1])
    if text == 'Takes.Flag': return '`true` or `false`', None
    if (m := re.match(r'Takes\.Own\("([^"]*)"', text)): return m[1], None
    sys.exit('What does this take? ' + text)


def usual(text, options):
    if text in ('true', 'false'): return text
    if text == 'null': return f'"{options[0]}"'
    if options:
        if text.isdigit(): return f'"{options[int(text)]}"'
        if text.startswith('"'): return f'"{text.strip(chr(34)) or "automatic"}"'
        name = text.split('.')[1]
        owner = text.split('.')[0]
        if text.endswith('.key'): return f'"{dict(zip([n for n, _ in enum(owner)], options))[name]}"'
        return f'"{plain(name)}"'
    if text == 'GoogleThemes.PHONE': return '"phone"'
    if text in ('""', 'Signature.DEFAULT_TEXT'): return ''
    if text.startswith('if ('): return '50 (100 for `capsule`)' if 'Capsule' in text else '50 (0 for `flat`)'
    return str(number(text))


rows = []
calls = list(re.finditer(r'\b(flag|number|choice|Setting)\((?=")', body))
for call in calls:
    kind = call[1]
    parts = split(body[call.end():])
    path = parts[0]
    if kind == 'flag': what, value, rest = 'Takes.Flag', parts[3], parts[4:]
    else: what, value, rest = parts[3], parts[4], parts[5:]
    note = next((p[1:-1].replace('\\"', '"') for p in rest if p.startswith('"')), '')
    dynamic = any(p.startswith('now =') for p in rest) and kind in ('Setting', 'choice') and not value.endswith(('.name', '.key')) and value != '0'
    if '" + ' in path:
        prefix = path.split('"')[1]
        ends = {'look.shape_detail.': names('Silhouette'), 'look.finish_strength.': names('Depth'), 'sounds.level.': strings('Pressed'),
                'sounds.dictation_level.': strings('SoundCue'), 'haptics.feel.': names('Tap'),
                'grammar.check.': re.findall(r'R\.string\.grammar_(\w+)', ' '.join(re.findall(r'to listOf\((.*?)\)', files[code / 'own/writing/GrammarSettings.kt'], re.S)))}[prefix]
        path, note = prefix + '*', (note + '. ' if note else '') + 'For * write one of ' + ', '.join(f'`{e}`' for e in ends)
    else: path = path.strip('"')
    said, options = takes(what)
    said = said or ', '.join(f'`"{o}"`' for o in options)
    rows.append((path, said, '"none"' if path == 'dictation.backup_model' else '' if dynamic else usual(value, options), note))

presets = re.findall(r'^    \w+\("(\w+)", R\.string\.press_\w+, R', files[code / 'own/motion/PressPreset.kt'], re.M)
rows.insert(next(i for i, r in enumerate(rows) if r[0].startswith('press.')), ('press.preset', ', '.join(f'`"{p}"`' for p in presets), '',
            'Sets every other `press` value except `popups`. One you also name wins'))
if len({r[0] for r in rows}) != len(rows): sys.exit('A path is here twice')

out = ['# Every h4x setting a file can change', '', 'Made by `scripts/own/settings-reference.py` from `SettingsSchema.kt`. Don’t edit it by hand.', '',
       '“Usual” is what a fresh install has. It says nothing about what somebody has now.']
manual = re.search(r'val byHand = listOf\((.*?)\n    \)', schema, re.S)[1]
retired = re.search(r'val moved = mapOf\(([^\n]*?)\)', schema)[1]
notes = re.findall(r'"([^"\n]+)" to "([^"\n]+)"', manual)
replacements = re.findall(r'"([^"\n]+)" to "([^"\n]+)"', retired)
out += ['', '## Import rules', '',
        '`format = 1` is required. Only explicitly named settings change; one unknown path or invalid value rejects the entire file. A press preset supplies its eight values, except the independent `press.popups` switch; explicit settings override the preset irrespective of file order.',
        '', 'Theme and dictation model ids depend on the exact build. The in-app shared guide lists available choices; a supported model is not necessarily installed or downloaded. Changing the selector never grants Android permissions or installs a model by itself.',
        '', '## Only by hand', '']
out += [f'- {what}: {why}.' for what, why in notes]
out += ['', '## Retired paths', '']
out += [f'- `{old}` is now part of `{new}`; use the replacement instead.' for old, new in replacements]
section = None
for path, said, value, note in rows:
    here = path.split('.')[0]
    if here != section: out += ['', f'## [{here}]', '', '| Setting | Takes | Usual | Notes |', '|---|---|---|---|']; section = here
    out.append(f'| `{path}` | {said} | {f"`{value}`" if value and "(" not in value else value} | {note} |')
target = root / 'skills/h4x-settings/references/settings.md'
rendered = '\n'.join(out) + '\n'
if sys.argv[1:] == ['--check']:
    if not target.is_file() or target.read_text() != rendered:
        sys.exit('Settings reference is stale. Run scripts/own/settings-reference.py and commit the regenerated guide.')
    print(len(rows), 'settings match the generated reference')
elif sys.argv[1:]:
    sys.exit('Usage: scripts/own/settings-reference.py [--check]')
else:
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(rendered)
    print(len(rows), 'settings written')
