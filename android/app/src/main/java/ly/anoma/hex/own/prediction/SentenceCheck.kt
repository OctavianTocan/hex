package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import ly.anoma.hex.R
import ly.anoma.hex.Toggle
import kotlin.math.abs

/** Whether a full stop has the whole sentence before it corrected once more, now that all of it is known (KeyboardEngine.sweep). */
internal object SentenceCheck {
    private fun saved(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun on(context: Context) = saved(context).getBoolean("wholeSentence", true)
    fun turn(context: Context, on: Boolean) = saved(context).edit { putBoolean("wholeSentence", on) }

    /** Whether [typed] may be a slip of [meant]: a letter or two apart, and not merely its beginning. */
    fun near(typed: String, meant: String): Boolean {
        val most = if (typed.length <= 4) 1 else 2
        if (abs(typed.length - meant.length) > most || meant.startsWith(typed) && meant.length - typed.length > 1) return false
        // The distance between the two with neighbours swapped as one step.
        var older = IntArray(meant.length + 1); var old = IntArray(meant.length + 1) { it }
        for (i in 1..typed.length) {
            val now = IntArray(meant.length + 1); now[0] = i
            for (j in 1..meant.length) {
                val same = if (typed[i - 1] == meant[j - 1]) 0 else 1
                var best = minOf(old[j] + 1, now[j - 1] + 1, old[j - 1] + same)
                if (i > 1 && j > 1 && typed[i - 1] == meant[j - 2] && typed[i - 2] == meant[j - 1]) best = minOf(best, older[j - 2] + 1)
                now[j] = best
            }
            older = old; old = now
        }
        return old[meant.length] <= most
    }
}

@Composable
internal fun SentenceCheckRow() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(SentenceCheck.on(context)) }
    Toggle(stringResource(R.string.own_sentence_check), stringResource(R.string.own_sentence_check_detail), on, default = true, noteLines = Int.MAX_VALUE) {
        on = it; SentenceCheck.turn(context, it)
    }
}
