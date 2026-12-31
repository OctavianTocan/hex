package ly.anoma.hex.own

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font as NativeFont
import android.graphics.fonts.FontFamily as NativeFontFamily
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.lang.ref.WeakReference
import java.text.Bidi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ly.anoma.hex.Card
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Toggle
import ly.anoma.hex.inter

/** Fonts whose own rules mark up what is written in them, unlike [KeyFont]. They need words side by side, so they are for text
 * h4x shows itself, never for keycaps or other apps. Made by scripts/own/smart-fonts.py. [sample] is English, as the rules are. */
internal enum class SmartFont(val id: String, val title: String, val note: Int, val sample: String) {
    SlopSans("slop_sans", "Slop Sans", R.string.smart_slop, "Let that sink in. It is a testament to the power of teamwork."),
    GeistEverything("geist_everything", "Geist Everything", R.string.smart_everything,
        "# Today\n- [x] #FF4F00 is up +38%: [2,4,3,6,8]\nPer my last email, press Ctrl+S after `return 7; // ok`"),
    GeistSubtext("geist_subtext", "Geist Subtext", R.string.smart_subtext, "Sorry to bother you. Per my last email, it is due today."),
    GeistMarkdown("geist_markdown", "Geist Markdown", R.string.smart_markdown, "# Shopping list\n- [x] milk\n- [ ] some **good** bread"),
    GeistCharts("geist_charts", "Geist Charts", R.string.smart_charts, "Steps [2, 4, 3, 6, 8, 9] are +38%, so 85% done"),
    GeistHex("geist_hex", "Geist Hex", R.string.smart_hex, "The button is #FF4F00, the link #2A6FDB."),
    GeistShortcuts("geist_shortcuts", "Geist Shortcuts", R.string.smart_shortcuts, "Press Ctrl+Shift+P, then [Enter]"),
    GeistMonoHighlight("geist_mono_highlight", "Geist Mono Highlight", R.string.smart_highlight, "const name = \"h4x\";\nreturn name.length;");

    /** Null when the phone can't read the font: then the text is shown plainly. Not on the main thread; the largest is 6.6 MB. */
    fun typeface(context: Context): Typeface? = synchronized(made) {
        made[this]?.get() ?: runCatching {
            val font = NativeFont.Builder(context.assets, "smart/$id.ttf").build()
            Typeface.CustomFallbackBuilder(NativeFontFamily.Builder(font).build()).setSystemFallback("sans-serif").build()
        }.getOrNull()?.also { made[this] = WeakReference(it) }
    }

    companion object {
        const val KEY = "smartFont"
        /** Only while something shows them. */
        private val made = HashMap<SmartFont, WeakReference<Typeface>>()
        private fun saved(context: Context) = context.getSharedPreferences(KeyLook.FILE, Context.MODE_PRIVATE)
        /** What dictations on the app's home are shown in, or null for the usual font. */
        fun chosen(context: Context): SmartFont? = saved(context).getString(KEY, null).let { id -> entries.firstOrNull { it.id == id } }
        fun choose(context: Context, font: SmartFont?) = saved(context).edit().apply { if (font == null) remove(KEY) else putString(KEY, font.id) }.apply()
    }
}

/**
 * [text] in lines that a smart font can read whole. Android shapes each word by itself and cuts at every space (Minikin's
 * LayoutSplitter), so no rule would ever see two words. It doesn't cut at a no-break space, which these fonts draw as an ordinary
 * one. Only what is drawn has them, never [text] itself. A phrase that runs over the end of a line isn't recognised.
 */
