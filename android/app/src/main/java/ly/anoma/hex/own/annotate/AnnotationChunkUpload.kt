package ly.anoma.hex.own

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import ly.anoma.hex.BuildConfig
import org.json.JSONObject

/** Verified immutable chunks, not a whole-archive heap buffer. Persisted
 * acknowledgements allow a restart without transmitting accepted parts again. */
internal object AnnotationChunkUpload {
    const val CHUNK=64L*1024*1024
    const val DAY=86_400_000L
    val ZERO="0".repeat(64)
    private val hash=Regex("[a-f0-9]{64}")
    private val decimal=Regex("0|[1-9][0-9]*")
    internal class Fault(val why:AnnotateShare.Failure):IOException()
    private fun fail(why:AnnotateShare.Failure):Nothing=throw Fault(why)
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).hex()
    private fun ByteArray.hex()=joinToString(""){"%02x".format(it)}
    fun origin():URI{
        val value=URI(BuildConfig.ANNOTATION_SHARE_ORIGIN)
        if(value.toString()!="https://h4x-annotation-share.octa-i.workers.dev/")fail(AnnotateShare.Failure.Response)
        return value
    }
    fun validLink(url:String):Boolean=runCatching{
        val base=origin();val link=URI(url)
        link.scheme=="https"&&link.host==base.host&&link.port==base.port&&link.userInfo==null&&link.query==null&&link.fragment==null&&
            link.path.startsWith(base.path+"a/")&&link.path.removePrefix(base.path+"a/").matches(Regex("[A-Za-z0-9_-]{32}"))
    }.getOrDefault(false)
    private fun verify(wanted:()->Boolean){if(!wanted())fail(AnnotateShare.Failure.Paused)}
    private fun request(path:String,method:String,bearer:String?,length:Long,headers:Map<String,String>,wanted:()->Boolean,write:(java.io.OutputStream)->Unit):JSONObject {
        verify(wanted)
        val connection=origin().resolve(path).toURL().openConnection() as HttpsURLConnection
        try{
            connection.instanceFollowRedirects=false;connection.connectTimeout=10_000;connection.readTimeout=45_000
            connection.requestMethod=method;connection.doOutput=true;connection.setFixedLengthStreamingMode(length)
            connection.setRequestProperty("Accept-Encoding","identity")
            if(bearer!=null)connection.setRequestProperty("Authorization","Bearer "+bearer)
            headers.forEach{(key,value)->connection.setRequestProperty(key,value)}
            connection.outputStream.use(write);verify(wanted)
            when(connection.responseCode){
                200,201->Unit
                401,403->fail(AnnotateShare.Failure.Credential)
                409,422->fail(AnnotateShare.Failure.Response)
                410->fail(AnnotateShare.Failure.SessionExpired)
                413->fail(AnnotateShare.Failure.Size) // actual provider refusal, not an app limit
                429->fail(AnnotateShare.Failure.Busy)
                507->fail(AnnotateShare.Failure.Space)
                else->fail(AnnotateShare.Failure.Network)
            }
            return connection.inputStream.use{input->
                val out=ByteArrayOutputStream();val buffer=ByteArray(1024)
                while(true){val n=input.read(buffer);if(n<0)break;if(n>0){if(out.size()+n>16_384)fail(AnnotateShare.Failure.Response);out.write(buffer,0,n)}}
                JSONObject(out.toByteArray().decodeToString())
            }
        }catch(fault:Fault){throw fault}
        catch(_:IOException){fail(AnnotateShare.Failure.Network)}
        catch(_:Exception){fail(AnnotateShare.Failure.Response)}
        finally{connection.disconnect()}
    }
    private fun control(path:String,body:JSONObject,bearer:String?=null,headers:Map<String,String> = emptyMap(),wanted:()->Boolean={true}):JSONObject{
        val bytes=body.toString().encodeToByteArray()
        return request(path,"POST",bearer,bytes.size.toLong(),headers+("Content-Type" to "application/json"),wanted){it.write(bytes)}
    }
    fun enroll(invite:String,bearer:String)=control("v1/enroll",JSONObject().put("invite",invite).put("bearerHash",digest(bearer.encodeToByteArray()))).getBoolean("enrolled")
    internal fun count(offset:Long):Long=offset/CHUNK+if(offset%CHUNK==0L)0 else 1
    internal fun chain(previous:String,index:Long,length:Long,part:String)=digest("$previous:$index:$length:$part".encodeToByteArray())
    private data class Receipt(val id:String,val offset:Long,val parts:Long,val chain:String,val ready:Boolean)
    private fun number(row:JSONObject,key:String)=row.getString(key).let{if(!decimal.matches(it))fail(AnnotateShare.Failure.Response);it.toLong()}
    private fun receipt(row:JSONObject,archive:AnnotateExport.Archive,id:String):Receipt {
        val received=row.getString("uploadId");val offset=number(row,"offset");val parts=number(row,"nextPart")
        val chain=row.getString("chain");val status=row.getString("status")
        if(received!=id||number(row,"size")!=archive.bytes||row.getString("sha256")!=archive.sha||row.getLong("chunkBytes")!=CHUNK||
            offset !in 0L..archive.bytes||offset!=archive.bytes&&offset%CHUNK!=0L||parts!=count(offset)||!hash.matches(chain)||
            (offset==0L)!=(chain==ZERO)||status!="uploading"&&status!="ready"||status=="ready"&&offset!=archive.bytes)
            fail(AnnotateShare.Failure.Response)
        return Receipt(received,offset,parts,chain,status=="ready")
    }
    private fun partHash(file:RandomAccessFile,start:Long,length:Long,wanted:()->Boolean):String{
        val sha=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536)
        file.seek(start);var remaining=length
        while(remaining>0){
            verify(wanted);val n=file.read(buffer,0,minOf(remaining,buffer.size.toLong()).toInt())
            if(n<=0)fail(AnnotateShare.Failure.Package)
            sha.update(buffer,0,n);remaining-=n
        }
        return sha.digest().hex()
    }
    private fun progress(offset:Long,total:Long)=(100.0*offset.toDouble()/total).toInt().coerceIn(0,100)
    fun upload(archive:AnnotateExport.Archive,state:AnnotateShare.State,bearer:String,wanted:()->Boolean,
               acknowledge:(AnnotateShare.State)->Unit,visible:(AnnotateShare.State)->Unit):AnnotateShare.State {
        val body=JSONObject().put("size",archive.bytes.toString()).put("sha256",archive.sha)
        val id=digest((digest(bearer.encodeToByteArray())+":"+state.key).encodeToByteArray())
        val begin=control("v1/uploads",body,bearer,mapOf("Idempotency-Key" to state.key),wanted)
        var current=receipt(begin,archive,id)
        RandomAccessFile(archive.file,"r").use{file->
            if(file.length()!=archive.bytes)fail(AnnotateShare.Failure.Package)
            // The archive's exact whole-file SHA was verified by the local
            // packer before entering here. Resume the last durable prefix, or
            // independently recompute when server and local checkpoint differ.
            var offset=0L;var prefix=ZERO
            if(state.offset in 0L..current.offset&&hash.matches(state.chain)&&
                (state.offset==0L)==(state.chain==ZERO)&&(state.offset%CHUNK==0L||state.offset==archive.bytes)){
                offset=state.offset;prefix=state.chain
            }
            while(offset<current.offset){
                val length=minOf(CHUNK,archive.bytes-offset)
                prefix=chain(prefix,count(offset),length,partHash(file,offset,length,wanted));offset+=length
            }
            if(prefix!=current.chain)fail(AnnotateShare.Failure.Response)
            fun checkpoint(){acknowledge(state.copy(offset=current.offset,chain=current.chain,progress=progress(current.offset,archive.bytes)))}
            checkpoint()
            while(current.offset<archive.bytes){
                verify(wanted)
                val start=current.offset;val index=current.parts;val length=minOf(CHUNK,archive.bytes-start)
                val sha=partHash(file,start,length,wanted);val expected=chain(current.chain,index,length,sha)
                val row=request("v1/uploads/$id/parts/$index","PUT",bearer,length,
                    mapOf("Content-Type" to "application/octet-stream","X-H4X-Part-Sha256" to sha),wanted){out->
                    file.seek(start);var written=0L;val buffer=ByteArray(65536);var last=-1
                    while(written<length){
                        verify(wanted);val n=file.read(buffer,0,minOf(length-written,buffer.size.toLong()).toInt())
                        if(n<=0)fail(AnnotateShare.Failure.Package)
                        out.write(buffer,0,n);written+=n
                        val percent=progress(start+written,archive.bytes)
                        if(percent!=last){last=percent;visible(state.copy(offset=start,chain=current.chain,progress=percent))}
                    }
                }
                val accepted=receipt(row,archive,id)
                if(accepted.offset!=start+length||accepted.parts!=index+1||accepted.chain!=expected||accepted.ready)fail(AnnotateShare.Failure.Response)
                current=accepted;checkpoint()
            }
            val result=if(current.ready)begin else control("v1/uploads/$id/complete",body.put("chain",current.chain).put("parts",current.parts.toString()),bearer,wanted=wanted)
            val completed=receipt(result,archive,id)
            val url=result.getString("url");val expiration=result.getLong("expiresAt");val now=System.currentTimeMillis()
            if(!completed.ready||completed!=current.copy(ready=true)||!validLink(url)||expiration<=now||expiration>now+DAY+120_000L)
                fail(AnnotateShare.Failure.Response)
            return state.copy(phase=AnnotateShare.Phase.Ready,progress=100,offset=archive.bytes,chain=current.chain,url=url,expiresAt=expiration,failure=null)
        }
    }
}
