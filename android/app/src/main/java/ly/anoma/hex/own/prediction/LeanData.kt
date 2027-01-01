package ly.anoma.hex.own

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Exact existing data, not code. The full APK wins; only a complete, verified
 * immutable private group can replace the missing bundle. No network here or
 * in the keyboard. An explicitly chosen provider may install these pins later. */
internal object LeanData {
    internal data class Pin(val path:String,val bytes:Long,val sha:String,val chunks:Int)
    internal data class Group(val key:String,val files:List<Pin>) {
        val bytes get()=files.sumOf{it.bytes}
        val identity=LeanData.hash(files.joinToString("\n"){"${it.path}:${it.bytes}:${it.sha}"}.encodeToByteArray())
    }
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it)}
    private fun hash(bytes:ByteArray)=hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    @Volatile private var catalog:Map<String,Group>?=null
    fun groups(context:Context):Map<String,Group> = catalog?:synchronized(this){
        catalog?:context.assets.open("lean-data.tsv").bufferedReader().useLines{lines->
            lines.map{line->
                val (group,path,bytes,sha,chunks)=line.split('\t')
                require(group.matches(Regex("[a-z-]+"))&&path.matches(Regex("(?:typing|nets|sounds|espeak)/[A-Za-z0-9._/-]+"))&& !path.contains(".."))
                val n=bytes.toLong();val count=chunks.toInt()
                require(n in 1..40_000_000L&&sha.matches(Regex("[a-f0-9]{64}"))&&count.toLong()==(n+20*1024*1024-1)/(20*1024*1024))
                group to Pin(path,n,sha,count)
            }.toList().groupBy({it.first},{it.second}).mapValues{(key,files)->
                require(files.map{it.path}.distinct().size==files.size);Group(key,files)
            }
        }.also{catalog=it}
    }
    private fun file(context:Context,group:Group,pin:Pin)=File(File(File(context.noBackupFilesDir,"lean-data-v1"),group.identity),pin.path)
    private val checked=HashMap<String,Pair<Long,Long>>()
    private fun verified(file:File,pin:Pin,fresh:Boolean):Boolean = runCatching{
        if(!file.isFile||file.length()!=pin.bytes)return@runCatching false
        val stamp=file.length() to file.lastModified()
        if(!fresh&&synchronized(checked){checked[file.path]==stamp})return@runCatching true
        val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536)
        file.inputStream().use{input->while(true){val n=input.read(buffer);if(n<0)break;if(n>0)digest.update(buffer,0,n)}}
        val ok=hex(digest.digest())==pin.sha&&file.length()==stamp.first&&file.lastModified()==stamp.second
        if(ok)synchronized(checked){checked[file.path]=stamp}
        ok
    }.getOrDefault(false)
    private val bundled=HashMap<String,Boolean>()
    private fun bundled(context:Context,group:Group):Boolean = synchronized(bundled){
        bundled.getOrPut(group.identity){group.files.groupBy{it.path.substringBeforeLast('/')}.all{(dir,files)->
            val names=context.assets.list(dir).orEmpty().toSet();files.all{it.path.substringAfterLast('/') in names}
        }}
    }
    internal class Source(private val context:Context,private val group:Group,private val local:Boolean){
        val fromBundle get()=!local
        val identity=group.identity+(if(local)":local" else ":bundle")
        private fun pin(path:String)=group.files.firstOrNull{it.path==path}?:throw IOException("Unknown data asset")
        fun open(path:String):InputStream {
            val pin=pin(path)
            return if(local)LeanData.file(context,group,pin).inputStream() else context.assets.open(pin.path)
        }
        fun bytes(path:String)=open(path).use{it.readBytes()}
        fun map(path:String):ByteBuffer {
            val pin=pin(path)
            if(local)return FileInputStream(LeanData.file(context,group,pin)).use{it.channel.map(FileChannel.MapMode.READ_ONLY,0,pin.bytes)}
            return context.assets.openFd(pin.path).use{fd->FileInputStream(fd.fileDescriptor).use{it.channel.map(FileChannel.MapMode.READ_ONLY,fd.startOffset,fd.declaredLength)}}
        }
        fun has(path:String)=group.files.any{it.path==path}
        fun paths()=group.files.map{it.path}
        fun localFile(path:String):File?=if(local)LeanData.file(context,group,pin(path))else null
    }
    /** Group is entirely available offline; no mixed table/weight generations. */
    fun source(context:Context,key:String):Source? = runCatching{
        val app=context.applicationContext;val group=groups(app)[key]?:return@runCatching null
        if(bundled(app,group))Source(app,group,false)
        else if(group.files.all{verified(file(app,group,it),it,false)})Source(app,group,true) else null
    }.getOrNull()
    fun retained(context:Context,key:String):Boolean = runCatching{
        val group=groups(context).getValue(key)
        group.files.all{verified(file(context,group,it),it,true)}
    }.getOrDefault(false)
    /** Exact remaining network bytes for a selected missing group. Complete
     * bundle/private groups need no download; retained partial originals are
     * independently verified and skipped by the same installer. Worker only. */
    fun missingPins(context:Context,key:String):List<Pin> {
        val group=groups(context)[key]?:return emptyList()
        if(bundled(context,group))return emptyList()
        return group.files.filterNot{verified(file(context,group,it),it,true)}
    }
    fun missingBytes(context:Context,key:String)=missingPins(context,key).sumOf{it.bytes}
    /** Process-local generations are advanced only once a genuinely absent
     * bundled group has become wholly verified offline. Current keystrokes or
     * pending dictations are never interrupted simply by data arrival. */
    private val arrivals=java.util.concurrent.ConcurrentHashMap<String,String>()
    private val epochs=java.util.concurrent.ConcurrentHashMap<String,Long>()
    private val sequence=java.util.concurrent.atomic.AtomicLong()
    private val typingSequence=java.util.concurrent.atomic.AtomicLong()
    fun epoch(key:String)=epochs[key]?:0L
    fun typingEpoch()=typingSequence.get()
    private fun announce(context:Context,group:Group){
        if(bundled(context,group)||arrivals.put(group.key,group.identity)==group.identity)return
        epochs[group.key]=sequence.incrementAndGet()
        if(group.key.startsWith("dictionary-")||group.key.startsWith("phrase-")||group.key.startsWith("shared-"))typingSequence.incrementAndGet()
    }
    /** The explicit full-to-starter bridge keeps every verified bundled group,
     * including unselected languages/cues. Existing private groups need no copy. */
    fun bundledKeys(context:Context):Set<String> = groups(context).values.filter{bundled(context,it)}.map{it.key}.toSet()
    fun missingRetentionBytes(context:Context,key:String):Long {
        val group=groups(context).getValue(key)
        return group.files.filterNot{verified(file(context,group,it),it,true)}.sumOf{it.bytes}
    }
    /** Local selected preservation; the existing full APK remains preferred. */
    fun retain(context:Context,key:String,stillWanted:()->Boolean):Boolean=retain(context,key,stillWanted,{})
    fun retain(context:Context,key:String,stillWanted:()->Boolean,accepted:(Pin)->Unit):Boolean {
        val group=runCatching{groups(context).getValue(key)}.getOrNull()?:return false
        if(!bundled(context,group))return retained(context,key)&&stillWanted()
        return install(context,group,stillWanted,accepted,retaining=true){context.assets.open(it.path)}
    }
    /** Local installation boundary for a future explicitly approved data
     * provider. The provider cannot choose an arbitrary filename/hash; only
     * one known signed group and its actual verified byte streams are allowed.
     * No network implementation here; full original files are independently
     * verified before the complete group becomes visible to consumers. */
    fun installVerified(context:Context,key:String,stillWanted:()->Boolean,accepted:(Pin)->Unit={},receive:(Pin)->InputStream):Boolean {
        val group=runCatching{groups(context).getValue(key)}.getOrNull()?:return false
        return install(context,group,stillWanted,accepted,receive=receive)
    }
    @Synchronized private fun install(context:Context,group:Group,stillWanted:()->Boolean,accepted:(Pin)->Unit,retaining:Boolean=false,receive:(Pin)->InputStream):Boolean {
        for(pin in group.files){
            if(!stillWanted())return false
            val target=file(context,group,pin)
            if(verified(target,pin,true)){runCatching{accepted(pin)};continue}
            val parent=target.parentFile?:return false
            if(!parent.isDirectory&&!parent.mkdirs()||parent.usableSpace<pin.bytes+8_000_000L)return false
            var part:File?=null
            try{
                val tmp=if(retaining)File(parent,target.name+"-"+pin.sha+".retain.part")else File.createTempFile("lean-",".part",parent);part=tmp
                val buffer=ByteArray(65536);var written=0L
                receive(pin).use{input->FileOutputStream(tmp).use{output->
                    while(true){val n=input.read(buffer);if(n<0)break;if(n==0)continue;written+=n;if(written>pin.bytes||!stillWanted())return false;output.write(buffer,0,n)}
                    output.fd.sync()
                }}
                if(written!=pin.bytes||!verified(tmp,pin,true)||!stillWanted())return false
                Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                // Only an independently verified, atomically installed original
                // can retire that provider's redundant complete chunk cache.
                runCatching{accepted(pin)}
            }catch(_:Exception){return false}finally{part?.delete()}
        }
        val ready=stillWanted()&&retained(context,group.key)
        if(ready)announce(context,group)
        return ready
    }
}
