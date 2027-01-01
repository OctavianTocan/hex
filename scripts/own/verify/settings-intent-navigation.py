#!/usr/bin/env python3
"""Bind the settings-intent ledger to the actual page tree and generated schema.
This is a finite source structure check, not an Android render or proof of behavior.
No device or personal preference values are read.
"""
from pathlib import Path
import csv
import re

root = Path(__file__).resolve().parents[3]
source = root / 'android/app/src/main/java/ly/anoma/hex'
page_file = source / 'SettingsPages.kt'
hex_file = source / 'HexSettings.kt'
index_file = source / 'SettingsIndex.kt'
map_file = root / 'docs/own/settings-intent-map.tsv'
guide = root / 'skills/h4x-settings/references/settings.md'

# Parent hierarchy is the same code used to build search breadcrumbs. Root groups are the same
# settingsGroups() used by the home index; each canonical root has exactly one such group.
def check(page_text, ledger, source_text, index_text):
    body, rest = page_text.split('    val parent get() = when (this) {', 1)
    pages = set(re.findall(r'\b([A-Z][A-Za-z]+)\(R\.string\.\w+\)', body))
    parents = {}
    parent_text, groups = rest.split('internal fun settingsGroups', 1)
    for child_text, parent in re.findall(r'^\s*([A-Z][A-Za-z]+(?:,\s*[A-Z][A-Za-z]+)*)\s*->\s*([A-Z][A-Za-z]+)', parent_text, re.M):
        for child in map(str.strip, child_text.split(',')):
            assert child not in parents, child
            assert child in pages and parent in pages, (child, parent)
            parents[child] = parent
    group_roots = re.findall(r'Page\.([A-Z][A-Za-z]+)', groups.split('/** A dictation style')[0])
    assert len(group_roots) == len(set(group_roots)), 'Duplicate root destination'
    assert all(p in pages and p not in parents for p in group_roots)
    group_roots = set(group_roots)
    for page in pages - {'Home'}:
        chain = [page]
        while chain[-1] in parents:
            p = parents[chain[-1]]
            assert p not in chain, f'Parent cycle: {chain}'
            chain.append(p)
        assert chain[-1] in group_roots | {'Vocabulary'}, (page, chain)
    for page, parent in {'Model':'Writing','RecognitionAdvanced':'Model','Styles':'DictationOutput','DictationOutput':'Dictation',
                         'DictationContext':'Dictation','Scene':'Dictation','FloatingAppearance':'Dictation','Live':'Scene',
                         'PredictionModel':'Writing','GrammarModel':'Writing','RewriteModel':'Writing','VoiceModels':'Writing','Learning':'Vocabulary','BarTools':'Bar','KeyArrangement':'Keyboard'}.items():
        assert parents.get(page) == parent, f'{page} belongs to {parent}'
    assert {'Recorders','Voices','Anywhere'} <= group_roots
    assert 'settingsGroups(BuildConfig.BUILD_TYPE == "own", feedback)' in index_text
    assert 'groups.firstOrNull { parents.first() in it.pages }?.title' in index_text
    assert 'history.lastOrNull()?.let { Page.valueOf(it) } ?: page.parent' in source_text
    # Every mapped stable path or wildcard family must route to an existing drawn page.
    written = [re.match(r'\| `([^`]+)`', line)[1] for line in guide.read_text().splitlines() if line.startswith('| `')]
    path_keys = [row['setting path'] for row in ledger]
    assert len(path_keys) == len(set(path_keys)) and set(path_keys) == set(written), 'Setting path inventory differs'
    rendered = set()
    for branch in re.findall(r'^\s*((?:Page\.[A-Z][A-Za-z]+)(?:,\s*Page\.[A-Z][A-Za-z]+)*)\s*->', source_text, re.M):
        rendered.update(re.findall(r'Page\.([A-Z][A-Za-z]+)', branch))
    assert pages <= rendered, f'No render for {pages-rendered}'
    for row in ledger:
        assert row['page'] in rendered and row['reason'], row
    for dest in ['Recorders','FloatingAppearance','DictationOutput','DictationContext','RecognitionAdvanced','KeyArrangement','BarTools','Learning','PredictionModel','GrammarModel','VoiceModels']:
        assert f'open(Page.{dest})' in source_text, f'No contextual route to {dest}'
    assert 'R.string.phone_icons' in index_text and 'LookPart.Phone' in index_text
    return len(pages),len(ledger),len(group_roots)

if __name__ == '__main__':
    rows = list(csv.DictReader(map_file.open(), delimiter='\t'))
    blob = page_file.read_text(); ui = hex_file.read_text(); index = index_file.read_text()
    pages, settings, roots = check(blob, rows, ui, index)
    for title, invalid_blob, invalid_rows in [
        ('one missing setting', blob, rows[:-1]),
        ('orphan recognition', blob.replace('RecognitionAdvanced -> Model','RecognitionAdvanced -> Writing'), rows),
    ]:
        try: check(invalid_blob, invalid_rows, ui, index)
        except AssertionError: pass
        else: raise AssertionError(f'Negative control passed: {title}')
    print(f'{settings} exact documented paths and wildcard families mapped, {pages} actual pages, {roots} unique root destinations; two negative controls rejected. Source structure, not runtime.')
