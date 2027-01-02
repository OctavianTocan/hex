/**
 * H4X temporary annotation ZIP delivery. Dedicated private R2 binding only.
 * One-use owner-issued invitation enrolls a device's locally created bearer.
 * Each immutable chunk is checksummed by R2 and progress advances with CAS.
 * Fixed public-read expiry, no archive/aggregate quota, no recipient/account
 * data or recording access outside explicit completed-annotation delivery.
 */
const CHUNK=64n*1024n*1024n, DAY=86_400_000, ZERO="0".repeat(64);
const TOKEN=/^[A-Za-z0-9_-]{43}$/, LINK=/^[A-Za-z0-9_-]{32}$/, HASH=/^[a-f0-9]{64}$/, KEY=/^[a-f0-9]{32}$/;
const decimal=/^(0|[1-9][0-9]*)$/;
const enc=new TextEncoder();
const privateHeaders={"Cache-Control":"no-store, private","Referrer-Policy":"no-referrer","X-Content-Type-Options":"nosniff","X-Robots-Tag":"noindex, nofollow"};
class Fault extends Error{constructor(status,code){super(code);this.status=status;this.code=code;}}
const fail=(status,code)=>{throw new Fault(status,code)};
const hex=(bytes)=>Array.from(new Uint8Array(bytes),b=>b.toString(16).padStart(2,"0")).join("");
const unhex=(value)=>Uint8Array.from(value.match(/../g),b=>parseInt(b,16)).buffer;
const sha=async(value)=>hex(await crypto.subtle.digest("SHA-256",enc.encode(value)));
const randomLink=()=>btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(24)))).replaceAll("+","-").replaceAll("/","_").replaceAll("=","");
const amount=(value)=>{if(typeof value!=="string"||!decimal.test(value)||value.length>30)fail(400,"invalid_size");return BigInt(value);};
const reply=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{...privateHeaders,"Content-Type":"application/json"}});
const createOnly=()=>new Headers({"If-None-Match":"*"});
const stateKey=(id)=>"sessions/"+id;
const partKey=(id,index)=>"chunks/"+id+"/"+index.toString().padStart(30,"0");
const publicKey=async(token)=>"public/"+await sha(token);
const inviteKey=async(code)=>"invites/"+await sha(code);
const authKey=(hash)=>"credentials/"+hash;
const asState=(row)=>({uploadId:row.id,status:row.phase,chunkBytes:Number(CHUNK),offset:row.offset,nextPart:row.next,chain:row.chain,size:row.size,sha256:row.sha});
const isCurrent=(row,owner,id)=>row?.owner===owner&&row.id===id;
async function read(bucket,key){
    const object=await bucket.get(key);
    if(!object)return null;
    if(object.size>8192)fail(500,"metadata_invalid");
    return {row:JSON.parse(await object.text()),etag:object.etag};
}
async function put(bucket,key,row,condition){
    return bucket.put(key,JSON.stringify(row),condition?{onlyIf:condition}:{});
}
async function control(request){
    if(!request.body)fail(400,"missing_control");
    const reader=request.body.getReader(),pieces=[];let count=0;
    try{
        while(true){
            const {done,value}=await reader.read();if(done)break;
            count+=value.byteLength;if(count>8192){await reader.cancel();fail(400,"invalid_control");}
            pieces.push(value);
        }
        const buffer=new Uint8Array(count);let offset=0;
        for(const piece of pieces){buffer.set(piece,offset);offset+=piece.byteLength;}
        const data=JSON.parse(new TextDecoder().decode(buffer));
        if(!data||typeof data!=="object"||Array.isArray(data))fail(400,"invalid_control");
        return data;
    }finally{reader.releaseLock();}
}
async function authenticated(request,bucket){
    const header=request.headers.get("Authorization")??"";
    const bearer=header.startsWith("Bearer ")?header.slice(7):"";
    if(!TOKEN.test(bearer))fail(401,"enrollment_required");
    const owner=await sha(bearer);
    if(!await bucket.head(authKey(owner)))fail(401,"enrollment_required");
    return owner;
}
async function enroll(request,bucket,clock){
    const body=await control(request);
    if(!TOKEN.test(body.invite??"")||!HASH.test(body.bearerHash??""))fail(400,"invalid_enrollment");
    const key=await inviteKey(body.invite);
    let ticket=await read(bucket,key);
    if(!ticket||!Number.isSafeInteger(ticket.row.expiresAt))fail(401,"enrollment_invalid");
    if(ticket.row.owner!==body.bearerHash){
        if(ticket.row.owner||ticket.row.expiresAt<=clock())fail(401,"enrollment_invalid");
        if(!await put(bucket,key,{...ticket.row,owner:body.bearerHash,usedAt:clock()},{etagMatches:ticket.etag})){
            ticket=await read(bucket,key);
            if(ticket?.row.owner!==body.bearerHash)fail(401,"enrollment_invalid");
        }
    }
    // A lost response can repeat the identical holder but cannot enroll a
    // different bearer. Only its SHA-256 digest is persisted.
    await put(bucket,authKey(body.bearerHash),{issuedAt:clock()},createOnly());
    return reply({enrolled:true});
}
async function session(bucket,id,owner,clock){
    if(!HASH.test(id))fail(404,"upload_missing");
    const found=await read(bucket,stateKey(id));
    if(!found||!isCurrent(found.row,owner,id))fail(404,"upload_missing");
    const s=found.row;
    if(s.phase==="deleting"||s.phase==="uploading"&&clock()-s.updatedAt>=DAY||s.phase==="ready"&&s.expiresAt<=clock())fail(410,"upload_expired");
    return found;
}
async function readyReply(bucket,row,origin,clock){
    if(row.phase!=="ready"||row.expiresAt<=clock())fail(410,"upload_expired");
    const ref=await publicKey(row.token);
    // If completion succeeded but the public pointer write/response was
    // interrupted, redo just that identical private pointer. Never extend expiry.
    const ptr={id:row.id,expiresAt:row.expiresAt};
    if(!await put(bucket,ref,ptr,createOnly())){
        const prior=await read(bucket,ref);
        if(prior?.row.id!==row.id||prior.row.expiresAt!==row.expiresAt)fail(500,"public_pointer_conflict");
    }
    return reply({...asState(row),url:new URL("a/"+row.token,origin).href,expiresAt:row.expiresAt});
}
async function begin(request,bucket,owner,origin,clock){
    const key=request.headers.get("Idempotency-Key")??"",body=await control(request);
    if(!KEY.test(key)||!HASH.test(body.sha256??"")||amount(body.size)<=0n)fail(400,"invalid_archive");
    const id=await sha(owner+":"+key),at=clock();
    const state={id,owner,size:body.size,sha:body.sha256,offset:"0",next:"0",chain:ZERO,phase:"uploading",updatedAt:at,token:randomLink()};
    if(await put(bucket,stateKey(id),state,createOnly()))return reply(asState(state),201);
    const old=(await session(bucket,id,owner,clock)).row;
    if(old.size!==state.size||old.sha!==state.sha)fail(409,"archive_changed");
    return old.phase==="ready"?readyReply(bucket,old,origin,clock):reply(asState(old));
}
async function actualPart(bucket,key,length,hash){
    const object=await bucket.head(key);
    if(!object||BigInt(object.size)!==length||!object.checksums?.sha256||hex(object.checksums.sha256)!==hash)fail(409,"part_conflict");
}
async function part(request,bucket,id,index,owner,clock){
    let before=await session(bucket,id,owner,clock);
    if(before.row.phase!=="uploading")fail(409,"upload_complete");
    const length=amount(request.headers.get("Content-Length")),digest=request.headers.get("X-H4X-Part-Sha256")??"";
    if(!HASH.test(digest)||request.headers.get("Content-Type")!=="application/octet-stream"||!request.body)fail(400,"invalid_part");
    const pos=index*CHUNK,total=amount(before.row.size),next=amount(before.row.next);
    if(pos>=total||length!==(total-pos<CHUNK?total-pos:CHUNK)||index>next)fail(409,"invalid_part_order");
    const key=partKey(id,index);
    if(index<next){
        // A lost response is harmless; only the exact already accepted bytes
        // may be acknowledged. No previous verified part is overwritten.
        await request.body.cancel();await actualPart(bucket,key,length,digest);return reply(asState(before.row));
    }
    if(amount(before.row.offset)!==pos)fail(409,"offset_conflict");
    // CAS refresh prevents idle collector from retiring a newly resumed part
    // based on old metadata. Any parallel sender still has to match its digest.
    if(clock()-before.row.updatedAt>60_000){
        const fresh={...before.row,updatedAt:clock()};
        if(!await put(bucket,stateKey(id),fresh,{etagMatches:before.etag}))fail(409,"retry_part");
        before=await session(bucket,id,owner,clock);
        if(amount(before.row.next)!==index)fail(409,"retry_part");
    }
    try{
        const object=await bucket.put(key,request.body,{sha256:unhex(digest),onlyIf:createOnly()});
        if(object&&(BigInt(object.size)!==length||!object.checksums?.sha256||hex(object.checksums.sha256)!==digest))fail(422,"part_checksum");
        if(!object&&!request.body.locked)await request.body.cancel().catch(()=>{});
    }catch(error){if(error instanceof Fault)throw error;fail(422,"part_rejected");}
    await actualPart(bucket,key,length,digest);
    const chain=await sha(before.row.chain+":"+index+":"+length+":"+digest);
    const after={...before.row,offset:(pos+length).toString(),next:(index+1n).toString(),chain,updatedAt:clock()};
    if(await put(bucket,stateKey(id),after,{etagMatches:before.etag}))return reply(asState(after));
    const current=(await session(bucket,id,owner,clock)).row;
    if(amount(current.next)>index){await actualPart(bucket,key,length,digest);return reply(asState(current));}
    fail(409,"retry_part");
}
async function complete(request,bucket,id,owner,origin,clock){
    const before=await session(bucket,id,owner,clock),s=before.row,body=await control(request);
    if(s.size!==body.size||s.sha!==body.sha256||s.chain!==body.chain||s.offset!==s.size||s.next!==body.parts)fail(409,"incomplete_archive");
    if(s.phase==="ready")return readyReply(bucket,s,origin,clock);
    if(s.phase!=="uploading"||s.chain===ZERO)fail(409,"incomplete_archive");
    const at=clock();
    // Public lifetime starts only on actual completed upload, never on a
    // failed attempt, nor is it extended by any retry or download.
    const ready={...s,phase:"ready",completedAt:at,expiresAt:at+DAY,updatedAt:at};
    if(await put(bucket,stateKey(id),ready,{etagMatches:before.etag}))return readyReply(bucket,ready,origin,clock);
    const current=(await session(bucket,id,owner,clock)).row;
    if(current.phase==="ready"&&current.chain===s.chain)return readyReply(bucket,current,origin,clock);
    fail(409,"retry_completion");
}
function selectRange(header,total){
    if(header==null)return {start:0n,end:total-1n,partial:false};
    const m=/^bytes=([0-9]*)-([0-9]*)$/.exec(header);
    if(!m||!m[1]&&!m[2]||m[1].length>30||m[2].length>30)return null;
    let start,end;
    if(!m[1]){
        const count=BigInt(m[2]);if(count===0n)return null;
        start=count>=total?0n:total-count;end=total-1n;
    }else{
        start=BigInt(m[1]);end=m[2]?BigInt(m[2]):total-1n;
        if(start>=total||end<start)return null;end=end>=total?total-1n:end;
    }
    return {start,end,partial:true};
}
async function download(request,bucket,token,clock){
    if(!LINK.test(token))fail(404,"link_missing");
    const pointer=await read(bucket,await publicKey(token));
    if(!pointer||!HASH.test(pointer.row.id)||!Number.isSafeInteger(pointer.row.expiresAt)||pointer.row.expiresAt<=clock())fail(404,"link_missing");
    const record=await read(bucket,stateKey(pointer.row.id)),s=record?.row;
    if(!s||s.phase!=="ready"||s.token!==token||s.expiresAt!==pointer.row.expiresAt||s.expiresAt<=clock())fail(404,"link_missing");
    const total=amount(s.size),etag='"'+s.chain+'"';
    let wanted=request.headers.get("Range");
    if(request.headers.has("If-Range")&&request.headers.get("If-Range")!==etag)wanted=null;
    const range=selectRange(wanted,total);
    const headers={...privateHeaders,"Content-Type":"application/zip","Content-Disposition":'attachment; filename="h4x-annotation.zip"',"Accept-Ranges":"bytes","ETag":etag,
        "X-H4X-Size":s.size,"X-H4X-Expires-At":String(s.expiresAt),"X-H4X-Expected-Sha256":s.sha};
    if(range==null)return new Response(null,{status:416,headers:{...headers,"Content-Range":"bytes */"+total}});
    const length=range.end-range.start+1n;
    headers["Content-Length"]=length.toString();
    if(range.partial)headers["Content-Range"]="bytes "+range.start+"-"+range.end+"/"+total;
    const status=range.partial?206:200;
    if(request.method==="HEAD")return new Response(null,{status,headers});
    // One active R2 reader, byte-exact range across arbitrarily many stored
    // chunks, with backpressure and no buffer for the whole archive. Ranges
    // also let receiving clients recover from provider/runtime interruptions.
    let at=range.start,reader=null,remaining=0n;
    const stream=new ReadableStream({
        async pull(controller){
            try{
                if(clock()>=s.expiresAt)throw Error("link expired");
                while(true){
                    if(reader){
                        const {done,value}=await reader.read();
                        if(!done){
                            if(clock()>=s.expiresAt||BigInt(value.byteLength)>remaining)throw Error("archive stream changed");
                            remaining-=BigInt(value.byteLength);controller.enqueue(value);return;
                        }
                        if(remaining!==0n)throw Error("archive part truncated");
                        reader.releaseLock();reader=null;
                    }
                    if(at>range.end){controller.close();return;}
                    const index=at/CHUNK,inside=at%CHUNK;
                    const count=(range.end-at+1n<CHUNK-inside)?range.end-at+1n:CHUNK-inside;
                    const object=await bucket.get(partKey(s.id,index),{range:{offset:Number(inside),length:Number(count)}});
                    const partBytes=total-index*CHUNK<CHUNK?total-index*CHUNK:CHUNK;
                    if(!object?.body||BigInt(object.size)!==partBytes)throw Error("archive part missing");
                    at+=count;remaining=count;reader=object.body.getReader();
                }
            }catch(error){if(reader)await reader.cancel().catch(()=>{});controller.error(new Error("archive stream interrupted"));}
        },
        async cancel(){if(reader)await reader.cancel().catch(()=>{});}
    });
    let body=stream;
    if(typeof FixedLengthStream!=="undefined"&&length<=BigInt(Number.MAX_SAFE_INTEGER)){
        const fixed=new FixedLengthStream(length);stream.pipeTo(fixed.writable).catch(()=>{});body=fixed.readable;
    }
    return new Response(body,{status,headers,encodeBody:"manual"});
}
async function retire(bucket,found,clock){
    let s=found.row;
    if(s.phase!=="deleting"){
        const due=s.phase==="ready"?s.expiresAt<=clock():s.phase==="uploading"&&clock()-s.updatedAt>=DAY;
        if(!due)return;
        if(!await put(bucket,stateKey(s.id),{...s,phase:"deleting",updatedAt:clock()},{etagMatches:found.etag}))return;
    }
    await bucket.delete(await publicKey(s.token));
    const page=await bucket.list({prefix:"chunks/"+s.id+"/",limit:1000});
    if(page.objects.length)await bucket.delete(page.objects.map(x=>x.key));
    if(!page.truncated&&!page.objects.length)await bucket.delete(stateKey(s.id));
}
async function cleanup(bucket,clock){
    // Work is bounded per cron invocation, not the amount of storage or
    // recording. A persisted lexical cursor makes all sessions reachable.
    const cursor=(await read(bucket,"maintenance/cursor"))?.row.after;
    const page=await bucket.list({prefix:"sessions/",limit:64,...(cursor?{startAfter:cursor}:{})});
    let failures=0;
    for(const entry of page.objects){
        try{
            const found=await read(bucket,entry.key);
            if(found&&HASH.test(found.row.id)&&entry.key===stateKey(found.row.id)&&LINK.test(found.row.token))await retire(bucket,found,clock);
        }catch{failures++;}
    }
    await put(bucket,"maintenance/cursor",{after:page.truncated?page.objects.at(-1)?.key??"":""});
    // A very slow in-flight request can finish after the idle collector
    // removes its session. Scan aged chunks independently; never delete a
    // chunk with a live session, however old the ongoing upload may be.
    const orphanCursor=(await read(bucket,"maintenance/orphan-cursor"))?.row.after;
    const chunks=await bucket.list({prefix:"chunks/",limit:128,...(orphanCursor?{startAfter:orphanCursor}:{})});
    const missing=new Map(),orphans=[];
    for(const entry of chunks.objects){
        const id=/^chunks\/([a-f0-9]{64})\/[0-9]{30}$/.exec(entry.key)?.[1];
        if(!id||entry.uploaded.getTime()+DAY>clock())continue;
        if(!missing.has(id))missing.set(id,!await bucket.head(stateKey(id)));
        if(missing.get(id))orphans.push(entry.key);
    }
    if(orphans.length)await bucket.delete(orphans);
    await put(bucket,"maintenance/orphan-cursor",{after:chunks.truncated?chunks.objects.at(-1)?.key??"":""});
    if(failures)throw Error("Some expired annotation cleanup work will retry");
}
/** Runtime handler; clock is injected only by an isolated synthetic fixture.
 * Production always uses Date.now and the exact HTTPS request's own origin. */
