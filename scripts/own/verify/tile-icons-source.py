#!/usr/bin/env python3
"""Check all actual Quick Settings registrations and distinct monochrome icons, no system/device access."""
from pathlib import Path
import xml.etree.ElementTree as ET
import re
r=Path(__file__).resolve().parents[3]
a=r/'android/app/src/main'
ns='{http://schemas.android.com/apk/res/android}'
services={}
for service in ET.parse(a/'AndroidManifest.xml').findall('.//service'):
 if any(action.attrib.get(ns+'name')=='android.service.quicksettings.action.QS_TILE' for action in service.findall('.//action')):
  services[service.attrib[ns+'name']]=service.attrib
expected={
 '.own.AnywhereTile':('ic_tile_anywhere','anywhere_title'),
 '.own.MeetingTile':('ic_tile_meeting','meeting'),
 '.own.AnnotateTile':('ic_tile_annotate','annotate'),
 '.QuickDictationTile':('ic_tile_dictate','quick_tile'),
}
assert services.keys()==expected.keys()
vectors=set()
for service,(icon,label) in expected.items():
 attr=services[service]
 assert attr[ns+'icon']=='@drawable/'+icon and attr[ns+'label']=='@string/'+label
 assert attr[ns+'permission']=='android.permission.BIND_QUICK_SETTINGS_TILE'
 assert attr[ns+'exported']=='true'
 v=ET.parse(a/'res/drawable'/f'{icon}.xml').getroot()
 assert all(v.attrib[ns+k]==value for k,value in [('width','24dp'),('height','24dp'),('viewportWidth','24'),('viewportHeight','24')])
 signature=tuple(p.attrib[ns+'pathData'] for p in v.findall('path'))
 assert len(signature)>=1 and signature not in vectors
 vectors.add(signature)
 for p in v.findall('path'):
  for field in ('fillColor','strokeColor'):
   if ns+field in p.attrib:assert p.attrib[ns+field]=='#FFFFFF'
  assert re.search(r'[a-zA-Z]',p.attrib[ns+'pathData'])
assert services['.QuickDictationTile'][ns+'enabled']=='false'
for file,klass,icon in [
 ('own/anywhere/AnywhereService.kt','AnywhereTile','ic_tile_anywhere'),
 ('own/meeting/MeetingTile.kt','MeetingTile','ic_tile_meeting'),
 ('own/annotate/AnnotateTile.kt','AnnotateTile','ic_tile_annotate'),
 ('QuickDictation.kt','QuickDictationTile','ic_tile_dictate'),
]:
 text=(a/'java/ly/anoma/hex'/file).read_text()
 assert f'Icon.createWithResource(this@{klass},R.drawable.{icon})' in text
for file,icon in [('own/anywhere/AnywhereSettings.kt','ic_tile_anywhere'),('QuickDictation.kt','ic_tile_dictate')]:
 text=(a/'java/ly/anoma/hex'/file).read_text()
 assert 'requestAddTileService(' in text and re.search(r'Icon.createWithResource\(context,\s*R.drawable.'+icon+r'\)',text)
print('Four existing tiles only, four distinct monochrome 24dp vectors, four listening assignments, two request-add icon routes; labels, permissions, Quick Dictation disabled default preserved. Source check only.')
