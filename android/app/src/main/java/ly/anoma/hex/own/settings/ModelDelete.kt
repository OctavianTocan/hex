package ly.anoma.hex.own

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ly.anoma.hex.LocalAvailable
import ly.anoma.hex.R

/** Keep deletion outside the selectable row, including its accessibility node. */
@Composable
internal fun InstalledModel(name: String, effect: Int, remove: () -> Unit, content: @Composable () -> Unit) {
    var asking by remember(name) { mutableStateOf(false) }
    val delete = stringResource(R.string.own_model_delete)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { content() }
        Box(Modifier.size(48.dp).clip(CircleShape)
            .clickable(enabled = LocalAvailable.current, role = Role.Button) { asking = true },
            contentAlignment = Alignment.Center) {
            Image(painterResource(ly.anoma.hex.own.KeyLook(androidx.compose.ui.platform.LocalContext.current).phoneIcon(R.drawable.ic_model_bin)), stringResource(R.string.guide_delete, name),
                Modifier.size(21.dp), colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
        }
    }
    if (asking) ConfirmDialog(delete, { asking = false },
        stringResource(R.string.confirm_named_action, delete, name) + "\n\n" + stringResource(effect)) {
        asking = false
        remove()
    }
}
