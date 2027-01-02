#!/usr/bin/env python3
"""Bind the actual Android pen gesture and caption lifecycle to their compiled replay state."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
d=root/'android/app/src/main/java/ly/anoma/hex/own/annotate'
pen=(d/'AnnotatePen.kt').read_text();ink=(d/'AnnotateInk.kt').read_text();caption=(d/'AnnotateCaption.kt').read_text()
handle=(d.parent/'recording/RecordingOverlay.kt').read_text()
checks=[
 'private val hold=MomentaryPen(' in pen and 'hold.hold(SystemClock.uptimeMillis(),canHold())' in pen,
 'canHold()=opened&&dock.expanded&&pen.isShown&&pen.isEnabled&&!told.paused()' in pen,
 'barKey(context,penIcon,VoiceShape.Scallop) {out(sheet.ink==null);dock.collapse()}' in pen,
 'view.parent?.requestDisallowInterceptTouchEvent(true)' in pen and 'pen.parent?.requestDisallowInterceptTouchEvent(false)' in pen,
 'hold.owner(id)' in pen and 'heldPointer=event.getPointerId(0)' in pen,
 'MotionEvent.ACTION_POINTER_DOWN->cancelHeld()' in pen and 'MotionEvent.ACTION_CANCEL->cancelHeld()' in pen,
 'event.flags and MotionEvent.FLAG_CANCELED!=0)cancelHeld()' in pen,
 'MomentaryPen.Release.Tap->view.performClick()' in pen,
 'MomentaryPen.Release.PutAway->{sheet.ink?.finishHeld();out(false);dock.collapse()}' in pen,
 'if(retract){out(false);dock.collapse()}' in pen,
 'if(!expanded&&hold.owned){val retract=hold.armed;resetHold();if(retract)out(false)}' in pen,
 'if(told.paused())out(false)' in pen and 'turned=screen;out(false)' in pen and 'resetHold();sheet.ink?.cancelStroke();sheet.ink=null;AnnotateLink.draws(null)' in pen,
 'pen.removeCallbacks(holdArm)' in pen and 'hold.reset();heldPointer=-1' in pen,
 'outside={if(!hold.armed)dock.collapse()}' in pen,
 pen.count('LayoutParams.FLAG_SPLIT_TOUCH')==2,
 'if(!momentary)pill.post{move(0,0)}' in pen and 'if(!momentary)options.visibility' in pen,
 'ink.heldMove(event,index,' in pen and 'area.contains(px.toInt(),py.toInt())&&!box.contains(px.toInt(),py.toInt())' in pen,
 'if(fromHold)return' in ink and 'if(line!=null&&(!fromHold||finger!=event.getPointerId(index)))return' in ink,
 'getHistoricalPressure(index,i)' in ink and 'event.getRawX(index),event.getRawY(index)' in ink,
 'if(!allowed(px,py))' in ink and 'if(fromHold)finishStroke(line?.last?.at?:began)' in ink,
 'visibility = if (now == null) GONE else VISIBLE' in ink,
 'holdArm' not in handle and 'move((event.rawX-x0).roundToInt()' in handle,
 'injectInputEvent' not in pen+ink and 'dispatchGesture' not in pen+ink,
 'lifetime.update(text,SystemClock.uptimeMillis())' in caption and 'lifetime.text(now)' in caption,
 'ValueAnimator.areAnimatorsEnabled()' in caption and 'view.animate().alpha(0f).setDuration(lifetime.expiresAt-now)' in caption,
 'main.removeCallbacks(fade);main.removeCallbacks(retire);hide()' in caption and 'fun close(){clear()}' in caption,
 'FLAG_NOT_TOUCHABLE' in caption and 'alpha=minOf(.72f,maximum*.9f)' in caption and 'Rect.intersects(next,dock)' in caption,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for lang in ('values','values-es'):
 names={n.attrib.get('name') for n in ET.parse(root/'android/app/src/main/res'/lang/'annotate.xml').getroot()}
 assert {'annotate_pen_hold','annotate_pen_away_hold','annotate_pen_holding','annotate_pen_how'}<=names
print(f'Actual momentary pen and caption source bindings {len(checks)}, EN/ES labels; platform window delivery remains separate from compiled state replay.')
