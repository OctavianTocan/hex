from pathlib import Path
r=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(r/p).read_text()
p=read('keyboard/PredictionRun.kt');s=read('keyboard/PredictionSession.kt');v=read('keyboard/InlinePredictions.kt');n=read('own/prediction/Sentence.kt');m=read('own/prediction/ContextModel.kt');c=read('own/prediction/ConversationRank.kt');q=read('own/prediction/PhraseProbe.kt')
assert 'if (finished || decided) return' in p and 'if (decided) return' in p and 'lineage("terminal $result"' in p
assert 'record?.show(suffix)' in v and 'displayed = {' in v and 'lineage("first actual draw"' in p
assert 'editor.measurementSettings() ?: return null' in s and 'override fun measurementSettings() = if (measureField()) predictionSettings() else null' in read('keyboard/KeyboardEngine.kt')
assert 'editor.edits==generation&&current()' in s and 'if(!current()||editor.edits!=generation)return@enqueue' in s
assert 'if (!pending()) return null' in n and 'return local(text, "", limit, level, swears,::pending,probe)' in n
assert m.count('if(obsolete())return emptyList()')>=6 and 'ContextBelowFloor' in m and 'ContextGateRejected' in m
assert 'ConversationBelowFloor' in c and 'ConversationGateRejected' in c
assert 'LongArray(Step.entries.size)' in q and 'Map<String,Long>' in q and 'BooleanArray(Step.entries.size)' in q
assert 'floor * .82' in m and 'floor + 150.0' in m and 'normal * .72' in c and 'normal + 170.0' in c
print('Inline phrase actual bindings: first draw/terminal, eligibility, stale cancellation and genuine model candidate/rejection counters. Thresholds and safety gate unchanged; no app/runtime claim.')
