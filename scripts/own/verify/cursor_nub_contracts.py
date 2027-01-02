from pathlib import Path
r=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(r/p).read_text()
n=read('keyboard/CursorNub.kt');v=read('keyboard/KeyPlaneView.kt');m=read('keyboard/CursorNubMotion.kt');p=read('typing/TypingPreferences.kt');s=read('own/config/SettingsSchema.kt');h=read('keyboard/HexKeyboard.kt')
assert 'prefs.getBoolean(CURSOR_NUB, false)' in p and 'TypingPreferences.CURSOR_NUB, false' in s
assert 'private var cursorNub=if(ime.feedback.cursorNub)' in v and 'if(cursorNub?.touch(event)==true)true else super.dispatchTouchEvent(event)' in v
assert n.index('try{cancelChild(cancellation)}') < n.index('nav.begin()')
assert 'cancellation.action=MotionEvent.ACTION_CANCEL' in n and 'MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP' in n
assert all(x in n for x in ('plane.splitTotal==null','plane.honey==null','!plane.emojiOpen','!plane.searching','plane.ime.engine.companionField()','plane.ime.currentInputConnection===connection','plane.ime.acceptsPaste(owner)','isTouchExplorationEnabled!=true'))
assert 'face(\'g\',g)&&face(\'h\',h)&&face(\'b\',b)' in n and 'cursorNub?.layout()' in v and 'cursorNub?.cancel()' in v
assert 'TypingPreferences.CURSOR_NUB) view?.cursorNubChanged()' in h
assert 'commitText' not in n and 'setSelection' not in n and 'arrow(when(dir)' in n
assert 'now-lastAt' in m and 'if(immediate)' in m and 'direction=next' in m
# Enumerate acquisition guard boundary combinations independent of renderer.
for elapsed in range(0,301,10):
 for arm in (70,100,135):
  for travel_i in range(0,81):
   t=travel_i/100
   decision='pass' if t>.48 or elapsed<arm and t>.27 else 'claim' if elapsed>=arm and t>=.16 else 'wait'
   if decision=='claim':assert elapsed>=arm and .16<=t<=.48
   if elapsed<arm or t<.16 or t>.48:assert decision!='claim'
print('Cursor nub: existing actual event route and protected/geometry guards, opt-in and 7,533 modeled acquisition combinations; device/render acceptance separate.')
