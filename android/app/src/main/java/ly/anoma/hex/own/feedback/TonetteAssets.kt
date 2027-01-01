package ly.anoma.hex.own

import android.content.Context
import android.content.SharedPreferences
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Asset format v1: the exact licensed MP3 bytes, identified by SHA-256 from the
 * index. Migration stage: retain ONLY assigned effects privately, while the
 * old bundled bank remains available even if a device skipped this stage.
 * Nothing is fetched or erased here. The next size-reduction stage can reuse
 * these immutable local files and must keep missing selected IDs recoverable. */
internal object TonetteAssets {
    private const val DIRECTORY = "tonette-effects-v1"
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
        return selected.all { id -> known[id]?.let { installed(context,it)!=null } == true }
    }

    private fun path(context: Context,effect: Tonette.Effect)=File(File(context.noBackupFilesDir,DIRECTORY),"${effect.sha256}.mp3")
    private fun digest(input: InputStream): String {
        val sha=MessageDigest.getInstance("SHA-256")
        val buffer=ByteArray(8192)
        while(true){val n=input.read(buffer);if(n<0)break;if(n>0)sha.update(buffer,0,n)}
        return sha.digest().joinToString(""){"%02x".format(it)}
    }
    fun installed(context:Context,effect:Tonette.Effect):File? {
        val file=path(context,effect)
        if(!file.isFile || file.length()!=effect.length)return null
        if(checked[effect.sha256]==file)return file
        return try {
            if(file.inputStream().use(::digest)!=effect.sha256) null
            else file.also { checked[effect.sha256]=it }
        }catch(_:Exception){null}
    }

    /** Existing exact fallback. A broken or missing private copy never removes
     * the assignment, and the bank remains this release's full offline backup. */
    fun load(context:Context,effect:Tonette.Effect,pool:SoundPool):Int {
        installed(context,effect)?.let { file ->
            val id=runCatching { pool.load(file.path,1) }.getOrDefault(0)
            if(id>0)return id
        }
        return runCatching { context.assets.openFd("tonette.bin").use {
            if(effect.offset<0 || effect.length<=0 || effect.offset>it.length-effect.length)0
            else pool.load(it.fileDescriptor,it.startOffset+effect.offset,effect.length,1)
        } }.getOrDefault(0)
    }

    /** Copy one selected entry, no whole-bank extraction, no network. If the
     * process is killed before atomic move the original bank and settings stay.
     * A later start can resume; malformed/incomplete data is never installed. */
    private fun retain(context: Context,effect:Tonette.Effect):Boolean {
        if(installed(context,effect)!=null)return true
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
