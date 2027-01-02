import assert from "node:assert/strict";
import { test } from "node:test";
import { createHash } from "node:crypto";
import fs from "node:fs/promises";
import path from "node:path";
import { createShareService } from "./server.mjs";

const digest = value => createHash("sha256").update(value).digest("hex");
// Valid zero-member ZIP fixture (EOCD). No real annotation or user content.
const zip = Buffer.concat([Buffer.from("504b0506","hex"),Buffer.alloc(18)]);
const key = n => String(n).padStart(22,"0");
const parent = path.resolve(process.env.H4X_SHARE_TEST_PARENT??"");
async function listen(service) { await new Promise(resolve=>service.server.listen(0,"127.0.0.1",resolve));return `http://127.0.0.1:${service.server.address().port}`; }
async function close(server) { await new Promise(resolve=>server.close(resolve)); }
function send(origin,body,id,extra={}) {
    return fetch(origin+"/v1/annotations",{method:"POST",headers:{"Content-Type":"application/zip","Content-Length":String(body.length),
        "X-H4X-Expiry-Seconds":"3600","X-H4X-Sha256":digest(body),"Idempotency-Key":key(id),...extra},body});
}
test("opaque exact temporary links, retries, integrity, bounds, range and expiry",async()=>{
    assert.ok(process.env.H4X_SHARE_TEST_PARENT&&path.isAbsolute(parent));
    const root=await fs.mkdtemp(path.join(parent,"h4x-share-fixture-"));
    await fs.chmod(root,0o700);
    let at=1_800_000_000_000;
    const config={root,origin:"https://example.test/annotation-share/",now:()=>at,maxArchive:64,maxStored:64,maxPerClient:50,maxHourly:100};
    let service=await createShareService(config);
    let local=await listen(service);
    try{
        const res=await send(local,zip,1);assert.equal(res.status,201);
        const row=await res.json();assert.equal(row.size,zip.length);assert.equal(row.sha256,digest(zip));
        assert.equal(row.expiresAt,at+3600_000);
        assert.match(row.url,/^https:\/\/example\.test\/annotation-share\/a\/[A-Za-z0-9_-]{32}$/);
        const slug="/a/"+row.url.split("/").pop();
        const get=await fetch(local+slug);assert.equal(get.status,200);assert.deepEqual(Buffer.from(await get.arrayBuffer()),zip);
        assert.equal(get.headers.get("cache-control"),"no-store");assert.match(get.headers.get("content-disposition"),/^attachment/);
        const head=await fetch(local+slug,{method:"HEAD"});assert.equal(head.status,200);assert.equal(Number(head.headers.get("content-length")),zip.length);
        const range=await fetch(local+slug,{headers:{Range:"bytes=0-3"}});assert.equal(range.status,206);assert.deepEqual(Buffer.from(await range.arrayBuffer()),zip.subarray(0,4));
        assert.equal((await fetch(local+slug,{headers:{Range:"bytes=999-1000"}})).status,416);
        const duplicate=await send(local,zip,1);assert.equal(duplicate.status,200);assert.deepEqual(await duplicate.json(),row);assert.equal(service.stats().objects,1);
        assert.equal((await send(local,Buffer.from("different"),1)).status,409);
        assert.equal((await send(local,zip,2,{"X-H4X-Sha256":"0".repeat(64)})).status,422);
        assert.equal((await send(local,Buffer.from("not a zip"),3)).status,422);
        assert.equal((await send(local,zip,4,{"X-H4X-Expiry-Seconds":"1"})).status,400);
        assert.equal((await send(local,Buffer.alloc(65),5)).status,413);
        const second=await send(local,zip,6);assert.equal(second.status,201);const secondRow=await second.json();
        assert.equal((await send(local,zip,7)).status,507);
        assert.equal(service.stats().used,44);
        await close(service.server);service=await createShareService(config);local=await listen(service);
        assert.equal((await fetch(local+slug)).status,200);
        assert.deepEqual(await (await send(local,zip,1)).json(),row);
        assert.equal((await fetch(local+"/a/"+secondRow.url.split("/").pop())).status,200);
        at+=3600_000;
        assert.equal((await fetch(local+slug)).status,404);await service.clean();assert.equal(service.stats().used,0);assert.equal(service.stats().objects,0);
        assert.deepEqual(await fs.readdir(path.join(root,"blobs")),[]);assert.deepEqual(await fs.readdir(path.join(root,"metadata")),[]);
        assert.equal((await fetch(local+"/a/"+"Z".repeat(32))).status,404);
        assert.equal((await fetch(local+"/metadata")).status,404);
        assert.equal((await send(local,zip,1)).status,201);
    }finally{
        if(service.server.listening)await close(service.server);
        await fs.rm(root,{recursive:true,force:true});
    }
});
