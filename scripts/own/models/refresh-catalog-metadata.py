#!/usr/bin/env python3
"""Refresh public, bounded Hugging Face model metadata only. Never fetch model weight/audio files.

Usage: python3 .../refresh-catalog-metadata.py; output is bundled facts, not remote runtime analytics.
"""
from pathlib import Path
import datetime, functools, json, math, re, subprocess, time, urllib.parse, sys
ROOT=Path(__file__).resolve().parents[3]
ASSETS=ROOT/'android/app/src/main/assets/models'
SNAPSHOT=datetime.datetime.now(datetime.timezone.utc).date().isoformat()
PUBLIC=re.compile(r'^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$')
PIN=re.compile(r'^[a-f0-9]{40,64}$')
FIELDS=('sha','author','createdAt','lastModified','likes','downloads','downloadsAllTime','gguf','safetensors','cardData','baseModels','private','gated')
request_count=0;response_bytes=0;rate_limited=False;missing=[]

def valid_repo(repo): return isinstance(repo,str) and bool(PUBLIC.fullmatch(repo))
@functools.lru_cache(maxsize=256)
def fetch(repo,revision=None):
 global request_count,response_bytes,rate_limited
 if rate_limited or not valid_repo(repo) or revision is not None and not PIN.fullmatch(revision):return None
 endpoint='https://huggingface.co/api/models/'+urllib.parse.quote(repo,safe='/')
 if revision:endpoint+='/revision/'+revision
 endpoint+='?'+urllib.parse.urlencode([('expand[]',field)for field in FIELDS])
 # One sequential verified TLS request; no auth token, no arbitrary model-card URLs.
 time.sleep(.10);request_count+=1
 result=subprocess.run(['curl','--globoff','--silent','--show-error','--fail','--max-time','12','--max-filesize','262144',endpoint],capture_output=True)
 if result.returncode:
  if b'429' in result.stderr:rate_limited=True
  missing.append((repo,revision,'rate-limited' if rate_limited else 'unavailable'))
  return None
 response_bytes+=len(result.stdout)
 try:d=json.loads(result.stdout)
 except ValueError:return None
 if not isinstance(d,dict) or d.get('private') is True or d.get('id','').lower()!=repo.lower() or revision and d.get('sha')!=revision:
  missing.append((repo,revision,'identity/private mismatch'));return None
 return d

def number(v):return v if isinstance(v,int) and not isinstance(v,bool) and v>=0 else None

def repo_facts(repo):
 d=fetch(repo)
 if d is None:return None
 return {k:v for k,v in {'repo':d['id'],'publisher':d.get('author'),'created':str(d.get('createdAt',''))[:10] or None,'likes':number(d.get('likes')),'downloads':number(d.get('downloads')),'downloadsAllTime':number(d.get('downloadsAllTime'))}.items()if v is not None}

def split(path):
 if path.startswith('own:'):return None,None,path.rsplit('/',1)[-1]
 p=path.split('/resolve/',1)
 if len(p)!=2:return None,None,path.rsplit('/',1)[-1]
 rev,name=p[1].split('/',1);return p[0],rev,name.rsplit('/',1)[-1]

