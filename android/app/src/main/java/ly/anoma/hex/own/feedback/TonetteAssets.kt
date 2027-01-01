package ly.anoma.hex.own

import android.content.Context
import android.content.SharedPreferences
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Asset format v1: the exact licensed MP3 bytes, identified by SHA-256 from the
 * index. Migration stage: retain ONLY assigned effects privately, while the
 * old bundled bank remains available even if a device skipped this stage.
 * Startup, retention and playback stay local. Only explicit Settings requests
 * may fetch one or more exact selected/preview effects from verified v2. */
internal object TonetteAssets {
    private const val DIRECTORY = "tonette-effects-v1"
    private const val BANK_BYTES=37_148_544L
    private const val BANK_SHA="cc77eba32e7a1a7b9f30a5032df6c5f980e6702c1833a7b2399c470f92c4bbb0"
    @Volatile private var bankStamp:Pair<Long,Long>?=null
    private fun bankPath(context:Context)=File(File(context.noBackupFilesDir,"tonette-bank-v1"),"$BANK_SHA.bin")
    private fun bankFile(context:Context)=bankPath(context).takeIf{it.isFile&&it.length()==BANK_BYTES}
    @Volatile private var bundlePresent:Boolean?=null
    private fun bundledBank(context: Context): Boolean = bundlePresent?:runCatching {
        context.assets.openFd("tonette.bin").use{it.length==BANK_BYTES}
    }.getOrDefault(false).also{bundlePresent=it}
    /** Fresh exact check on the migration worker only. Normal sound loading
     * validates just the requested small slice, never a 37 MB main-thread hash. */
    fun retainedBank(context:Context,fresh:Boolean=true):Boolean=runCatching{
        val file=bankFile(context)?:return@runCatching false
        val stamp=file.length() to file.lastModified()
        if(!fresh&&bankStamp==stamp)return@runCatching true
        val ok=file.inputStream().use(::digest)==BANK_SHA&&file.length()==stamp.first&&file.lastModified()==stamp.second
        if(ok)bankStamp=stamp else bankStamp=null
        ok
    }.getOrDefault(false)
    fun bundledForMigration(context:Context)=bundledBank(context)
    fun missingBankRetentionBytes(context:Context)=if(retainedBank(context))0L else BANK_BYTES
    /** Keep every already available licensed effect as one exact private bank,
     * rather than re-downloading or exploding 4,568 small files on upgrade. */
    @Synchronized fun prepareWholeBankOffline(context:Context,wanted:()->Boolean):Boolean {
        if(!wanted())return false
        if(retainedBank(context))return wanted()
        if(!bundledBank(context))return false
        val target=bankPath(context);val parent=target.parentFile?:return false
        if(!parent.isDirectory&&!parent.mkdirs()&&!parent.isDirectory)return false
        if(parent.usableSpace<BANK_BYTES+8_000_000L)return false
        var temp:File?=null
        return try{
            val part=File(parent,target.name+".retain.part");temp=part
            val hash=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536);var count=0L
            context.assets.open("tonette.bin").use{input->FileOutputStream(part).use{output->
                while(true){if(!wanted())return false;val n=input.read(buffer);if(n<0)break;if(n==0)continue;count+=n
                    if(count>BANK_BYTES)return false;hash.update(buffer,0,n);output.write(buffer,0,n)}
                output.fd.sync()
            }}
            if(count!=BANK_BYTES||hash.digest().joinToString(""){"%02x".format(it)}!=BANK_SHA||!wanted())return false
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            bankStamp=target.length() to target.lastModified()
            wanted()&&retainedBank(context)
        }catch(_:Exception){false}finally{temp?.delete()}
    }
    private fun verifiedSlice(file:RandomAccessFile,effect:Tonette.Effect):Boolean {
        if(effect.length !in 1L..36_096L||effect.offset<0||effect.offset>file.length()-effect.length)return false
        file.seek(effect.offset);val bytes=ByteArray(effect.length.toInt());file.readFully(bytes)
        return verifiedBytes(effect,bytes)!=null
    }
    private fun bankHasEffect(context:Context,effect:Tonette.Effect):Boolean = bundledBank(context)||runCatching{
        val file=bankFile(context)?:return@runCatching false
        RandomAccessFile(file,"r").use{verifiedSlice(it,effect)}
    }.getOrDefault(false)
    fun availableLocally(context:Context,effect:Tonette.Effect)=bundledBank(context)||installed(context,effect)!=null||bankHasEffect(context,effect)

    private val checked = ConcurrentHashMap<String,File>()
    private val dirty = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /** Called once in the actual app/IME process. Startup with no assignments
     * reads no bank. Preference writes represent existing user choices only,
     * including imported settings and Undo. Copy on a background worker. */
    fun start(context: Context) {
        if(listener!=null)return
        val app=context.applicationContext
        listener=SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
            if(key==null || key in Tonette.keys || key in Tonette.cues) schedule(app)
        }.also { Tonette.prefs(app).registerOnSharedPreferenceChangeListener(it) }
        schedule(app)
    }

    private fun assigned(context: Context): Set<String> {
        val current=Tonette.prefs(context).all
        return (Tonette.keys.keys+Tonette.cues.keys).mapNotNull { current[it] as? String }.toSet()
    }

    private fun schedule(context: Context) {
        if(assigned(context).isEmpty())return
        dirty.set(true)
        if(!running.compareAndSet(false,true))return
        Thread({
            try {
                do {
                    dirty.set(false)
                    val chosen=assigned(context)
                    if(chosen.isNotEmpty()) {
                        val catalog=runCatching { Tonette.all(context) }.getOrNull()
                        chosen.mapNotNull { catalog?.get(it) }.distinctBy { it.sha256 }.forEach { effect ->
                            // Re-check the *current* assignment, not a stale queued selection.
                            if(effect.path in assigned(context)) retain(context,effect)
                        }
                    }
                }while(dirty.get())
            }finally {
                running.set(false)
                if(dirty.get())schedule(context)
            }
        },"Hex selected sound retention").apply { priority=Thread.MIN_PRIORITY }.start()
    }

    /** Future bankless-release readiness is per installed app, not a version
     * number or a migration flag. Unknown/partially retained legacy choices
     * fail closed. No existing updater behavior is changed in this stage. */
    fun readyForBankless(context: Context): Boolean {
        val current=Tonette.prefs(context).all
        if((Tonette.keys.keys+Tonette.cues.keys).any { current.containsKey(it) && current[it] !is String })return false
        val selected=assigned(context)
        if(selected.isEmpty())return true
        val known=runCatching { Tonette.all(context) }.getOrNull() ?: return false
        val whole=retainedBank(context)
        return selected.all { id -> known[id]?.let { whole||installed(context,it,verify=true)!=null } == true }
    }

    /** Local preparation only. A future compatible update may explicitly use
     * this and recheck readiness immediately before installing a slim APK. The
     * existing one-APK update route does not call it or change its policy yet. */
    fun prepareAssignedOffline(context:Context):Boolean {
        if(readyForBankless(context))return true
        if(!hasBank(context))return false
        val chosen=assigned(context)
        val catalog=runCatching{Tonette.all(context)}.getOrNull()?:return false
        for(id in chosen){val effect=catalog[id]?:return false;if(!retain(context,effect))return false}
        return chosen==assigned(context)&&readyForBankless(context)
    }

    private fun path(context: Context,effect: Tonette.Effect)=File(File(context.noBackupFilesDir,DIRECTORY),"${effect.sha256}.mp3")
    private fun digest(input: InputStream): String {
        val sha=MessageDigest.getInstance("SHA-256")
        val buffer=ByteArray(8192)
        while(true){val n=input.read(buffer);if(n<0)break;if(n>0)sha.update(buffer,0,n)}
        return sha.digest().joinToString(""){"%02x".format(it)}
    }
    fun installed(context:Context,effect:Tonette.Effect,verify:Boolean=false):File? {
        val file=path(context,effect)
        if(!file.isFile || file.length()!=effect.length)return null
        if(!verify&&checked[effect.sha256]==file)return file
        return try {
            if(file.inputStream().use(::digest)!=effect.sha256) { checked.remove(effect.sha256);null }
            else file.also { checked[effect.sha256]=it }
        }catch(_:Exception){null}
    }

    /** This full release intentionally keeps the bank. A future slim package
     * may have only the trusted per-effect index. No automatic remote fallback. */
    fun hasBank(context: Context): Boolean = bundledBank(context)||bankFile(context)!=null

    private const val ORIGIN = "https://h4x-assets.octa-i.workers.dev/v2/tonette/"
    // The entire public v2 corpus was verified independently: release receipt in
    // tonette-static-full-plan-20270101.md. The signed APK index pins each file.
    private const val MAX_BYTES = 36_096L
    private const val PREVIEW_DIRECTORY = "tonette-preview-v2"

    private fun known(context: Context,effect: Tonette.Effect): Boolean =
        effect.length in 1..MAX_BYTES && Tonette.all(context)[effect.path] == effect.copy(previewFile=null)

    private fun verifiedBytes(effect: Tonette.Effect, bytes: ByteArray): ByteArray? =
        bytes.takeIf { it.size.toLong()==effect.length &&
            MessageDigest.getInstance("SHA-256").digest(it).joinToString("") { b -> "%02x".format(b) }==effect.sha256 }

    /** Explicit picker requests only. Fixed public HTTPS, exact immutable file
     * size and full digest, no redirect/auth/editor data, no whole-catalog GET. */
    private fun fetch(context: Context,effect: Tonette.Effect): ByteArray? {
        if(!known(context,effect))return null
        val link=runCatching { URL(ORIGIN+effect.sha256+".mp3").openConnection() as HttpsURLConnection }.getOrNull() ?: return null
        return try {
            link.instanceFollowRedirects=false;link.connectTimeout=6000;link.readTimeout=6000
            link.setRequestProperty("Accept-Encoding","identity")
            if(link.responseCode!=200 || link.contentType?.substringBefore(';')?.trim()!="audio/mpeg")return null
            if(link.contentLengthLong >= 0 && link.contentLengthLong != effect.length)return null
            val bytes=ByteArray(effect.length.toInt())
            link.inputStream.use { input ->
                var at=0
                while(at<bytes.size){val count=input.read(bytes,at,bytes.size-at);if(count<=0)return null;at+=count}
                if(input.read()!=-1)return null
            }
            verifiedBytes(effect,bytes)
        }catch(_:Exception){null}finally{link.disconnect()}
    }

    /** Only an already-owned preview file in the exact private cache may be
     * promoted or played. Ordinary catalog effects never carry this field. */
    private fun previewBytes(context:Context,effect:Tonette.Effect):ByteArray? {
        val file=effect.previewFile ?: return null
        val folder=File(context.cacheDir,PREVIEW_DIRECTORY)
        return runCatching {
            if(file.parentFile?.canonicalFile!=folder.canonicalFile || !file.name.startsWith("tonette-preview-") ||
                !file.isFile || file.length()!=effect.length) null
            else verifiedBytes(effect,file.readBytes())
        }.getOrNull()
    }

    /** Called only by an explicit Hear/Listen action in Settings. A preview is
     * disposable, never installed or assigned; caller owns its lifetime. */
    fun explicitPreview(context:Context,effect:Tonette.Effect):Tonette.Effect? {
        if(!known(context,effect))return null
        if(availableLocally(context,effect))return effect
        val bytes=fetch(context,effect) ?: return null
        val folder=File(context.cacheDir,PREVIEW_DIRECTORY)
        if(!folder.isDirectory&&!folder.mkdirs()&&!folder.isDirectory)return null
        var file:File?=null
        return try {
            val part=File.createTempFile("tonette-preview-",".mp3",folder);file=part
            part.writeBytes(bytes)
            effect.copy(previewFile=part).also { file=null }
        }catch(_:Exception){null}finally{file?.delete()}
    }

    /** Explicit selected/recovery request only. An already audible verified
     * preview can be promoted; private install is atomic and content-addressed. */
    fun explicitInstall(context:Context,effect:Tonette.Effect,preview:Tonette.Effect?=null,wanted:()->Boolean={true}):Boolean {
        if(!wanted()||!known(context,effect))return false
        if(availableLocally(context,effect))return true
        val bytes=preview?.takeIf{it.sha256==effect.sha256&&it.length==effect.length}?.let{previewBytes(context,it)}
            ?: fetch(context,effect) ?: return false
        if(!wanted())return false
        val target=path(context,effect)
        var part:File?=null
        return try {
            val parent=target.parentFile ?: return false
            if(!parent.isDirectory&&!parent.mkdirs()&&!parent.isDirectory)return false
            if(parent.usableSpace<effect.length+8_000_000L)return false
            val temp=File.createTempFile("tonette-picked-",".part",parent);part=temp
            FileOutputStream(temp).use { output->output.write(bytes);output.fd.sync() }
            if(!wanted()||temp.length()!=effect.length || temp.inputStream().use(::digest)!=effect.sha256)return false
            Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            checked[effect.sha256]=target
            true
        }catch(_:Exception){false}finally{part?.delete()}
    }

    /** Existing exact fallback. A broken or missing private copy never removes
     * the assignment, and the bank remains this release's full offline backup. */
    fun load(context:Context,effect:Tonette.Effect,pool:SoundPool):Int {
        if(effect.previewFile!=null && previewBytes(context,effect)!=null) {
            val id=runCatching { pool.load(effect.previewFile.path,1) }.getOrDefault(0)
            if(id>0)return id
        }
        installed(context,effect)?.let { file ->
            val id=runCatching { pool.load(file.path,1) }.getOrDefault(0)
            if(id>0)return id
        }
        val bundled=runCatching { context.assets.openFd("tonette.bin").use {
            if(effect.offset<0 || effect.length<=0 || effect.offset>it.length-effect.length)0
            else pool.load(it.fileDescriptor,it.startOffset+effect.offset,effect.length,1)
        } }.getOrDefault(0)
        if(bundled>0)return bundled
        return runCatching{
            val file=bankFile(context)?:return@runCatching 0
            RandomAccessFile(file,"r").use{bank->if(verifiedSlice(bank,effect))pool.load(bank.fd,effect.offset,effect.length,1)else 0}
        }.getOrDefault(0)
    }

    /** Copy one selected entry, no whole-bank extraction, no network. If the
     * process is killed before atomic move the original bank and settings stay.
     * A later start can resume; malformed/incomplete data is never installed. */
    @Synchronized private fun retain(context: Context,effect:Tonette.Effect):Boolean {
        if(installed(context,effect,verify=true)!=null)return true
        if(!bundledBank(context)&&bankHasEffect(context,effect))return true
        val target=path(context,effect)
        var temp:File?=null
        return try {
            if(!target.parentFile!!.isDirectory && !target.parentFile!!.mkdirs())return false
            if(target.parentFile!!.usableSpace < effect.length + 8_000_000L)return false
            val part=File(target.parentFile,"${effect.sha256}.part") // one owned worker; exact retry replaces only this incomplete asset
            temp=part
            val sha=MessageDigest.getInstance("SHA-256")
            context.assets.openFd("tonette.bin").use { asset ->
                if(effect.offset<0 || effect.length<=0 || effect.offset>asset.length-effect.length)return false
                asset.createInputStream().use { input ->
                    var skip=effect.offset
                    while(skip>0){val n=input.skip(skip);if(n>0)skip-=n else if(input.read()>=0)skip-- else return false}
                    FileOutputStream(part).use { output ->
                        var remaining=effect.length
                        val buffer=ByteArray(8192)
                        while(remaining>0){
                            val got=input.read(buffer,0,minOf(remaining,buffer.size.toLong()).toInt())
                            if(got<0)return false
                            if(got==0)continue
                            sha.update(buffer,0,got);output.write(buffer,0,got);remaining-=got
                        }
                        output.fd.sync()
                    }
                }
            }
            if(part.length()!=effect.length || sha.digest().joinToString(""){"%02x".format(it)}!=effect.sha256)return false
            // No saved choice is overwritten; only this exact hash-named, owned asset is installed.
            if(effect.path !in assigned(context))return false
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            checked[effect.sha256]=target
            true
        }catch(_:Exception){false}finally {temp?.delete()}
    }
}
