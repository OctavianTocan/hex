"""Source and in-memory SQL boundary replay. This does not compile Kotlin or run Android."""
from pathlib import Path
import sqlite3, re, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
k=root/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(k/p).read_text()
stats=read('own/diagnostics/TypingStats.kt'); engine=read('keyboard/KeyboardEngine.kt'); page=read('own/settings/TypingStatsPage.kt')
dictionary=read('keyboard/KeyboardDictionary.kt'); history=read('keyboard/CorrectionTrace.kt'); diagnostics=read('own/diagnostics/KeyboardStats.kt')
checks=[
 'preferences.getBoolean("correctionDetails",false)' in stats,
 'on&&(!enabled||!words)' in stats,
 'token!==detailConsent||!words||!enabled' in stats,
 'if(!on){putBoolean("words",false);putBoolean("correctionDetails",false)}' in stats,
 'if(!on)detailConsent=null' in stats,
 'detailPending.clear();detailConsent=if(detailsEnabled)DetailConsent()else null' in stats,
 'detailPending.clear();pending.keys.removeAll{it.kind=="exact_word"}' in stats,
 'noBackupFilesDir' in stats and 'PRAGMA secure_delete=ON' in stats,
 'value.length in 1..96' not in stats and 'it.length in 1..96' in stats and 'pieces.size in 1..3' in stats,
 'source !in setOf("shortcut","nearby")' in stats,
 'detailPending.size>=DETAIL_PENDING' in stats and 'DETAIL_PENDING=256' in stats and 'DETAIL_BYTES=2048' in stats,
 'DETAIL_LIMIT=8000' in stats and 'DETAIL_DAYS=30L' in stats,
 'rows.filterNot{wordKind(it.kind)}' in stats and 'kind=="exact_word"' in stats,
 'if(token!=null&&token===consent&&detailConsent!=null&&words&&value.length in 1..40&&safeWord.matches(value))' in stats,
 'if ((!CorrectionTrace.active && !TypingStats.enabled) || !measureField()) return' in engine,
 'IME_FLAG_NO_PERSONALIZED_LEARNING != 0' in engine and 'secure || exactField || keyEventEditor || privately()' in engine,
 'private fun shownForDetail()' in engine and 'lastProposal=if(TypingStats.detailsEnabled&&measureField())slots else emptyList()' in engine,
 'lastShown=emptyList();lastProposal=emptyList()' in engine,
 'trace(Reason.DECODER_OPPORTUNITY,typed=original' in engine and 'Reason.DECODER_CANDIDATE,candidate.original,candidate.replacement' in engine,
 'trace(Reason.PICK_ACCEPTED,old,committed' in engine and 'detailToken=last.detailToken' in engine,
 'if(!measureField()||!TypingStats.enabled&&KeyboardStats.consent==null)return null' in engine,
 'learnMeasured.invoke(spelling,w.decoder.model.language,measure)' in engine and 'val episode=measure?.episode' in dictionary,
 'measure.packs,ly.anoma.hex.own.KeyboardStats.episode(episode))' in dictionary,
 'PrivateTyping.on(ime)' in dictionary and '!ime.acceptsPaste(owner)' in dictionary,
 'if (session == null || session !== consent) return' in diagnostics,
 'if (slip != null) put("slip", slip.name)' in history and 'typed' not in history[history.index('fun record('):history.index('fun report(')],
 'action={if(exactPeriod==null)confirmExactExport=true}' in page and 'if(confirmExactExport)ConfirmDialog' in page,
 'snapshot.export().toByteArray' in page and 'TypingStats.exportDetails(rows).toByteArray' in page,
 'enabled=enabled&&words,default=false' in page and 'TypingStats.clearDetails()' in page,
 'sourcePacks(term:String)' in read('speech/VocabularyPacks.kt') and 'packSources(displayed)' in engine,
 'if(cell.kind.startsWith("gauge_"))"UPDATE daily SET total=?' in stats,
]
assert all(checks),[i+1 for i,c in enumerate(checks) if not c]
# Replay exact schema + retention statements from actual new production source.
def sql(prefix):
 return next(x for x in re.findall(r'"([^"\n]*?)"',stats) if x.startswith(prefix))
db=sqlite3.connect(':memory:')
db.execute(sql('CREATE TABLE IF NOT EXISTS daily('));db.execute(sql('CREATE TABLE IF NOT EXISTS correction_detail('))
for i in range(8040):db.execute('INSERT INTO correction_detail(day,reason,payload) VALUES(?,?,?)',(100 if i<12 else 129,'DECODER_CANDIDATE','{"typed":"Ñandú"}'))
db.execute('INSERT INTO daily VALUES(?,?,?,?)',(100,'exact_word','Ñandú',1));db.execute('INSERT INTO daily VALUES(?,?,?,?)',(129,'exact_word','Árbol',4));db.execute('INSERT INTO daily VALUES(?,?,?,?)',(100,'word','ñandú',7));db.execute('INSERT INTO daily VALUES(?,?,?,?)',(129,'correction_applied','',3))
db.execute(sql('DELETE FROM correction_detail WHERE day<?'),(101,));db.execute(sql("DELETE FROM daily WHERE kind='exact_word' AND day<?"),(101,));db.execute(sql('DELETE FROM correction_detail WHERE seq < COALESCE'),(7999,))
assert db.execute('SELECT COUNT(*),MIN(seq),MAX(seq) FROM correction_detail').fetchone()==(8000,41,8040)
assert db.execute("SELECT name,total FROM daily WHERE kind='exact_word'").fetchall()==[('Árbol',4)]
assert db.execute("SELECT name,total FROM daily WHERE kind='word'").fetchall()==[('ñandú',7)]
assert db.execute(sql('SELECT day,kind,name,total FROM daily WHERE day BETWEEN'),('101','129')).fetchall()==[(129,'correction_applied','',3)]
assert db.execute(sql('SELECT day,reason,payload FROM correction_detail WHERE day BETWEEN'),('101','129','12')).fetchall()[0][2]=='{"typed":"Ñandú"}'
assert '"DELETE FROM correction_detail"' in stats and "DELETE FROM daily WHERE kind='exact_word'" in stats
db.execute('DELETE FROM correction_detail');db.execute("DELETE FROM daily WHERE kind='exact_word'")
assert db.execute('SELECT COUNT(*) FROM correction_detail').fetchone()[0]==0
assert db.execute('SELECT COUNT(*) FROM daily').fetchone()[0]==2
# Actual locale key parity and format argument positions for the changed resource file.
files=[root/'android/app/src/main/res'/folder/'typing_stats.xml' for folder in ('values','values-es')]
a,b=[{x.attrib['name']:''.join(x.itertext()) for x in ET.parse(path).getroot()} for path in files]
assert a.keys()==b.keys();assert all(sorted(re.findall(r'%\d+\$[sd]',a[key]))==sorted(re.findall(r'%\d+\$[sd]',b[key])) for key in a)
print(f'Rich local analytics source: {len(checks)} actual source boundary conditions; SQLite in-memory exact schema retention 8040 -> 8000, old aggregate preserved, text-free query/clear negatives; {len(a)} EN/ES strings. Kotlin/Android not run.')
