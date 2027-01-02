"""Finite source/clock replay for visual-only tiny idle bubble. No Android execution."""
from pathlib import Path
import itertools, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(src/p).read_text()
idle=read('keyboard/IdleBubble.kt');surface=read('keyboard/FloatingSurface.kt');dictation=read('keyboard/FloatingDictation.kt');window=read('own/anywhere/AnywhereWindow.kt');page=read('own/motion/MotionPage.kt');prefs=read('own/motion/Moves.kt');anylook=read('own/anywhere/AnywhereLook.kt');anypage=read('own/anywhere/AnywhereSettings.kt');schema=read('own/config/SettingsSchema.kt')
checks=[
 'val enabled:Boolean=false' in idle and 'var floatingTinyIdle by switch("floatingTinyIdle",false)' in prefs and 'saved.getBoolean("tinyIdle",false)' in anylook,
 '24f/faceDp.coerceAtLeast(24)' in idle and 'val SIZE=25..70;val SECONDS=1..10' in idle,
 'if(!visible||!look.enabled||held||focused)return null' in idle and 'if(remaining(look,now)==0L)look.scale(faceDp)else 1f' in idle,
 'last=if(initial)null else now' in idle and 'fun release(now:Long){if(visible){held=false;last=now}}' in idle,
 'val remaining=if(exploring)null else clock.remaining(look,now)' in idle and 'val target=if(exploring)1f' in idle,
 'host.removeCallbacks(wake)' in idle and 'host.postDelayed(wake,remaining)' in idle and 'clock.hide();host.removeCallbacks(wake);stop()' in idle,
 'if(needed&&!watching){access?.addTouchExplorationStateChangeListener(exploration)' in idle and 'access?.removeTouchExplorationStateChangeListener(exploration)' in idle,
 'SceneMotionSetting.enabled(host.context)' in idle and 'duration=if(target>visual)130L else 180L' in idle,
 'PopupWindow' not in idle and 'WindowManager' not in idle and 'beginSpeech' not in idle,
 'body.getChildAt(i).scaleX=scale;body.getChildAt(i).scaleY=scale' in surface and 'mic.scaleX' not in surface,
 'addView(mic, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))' in surface and 'addView(cancel, LinearLayout.LayoutParams(dp(48), -1))' in surface,
 'val consumed=act.touch(view,event,micBody)' in surface and 'return consumed' not in surface and '            consumed\n' in surface,
 'if(consumed&&micBody&&phase==SpeechPhase.Idle&&event.actionMasked==MotionEvent.ACTION_DOWN)idleVisual.engage()' in surface,
 'if(switched){if(idle&&isAttachedToWindow)idleVisual.appear(initial=false)else if(!idle)idleVisual.leave()}' in surface,
 'onDetachedFromWindow() { clear();idleVisual.leave();super.onDetachedFromWindow() }' in surface and 'content.retireIdleTouch()' in dictation,
 'FloatingDrag.Release.Tap -> if (micBody && owns() && phase == SpeechPhase.Idle) view.performClick()' in dictation and dictation.count('ime.beginSpeech()')==2 and 'if(!owns()||phase!=SpeechPhase.Idle){voiceHold.started(false);return}' in dictation and 'voiceHold.started(ime.beginSpeech())' in dictation,
 'private val bodyFace=FrameLayout(context)' in window and 'addView(bodyFace,FrameLayout.LayoutParams(-1,-1))' in window,
 'bodyView.scaleX' not in window and 'bodyFace.scaleX=visualScale;bodyFace.scaleY=visualScale' in window,
 'idleVisual.leave(reset=false);expanded=true;layout(true,true)' in window and 'idleVisual.appear(initial=false,fromScale=bodyFace.scaleX)' in window,
 'oldBody+(endScale-oldBody)*eased' in window and 'val eased=profile.effect(elapsed,duration)' in window,
 'FloatingLook.scale(48,look.size).let(::dp)' in window and 'p.fit(a,size,size,size)' in window and 'if(!mounted||placed!=idle){setFrame(params,idle);' in window,
 'cancel();idleVisual.engage();heldView=v;gesture.down' in window and 'if(expanded)dropMenu();idleVisual.engage()' in window,
 'if(action!=null)commit(action)else collapse()' in window and 'AnywhereGesture.Release.Tap->v.performClick()' in window,
 'cancel();dropMenu();idleVisual.leave()' in window and 'Themes.unwatch(themeChanged)' in window,
 'idleVisual.configure(look.idleLook,FloatingLook.scale(48,look.size))' in window and 'idleVisual.configure(idle,FloatingLook.scale(38,selected))' in surface,
 'Needs(tiny,R.string.idle_floaty)' in anypage and 'Needs(idle.enabled,R.string.idle_floaty)' in page and 'view.previewIdleInteraction()' in page,
 all(x in schema for x in ('anywhere.tiny_idle','anywhere.idle_size','anywhere.idle_seconds','voice.floating_tiny_idle','voice.floating_idle_size','voice.floating_idle_seconds')),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Replay the exact source's finite deadline/engagement rules with monotonic synthetic times.
class Clock:
 def __init__(self): self.visible=False;self.held=False;self.focus=False;self.last=None
 def event(self,e,t):
  if e=='show':self.visible=True;self.held=False;self.last=None
  elif e=='return':self.visible=True;self.held=False;self.last=t
  elif e=='hide':self.visible=False;self.held=False;self.focus=False;self.last=None
  elif self.visible:
   if e=='down':self.held=True;self.last=t
   elif e=='up':self.held=False;self.last=t
   elif e=='focus':self.focus=True;self.last=t
   elif e=='blur':self.focus=False;self.last=t
 def remaining(self,en,t,delay):
  if not self.visible or not en or self.held or self.focus:return None
  return max(0,delay-max(0,t-self.last)) if self.last is not None else 0
 def small(self,en,t,delay):return self.remaining(en,t,delay)==0
count=0
for events in itertools.product(('show','return','hide','down','up','focus','blur'),repeat=5):
 c=Clock()
 for n,e in enumerate(events):c.event(e,n*137)
 for delay in (1000,3000,10000):
  for now in (1000,3000,20000):
   assert not c.small(False,now,delay)
   if not c.visible or c.held or c.focus:assert not c.small(True,now,delay)
   elif c.last is None or now-c.last>=delay:assert c.small(True,now,delay)
   else:assert not c.small(True,now,delay)
   count+=1
scales=0
for face in range(38,97):
 for percentage in range(25,71):
  scale=min(1,max(percentage/100,24/max(24,face)))
  assert 24-1e-6<=face*scale<=face and 0<scale<=1;scales+=1
files=[root/'android/app/src/main/res'/folder/'idle_floaty.xml' for folder in ('values','values-es')];a,b=[{x.attrib['name'] for x in ET.parse(path).getroot()} for path in files];assert a==b
print(f'Tiny idle floaty: {len(checks)} actual source bindings, {count} finite timer/engagement states, {scales} visual-scale cases, {len(a)} EN/ES labels. No Kotlin/Android execution.')
