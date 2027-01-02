#!/usr/bin/env python3
"""Audit the production Android drawable inventory, actual secondary call routes, and optional override.
This is source coverage, not an Android render assertion. Run separately from the normal signer.
"""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[3]
BASE = ROOT / 'android/app/src/main/java/ly/anoma/hex'
DRAW = ROOT / 'android/app/src/main/res/drawable'
ANDROID = '{http://schemas.android.com/apk/res/android}'
MAPPING = BASE / 'own/appearance/PhoneIcons.kt'
OWN_FAMILIES = ('ic_phone_', 'ic_open_', 'ic_solid_')
# These exact OS Quick Settings tile resources are deliberately monochrome
# semantic action glyphs, not keyboard icon-family candidates. Verify their
# actual OS-only use below, not an arbitrary prefix exclusion.
SYSTEM_TILES = {'ic_tile_anywhere','ic_tile_annotate','ic_tile_dictate','ic_tile_meeting'}


def associations(source):
    pairs = re.findall(r'R\.drawable\.(ic_[a-z0-9_]+)\s+to\s+R\.drawable\.(ic_phone_[a-z0-9_]+)', source)
    mapping = dict(pairs)
    assert len(mapping) == len(pairs), 'duplicate semantic icon in phone index'
    return mapping


def inventory():
    owned = set()
    for path in BASE.rglob('*.kt'):
        if path == MAPPING or path.name == 'KeyLook.kt':
            continue
        for name in re.findall(r'R\.drawable\.(ic_[a-z0-9_]+)', path.read_text()):
            if not name.startswith(OWN_FAMILIES):
                owned.add(name)
    for name in SYSTEM_TILES:
        assert (DRAW / (name + '.xml')).is_file()
        calls=[line for path in BASE.rglob('*.kt') for line in path.read_text().splitlines() if 'R.drawable.'+name in line]
        assert calls and all('Icon.createWithResource' in line for line in calls),(name,calls)
    return owned-SYSTEM_TILES


def check_map(mapping, owned):
    assert owned <= mapping.keys(), f'unmapped actual icon: {sorted(owned - mapping.keys())}'
    for source, target in mapping.items():
        assert (DRAW / (source + '.xml')).is_file(), source
        vector = ET.parse(DRAW / (target + '.xml')).getroot()
        assert vector.tag == 'vector', target
        assert vector.attrib[ANDROID+'viewportWidth'] == vector.attrib[ANDROID+'viewportHeight'] == '24', target
        assert vector.attrib[ANDROID+'width'] == vector.attrib[ANDROID+'height'] == '24dp', target
        assert any(p.attrib.get(ANDROID+'pathData') for p in vector.iter('path')), target
    # Similar-looking but different operations must not silently share a single glyph.
    for identities in [
        ('ic_tools','ic_own_show_tools','ic_own_show_words'),
        ('ic_action_go','ic_action_next','ic_action_previous'),
        ('ic_clipboard','ic_paste','ic_copy'),
        ('ic_own_play','ic_own_pause','ic_own_stop'),
        ('ic_own_anywhere','ic_own_meeting','ic_own_audio_attachment','ic_own_annotate','ic_own_read'),
        ('ic_shift','ic_shift_on','ic_caps_lock'),
        ('ic_own_select','ic_own_all'),
        ('ic_mic','ic_own_mic_off'),
    ]:
        assert len({mapping[x] for x in identities}) == len(identities), identities