export function annotationWorker(clock=Date.now){
    return {
        async fetch(request,env){
            try{
                const url=new URL(request.url),path=url.pathname,bucket=env.ANNOTATIONS;
                if(url.origin!==env.PUBLIC_ORIGIN||url.username||url.password||url.search||url.hash)fail(404,"not_found");
                if(request.method==="GET"&&path==="/healthz")return reply({service:"h4x-annotation-share",protocol:2});
                if((request.method==="GET"||request.method==="HEAD")&&path.startsWith("/a/"))return await download(request,bucket,path.slice(3),clock);
                if(request.method==="POST"&&path==="/v1/enroll")return await enroll(request,bucket,clock);
                if(request.method==="POST"&&path==="/v1/uploads"){const owner=await authenticated(request,bucket);return await begin(request,bucket,owner,env.PUBLIC_ORIGIN+"/",clock);}
                const match=/^\/v1\/uploads\/([a-f0-9]{64})\/(?:parts\/(0|[1-9][0-9]*)|(complete))$/.exec(path);
                if(match){
                    const owner=await authenticated(request,bucket);
                    if(match[2]!=null&&request.method==="PUT")return await part(request,bucket,match[1],amount(match[2]),owner,clock);
                    if(match[3]&&request.method==="POST")return await complete(request,bucket,match[1],owner,env.PUBLIC_ORIGIN+"/",clock);
                }
                fail(404,"not_found");
            }catch(error){
                if(error instanceof Fault)return reply({error:error.code},error.status);
                if(error instanceof SyntaxError)return reply({error:"invalid_control"},400);
                // No raw headers, IDs, transcript or share URL in logs or errors.
                return reply({error:"temporary_service_failure"},503);
            }
        },
        async scheduled(_event,env){await cleanup(env.ANNOTATIONS,clock);}
    };
}
export default annotationWorker();
