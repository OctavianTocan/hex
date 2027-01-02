#!/usr/bin/env python3
"""Actual installed local Workerd/R2-binding HTTP integration, synthetic anonymous media only.
Use the isolated fixture-worker entry and private explicit storage; never point this at a live service.
Run phase1, restart only the disposable local Worker retaining its R2 storage, then phase2.
"""
import base64, hashlib, http.client, json, os, pathlib, sys, zipfile
CHUNK=64*1024*1024; DAY=86400000; NOW=1798899766000
BASE="http://127.0.0.1:8894";WORK=pathlib.Path(sys.argv[1]).resolve();PHASE=sys.argv[2]
assert WORK.is_dir() and PHASE in ("phase1","phase2","phase2-tail")
os.umask(0o077)
def token():return base64.urlsafe_b64encode(os.urandom(32)).decode().rstrip("=")
def sha(x):return hashlib.sha256(x).hexdigest()
def req(method,path,body=None,auth=None,at=NOW,headers=None,digest=False):
    conn=http.client.HTTPConnection("127.0.0.1",8894,timeout=60)
    h={"X-Fixture-Now":str(at),"Accept-Encoding":"identity",**(headers or {})}
    if auth:h["Authorization"]="Bearer "+auth
    if isinstance(body,dict):
        body=json.dumps(body).encode();h["Content-Type"]="application/json"
    try:
        conn.request(method,path,body=body,headers=h)
        r=conn.getresponse();hs=dict((k.lower(),v) for k,v in r.getheaders())
        if digest:
            hash=hashlib.sha256();n=0
            while b:=r.read(65536):hash.update(b);n+=len(b)
            return r.status,hs,(n,hash.hexdigest())
        data=r.read()
        if data and hs.get("content-type","").startswith("application/json"):data=json.loads(data)
        return r.status,hs,data
    finally:conn.close()

def ok(result,status):
    assert result[0]==status,(result[0],status,result[2] if isinstance(result[2],dict)else "non-json")
    return result[2]
def body_parts(path,offset,length): 
    with path.open("rb") as f:
        f.seek(offset)
        while length:
            b=f.read(min(65536,length));assert b;length-=len(b);yield b
def part_hash(path,offset,length):
    h=hashlib.sha256()
    for b in body_parts(path,offset,length):h.update(b)
    return h.hexdigest()
def chain(prior,index,n,digest):return sha(f"{prior}:{index}:{n}:{digest}".encode())
def upload(path,id,index,n,auth,digest,at=NOW):
    return req("PUT",f"/v1/uploads/{id}/parts/{index}",
        body_parts(path,index*CHUNK,n),auth,at,{"Content-Type":"application/octet-stream","Content-Length":str(n),"X-H4X-Part-Sha256":digest})
def invite(code):ok(req("POST","/fixture/invite",{"hash":sha(code.encode()),"expiresAt":NOW+DAY}),200)
def enroll(code,auth):return req("POST","/v1/enroll",{"invite":code,"bearerHash":sha(auth.encode())})
archive=WORK/"synthetic.zip";state=WORK/"state.json"
if PHASE=="phase1":
    assert not archive.exists() and not state.exists()
    media=WORK/"synthetic.bin"
    with media.open("xb") as f:f.truncate(CHUNK+187) # sparse source, no real recording
    with zipfile.ZipFile(archive,"x",compression=zipfile.ZIP_STORED) as z:
        z.writestr("transcript.txt","Synthetic fixture. No personal data.")
        z.write(media,"synthetic.bin")
    media.unlink()
    n=archive.stat().st_size;assert CHUNK<n<CHUNK+10000
    whole=part_hash(archive,0,n);a=token();b=token();code=token();key=os.urandom(16).hex()
    invite(code)
    ok(req("POST","/v1/uploads",{"size":str(n),"sha256":whole},headers={"Idempotency-Key":key}),401)
    ok(enroll(code,a),200);ok(enroll(code,a),200);ok(enroll(code,b),401)
    # A different valid local device may not access another upload.
    invite2=token();invite(invite2);ok(enroll(invite2,b),200)
    initial=ok(req("POST","/v1/uploads",{"size":str(n),"sha256":whole},a,headers={"Idempotency-Key":key}),201)
    id=initial["uploadId"];assert initial["offset"]=="0" and initial["chunkBytes"]==CHUNK
    ok(req("POST","/v1/uploads",{"size":str(n+1),"sha256":whole},a,headers={"Idempotency-Key":key}),409)
    d=part_hash(archive,0,CHUNK);first=ok(upload(archive,id,0,CHUNK,a,d),200)
    c=chain("0"*64,0,CHUNK,d)
    assert first["offset"]==str(CHUNK) and first["nextPart"]=="1" and first["chain"]==c
    ok(req("POST",f"/v1/uploads/{id}/complete",{"size":str(n),"sha256":whole,"chain":c,"parts":"1"},a),409)
    ok(req("POST",f"/v1/uploads/{id}/complete",{"size":str(n),"sha256":whole,"chain":c,"parts":"1"},b),404)
    with state.open("x") as f:json.dump(dict(id=id,a=a,key=key,whole=whole,n=n,chain=c),f)
    print("Local Worker actual enrollment one-use/idempotent/other-owner negatives, expected archive identity, first 64MiB part, incomplete completion rejection. Ready to restart local R2 runtime.")
