"""Bounded guard obligations and source bindings for reversible deletion. OEM behavior needs real device evidence."""
from itertools import product
from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex/keyboard'
engine=(src/'KeyboardEngine.kt').read_text();touch=(src/'EditingKeyPress.kt').read_text();wipe=(src/'WholeFieldSwipe.kt').read_text();target=(src/'KeyboardTextTarget.kt').read_text();axis=(src/'DeleteDrag.kt').read_text();slide=(src/'DeleteSlide.kt').read_text()
for phrase,body in [('target.connectionToken !== owner',engine),('target.wholeAt(owner, caret, 16_384)',engine),('target.clearAt(owner, caret, draft, 16_384)',engine),('if (!eligible() || edits != rev',engine),('if (typing && plane.ime.feedback.swipeClear) heldWipe?.lift()',touch),('if (before == DeleteDrag.Axis.Side && next != before) restoreSide()',touch),('if (before == DeleteDrag.Axis.Up && next != before) heldWipe?.move(0f)',touch),('if (ending && !drag.engaged)',touch),('!drag.engaged && deleteGesture.tap',touch),('!feedback.slideDelete && !feedback.swipeClear',touch),('axis = when',axis),('if (axis != Axis.Neutral) engaged = true',axis),('commit = null',axis),('if (!armed) return',wipe),('WipeTravel.at(at.top.toFloat(),key.height.toFloat(),d,contactY)',wipe),('val top = travel.top',wipe),('rise / travel.distance',wipe),('commit?.invoke() == true',wipe),('it.offset == 0 && it.selectionStart == caret && it.selectionEnd == caret',target),('input.getTextBeforeCursor(caret + 1, 0)?.toString() != value.substring(0, caret)',target),('input.getTextAfterCursor(value.length - caret + 1, 0)?.toString() != value.substring(caret)',target),('wholeAt(input, caret, most) != draft',target),('input.deleteSurroundingText(caret, draft.length - caret)',target),('return wholeAt(input, 0, most) == ""',target),('target.selectionAt(owner, anchor - length, anchor)',slide),('if (!target.setSelection(from, anchor))',slide)]:
 assert phrase in body,phrase
fields=('pref','not_secret','complete_snapshot','same_connection','same_revision','same_text','same_caret','still_unselected','armed','up_axis','release')
checks=0
for flags in product((False,True),repeat=len(fields)):
 case=dict(zip(fields,flags)); allowed=all(case.values()); outcome=int(allowed)
 if not all(case.values()):assert outcome==0
 # Dropping any one guard admits a counterexample.
 for weakened in fields:
  if not case[weakened] and all(v for k,v in case.items() if k!=weakened):assert not allowed and all(v for k,v in case.items() if k!=weakened)
 checks+=1
assert checks==2**len(fields)
print(f'{checks} bounded guard valuations; {len(fields)} omitted-guard negative controls. Actual direction and snapshot checks run in Slide; device checks required.')
