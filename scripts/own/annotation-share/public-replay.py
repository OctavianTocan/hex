#!/usr/bin/env python3
"""Actual public HTTPS synthetic protocol replay. Only a task-owned invitation
and known generated synthetic ZIP. All tokens read from private fixture file,
never stdout/argv. No personal capture or owner enrollment credential."""
import hashlib,json,pathlib,subprocess,sys,time,urllib.parse,zipfile
p=pathlib.Path(sys.argv[1]).resolve();s=json.loads((p/"synthetic-state.json").read_text())
origin="https://h4x-annotation-share.octa-i.workers.dev"
def sha(x):return hashlib.sha256(x).hexdigest()
def req(method,path,body=None,auth=None,headers=None):
    assert path.startswith("/") and not path.startswith("//")
    config=["silent","show-error","max-time = 30",'proto = "=https"',f'url = "{origin+path}"']
    if method=="HEAD":config+=["head"]
    else:config+=[f'request = "{method}"']
    h={"Accept-Encoding":"identity",**(headers or {})}
    if auth:h["Authorization"]="Bearer "+auth
    if isinstance(body,dict):
        body=json.dumps(body).encode();h["Content-Type"]="application/json"
    for k,v in h.items():config+=["header = "+json.dumps(f"{k}: {v}")]
    if body is not None:
        # Exact synthetic file contents, never passed in command arguments.
        payload=p/"request.bin";payload.write_bytes(body);config+=["data-binary = "+json.dumps("@"+str(payload))]
    config+=["include"]
    try:r=subprocess.run(["/usr/bin/curl","--config","-"],input=("\n".join(config)+"\n").encode(),capture_output=True,check=True)
    finally:
        if body is not None:payload.unlink(missing_ok=True)
    data=r.stdout
    while True:
        head,data=data.split(b"\r\n\r\n",1)
        if not data.startswith(b"HTTP/"):break
    lines=head.decode().split("\r\n");status=int(lines[0].split()[1]);hs={k.lower():v.strip()for k,v in (line.split(":",1) for line in lines[1:]if ":" in line)}
    if hs.get("content-type","").startswith("application/json") and data:data=json.loads(data)
    return status,hs,data
def ok(x,code):assert x[0]==code,(x[0],code,x[2].get("error") if isinstance(x[2],dict)else "non-json");return x[2]
a=s["bearer"];ah=sha(a.encode());other=s["other"]
f=p/"synthetic.zip";data=f.read_bytes();whole=sha(data);size=str(len(data));key=s["key"]
args={"size":size,"sha256":whole}
ok(req("POST","/v1/uploads",args,headers={"Idempotency-Key":key}),401)
ok(req("POST","/v1/enroll",{"invite":s["invite"],"bearerHash":ah}),200)
ok(req("POST","/v1/enroll",{"invite":s["invite"],"bearerHash":ah}),200)
ok(req("POST","/v1/enroll",{"invite":s["invite"],"bearerHash":sha(other.encode())}),401)
beg=ok(req("POST","/v1/uploads",args,a,{"Idempotency-Key":key}),201)
id=beg["uploadId"];assert id==sha((ah+":"+key).encode()) and beg["offset"]=="0"
# Persist exact known cleanup keys before any next request can fail.
keys=["invites/"+sha(s["invite"].encode()),"credentials/"+ah,"sessions/"+id,"chunks/"+id+"/"+("0"*30),"public/"+sha(s["expired"].encode())]
(p/"cleanup.json").write_text(json.dumps(keys))
part="/v1/uploads/"+id+"/parts/0";done="/v1/uploads/"+id+"/complete"
header={"Content-Type":"application/octet-stream","X-H4X-Part-Sha256":whole}
ok(req("PUT",part,data,a,{**header,"X-H4X-Part-Sha256":"0"*64}),422)
first=ok(req("PUT",part,data,a,header),200)
chain=sha(("0"*64+":0:"+size+":"+whole).encode())
assert first["chain"]==chain and first["offset"]==size and first["nextPart"]=="1"
ok(req("PUT",part,data,a,header),200)
resumed=ok(req("POST","/v1/uploads",args,a,{"Idempotency-Key":key}),200)
assert resumed==first
ok(req("POST",done,{**args,"chain":"f"*64,"parts":"1"},a),409)
now=int(time.time()*1000)
ready=ok(req("POST",done,{**args,"chain":chain,"parts":"1"},a),200)
url=urllib.parse.urlparse(ready["url"]);assert url.scheme=="https"and url.netloc==urllib.parse.urlparse(origin).netloc and url.path.startswith("/a/") and len(url.path)==35
keys.append("public/"+sha(url.path[3:].encode()));(p/"cleanup.json").write_text(json.dumps(keys))
assert now+86400000-10000<=ready["expiresAt"]<=int(time.time()*1000)+86400000+10000
assert ready==ok(req("POST",done,{**args,"chain":chain,"parts":"1"},a),200)
got=req("GET",url.path);assert ok(got,200)==data and got[1]["content-length"]==size and got[1]["cache-control"].startswith("no-store")
head=req("HEAD",url.path);ok(head,200);assert head[1]["x-h4x-size"]==size
assert ok(req("GET",url.path,headers={"Range":"bytes=3-17"}),206)==data[3:18]
ok(req("GET",url.path,headers={"Range":f"bytes={size}-"}),416)
expired="/a/"+s["expired"]
ok(req("GET",expired),404);ok(req("HEAD",expired),404);ok(req("GET",expired,headers={"Range":"bytes=0-8"}),404)
with zipfile.ZipFile(f)as z:assert z.testzip() is None
print(json.dumps({"bytes":len(data),"sha256":whole,"verified":["one-use enrollment","wrong digest refused","idempotent resume","exact GET/HEAD/Range","24h expiry receipt","pre-expired GET/HEAD/Range refusal","ZIP CRC"]}))
