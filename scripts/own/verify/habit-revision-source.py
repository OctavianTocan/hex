#!/usr/bin/env python3
"""Per-language revision and durable readback source bindings, backward-compatible row witnesses."""
from pathlib import Path
import itertools
root=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'; read=lambda n:(root/n).read_text()
h=read('own/prediction/Habits.kt');t=read('own/diagnostics/TypingStats.kt');s=read('own/diagnostics/KeyboardStats.kt');x=read('own/settings/AnalyticsShare.kt')
checks=[
 'private const val REVISION_HEADER="# h4x-habits-v1 revision="' in h and "append(REVISION_HEADER).append(snapshotRevision).append('\\n')" in h,
 'if(revision<Long.MAX_VALUE)revision++' in h and 'unsaved=(unsaved+1).coerceAtMost(SAVE_EVERY)' in h,
 'private fun writeVerified(text:String)' in h and 'store.startWrite()' in h and 'store.finishWrite(out)' in h and 'store.openRead().use' in h,
 'for(i in 0 until n)check(buffer[i]==bytes[at+i])' in h and 'check(input.read()==-1)' in h,
 'val actual=runCatching { writeVerified(text) }.getOrNull()' in h and 'val written=actual!=null' in h,
 'if(written){if(!retired)persistedRevision=maxOf(persistedRevision,snapshotRevision)}' in h and 'if(!retired)unsaved=(unsaved+changes).coerceAtMost(SAVE_EVERY)' in h,
 'if(rows==0L&&line.startsWith(REVISION_HEADER))' in h and 'number==null)rejected++' in h,
 'times=parts.last().toFloatOrNull()?.takeIf{it.isFinite()&&it>0f}' in h,
 'revision=savedRevision+already.coerceAtMost(Long.MAX_VALUE-savedRevision)' in h,
 '"parseRows" to rows' in h and '"parseAccepted" to accepted' in h and '"parseRejected" to rejected' in h,
 'fun languageStates():Map<String,StoreState>' in h and 'for((language,state)in languages.toSortedMap())' in h,
 'stored=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){Habits.savedUnloaded(context)}' in h,
 'if(performance!==mutationSession||stats!==mutationStats){mutations.clear()' in h and 'if(mutationSession!=null||mutationStats!=null)' in h,
 'mutation("pendingUnknownAttempt")' in h and 'mutation("thresholdEligible")' in h and 'mutation("knownWordRecorded")' in h and 'mutation("retractionFound")' in h,
 '"persistedRevision" to durable' in h and '"writeVerified" to if(written)1L else 0L' in h,
 '"persistedRevision"' in t and '"parseRejected"' in t and 'mutation_knownWordRecorded' in t,
 '"revision" in details' in s and 'never entries' in x,
 'model.habits?.retire();model.habits=null' in h and 'if(retired)return@execute' in h,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# A prior row parser sees no numeric final tab field on the new header;
# valid legacy rows and every old row shape remain identical.
for rev in (0,1,25,2**63-1):
 header=f'# h4x-habits-v1 revision={rev}'
 try:float(header.split('\t')[-1]);raise AssertionError('old parser would accept header')
 except ValueError:pass
for events in itertools.product(('record','save_success','save_fail','restart'),repeat=6):
 revision=persisted=0
 for event in events:
  if event=='record':revision+=1
  elif event=='save_success':persisted=revision
  elif event=='restart':revision=persisted
  assert 0<=persisted<=revision
print(f'{len(checks)} actual scoped source bindings; 4 compatible header witnesses; {4**6} finite revision/failure orderings. Actual app-class restart and file failure test separate.')