else:
    s=json.loads(state.read_text());id,a,key,whole,n,c=(s[x] for x in ("id","a","key","whole","n","chain"))
    resume=ok(req("POST","/v1/uploads",{"size":str(n),"sha256":whole},a,headers={"Idempotency-Key":key}),200)
    if PHASE=="phase2":
        assert resume["offset"]==str(CHUNK) and resume["chain"]==c and resume["uploadId"]==id
        remain=n-CHUNK;d=part_hash(archive,CHUNK,remain)
        ok(upload(archive,id,1,remain,a,"0"*64),422)
        # A valid retry of the tiny final part after digest refusal.
        final=ok(upload(archive,id,1,remain,a,d),200);final_chain=chain(c,1,remain,d)
        assert final["offset"]==str(n) and final["chain"]==final_chain and final["nextPart"]=="2"
        ok(upload(archive,id,1,remain,a,d),200)
        args={"size":str(n),"sha256":whole,"chain":final_chain,"parts":"2"}
        ok(req("POST",f"/v1/uploads/{id}/complete",{**args,"chain":"f"*64},a),409)
        ready=ok(req("POST",f"/v1/uploads/{id}/complete",args,a,NOW+1000),200)
        assert ready["expiresAt"]==NOW+1000+DAY and ready["size"]==str(n) and ready["sha256"]==whole
        repeated=ok(req("POST",f"/v1/uploads/{id}/complete",args,a,NOW+5000),200)
        assert repeated["url"]==ready["url"] and repeated["expiresAt"]==ready["expiresAt"]
    else:
        ready=resume
        assert ready["status"]=="ready" and ready["size"]==str(n) and ready["sha256"]==whole
        args={"size":str(n),"sha256":whole,"chain":ready["chain"],"parts":"2"}
    assert ready["url"].startswith(BASE+"/a/")
    path=ready["url"][len(BASE):]
    read=req("GET",path,at=NOW+2000,digest=True);ok(read,200)
    assert read[2]==(n,whole) and read[1]["content-length"]==str(n) and read[1]["cache-control"].startswith("no-store")
    h=req("HEAD",path,at=NOW+3000);ok(h,200)
    assert h[1]["x-h4x-size"]==str(n) and h[1]["accept-ranges"]=="bytes"
    start,end=CHUNK-7,CHUNK+9
    r=req("GET",path,at=NOW+4000,headers={"Range":f"bytes={start}-{end}"})
    with archive.open("rb") as f:f.seek(start);expected=f.read(end-start+1)
    assert ok(r,206)==expected and r[1]["content-range"]==f"bytes {start}-{end}/{n}"
    ok(req("GET",path,at=NOW+4000,headers={"Range":f"bytes={n}-"}),416)
    suffix=ok(req("GET",path,at=NOW+4000,headers={"Range":"bytes=-17"}),206)
    with archive.open("rb") as f:f.seek(-17,2);assert suffix==f.read()
    ok(req("HEAD",path,at=ready["expiresAt"]-1),200)
    ok(req("HEAD",path,at=ready["expiresAt"]),404)
    ok(req("GET",path,at=ready["expiresAt"],headers={"Range":"bytes=0-8"}),404)
    ok(req("POST",f"/v1/uploads/{id}/complete",args,a,ready["expiresAt"]),410)
    for i in range(2):ok(req("POST","/fixture/cleanup",at=ready["expiresAt"]+i+1),200)
    assert ok(req("GET","/fixture/count",at=ready["expiresAt"]+5),200)=={"chunks":0,"public":0,"sessions":0}
    with zipfile.ZipFile(archive) as z:assert z.testzip() is None
    print(f"Restarted actual local Worker/R2: {n}B two-part ZIP, exact SHA/ordered chain, incorrect digest refused, retry idempotency, exact public GET and cross-part range, hard 24h expiry including HEAD/Range, actual scoped cleanup, receiving ZIP CRC valid. No live service or personal recording.")
