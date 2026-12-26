package ly.anoma.hex.own

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import ly.anoma.hex.Label
import ly.anoma.hex.R

/** A short tap only explains the gesture. TalkBack can activate twice instead. */
@Composable
internal fun HoldAction(name: String, onConfirm: () -> Unit) {
    var progress by remember(name) { mutableFloatStateOf(0f) }
    var hint by remember(name) { mutableStateOf(false) }
    var armed by remember(name) { mutableStateOf(false) }
    val confirm by rememberUpdatedState(onConfirm)
    LaunchedEffect(hint, armed) { if (hint || armed) { delay(4000); hint = false; armed = false } }
    val label = stringResource(if (armed) R.string.confirm_delete else R.string.hold_confirm, name)
    val color = colorResource(R.color.accent)
    Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp).semantics(mergeDescendants = true) {
        role = Role.Button
        onClick(label) { if (armed) { armed = false; confirm() } else armed = true; true }
    }.pointerInput(name) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val began = android.os.SystemClock.uptimeMillis()
            var complete = false
            try {
                while (true) {
                    val event = withTimeoutOrNull(24L) { awaitPointerEvent() }
                    if (event != null) {
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed || change.position.x !in 0f..size.width.toFloat() ||
                            change.position.y !in 0f..size.height.toFloat()) break
                        if (!change.pressed) { change.consume(); hint = true; break }
                    }
                    progress = ((android.os.SystemClock.uptimeMillis() - began) / 1300f).coerceIn(0f, 1f)
                    if (progress >= 1f) { complete = true; break }
                }
            } finally { progress = 0f }
            if (complete) { armed = false; hint = false; confirm() }
        }
    }, contentAlignment = Alignment.CenterStart) {
        if (progress > 0) Box(Modifier.matchParentSize()) {
            Spacer(Modifier.fillMaxHeight().fillMaxWidth(progress).background(color.copy(alpha = .2f), RoundedCornerShape(10.dp)))
        }
        Label(if (hint && !armed) stringResource(R.string.hold_action) else label, size = 14, lines = Int.MAX_VALUE,
            mod = Modifier.padding(vertical = 12.dp, horizontal = 5.dp))
    }
}
