package ly.anoma.hex.own

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.inter

/** The keyboard with the chosen colours and shapes, drawn small. */
@Composable
internal fun KeyPicture(ground: Ground, veil: Int, borders: Boolean, round: Boolean, phoneFont: Boolean, letters: Int, emojiKey: Boolean, numberRow: Boolean, hand: Hand) {
    val context = LocalContext.current
    val shade = Themes.shade(context)
    val dark = shade == Shade.Dark || shade == Shade.Automatic && isSystemInDarkTheme()
    val chosen = Themes.chosen(context)
    val theme = Themes.all(context).firstOrNull { it.id == chosen } ?: return
    val colours = if (dark) theme.night else theme.day
    val marked = Themes.worn(context) && !(borders && Themes.gboard(context))
    val ink = Color(colours.ink)
    val measurer = rememberTextMeasurer(64)
    val font = if (phoneFont) FontFamily.SansSerif else inter
    val shift = painterResource(R.drawable.ic_shift)
    val delete = painterResource(R.drawable.ic_delete)
    val enter = painterResource(R.drawable.ic_enter)
    val emoji = painterResource(R.drawable.ic_emoji)
    val rows = if (numberRow) 5 else 4
    val photo = if (ground == Ground.Photo) Backdrop.photo(context)?.asImageBitmap() else null
    Canvas(Modifier.fillMaxWidth().clearAndSetSemantics {}.aspectRatio(100f / (rows * ROW + 5f)).clip(RoundedCornerShape(14.dp))) {
        val base = Color(if (borders) colours.keyboard else colours.bare)
        when (ground) {
            Ground.Plain -> drawRect(base)
            Ground.Gradient -> drawRect(Brush.linearGradient(listOf(base, Color(ColorUtils.blendARGB(base.toArgb(), colours.accent, Backdrop.TINT)))))
            Ground.Photo -> {
                photo?.let { drawCovering(it) }
                drawRect(base, alpha = if (photo == null) 1f else veil / 100f)
            }
        }
        val through = if (ground == Ground.Photo) Backdrop.CAP / 255f else 1f
        val whole = size.width / 100f
        // One-handed, the keys leave the same share free as on the real keyboard.
        val share = if (hand == Hand.Both) 1f else 1f - FREE
        val wide = (size.width - 4f * whole) * share
        val left = 2f * whole + if (hand == Hand.Right) (size.width - 4f * whole) * FREE else 0f
        val key = wide / 10f
        val high = ROW * whole
        val gap = 0.6f * whole

        fun cap(row: Int, from: Float, keys: Float, colour: Int, special: Boolean = false, space: Boolean = false): Pair<Offset, Size> {
            val at = Offset(left + from * key + gap, 2.5f * whole + row * high + gap * 1.4f)
            val box = Size(keys * key - 2 * gap, high - 2.8f * gap)
            val pill = !borders && (special || space)
            if (borders || pill) {
                val tall = if (pill) minOf(box.height, PILL * whole) else box.height
                val corner = if (pill || round && special) tall / 2 else 1.5f * whole
                drawRoundRect(Color(colour).let { if (it.alpha == 1f && !(special && marked)) it.copy(alpha = through) else it }, Offset(at.x, at.y + (box.height - tall) / 2), Size(box.width, tall), CornerRadius(corner))
            }
            return at to box
        }
        fun written(text: String, place: Pair<Offset, Size>, size: Float, colour: Color = ink) =
            write(measurer, text, place, TextStyle(color = colour, fontFamily = font, fontWeight = FontWeight.Normal,
                fontSize = (size * whole * letters / 100f).toSp()))
        fun drawn(icon: Painter, place: Pair<Offset, Size>, colour: Color = ink) = icon(icon, place, 5.4f * whole, colour)

        var row = 0
        if (numberRow) { "1234567890".forEachIndexed { i, c -> written("$c", cap(row, i.toFloat(), 1f, colours.key), 4.6f) }; row++ }
        "qwertyuiop".forEachIndexed { i, c -> written("$c", cap(row, i.toFloat(), 1f, colours.key), 5.4f) }; row++
        "asdfghjkl".forEachIndexed { i, c -> written("$c", cap(row, i + 0.5f, 1f, colours.key), 5.4f) }; row++
        val plain = colours.modifier
        drawn(shift, cap(row, 0f, 1.5f, plain))
        "zxcvbnm".forEachIndexed { i, c -> written("$c", cap(row, i + 1.5f, 1f, colours.key), 5.4f) }
        drawn(delete, cap(row, 8.5f, 1.5f, plain)); row++
        written("?123", cap(row, 0f, 1.5f, colours.modifier, special = true), 3.8f)
        written(",", cap(row, 1.5f, 1f, colours.modifier), 5.4f)
        if (emojiKey) drawn(emoji, cap(row, 2.5f, 1f, colours.key))
        val space = if (emojiKey) 3.5f else 2.5f
        cap(row, space, 7.5f - space, if (borders) colours.key else colours.ink and 0xffffff or 0x1a000000, space = true)
        written(".", cap(row, 7.5f, 1f, colours.modifier), 5.4f)
        drawn(enter, cap(row, 8.5f, 1.5f, if (marked) colours.accent else colours.modifier, special = true),
            if (marked) Color(colours.accentInk) else ink)
    }
}

private fun DrawScope.drawCovering(photo: ImageBitmap) {
    val share = minOf(photo.width / size.width, photo.height / size.height)
    val part = IntSize((size.width * share).toInt(), (size.height * share).toInt())
    drawImage(photo, IntOffset((photo.width - part.width) / 2, (photo.height - part.height) / 2), part,
        dstSize = IntSize(size.width.toInt(), size.height.toInt()))
}

private fun DrawScope.write(measurer: TextMeasurer, text: String, place: Pair<Offset, Size>, style: TextStyle) {
    val laid = measurer.measure(text, style, softWrap = false, maxLines = 1)
    val (at, box) = place
    drawText(laid, topLeft = Offset(at.x + (box.width - laid.size.width) / 2, at.y + (box.height - laid.size.height) / 2))
}

private fun DrawScope.icon(icon: Painter, place: Pair<Offset, Size>, side: Float, colour: Color) {
    val (at, box) = place
    translate(at.x + (box.width - side) / 2, at.y + (box.height - side) / 2) {
        with(icon) { draw(Size(side, side), colorFilter = ColorFilter.tint(colour)) }
    }
}

/** A row's height, a pill's height and the part one-handed leaves free, in hundredths of the width or as a share. */
private const val ROW = 13.6f
private const val PILL = 9f
private const val FREE = 0.17f
