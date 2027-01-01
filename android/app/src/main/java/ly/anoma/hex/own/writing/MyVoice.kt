package ly.anoma.hex.own

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import ly.anoma.hex.Card
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.inter
import org.json.JSONArray

/** Messages the person picked to show how they write. Only Rewrite › Like me reads them. Nothing is ever added by the
 * keyboard, and the file stays out of backups and templates ([PortableSettings]). */
internal object MyVoice {
    const val FILE = "own.voice"
    const val MOST = 5
    const val LONGEST = 300
    private fun saved(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun samples(context: Context): List<String> = runCatching {
        JSONArray(saved(context).getString("samples", "[]")).let { list -> List(list.length(), list::getString) }
    }.getOrDefault(emptyList()).filter(String::isNotBlank).take(MOST)

    fun save(context: Context, samples: List<String>) = saved(context).edit {
        putString("samples", JSONArray(samples.map { it.trim().take(LONGEST) }.filter(String::isNotEmpty).take(MOST)).toString())
    }

    /** For the system part of the request, where they don't count against the text's own length. */
    fun manner(samples: List<String>) = "\n\nThese messages show how the person writes. Copy only their manner: length, punctuation, " +
        "capital letters, greetings and emoji. Never use their facts, names or topics.\n" + samples.joinToString("\n") { "<example>$it</example>" }
}

@Composable
internal fun MyVoiceCard() {
    val context = LocalContext.current
    var rows by remember { mutableStateOf(MyVoice.samples(context).let { if (it.size < MyVoice.MOST) it + "" else it }) }
    val ink = colorResource(R.color.ink)
    Heading(R.string.rewrite_mine_title)
    Label(stringResource(R.string.rewrite_mine_detail), size = 14, muted = true, mod = Modifier.padding(horizontal = 12.dp))
    Card {
        rows.forEachIndexed { i, value ->
            if (i > 0) Rule()
            val hint = stringResource(R.string.rewrite_mine_hint, i + 1)
            BasicTextField(value, { typed ->
                val now = rows.toMutableList().also { it[i] = typed.take(MyVoice.LONGEST) }
                // One empty row waits at the end, and an emptied one before it goes once another is edited.
                rows = now.filterIndexed { at, row -> at == i || row.isNotEmpty() }.let { if (it.last().isNotEmpty() && it.size < MyVoice.MOST) it + "" else it }
                MyVoice.save(context, rows)
            }, Modifier.fillMaxWidth().semantics { contentDescription = hint },
                textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp, lineHeight = 22.sp), cursorBrush = SolidColor(ink),
                decorationBox = { field ->
                    Box(Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 14.dp)) {
                        if (value.isEmpty()) Label(hint, muted = true)
                        field()
                    }
                })
        }
    }
}
