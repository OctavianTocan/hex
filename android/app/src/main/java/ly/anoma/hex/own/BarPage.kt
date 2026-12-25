package ly.anoma.hex.own

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.colorResource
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
import kotlin.math.roundToInt

private val ROW = 56.dp

/** Settings › Appearance › Top bar: which tools stand there and in which order. The others stay in the Hex menu. */
@Composable
internal fun BarPage() {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    var tools by remember { mutableStateOf(BarTool.arranged(context)) }
    var held by remember { mutableStateOf<BarTool?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val row = with(LocalDensity.current) { ROW.toPx() }
    fun save(next: List<Pair<BarTool, Boolean>>) { tools = next; BarTool.arrange(context, next) }
    fun moved(from: Int, to: Int) = tools.toMutableList().apply { add(to, removeAt(from)) }
    val up = stringResource(R.string.own_move_up)
    val down = stringResource(R.string.own_move_down)
    Card {
        Column {
            tools.forEachIndexed { at, (tool, on) ->
                key(tool) {
                    val lifted = tool == held
                    Row(Modifier.fillMaxWidth().height(ROW).zIndex(if (lifted) 1f else 0f)
                        .offset { IntOffset(0, if (lifted) pulled.roundToInt() else 0) }
                        .background(colorResource(if (lifted) R.color.pressed else R.color.sheet))
                        .semantics {
                            customActions = listOfNotNull(
                                if (at > 0) CustomAccessibilityAction(up) { save(moved(at, at - 1)); true } else null,
                                if (at < tools.lastIndex) CustomAccessibilityAction(down) { save(moved(at, at + 1)); true } else null)
                        }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp, ROW).pointerInput(tool) {
                            detectVerticalDragGestures(
                                onDragStart = { held = tool; pulled = 0f },
                                onDragEnd = { held = null; BarTool.arrange(context, tools) },
                                onDragCancel = { held = null; BarTool.arrange(context, tools) },
                            ) { change, by ->
                                change.consume()
                                pulled += by
                                // Past the middle of a neighbour, the two change places under the finger.
                                val from = tools.indexOfFirst { it.first == tool }
                                val to = (from + (pulled / row).roundToInt()).coerceIn(tools.indices)
                                if (to != from) { tools = moved(from, to); pulled -= (to - from) * row }
                            }
                        }, contentAlignment = Alignment.Center) {
                            Image(painterResource(R.drawable.ic_own_grip), null, Modifier.size(22.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.quiet)))
                        }
                        Image(painterResource(look.icon(tool.icon)), null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        Box(Modifier.weight(1f)) {
                            Toggle(stringResource(tool.title), null, on) { now ->
                                save(tools.map { if (it.first == tool) tool to now else it })
                            }
                        }
                    }
                }
            }
        }
    }
}
