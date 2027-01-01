#!/usr/bin/env python3
"""Source path inventory for the IME's grouped settings, not a rendered test."""
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[3]
JAVA=ROOT/'android/app/src/main/java/ly/anoma/hex'
def read(rel): return (JAVA/rel).read_text()
menu=read('keyboard/SpeechMenu.kt')
surface=read('keyboard/MenuSettingsSurface.kt')
arrange=read('own/keyboard/ArrangePage.kt')
tools=read('own/keyboard/BarTools.kt')
view=read('keyboard/KeyboardView.kt')
base='02cc7472d610e27d3f0c940e8fb2574704052539'
def old(rel):
    p='android/app/src/main/java/ly/anoma/hex/'+rel
    return subprocess.check_output(['git','show',base+':'+p],cwd=ROOT,text=True)

# The set of actual settings writes, native action routes and independent
# functional panels must survive. No mock replacement of a real action.
writes=[
    'prefs.style = value','prefs.language = value','ime.nextEnglish = null',
    'prefs.recentLanguages = DictationLanguage.recorded(prefs.recentLanguages, value)',
    'ime.nextEnglish = english','prefs.clean = !prefs.clean','prefs.translation = !prefs.translation',
    'f.popups = !f.popups','f.haptics = !f.haptics',
    'close(); showVolumePanel()','close(); ime.collapseKeys()','close(); ime.nextIme()',
]
for token in writes:
    assert old('keyboard/SpeechMenu.kt').count(token)==menu.count(token)==1 or (
        token=='ime.nextEnglish = null' and old('keyboard/SpeechMenu.kt').count(token)==menu.count(token)==2
    ), token

for name in ['Clipboard','Edit','Grammar','Rewrite','PostReview','Accents','Arrange','Style','Language','NextDictation','Feedback']:
    assert 'Page.'+name in menu
for token in ['clipboard.fill()', 'edit.fill()', 'grammar.fill(body, { show(Page.Grammar) }, close)',
              'rewrite.fill()', 'post.draw(ime.postTake)', 'arrange.leave()', 'rewrite.leave()', 'grammar.leave()',
              'if(page==Page.PostReview){close();return}','ime.abandonPostReview()',
              'if (direct) close() else showAt(toolParent,toolParentScroll)']:
    assert token in menu, token
# Existing availability-filter and tool-dispatch source is unchanged.
block=lambda s:s[s.index('    companion object {'):s.index('/** The tools in the top bar')]
assert block(tools)==block(old('own/keyboard/BarTools.kt'))
assert view==old('keyboard/KeyboardView.kt')
assert menu.count('BarTool.now(ime, compact = false, all = true)')==2
assert 'tools.take(4)' in menu and 'tools.forEach { tool ->' in menu
assert 'dispatch(BarTool.Settings)' in menu and 'toolParent = if (page == Page.Tools) Page.Tools else Page.Home' in menu
assert 'enabled = prefs.translatable' in menu and 'enabled = cleanSupported' in menu
assert 'post { if (page == next && isShown) scrollTo(0,offset) }' in menu
for token in ['rounded(R.color.sheet,SettingsMetrics.CARD_RADIUS)', 'minimumHeight = dp(if (checked != null) SettingsMetrics.SWITCH_ROW else 48)',
        'if (enabled) {','isAccessibilityHeading = true','"android.widget.Switch"',
        'info.isChecked = (checked ?: selected) == true','PhoneLook.color(context,id)',
        'KeyLook(context).icon(icon)','title.paint.measureText','orientation = if (stack) VERTICAL else HORIZONTAL']:
    assert token in surface,token

# Arrangement preserves the existing drafts, one save on exit, opt-in and
# accessible move callbacks; measure and drag use the SAME columns/row pitch.
for token in ['editing = !on; again()', 'look.arrange(tools, order, on)',
              'ime.mainExecutor.execute', 'tile.setOnClickListener { place(tool, tool !in shown, Int.MAX_VALUE) }',
              'R.id.arrange_earlier', 'R.id.arrange_later','tile.requestRectangleOnScreen',
              'inner/across','i % across * wide','i / across * tall','line * across',
              'val midX = fingerX - grabX + wide / 2f','coerceIn(0, across - 1)']:
    assert token in arrange,token
assert 'if (held != null && (nextAcross != across || width != this.width)) drop()' in arrange
assert 'tile.measure(cell,MeasureSpec.makeMeasureSpec(tall,MeasureSpec.EXACTLY))' in arrange
metrics=read('SettingsSurface.kt')
for name,value in [('CARD_RADIUS',18),('INSET',16),('SWITCH_WIDTH',44),('SWITCH_HEIGHT',26),('SWITCH_PADDING',3),('SWITCH_THUMB',20),('SWITCH_ROW',56)]:
    assert f'const val {name} = {value}' in metrics
    assert f'SettingsMetrics.{name}' in surface

# Finite integer geometry mirror of the now shared column arithmetic,
# no Android layout, input or drag timing claim.
cases=0
for inner in range(1,1201):
    for font_tenths in range(10,24):
        across=max(1,min(5,int(inner/(82*font_tenths/10))))
        wide=inner//across
        if not wide: continue
        for index in range(16):
            left=index%across*wide
            row=index//across
            assert 0<=left and left+wide<=inner
            assert row*across+max(0,min(across-1,int((left+wide/2)/wide)))==index
            cases+=1

# Every new visible label and plural is present, ordinary locale coverage.
res=ROOT/'android/app/src/main/res'
def strings(locale):
    p=res/locale/'keyboard_menu_settings.xml'
    return {n.attrib['name']:n for n in ET.parse(p).getroot()}
a,b=strings('values'),strings('values-es')
assert a.keys()==b.keys()
def sig(n): return sorted(re.findall(r'%(?:\d+\$)?[a-zA-Z]',''.join(n.itertext())))
assert {k:sig(v) for k,v in a.items()}=={k:sig(v) for k,v in b.items()}
print("Existing write/action paths:",len(writes),"; all 16 tool identities and actual route filter unchanged")
print("Responsive arrangement integer geometry cases:",cases)
print("New EN/ES resources:",len(a),"; source-only, no rendered/runtime claim")
