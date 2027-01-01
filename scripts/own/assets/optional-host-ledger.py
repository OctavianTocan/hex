#!/usr/bin/env python3
"""Exact local-only proposal for optional public data. No materialized copies,
network, upload, executable payload, or changed Worker route. All lengths,
whole file hashes and chunk hashes come from the already shipped source.
"""
from pathlib import Path
import base64,collections,hashlib,json,argparse
root=Path(__file__).resolve().parents[3];assets=root/'android/app/src/main/assets'
PREFIX='/v3/data/'
def h(data):return hashlib.sha256(data).hexdigest()
def source(path):
 p=assets/path
 if not p.is_file() and path.startswith('sounds/'):p=root/'resources/audio'/path
 assert p.is_file(),path
 return p
licenses={name:assets/'licenses'/name for name in ['credits.txt','futo-swipe.txt','phrase-sources.txt','apache-2.0.txt','cc-by-4.0.txt','cc0-1.0.txt','google-books-cc-by-3.0.txt','scowl.txt','mpl-1.1.txt','rla-LICENSE.md','rla-README_hunspell_es.txt','gpl-3.0.txt','fonts-ofl.txt','openmono-ofl.txt','ecogpt.txt','gpu-lexer.txt','cuelume.txt']}
licenses['hex-LICENSE.txt']=root/'LICENSE';licenses['espeak-data-recipe.sh.txt']=root/'scripts/own/espeak.sh'
def notices(group):
 if group.startswith('dictionary-'):
  lang=group.rsplit('-',1)[1]
  return ['credits.txt']+({'en':['google-books-cc-by-3.0.txt','scowl.txt','cc-by-4.0.txt'],'es':['google-books-cc-by-3.0.txt','mpl-1.1.txt','rla-LICENSE.md','rla-README_hunspell_es.txt'],'nb':['cc0-1.0.txt','cc-by-4.0.txt'],'pt':['cc-by-4.0.txt']}.get(lang,['google-books-cc-by-3.0.txt']))
 if group.startswith(('phrase-','shared-')):return ['credits.txt','futo-swipe.txt','phrase-sources.txt','apache-2.0.txt']
 if group.startswith('cue-'):return ['credits.txt','hex-LICENSE.txt','cuelume.txt']
 if group=='voice-phonemes':return ['credits.txt','gpl-3.0.txt','espeak-data-recipe.sh.txt']
 if group=='font-resource':return ['credits.txt','fonts-ofl.txt','openmono-ofl.txt']
 if group=='font-smart':return ['credits.txt','fonts-ofl.txt','ecogpt.txt','gpu-lexer.txt']
 raise ValueError(group)
chunks=collections.defaultdict(list)
for row in (assets/'lean-chunks.tsv').read_text().splitlines():
 group,path,i,offset,n,sha=row.split('\t');chunks[(group,path)].append((int(i),int(offset),int(n),sha))
files=[];objects={}
def add(group,path,p,n,sha,parts):
 assert p.stat().st_size==n
 actual=hashlib.sha256();offset=0;parts_out=[]
 with p.open('rb') as f:
  for i,at,size,expected in parts:
   assert at==offset and i==len(parts_out) and 0<size<=20*1024*1024
   digest=hashlib.sha256();cf=hashlib.sha256();carry=b'';remaining=size
   while remaining:
    data=f.read(min(remaining,1024*1024));assert data
    remaining-=len(data);actual.update(data);digest.update(data)
    merged=carry+data;split=len(merged)-len(merged)%3
    cf.update(base64.b64encode(merged[:split]));carry=merged[split:]
   if carry:cf.update(base64.b64encode(carry))
   cf.update(b'bin')
   assert digest.hexdigest()==expected
   key=PREFIX+'chunks/'+expected+'.bin'
   record={'path':key,'bytes':size,'sha256':expected,'cfhash':cf.hexdigest()[:32]}
   assert key not in objects or objects[key]==record
   objects.setdefault(key,record);parts_out.append({'offset':at,'bytes':size,'sha256':expected,'path':key});offset+=size
  assert f.read(1)==b'' and offset==n and actual.hexdigest()==sha
 files.append({'group':group,'id':path,'source':p.relative_to(root).as_posix(),'bytes':n,'sha256':sha,'chunks':parts_out,'licenses':notices(group)})
