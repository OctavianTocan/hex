package ly.anoma.hex.own

import android.content.Context
import android.graphics.fonts.Font
import ly.anoma.hex.R
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Existing optional font files, not Android's system faces or core Google
 * Sans/Inter. Current full APK retains them all. Private copies are the same
 * individually verified bytes and only prepared for an actual saved choice. */
internal object PackagedFonts {
    internal data class Pin(val kind:String,val name:String,val bytes:Long,val sha:String)
    private data class Copy(val pin:Pin,val open:()->InputStream)
    private val core=setOf(R.font.font_google,R.font.inter_variable)
    @Volatile private var index:Map<Pair<String,String>,Pin>?=null
    private val resourcePresent=ConcurrentHashMap<Int,Boolean>()
    private val smartPresent=ConcurrentHashMap<String,Boolean>()
    private val checked=ConcurrentHashMap<String,File>()

    private fun pins(context:Context):Map<Pair<String,String>,Pin> = index?:synchronized(this){
        index?:context.assets.open("optional-fonts.tsv").bufferedReader().useLines{lines->
            val result=lines.map{line->
                val(kind,name,n,sha)=line.split('\t')
                require(kind in setOf("resource","smart")&&name.matches(Regex("[a-z0-9_]+"))&&n.toLong() in 1..8_000_000L&&sha.matches(Regex("[a-f0-9]{64}")))
                (kind to name) to Pin(kind,name,n.toLong(),sha)
            }.toMap()
            require(result.size==38)
            result
        }.also{index=it}
    }
    private fun pin(context:Context,id:Int):Pin? {
        if(id in core)return null
        return runCatching{pins(context)["resource" to context.resources.getResourceEntryName(id)]}.getOrNull()
    }
    private fun smartPin(context:Context,id:String)=pins(context)["smart" to id]
    private fun privateFile(context:Context,pin:Pin)=File(File(context.noBackupFilesDir,"optional-fonts-v1"),pin.sha+"-"+pin.name+".ttf")

