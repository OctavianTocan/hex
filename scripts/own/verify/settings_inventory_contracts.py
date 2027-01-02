#!/usr/bin/env python3
"""Compare a fresh synthetic compiled Android schema inventory to the independently generated written guide.
No personal settings are read. Dynamic model/theme choices come from exact selected assets and are not download state.
"""
import argparse
import json
from pathlib import Path
import re
import zipfile

CATALOGS = ('themes/google.txt', 'themes/opencode.txt', 'themes/opencode-cli.txt', 'themes/popular.txt', 'themes/games.txt', 'models/own.txt')

def extract(apk, out):
    with zipfile.ZipFile(apk) as package:
        for name in CATALOGS:
            data = package.read('assets/' + name)
            if not data or len(data) > 2_000_000:
                raise ValueError(f'Unexpected catalog size: {name}')
            target = out / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
    print('Exact APK catalog assets extracted (theme/model names only, no weights or private data).')

def check(inventory, guide):
    actual = json.loads(inventory.read_text()); document = guide.read_text()
    written = {}; preset = []; expected_dynamic = {'look.theme', 'dictation.model', 'dictation.backup_model'}
    for line in document.splitlines():
        if not line.startswith('| `'): continue
        path, accepts, default, note = (item.strip() for item in line.strip('|').split('|', 3))
        path = path.strip('`'); default = default.strip('`')
        if path == 'press.preset':
            preset = re.findall(r'`"([^"]+)"`', accepts)
            assert 'except `popups`' in note and 'you also name wins' in note
            continue
        expanded = [path]
        if path.endswith('*'):
            assert 'For * write one of ' in note, path
            expanded = [path[:-1] + x for x in re.findall(r'`([^`]+)`', note.split('For * write one of ')[1])]
            assert len(expanded) > 1, path
        for key in expanded:
            assert key not in written, f'Duplicate written path {key}'
            written[key] = (accepts, default, note)
    rows = {r['path']:r for r in actual['settings']}
    assert len(rows) == len(actual['settings']), 'Duplicate compiled setting'
    assert set(rows) == set(written), f'Missing {sorted(set(rows)-set(written))}; extra {sorted(set(written)-set(rows))}'
    assert preset == actual['presets'], 'Preset names differ'
    for key, r in rows.items():
        accepts, default, note = written[key]; kind = r['kind']
        choices = re.findall(r'`"([^"]+)"`', accepts)
        if kind == 'flag': assert accepts == '`true` or `false`', key
        elif kind == 'number':
            m = re.fullmatch(r'(-?\d+) to (-?\d+)(?: (.*))?', accepts)
            assert m and list(map(int,m.groups()[:2])) == r['range'] and (m[3] or '') == r['unit'], key
        elif kind in ('choice','order') and key not in expected_dynamic:
            assert choices == r['choices'], f'{key}: {choices} != {r["choices"]}'
        elif key in expected_dynamic:
            assert 'guide shared from the app' in accepts and len(r['choices']) > 1 and len(set(r['choices'])) == len(r['choices']), key
        elif kind == 'own': assert accepts == r['says'] and not default and r['usual'] is None, key
        if default and not r['dynamic']:
            # Wildcard rows describe the special default of a specific named shape/finish.
            conditional = re.fullmatch(r'(\d+) \((\d+) for `([^`]+)`\)', default)
            if conditional: default = conditional[2] if key.endswith('.'+conditional[3]) else conditional[1]
            assert default == r['usual'], f'{key}: {default} != {r["usual"]}'
        assert all(m not in r.get('choices',[]) for m in r.get('manual',[])), key
    backup=rows['dictation.backup_model'];assert backup['choices']==['none','automatic']+rows['dictation.model']['choices'][1:] and backup['usual']=='"none"', 'Exact backup choices/default'
    for old, new in actual['retired'].items():
        assert old not in rows and new in rows and f'`{old}` is now part of `{new}`' in document, old
    for what, why in actual['manual']:
        assert f'- {what}: {why}.' in document, what
    assert 'supported model is not necessarily installed or downloaded' in document
    assert 'one unknown path or invalid value rejects the entire file' in document
    assert 'explicit settings override the preset irrespective of file order' in document
    print(f'{len(rows)} exact compiled concrete settings, matching independent written paths, types, choices/ranges/defaults; {len(actual["retired"])} retired mappings and {len(actual["manual"])} manual exclusions; {len(rows["look.theme"]["choices"])} theme and {len(rows["dictation.model"]["choices"])} speech selector choices including Automatic and {len(rows["dictation.backup_model"]["choices"])} backup choices including None (supported, not downloaded).')

if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--inventory', type=Path); p.add_argument('--guide', type=Path)
    p.add_argument('--apk', type=Path); p.add_argument('--extract-to', type=Path)
    a = p.parse_args()
    if a.apk and a.extract_to: extract(a.apk, a.extract_to)
    elif a.inventory and a.guide: check(a.inventory, a.guide)
    else: p.error('Choose --inventory/--guide or --apk/--extract-to')
