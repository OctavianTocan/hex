"""Validate exact bundled public metadata identity and comparison/source wiring. No network or Android execution."""
from pathlib import Path
import json, math, collections, re, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex';assets=root/'android/app/src/main/assets/models'
read=lambda p:(src/p).read_text()
facts=json.loads((assets/'catalog-metadata.json').read_text());speech=facts['speech'];voices=facts['voices'];repos=facts['repos'];auto=facts['automatic'];rows=[l.split('\t')for l in (assets/'own.txt').read_text().splitlines()if l.strip()];voice_rows=[l.split('\t')for l in (assets/'voices.txt').read_text().splitlines()if l.strip()and not l.startswith('>')]
assert len(rows)==len(speech)==57 and {r[0]for r in rows}==set(speech)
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
assert len(repos)==88 and all(x['repo']==k and all(isinstance(x.get(v),int)and x[v]>=0 for v in ('likes','downloads','downloadsAllTime')if v in x)for k,x in repos.items())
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
# ModelCard evaluator identity, not a bare dataset name; verify actual exact variant and reference examples.
def group(m,b):
 p=repos.get(m.get('repo'),{}).get('publisher');s=m.get('benchmarkSchema');return (p,s,b['language'],b['metric'],b['key'])if p and s else None
small=speech['ParakeetV3Small'];older=speech['ParakeetV3'];fast=auto['parakeet-tdt_ctc-110m'];pick=lambda m:next(b for b in m['benchmarks']if b['key']=='wer_librispeech_test_clean')
assert group(older,pick(older)) is None and group(small,pick(small))==group(fast,pick(fast))
assert abs(pick(fast)['percent']-pick(small)['percent']-.45)<1e-8
assert group(small,pick(small))!=group(fast,next(b for b in fast['benchmarks']if b['key']=='wer_fleurs_en'))
a,b=[{x.attrib['name']:''.join(x.itertext())for x in ET.parse(root/'android/app/src/main/res'/folder/'model_catalog_facts.xml').getroot()}for folder in ('values','values-es')];assert a.keys()==b.keys();assert all(sorted(re.findall(r'%\d+\$[sd]',a[k]))==sorted(re.findall(r'%\d+\$[sd]',b[k]))for k in a)
print(f'Model catalog facts: {len(speech)} ASR files, {len(voices)} voice model first-file pins, {len(auto)} Automatic pins, {len(repos)} actual public repos, {sum(bool(v.get("benchmarks"))for v in speech.values())} exact-quant benchmark variants; {len(checks)} source bindings, actual 0.45 pp compatible reference and incompatible revision/test negatives, {len(a)} EN/ES labels. No Android execution.')
