"""Exact production queries on synthetic SQLite, plus reviewed ZIP source boundaries.
No app, personal words, device or network. Writes only the chosen fixture output."""
from pathlib import Path
import json,re,sqlite3,sys,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
src=root/'android/app/src/main/java/ly/anoma/hex'
stats=(src/'own/diagnostics/TypingStats.kt').read_text()
share=(src/'own/settings/AnalyticsShare.kt').read_text()
hist=(src/'own/diagnostics/LocalHistory.kt').read_text()
engine=(src/'keyboard/KeyboardEngine.kt').read_text()
check={
 "opt-in states captured":'ShareChoice(enabled,enabled&&words,enabled&&words&&detailsEnabled,shareRevision)' in stats,
 "disabled stats do not read":'if(!choice.stats)return@withContext ShareSnapshot(choice,emptyList())' in stats,
 "word query only on opt-in":'if(choice.words){\n                val rows=writeWordCounts(' in stats,
 "exact only on separate opt-in":'if(choice.details){\n                val exactFrom=through-DETAIL_DAYS+1' in stats,
 "owner protected gate untouched":'IME_FLAG_NO_PERSONALIZED_LEARNING != 0' in engine and 'secure || exactField || keyEventEditor || privately()' in engine and 'if ((!CorrectionTrace.active && !TypingStats.enabled) || !measureField()) return' in engine,
 "ordinary aggregate stays text-free":'rows.filterNot{wordKind(it.kind)}' in stats,
 "exact uses existing reader/export":'ExactSnapshot(readDetails(store,exactFrom,through,DETAIL_LIMIT),readExactWords(store,exactFrom,through))' in stats and 'writeText(exportDetails(exact)' in stats,
 "review invalidated on switches and clear":stats.count('shareRevision++')==5 and 'matchesShare(choice)' in stats,
 "diagnostic failure never dropped":'LocalHistory.page(it)?:return@withContext Preparation.Failed' in share,
 "stats-only review accepted":'if(pages.isEmpty()&&!stats.hasData)' in share,
 "all staged before preview":'LocalHistory.bundle(pages,about(context,pages,stats),extra)' in share and 'ZipFile(file).use' in share,
 "same private archive for both":'AnalyticsCopy.offer(context,shown.file)' in share and 'AnalyticsCopy.save(context,chosen,uri)' in share and 'review.file.inputStream().buffered()' in share,
 "every extra actually zipped":'zip.putNextEntry(ZipEntry(file.name))' in hist and 'file.inputStream().buffered().use{it.copyTo(zip)}' in hist,
 "no stale review handoff":'TypingStats.matchesShare(review.stats.choice)' in share and 'LocalHistory.matchesReview(review.pages)' in share and 'pages.all{it.generation==generation[it.kind.code]}' in hist,
 "selection preview and manifest":all(x in share for x in ('share_stats_choices','share_word_warning','share_no_words','includesActualWords','typingStatsOptIn','wordCountsOptIn','exactCorrectionHistoryOptIn')),
 "failure destination not called success":'if(written)R.string.trace_saved else if(clearIncomplete(context,uri))R.string.share_failed else R.string.share_incomplete' in share,
 "local explicit chooser only":'Intent.ACTION_SEND' in share and 'Intent.createChooser(send, null)' in share and 'https://' not in share,
 "private staging cleaned":'finally{stage?.deleteRecursively();if(!keep)output?.delete()}' in share and 'DisposableEffect(Unit)' in share,
}
assert all(check.values()),[k for k,v in check.items() if not v]
def sql(prefix):
 return next(x for x in re.findall(r'"([^"\n]*?)"',stats) if x.startswith(prefix))
