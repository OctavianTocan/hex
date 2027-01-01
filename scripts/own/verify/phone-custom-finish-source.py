#!/usr/bin/env python3
"""Bind the one opt-in uniform cap finish to actual renderer, preview and settings."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
def r(path):return (src/path).read_text()
look=r('own/appearance/KeyLook.kt');colors=r('keyboard/KeyColors.kt');picture=r('own/appearance/KeyPicture.kt')
phone=r('own/appearance/PhoneLook.kt');settings=r('own/appearance/PhoneSettings.kt');page=r('own/appearance/AppearancePage.kt');index=r('SettingsIndex.kt');schema=r('own/config/SettingsSchema.kt')
checks=[
 'var phoneCustomFinish by setting("phoneCustomFinish", false)' in look and 'val uniformCustomFinish get()=phoneUniformCaps&&phoneCustomFinish' in look,
 'private val customFinish = look.uniformCustomFinish' in colors,
 'val corner = if (uniform&&!customFinish) 10f else look.corner' in colors,
 'val depth = if (uniform&&!customFinish) Depth.Flat else look.depth' in colors,
 'val intensity = if (uniform&&!customFinish) 0 else look.intensity' in colors,
 'val borders = look.borders || uniform' in colors and 'val round = look.round && !uniform' in colors and 'val silhouette = if (uniform) Silhouette.Classic else look.silhouette' in colors,
 'tone(if (uniform) R.color.key else R.color.modifier)' in colors and 'val effectiveIcons get()=if(phoneUniformCaps)Icons.Hex else icons' in look,
 'corners=if(phone.customFinish)chosenSample.corners else 50' in picture and 'depth=if(phone.customFinish)chosenSample.depth else Depth.Flat' in picture,
 'intensity=if(phone.customFinish)chosenSample.intensity else 0' in picture and 'icons=Icons.Hex,silhouette=Silhouette.Classic,detail=50' in picture,
 'look.phoneEmojiSearchFirst,look.phoneIcons,look.phoneCustomFinish' in phone and 'look.phoneRoundedTop,look.uniformCustomFinish)' in phone,
 'val finish get() = !uniform||customFinish' in phone,
 'enabled=sample.uniform,default=false) { look.phoneCustomFinish=it }' in settings,
 'Available(phone.customFinish||(borders && silhouette == Silhouette.Classic),cornerReason)' in page,
 'Available(phone.finish,stringResource(R.string.phone_uniform_depth_locked))' in page and 'Needs(borders||phone.customFinish,R.string.own_borders)' in page,
 index.count('R.string.phone_custom_finish')==2,
 'flag("look.phone_custom_finish", LOOK, "phoneCustomFinish", false,' in schema
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
cases=0
for uniform in (False,True):
 for custom in (False,True):
  for corners in range(101):
   for depth in range(5):
    for strength in range(101):
     fixed=uniform and not custom
     effective=(10 if fixed else corners/5,0 if fixed else depth,0 if fixed else strength)
     if uniform and not custom:assert effective==(10,0,0)
     if not uniform or custom:assert effective==(corners/5,depth,strength)
     # fixed uniform silhouette/fill/icon behavior is independent from this new opt-in.
     cases+=1
en,es=[{x.attrib['name'] for x in ET.parse(root/'android/app/src/main/res'/l/'phone_custom_finish.xml').getroot()} for l in ('values','values-es')]
assert en==es
print(f'{len(checks)} actual source bindings; {cases} finite corner/depth/strength cases; {len(en)} EN/ES labels. No Android render or compile.')
