package ly.anoma.hex.own

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.FloatingAnchor
import java.io.File

internal enum class AnywhereAction(val title:Int,val icon:Int) {
    Annotate(R.string.annotate,R.drawable.ic_own_annotate),
    Meeting(R.string.meeting,R.drawable.ic_own_meeting),
    Audio(R.string.audio_attachment,R.drawable.ic_own_audio_attachment),
    Dictate(R.string.home_dictate,R.drawable.ic_mic),
    Keyboard(R.string.anywhere_scratchpad,R.drawable.ic_keyboard);
}

/** Appearance is kept, but the overlay itself never starts from a stored preference. */
internal class AnywhereLook(private val context:Context) {
    private val saved=context.getSharedPreferences(FILE,Context.MODE_PRIVATE)
    var size:Int
        get()=saved.getInt("size",DEFAULT).coerceIn(SIZE)
        set(value){saved.edit().putInt("size",value.coerceIn(SIZE)).apply()}
    var opacity:Int
        get()=saved.getInt("opacity",100).coerceIn(OPACITY)
        set(value){saved.edit().putInt("opacity",value.coerceIn(OPACITY)).apply()}
    var shortcuts:List<AnywhereAction>
        get()=saved.getString("shortcuts",null)?.split(',')?.filterNot{it.startsWith('-')}?.mapNotNull{word->AnywhereAction.entries.firstOrNull{it.name==word}}?.distinct()?:AnywhereAction.entries
        set(value){saved.edit().putString("shortcuts",value.distinct().joinToString(","){it.name}).apply()}
    /** The meeting recorder has its own process. Position alone is shared in a small atomic private file. */
    private val place get()=AtomicFile(File(context.noBackupFilesDir,"anywhere-position"))
    fun anchor():FloatingAnchor=runCatching{val v=place.readFully().decodeToString().split(',');FloatingAnchor(v[0].toInt().coerceIn(0,1000),v[1].toInt().coerceIn(0,1000))}.getOrDefault(FloatingAnchor(1000,460))
    fun anchor(value:FloatingAnchor){write(place,"${value.x.coerceIn(0,1000)},${value.y.coerceIn(0,1000)}")}
    fun reset(){anchor(FloatingAnchor(1000,460))}
    companion object {
        const val FILE = "own.anywhere"
        const val DEFAULT = 135
        val SIZE = 100..200
        val OPACITY = 65..100
        internal fun write(file:AtomicFile,value:String){runCatching{val out=file.startWrite();try{out.write(value.encodeToByteArray());file.finishWrite(out)}catch(error:Exception){file.failWrite(out);throw error}}}
    }
}

/** One short private handoff of placement only, never permission to capture. Existing recorder services still
 * check the actual microphone/screen consent and acquire their normal exclusive recording lease. */
internal object AnywhereDock {
    private fun file(c:Context)=AtomicFile(File(c.noBackupFilesDir,"anywhere-dock"))
    fun mark(c:Context,action:AnywhereAction){AnywhereLook.write(file(c),"${action.name},${SystemClock.elapsedRealtime()+90_000}")}
    fun claim(c:Context,action:AnywhereAction):Boolean {
        val f=file(c);val row=runCatching{f.readFully().decodeToString().split(',')}.getOrNull()?:return false
        if(row.getOrNull(1)?.toLongOrNull()?.let{it<SystemClock.elapsedRealtime()}!=false){f.delete();return false}
        if(row.firstOrNull()!=action.name)return false
        f.delete();return true
    }
    fun clear(c:Context){file(c).delete()}
}
