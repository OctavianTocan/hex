#!/usr/bin/env python3
"""Bind actual two correction boundaries, already-read editor suffix and single terminal; finite model, not spelling accuracy."""
from pathlib import Path
import itertools,re
root=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'; read=lambda n:(root/n).read_text()
e=read('keyboard/KeyboardEngine.kt'); c=read('keyboard/CorrectionTrace.kt'); t=read('own/diagnostics/TypingStats.kt'); p=read('own/settings/TypingStatsPage.kt')
checks=[
 e.count('val episode=opportunity(')==2,
 e.count('dispatchBoundary(undo)')==2,
 e.count('finishBoundary(if(fix==null)"no candidate" else "replacement dispatch failed",episode)')==2,
 'finishBoundary("superseded; later outcome unknown")' in e,
 'boundaryTicket=BoundaryTicket(id,language,source,predictionSettings(),target.connectionToken,CorrectionTrace.epoch(),TypingStats.consent,edits)' in e,
 'if(episode!=null&&ticket.id!=episode)return' in e and 'boundaryTicket=null\n        boundaryEvent(ticket,Reason.DECODER_TERMINAL' in e,
 'ticket.owner!==target.connectionToken' in e and 'if(before==null||!measureField()||expected.caret<0||selStart!=selEnd||selStart<expected.caret)return' in e,
 'val end=before.length-delta' in e and 'delta>32||end<suffix.length||suffix.isEmpty()' in e and 'before.regionMatches(end-suffix.length,suffix,0,suffix.length)' in e,
 e.count('?.subsequentCommit=true')==2 and 'ticket.subsequentCommit&&edits>ticket.revision&&delta>0' in e,
 'finishBoundary("undo dispatched",last.episode)' in e and e.index('trace(Reason.CORRECTION_UNDONE, last.original')<e.index('finishBoundary("undo dispatched",last.episode)'),
 'finishBoundary("field ended; later outcome unknown")' in e and 'finishBoundary("field hidden; later outcome unknown")' in e,
 'offers.discard();boundaryTicket=null' in e,
 'ticket.correctionEpoch==CorrectionTrace.epoch()' in e and 'token!==consent' in t[t.index('fun boundaryOutcome('):t.index('fun packSelection(')],
 'private var generation=0L' in c and c.count('generation++')==2,
 'boundaryTerminals.putIfAbsent(episode,source)' in c and 'Actual editor suffix observed' in c and 'retained is not spelling accuracy' in c,
 'decoder_terminal' in p and 'decoder_dispatch' in p and 'decoder_observed' in p,
]
observe=e[e.index('private fun observeBoundary('):e.index('private fun opportunity(')];before=e[e.index('private fun before():String'):e.index('private fun endsWith(')]
checks += ['target.before(' not in observe and before.count('target.before(96)')==1 and 'observeBoundary(text)' in before,
 'typed' not in c[c.index('fun record('):c.index('fun report(')],
 'if(!matches){if(ticket.observed&&ticket.subsequentCommit&&delta>0)' in observe]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Model exact terminal uniqueness and privacy discard, not Android delivery.
for events in itertools.product(('dispatch','observed','retained','undo','failed','leave','protect'),repeat=5):
 terminal=0;closed=False;dispatched=False;seen=False
 for event in events:
  if closed:continue
  if event=='protect':closed=True
  elif event=='dispatch':dispatched=True
  elif event=='observed' and dispatched:seen=True
  elif event in ('failed','leave') or dispatched and event in ('retained','undo') and (seen or event=='undo'):
   terminal+=1;closed=True
 assert terminal<=1
print(f'{len(checks)} actual scoped source bindings and {7**5} finite terminal/privacy orderings; no real editor or accuracy claim.')
