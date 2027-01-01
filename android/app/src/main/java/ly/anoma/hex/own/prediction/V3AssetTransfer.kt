package ly.anoma.hex.own

import android.content.Context
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Signed data pins, never executable code or a remotely supplied URL/catalog.
 * Host activation awaits independent readback of every approved public object.
 * This boundary is only called by an explicit selected-asset installation.
 */
internal object V3AssetTransfer {
    // Do not turn on merely because a local staging tree or manifest exists.
    // Require exact public v1/v2 continuity and all v3 hashes verified first.
    const val available = false
    private const val ORIGIN = "https://h4x-assets.octa-i.workers.dev/v3/data/chunks/"
    private const val PART_LIMIT = 20L * 1024 * 1024
    private val digestPattern = Regex("[a-f0-9]{64}")
    internal data class Part(val index:Int,val offset:Long,val bytes:Long,val sha:String)
    private val catalog = mutableMapOf<String, Map<String,List<Part>>>()

    /** Local signed table only. Reject the entire selected group if any file's
     * actual pin/count/offset is inconsistent, before contacting the host. */
    fun parts(context:Context, key:String):Map<String,List<Part>> = synchronized(catalog) {
        catalog[key] ?: run {
            val group = LeanData.groups(context).getValue(key)
            val pins = group.files.associateBy { it.path }
            val rows = context.assets.open("lean-chunks.tsv").bufferedReader().useLines { lines ->
                lines.mapNotNull { line ->
                    val fields = line.split('\t')
                    require(fields.size==6)
                    if(fields[0]!=key)null else {
                        val path=fields[1];val sha=fields[5]
                        require(path in pins && sha.matches(digestPattern))
                        path to Part(fields[2].toInt(),fields[3].toLong(),fields[4].toLong(),sha)
                    }
                }.toList().groupBy({it.first},{it.second})
            }
            require(rows.keys==pins.keys)
            rows.forEach { (path, parts) ->
                val pin = pins.getValue(path)
                require(parts.size==pin.chunks)
                var offset=0L
                parts.forEachIndexed { index, part ->
                    require(part.index==index && part.offset==offset && part.bytes in 1..PART_LIMIT)
                    offset+=part.bytes
                }
                require(offset==pin.bytes && (parts.size>1 || parts.single().sha==pin.sha))
            }
            rows.also { catalog[key]=it }
        }
    }

    /** Stream one pinned object at a time; hash each part before advancing.
     * LeanData independently verifies the assembled original into its private
     * atomic temporary file and exposes only the complete group. No extra
     * 20 MiB buffers, downloaded manifest, redirects, or durable chunk copies. */
    fun open(parts:List<Part>,stillWanted:()->Boolean,received:(Long)->Unit):InputStream {
        if(!available)throw IOException("Optional data route not active")
        require(parts.isNotEmpty()&&parts.all{it.sha.matches(digestPattern)&&it.bytes in 1..PART_LIMIT})
        return Joined(parts,stillWanted,received)
    }

    private class Joined(private val parts:List<Part>, private val wanted:()->Boolean,
                         private val received:(Long)->Unit):InputStream(){
        private var index=0
        private var remaining=0L
        private var stream:InputStream?=null
        private var connection:HttpsURLConnection?=null
        private var digest:MessageDigest?=null
        private var closed=false
        private val single=ByteArray(1)

        private fun checkWanted(){if(closed||!wanted())throw IOException("Optional data installation canceled")}
        private fun disconnect(){
            try{stream?.close()}finally{stream=null;connection?.disconnect();connection=null;digest=null}
        }
        private fun begin(){
            checkWanted()
            val part=parts[index]
            val link=URL(ORIGIN+part.sha+".bin").openConnection() as HttpsURLConnection
            connection=link
            try{
                link.instanceFollowRedirects=false;link.useCaches=false
                link.connectTimeout=10_000;link.readTimeout=15_000
                link.setRequestProperty("Accept-Encoding","identity")
                if(link.responseCode!=200)throw IOException("Unexpected optional data response")
                val encoding=link.contentEncoding
                if(!encoding.isNullOrBlank()&&!encoding.equals("identity",true))throw IOException("Unexpected content encoding")
                val length=link.getHeaderFieldLong("Content-Length",-1L)
                if(length>=0L&&length!=part.bytes)throw IOException("Optional data length")
                if(link.contentType?.substringBefore(';')?.trim()?.lowercase() != "application/octet-stream")throw IOException("Unexpected optional data type")
                checkWanted()
                stream=link.inputStream;remaining=part.bytes;digest=MessageDigest.getInstance("SHA-256")
            }catch(error:Exception){disconnect();throw error}
        }
        private fun finishPart(){
            checkWanted()
            val expected=parts[index].sha
            try{
                if(stream?.read()!=-1)throw IOException("Optional data has trailing bytes")
                val actual=digest?.digest()?.joinToString(""){"%02x".format(it)}
                if(actual!=expected)throw IOException("Optional data integrity")
                index++
            }finally{disconnect()}
        }
        override fun read():Int=if(read(single,0,1)<0)-1 else single[0].toInt() and 255
        override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
            if(offset<0||length<0||offset>buffer.size-length)throw IndexOutOfBoundsException()
            if(length==0)return 0
            checkWanted()
            if(index==parts.size)return -1
            try{
                if(stream==null)begin()
                val n=stream!!.read(buffer,offset,minOf(length.toLong(),remaining).toInt())
                if(n<=0)throw IOException("Incomplete optional data")
                digest!!.update(buffer,offset,n);remaining-=n
                checkWanted()
                if(remaining==0L)finishPart()
                received(n.toLong())
                return n
            }catch(error:Exception){disconnect();throw error}
        }
        override fun close(){closed=true;disconnect()}
    }

    /** The caller is the explicit picker/setup worker, not a typing/capture
     * callback. Only known groups are accepted, and stale choice cancellation
     * is checked before, during and after every atomic file install. */
    fun installGroup(context:Context,key:String,stillWanted:()->Boolean,received:(Long)->Unit):Boolean {
        if(!available||!stillWanted())return false
        val table=runCatching{parts(context,key)}.getOrNull()?:return false
        return LeanData.installVerified(context,key,stillWanted){pin->
            open(table.getValue(pin.path),stillWanted,received)
        }
    }
}
