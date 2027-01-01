package ly.anoma.hex.own

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Color.HSVToColor
import android.graphics.Color.colorToHSV
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule

/** The parts of a theme that can have another colour. The order is what is saved. */
internal enum class Part(val title: Int, val of: (Palette) -> Int) {
    Background(R.string.own_paint_background, { it.keyboard }), Keys(R.string.own_paint_keys, { it.key }),
    Special(R.string.own_paint_special, { it.modifier }), Letters(R.string.own_paint_letters, { it.ink }), Accent(R.string.own_paint_accent, { it.accent }),
    Pressed(R.string.paint_pressed, { it.pressed }), Highlight(R.string.paint_highlight, { it.accentInk }),
    Note(R.string.paint_note, { it.quiet }), Sheet(R.string.paint_sheet, { it.sheet }), Page(R.string.paint_page, { it.page })
}

/** What somebody changed about one theme, by day or by night: colours of their own, how strong all of them are, and how much
 * of the accent is in the rest, both in percent. */
internal data class Paint(val colours: Map<Part, Int> = emptyMap(), val vivid: Int = 100, val tint: Int = 0) {
    val plain get() = colours.isEmpty() && vivid == 100 && tint == 0

    fun on(old: Palette): Palette {
        if (plain) return old
        fun strong(colour: Int): Int {
            if (vivid == 100) return colour
            val lab = DoubleArray(3)
            ColorUtils.colorToLAB(colour, lab)
            return ColorUtils.LABToColor(lab[0], (lab[1] * vivid / 100).coerceIn(-128.0, 127.0), (lab[2] * vivid / 100).coerceIn(-128.0, 127.0))
        }
        val accent = colours[Part.Accent] ?: strong(old.accent)
        fun plane(colour: Int) = strong(colour).let { if (tint == 0) it else ColorUtils.blendARGB(it, accent, tint * MOST_TINT / 100) }
        val ink = colours[Part.Letters] ?: old.ink
        val key = colours[Part.Keys] ?: plane(old.key)
        val ground = colours[Part.Background]
        val keyboard = ground ?: plane(old.keyboard)
        var page = colours[Part.Page] ?: ground ?: plane(old.page)
        var sheet = colours[Part.Sheet] ?: if (ground != null) ColorUtils.blendARGB(ground, ink, 0.05f) else plane(old.sheet)
        // The app writes with the same colour as the keys: where that would be lost on the background, the keys' own lies there.
        fun lost(on: Int) = ColorUtils.calculateContrast(ink, on) < READABLE
        if (lost(page) || lost(sheet)) {
            page = if (!lost(key)) key else if (ColorUtils.calculateLuminance(ink) > 0.2) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            sheet = ColorUtils.blendARGB(page, ink, 0.05f)
        }
        return Palette(intArrayOf(page, sheet, ink,
            colours[Part.Note]?.takeIf { ColorUtils.calculateContrast(it, sheet) >= 4.5 && ColorUtils.calculateContrast(it, page) >= 4.5 } ?: if (Part.Letters in colours || page != plane(old.page)) ColorUtils.blendARGB(ink, page, 0.28f) else old.quiet,
            ColorUtils.blendARGB(sheet, ink, 0.12f), keyboard, key, colours[Part.Special] ?: plane(old.modifier),
            colours[Part.Pressed] ?: ColorUtils.blendARGB(key, ink, 0.18f), accent,
            colours[Part.Highlight]?.takeIf { ColorUtils.calculateContrast(it, accent) >= 4.5 } ?: if (Part.Accent in colours || vivid != 100) listOf(android.graphics.Color.WHITE, android.graphics.Color.BLACK)
                .maxBy { ColorUtils.calculateContrast(it, accent) + if (it == android.graphics.Color.WHITE) 1.5 else 0.0 } else old.accentInk,
            ground ?: plane(old.bare)))
    }

    private fun text() = Part.entries.joinToString(" ") { part -> colours[part]?.let(::hex) ?: "-" } + " $vivid $tint"

