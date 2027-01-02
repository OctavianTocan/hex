#!/usr/bin/env python3
"""Bind reference-inspired choices to the exact production preview and safe routes."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];base=root/'android/app/src/main/java/ly/anoma/hex/own/anywhere'
read=lambda name:(base/(name+'.kt')).read_text()
w=read('AnywhereWindow');p=read('AnywherePreviewHost');look=read('AnywhereLook');g=read('AnywhereGesture');fan=read('AnywhereFan');opt=read('AnywhereOptions');settings=read('AnywhereSettings')
checks=[
 'bodyGlyph(R.drawable.h4x_brand_mark)' in w,
 'if(previewHost==null)windows.addView(view,p)' in w,
 'if(previewHost==null)windows.updateViewLayout(view,p)' in w,
 'if(previewHost==null)look.anchor(value)else previewAnchor=value' in w,
 'if(previewHost==null)look.reset()else previewAnchor=FloatingAnchor' in w,
 'PreviewWindow' in w and 'window.alpha=p.alpha;window.touches=p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE==0' in w,
 'AnywhereWindow(context,selection,{},this)' in p and 'sample.previewReplay()' in p,
 'AnywherePreviewHost(context){example=it}' in settings and 'AndroidView(factory={preview}' in settings,
 'RecorderLauncher' not in p and 'MediaProjection' not in p and 'startService' not in p,
 'moveWindow(root,params)' in w and 'if(!mounted||placed!=idle)' in w,
 'AnywhereMenuStyle.Bloom->AnywhereFan.open' in w and 'AnywhereMenuStyle.Arc->AnywhereFan.open' in w and 'AnywhereMenuStyle.Dial->AnywhereFan.dial' in w,
 'fun dial(area:Area,body:Box' in fan and 'return Plan(union(listOf(panel,body)),body,cells,panel,cells.isEmpty())' in fan,
 'mayMark=markOnHold' in g and 'mode = if(mayMark)Mode.Marking else Mode.Moving' in g,
 'look.holdStyle.marks(expanded)' in w and 'fun marks(expanded:Boolean)=expanded||this==QuickSelect' in opt,
 'saved.getString("holdStyle",null)}?:AnywhereHoldStyle.Move' in look,
 'AnywhereSelection.eligible(body,targets,x,y)' in w and 'if(action!=null)commit(action)else collapse()' in w,
 'val hit=progress>=.22f&&effect>=.30f' in w and 'maximumObscuringOpacityForTouch' in w,
 'look.closeMotion.profile?:look.motionStyle' in w and 'look.selectMotion.profile?:look.motionStyle' in w,
 'morphRotation()' in w and 'profiles' not in p,
 'icon.setBounds' in w and 'icon.draw(canvas)' in w and 'val handoff=if(progress>=.22f&&effect>=.30f)progress else 0f' in w,
 'ValueAnimator.areAnimatorsEnabled()' in w and 'isPowerSaveMode!=true' in w,
 'AnywhereMotionStyle.entries.forEach' in settings and 'AnywhereMotionOverride.entries.forEach' in settings and 'AnywhereMorphStyle.entries.forEach' in settings,
 'example?.let{chosen->Label' in settings,
 'fun previewReplay(){if(previewHost!=null' in w,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
labels=set(__import__('re').findall(r'R.string.(anywhere_[a-z_]+)',opt))
for lang in ('values','values-es'):
 e=ET.parse(root/f'android/app/src/main/res/{lang}/anywhere.xml').getroot();assert labels<={x.attrib['name'] for x in e}
print(f'{len(checks)} actual source bindings, {len(labels)} paired EN/ES choice labels. Real interactive Android render and input tests remain separate.')
