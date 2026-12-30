package ly.anoma.probe

import android.content.Context
import android.os.Build
import java.io.File

/** Numbers only. Never what was typed, said or shown. */
internal object Report {
    private val lines = ArrayList<String>()
    val text get() = synchronized(lines) { "Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n" + lines.joinToString("\n") }
    var changed: (() -> Unit)? = null
    fun add(line: String) {
        synchronized(lines) { lines += "%tT %s".format(System.currentTimeMillis(), line); while (lines.size > 400) lines.removeAt(0) }
        changed?.invoke()
    }
    fun pictures(context: Context) = File(context.filesDir, "stills")
    fun clear(context: Context) { synchronized(lines) { lines.clear() }; pictures(context).deleteRecursively(); changed?.invoke() }
}
