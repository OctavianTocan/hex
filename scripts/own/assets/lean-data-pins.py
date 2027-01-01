#!/usr/bin/env python3
"""Pin existing public data bytes, without copying blobs or contacting any host.
20 MiB chunks stay below the ordinary Cloudflare static individual asset limit.
The client will verify the assembled original file as well as each chunk.
"""
from pathlib import Path
import hashlib, argparse
root=Path(__file__).resolve().parents[3]
assets=root/'android/app/src/main/assets'
chunk_size=20*1024*1024
rows=[]; chunks=[]
def add(group,path,source=None):
 p=source or assets/path; full=hashlib.sha256(); size=0; count=0
 with p.open('rb') as f:
  while True:
   part=hashlib.sha256(); n=0
   while n<chunk_size:
    block=f.read(min(1024*1024,chunk_size-n))
    if not block:break
    full.update(block);part.update(block); n+=len(block)
   if not n:break
   chunks.append((group,path,str(count),str(size),str(n),part.hexdigest()));size+=n;count+=1
 assert size==p.stat().st_size and count>0
 rows.append((group,path,str(size),full.hexdigest(),str(count)))
for lang in ('en','es','de','fr','pt','it','nb'):
 for p in sorted((assets/'typing').glob(lang+'.*')):add('dictionary-'+lang,'typing/'+p.name)
for lang in ('en','es','de','fr','pt'):
 for stem,ext in [('phrases','dat'),('dialog','bin'),('rank','bin'),('context','bin'),('wide','bin'),('memory','bin'),('start','tsv')]:add('phrase-'+lang,'nets/'+stem+'-'+lang+'.'+ext)
for name in ('letters.f16','swipe.f16'):add('shared-swipe','nets/'+name)
for name in ('sentence.f16','sentence.txt'):add('shared-sentence','nets/'+name)
# Classic and its borrowed Signature/error stay bundled for normal feedback.
for p in sorted((root/'resources/audio/sounds').glob('*/*.wav')):
 if p.parent.name in {'signature','click','soft','wood','analog','thock'} and p.name in {'start.wav','stop.wav','done.wav','cancel.wav','error.wav'} and not (p.parent.name=='signature' and p.name=='error.wav'):
  add('cue-'+p.parent.name,'sounds/'+p.parent.name+'/'+p.name,p)
for p in sorted((assets/'sounds').glob('*/*.wav')):
 add('cue-'+p.parent.name,'sounds/'+p.parent.name+'/'+p.name,p)
for p in sorted((assets/"espeak").rglob("*")):
 if p.is_file():add("voice-phonemes",p.relative_to(assets).as_posix(),p)
assert len({r[1] for r in rows})==len(rows)
assert all(int(c[4])<=chunk_size for c in chunks)
for name,data in [('lean-data.tsv',rows),('lean-chunks.tsv',chunks)]:
 content=''.join('\t'.join(r)+'\n' for r in data)
 parser=argparse.ArgumentParser(add_help=False);parser.add_argument('--write',action='store_true');args,_=parser.parse_known_args()
 path=assets/name
 if args.write:path.write_text(content)
 else:assert path.read_text()==content,name
 print(name,len(data),len(content),hashlib.sha256(content.encode()).hexdigest())
print('original files',len(rows),'raw bytes',sum(int(r[2]) for r in rows),'chunks',len(chunks),'unique chunk SHA',len({r[-1] for r in chunks}))
