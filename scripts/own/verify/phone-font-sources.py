#!/usr/bin/env python3
"""Bounded source / immutable font artifact check; no Android runtime or network."""
import argparse
import hashlib
import pathlib
import re
import struct
import xml.etree.ElementTree as ET

root = pathlib.Path(__file__).resolve().parents[3]
source = root / 'android/app/src/main/java/ly/anoma/hex'
resources = root / 'android/app/src/main/res'
read = lambda file: (source / file).read_text()


def sfnt(file):
    data = file.read_bytes()
    u16 = lambda at: struct.unpack_from('>H', data, at)[0]
    u32 = lambda at: struct.unpack_from('>I', data, at)[0]
    tables = {data[at:at + 4].decode(): (u32(at + 8), u32(at + 12)) for at in range(12, 12 + 16 * u16(4), 16)}
    cmap = tables['cmap'][0]
    subtables = [cmap + u32(at + 4) for at in range(cmap + 4, cmap + 4 + 8 * u16(cmap + 2), 8) if u16(at) == 0 or u16(at) == 3]
    def contains(cp):
        for at in subtables:
            if u16(at) == 12:
                for g in range(at + 16, at + 16 + u32(at + 12) * 12, 12):
                    first, last, glyph = u32(g), u32(g + 4), u32(g + 8)
                    if first <= cp <= last and glyph + cp - first: return True
            elif u16(at) == 4 and cp <= 0xffff:
                count = u16(at + 6) // 2
                ends = at + 14
                starts = ends + 2 * count + 2
                deltas = starts + 2 * count
                offsets = deltas + 2 * count
                for i in range(count):
                    if u16(starts + i * 2) <= cp <= u16(ends + i * 2):
                        delta = u16(deltas + i * 2)
                        offset = u16(offsets + i * 2)
                        glyph = cp if not offset else u16(offsets + i * 2 + offset + 2 * (cp - u16(starts + i * 2)))
                        if glyph and (glyph + delta) & 0xffff: return True
        return False
    return data, tables, contains, u16, u32


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--assets',type=pathlib.Path,required=True,help='Exact upstream downloaded fonts, not committed to APK')
    args = p.parse_args()
    base = args.assets
    pinned = read('own/appearance/FontDownloads.kt')
    registry = read('own/appearance/KeyFont.kt')
    picker = read('own/appearance/FontPickerPage.kt')
    page = read('own/appearance/AppearancePage.kt')
    backend = read('speech/ModelStore.kt')
    # Each supported face is an actual pinned immutable font, not a substitute.
    assets = [('font_publicsans.ttf',(100,900)),('font_calsanstextui.ttf',(400,700)),('font_openrunde_regular.otf',400),('font_openrunde_medium.otf',500),('font_openrunde_semibold.otf',600),('font_openrunde_bold.otf',700)]
    glyphs = set('ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789áéíóúüñÁÉÍÓÚÜÑ¡¿ ')
    for name, weight in assets:
        data, tables, has, u16, u32 = sfnt(base / name)
        sha = hashlib.sha256(data).hexdigest()
        assert sha in pinned and f'{len(data)}L' in pinned, name
        assert all(has(ord(char)) for char in glyphs), (name, [char for char in glyphs if not has(ord(char))])
        if isinstance(weight,tuple):
            axis = tables['fvar'][0]
            axes = axis + u16(axis + 4)
            assert data[axes:axes + 4] == b'wght' and (u32(axes + 4) >> 16) == weight[0] and (u32(axes + 12) >> 16) == weight[1]
        else:
            assert u16(tables['OS/2'][0] + 4) == weight
        print(f'{name}: {len(data)} bytes, SHA-256 {sha}, {len(glyphs)}/{len(glyphs)} keyboard/Spanish glyphs')
    # Exact ownership and UI contracts: source inspection, not proof of Android execution.
    assert len(re.findall(r'FontDownload\.(PublicSans|OpenRunde|CalSansTextUI)\)', registry)) == 3
    assert 'private val resumeInForeground: Boolean = true' in backend
    assert 'resumeInForeground = false' in pinned and 'onReady = { FontAvailability.changed() }' in pinned
    assert pinned.count('it.store.download(context)') == 1 and picker.count('font.download.download(context)') == 1
    assert 'requested = font to chosen' in picker and 'chosen != pending.second' in picker and 'pendingState == FontStatus.Installed' in picker
    assert 'component.store.verified(context) ?: return null' in pinned and 'build(component,file,component.weight ?: 400) == null' in pinned
    assert '?: Google.typeface(context,Google.nearest(weight))' in registry
    assert 'FontPickerPage(Modifier.fillMaxWidth().weight(1f), font)' in page and 'FontChoice(' not in page
    assert 'LookPart.Fonts) ly.anoma.hex.own.LookPart.Letters' in read('HexSettings.kt')
    assert 'R.string.own_font -> LookPart.Fonts' in read('SettingsIndex.kt')
    assert 'it.smart == null && it.download == null' in picker and 'it.smart != null' in picker
    def strings(path):
        return {e.attrib['name']: e.text or '' for e in ET.parse(path).getroot()}
    en, es = [strings(resources / directory / 'phone_fonts.xml') for directory in ('values','values-es')]
    assert en.keys() == es.keys()
    assert all(re.findall(r'%\d+\$[ds]|%%', en[k]) == re.findall(r'%\d+\$[ds]|%%', es[k]) for k in en)
    assert set(re.findall(r'R.string.(fonts_\w+|phone_fonts_\w+)', picker)) <= en.keys()
    assert all((root / 'android/app/src/main/assets/licenses' / name).read_bytes() == (base / name).read_bytes() for name in ('open-runde-ofl.txt','public-sans-license.md','public-sans-ofl.txt','cal-sans-ofl.txt'))
    for suffix in ('ttf','otf'):
        for file in (root / 'android/app/src/main').glob(f'**/*.{suffix}'):
            assert file.name not in {name for name, _ in assets}
    print(f'{len(en)}/{len(es)} localized label keys; exact source gates passed (no Android compile/device evidence).')


if __name__ == '__main__':
    main()