def secondary_routes(overrides=None):
    overrides = overrides or {}
    required = {
        'keyboard/FloatingSurface.kt': ('PhoneGlyphView(context,R.drawable.ic_own_dictate)', 'PhoneGlyphView(context,R.drawable.ic_cancel)', 'FinishIcon(context,R.drawable.ic_check)', 'PhoneGlyphView(context,R.drawable.ic_own_collapse)'),
        'keyboard/AudioAttachmentBar.kt': ('PhoneGlyphView(context,icon)', '.show(if (playing) R.drawable.ic_own_pause else R.drawable.ic_own_play)', 'R.drawable.ic_own_audio_share'),
        'keyboard/ReadBar.kt': ('PhoneGlyphView(context)', 'pauseIcon.show(if (paused) R.drawable.ic_own_play else R.drawable.ic_own_pause)'),
        'keyboard/ClipboardPage.kt': ('PhoneGlyphView(context,R.drawable.ic_own_more)', 'contentDescription = s(R.string.clip_actions)', 'holding = if (held) null else item.text; redraw()'),
        'keyboard/PlaneHoneycomb.kt': ('glyph=if(look.phoneIcons && page.enter.label==null) actionIcon(page.enter.action) else null', 'ime.engine.enter()', 'actionColors(it,page)'),
        'own/anywhere/AnywhereWindow.kt': ('PhoneGlyphView(context,action.icon)', 'private fun bodyGlyph(semantic:Int)=PhoneGlyphView(context,semantic)', 'PhoneGlyphView(context,action.icon)'),
        'own/annotate/AnnotatePen.kt': ('PhoneGlyphView(context,R.drawable.ic_own_annotate)', 'PhoneGlyphView(context,R.drawable.ic_undo)', 'PhoneGlyphView(context,R.drawable.ic_delete)', 'micIcon.show(if(told.micMuted())R.drawable.ic_own_mic_off else R.drawable.ic_mic)'),
        'own/meeting/MeetingBar.kt': ('PhoneGlyphView(context,R.drawable.ic_own_stop)', 'pauseIcon.show(if (live?.manual == true) R.drawable.ic_own_play else R.drawable.ic_own_pause)'),
        'own/recording/RecorderDock.kt': ('PhoneGlyphView(context,R.drawable.ic_cancel)', 'PhoneGlyphView(context,R.drawable.ic_own_stop)', 'pauseIcon.show(if(manual)R.drawable.ic_own_play else R.drawable.ic_own_pause)', 'semanticIndicator=icon;val resolved=icon?.let(iconLook::phoneIcon)', 'indicator(semanticIndicator)'),
        'own/keyboard/ExpressiveButton.kt': ('context.getDrawable(KeyLook(context).phoneIcon(icon))',),
        'own/keyboard/BarTools.kt': ('KeyLook(context).icon(icon)', 'toolTile(context, tool.icon, tool.title'),
        'own/keyboard/EditingRow.kt': ('look.icon(tool.icon)',),
        'own/keyboard/PillMiddle.kt': ('look.icon(if (worded) R.drawable.ic_own_show_tools else R.drawable.ic_own_show_words)',),
        'keyboard/StripView.kt': ('host.paints.icon(part.kind.icon)', 'host.paints.icon(glyph)'),
        'keyboard/PlaneRows.kt': ('caps.paints.icon(when (action)', 'R.drawable.ic_action_previous', 'R.drawable.ic_action_next'),
        'own/appearance/PreviewRails.kt': ('look.icon(id,icons,phone)', 'if(id==R.drawable.hex_mark)id'),
        'own/appearance/KeyPicture.kt': ('painterResource(symbol(if(page.shifted)R.drawable.ic_shift_on else R.drawable.ic_shift))','painterResource(symbol(R.drawable.ic_delete))','painterResource(symbol(R.drawable.ic_enter))'),
        'own/settings/BarPage.kt': ('look.phoneIcon(R.drawable.ic_own_grip)','look.icon(icon(tool))'),
        'own/settings/VoicesPage.kt': ('iconLook.phoneIcon(if (playing) R.drawable.ic_own_stop else R.drawable.ic_own_play)',),
        'own/appearance/PhoneGlyphView.kt': ('PhoneIcons.resolve(semantic, saved.getBoolean(KeyLook.PHONE_ICONS, false))', 'registerOnSharedPreferenceChangeListener(changed)', 'unregisterOnSharedPreferenceChangeListener(changed)', 'if (key == null || key == KeyLook.PHONE_ICONS) render()', 'if (next != painted)'),
        'own/appearance/KeyLook.kt': ('var phoneIcons by setting(PHONE_ICONS, false)', 'const val PHONE_ICONS = "phoneIcons"', 'PhoneIcons.resolve(drawable, phoneIcons)', 'if(phone)PhoneIcons.get(drawable)else null'),
    }
    n = 0
    for path, facts in required.items():
        text = overrides.get(path, (BASE / path).read_text())
        for fact in facts:
            assert fact in text, f'missing actual route {path}: {fact}'
            n += 1
    # No raw view image assignments left in keyboard/keyboard-owned secondary panels.
    # The intentionally platform-owned notification/Tiles/autofill surfaces use their system API instead.
    for path in BASE.rglob('*.kt'):
        text = overrides.get(str(path.relative_to(BASE)), path.read_text())
        for line in text.splitlines():
            if 'setImageResource(' not in line or 'R.drawable.ic_' not in line:
                continue
            assert any(r in line for r in ('look.icon(', 'paints.icon(', 'host.paints.icon(', 'phoneIcon(', 'KeyLook(context).icon(')), f'raw semantic image assignment: {path.name}: {line}'
    return len(required), n


def main():
    source = MAPPING.read_text(); mapping = associations(source); owned = inventory()
    check_map(mapping, owned)
    assert 'fun resolve(drawable:Int, enabled:Boolean)=if(enabled) drawn[drawable] ?: drawable else drawable' in source
    files, routes = secondary_routes()
    # Negative controls are local mutation of data/source strings, never source writes or app actions.
    missing = mapping.copy(); missing.pop('ic_own_audio_share')
    try:
        check_map(missing, owned)
    except AssertionError as error:
        assert 'ic_own_audio_share' in str(error)
    else:
        raise AssertionError('missing secondary share glyph escaped coverage')
    path = 'own/anywhere/AnywhereWindow.kt'; bypass = (BASE/path).read_text().replace('PhoneGlyphView(context,action.icon)','ImageView(context)')
    try:
        secondary_routes({path:bypass})
    except AssertionError as error:
        assert 'missing actual route' in str(error)
    else:
        raise AssertionError('raw secondary menu bypass escaped route coverage')
    print(f'{len(owned)} actual semantic identities mapped, {len(set(mapping.values()))} distinct original family resources, {files} production callers / {routes} route obligations; 2 negative controls detected. Explicit system notification/Tiles, brand marks, actual characters and third-party resources are not restyled.')

if __name__ == '__main__':
    main()
