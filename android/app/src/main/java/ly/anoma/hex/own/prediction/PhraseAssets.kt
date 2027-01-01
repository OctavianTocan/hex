package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.typingLayout
import ly.anoma.hex.typing.TypingPreferences
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Optional DE/FR/PT contextual prediction files, not dictionaries or the
 * default EN/ES models. Current APK keeps every bundled file. No network here.
 * A future group is either wholly verified private files or the intact bundled
 * group; do not silently mix incompatible table/weight generations. */
internal object PhraseAssets {
    val OPTIONAL=setOf("de","fr","pt")
    private val templates=listOf("phrases-%s.dat","dialog-%s.bin","rank-%s.bin","context-%s.bin",
        "wide-%s.bin","memory-%s.bin","start-%s.tsv")
    internal data class Pin(val name:String,val bytes:Long,val sha:String)
    @Volatile private var catalog:Map<String,List<Pin>>?=null
    private fun pins(context:Context):Map<String,List<Pin>> = catalog ?: synchronized(this){
        catalog ?: context.assets.open("nets/optional-packs.tsv").bufferedReader().useLines{lines->
            val result=lines.map{line->
                val (language,name,bytes,sha)=line.split('\t')
                require(language in OPTIONAL&&name in templates.map{it.format(java.util.Locale.ROOT,language)})
                require(bytes.toLong() in 1..25_000_000L&&sha.matches(Regex("[a-f0-9]{64}")))
                language to Pin(name,bytes.toLong(),sha)
            }.toList().groupBy({it.first},{it.second})
            require(result.keys==OPTIONAL&&result.all{(language,group)->group.map{it.name}.toSet()==templates.map{it.format(java.util.Locale.ROOT,language)}.toSet()&&group.size==templates.size})
            result
        }.also{catalog=it}
    }
    private fun privateFile(context:Context,language:String,pin:Pin) =
        File(File(File(context.noBackupFilesDir,"phrase-packs-v1"),language),pin.sha+"-"+pin.name)
    private fun verified(file:File,pin:Pin):Boolean = runCatching{
        if(!file.isFile||file.length()!=pin.bytes)return false
        val hash=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536)
        file.inputStream().use{input->while(true){val n=input.read(buffer);if(n<0)break;if(n>0)hash.update(buffer,0,n)}}
        hash.digest().joinToString(""){"%02x".format(it)}==pin.sha
    }.getOrDefault(false)
    private fun privateGroup(context:Context,language:String,members:List<Pin>):Map<String,File>? {
        val files=members.associate{pin->pin.name to privateFile(context,language,pin)}
        return files.takeIf{members.all{pin->verified(files.getValue(pin.name),pin)}}
    }

    /** Source captured once for this real Sentence lifetime. Existing APK mmap
     * offsets stay exact; optional private files map at their own offset zero. */
    internal class Source(private val context:Context,private val files:Map<String,File>?=null) {
        fun open(name:String):InputStream = if(files==null)context.assets.open("nets/$name") else files.getValue(name).inputStream()
        fun bytes(name:String):ByteArray=open(name).use{it.readBytes()}
        fun map(name:String):ByteBuffer {
            if(files==null)return context.assets.openFd("nets/$name").use{asset->
                FileInputStream(asset.fileDescriptor).use{stream->stream.channel.map(FileChannel.MapMode.READ_ONLY,asset.startOffset,asset.length)}
            }
            val file=files.getValue(name)
            return FileInputStream(file).use{it.channel.map(FileChannel.MapMode.READ_ONLY,0,file.length())}
        }
    }

    fun source(context:Context,language:String):Source? {
        if(language in setOf("en","es"))return Source(context)
        if(language !in OPTIONAL)return null
        return runCatching{
            val group=pins(context).getValue(language)
            val bundled=context.assets.list("nets").orEmpty().toSet()
            if(group.all{it.name in bundled})Source(context)
            else privateGroup(context,language,group)?.let{Source(context,it)}
        }.getOrNull()
    }

    /** Only the actual primary and secondary typing model choices. Not
     * every supported language, and not the recognition language by itself. */
    fun selected(context:Context):Set<String> {
        val primary=typingLayout(TypingPreferences(context).pinnedLayout,SpeechPreferences(context).spoken)?.layoutCode
        val second=TwoLanguages.second(context,primary)
        return listOfNotNull(primary,second).filter{it in OPTIONAL}.toSet()
    }
    fun readyForSlim(context:Context):Boolean=runCatching{
        val chosen=selected(context)
        chosen.all{language->privateGroup(context,language,pins(context).getValue(language))!=null}&&chosen==selected(context)
    }.getOrDefault(false)

    /** Explicit future migration preparation, from the existing full APK
     * only. Do not copy all language packs or start a network job automatically.
     * The currently published update path does not invoke this yet. */
    @Synchronized fun prepareSelectedOffline(context:Context):Boolean {
        val chosen=selected(context)
        if(chosen.isEmpty())return true
        val catalog=runCatching{pins(context)}.getOrNull()?:return false
        for(language in chosen)for(pin in catalog.getValue(language)){
            if(language !in selected(context))return false
            val target=privateFile(context,language,pin)
            if(verified(target,pin))continue
            val parent=target.parentFile?:return false
            if(!parent.isDirectory&&!parent.mkdirs()&&!parent.isDirectory)return false
            if(parent.usableSpace<pin.bytes+8_000_000L)return false
            var temp:File?=null
            val saved=try {
                val part=File.createTempFile("phrase-pack-",".part",parent);temp=part
                val buffer=ByteArray(65536);var written=0L
                context.assets.open("nets/"+pin.name).use{input->
                    FileOutputStream(part).use{output->
                        while(true){val count=input.read(buffer);if(count<0)break;if(count==0)continue
                            written+=count;if(written>pin.bytes)return false;output.write(buffer,0,count)
                        }
                        output.fd.sync()
                    }
                }
                if(written!=pin.bytes||!verified(part,pin)||language !in selected(context))return false
                Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                true
            }catch(_:Exception){false}finally{temp?.delete()}
            if(!saved)return false
        }
        return chosen==selected(context)&&readyForSlim(context)
    }
}
