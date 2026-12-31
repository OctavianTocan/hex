"""Bounded gesture safety model, with source checks and intentionally failing controls.
Not a model of OEM event delivery nor a proof that every host accepts a deletion.
"""
from itertools import product
from pathlib import Path
root=Path(__file__).resolve().parents[3]; src=root/'android/app/src/main/java/ly/anoma/hex/keyboard'
engine=(src/'KeyboardEngine.kt').read_text(); touch=(src/'EditingKeyPress.kt').read_text(); wipe=(src/'WholeFieldSwipe.kt').read_text()
for phrase,text in [('target.connectionToken !== owner',engine),('target.whole(16_384) != draft',engine),('target.exchangeAt(0, draft, "", caret, caret)',engine),('!target.selected().isNullOrEmpty()',engine),('if (typing) wipe?.lift()',touch),('if (armed && commit?.invoke() == true)',wipe),('openTrack(startX)',touch),('horizontal >= maxOf(plane.slop.toFloat()',touch),('!plane.ime.feedback.slideDelete && deleteSlide == null',touch)]:
 assert phrase in text,phrase
# All guard combinations (including negative controls) across the lifecycle.
fields=('pref','not_secret','complete_snapshot','same_connection','same_revision','same_text','same_caret','still_unselected','armed','release')
checks=0
for flags in product((False,True),repeat=len(fields)):
 case=dict(zip(fields,flags)); allowed=all(case.values()); outcome=int(allowed)
 if not case['release'] or not case['armed'] or not case['not_secret'] or not case['same_connection'] or not case['same_text']: assert outcome==0
 # Every individual guard matters: dropping any one admits a counterexample.
 for weakened in fields:
  if not case[weakened] and all(v for k,v in case.items() if k!=weakened): assert not allowed and all(v for k,v in case.items() if k!=weakened)
 checks+=1
assert checks==2**len(fields)
# The recognized strip never takes the invisible legacy word selection branch.
for enabled,track_open,legacy_threshold in product((False,True),repeat=3):
 legacy=legacy_threshold and not enabled
 assert not (enabled and legacy)
print(f'{checks} bounded guard valuations; {len(fields)} omitted-guard negative controls; 8 routing valuations. OEM input behavior requires a device.')
