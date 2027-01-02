"""Source wiring for the actual H4X vocabulary, learning and local measurement paths.
Host VocabularyLearning.kt supplies actual compiled model/serialization/candidate tests.
"""
from pathlib import Path
root=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(root/p).read_text()
engine=read('keyboard/KeyboardEngine.kt');factory=read('keyboard/TypingEngineFactory.kt');dictio=read('keyboard/KeyboardDictionary.kt');pack=read('speech/VocabularyPacks.kt');word=read('typing/TypingWord.kt');learn=read('typing/LearnedWords.kt');habits=read('own/prediction/Habits.kt');stats=read('own/diagnostics/KeyboardStats.kt');trace=read('keyboard/CorrectionTrace.kt');settings=read('own/diagnostics/PredictionSettings.kt')
# Pack choices cannot become personal ownership or a direct auto-correction path.
assert 'readPacks = ' in factory and 'VocabularyPacks.words(' not in factory
assert 'val lookup=readPacks?.invoke(decoder.model)' in engine and 'decoder.packTerms = lookup?.terms' in engine and 'decoder.personal = readPersonal?.invoke' in engine
assert 'val packIndex=decoder.packTerms' in word and 'packIndex.offers(lower,before,report)' in word and word.count('decoder.packTerms')==1
assert 'near.count{it in one.near}' in pack and 'need.least' in pack
# The hot path must preserve the eligible cap, rank order, and avoid reading
# surrounding context at all before a matching prefix. Neither context nor
# ranking state survives this invocation in the shared dictionary object.
completion=pack[pack.index('fun completions(prefix:String,context:String)'):pack.index('private var made: Index?')]
assert completion.index('if(evidence==null&&entries.isEmpty())return emptyList()') < completion.index('val p=key(prefix)')
assert completion.index('if(!lower.startsWith(p))break') < completion.index('around(context)')
assert 'entries.tailMap(p,false)' in completion and 'if(++eligible>=96){count("scanCapped");break}' in completion
assert 'return done(listOfNotNull(first?.let{Offer(it,firstScore,p.length)},second?.let{Offer(it,secondScore,p.length)}))' in completion and 'var contextWords:Set<String>?=null' in completion
assert 'else if(better(best,score,second,secondScore))' in completion
assert 'text.lowercase(Locale.ROOT)<other.lowercase(Locale.ROOT)' in pack
# Learning is only accepted after actual provider verification. The UI cannot report success on a failed or duplicate insert.
assert 'resolver.insert(UserDictionary.Words.CONTENT_URI,entry)!=null&&present()==true' in learn
assert 'PersonalDictionary.Write.SAVED->report("persisted")' in dictio
assert 'PersonalDictionary.Write.UNAVAILABLE->{added.remove(key);report("unavailable");return@execute}' in dictio
assert '!ime.acceptsPaste(owner)' in dictio and 'PrivateTyping.on(ime)' in dictio
assert 'LearnedWords.allowed(wanted, secure, exactField, keyEventEditor, learnsTyping, w.standIn)' in engine
# Pending unknown words can't outrun periodic saves, and old pending writes cannot resurrect forgotten files.
assert 'unsaved>=SAVE_EVERY&&!scheduled' in habits and 'dirty()' in habits
assert 'return seen>=OFTEN' in habits and 'if(retired)return@execute' in habits
assert 'model.habits?.retire();model.habits=null' in habits and 'if(!retired)unsaved=' in habits
# Opt-in local telemetry only carries categories, numeric counters and ephemeral episode IDs; not actual text.
# The separate opt-in Stats page introduced a second consumer. Both now
# share the protected-editor guard, and each requires its own live consent.
measure=engine[engine.index('internal fun measureField()'):engine.index('internal fun companionField()')]
assert 'secure || exactField || keyEventEditor || privately()' in measure
assert 'IME_FLAG_NO_PERSONALIZED_LEARNING != 0' in measure
trace_call=engine[engine.index('private fun trace(reason: Reason'):engine.index('private fun opportunity(')]
assert trace_call.index('if ((!CorrectionTrace.active && !TypingStats.enabled) || !measureField()) return') < trace_call.index('CorrectionTrace.record(') < trace_call.index('TypingStats.correction(')
assert 'if (CorrectionTrace.active) CorrectionTrace.record' in trace_call and 'Slip.of(typed, meant)' in trace_call
tally=read('own/diagnostics/TypingStats.kt')
assert 'val token=consent?:return' in tally[tally.index('fun correction('):tally.index('fun dictation(')]
assert 'wordKind(kind)&&!words' in tally and 'if(words&&metric in setOf("correction_applied","correction_manual")' in tally
assert 'rows.filterNot{wordKind(it.kind)}' in tally

assert 'if (session == null || session !== consent) return' in stats
assert 'java.util.UUID.randomUUID().toString()' in stats and 'episode(id)?.let' in stats
assert 'private fun opportunity' in engine and engine.count('val episode=opportunity(')==2
assert 'Reason.DECODER_CANDIDATE' in engine and 'last.episode' in engine
assert 'typed' not in trace[trace.index('fun record('):trace.index('fun report(')]
assert 'packGroups=' in settings and 'packs.map{it.group}.distinct().size' in settings
assert 'providerEntries' in engine and 'learned_fix' in word
print('Vocabulary/learning source boundaries: context-only packs, exact verified write and owner, durable dirty retry/retirement, consent-gated anonymous diagnostic links; separate optional local words excluded from numerical Stats export.')
