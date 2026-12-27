package ly.anoma.hex.own

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ly.anoma.hex.*
import ly.anoma.hex.R

@Composable
internal fun ConfirmAction(name: String, target: String? = null, onConfirm: () -> Unit) {
    var asking by remember(name, target) { mutableStateOf(false) }
    Action(name) { asking = true }
    if (asking) {
        val detail = target?.let { stringResource(R.string.confirm_named_action, name, it) }
        ConfirmDialog(name, { asking = false }, detail) { asking = false; onConfirm() }
    }
}

@Composable
internal fun ConfirmDialog(name: String, cancel: () -> Unit, detail: String? = null, confirm: () -> Unit) {
    Dialog(onDismissRequest = cancel) {
        Card {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Label(detail ?: stringResource(R.string.confirm_delete, name), size = 18, weight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Entry(name, value = "", action = confirm)
                Rule()
                Entry(stringResource(R.string.home_cancel), value = "", action = cancel)
            }
        }
    }
}