    companion object {
        /** How much of the accent is in the rest at most. */
        private const val MOST_TINT = 0.35f
        private const val READABLE = 3.0
        fun hex(colour: Int) = "%06x".format(colour and 0xffffff)
        fun colour(hex: String): Int? = hex.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or (0xff shl 24) }
        private fun key(id: String, night: Boolean) = "paint.$id." + if (night) "night" else "day"

        fun of(saved: SharedPreferences, id: String, night: Boolean): Paint {
            val words = saved.getString(key(id, night), null)?.split(' ')?.takeIf { it.size == 7 || it.size == Part.entries.size + 2 } ?: return Paint()
            return Paint(Part.entries.take(words.size - 2).mapNotNull { part -> colour(words[part.ordinal])?.let { part to it } }.toMap(),
                words[words.size - 2].toIntOrNull()?.coerceIn(0, 200) ?: 100, words.last().toIntOrNull()?.coerceIn(0, 100) ?: 0)
        }
        fun put(saved: SharedPreferences, id: String, night: Boolean, paint: Paint) = saved.edit().run {
            if (paint.plain) remove(key(id, night)) else putString(key(id, night), paint.text())
            apply()
        }
        /** The themes somebody painted. */
        fun painted(saved: SharedPreferences): Set<String> = saved.all.keys.filter { it.startsWith("paint.") }
            .mapTo(HashSet()) { it.removePrefix("paint.").substringBeforeLast('.') }
    }
}

/** Settings › Appearance › Theme › Customize: the chosen theme's colours, by day and by night. */
@Composable
internal fun PaintPage() {
    val activity = LocalContext.current as? Activity ?: return
    val id = Themes.chosen(activity)
    val shade = Themes.shade(activity)
    val now = shade == Shade.Dark || shade == Shade.Automatic && isSystemInDarkTheme()
    var night by remember { mutableStateOf(now) }
    val theme = Themes.all(activity).firstOrNull { it.id == id } ?: return
    val was = Themes.plain(activity).firstOrNull { it.id == id } ?: return
    Choice(listOf(R.string.own_theme_light, R.string.own_theme_dark), if (night) 1 else 0, default = null) { night = it == 1 }
    key(night) {
        val saved = Themes.paint(activity, id, night)
        var paint by remember { mutableStateOf(saved) }
        var open by remember { mutableStateOf<Part?>(null) }
        val base = if (night) was.night else was.day
        val shown = paint.on(base)
        fun save(next: Paint) { paint = next; Themes.paint(activity, id, night, next) }
        Keys(shown, Modifier.fillMaxWidth().aspectRatio(1.55f).clip(RoundedCornerShape(18.dp)).border(1.dp, Color(shown.rule), RoundedCornerShape(18.dp)))
        Label(theme.name, size = 15, muted = true, mod = Modifier.padding(start = 7.dp))
        Card {
            Part.entries.forEachIndexed { i, part ->
                if (i > 0) Rule()
                val colour = part.of(shown)
                val state = stringResource(if (open == part) R.string.fold_open else R.string.fold_closed)
                Row(Modifier.fillMaxWidth().semantics { stateDescription = state }
                    .clickable(role = Role.Button) { open = if (open == part) null else part }.heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label(stringResource(part.title), weight = FontWeight.Medium)
                        Label("#" + Paint.hex(colour), size = 14)
                        Label(stringResource(R.string.choice_factory, "#" + Paint.hex(part.of(base))), size = 13, muted = true)
                    }
                    ResetValue(stringResource(part.title), paint.colours[part]?.let { Paint.hex(it) }.orEmpty(), "") { hex ->
                        val value = Paint.colour(hex)
                        open = null
                        save(paint.copy(colours = if (value == null) paint.colours - part else paint.colours + (part to value)))
                    }
                    Spacer(Modifier.size(30.dp).background(Color(colour), CircleShape).border(1.dp, colorResource(R.color.rule), CircleShape))
                    Label(if (open == part) "⌃" else "⌄", size = 22, muted = true)
                }
                if (open == part) Picker(colour, { paint = paint.copy(colours = paint.colours + (part to it)) }) { save(paint) }
            }
        }
        Card {
            Percent(R.string.own_paint_vivid, paint.vivid, 0..200, { paint = paint.copy(vivid = it) }) { save(paint) }
            Rule(); Percent(R.string.own_paint_tint, paint.tint, 0..100, { paint = paint.copy(tint = it) }, default = 0) { save(paint) }
        }
        SettingTitle(R.string.own_paint_reset, paint, Paint()) { open = null; save(it) }
    }
}