    private fun verified(context:Context,pin:Pin,fresh:Boolean=false):File? = runCatching{
        val file=privateFile(context,pin)
        if(!file.isFile||file.length()!=pin.bytes)return@runCatching null
        if(!fresh&&checked[pin.sha]==file)return@runCatching file
        val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536)
        file.inputStream().use{input->while(true){val n=input.read(buffer);if(n<0)break;if(n>0)digest.update(buffer,0,n)}}
        if(digest.digest().joinToString(""){"%02x".format(it)}!=pin.sha){checked.remove(pin.sha);null}
        else file.also{checked[pin.sha]=it}
    }.getOrNull()

    /** Actual font header, not a future resource alias or dummy specimen. The
     * packaged resource path/name can be shortened by Android's shrinker. */
    private fun fontHeader(open:()->InputStream):Boolean=runCatching{
        open().use{stream->
            val bytes=ByteArray(4);var at=0
            while(at<4){val n=stream.read(bytes,at,4-at);if(n<=0)return@runCatching false;at+=n}
            bytes.contentEquals(byteArrayOf(0,1,0,0))||String(bytes,Charsets.US_ASCII) in setOf("OTTO","ttcf","true")
        }
    }.getOrDefault(false)
    private fun bundled(context:Context,id:Int)=resourcePresent.getOrPut(id){fontHeader{context.resources.openRawResource(id)}}
    private fun bundledSmart(context:Context,id:String)=smartPresent.getOrPut(id){fontHeader{context.assets.open("smart/$id.ttf")}}

    /** Existing full APK still uses the identical resource/asset constructors.
     * Only a missing optional resource falls back to its verified private face. */
    fun resourceBuilder(context:Context,id:Int):Font.Builder? =
        if(bundled(context,id))Font.Builder(context.resources,id)
        else pin(context,id)?.let{verified(context,it)}?.let{Font.Builder(it)}
    fun smartBuilder(context:Context,id:String):Font.Builder? =
        if(bundledSmart(context,id))Font.Builder(context.assets,"smart/$id.ttf")
        else smartPin(context,id)?.let{verified(context,it)}?.let{Font.Builder(it)}

    fun available(context:Context,font:KeyFont):Boolean {
        if(font.download!=null)return font.download.present(context)
        return font.packagedResources.all{id->bundled(context,id)||pin(context,id)?.let{verified(context,it)!=null}==true}&&
            (font.smart?.let{smart->bundledSmart(context,smart.id)||smartPin(context,smart.id)?.let{verified(context,it)!=null}==true}?:true)
    }

    private fun current(context:Context)=KeyLook(context).font to SmartFont.chosen(context)
    private fun copies(context:Context,selection:Pair<KeyFont,SmartFont?>):List<Copy> {
        val (font,smart)=selection
        val resources=font.packagedResources.filter{it !in core}.map{id->
            val pin=pin(context,id)?:error("Missing optional font pin")
            Copy(pin){context.resources.openRawResource(id)}
        }
        val mark=smart?.let{chosen->
            val pin=smartPin(context,chosen.id)?:error("Missing smart font pin")
            Copy(pin){context.assets.open("smart/${chosen.id}.ttf")}
        }
        return (resources+listOfNotNull(mark)).distinctBy{it.pin.kind to it.pin.name}
    }

    /** Exact missing faces for a newly chosen existing font family. A future
     * verified provider downloads only these pins, never the whole catalogue. */
    private fun missing(context:Context,font:KeyFont):List<Copy> = copies(context,font to font.smart).filter{copy->
        !fontHeader(copy.open)&&verified(context,copy.pin,fresh=true)==null
    }
    fun missingBytes(context:Context,font:KeyFont):Long = runCatching{missing(context,font).sumOf{it.pin.bytes}}.getOrDefault(0L)

    /** Explicit picker worker. Preserve every previous preference until the
     * new actual font faces and smart markup are completely ready. */
    @Synchronized fun installChosen(context:Context,font:KeyFont,stillWanted:()->Boolean,received:(Long)->Unit):Boolean {
        if(!V3AssetTransfer.available||font.download!=null||!stillWanted())return false
        val wanted=runCatching{missing(context,font)}.getOrNull()?:return false
        return installCopies(context,wanted,stillWanted,received)&&available(context,font)
    }

    /** Independent old smart choice is still used by Home/dictation text when
     * the key font is not a smart font. Never replace that saved selection
     * just to recover the actual optional file after a skipped upgrade. */
    fun missingLegacySmartBytes(context:Context,smart:SmartFont):Long {
        val pin=smartPin(context,smart.id)?:return 0L
        return if(bundledSmart(context,smart.id)||verified(context,pin,fresh=true)!=null)0L else pin.bytes
    }
    @Synchronized fun installLegacySmart(context:Context,smart:SmartFont,stillWanted:()->Boolean,received:(Long)->Unit):Boolean {
        val wanted={stillWanted()&&KeyLook(context).font.smart==null&&SmartFont.earlier(context)==smart}
        if(!V3AssetTransfer.available||!wanted())return false
        val pin=smartPin(context,smart.id)?:return false
        if(missingLegacySmartBytes(context,smart)==0L)return wanted()
        return installCopies(context,listOf(Copy(pin){context.assets.open("smart/${smart.id}.ttf")}),wanted,received)&&missingLegacySmartBytes(context,smart)==0L
    }
    private fun installCopies(context:Context,wanted:List<Copy>,stillWanted:()->Boolean,received:(Long)->Unit):Boolean {
        for(copy in wanted){
            if(!stillWanted())return false
            val pin=copy.pin
            if(verified(context,pin,fresh=true)!=null)continue
            val target=privateFile(context,pin);val parent=target.parentFile?:return false
            if(!parent.isDirectory&&!parent.mkdirs()&&!parent.isDirectory)return false
            if(parent.usableSpace<pin.bytes+8_000_000L)return false
            var temporary:File?=null
            try{
                val part=File.createTempFile("picked-font-",".part",parent);temporary=part
                val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536);var written=0L
                V3AssetTransfer.open(listOf(V3AssetTransfer.Part(0,0L,pin.bytes,pin.sha)),stillWanted,received).use{input->
                    FileOutputStream(part).use{output->
                        while(true){val n=input.read(buffer);if(n<0)break;if(n==0)continue
                            written+=n;if(written>pin.bytes||!stillWanted())return false
                            digest.update(buffer,0,n);output.write(buffer,0,n)
                        }
                        output.fd.sync()
                    }
                }
                if(written!=pin.bytes||digest.digest().joinToString(""){"%02x".format(it)}!=pin.sha||!stillWanted())return false
                if(!fontHeader{part.inputStream()})return false
                Font.Builder(part).build() // real Android parse before accepting a new face
                if(!stillWanted())return false
                Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                checked[pin.sha]=target
            }catch(_:Exception){return false}finally{temporary?.delete()}
        }
        return stillWanted()
    }

    /** Explicit future upgrade preparation/readiness only. Core/system fonts
     * stay available; previously selected downloaded families must still be
     * real validated faces, not a fallback. Legacy independent SmartFont is included. */
    fun readyForSlim(context:Context):Boolean=runCatching{
        val selection=current(context)
        (selection.first.download?.validates(context)?:true)&&
            copies(context,selection).all{verified(context,it.pin,fresh=true)!=null}&&selection==current(context)
    }.getOrDefault(false)

    /** The full bridge preserves all actually bundled faces, not just the
     * current family. Previously downloaded phone fonts keep their existing
     * noBackupFilesDir identities; no picker or network operation is involved. */
    private fun allCopies(context:Context):List<Copy> {
        val resources=KeyFont.entries.flatMap{it.packagedResources}.distinct().filter{it !in core}.map{id->
            val pinned=pin(context,id)?:error("Missing optional font pin")
            Copy(pinned){context.resources.openRawResource(id)}
        }
        val marks=SmartFont.entries.map{smart->
            val pinned=smartPin(context,smart.id)?:error("Missing optional smart font pin")
            Copy(pinned){context.assets.open("smart/${smart.id}.ttf")}
        }
        return (resources+marks).distinctBy{it.pin.kind to it.pin.name}.also{all->
            require(all.map{it.pin.kind to it.pin.name}.toSet()==pins(context).keys)
        }
    }
    private fun selectedCopies(context:Context,keys:Set<Pair<String,String>>)=allCopies(context).filter{(it.pin.kind to it.pin.name) in keys}
    fun bundledKeys(context:Context):Set<Pair<String,String>> = allCopies(context).filter{fontHeader(it.open)}.map{it.pin.kind to it.pin.name}.toSet()
    fun missingRetentionBytes(context:Context,keys:Set<Pair<String,String>>)=selectedCopies(context,keys).filter{verified(context,it.pin,fresh=true)==null}.sumOf{it.pin.bytes}
    fun retained(context:Context,keys:Set<Pair<String,String>>):Boolean=runCatching{
        val chosen=selectedCopies(context,keys)
        chosen.size==keys.size&&chosen.all{verified(context,it.pin,fresh=true)!=null}
    }.getOrDefault(false)
    @Synchronized fun prepareBundledOffline(context:Context,keys:Set<Pair<String,String>>,wanted:()->Boolean,accepted:()->Unit):Boolean {
        val chosen=runCatching{selectedCopies(context,keys)}.getOrNull()?:return false
        if(chosen.size!=keys.size)return false
        for(copy in chosen){if(!retainCopy(context,copy,wanted))return false;accepted()}
        return wanted()&&retained(context,keys)
    }
    private fun retainCopy(context:Context,copy:Copy,wanted:()->Boolean):Boolean {
        if(!wanted())return false
        val pin=copy.pin
        if(verified(context,pin,fresh=true)!=null)return wanted()
        val target=privateFile(context,pin);val parent=target.parentFile?:return false
        if(!parent.isDirectory&&!parent.mkdirs()&&!parent.isDirectory)return false
        if(parent.usableSpace<pin.bytes+8_000_000L)return false
        var temp:File?=null
        return try {
            val part=File(parent,target.name+".retain.part");temp=part
            val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536);var written=0L
            copy.open().use{input->FileOutputStream(part).use{output->
                while(true){if(!wanted())return false;val n=input.read(buffer);if(n<0)break;if(n==0)continue
                    written+=n;if(written>pin.bytes)return false;digest.update(buffer,0,n);output.write(buffer,0,n)}
                output.fd.sync()
            }}
            if(written!=pin.bytes||digest.digest().joinToString(""){"%02x".format(it)}!=pin.sha||!wanted())return false
            if(!fontHeader{part.inputStream()})return false
            Font.Builder(part).build()
            if(!wanted())return false
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            checked[pin.sha]=target
            true
        }catch(_:Exception){false}finally{temp?.delete()}
    }

    @Synchronized fun prepareSelectedOffline(context:Context):Boolean {
        val selection=current(context)
        val chosen=runCatching{copies(context,selection)}.getOrNull()?:return false
        if(selection.first.download?.validates(context)==false)return false
        val wanted={selection==current(context)}
        return chosen.all{retainCopy(context,it,wanted)}&&wanted()&&readyForSlim(context)
    }
}
