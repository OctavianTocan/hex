package ly.anoma.hex.own

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Signed data pins, never executable code or a remotely supplied URL/catalog.
 * Host activation awaits independent readback of every approved public object.
 * This boundary is only called by an explicit selected-asset installation.
 */
internal object V3AssetTransfer {
    // Exact 4,802/4,802 public size/SHA/CF/MIME readback, both missing paths 404:
    // scripts/own/verify/evidence/v3-public-continuity-20270101.md.
    // No remote manifest controls the actual signed local data pins.
    const val available = true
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

    /** Only the two actual multipart originals have a persistent complete
     * part cache. A torn transfer is always restarted from byte zero, never
     * appended to or trusted as an HTTP range. Completed parts survive a
     * canceled process, and the final original still gets its own full SHA. */
    private fun cache(context:Context,part:Part)=File(File(context.noBackupFilesDir,"lean-parts-v3"),part.sha+".bin")
    private fun partValid(file:File,part:Part,wanted:()->Boolean):Boolean=runCatching{
        if(!file.isFile||file.length()!=part.bytes||!wanted())return@runCatching false
        val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536);var count=0L
        file.inputStream().use{input->while(true){
            if(!wanted())return@runCatching false
            val n=input.read(buffer);if(n<0)break;if(n>0){count+=n;digest.update(buffer,0,n)}
        }}
        count==part.bytes&&digest.digest().joinToString(""){"%02x".format(it)}==part.sha
    }.getOrDefault(false)
    private fun cached(context:Context,part:Part,wanted:()->Boolean,received:(Long)->Unit):File {
        if(!wanted())throw IOException("Optional data installation canceled")
        val target=cache(context,part)
        if(partValid(target,part,wanted))return target
        val parent=target.parentFile?:throw IOException("Missing optional data directory")
        if(!parent.isDirectory&&!parent.mkdirs()&&!parent.isDirectory||parent.usableSpace<part.bytes+8_000_000L)throw IOException("Optional data space")
        // Only this exact content-addressed transfer owns this partial path;
        // LeanData serializes group installers. No append, no Range, no reuse
        // of a previously torn write, and no removal of a verified target.
        val temporary=File(parent,part.sha+".part")
        try{
            var written=0L;val buffer=ByteArray(65536)
            open(listOf(part),wanted,received).use{input->FileOutputStream(temporary,false).use{output->
                while(written<part.bytes){
                    if(!wanted())throw IOException("Optional data installation canceled")
                    val n=input.read(buffer);if(n<0)break;if(n==0)continue
                    written+=n;if(written>part.bytes)throw IOException("Optional data length")
                    output.write(buffer,0,n)
                }
                output.fd.sync()
            }}
            // The final read already verified remote SHA/EOF. Once the full
            // local part is independently verified, retain it even if the
            // explicit operation was canceled just after that completion.
            if(written!=part.bytes||!partValid(temporary,part){true})throw IOException("Optional data integrity")
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            if(!wanted())throw IOException("Optional data installation canceled")
            return target
        }finally{temporary.delete()}
    }
    private class CachedParts(private val context:Context,private val parts:List<Part>,private val wanted:()->Boolean,
                              private val received:(Long)->Unit):InputStream(){
        private var position=0
        private var current:InputStream?=null
        private var left=0L
        private var closed=false
        private val single=ByteArray(1)
        override fun read():Int=if(read(single,0,1)<0)-1 else single[0].toInt() and 255
        override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
            if(offset<0||length<0||offset>buffer.size-length)throw IndexOutOfBoundsException()
            if(length==0)return 0
            if(closed||!wanted())throw IOException("Optional data installation canceled")
            if(position==parts.size)return -1
            try{
                if(current==null){val part=parts[position];current=cached(context,part,wanted,received).inputStream();left=part.bytes}
                val n=current!!.read(buffer,offset,minOf(length.toLong(),left).toInt())
                if(n<=0)throw IOException("Incomplete cached optional data")
                left-=n
                if(left==0L){
                    if(current!!.read()!=-1)throw IOException("Cached optional data has trailing bytes")
                    current!!.close();current=null;position++
                }
                return n
            }catch(error:Exception){close();throw error}
        }
        override fun close(){closed=true;current?.close();current=null}
    }
    /** The UI reports network bytes still needed, not bytes already verified
     * in a complete immutable part. LeanData's installed originals win. */
    fun missingBytes(context:Context,key:String):Long {
        val missing=LeanData.missingPins(context,key)
        if(missing.isEmpty())return 0L
        val table=parts(context,key)
        return missing.sumOf{pin->
            val fragments=table.getValue(pin.path)
            if(fragments.size==1)pin.bytes else fragments.filterNot{partValid(cache(context,it),it){true}}.sumOf{it.bytes}
        }
    }

    /** The caller is the explicit picker/setup worker, not a typing/capture
     * callback. Only known groups are accepted, and stale choice cancellation
     * is checked before, during and after every atomic file install. */
    fun installGroup(context:Context,key:String,stillWanted:()->Boolean,received:(Long)->Unit):Boolean {
        if(!available||!stillWanted())return false
        val table=runCatching{parts(context,key)}.getOrNull()?:return false
        return LeanData.installVerified(context,key,stillWanted,accepted={pin->
            val fragments=table.getValue(pin.path)
            if(fragments.size>1)fragments.forEach{cache(context,it).delete()}
        }){pin->
            val fragments=table.getValue(pin.path)
            if(fragments.size>1)CachedParts(context.applicationContext,fragments,stillWanted,received)
            else open(fragments,stillWanted,received)
        }
    }
}
