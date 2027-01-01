package ly.anoma.hex.own

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R

/** Settings › Theme: every theme as a small keyboard in its colours. A tap puts it on, here and on the keyboard. */
@Composable
internal fun ThemePage(customize: () -> Unit) {
    val activity = LocalContext.current as? Activity ?: return
    val chosen = Themes.chosen(activity)
    val shade = Themes.shade(activity)
    val dark = shade == Shade.Dark || shade == Shade.Automatic && isSystemInDarkTheme()
    SettingTitle(R.string.own_theme, chosen, GoogleThemes.PHONE) { Themes.choose(activity, id = it) }
    if(KeyLook(activity).phonePalette!=PhonePalette.Off)Label(stringResource(R.string.phone_palette_overrides_theme),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
    Shades(shade) { Themes.choose(activity, shade = it) }
    val all = Themes.all(activity)
    Card { Entry(stringResource(R.string.own_paint), value = all.firstOrNull { it.id == chosen }?.name.orEmpty() + "  ›", action = customize) }
    var sought by rememberSaveable { mutableStateOf("") }
    val ink = colorResource(R.color.ink)
    BasicTextField(sought, { sought = it }, Modifier.fillMaxWidth().background(colorResource(R.color.sheet), RoundedCornerShape(14.dp))
        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 13.dp), singleLine = true,
        textStyle = TextStyle(color = ink, fontSize = 16.sp), cursorBrush = SolidColor(ink),
        decorationBox = { field -> Box(propagateMinConstraints = true) { if (sought.isEmpty()) Label(stringResource(R.string.own_theme_search), muted = true); field() } })
    // The first ones are there at once, the rest follow a few in each frame.
    var many by remember { mutableIntStateOf(12) }
    LaunchedEffect(all.size) { while (many < all.size) { withFrameNanos {}; many += 8 } }
    val found = if (sought.isBlank()) all.take(many) else all.filter { theme ->
        val query = sought.trim()
        theme.name.contains(query, true) || theme.game?.let { it.contains(query, true) || query.equals("games", true) || query.equals("game", true) } == true }
    if (found.isEmpty()) Label(stringResource(R.string.own_theme_none), muted = true, mod = Modifier.padding(start = 7.dp))
    Tiles(found, chosen, dark) { Themes.choose(activity, id = it) }
}

@Composable
private fun Tiles(themes: List<Theme>, chosen: String, dark: Boolean, choose: (String) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        themes.chunked(2).forEach { pair -> key(pair.first().id) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { theme ->
                    Tile(theme.name, theme.game, if (dark) theme.night else theme.day, theme.id == chosen,
                        Modifier.weight(1f), theme.id == GoogleThemes.PHONE) { choose(theme.id) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        } }
    }
}

@Composable
private fun Shades(shade: Shade, choose: (Shade) -> Unit) {
    // In the order of Shade.
    Choice(listOf(R.string.own_theme_automatic, R.string.own_theme_light, R.string.own_theme_dark), shade.ordinal) { choose(Shade.entries[it]) }
}

@Composable
private fun Tile(name: String, game: String?, colours: Palette, on: Boolean, mod: Modifier, factory: Boolean, choose: () -> Unit) {
    // The ring lies outside the picture with a gap, so the picture's own colours stay what they are.
    Column(mod.selectable(on, interactionSource = null, indication = null, role = Role.RadioButton, onClick = choose)) {
        val ring = if (on) colorResource(R.color.accent) else Color.Transparent
        Keys(colours, Modifier.fillMaxWidth().border(2.dp, ring, RoundedCornerShape(18.dp)).padding(5.dp)
            .aspectRatio(1.55f).clip(RoundedCornerShape(13.dp)).border(1.dp, Color(colours.rule), RoundedCornerShape(13.dp)))
        Label(name, size = 14, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, muted = !on,
            mod = Modifier.padding(start = 7.dp, end = 7.dp, top = 5.dp))
        if (factory) Label(stringResource(R.string.choice_default), size = 12, muted = true, mod = Modifier.padding(start = 7.dp))
        if (game != null) Label(stringResource(R.string.own_inspired, game), size = 12, muted = true,
            lines = 2, mod = Modifier.padding(horizontal = 7.dp))
    }
}

/** A line somebody has written above a keyboard whose Enter key sends it. */
@Composable
internal fun Keys(colours: Palette, mod: Modifier) = Canvas(mod) {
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
