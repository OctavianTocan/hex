/** Separate, bounded temporary annotation ZIP service. Never serves a
 * directory or unpacks an annotation. Run behind an existing HTTPS proxy,
 * on loopback only, with an explicit dedicated private data directory. */
import http from "node:http";
import { createHash, randomBytes } from "node:crypto";
import { createReadStream } from "node:fs";
import fs from "node:fs/promises";
import path from "node:path";
import { pipeline } from "node:stream/promises";
import { pathToFileURL } from "node:url";

const H = /^[a-f0-9]{64}$/;
const TOKEN = /^[A-Za-z0-9_-]{32}$/;
const KEY = /^[A-Za-z0-9_-]{22,64}$/;
const TTL = new Set([3600, 21600, 86400, 259200, 604800]);
const sha = data => createHash("sha256").update(data).digest("hex");
const opaque = () => randomBytes(24).toString("base64url");
const asInteger = value => /^\d+$/.test(value ?? "") && Number.isSafeInteger(Number(value)) ? Number(value) : -1;
const noCache = { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", "Referrer-Policy": "no-referrer", "X-Robots-Tag": "noindex, nofollow" };
function fail(status, code) { const error = new Error(code); error.status = status; throw error; }
function json(res, status, body) {
    if (res.headersSent) return;
    const bytes = Buffer.from(JSON.stringify(body));
    res.writeHead(status, { ...noCache, "Content-Type": "application/json", "Content-Length": bytes.length });
    res.end(bytes);
}
async function privateDir(dir) {
    await fs.mkdir(dir, { recursive: false, mode: 0o700 }).catch(error => { if (error.code !== "EEXIST") throw error; });
    const stat = await fs.lstat(dir);
    if (!stat.isDirectory() || stat.isSymbolicLink() || stat.uid !== process.getuid() || (stat.mode & 0o077)) throw Error("unsafe private storage");
}
async function sameFile(file, bytes) {
    try { const stat = await fs.lstat(file); return stat.isFile() && !stat.isSymbolicLink() && stat.uid === process.getuid() && stat.size === bytes; }
    catch { return false; }
}
async function syncDirectory(dir) {
    const fd = await fs.open(dir, "r");
    try { await fd.sync(); } finally { await fd.close(); }
}
async function atomicJson(dir, id, row) {
    const pending = path.join(dir, `${id}.json.part`);
    const final = path.join(dir, `${id}.json`);
    const file = await fs.open(pending, "wx", 0o600);
    try { await file.writeFile(JSON.stringify(row)); await file.sync(); } finally { await file.close(); }
    try { await fs.link(pending, final); await syncDirectory(dir); } finally { await fs.unlink(pending).catch(() => {}); }
}

export async function createShareService({
    root, origin, now = Date.now, maxArchive = 1024 ** 3, maxStored = 10 * 1024 ** 3,
    maxConcurrent = 4, maxDownloads = 8, maxObjects = 4096, maxPerClient = 10, maxHourly = 50, cleanupInterval = 60_000
}) {
    if (!path.isAbsolute(root)) throw Error("explicit absolute data root required");
    const base = new URL(origin);
    if (base.protocol !== "https:" || base.username || base.password || base.search || base.hash || !base.pathname.endsWith("/")) throw Error("exact HTTPS service origin required");
    if (maxArchive <= 0 || maxStored < maxArchive || maxConcurrent <= 0 || maxDownloads<=0 || maxObjects<=0) throw Error("invalid storage budget");
    await privateDir(root);
    const blobs = path.join(root, "blobs"), meta = path.join(root, "metadata");
    await privateDir(blobs); await privateDir(meta);
    const rows = new Map(), keys = new Map(), pendingKeys = new Set();
    let used = 0, reserved = 0, active = 0, downloads = 0, cleaning = false;
    const requests = new Map(), overall = [];
    // Count exact task-owned files, including any interrupted uploads and
    // orphan bytes, against the physical capacity. Never scan other directories.
    for (const name of await fs.readdir(blobs)) {
        if (!/^[a-f0-9]{64}\.(?:zip|upload\.part)$/.test(name)) throw Error("unexpected blob entry");
        const stat = await fs.lstat(path.join(blobs,name));
        if (!stat.isFile() || stat.isSymbolicLink() || stat.uid !== process.getuid()) throw Error("unexpected blob type");
        used += stat.size;
    }
    for (const name of await fs.readdir(meta)) {
        if (/^[a-f0-9]{64}\.json\.part$/.test(name)) continue;
        if (!/^[a-f0-9]{64}\.json$/.test(name)) throw Error("unexpected metadata entry");
        const file = path.join(meta,name), st = await fs.lstat(file);
        if (!st.isFile() || st.isSymbolicLink() || st.uid !== process.getuid() || st.size > 4096) throw Error("unsafe metadata");
        const row = JSON.parse(await fs.readFile(file,"utf8"));
        if (!TOKEN.test(row.token) || sha(row.token)+".json" !== name || !H.test(row.sha256) || !H.test(row.keyHash)
            || !Number.isSafeInteger(row.bytes) || row.bytes <= 0 || !Number.isSafeInteger(row.expiresAt)
            || !TTL.has(row.ttl) || !Number.isSafeInteger(row.createdAt) || row.expiresAt !== row.createdAt + row.ttl*1000)
            throw Error("invalid metadata");
        const id = name.slice(0, -5); rows.set(id,row);
        const previous=rows.get(keys.get(row.keyHash));
        if(row.expiresAt>now()&&(!previous||row.createdAt>previous.createdAt))keys.set(row.keyHash,id);
    }
    const link = row => ({ url: new URL("a/"+row.token,base).href, expiresAt: row.expiresAt, size:row.bytes, sha256:row.sha256 });
    const blob = id => path.join(blobs,id+".zip");
    const isLoopback = address => address==="127.0.0.1" || address==="::1" || address==="::ffff:127.0.0.1";
    function rate(req) {
        const t=now(), cutoff=t-3_600_000;
        while(overall.length&&overall[0]<cutoff) overall.shift();
        for(const [key,times] of requests){ while(times.length&&times[0]<cutoff)times.shift();if(!times.length)requests.delete(key); }
        // Only a loopback proxy which overwrites this header may supply it.
        // Never log, retain or return a raw client address.
        const proxy=req.headers["x-h4x-client-address"];
        const addr=isLoopback(req.socket.remoteAddress)&&typeof proxy==="string"&&proxy.length<=64?proxy:req.socket.remoteAddress??"unknown";
        const id=sha(addr);const times=requests.get(id)??[];
        if(overall.length>=maxHourly||times.length>=maxPerClient)fail(429,"temporary_upload_limit");
        times.push(t);overall.push(t);requests.set(id,times);
    }
    async function clean() {
        if (cleaning) return;
        cleaning=true;
        try{
            const at=now();
            for(const [id,row] of rows){
                if(row.expiresAt>at)continue;
                // Expiry is enforced on every read even during cleanup.
                const loc=blob(id);
                const stat=await fs.lstat(loc).catch(error=>error.code==="ENOENT"?null:Promise.reject(error));
                if(stat){if(!stat.isFile()||stat.isSymbolicLink()||stat.uid!==process.getuid())continue;await fs.unlink(loc);used=Math.max(0,used-stat.size);}
                await fs.unlink(path.join(meta,id+".json"));rows.delete(id);if(keys.get(row.keyHash)===id)keys.delete(row.keyHash);
            }
            // Interrupted uploads or a crash between atomic blob and metadata
            // publication cannot become public. Remove only our own orphan
            // lexical names once stale, with no pending active reservation.
            if(active===0){
                for(const name of await fs.readdir(blobs)){
                    const id=name.slice(0,64);if(rows.has(id))continue;
                    const loc=path.join(blobs,name), st=await fs.lstat(loc);
                    if(st.isFile()&&!st.isSymbolicLink()&&st.uid===process.getuid()&&st.mtimeMs<at-3_600_000){
                        await fs.unlink(loc);used=Math.max(0,used-st.size);
                    }
                }
                for(const name of await fs.readdir(meta)){
                    if(!/^[a-f0-9]{64}\.json\.part$/.test(name))continue;
                    const loc=path.join(meta,name),st=await fs.lstat(loc);
                    if(st.isFile()&&!st.isSymbolicLink()&&st.uid===process.getuid()&&st.mtimeMs<at-3_600_000)await fs.unlink(loc);
                }
            }
        }finally{cleaning=false;}
    }
    async function upload(req,res) {
        const bytes=asInteger(req.headers["content-length"]), ttl=asInteger(req.headers["x-h4x-expiry-seconds"]);
        const digest=req.headers["x-h4x-sha256"], key=req.headers["idempotency-key"];
        if(req.headers["content-type"]!=="application/zip"||!TTL.has(ttl)||typeof digest!=="string"||!H.test(digest)||typeof key!=="string"||!KEY.test(key))fail(400,"invalid_annotation_request");
        if(bytes<=0||bytes>maxArchive)fail(413,"annotation_too_large");
        const keyHash=sha(key);await clean();
        const previous=keys.get(keyHash),prev=rows.get(previous);
        if(prev&&prev.expiresAt>now()){
            if(prev.bytes!==bytes||prev.sha256!==digest||prev.ttl!==ttl)fail(409,"upload_key_conflict");
            if(!await sameFile(blob(previous),bytes))fail(503,"saved_upload_unavailable");
            res.setHeader("Connection","close");json(res,200,link(prev));return;
        }
        rate(req);
        if(active>=maxConcurrent||pendingKeys.has(keyHash))fail(429,"upload_busy");
        if(used+reserved+bytes>maxStored||rows.size+active>=maxObjects)fail(507,"temporary_storage_full");
        active++;reserved+=bytes;pendingKeys.add(keyHash);
        const token=opaque(),id=sha(token),temp=path.join(blobs,id+".upload.part");
        let file=null,committed=false,linked=false,count=0,prefix=Buffer.alloc(0);
        const hasher=createHash("sha256");
        try {
            file=await fs.open(temp,"wx",0o600);
            for await(const chunk of req){
                if(count+chunk.length>bytes)fail(400,"length_mismatch");
                if(prefix.length<4)prefix=Buffer.concat([prefix,chunk.subarray(0,4-prefix.length)]);
                hasher.update(chunk);let offset=0;
                while(offset<chunk.length){const {bytesWritten}=await file.write(chunk,offset,chunk.length-offset);if(bytesWritten<=0)fail(503,"write_failed");offset+=bytesWritten;}
                count+=chunk.length;
            }
            if(count!==bytes||hasher.digest("hex")!==digest||!["504b0304","504b0506"].includes(prefix.toString("hex")))fail(422,"annotation_checksum_or_zip_mismatch");
            await file.sync();await file.close();file=null;
            await fs.link(temp,blob(id));linked=true;await fs.unlink(temp);await syncDirectory(blobs);
            const createdAt=now(), row={token,keyHash,bytes,sha256:digest,ttl,createdAt,expiresAt:createdAt+ttl*1000};
            await atomicJson(meta,id,row);committed=true;rows.set(id,row);keys.set(keyHash,id);used+=bytes;
            json(res,201,link(row));
        } finally {
            if(file)await file.close().catch(()=>{});
            await fs.unlink(temp).catch(()=>{});
            if(linked&&!committed)await fs.unlink(blob(id)).catch(()=>{});
            active--;reserved-=bytes;pendingKeys.delete(keyHash);
        }
    }
    async function download(req,res,token) {
        const id=sha(token),row=rows.get(id);
        if(!row||row.expiresAt<=now()||!await sameFile(blob(id),row.bytes))fail(404,"annotation_unavailable");
        let start=0,end=row.bytes-1,status=200;
        if(req.headers.range){
            const m=/^bytes=(\d*)-(\d*)$/.exec(req.headers.range);
            if(!m||(!m[1]&&!m[2]))fail(416,"invalid_range");
            if(!m[1]){const n=asInteger(m[2]);if(n<=0)fail(416,"invalid_range");start=Math.max(0,row.bytes-n);}
            else{start=asInteger(m[1]);end=m[2]?Math.min(asInteger(m[2]),end):end;}
            if(start<0||start>=row.bytes||end<start)fail(416,"invalid_range");
            status=206;
        }
        const headers={...noCache,"Content-Type":"application/zip","Content-Disposition":'attachment; filename="h4x-annotation.zip"',
            "Accept-Ranges":"bytes","Content-Length":end-start+1,"ETag":'"'+row.sha256+'"'};
        if(status===200)headers["Content-Digest"]="sha-256=:"+Buffer.from(row.sha256,"hex").toString("base64")+":";
        if(status===206)headers["Content-Range"]=`bytes ${start}-${end}/${row.bytes}`;
        // Recheck at the actual response boundary, not just on lookup.
        if(row.expiresAt<=now())fail(404,"annotation_unavailable");
        if(req.method==="HEAD"){res.writeHead(status,headers);res.end();return;}
        if(downloads>=maxDownloads)fail(429,"download_busy");
        downloads++;
        try{res.writeHead(status,headers);await pipeline(createReadStream(blob(id),{start,end}),res);}
        finally{downloads--;}
    }
    const server=http.createServer(async(req,res)=>{
        try{
            const pathname=new URL(req.url,"http://local.invalid").pathname;
            if(req.method==="POST"&&pathname==="/v1/annotations")return await upload(req,res);
            const token=/^\/a\/([A-Za-z0-9_-]{32})$/.exec(pathname);
            if(token&&(req.method==="GET"||req.method==="HEAD"))return await download(req,res,token[1]);
            fail(404,"not_found");
        }catch(error){if(!res.headersSent)json(res,error.status??503,{error:error.status?error.message:"temporary_service_error"});else res.destroy();}
    });
    server.requestTimeout=15*60_000;server.headersTimeout=15_000;server.keepAliveTimeout=5_000;
    const timer=setInterval(()=>clean().catch(()=>{}),cleanupInterval);timer.unref();
    server.on("close",()=>clearInterval(timer));
    return {server,clean,stats:()=>({used,reserved,active,downloads,objects:rows.size})};
}

if(process.argv[1]&&pathToFileURL(process.argv[1]).href===import.meta.url){
    const root=process.env.H4X_SHARE_ROOT,origin=process.env.H4X_SHARE_ORIGIN,port=asInteger(process.env.H4X_SHARE_PORT);
    if(!root||!origin||port<1024||port>65535)throw Error("explicit dedicated root, HTTPS origin, loopback port required");
    const {server}=await createShareService({root,origin});
    server.listen(port,"127.0.0.1",()=>console.log("H4X temporary annotation share service ready on loopback"));
}