for row in (assets/'lean-data.tsv').read_text().splitlines():
 group,path,n,sha,count=row.split('\t');parts=chunks[group,path];assert len(parts)==int(count);add(group,path,source(path),int(n),sha,parts)
for row in (assets/'optional-fonts.tsv').read_text().splitlines():
 kind,name,n,sha=row.split('\t');p=root/'android/app/src/main/res/font'/f'{name}.ttf' if kind=='resource' else assets/'smart'/f'{name}.ttf';add('font-'+kind,name,p,int(n),sha,[(0,0,int(n),sha)])
license_rows=[]
for name,p in sorted(licenses.items()):
 b=p.read_bytes();suffix=name.rsplit('.',1)[1];license_rows.append({'path':PREFIX+'licenses/'+name,'bytes':len(b),'sha256':h(b),'cfhash':h(base64.b64encode(b)+suffix.encode())[:32],'source':p.relative_to(root).as_posix()})
assert all(set(f['licenses'])<=licenses.keys() for f in files)
# The recipe is included as a notice/source offering, never fetched/executed as code by the Android app.
ledger={'schema':1,'proposedPrefix':PREFIX,'files':files,'objects':sorted(objects.values(),key=lambda x:x['path']),'licenses':license_rows,
 'licenseLinks':['https://creativecommons.org/licenses/by/2.0/fr/','https://huggingface.co/futo-org/futo-swipe/blob/main/LICENSE.md','https://tatoeba.org/en/downloads','https://huggingface.co/datasets/OpenAssistant/oasst2','https://github.com/espeak-ng/espeak-ng/tree/1.52.0'],
 'note':'Proposal only: preserve existing /v1 and /v2 Tonette paths. No upload or route activation. Six existing speech dependency files use their own immutable upstream pins, not this route.'}
# Public manifest deliberately omits source-machine paths and Cloudflare
# uploader hashes. Those appear only in the local staging ledger.
public={'schema':1,'prefix':PREFIX,'files':[{k:v for k,v in f.items() if k!='source'} for f in files],
 'licenses':[{k:v for k,v in r.items() if k not in ('source','cfhash')} for r in license_rows], 'licenseLinks':ledger['licenseLinks']}
public_bytes=(json.dumps(public,sort_keys=True,separators=(',',':'),ensure_ascii=False)+'\n').encode()
ledger['manifest']={'path':PREFIX+'manifest.json','bytes':len(public_bytes),'sha256':h(public_bytes),'cfhash':h(base64.b64encode(public_bytes)+b'json')[:32]}
encoded=(json.dumps(ledger,sort_keys=True,separators=(',',':'),ensure_ascii=False)+'\n').encode()
parser=argparse.ArgumentParser();parser.add_argument('--write',action='store_true');args=parser.parse_args()
manifest=root/'scripts/own/assets/optional-host-ledger.json';public_path=root/'scripts/own/assets/optional-host-manifest.json'
if args.write:manifest.write_bytes(encoded);public_path.write_bytes(public_bytes)
else:assert manifest.read_bytes()==encoded and public_path.read_bytes()==public_bytes
print(f'Originals: {len(files)} / {sum(f["bytes"] for f in files):,} B; distinct chunks: {len(objects)} / {sum(x["bytes"] for x in objects.values()):,} B. Exact notices/source offers: {len(license_rows)} / {sum(x["bytes"] for x in license_rows):,} B. Ledger: {len(encoded):,} B SHA {h(encoded)}. Public manifest: {len(public_bytes):,} B SHA {h(public_bytes)}; total proposed public paths {len(objects)+len(license_rows)+1}; no upload.')
