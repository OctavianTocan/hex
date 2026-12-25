package ly.anoma.hex.own

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Label
import ly.anoma.hex.R

/** Settings › Theme: every theme as a small keyboard in its colours. A tap puts it on, here and on the keyboard. */
@Composable
internal fun ThemePage() {
    val activity = LocalContext.current as? Activity ?: return
    val chosen = Themes.chosen(activity)
    val dark = !booleanResource(R.bool.light_bars)
    Shades(Themes.shade(activity)) { Themes.choose(activity, shade = it) }
    Themes.all(activity).groupBy { it.from }.forEach { (from, themes) ->
        Label(stringResource(from.title), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
        Tiles(themes, chosen, dark) { Themes.choose(activity, id = it) }
    }
}

@Composable
private fun Tiles(themes: List<Theme>, chosen: String, dark: Boolean, choose: (String) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        themes.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { theme ->
                    Tile(theme.name, if (dark) theme.night else theme.day, theme.id == chosen, Modifier.weight(1f)) { choose(theme.id) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Shades(shade: Shade, choose: (Shade) -> Unit) {
    val names = mapOf(Shade.Automatic to R.string.own_theme_automatic, Shade.Light to R.string.own_theme_light, Shade.Dark to R.string.own_theme_dark)
    Row(Modifier.fillMaxWidth().selectableGroup().background(colorResource(R.color.sheet), RoundedCornerShape(14.dp)).padding(4.dp)) {
        Shade.entries.forEach {
            val on = it == shade
            Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp))
                .background(if (on) colorResource(R.color.accent) else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { choose(it) }, contentAlignment = Alignment.Center) {
                Label(stringResource(names.getValue(it)), size = 15, weight = FontWeight.Medium, inverted = on)
            }
        }
    }
}

@Composable
private fun Tile(name: String, colours: Palette, on: Boolean, mod: Modifier, choose: () -> Unit) {
    // The ring lies outside the picture with a gap, so the picture's own colours stay what they are.
    Column(mod.selectable(on, interactionSource = null, indication = null, role = Role.RadioButton, onClick = choose)) {
        val ring = if (on) colorResource(R.color.accent) else Color.Transparent
        Keys(colours, Modifier.fillMaxWidth().border(2.dp, ring, RoundedCornerShape(18.dp)).padding(5.dp)
            .aspectRatio(1.55f).clip(RoundedCornerShape(13.dp)).border(1.dp, Color(colours.rule), RoundedCornerShape(13.dp)))
        Label(name, size = 14, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, muted = !on,
            mod = Modifier.padding(start = 7.dp, end = 7.dp, top = 5.dp))
    }
}

/** A line somebody has written above a keyboard whose Enter key sends it. */
@Composable
private fun Keys(colours: Palette, mod: Modifier) = Canvas(mod) {
    val unit = size.width / 100f
    fun bar(x: Float, y: Float, wide: Float, high: Float, colour: Int, round: Float = 1.7f) =
        drawRoundRect(Color(colour), Offset(x * unit, y * unit), Size(wide * unit, high * unit), CornerRadius(round * unit))
    val rows = size.height / unit
    drawRect(Color(colours.page))
    bar(8f, 7f, 46f, 3.4f, colours.ink)
    bar(8f, 13.5f, 30f, 3.4f, colours.quiet)
    val top = 22f
    drawRect(Color(colours.keyboard), Offset(0f, top * unit), Size(size.width, size.height - top * unit))
    val step = (rows - top - 5f) / 4
    val high = step - 1.8f
    fun y(row: Int) = top + 3.4f + row * step
    for (key in 0 until 10) bar(3f + key * 9.45f, y(0), 7.9f, high, colours.key)
    for (key in 0 until 9) bar(7.7f + key * 9.45f, y(1), 7.9f, high, colours.key)
    bar(3f, y(2), 12.3f, high, colours.modifier)
    for (key in 1 until 8) bar(7.7f + key * 9.45f, y(2), 7.9f, high, colours.key)
    bar(84.7f, y(2), 12.3f, high, colours.modifier)
    bar(3f, y(3), 17f, high, colours.modifier)
    bar(21.9f, y(3), 53.4f, high, colours.key)
    bar(77.2f, y(3), 19.8f, high, colours.accent)
}
