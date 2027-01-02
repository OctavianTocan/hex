#!/usr/bin/env python3
"""Actual source handoffs and finite deadline/terminal witnesses; no Android latency or model accuracy claim."""
from pathlib import Path
import itertools,re
root=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'; read=lambda n:(root/n).read_text()
s=read('own/prediction/Sentence.kt');t=read('own/prediction/NextWordTrace.kt');e=read('keyboard/KeyboardEngine.kt');o=read('keyboard/StripMeasurement.kt');a=read('own/diagnostics/KeyboardStats.kt');d=read('own/diagnostics/TypingStats.kt');x=read('own/settings/AnalyticsShare.kt')
checks=[
 'val request=session?.let{offers.request(it,edits,predictionSettings)}' in e and 'listen(before,request)' in e and 'sentence.follow(text,previous,trace=trace)' in e,
 'context acquired' in e and 'strip calculated' in e and 'offers.publish(request,source,placed.count{it!=null}' in e,
 'KeyboardStats.consent?.takeIf{previewsAllowed&&measureField()}' in e and 'measurement?.takeIf{previewsAllowed}' in e,
 'word === w && edits == at && w.token.isEmpty() && swiped == null && !swiping && offered' in e,
 'pending?.takeIf{it.revision==edits&&it.session===session&&it.live()}' in o and 'same.trace' not in o,
 'it.trace===request' in o and 'same.source==source&&!changed' in o and 'if(same==null)"offered" else "updated"' in o,
 'nextImpression?.drawn(position)' in e and 'displayed?.kind==Suggestion.Kind.Next&&diagnosticStrip.getOrNull(position-1)==displayed' in e,
 'fun pendingDraw(position:Int)' in o and 'first actual draw' in o and 'if(!pendingDraw(position))return' in o,
 'offers.beginPick(measured)' in e and 'offers.endPick(measured,position,accepted)' in e and 'trace.finish(source,if(confirmed)"terminal picked"' in o,
 'if(old!==selecting)old?.finish(source,reason)' in o and 'offers.retire("terminal edited")' in e and 'offers.retire("terminal field hidden")' in e,
 'offers.discard()' in e and 'pending?.discard();selecting?.discard()' in o and '!canceled&&session===KeyboardStats.consent' in t,
 'val id:Long=KeyboardStats.id()' in t and 'KeyboardStats.event(session,"Next word",model,result,ms,language,id,details,settings)' in t,
 'KeyboardStats.event(session,"Next-word strip",source,result,elapsed(),id=id' in t and 'if(finished)return;finished=true' in t,
 'modelTerminal.compareAndSet(false,true)' in s and 'asked?.finish("superseded"' in s and 'asked?.finish("field retired"' in s,
 'superseded before local worker' in s and 'superseded after local rank' in s and 'superseded before context blend' in s and 'superseded after context blend' in s and 'superseded before download worker' in s,
 'superseded during compute' in s and 'superseded before blend rank' in s and 'if(!ready||!current())return null' in s,
 'if(scores==null&&current()&&prompt.length>REACH)' in s and 'if(!current())return null' in s,
 'queueMs' in s and 'totalMs' in s and 'readyMs' in s and 'projectionMs' in s and 'inferenceMs' in s and 'projectionApplyMs' in s,
 'private const val SOON = 90_000_000L' in s and 'val remaining=(SOON-(System.nanoTime()-request.started)).coerceAtLeast(0L)' in s and '}, remaining, TimeUnit.NANOSECONDS)' in s,
 'if (request.delivered || strip != null && System.nanoTime() - request.started > SOON)' in s and 'score only; strip unchanged' in s,
 s.index('if (request.delivered || strip != null && System.nanoTime() - request.started > SOON)')<s.index('published = offer'),
 'val tail = times[(times.size * 99 - 1) / 100]' in a and 'Next-word lineage' in a and 'next_request_superseded' in d,
 'fixed 90 ms ranking budget' in x and 'not independently verified correctness' in x,
 not re.search(r'val (?:word|text|prefix|context|app|editor|keycode)\b',t,re.I),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Model the concrete remaining-budget arithmetic and exactly one terminal despite
# both worker and UI callbacks. These witnesses are not production execution.
for queue in range(0,301):
 remain=max(0,90-queue);assert queue+remain==max(90,queue);assert remain<=90
for events in itertools.product(('worker','pick','edit','hide','revoke'),repeat=5):
 emitted=0;closed=False;allowed=True
 for event in events:
  if event=='revoke':allowed=False;closed=True
  elif event!='worker' and not closed:
   emitted+=int(allowed);closed=True
 assert emitted<=1
print(f'{len(checks)} actual source bindings, 301 deadline boundaries and 3125 synthetic terminal orderings; no LFM/Android timing claim.')
