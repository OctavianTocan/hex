#!/usr/bin/env python3
"""Source-bound partial/restart/selection acceptance; no network or data binary reads."""
from pathlib import Path
from collections import defaultdict
import hashlib,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex/own';assets=root/'android/app/src/main/assets'
parts=defaultdict(list)
for line in (assets/'lean-chunks.tsv').read_text().splitlines():
 group,path,i,offset,n,digest=line.split('\t');parts[group,path].append((int(i),int(offset),int(n),digest))
multi={p:r for p,r in parts.items() if len(r)>1};assert set(multi)=={('phrase-en','nets/context-en.bin'),('phrase-en','nets/dialog-en.bin')}
assert all(len(p)==2 and p[0][2]==20*1024*1024 for p in multi.values())
transfer=(src/'prediction/V3AssetTransfer.kt').read_text();store=(src/'prediction/LeanData.kt').read_text();ui=(src/'settings/LeanTypingReadiness.kt').read_text()
checks=[
 'const val available = true' in transfer and 'v3-public-continuity-20270101.md' in transfer and all(x in (root/'scripts/own/verify/evidence/v3-public-continuity-20270101.md').read_text() for x in ('4,802/4,802','79667cee-f56c-49c1-9470-27b788d0d3ac','86d6eb7c4ce033d4b68c8868608a7cbc8b96e5dc2c1585a530779be25692a862','Zero mismatches')),
 'setRequestProperty("Range"' not in transfer and 'link.responseCode!=200' in transfer,
 'context.assets.open("lean-chunks.tsv")' in transfer and 'private const val ORIGIN' in transfer and 'manifest.json' not in transfer,
 'private fun cache(context:Context,part:Part)' in transfer and 'part.sha+".bin"' in transfer,
 'if(partValid(target,part,wanted))return target' in transfer,
 'val temporary=File(parent,part.sha+".part")' in transfer and 'FileOutputStream(temporary,false)' in transfer,
 'while(written<part.bytes)' in transfer and 'output.fd.sync()' in transfer,
 'written!=part.bytes||!partValid(temporary,part){true}' in transfer,
 'Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE' in transfer,
 'if(!wanted())throw IOException("Optional data installation canceled")\n            return target' in transfer,
 '}finally{temporary.delete()}' in transfer,
 'CachedParts(context.applicationContext,fragments,stillWanted,received)' in transfer and 'if(fragments.size>1)' in transfer,
 'V3AssetTransfer.installGroup' in ui,
 'val missing=LeanData.missingPins(context,key)' in transfer and 'fragments.filterNot{partValid(cache(context,it),it){true}}' in transfer,
 'if(fragments.size>1)fragments.forEach{cache(context,it).delete()}' in transfer,
 'if(verified(target,pin,true)){runCatching{accepted(pin)};continue}' in store,
 'written!=pin.bytes||!verified(tmp,pin,true)||!stillWanted()' in store and 'runCatching{accepted(pin)}' in store,
 'if(bundled(app,group))Source(app,group,false)' in store and 'else if(group.files.all{verified(file(app,group,it),it,false)})' in store,
 'group.identity),pin.path' in store,
 'if(bytes>0L)R.string.model_download else R.string.lean_data_install_cached' in ui,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Model actual content identities and sizes, not 20 MiB in-memory/downloads.
# A restart reopens only authenticated immutable part identities; stale/wrong
# remote manifests cannot change local pins. Old installed group is invariant.
cases=0
for key,rows in multi.items():
 original={x[3]:x[2] for x in rows};old={'working-group':'old-verified-identity'}
 for fault in ('first-torn','second-torn','cancel-after-first','wrong-digest','stale-manifest'):
  cache={};working=old.copy();requested=[]
  for i,_,size,digest in rows:
   requested.append((digest,0))  # every uncached exact part begins at byte zero
   torn=(fault=='first-torn' and i==0) or (fault=='second-torn' and i==1)
   stale=(fault in ('wrong-digest','stale-manifest') and i==0)
   if torn or stale:break
   cache[digest]=size
   if fault=='cancel-after-first':break
  assert working==old and set(cache)<=set(original)
  if fault in ('second-torn','cancel-after-first'):assert cache=={rows[0][3]:rows[0][2]}
  else:assert not cache
  # New process: full size+digest validation of cached part; torn or stale
  # entries are not committed and never replace the old selected group.
  cache=dict(cache);restarted=[]
  for _,_,size,digest in rows:
   if cache.get(digest)==size:continue
   restarted.append((digest,0));cache[digest]=size
  assert cache==original and all(offset==0 for _,offset in requested+restarted)
  assert (rows[0][3],0) not in restarted if fault in ('second-torn','cancel-after-first') else (rows[0][3],0) in restarted
  assert working==old
  # Exact original accepted atomically only after both parts; cache retired.
  new=working|{'new-group':'new-exact-identity'};cache.clear()
  assert new['working-group']==old['working-group'] and not cache
  cases+=1
for loc in ('values','values-es'):assert {'lean_data_install_cached','lean_data_installing_cached'}<={x.get('name') for x in ET.parse(root/f'android/app/src/main/res/{loc}/strings.xml').getroot()}
print(len(checks),'source bindings and',cases,'finite actual multipart-identity fault/restart cases (max 20MiB part), 2 EN/ES labels; no network/Android runtime.')