private fun lay(text: String, paint: Paint, width: Float, alive: () -> Unit): List<String> = buildList {
    fun fixed(line: String) = line.replace(' ', '\u00A0')
    for (paragraph in text.replace("\r", "").replace("\t", "    ").split('\n')) {
        if (paragraph.isBlank()) { add(""); continue }
        var rest = paragraph
        while (rest.isNotEmpty()) {
            alive()
            // Word by word first, which is quick, then as the font really draws the line: a mark can make it wider.
            var end = paint.breakText(rest, true, width, null).coerceAtLeast(1)
            if (end < rest.length) rest.lastIndexOf(' ', end).let { if (it > 0) end = it }
            while (end > 1 && paint.measureText(fixed(rest.substring(0, end))) > width) {
                alive()
                val space = rest.lastIndexOf(' ', end - 1)
                end = if (space > 0) space else end - 1
            }
            if (end < rest.length && rest[end].isLowSurrogate()) end = if (end > 1) end - 1 else end + 1
            add(fixed(rest.substring(0, end)))
            rest = rest.substring(end).removePrefix(" ")
        }
    }
}

private class Lines(val font: SmartFont, val all: List<String>, val paint: Paint)

/** Android draws a font's first set of colors only, and in these that is the one for a light page. So it is always paper. */
private val PAPER = Color.White
private val INK = Color(0xFF1C1C1E)
/** Past this the text is shown plainly: every line is shaped whole. */
internal const val SMART_LONGEST = 2000

/** [text] as [font] marks it up, on paper. A screen reader reads the plain text. */
@Composable
internal fun SmartText(text: String, font: SmartFont, mod: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(mod.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(PAPER).padding(horizontal = 12.dp, vertical = 10.dp)
        .clearAndSetSemantics { contentDescription = text }) {
        val width = constraints.maxWidth.toFloat()
        val size = with(density) { 17.sp.toPx() }
        val lines by produceState<Lines?>(null, text, font, width, size) {
            if (text.length > SMART_LONGEST || Bidi.requiresBidi(text.toCharArray(), 0, text.length)) { value = null; return@produceState }
            // While somebody types, the text on show stays until they pause for a moment.
            if (value != null) delay(80)
            value = withContext(Dispatchers.Default) {
                font.typeface(context)?.let { face ->
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; color = INK.toArgb() }
                    Lines(font, lay(text, paint, width) { ensureActive() }, paint)
                }
            }
        }
        val shown = lines?.takeIf { it.font == font }
        if (shown == null) BasicText(text, style = TextStyle(color = INK, fontFamily = inter, fontSize = 17.sp, lineHeight = 26.sp))
        else {
            val high = size * 1.5f
            Canvas(Modifier.fillMaxWidth().height(with(density) { (high * shown.all.size).toDp() })) {
                drawIntoCanvas { canvas -> shown.all.forEachIndexed { i, line -> canvas.nativeCanvas.drawText(line, 0f, high * i + size * 1.08f, shown.paint) } }
            }
        }
    }
}

/** Settings › Smart fonts: what each does, a place to try them, and the one place h4x can use them for you. */
@Composable
internal fun SmartFontsPage(revision: Int) {
    val context = LocalContext.current
    val chosen = remember(revision) { SmartFont.chosen(context) }
    var picked by rememberSaveable { mutableStateOf((chosen ?: SmartFont.SlopSans).name) }
    val font = chosen ?: SmartFont.valueOf(picked)
    // Kept nowhere: it goes when the page closes.
    var text by remember { mutableStateOf("") }
    val ink = colorResource(R.color.ink)
    val hint = stringResource(R.string.smart_try)
    Label(stringResource(R.string.smart_intro), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    Card {
        BasicTextField(text, { text = it.take(SMART_LONGEST) }, Modifier.fillMaxWidth().semantics { contentDescription = hint }.padding(16.dp), maxLines = 6,
            textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp), cursorBrush = SolidColor(ink),
            decorationBox = { field -> Box { if (text.isEmpty()) Label(hint, muted = true); field() } })
        SmartText(text.ifBlank { font.sample }, font, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
    }
    Card {
        Toggle(stringResource(R.string.smart_use), stringResource(R.string.smart_use_note), chosen != null, noteLines = Int.MAX_VALUE) {
            picked = font.name
            SmartFont.choose(context, if (it) font else null)
        }
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (one in SmartFont.entries) Card {
            ChoiceRow(one.title, stringResource(one.note), selected = one == font) {
                picked = one.name
                if (chosen != null) SmartFont.choose(context, one)
            }
            SmartText(one.sample, one, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
    }
    Label(stringResource(R.string.smart_where), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
}