db=sqlite3.connect(':memory:')
db.execute(sql('CREATE TABLE IF NOT EXISTS daily('));db.execute(sql('CREATE TABLE IF NOT EXISTS correction_detail('))
through=1000;year=through-365+1;month=through-30+1
for d,kind,name,n in [
 (year-1,'key','',94),(year,'key','',2),(through,'key','',6),(through,'language_key','es',3),
 (year-1,'word','too-old-sentinel',18),(year,'word','ñandú',2),(through,'word','ñandú',5),
 (through,'changed_spelling','arbol → árbol',4),(through,'word','camino',8),
 (month-1,'exact_word','OldExactSentinel',39),(month,'exact_word','Ñandú',1),(through,'exact_word','Ñandú',3),
 (through,'exact_word','Camino',4),(through,'gauge_words','es',5)]:
 db.execute('INSERT INTO daily VALUES(?,?,?,?)',(d,kind,name,n))
# 8040 eligible rows (only 8000 newest permitted after retention) and an old event.
for i in range(8040):
 payload={'language':'es','source':'fixture'}
 if i%2==0:payload.update(typed='Ñandú',candidate='Árbol')
 db.execute('INSERT INTO correction_detail(day,reason,payload) VALUES(?,?,?)',(month if i<40 else through,'DECODER_CANDIDATE',json.dumps(payload,ensure_ascii=False)))
db.execute('INSERT INTO correction_detail(day,reason,payload) VALUES(?,?,?)',(month-1,'OLD',json.dumps({'typed':'OldExactSentinel'})))
db.execute(sql('DELETE FROM correction_detail WHERE day<?'),(month,))
db.execute(sql("DELETE FROM daily WHERE kind='exact_word' AND day<?"),(month,))
db.execute(sql('DELETE FROM correction_detail WHERE seq < COALESCE'),(7999,))
db.execute(sql('DELETE FROM daily WHERE day<?'),(year,))
a=db.execute(sql('SELECT day,kind,name,total FROM daily WHERE day BETWEEN'),(str(year),str(through))).fetchall()
words=db.execute(sql('SELECT kind,name,SUM(total) AS n FROM daily WHERE day BETWEEN'),(str(year),str(through))).fetchall()
events=db.execute(sql('SELECT day,reason,payload FROM correction_detail WHERE day BETWEEN'),(str(month),str(through),'8000')).fetchall()
exact=db.execute(sql('SELECT name,SUM(total) AS n FROM daily WHERE day BETWEEN'),(str(month),str(through))).fetchall()
assert len(a)==4 and all(k not in ('word','exact_word','changed_spelling') for _,k,_,_ in a)
assert set(words)=={('word','ñandú',7),('word','camino',8),('changed_spelling','arbol → árbol',4)}
assert len(events)==8000 and all(d>=month for d,_,_ in events)
assert set(exact)=={('Ñandú',4),('Camino',4)}
data={'from':year,'through':through,'aggregate':a,'words':words,'events':events,'exact':exact}
Path(sys.argv[1]).write_text(json.dumps(data,ensure_ascii=False),encoding='utf-8')
for i in range(1300):
 suffix=''.join(chr(97+(i//26**k)%26) for k in range(3))
 db.execute("INSERT INTO daily VALUES(?,?,?,?)",(month+i//650,'exact_word','fixture'+suffix,i+5))
assert len(db.execute(sql('SELECT name,SUM(total) AS n FROM daily WHERE day BETWEEN'),(str(month),str(through))).fetchall())==1200

for file in ['controls.xml','typing_stats.xml']:
 en,es=[{x.attrib['name']:''.join(x.itertext()) for x in ET.parse(root/'android/app/src/main/res'/language/file).getroot()} for language in ['values','values-es']]
 for key in [k for k in en if k.startswith('share_') or k=='stats_word_note']:
  assert key in es and sorted(re.findall(r'%\d+\$[sd]',en[key]))==sorted(re.findall(r'%\d+\$[sd]',es[key])),key
print(f"{len(check)} real source bindings; exact SQLite queries 4 aggregate rows, 3 normalized counts, 8000 retained exact events/2 exact counts; locale format parity. No Android execution.")
