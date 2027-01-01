#!/usr/bin/env python3
"""Exact signed v3 group part metadata and source contract. No network or Android build."""
from pathlib import Path
from collections import defaultdict
import json, hashlib, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex/own';assets=root/'android/app/src/main/assets'
ledger_raw=(root/'scripts/own/assets/optional-host-ledger.json').read_bytes()
assert hashlib.sha256(ledger_raw).hexdigest()=='d9e2cb95f955201298c794d26121c719087ea15a63cfc132192e81300b7661ca'
ledger=json.loads(ledger_raw);objects={x['sha256']:x['bytes'] for x in ledger['objects']}
data={};parts=defaultdict(list)
for line in (assets/'lean-data.tsv').read_text().splitlines():
 group,path,n,sha,count=line.split('\t'); data[group,path]=(int(n),sha,int(count))
for line in (assets/'lean-chunks.tsv').read_text().splitlines():
 group,path,i,offset,n,digest=line.split('\t');parts[group,path].append((int(i),int(offset),int(n),digest))
assert data.keys()==parts.keys()
def valid(pin,rows):
 if len(rows)!=pin[2]:return False
 offset=0
 for i,(index,start,n,digest) in enumerate(rows):
  if (index,start)!=(i,offset) or not 0<n<=20*1024*1024 or objects.get(digest)!=n:return False
  offset+=n
 return offset==pin[0] and (pin[2]!=1 or rows[0][3]==pin[1])
for key,pin in data.items():
 rows=parts[key];assert valid(pin,rows)
 assert not valid(pin,rows[:-1])
 assert not valid(pin,[(rows[0][0],rows[0][1]+1,rows[0][2],rows[0][3])]+rows[1:])
 assert not valid(pin,[(rows[0][0],rows[0][1],rows[0][2],'0'*64)]+rows[1:])
 assert not valid(pin,[(rows[0][0],rows[0][1],rows[0][2]+1,rows[0][3])]+rows[1:])
 if len(rows)>1:assert not valid(pin,rows[::-1])
transfer=(src/'prediction/V3AssetTransfer.kt').read_text();store=(src/'prediction/LeanData.kt').read_text();ui=(src/'settings/LeanTypingReadiness.kt').read_text()
checks=[
 'const val available = true' in transfer and 'v3-public-continuity-20270101.md' in transfer and all(x in (root/'scripts/own/verify/evidence/v3-public-continuity-20270101.md').read_text() for x in ('4,802/4,802','79667cee-f56c-49c1-9470-27b788d0d3ac','86d6eb7c4ce033d4b68c8868608a7cbc8b96e5dc2c1585a530779be25692a862','Zero mismatches')),
 'if(!available)throw IOException' in transfer and 'if(!available||!stillWanted())return false' in transfer,
 'private const val ORIGIN = "https://h4x-assets.octa-i.workers.dev/v3/data/chunks/"' in transfer,
 'context.assets.open("lean-chunks.tsv")' in transfer and 'require(rows.keys==pins.keys)' in transfer,
 'require(parts.size==pin.chunks)' in transfer and 'part.offset==offset' in transfer,
 'parts.single().sha==pin.sha' in transfer,
 'URL(ORIGIN+part.sha+".bin").openConnection() as HttpsURLConnection' in transfer,
 'instanceFollowRedirects=false' in transfer and 'useCaches=false' in transfer and 'link.responseCode!=200' in transfer,
 'setRequestProperty("Accept-Encoding","identity")' in transfer and 'encoding.equals("identity",true)' in transfer,
 'length>=0L&&length!=part.bytes' in transfer and 'application/octet-stream' in transfer,
 'minOf(length.toLong(),remaining)' in transfer and 'stream?.read()!=-1' in transfer,
 'digest!!.update(buffer,offset,n)' in transfer and 'actual!=expected' in transfer,
 'stream?.close()' in transfer and 'connection?.disconnect()' in transfer,
 'if(closed||!wanted())throw IOException' in transfer and 'checkWanted()' in transfer,
 'LeanData.installVerified(context,key,stillWanted,accepted={pin->' in transfer and 'CachedParts(context.applicationContext,fragments,stillWanted,received)' in transfer,
 'written!=pin.bytes||!verified(tmp,pin,true)||!stillWanted()' in store and 'StandardCopyOption.ATOMIC_MOVE' in store,
 'if(verified(target,pin,true)){runCatching{accepted(pin)};continue}' in store and 'missingPins(context,key).sumOf{it.bytes}' in store,
 'if(ready)announce(context,group)' in store,
 'var running by remember(chosen){mutableStateOf(false)}' in ui and 'attempt++;running=true' in ui,
 'if(!V3AssetTransfer.available){running=false;return@LaunchedEffect}' in ui,
 'LaunchedEffect(chosen,running,attempt)' in ui and 'remember(chosen,attempt){MutableStateFlow(0L)}' in ui,
 'job.isActive&&LeanTyping.selectedGroups(context)==chosen' in ui,
 'selection.first.all{group->wanted()&&V3AssetTransfer.installGroup' in ui,
 'wanted()&&LeanTyping.missing(context).isEmpty()' in ui,
 'onClick={running=false}' in ui and 'if(V3AssetTransfer.available)' in ui,
 'absent to absent.sumOf{if(V3AssetTransfer.available)V3AssetTransfer.missingBytes(context,it)else LeanData.missingBytes(context,it)}' in ui,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for loc in ('values','values-es'):
 names={n.get('name') for n in ET.parse(root/f'android/app/src/main/res/{loc}/strings.xml').getroot()};assert {'lean_typing_downloading','lean_typing_download_failed'}<=names
print(f'{len(checks)} source bindings; {len(data)} originals / {sum(map(len,parts.values()))} pinned parts / {len({k[0] for k in data})} complete groups; {4*len(data)+sum(len(r)>1 for r in parts.values())} malformed metadata negatives; 2 EN/ES labels; route bound to complete host readback; no Android runtime/build.')
