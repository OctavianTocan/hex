import {annotationWorker} from "./worker.mjs";
export default {
    async fetch(request,env){
        const at=Number(request.headers.get("X-Fixture-Now")??"");
        if(!Number.isSafeInteger(at)||at<1700000000000)return new Response("fixture clock required",{status:400});
        const worker=annotationWorker(()=>at);
        const path=new URL(request.url).pathname;
        // Only this disposable local fixture has provisioning/inspection/clock controls.
        if(path==="/fixture/invite"&&request.method==="POST"){
            const row=await request.json();if(!/^[a-f0-9]{64}$/.test(row.hash))return new Response(null,{status:400});
            await env.ANNOTATIONS.put("invites/"+row.hash,JSON.stringify({expiresAt:row.expiresAt}));
            return new Response("fixture invitation");
        }
        if(path==="/fixture/orphan"&&request.method==="POST"){
            const orphan="a".repeat(64),live="b".repeat(64),part="/"+ "0".repeat(30);
            await env.ANNOTATIONS.put("chunks/"+orphan+part,"synthetic orphan");
            await env.ANNOTATIONS.put("chunks/"+live+part,"synthetic live");
            await env.ANNOTATIONS.put("sessions/"+live,JSON.stringify({id:live,phase:"uploading",updatedAt:at,token:"c".repeat(32)}));
            return new Response("fixture orphan and live");
        }
        if(path==="/fixture/cleanup"&&request.method==="POST"){
            await worker.scheduled({},env);return new Response("fixture cleanup");
        }
        if(path==="/fixture/count"&&request.method==="GET"){
            const chunks=await env.ANNOTATIONS.list({prefix:"chunks/"});
            const pub=await env.ANNOTATIONS.list({prefix:"public/"});
            const sessions=await env.ANNOTATIONS.list({prefix:"sessions/"});
            return Response.json({chunks:chunks.objects.length,public:pub.objects.length,sessions:sessions.objects.length});
        }
        return worker.fetch(request,env);
    }
};
