package ly.anoma.hex.own

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import ly.anoma.hex.Card
import ly.anoma.hex.R
import ly.anoma.hex.Toggle

private val ROW = 56.dp

/** Settings › Keyboard › Top bar: which tools stand there and in which order. The others stay in the Hex menu. */
@Composable
internal fun BarPage(enabled: Boolean, revision: Int, editing: () -> Unit, arrange: () -> Unit) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    var shoulders by remember(revision) { mutableStateOf(look.shoulders) }
    val shouldersAvailable=remember(revision){PhoneControlAvailability.from(look).shoulders}
    Card {
        ly.anoma.hex.Available(shouldersAvailable, stringResource(R.string.phone_shoulders_locked)) {
            Toggle(stringResource(R.string.own_shoulders), stringResource(R.string.own_shoulders_detail),
                shoulders, default = true, noteLines = Int.MAX_VALUE) {
                shoulders = it; look.shoulders = it
            }
        }
        ly.anoma.hex.Rule()
        ly.anoma.hex.Entry(stringResource(R.string.own_editing_row), stringResource(R.string.settings_editing_row_note),
            value = stringResource(if(look.editing) R.string.choice_on else R.string.choice_off), action = editing)
    }
    Card { ly.anoma.hex.Entry(stringResource(R.string.settings_bar_tools), stringResource(R.string.settings_bar_tools_note), action = arrange) }
}

@Composable
internal fun BarToolsPage(enabled:Boolean,revision:Int) {
    val context=LocalContext.current
    // They can be arranged in the keyboard too, also while it stands over this page.
    var tools by remember(revision) { mutableStateOf(BarTool.arranged(context)) }
    val factory = BarTool.entries.map { it to it.standing }
    fun apply(list: List<Pair<BarTool, Boolean>>) {
        BarTool.arrange(context, list)
        tools = list
    }
    ly.anoma.hex.Needs(enabled,R.string.keyboard_tools) {
    SettingTitle(R.string.own_edit_order, tools, factory, ::apply)
    ToolOrder(tools, { it.icon }, { if (it == BarTool.Private) R.string.private_shortcut else it.title }, ::apply)
    }
}

@Composable
internal fun EditingPage(revision: Int) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    var enabled by remember { mutableStateOf(look.editing) }
    var repeat by remember { mutableStateOf(look.repeatArrows) }
    var height by remember { mutableStateOf(look.editHeight) }
    Card {
        Toggle(stringResource(R.string.own_editing_row), stringResource(R.string.own_editing_detail), enabled, default = false, noteLines = Int.MAX_VALUE) {
            enabled = it; look.editing = it
        }
        ly.anoma.hex.Needs(enabled,R.string.own_editing_row) {
            ly.anoma.hex.Rule()
            Toggle(stringResource(R.string.own_edit_repeat), stringResource(R.string.settings_edit_repeat_note), repeat, default = true) { repeat = it; look.repeatArrows = it }
            ly.anoma.hex.Rule()
            Percent(R.string.own_edit_height, height, 100..150, { height = it }) { look.editHeight = height }
        }
    }
    ly.anoma.hex.Needs(enabled,R.string.own_editing_row) {
    var order by remember(revision) { mutableStateOf(look.editOrder) }
    val tools = remember(order) { EditTool.order(look) }
    SettingTitle(R.string.own_edit_order, order, "") { order = it; look.editOrder = it }
    Row(Modifier.fillMaxWidth().height((44 * height / 100).dp).background(
        androidx.compose.ui.graphics.lerp(colorResource(R.color.keyboard), colorResource(R.color.ink), .075f),
        androidx.compose.foundation.shape.RoundedCornerShape(12.dp)), verticalAlignment = Alignment.CenterVertically) {
        tools.filter { it.second }.forEach { (tool, _) ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Image(painterResource(look.icon(tool.icon)), stringResource(tool.title), Modifier.size(20.dp),
                    colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
            }
        }
        if (tools.none { it.second }) ly.anoma.hex.Label(stringResource(R.string.own_no_tools))
    }
    ToolOrder(tools, { it.icon }, { it.title }) { list ->
        order = EditTool.saved(list)
        look.editOrder = order
    }
    }
}

