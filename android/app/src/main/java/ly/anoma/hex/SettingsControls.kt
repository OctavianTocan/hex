package ly.anoma.hex

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun Label(text: String, size: Int = 16, weight: FontWeight = FontWeight.Normal,
                              muted: Boolean = false, inverted: Boolean = false, lines: Int = Int.MAX_VALUE, mod: Modifier = Modifier, align: TextAlign = TextAlign.Start, leading: Int = size + 5) {
    BasicText(text, mod.revealMatch(text), style = TextStyle(fontFamily = inter, fontWeight = weight, fontSize = size.sp,
        lineHeight = leading.sp, textAlign = align, color = colorResource(if (inverted) R.color.accent_ink else if (muted) R.color.quiet else R.color.ink)),
        maxLines = lines, overflow = TextOverflow.Ellipsis)
}
@Composable internal fun Action(text: String, onClick: () -> Unit) {
    Box(Modifier.clickable(enabled = LocalAvailable.current, role = Role.Button, onClick = onClick).sizeIn(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) { Label(text, weight = FontWeight.Medium, size = 15) }
}
@Composable internal fun Card(mod: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(mod.fillMaxWidth().clip(RoundedCornerShape(if (LocalSettingsSurface.current) SettingsMetrics.CARD_RADIUS.dp else 14.dp)).background(colorResource(R.color.sheet)), content = content)
}
@Composable internal fun Rule() {
    Spacer(Modifier.fillMaxWidth().padding(start = SettingsMetrics.INSET.dp, end = if (LocalSettingsSurface.current) SettingsMetrics.INSET.dp else 0.dp).height(1.dp).background(colorResource(R.color.rule)))
}
@Composable private fun RowScope.RowTitle(title: String, note: String?, noteLines: Int = Int.MAX_VALUE, titleLines: Int = Int.MAX_VALUE) {
    Column(Modifier.weight(1f)) {
        Label(title, weight = FontWeight.Medium, lines = titleLines)
        if (note != null) Label(note, size = 13, muted = true, lines = noteLines)
    }
}
@Composable internal fun Entry(title: String, note: String? = null, value: String = "›", action: (() -> Unit)? = null,
                               titleLines: Int = Int.MAX_VALUE, noteLines: Int = Int.MAX_VALUE,
                               defaultLabel: String? = null, dropdown: Boolean = false, expanded: Boolean? = null,
                               trailing: (@Composable () -> Unit)? = null) {
    if (LocalSettingsSurface.current) {
        SettingsValueRow(title, note, value, action, titleLines, noteLines, defaultLabel, dropdown, expanded, trailing); return
    }
    val click = if (action != null) Modifier.clickable(enabled = LocalAvailable.current, role = Role.Button, onClick = action) else Modifier
    val open = expanded ?: when (value) { "⌃" -> true; "⌄" -> false; else -> null }
    val disclosure = open?.let { stringResource(if (it) R.string.fold_open else R.string.fold_closed) }
    Row(Modifier.fillMaxWidth().then(click).semantics { if (disclosure != null) stateDescription = disclosure }
        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Existing callers include fold indicators, standalone actions and legacy
        // values with a trailing chevron. Render exactly one disclosure per row.
        val symbol = when (value) {
            "⌃", "⌄", "↗", "+", "✓", "›", "" -> value
            else -> null
        }
        val display = value.removeSuffix("  ›").trimEnd()
        if (action != null && symbol == null && display.isNotBlank()) {
            Column(Modifier.weight(1f)) {
                Label(title, weight = FontWeight.Medium, lines = titleLines)
                val mark = display == defaultLabel && display != stringResource(R.string.choice_default)
                Label(if (mark) stringResource(R.string.choice_usual, display) else display,
                    weight = FontWeight.Medium, size = 15,
                    mod = if (mark) Modifier.revealMatch(display) else Modifier)
                if (defaultLabel != null && display != defaultLabel)
                    Label(stringResource(R.string.choice_factory, defaultLabel), muted = true, size = 13)
                if (note != null) Label(note, size = 13, muted = true, lines = noteLines)
            }
        } else {
            RowTitle(title, note, noteLines, titleLines)
        }
        if (action != null && value.isNotEmpty()) Label(symbol ?: if (open == true) "▴" else if (dropdown) "▾" else "›",
            muted = true, size = 22, mod = if (symbol == "✓" || symbol == "+") Modifier else Modifier.clearAndSetSemantics {})
    }
}

@Composable internal fun ChoiceRow(title: String, note: String? = null, selected: Boolean,
                                  factory: Boolean = false, action: () -> Unit) {
    if (LocalSettingsSurface.current) { SettingsChoiceRow(title, note, selected, factory, action); return }
    Row(Modifier.fillMaxWidth().selectable(selected, enabled = LocalAvailable.current,
        role = Role.RadioButton, onClick = action).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Label(title, weight = FontWeight.Medium)
            if (factory && title != stringResource(R.string.choice_default)) Label(stringResource(R.string.choice_default), size = 13, muted = true)
            if (note != null) Label(note, size = 13, muted = true)
        }
        val color = colorResource(if (selected) R.color.accent else R.color.quiet)
        Box(Modifier.size(20.dp).border(2.dp, color, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            if (selected) Spacer(Modifier.size(10.dp).background(color, RoundedCornerShape(50)))
        }
    }
}
@Composable internal fun Toggle(title: String, note: String?, on: Boolean, enabled: Boolean = true, noteLines: Int = Int.MAX_VALUE,
                                default: Boolean? = false, change: (Boolean) -> Unit) {
    if (LocalSettingsSurface.current) { SettingsSwitchRow(title, note, on, enabled, noteLines, default, change); return }
    val available = enabled && LocalAvailable.current
    Row(Modifier.fillMaxWidth().then(if (enabled) Modifier else Modifier.alpha(.48f)).toggleable(on, enabled = available, role = Role.Switch, onValueChange = change)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Label(title, weight = FontWeight.Medium)
            if (note != null) Label(note, size = 13, muted = true, lines = noteLines)
            if (default != null) {
                val current = stringResource(if (on) R.string.choice_on else R.string.choice_off)
                val status = if (on == default) stringResource(R.string.choice_usual, current)
                    else stringResource(R.string.choice_changed, current, stringResource(if (default) R.string.choice_on else R.string.choice_off))
                Label(status, size = 13, muted = true)
            }
        }
        if (default != null && available) ly.anoma.hex.own.ResetValue(title, on, default, change)
        Box(Modifier.size(38.dp, 23.dp).background(colorResource(if (on) R.color.accent else R.color.modifier), RoundedCornerShape(50))
            .padding(3.dp), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Spacer(Modifier.size(17.dp).background(colorResource(if (on) R.color.accent_ink else R.color.key), RoundedCornerShape(50)))
        }
    }
}
