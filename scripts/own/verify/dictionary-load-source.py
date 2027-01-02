#!/usr/bin/env python3
"""Source bindings of actual local dictionary phases/cache, prior total, and consent."""
from pathlib import Path
import re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
src=root/'android/app/src/main/java/ly/anoma/hex'
read=lambda name:(src/name).read_text()
e=read('keyboard/KeyboardEngine.kt')
scope=e[e.index('    private fun loadPersonal('):e.index('    // The caps mode')]
timing=read('own/diagnostics/DictionaryLoadTiming.kt')
packs=read('speech/VocabularyPacks.kt')
stats=read('own/diagnostics/TypingStats.kt')
raw=read('own/diagnostics/KeyboardStats.kt')
ui=read('own/settings/TypingStatsPage.kt')
names=read('own/keyboard/Names.kt')
factory=read('keyboard/TypingEngineFactory.kt')
spell=read('own/writing/SpellService.kt')
personal=read('typing/PersonalWords.kt')
order=['val eligible=measureField()','val session=','val stats=','val measured=session!=null||stats!=null','val began=','background.execute','val started=','decoder.personal = readPersonal?.invoke','val personalDone=','val lookup=readPacks?.invoke','decoder.packTerms = lookup?.terms','if(!measured)return@guard','val packDone=','val heap=','val ended=','DictionaryLoadTiming(began,started,personalDone,packDone,ended)','KeyboardStats.event(session,"Typing dictionary","lexicon"','timing.total,decoder.model.language','timing.details(readPersonal!=null,lookup?.cacheHit)','statsToken=stats']
assert all(x in scope for x in order)
assert all(scope.index(a)<scope.index(b)for a,b in zip(order,order[1:]))
assert scope.count('KeyboardStats.event(')==1
assert 'val total get()=ended-enqueued' in timing
for symbol,field,metric in [('Queue','dictionaryQueueMs','dictionary_queue'),('Personal','dictionaryPersonalMs','dictionary_personal'),('Packs','dictionaryPackMs','dictionary_pack'),('Finish','dictionaryFinishMs','dictionary_finish')]:
    assert f'{symbol}("{field}","{metric}")' in timing and f'DictionaryLoadPhase.{symbol}' in ui
assert 'if(packCacheHit!=null)put("packCacheHit"' in timing
assert 'if(selected!=choice){indexes.clear();choice=selected}' in packs
assert 'indexes[language]?.let{return TypingLookup(it,true)}' in packs and 'val terms=build();indexes[language]=terms' in packs
assert '@Synchronized fun typing(' in packs and 'typingIndexes.lookup(selected,language)' in packs
assert 'Names.all(this, it.language)' in factory and 'Names.all(context, it.language)' in spell and 'fun missing(' not in names
assert 'words + newTo(model, imported)' in personal and 'imported.filter { model.index(it.lowercase()) < 0 }' in personal
assert 'if(token==null||token!==consent)return' in stats and 'phase.value(details)?.let' in stats
assert 'add(phase.metric+"_ms",category(language)' in stats and 'add(phase.metric+"_count",category(language)' in stats
assert 'details["packCacheHit"]?.takeIf{it in 0L..1L}' in stats and 'dictionary_pack_lookup_count' in ui
assert 'type=="Typing dictionary"&&"dictionaryQueueMs" in details' in raw
assert 'for ((key, value) in details) if (value >= 0) row.put(key, value)' in raw
assert 'if (session == null || session !== consent) return' in raw
assert 'wordKind(it.kind)' in stats
assert 'Dictionary loading phases' in (root/'android/app/src/main/res/values/typing_stats.xml').read_text()
sets=[]
for locale in ['values','values-es']:
    tree=ET.parse(root/'android/app/src/main/res'/locale/'typing_stats.xml').getroot()
    labels={x.attrib['name']:re.findall(r'%\d+\$[sd]',x.text or '')for x in tree if x.attrib['name'].startswith('stats_dictionary_')}
    assert len(labels)==8;sets.append(labels)
assert sets[0]==sets[1]
print('Actual queued/read/pack/finish source order, exactly one historical event, typed cache result, existing consent, single immutable name filter, aggregate/export and 8 EN/ES labels bound.')