def artifact(row):
 ident,name,size,hash,path=row[:5];repo,revision,filename=split(path)
 supported=row[5].split() if len(row)>5 else []
 out={'id':ident,'sha':hash,'revision':revision or (path.split('/resolve/',1)[-1].split('/',1)[0] if '/resolve/' in path else ''),'filename':filename,'format':('TZF.GZ' if filename.endswith('.tzf.gz')else filename.rsplit('.',1)[-1].upper()),'bytes':int(size)}
 quant=re.search(r'(?i)(?:^|[-.])(q\d+_[a-z0-9]+(?:_[a-z0-9]+)?)(?:\.|$)',filename)
 if quant:out['quant']=quant[1].lower()
 if ident=='CohereTranscribe2Mixed' and hash=='9b35f7df94743346619d7af2b80ef3475e0b446ba600a197f3c3ec48564a59b3' and revision=='6116912e38eeb11eca8382fa44f57417b4bddfa2':out['quant']='q8_0-ffn-q4_k'
 if not repo:
  if ident=='Kirinki110M':
   source=repo_facts('FeanorLabs/Kirinki-110M')
   if source:out['upstream']=[source['repo']];repositories[source['repo']]=source
  return out
 out['repo']=repo
 current=repo_facts(repo)
 if current:repositories[repo]=current
 pinned=fetch(repo,revision)
 if not pinned or not revision:return out
 out['pinVerified']=True
 gguf=pinned.get('gguf')or {}; safe=pinned.get('safetensors')or {}; card=pinned.get('cardData')or {}
 total=number(gguf.get('total')) or number(safe.get('total'))
 if total:out['params']=total
 if isinstance(gguf.get('architecture'),str) and len(gguf['architecture'])<=80:out['architecture']=gguf['architecture']
 if isinstance(card.get('license'),str) and len(card['license'])<=80:out['license']=card['license']
 raw=card.get('base_model');raw=[raw]if isinstance(raw,str)else raw if isinstance(raw,list)else []
 base=pinned.get('baseModels')or {};raw+= [x.get('id')for x in base.get('models',[])if isinstance(x,dict)] if isinstance(base,dict)else []
 sources=[]
 for upstream in dict.fromkeys(x for x in raw if valid_repo(x) and x.lower()!=repo.lower()):
  sources.append(upstream)
  facts=repo_facts(upstream)
  if facts:repositories[upstream]=facts
  if len(sources)>=3:break
 if sources:out['upstream']=sources
 tc=card.get('transcribe_cpp')
 if isinstance(tc,dict):
  schema=number(tc.get('schema_version'))
  if schema:out['benchmarkSchema']=schema
  q=out.get('quant','');bench=[]
  for key,table in tc.items():
   if not isinstance(key,str)or not isinstance(table,dict):continue
   metric='WER' if key.startswith('wer_') else 'CER' if key.startswith('cer_')else None
   if not metric:continue
   value=table.get(q)
   if not isinstance(value,(int,float))or isinstance(value,bool)or not math.isfinite(value)or not 0<=value<=300:continue
   if re.fullmatch(r'(?:wer|cer)_fleurs_[a-z]{2,3}',key):language=key.rsplit('_',1)[-1];dataset='FLEURS'
   elif key in ('wer_librispeech_test_clean','wer_librispeech_test_other'):language='en';dataset='LibriSpeech '+key.rsplit('_',2)[-2]+'-'+key.rsplit('_',1)[-1]
   else:continue # Do not guess missing language/test identity.
   if supported and '*' not in supported and language not in supported:continue # Only actual H4X supported languages.
   bench.append({'language':language,'dataset':dataset,'metric':metric,'percent':value,'key':key})
  if bench:out['benchmarks']=bench[:60]
  # The card gives these hardware fields without an exact quant in many repositories.
  # Keep raw numerical fields labelled as card-reported, never device speed or a same-quant comparison.
  speeds=[]
  for key,data in tc.items():
   if key.startswith('rtf_')and isinstance(data,dict):
    for backend,value in data.items():
     if isinstance(value,(int,float))and not isinstance(value,bool)and math.isfinite(value)and 0<=value<=100000 and re.fullmatch(r'[a-z0-9_-]{1,30}',backend):
      speeds.append({'hardware':key.removeprefix('rtf_'),'backend':backend,'reported':value})
  if speeds:out['reportedRtf']=speeds[:12]
  for flag in ('streaming','translate','lang_detect'):
   if isinstance(tc.get(flag),bool):out[flag]=tc[flag]
 # Haki0x's pinned card reports a distinct 200-clip CUDA evaluation. Never
 # put that subset in handy-computer's full 2620-utterance comparison group.
 if ident=='CohereTranscribe2Mixed' and out.get('quant')=='q8_0-ffn-q4_k' and out.get('pinVerified'):
  out['benchmarks']=[{'language':'en','dataset':'LibriSpeech test-clean (200 clips; Haki0x)','metric':'WER','percent':1.32,'key':'haki0x_librispeech_test_clean_200'}]
 return out

