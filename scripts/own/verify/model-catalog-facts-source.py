"""Validate exact bundled public metadata identity and comparison/source wiring. No network or Android execution."""
from pathlib import Path
import json, math, collections, re, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex';assets=root/'android/app/src/main/assets/models'
read=lambda p:(src/p).read_text()
facts=json.loads((assets/'catalog-metadata.json').read_text());speech=facts['speech'];voices=facts['voices'];repos=facts['repos'];auto=facts['automatic'];rows=[l.split('\t')for l in (assets/'own.txt').read_text().splitlines()if l.strip()];voice_rows=[l.split('\t')for l in (assets/'voices.txt').read_text().splitlines()if l.strip()and not l.startswith('>')]
assert len(rows)==len(speech)==62 and {r[0]for r in rows}==set(speech)
assert len(voice_rows)==len(voices)==33 and {r[0]for r in voice_rows}==set(voices)
for r in rows:
 one=speech[r[0]];assert (one['sha'],one['bytes'],one['revision'],one['filename'])==(r[3],int(r[2]),r[4].split('/resolve/')[1].split('/')[0],r[4].rsplit('/',1)[1])
 if not r[4].startswith('own:'):assert one['pinVerified'] and one['repo']==r[4].split('/resolve/')[0]
 else:assert 'repo' not in one and 'pinVerified' not in one
 for test in one.get('benchmarks',[]):
  assert one['pinVerified'] and 'quant' in one and test['metric'] in ('WER','CER') and 0<=test['percent']<=300 and math.isfinite(test['percent'])
  if r[5]!='*':assert test['language'] in r[5].split()
for row in voice_rows:
 d=voices[row[0]];assert d['pinVerified'] and d['sha']==row[6] and d['revision']==row[7].split('/resolve/')[1].split('/')[0] and d['filename']==row[7].rsplit('/',1)[1]
store=read('speech/ModelStore.kt')
for ident,size,sha,path in re.findall(r'val (?:small|english) = ModelStore\("([^"]+)", (\d+)L, "([a-f0-9]{64})",\s*"https://huggingface.co/([^"]+)"',store):
 one=auto[ident];assert one['pinVerified'] and one['sha']==sha and one['bytes']==int(size)and one['revision']==path.split('/resolve/')[1].split('/')[0]
