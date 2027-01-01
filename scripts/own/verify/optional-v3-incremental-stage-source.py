#!/usr/bin/env python3
"""Private journal/pause guards in memory only, actual stage still required."""
from pathlib import Path
import runpy,stat
root=Path(__file__).resolve().parents[3];script=root/'scripts/own/assets/optional-host-stage.py';m=runpy.run_path(str(script));R=m['OldReceipt'];encode=m['encoded'];sha=m['sha']
# Actual pinned prior ledger identity in the journal header; synthetic row is
# used only to exercise canonical journal/chain and exact metadata binding.
path='/v1/tonette/synthetic.mp3';whole='1'*64;short='2'*32;size=123
r=object.__new__(R);r.routes={path:{'hash':short,'size':size}};r.index={short:{'sha256':whole,'size':size}};r.rows={};r.sequence=0;r.previous='0'*64
row={'path':path,'identity':[1,9,size,100,200,stat.S_IFREG|0o600],'bytes':size,'sha256':whole,'cfhash':short,'verifiedAtNs':123}
def body(row,seq=0,previous='0'*64):return {'schema':1,'routesSha256':m['OLD_ROUTES'],'sourceIndexSha256':m['OLD_INDEX'],'sequence':seq,'previous':previous,'rows':[row]}
raw=encode(body(row));assert r.decoded(raw)==[row];r.accept(raw);assert r.sequence==1 and r.previous==sha(raw) and r.rows[path]==row
negatives=[body(row),body(row,1,'3'*64),body(row|{'sha256':'4'*64},1,r.previous),body(row|{'cfhash':'5'*32},1,r.previous),body(row|{'bytes':size+1},1,r.previous),body(row|{'identity':[1,9,size,100,200,stat.S_IFLNK]},1,r.previous),body(row|{'path':'/v2/unknown'},1,r.previous)]
for invalid in negatives:
 try:r.decoded(encode(invalid))
 except (ValueError,KeyError):pass
 else:raise AssertionError('stale/invalid receipt was accepted')
changed=row|{'identity':[1,9,size,100,201,stat.S_IFREG|0o600],'verifiedAtNs':124};assert changed['identity']!=r.rows[path]['identity'];r.accept(encode(body(changed,1,r.previous)));assert r.rows[path]==changed
try:r.decoded(encode(body(changed,2,r.previous))+b' ')
except ValueError:pass
else:raise AssertionError('noncanonical receipt')
s=script.read_text();checks=[
 'pause_guard()' in s and 'quiet == 3' in s and 'pressure(initial=True)' in s,
 'time.sleep(10)' in s and 'No sustained quiet after 180s' in s,
 'self.folder.mkdir(mode=0o700, exist_ok=False)' in s and 'journal must be private' in s,
 'os.O_EXCL|os.O_NOFOLLOW,0o600' in s and 'self.private_file(tmp)' in s,
 'raw==encoded(body)' in s and 'body[\'previous\']==self.previous' in s,
 'self.previous=sha(raw);self.sequence+=1' in s,
 'before=file_identity(p,device)' in s and "prior['identity']==before" in s,
 'info.st_ctime_ns' in s and 'info.st_mtime_ns' in s and 'info.st_ino' in s,
 'before==after and len(d)==row[\'size\']==entry[\'size\'] and sha(d)==entry[\'sha256\']' in s and "cfhash(d,path)==row['hash']" in s,
 'require(receipt.rows.keys()==routes.keys()' in s and 'require(seen==set(routes)' in s,
 'after, old_receipt = verify_old(device)' in s and 'require(after==prior' in s,
 'rename_noreplace(stage / \'v3\', TARGET / \'assets/v3\')' in s,
 "'oldReadbackLastSha256': old_receipt.previous" in s,
 'os.fsync(f.fileno())' in s and 'sync_directory(self.folder)' in s,
 'rename_noreplace(tmp,self.folder/f\'batch-' in s,
 'require(len(combined) == 4802' in s,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
print(len(checks),'source bindings and',len(negatives)+1,'canonical stale/tampered journal negatives, actual byte/metadata/readback still required; no file/network writes.')