cohere_only="--cohere-variants-only" in sys.argv
automatic_only="--automatic-only" in sys.argv
if automatic_only or cohere_only:
 existing=json.loads((ASSETS/'catalog-metadata.json').read_text());repositories=existing['repos'];models=existing['speech'];voices=existing['voices']
else:repositories={};models={};voices={}
rows=[line.split('\t')for line in (ASSETS/'own.txt').read_text().splitlines()if line.strip()]
if cohere_only:
 # Preserve every existing fact/date. Add only the four explicitly pinned
 # files; current repository-wide counts aren't falsely refreshed for all rows.
 before=dict(repositories)
 wanted={'CohereTranscribe2Q4KM','CohereTranscribe2Q5KM','CohereTranscribe2Q6K','CohereTranscribe2Mixed'}
 for row in rows:
  if row[0] in wanted:
   value=artifact(row)
   assert value.get('pinVerified') and value.get('architecture')=='cohere_v2' and value.get('params')==2147302279 and value.get('license')=='apache-2.0'
   value['verifiedAt']=SNAPSHOT;models[row[0]]=value
 assert wanted<=set(models)
 for repo in repositories.keys()-before.keys():repositories[repo]['asOf']=SNAPSHOT
 repositories.update(before)
 assert set(models)=={row[0]for row in rows}
 encoded=json.dumps(existing,ensure_ascii=False,sort_keys=True,separators=(',',':'))+'\n'
 assert len(encoded.encode())<262144
 (ASSETS/'catalog-metadata.json').write_text(encoded)
 print(json.dumps({'targetedCohereVariants':len(wanted),'requests':request_count,'responsesBytes':response_bytes,'missing':missing,'rateLimited':rate_limited}))
 sys.exit(0)
if not automatic_only:
 for row in rows:
  models[row[0]]=artifact(row)
 # Voice repositories often contain multiple unrelated family variants. Never assign repository-wide parameter counts or likes to one voice.
 for row in [line.split('\t')for line in (ASSETS/'voices.txt').read_text().splitlines()if line.strip()and not line.startswith('>')]:
  ident=row[0];repo,rev,filename=split(row[7]);entry={'id':ident,'sha':row[6],'revision':rev or '', 'filename':filename,'format':filename.rsplit('.',1)[-1].upper()}
  if repo:
   entry['repo']=repo;facts=repo_facts(repo)
   if facts:repositories[repo]=facts
   pinned=fetch(repo,rev)
   if pinned:entry['pinVerified']=True
  voices[ident]=entry
# Automatic's two optional exact files are declared in ModelStore, not selectable ASR rows.
source=(ROOT/'android/app/src/main/java/ly/anoma/hex/speech/ModelStore.kt').read_text()
automatic={}
for ident,size,sha,path in re.findall(r'val (?:small|english) = ModelStore\("([^"]+)", (\d+)L, "([a-f0-9]{64})",\s*"https://huggingface.co/([^"]+)"',source):
 automatic[ident]=artifact([ident,ident,size,sha,path,"en" if ident=="parakeet-tdt_ctc-110m" else "*"])
assert set(automatic)=={'whisper-small','parakeet-tdt_ctc-110m'}
# Date and repo-wide counters, not a per-file download count or original release date.
result={'asOf':SNAPSHOT,'completedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(timespec='seconds').replace('+00:00','Z'),'repos':repositories,'speech':models,'voices':voices,'automatic':automatic}
encoded=json.dumps(result,ensure_ascii=False,sort_keys=True,separators=(',',':'))+'\n'
assert set(models)=={row[0]for row in rows} and len(encoded.encode())<262144
output=ASSETS/'catalog-metadata.json';output.write_text(encoded)
print(json.dumps({'date':SNAPSHOT,'requests':request_count,'responsesBytes':response_bytes,'metadataBytes':len(encoded.encode()),'speech':len(models),'pinnedSpeech':sum(bool(x.get('pinVerified'))for x in models.values()),'voiceModels':len(voices),'pinnedVoices':sum(bool(x.get('pinVerified'))for x in voices.values()),'repos':len(repositories),'benchmarkedSpeech':sum(bool(x.get('benchmarks'))for x in models.values()),'automatic':len(automatic),'missing':missing,'rateLimited':rate_limited},separators=(',',':')))