@Composable
private fun <T : Any> ToolOrder(initial: List<Pair<T, Boolean>>, icon: (T) -> Int, title: (T) -> Int, arrange: (List<Pair<T, Boolean>>) -> Unit) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    val enabled = ly.anoma.hex.LocalAvailable.current
    // One state for good: a drag holds on to it.
    var tools by remember { mutableStateOf(initial) }
    LaunchedEffect(initial) { tools = initial }
    var held by remember { mutableStateOf<T?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val row = with(LocalDensity.current) { ROW.toPx() }
    val heights = remember { mutableMapOf<T, Float>() }
    fun save(next: List<Pair<T, Boolean>>) { tools = next; arrange(next) }
    fun moved(from: Int, to: Int) = tools.toMutableList().apply { add(to, removeAt(from)) }
    val up = stringResource(R.string.own_move_up)
    val down = stringResource(R.string.own_move_down)
    if (ly.anoma.hex.LocalSettingsSurface.current) ly.anoma.hex.Label(
        stringResource(R.string.settings_toolbar_order_help), size = 14, muted = true,
        mod = Modifier.padding(horizontal = 4.dp))
    Card {
        Column {
            tools.forEachIndexed { at, (tool, on) ->
                key(tool) {
                    val lifted = tool == held
                    Row(Modifier.fillMaxWidth().heightIn(min = ROW).onSizeChanged { heights[tool] = it.height.toFloat() }.zIndex(if (lifted) 1f else 0f)
                        .offset { IntOffset(0, if (lifted) pulled.roundToInt() else 0) }
                        .background(colorResource(if (lifted) R.color.pressed else R.color.sheet))
                        .semantics {
                            customActions = if (!enabled) emptyList() else listOfNotNull(
                                if (at > 0) CustomAccessibilityAction(up) { save(moved(at, at - 1)); true } else null,
                                if (at < tools.lastIndex) CustomAccessibilityAction(down) { save(moved(at, at + 1)); true } else null)
                        }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp, ROW).pointerInput(tool,enabled) {
                            if (!enabled) return@pointerInput
                            detectVerticalDragGestures(
                                onDragStart = { held = tool; pulled = 0f },
                                onDragEnd = { held = null; arrange(tools) },
                                onDragCancel = { held = null; arrange(tools) },
                            ) { change, by ->
                                change.consume()
                                pulled += by
                                // Past the middle of a neighbour, the two change places under the finger.
                                val from = tools.indexOfFirst { it.first == tool }
                                var to = from
                                while (to in tools.indices) {
                                    val step = if (pulled > 0) 1 else -1
                                    val next = tools.getOrNull(to + step)?.first ?: break
                                    val extent = heights[next] ?: row
                                    if (kotlin.math.abs(pulled) <= extent / 2) break
                                    pulled -= step * extent
                                    to += step
                                    if (pulled * step <= 0f) break
                                }
                                if (to != from) tools = moved(from, to)
                            }
                        }, contentAlignment = Alignment.Center) {
                            Image(painterResource(look.phoneIcon(R.drawable.ic_own_grip)), null, Modifier.size(22.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.quiet)))
                        }
                        Image(painterResource(look.icon(icon(tool))), null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        Box(Modifier.weight(1f)) {
                            val standard = when (tool) {
                                is EditTool -> tool.standing
                                is BarTool -> tool.standing
                                else -> false
                            }
                            Toggle(stringResource(title(tool)), if (ly.anoma.hex.LocalSettingsSurface.current) null else stringResource(R.string.settings_toolbar_include), on, default = standard) { now ->
                                save(tools.map { if (it.first == tool) tool to now else it })
                            }
                        }
                    }
                }
            }
        }
    }
}
