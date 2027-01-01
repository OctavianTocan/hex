#!/usr/bin/env python3
"""Offline full static-asset plan. Never makes network requests or copies MP3 files.
The existing v1 pilot stays byte-identical; a complete immutable v2 is separate.
Only the root/authorized release actor can submit the plan to the existing worker.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import sys
import base64
import io
import tarfile

parents=Path(__file__).resolve().parents
# verify-tree can be streamed via stdin to an external-only receiver; it never uses source assets.
ROOT=parents[3] if len(parents)>3 else Path.cwd()
ASSETS=ROOT/'android/app/src/main/assets'
BANK_SHA='cc77eba32e7a1a7b9f30a5032df6c5f980e6702c1833a7b2399c470f92c4bbb0'
LICENSE_SHA='5852b36e440ecee3148448235b4b518eff818bb7ce794fa714150f24d5a5ac3b'
PILOT_SHA='20ecb3949717386ec87cdb1bc63266b660552976aa9e08a88a519066cf0a7a61'
BANK_SIZE=37_148_544
FULL_SHA='598a0ebf9ec45dff9ae15c075d206733d9c1d93af246abbc87192dc4bc81da2d'
CLOUDFLARE_SHA='4bcaf2ab78f957b4fb7ff24ca6706553e13389b70f6036679f87d5cb79a81bed'
INDEX_SHA='f3c2d4feedb5fb82ebeae366f8f453af731f863ac28d6bf368060cd2bdcc80cc'

def sha(data):return hashlib.sha256(data).hexdigest()
def cfhash(data,extension):
    # Same as the existing v1 upload and Wrangler: base64(file bytes) + final extension without dot.
    return hashlib.sha256(base64.b64encode(data)+extension.encode('ascii')).hexdigest()[:32]
def encoded(data):return (json.dumps(data,ensure_ascii=False,separators=(',',':'))+'\n').encode()
def catalog():
    rows=[row.split('\t') for row in (ASSETS/'tonette.tsv').read_text().splitlines()]
    result={name:(int(offset),int(length),int(ms),digest) for name,offset,length,ms,digest in rows}
    assert len(rows)==len(result)==4571
    return result

def verify_bank(rows):
    whole=hashlib.sha256();at=0;by_hash={}
    with (ASSETS/'tonette.bin').open('rb') as bank:
        for name,(offset,n,ms,digest) in rows.items():
            assert re.fullmatch(r'[a-z0-9-]+/[a-z0-9-]+',name)
            assert offset==at and 0<n<=36096 and 0<ms<=5000 and re.fullmatch(r'[0-9a-f]{64}',digest)
            data=bank.read(n)
            assert len(data)==n and sha(data)==digest,name
            whole.update(data);at+=n
            prev=by_hash.setdefault(digest,(offset,n,cfhash(data,"mp3")))
            assert prev[1:]==(n,cfhash(data,"mp3")),name
        assert not bank.read(1) and at==BANK_SIZE and whole.hexdigest()==BANK_SHA
    assert len(by_hash)==4568 and sum(n for _,n,_ in by_hash.values())==37_137_024
    return by_hash

def plan(pilot,output):
    assert not output.exists() and not output.is_symlink(),'choose a new exact output directory'
    rows=catalog();by_hash=verify_bank(rows)
    license_bytes=(ASSETS/'licenses/tonette.txt').read_bytes()
    assert sha(license_bytes)==LICENSE_SHA
    pilot_manifest=(pilot/'manifest.json').read_bytes()
    assert sha(pilot_manifest)==PILOT_SHA and (pilot/'LICENSE.txt').read_bytes()==license_bytes
    old=json.loads(pilot_manifest)
    assert old['format']==1 and old['catalog']=='tonette' and old['bank_sha256']==BANK_SHA
    assert old['complete'] is False and len(old['items'])==4 and old['license_sha256']==LICENSE_SHA
    manifest={'format':1,'catalog':'tonette','bank_sha256':BANK_SHA,'license':'MIT','license_sha256':LICENSE_SHA,
              'complete':True,'items':[{'id':name,'bytes':n,'duration_ms':ms,'sha256':digest,'path':f'/v2/tonette/{digest}.mp3'} for name,(_,n,ms,digest) in sorted(rows.items())]}
    full=encoded(manifest)
    assert sha(full)==FULL_SHA
    routes={};sources={}
    def add(path,digest,n,kind,short,offset=None):
        # Cloudflare upload manifest requires 2..32 hex characters, whereas the app always checks full SHA-256.
        assert re.fullmatch(r'[a-f0-9]{32}',short)
        identity={'sha256':digest,'size':n,'kind':kind,'extension':path.rsplit('.',1)[1]}
        if offset is not None:identity['offset']=offset
        prior=sources.setdefault(short,identity)
        assert prior==identity,'upload digest prefix collision'
        assert path not in routes
        routes[path]={'hash':short,'size':n}
    add('/v1/tonette/manifest.json',PILOT_SHA,len(pilot_manifest),'pilot_manifest',cfhash(pilot_manifest,'json'))
    add('/v1/tonette/LICENSE.txt',LICENSE_SHA,len(license_bytes),'license',cfhash(license_bytes,'txt'))
    for item in old['items']:
        _,n,ms,digest=rows[item['id']]
        assert item=={'id':item['id'],'bytes':n,'duration_ms':ms,'sha256':digest,'path':f'/v1/tonette/{digest}.mp3'}
        data=(pilot/f'{digest}.mp3').read_bytes()
        assert len(data)==n and sha(data)==digest
        add(item['path'],digest,n,'bank',cfhash(data,'mp3'),by_hash[digest][0])
    for digest,(offset,n,short) in sorted(by_hash.items()):add(f'/v2/tonette/{digest}.mp3',digest,n,'bank',short,offset)
    add('/v2/tonette/LICENSE.txt',LICENSE_SHA,len(license_bytes),'license',cfhash(license_bytes,'txt'))
    add('/v2/tonette/manifest.json',sha(full),len(full),'full_manifest',cfhash(full,'json'))
    assert len(routes)==4576 and len(sources)==4571 and max(x['size'] for x in routes.values())<25*1024*1024
    assert sha(encoded({'manifest':routes}))==CLOUDFLARE_SHA and sha(encoded(sources))==INDEX_SHA
    output.mkdir(parents=False,exist_ok=False)
    # Exact plan metadata only: no audio copied. Pilot manifest/license are tiny immutable metadata.
    for name,data in [('manifest-v2.json',full),('manifest-v1.json',pilot_manifest),('LICENSE.txt',license_bytes),
                      ('cloudflare-manifest.json',encoded({'manifest':routes})),('source-index.json',encoded(sources))]:
        with (output/name).open('xb') as f:f.write(data)
        assert (output/name).read_bytes()==data
        print(name,len(data),sha(data))
    print(f'{len(rows)} selectable IDs; {len(by_hash)} distinct MP3s; {len(routes)} paths, {len(sources)} unique upload bodies including both manifests and license; audio bytes 37137024. No audio files written or network used.')

def read_plan(plan_dir):
    raw=(plan_dir/'cloudflare-manifest.json').read_bytes()
    index=(plan_dir/'source-index.json').read_bytes()
    assert sha(raw)==CLOUDFLARE_SHA and sha(index)==INDEX_SHA
    routes=json.loads(raw)['manifest'];sources=json.loads(index)
    assert len(routes)==4576 and len(sources)==4571
    return routes,sources

def verify_tree(root):
    """Independent byte readback of already materialized static directory, no network."""
    routes,index=read_plan(root/'evidence')
    actual={'/'+str(x.relative_to(root/'assets')) for x in (root/'assets').rglob('*') if x.is_file()}
    assert actual==routes.keys()
    counts={};sizes={};unique={}
    for name,entry in routes.items():
        p=root/'assets'/name[1:]
        assert not p.is_symlink() and p.is_file()
        data=p.read_bytes();i=index[entry['hash']]
        assert len(data)==entry['size']==i['size'] and sha(data)==i['sha256']
        assert cfhash(data,p.suffix[1:])==entry['hash']
        if p.suffix=='.mp3':assert p.stem==i['sha256']
        version=name.split('/')[1];counts[version]=counts.get(version,0)+1;sizes[version]=sizes.get(version,0)+len(data)
        unique[entry['hash']]=len(data)
    assert sha((root/'assets/v1/tonette/manifest.json').read_bytes())==PILOT_SHA
    assert sha((root/'assets/v2/tonette/manifest.json').read_bytes())==FULL_SHA
    assert sha((root/'assets/v1/tonette/LICENSE.txt').read_bytes())==sha((root/'assets/v2/tonette/LICENSE.txt').read_bytes())==LICENSE_SHA
    assert counts=={'v1':6,'v2':4570} and sizes=={'v1':63233,'v2':38149348} and len(unique)==4571
    print('All exact paths, lengths, SHA-256 and Wrangler hashes verified:',counts,sizes,'unique bytes:',sum(unique.values()))

def stream_bucket(plan_dir,hashes_file,boundary):
    """Emit one returned Cloudflare bucket to stdout, for an explicitly authorized release pipeline.
    Every part uses the retained full SHA-256/length before emission. No network here.
    Caller must not print stdout to chat/logs or inspect account credentials.
    """
    assert re.fullmatch(r'[A-Za-z0-9_-]{16,70}',boundary)
    _,sources=read_plan(plan_dir)
    hashes=json.loads(hashes_file.read_text())
    assert isinstance(hashes,list) and len(hashes)==len(set(hashes)) and hashes
    assert all(isinstance(h,str) and re.fullmatch(r'[a-f0-9]{32}',h) and h in sources for h in hashes)
    out=sys.stdout.buffer
    with (ASSETS/'tonette.bin').open('rb') as bank:
        for h in hashes:
            i=sources[h];kind=i['kind']
            if kind=='bank':
                bank.seek(i['offset']);data=bank.read(i['size']);mime='audio/mpeg'
            elif kind in ('pilot_manifest','full_manifest','license'):
                name={'pilot_manifest':'manifest-v1.json','full_manifest':'manifest-v2.json','license':'LICENSE.txt'}[kind]
                data=(plan_dir/name).read_bytes();mime='text/plain' if kind=='license' else 'application/json'
            else:raise ValueError('unknown source')
            assert len(data)==i['size'] and sha(data)==i['sha256'] and cfhash(data,i['extension'])==h
            # This is the documented direct-upload format (base64=true).
            out.write(f'--{boundary}\r\nContent-Disposition: form-data; name="{h}"; filename="{h}"\r\nContent-Type: {mime}\r\n\r\n'.encode())
            out.write(base64.b64encode(data));out.write(b'\r\n')
        out.write(f'--{boundary}--\r\n'.encode())

def stream_tree(plan_dir):
    """Emit a tar stream of only exact public licensed assets; no local audio staging.
    The receiver must extract to a new approved external directory (not the root SSD).
    Metadata is outside the static asset directory. No network here.
    """
    routes,sources=read_plan(plan_dir)
    assert sha((plan_dir/'manifest-v2.json').read_bytes())==FULL_SHA
    with (ASSETS/'tonette.bin').open('rb') as bank,tarfile.open(fileobj=sys.stdout.buffer,mode='w|') as tar:
        def file(path,data):
            info=tarfile.TarInfo(path);info.size=len(data);info.mode=0o644
            tar.addfile(info,io.BytesIO(data))
        for path,entry in routes.items():
            assert re.fullmatch(r'/v[12]/tonette/(?:[a-f0-9]{64}\.mp3|manifest\.json|LICENSE\.txt)',path)
            h=entry['hash'];i=sources[h];kind=i['kind']
            if kind=='bank':
                bank.seek(i['offset']);data=bank.read(i['size'])
            else:
                name={'pilot_manifest':'manifest-v1.json','full_manifest':'manifest-v2.json','license':'LICENSE.txt'}[kind]
                data=(plan_dir/name).read_bytes()
            assert len(data)==i['size']==entry['size'] and sha(data)==i['sha256'] and cfhash(data,i['extension'])==h
            file('assets'+path,data)
        for name in ('cloudflare-manifest.json','source-index.json'):
            file('evidence/'+name,(plan_dir/name).read_bytes())

def main():
    if not __debug__:raise SystemExit('Do not disable verification assertions.')
    parser=argparse.ArgumentParser(description=__doc__);commands=parser.add_subparsers(dest='command',required=True)
    p=commands.add_parser('plan');p.add_argument('--pilot',type=Path,required=True);p.add_argument('--output',type=Path,required=True)
    s=commands.add_parser('stream-bucket');s.add_argument('--plan',type=Path,required=True);s.add_argument('--hashes',type=Path,required=True);s.add_argument('--boundary',required=True)
    t=commands.add_parser('stream-tree');t.add_argument('--plan',type=Path,required=True)
    v=commands.add_parser('verify-tree');v.add_argument('--root',type=Path,required=True)
    args=parser.parse_args()
    if args.command=='plan':plan(args.pilot,args.output)
    elif args.command=='stream-bucket':stream_bucket(args.plan,args.hashes,args.boundary)
    elif args.command=='stream-tree':stream_tree(args.plan)
    else:verify_tree(args.root)
if __name__=='__main__':main()
