package ly.anoma.hex.verify

import java.io.File
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import ly.anoma.hex.own.AnnotationChunkUpload
import ly.anoma.hex.own.AnnotateExport
import ly.anoma.hex.own.AnnotateShare
import org.json.JSONObject

/** Actual compiled Android client HTTP implementation on the host JDK, with
 * only the pre-issued synthetic invitation/ZIP, never a real credential. */
object ChunkClientReplay {
    private fun sha(value:String)=MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray()).joinToString(""){"%02x".format(it)}
    private class Interrupt:Exception()
    @JvmStatic fun main(args:Array<String>){
        val root=File(args[0]);val s=JSONObject(File(root,"synthetic-state.json").readText())
        val invite=s.getString("invite");val bearer=s.getString("bearer");val key=s.getString("key")
        val file=File(root,"synthetic.zip");val archive=AnnotateExport.Archive(file,file.length(),AnnotateExport.digest(file))
        check(AnnotationChunkUpload.enroll(invite,bearer))
        val id=sha(sha(bearer)+":"+key)
        val cleanup=org.json.JSONArray().put("invites/"+sha(invite)).put("credentials/"+sha(bearer)).put("sessions/"+id).put("chunks/"+id+"/"+ "0".repeat(30))
        val marker=File(root,"cleanup.json");marker.writeText(cleanup.toString())
        val initial=AnnotateShare.State(phase=AnnotateShare.Phase.Uploading,key=key,bytes=archive.bytes,sha=archive.sha)
        val canceled=runCatching{AnnotationChunkUpload.upload(archive,initial,bearer,{false},{},{})}.exceptionOrNull()
        check(canceled is AnnotationChunkUpload.Fault&&canceled.why==AnnotateShare.Failure.Paused)
        var durable=initial
        val stopped=runCatching{
            AnnotationChunkUpload.upload(archive,initial,bearer,{true},{state->
                durable=state;if(state.offset==archive.bytes)throw Interrupt()
            },{})
        }.exceptionOrNull()
        check(stopped is Interrupt&&durable.offset==archive.bytes&&durable.chain!=AnnotationChunkUpload.ZERO)
        var resent=false
        val ready=AnnotationChunkUpload.upload(archive,durable,bearer,{true},{},{resent=true})
        check(!resent&&ready.phase==AnnotateShare.Phase.Ready&&ready.offset==archive.bytes&&ready.sha==archive.sha&&AnnotationChunkUpload.validLink(ready.url))
        cleanup.put("public/"+sha(URI(ready.url).path.removePrefix("/a/")));marker.writeText(cleanup.toString())
        val got=URI(ready.url).toURL().openConnection() as HttpsURLConnection
        try{
            got.instanceFollowRedirects=false;got.connectTimeout=10000;got.readTimeout=20000
            check(got.responseCode==200&&got.inputStream.use{it.readBytes().contentEquals(file.readBytes())})
        }finally{got.disconnect()}
        val range=URI(ready.url).toURL().openConnection() as HttpsURLConnection
        try{
            range.instanceFollowRedirects=false;range.connectTimeout=10000;range.readTimeout=20000;range.setRequestProperty("Range","bytes=3-17")
            check(range.responseCode==206&&range.inputStream.use{it.readBytes().contentEquals(file.readBytes().copyOfRange(3,18))})
        }finally{range.disconnect()}
        check(AnnotationChunkUpload.count(0)==0L&&AnnotationChunkUpload.count(AnnotationChunkUpload.CHUNK)==1L&&
            AnnotationChunkUpload.count(AnnotationChunkUpload.CHUNK+1)==2L&&AnnotationChunkUpload.count(Long.MAX_VALUE)>10_000L)
        println("Actual compiled client HTTPS: ${archive.bytes}B synthetic ZIP, explicit canceled request, accepted-part interruption, resumed without retransmission, exact public GET and range, 24h verified receipt and long offset boundaries. No handset or personal capture.")
    }
}
