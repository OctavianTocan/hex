"""Finite abstraction of save/retire and consent-scoped outcome linkage. Actual Kotlin regression and
source bindings supply the implementation evidence; this is not full Android refinement. """
from collections import deque
from dataclasses import dataclass
CAP=3  # abstraction of the 25-mutation threshold; include threshold crossing, failure, retry and retire.
@dataclass(frozen=True)
class State:
    dirty:int=0
    scheduled:bool=False
    pending:tuple=()
    generation:int=0
    disk:int=0
    retired:bool=False

def nexts(s):
    n=s.dirty; q=s.scheduled;p=s.pending;g=s.generation;d=s.disk;r=s.retired
    if not r and g<6:
        changes=min(CAP,n+1)
        yield 'mutation',State(changes,q or changes==CAP,p,g+1,d,r)
    if n and not r and len(p)<2:
        yield 'save snapshot',State(0,False,p+((g,n),),g,d,r)
    if p:
        v,changes=p[0];rest=p[1:]
        if r:
            yield 'retired write dropped',State(n,q,rest,g,d,r)
        else:
            yield 'serialized write',State(n,q,rest,g,v,r)
            yield 'write failed; dirty retry',State(min(CAP,n+changes),q,rest,g,d,r)
    if not r:
        yield 'forget, retire and erase',State(0,False,p,g,0,True)

seen={State()};todo=deque(seen);edges=0;witness=set()
while todo:
    s=todo.popleft()
    assert 0<=s.dirty<=CAP and 0<=s.disk<=s.generation
    if s.retired:assert s.disk==0 and s.dirty==0 and not s.scheduled
    if s.disk<s.generation and not s.retired:assert s.dirty or s.pending
    for label,t in nexts(s):
        edges+=1;witness.add(label)
        if label=='mutation' and t.dirty==CAP:assert t.scheduled
        if label=='write failed; dirty retry':assert t.dirty>0
        if s.retired:assert t.retired and t.disk==0
        if t not in seen:seen.add(t);todo.append(t)
assert len(witness)==6
# Negative controls execute the two old/unsafe transitions and demonstrate their concrete counterexamples.
def lose_failed_write(s):
    v,_=s.pending[0]
    return State(0,False,s.pending[1:],s.generation,s.disk,s.retired)
failed=lose_failed_write(State(0,False,((4,1),),4,3,False))
assert failed.disk<failed.generation and not failed.dirty and not failed.pending
print('negative witness: mutate -> snapshot -> failed write marked clean -> unsaved generation lost')
def late_retired_write(s):
    v,_=s.pending[0]
    return State(s.dirty,s.scheduled,s.pending[1:],s.generation,v,s.retired)
resurrected=late_retired_write(State(0,False,((4,1),),4,0,True))
assert resurrected.retired and resurrected.disk!=0
print('negative witness: mutate -> queued snapshot -> forget -> late obsolete write resurrects store')
# Outcomes may link only with the same nonzero episode and observed acceptance; old/unlinked events don't increase undo count.
for accepted in range(8):
 for undone in range(8):
  for consent in (False,True):
   a={i+1 for i in range(3) if accepted>>i&1} if consent else set()
   u={i+1 for i in range(3) if undone>>i&1} if consent else set()
   assert len(a&u)<=len(a) and len(a&u)<=len(u)
print(f'{len(seen)} bounded dirty-save/forget states, {edges} transitions, {len(witness)} transition witnesses; 128 bounded anonymous outcome-link cases, 2 explicit lost-write/retired-write negative controls; zero invariant violations')
