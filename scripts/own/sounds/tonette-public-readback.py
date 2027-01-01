#!/usr/bin/env python3
"""Read-only public verification of the exact approved static Tonette worker.
No downloaded files, no auth, no retries on mismatch/HTTP error/rate limit,
bounded concurrent HTTPS connections and global request pace.
"""
import argparse
import hashlib
import http.client
import json
from pathlib import Path
import queue
import ssl
import threading
import time
from datetime import datetime,timezone

HOST='h4x-assets.octa-i.workers.dev'
MANIFEST_SHA='4bcaf2ab78f957b4fb7ff24ca6706553e13389b70f6036679f87d5cb79a81bed'
INDEX_SHA='f3c2d4feedb5fb82ebeae366f8f453af731f863ac28d6bf368060cd2bdcc80cc'
MIME={'mp3':'audio/mpeg','json':'application/json','txt':'text/plain'}
WORKERS=6
RATE=12

def sha(b):return hashlib.sha256(b).hexdigest()
def run(plan,ca):
    raw=(plan/'cloudflare-manifest.json').read_bytes();idx=(plan/'source-index.json').read_bytes()
    if sha(raw)!=MANIFEST_SHA or sha(idx)!=INDEX_SHA:raise SystemExit('Exact source manifest mismatch')
    routes=json.loads(raw)['manifest'];index=json.loads(idx)
    if len(routes)!=4576 or len(index)!=4571:raise SystemExit('Unexpected source count')
    # v1 pilot and full manifest/license first; do not make further requests on any mismatch.
    jobs=queue.Queue()
    for path in sorted(routes,key=lambda p:(0 if p.startswith('/v1/') else 1 if not p.endswith('.mp3') else 2,p)):
        jobs.put(path)
    context=ssl.create_default_context(cafile=str(ca) if ca else None)
    lock=threading.Lock();pace=threading.Lock();stop=threading.Event()
    started=time.monotonic();next_at=started;results={};errors=[];latency=[];mime_counts={}
    def request(c,path,wanted,expected):
        begin=time.monotonic()
        c.request('GET',path,headers={'User-Agent':'H4X-static-release-readback/1','Accept-Encoding':'identity'})
        response=c.getresponse()
        data=response.read(wanted+1)
        if response.status!=expected:raise RuntimeError(f'HTTP {response.status}, wanted {expected}')
        if len(data)>wanted:raise RuntimeError('oversized response')
        return data,response.getheader('Content-Type','').split(';',1)[0].strip().lower(),time.monotonic()-begin
    # Manifest verification before bulk transfer using the same actual HTTPS host.
    c=http.client.HTTPSConnection(HOST,context=context,timeout=15)
    try:
        for path in ['/v1/tonette/manifest.json','/v2/tonette/manifest.json','/v1/tonette/LICENSE.txt','/v2/tonette/LICENSE.txt']:
            entry=routes[path];source=index[entry['hash']]
            data,mime,elapsed=request(c,path,entry['size'],200)
            if len(data)!=entry['size'] or sha(data)!=source['sha256'] or mime!=MIME[source['extension']]:raise RuntimeError('manifest/license byte/type mismatch: '+path)
        missing='/v2/tonette/nonexistent-readback-20270101.mp3'
        _,_,_=request(c,missing,4096,404)
        print('Exact public v1/v2 manifests + licenses 200, correct MIME and SHA; missing404. Starting full readback.',flush=True)
    finally:c.close()
    def worker():
        nonlocal next_at
        c=http.client.HTTPSConnection(HOST,context=context,timeout=15)
        try:
            while not stop.is_set():
                try:path=jobs.get_nowait()
                except queue.Empty:return
                with pace:
                    pause=max(0,next_at-time.monotonic());next_at=max(time.monotonic(),next_at)+1/RATE
                if stop.wait(pause):return
                entry=routes[path];source=index[entry['hash']]
                try:
                    data,mime,elapsed=request(c,path,entry['size'],200)
                    if len(data)!=entry['size'] or sha(data)!=source['sha256'] or mime!=MIME[source['extension']]:raise RuntimeError(f'byte/hash/type mismatch; actual {len(data)}B {mime}')
                    with lock:
                        results[path]=source['sha256'];latency.append(elapsed*1000);mime_counts[mime]=mime_counts.get(mime,0)+1
                        if len(results)%256==0:print(f'Verified {len(results)}/{len(routes)} exact paths, elapsed {time.monotonic()-started:.1f}s',flush=True)
                except (RuntimeError,OSError,http.client.HTTPException) as e:
                    with lock:errors.append((path,str(e)))
                    stop.set();return
                finally:jobs.task_done()
        finally:c.close()
    threads=[threading.Thread(target=worker) for _ in range(WORKERS)]
    for thread in threads:thread.start()
    for thread in threads:thread.join()
    completed=datetime.now(timezone.utc).isoformat();duration=time.monotonic()-started
    verified=sorted(results.items());receipt=sha(''.join(f'{path}\t{digest}\n' for path,digest in verified).encode())
    counts={v:sum(p.startswith('/'+v+'/') for p in results) for v in ('v1','v2')}
    audio=len({results[p] for p in results if p.endswith('.mp3') and p.startswith('/v2/')})
    delay=sorted(latency)
    quantiles={f'p{q}_ms':round(delay[min(len(delay)-1,int((len(delay)-1)*q/100))],2) for q in (50,95,99)} if delay else {}
    print(json.dumps({'completed_utc':completed,'elapsed_s':round(duration,2),'exact_verified_paths':len(results),'expected':len(routes),'versions':counts,'v2_distinct_audio':audio,'missing_status':404,'mime_counts':mime_counts,'bytes_verified':sum(routes[p]['size'] for p in results),'receipt_sha256':receipt,'http_latency':quantiles,'failures':errors},sort_keys=True),flush=True)
    if errors or len(results)!=len(routes):raise SystemExit(1)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--plan',type=Path,required=True);parser.add_argument('--ca-file',type=Path)
    args=parser.parse_args();run(args.plan,args.ca_file)