assert len(repos)==90 and all(x['repo']==k and all(isinstance(x.get(v),int)and x[v]>=0 for v in ('likes','downloads','downloadsAllTime')if v in x)for k,x in repos.items())
assert facts['completedAtUtc'].startswith('2027-01-01T') and facts['completedAtUtc'].endswith('Z')
rank=read('own/settings/ModelRanking.kt');ui=read('own/settings/ModelPage.kt');guide=read('own/settings/ModelGuide.kt');lookup=read('own/settings/ModelCatalogFacts.kt')
checks=[
 'model.store.matchesPin(it.sha,it.revision)' in lookup,
 'model.files.firstOrNull()?.matchesPin(it.sha,it.revision)==true' in lookup,
 'store.matchesPin(it.sha,it.revision)' in lookup,
 'context.applicationContext.assets.open("models/catalog-metadata.json")' in lookup,
 'if(publisher!=null&&schema!=null)"$publisher:$schema:$language:$metric:$key" else null' in lookup,
 'group!=null&&group==other.group' in lookup,
 'study=studies.firstOrNull{it.language==language.code&&it.current(models)}' in rank,
 'rate.same' in rank and 'Errors(it,false,test.letters,test.dataset,null)' in rank,
 'candidate.comparable(actual)' in rank and 'a.group==b.group&&a.letters==b.letters' in rank,
 'if(current?.id==model.id)return null' in rank and 'if(current>0)points/current*100.0 else null' in rank,
 'ModelOrder.Popularity -> compareByDescending<Model>{popularity(it)?:-1L}' in rank,
 'sourcePopularity get()=upstream.firstOrNull()' in lookup,
 'route.automaticId' in ui and '"whisper-tiny.bin"' in ui,
 'ModelCatalogFacts.automatic(context,route.automaticId.orEmpty())' in ui,
 'ModelCatalogFacts.matches(context,it,query)' in ui,
 'OneModel.take(context, Task.Dictation, model.id)' in ui and 'model.store.delete(context)' in ui,
 'ArtifactDetails(facts,language?.code)' in guide and 'ArtifactDetails(ModelCatalogFacts.automatic(LocalContext.current,id))' in guide,
 'LocalUriHandler.current' in lookup and 'uri.openUri(repo.url)' in lookup,
 '// Historical catalog values without an identical named evaluation source' in rank,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Exact full Cohere variant pins, same-family test, separate mixed subset.
expected={
 'CohereTranscribe2Q4KM':(1404711296,'27ce7f9d9a69bf00353e8d69a17a4a79f070fad993a3e836ab76514589da8890',1.38,1713),
 'CohereTranscribe2Q5KM':(1660023168,'dc4636fdfaee6f073eedc9f596277571b0d8ae978d5cb350aea1b68f9b1d6c72',1.36,1980),
 'CohereTranscribe2Q6K':(1838045568,'917dce43b6fa76512bb33d1beb80b67e626e578b0fb7791639bf3de2ffb08f09',1.37,2167),
 'CohereTranscribe2':(2352361856,'5541edf296d1c2eac72aa299d653ad750dc1161c8986e1a3df560c3f1507d9ca',1.37,2707),
 'CohereTranscribe2Mixed':(1644573056,'9b35f7df94743346619d7af2b80ef3475e0b446ba600a197f3c3ec48564a59b3',1.32,1964)}
for ident,(size,sha,wer,room) in expected.items():
 entry=speech[ident]
 assert entry['bytes']==size and entry['sha']==sha and entry['architecture']=='cohere_v2' and entry['params']==2147302279 and entry['license']=='apache-2.0'
 assert next(x for x in entry['benchmarks'] if x['language']=='en' and 'test-clean' in x['dataset'])['percent']==wer
 assert (250000000+size*11//10)//1048576+1==room
 assert ('benchmarkSchema' not in entry) if ident.endswith('Mixed') else entry['benchmarkSchema']==2
 assert (entry['repo']=='Haki0x/cohere-transcribe-2.0-GGUF') if ident.endswith('Mixed') else entry['revision']=='c5ee570b152bafdede71a08da15a10526d889209'
g=speech['GraniteSpeech5Q4KM']; full=speech['GraniteSpeech5'];assert g['sha']=='959646de88d43100a82459da1c0c9d3a2b1a7536b54338b9c4fc9535bdb30970' and g['bytes']==279170720 and g['revision']=='88845afaa7beadca4b9ec545df0dd7332349ab88' and g['repo']=='vladers/granite-speech-5.0-470m-turboctc-GGUF' and g['architecture']==full['architecture']=='granite_speech5_ctc' and g['params']==full['params']==473014752 and g['license']=='apache-2.0' and not g['lang_detect']
assert {b['percent'] for b in g['benchmarks']}=={5.39,1.33,2.76} and 'benchmarkSchema' not in g and full['bytes']-g['bytes']==226492416
assert 'val requiresBlood get() = id == "GraniteSpeech5Q4KM"' in read('own/speech/Models.kt') and 'if(model.requiresBlood)return blood()' in read('own/speech/OwnSpeech.kt') and 'model.requiresBlood || !holds(model)' in read('own/speech/OwnSpeech.kt') and 'model?.requiresBlood==true&&!Ears.runs' in read('own/bootstrap/NativeFeatures.kt') and 'unavailable==null' in ui
assert 'CohereVariants.full(all)' in ui and 'all.filterNot{CohereVariants.additional(it.id)}' in ui
assert 'CohereFamily(family,chosen,now,next,route,ranking,query)' in ui
# ModelCard evaluator identity, not a bare dataset name; verify actual exact variant and reference examples.
def group(m,b):
 p=repos.get(m.get('repo'),{}).get('publisher');s=m.get('benchmarkSchema');return (p,s,b['language'],b['metric'],b['key'])if p and s else None
small=speech['ParakeetV3Small'];older=speech['ParakeetV3'];fast=auto['parakeet-tdt_ctc-110m'];pick=lambda m:next(b for b in m['benchmarks']if b['key']=='wer_librispeech_test_clean')
assert group(older,pick(older)) is None and group(small,pick(small))==group(fast,pick(fast))
assert abs(pick(fast)['percent']-pick(small)['percent']-.45)<1e-8
assert group(small,pick(small))!=group(fast,next(b for b in fast['benchmarks']if b['key']=='wer_fleurs_en'))
a,b=[{x.attrib['name']:''.join(x.itertext())for x in ET.parse(root/'android/app/src/main/res'/folder/'model_catalog_facts.xml').getroot()}for folder in ('values','values-es')];assert a.keys()==b.keys();assert all(sorted(re.findall(r'%\d+\$[sd]',a[k]))==sorted(re.findall(r'%\d+\$[sd]',b[k]))for k in a)
print(f'Model catalog facts: {len(speech)} ASR files, {len(voices)} voice model first-file pins, {len(auto)} Automatic pins, {len(repos)} actual public repos, {sum(bool(v.get("benchmarks"))for v in speech.values())} exact-quant benchmark variants; {len(checks)} source bindings, actual 0.45 pp compatible reference and incompatible revision/test negatives, {len(a)} EN/ES labels. No Android execution.')
