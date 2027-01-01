package ly.anoma.hex.own

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Label
import ly.anoma.hex.R

/** Keep only this control's previous value. Undo never writes a snapshot of the whole page. */
@Composable
internal fun <T: Any> ResetValue(label: String, value: T, default: T, change: (T) -> Unit) {
    if (!ly.anoma.hex.LocalAvailable.current) return
    var previous by remember(label, default) { mutableStateOf<T?>(null) }
    val undo = previous
    if (value == default && undo == null) return
    val reset = value != default
    val hint = stringResource(if (reset) R.string.reset_one else R.string.undo_one, label)
    Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clickable(onClickLabel = hint, role = Role.Button) {
        if (reset) { previous = value; change(default) }
        else { previous = null; undo?.let(change) }
    }, contentAlignment = Alignment.Center) {
        if (reset) Image(painterResource(ly.anoma.hex.own.KeyLook(androidx.compose.ui.platform.LocalContext.current).phoneIcon(R.drawable.ic_reset_value)), hint, Modifier.size(19.dp),
            colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
        else Label(stringResource(R.string.own_tool_undo), size = 13)
    }
}

@Composable
internal fun <T: Any> SettingTitle(title: Int, value: T, default: T, change: (T) -> Unit) {
    val label = stringResource(title)
    val settings = ly.anoma.hex.LocalSettingsSurface.current
    Row(Modifier.fillMaxWidth().heightIn(min = if (settings) 30.dp else 48.dp).padding(start = if (settings) 4.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Label(label, mod = Modifier.weight(1f), size = if (settings) 14 else 15, muted = settings,
            weight = androidx.compose.ui.text.font.FontWeight.Medium)
        ResetValue(label, value, default, change)
    }
}

@Composable
internal fun <T : Any> ResetEntry(title: Int, note: String?, value: String, current: T, default: T,
                                  action: () -> Unit, defaultLabel: String, dropdown: Boolean = false, change: (T) -> Unit) {
    val name = stringResource(title)
    if (ly.anoma.hex.LocalSettingsSurface.current) {
        ly.anoma.hex.Entry(name, note, value, action, defaultLabel = defaultLabel, dropdown = dropdown,
            trailing = { ResetValue(name, current, default, change) })
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { ly.anoma.hex.Entry(name, note, value, action, defaultLabel = defaultLabel, dropdown = dropdown) }
        ResetValue(name, current, default, change)
    }
}