/** A colour by hand: how strong and how bright in the square, which one on the bar, or as its six letters. */
@Composable
private fun Picker(colour: Int, change: (Int) -> Unit, done: () -> Unit) {
    val first = remember { FloatArray(3).also { colorToHSV(colour, it) } }
    var hue by remember { mutableStateOf(first[0]) }
    var strong by remember { mutableStateOf(first[1]) }
    var bright by remember { mutableStateOf(first[2]) }
    var letters by remember { mutableStateOf(Paint.hex(colour)) }
    val tell by rememberUpdatedState(change)
    val end by rememberUpdatedState(done)
    fun now() = HSVToColor(floatArrayOf(hue, strong, bright))
    fun moved() { now().let { letters = Paint.hex(it); tell(it) } }
    val ink = colorResource(R.color.ink)
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Canvas(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp)).follow({ x, y -> strong = x; bright = 1 - y; moved() }) { end() }) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color(HSVToColor(floatArrayOf(hue, 1f, 1f))))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            knob(Offset(strong * size.width, (1 - bright) * size.height), Color(now()))
        }
        Canvas(Modifier.fillMaxWidth().height(48.dp).follow({ x, _ -> hue = x * 359.9f; moved() }) { end() }) {
            val high = 16.dp.toPx(); val top = (size.height - high) / 2
            drawRoundRect(Brush.horizontalGradient((0..6).map { Color(HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }), Offset(0f, top),
                Size(size.width, high), CornerRadius(high / 2))
            knob(Offset(hue / 360f * size.width, size.height / 2), Color(HSVToColor(floatArrayOf(hue, 1f, 1f))))
        }
        val hexDescription=stringResource(R.string.settings_hex_color)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("#", muted = true)
            BasicTextField(letters, { typed ->
                letters = typed.filter { it.isLetterOrDigit() }.take(6).lowercase()
                Paint.colour(letters)?.let {
                    val parts = FloatArray(3).also { put -> colorToHSV(it, put) }
                    hue = parts[0]; strong = parts[1]; bright = parts[2]
                    tell(it); end()
                }
            }, Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = hexDescription }.padding(vertical = 11.dp), singleLine = true,
                textStyle = TextStyle(color = ink, fontSize = 16.sp), cursorBrush = SolidColor(ink))
        }
    }
}

private fun DrawScope.knob(at: Offset, colour: Color) {
    val round = 11.dp.toPx()
    val place = Offset(at.x.coerceIn(round, maxOf(round, size.width - round)), at.y.coerceIn(round, maxOf(round, size.height - round)))
    drawCircle(Color.Black.copy(alpha = 0.22f), round + 1.5.dp.toPx(), place)
    drawCircle(Color.White, round, place)
    drawCircle(colour, round - 3.dp.toPx(), place)
}

/** Tells where a finger is, from 0 to 1 both ways, from when it goes down until it lifts. The page doesn't scroll meanwhile. */
private fun Modifier.follow(at: (Float, Float) -> Unit, done: () -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        fun tell(place: Offset) = at((place.x / size.width).coerceIn(0f, 1f), (place.y / size.height).coerceIn(0f, 1f))
        val down = awaitFirstDown()
        down.consume(); tell(down.position)
        while (true) {
            val one = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!one.pressed) { one.consume(); break }
            tell(one.position); one.consume()
        }
        done()
    }
}
