package ly.anoma.hex

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ly.anoma.hex.own.hexColorResource as colorResource

/** Shared geometry for app Settings and the native IME settings cards. */
internal object SettingsMetrics {
    const val CARD_RADIUS = 18
    const val INSET = 16
    const val SWITCH_WIDTH = 44
    const val SWITCH_HEIGHT = 26
    const val SWITCH_PADDING = 3
    const val SWITCH_THUMB = 20
    const val SWITCH_ROW = 56
}

/** Only the subordinate Settings destinations use this layout. Home, setup and
 * the keyboard's independent sheets retain their own surface and density. */
internal val LocalSettingsSurface = staticCompositionLocalOf { false }

@Composable
internal fun SettingsSection(title: String) {
    Label(title, size = 15, weight = FontWeight.Medium, muted = true,
        mod = Modifier.padding(start = SettingsMetrics.INSET.dp, end = SettingsMetrics.INSET.dp, top = 7.dp).semantics { heading() })
}

/** An expanded section has a quiet heading on the same rail as card text.
 * It remains a full-size accessible collapse control. */
@Composable
internal fun SettingsOpenSection(title: String, collapse: () -> Unit) {
    val state = stringResource(R.string.fold_open)
    Row(Modifier.fillMaxWidth().clickable(enabled = LocalAvailable.current, role = Role.Button, onClick = collapse)
        .semantics { stateDescription = state }.heightIn(min = 48.dp).padding(horizontal = SettingsMetrics.INSET.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(title, weight = FontWeight.Medium, size = 15, muted = true,
            mod = Modifier.weight(1f).semantics { heading() })
        Label("⌃", muted = true, size = 20, mod = Modifier.clearAndSetSemantics {})
    }
}

/** A decision row: current value at the trailing edge when it fits; a full-width
 * note beneath. Long/translated values and large text use the same content in
 * a stacked layout rather than truncating the value or squeezing the title. */
@Composable
internal fun SettingsValueRow(
    title: String, note: String?, value: String, action: (() -> Unit)?,
    titleLines: Int, noteLines: Int, defaultLabel: String?, dropdown: Boolean,
    expanded: Boolean?, trailing: (@Composable () -> Unit)?
) {
    val open = expanded ?: when (value) { "⌃" -> true; "⌄" -> false; else -> null }
    val symbol = when (value) { "⌃", "⌄", "↗", "+", "✓", "›", "" -> value; else -> null }
    val display = value.removeSuffix("  ›").trimEnd().takeIf { symbol == null && it.isNotBlank() && action != null }
    val normal = display != null && display == defaultLabel
    val defaultMark = normal && display != stringResource(R.string.choice_default)
    val details = if (defaultLabel != null && display != null && !normal)
        stringResource(R.string.choice_factory, defaultLabel) else null
    val accessibility = open?.let { stringResource(if (it) R.string.fold_open else R.string.fold_closed) }
    val click = if (action == null) Modifier else Modifier.clickable(enabled = LocalAvailable.current, role = Role.Button, onClick = action)
    Column(Modifier.fillMaxWidth().then(click).semantics {
        if (accessibility != null) stateDescription = accessibility
    }.heightIn(min = 56.dp).padding(horizontal = SettingsMetrics.INSET.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.Center) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale
            val inline = display != null && maxWidth.value >= 248f &&
                maxWidth.value / scale >= 245f && display.length <= 27
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Label(title, weight = FontWeight.Medium, size = 17, lines = titleLines, leading = 23)
                    if (display != null && !inline) {
                        Label(display, size = 15, muted = true)
                        if (defaultMark) Label(stringResource(R.string.choice_default), muted = true, size = 12)
                    }
                }
                if (display != null && inline) Column(Modifier.weight(.64f),
                    horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Label(display, size = 15, muted = true, align = TextAlign.End)
                    if (defaultMark) Label(stringResource(R.string.choice_default), muted = true, size = 12, align = TextAlign.End)
                }
                if (action != null && value.isNotEmpty()) {
                    val mark = symbol ?: if (open == true) "▴" else if (dropdown) "▾" else "›"
                    Label(mark, muted = true, size = 22,
                        mod = if (mark == "✓" || mark == "+") Modifier else Modifier.clearAndSetSemantics {})
                }
            }
        }
        if (note != null) Label(note, size = 15, muted = true, lines = noteLines, leading = 22,
            mod = Modifier.padding(top = 5.dp))
        // Reset and Undo remain an independent accessible action. Calling the
        // slot even at the default keeps the single-value undo state alive.
        if (details != null || trailing != null) Row(Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (details != null) Label(details, size = 12, muted = true, mod = Modifier.weight(1f))
            else Spacer(Modifier.weight(1f))
            trailing?.invoke()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String, note: String?, on: Boolean, enabled: Boolean, noteLines: Int,
    default: Boolean?, change: (Boolean) -> Unit
) {
    val available = enabled && LocalAvailable.current
    val state = default?.let {
        if (on == it) stringResource(R.string.choice_default) else
            stringResource(R.string.choice_factory, stringResource(if (it) R.string.choice_on else R.string.choice_off))
    }
    Column(Modifier.fillMaxWidth().then(if (enabled) Modifier else Modifier.alpha(.48f))
        .toggleable(on, enabled = available, role = Role.Switch, onValueChange = change)
        .heightIn(min = SettingsMetrics.SWITCH_ROW.dp).padding(horizontal = SettingsMetrics.INSET.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(title, size = 17, weight = FontWeight.Medium, leading = 23)
                if (note == null && state != null) Label(state, size = 12, muted = true)
            }
            if (note == null && default != null && available)
                ly.anoma.hex.own.ResetValue(title, on, default, change)
            Box(Modifier.size(SettingsMetrics.SWITCH_WIDTH.dp, SettingsMetrics.SWITCH_HEIGHT.dp)
                .background(colorResource(if (on) R.color.accent else R.color.modifier), CircleShape)
                .padding(SettingsMetrics.SWITCH_PADDING.dp), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
                Spacer(Modifier.size(SettingsMetrics.SWITCH_THUMB.dp).background(colorResource(if (on) R.color.accent_ink else R.color.key), CircleShape))
            }
        }
        if (note != null) {
            Label(note, size = 15, muted = true, lines = noteLines, leading = 22, mod = Modifier.padding(top = 7.dp))
            if (default != null && state != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(state, size = 12, muted = true, mod = Modifier.weight(1f))
                if (available) ly.anoma.hex.own.ResetValue(title, on, default, change)
            }
        }
    }
}

@Composable
internal fun SettingsChoiceRow(title: String, note: String?, selected: Boolean, factory: Boolean, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, enabled = LocalAvailable.current,
        role = Role.RadioButton, onClick = action).heightIn(min = 54.dp)
        .padding(horizontal = SettingsMetrics.INSET.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label(title, size = 17, weight = if (selected) FontWeight.SemiBold else FontWeight.Medium, leading = 23)
            if (factory && title != stringResource(R.string.choice_default))
                Label(stringResource(R.string.choice_default), muted = true, size = 12)
            if (note != null) Label(note, size = 15, muted = true, leading = 22)
        }
        if (selected) Image(painterResource(ly.anoma.hex.own.KeyLook(androidx.compose.ui.platform.LocalContext.current).phoneIcon(R.drawable.ic_check)), null, Modifier.size(21.dp),
            colorFilter = ColorFilter.tint(colorResource(R.color.accent)))
        else Spacer(Modifier.size(21.dp))
    }
}
