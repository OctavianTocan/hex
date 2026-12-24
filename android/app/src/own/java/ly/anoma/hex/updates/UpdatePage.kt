package ly.anoma.hex.updates

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.updates.Updates.Check
import ly.anoma.hex.updates.Updates.Phase

/** Fills the app while a newer version waits, like our other apps. Back leaves the app. */
@Composable
internal fun UpdatePage() {
    val c = LocalContext.current
    val release = Updates.offer.collectAsState().value ?: return
    val phase = Updates.phase.collectAsState().value
    val percent = Updates.percent.collectAsState().value
    Dialog({ activity(c)?.moveTaskToBack(true) }, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).systemBarsPadding().padding(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.height(40.dp))
                Label(stringResource(R.string.own_update_title), size = 30, weight = FontWeight.SemiBold, lines = 3)
                Label("${release.name} · ${Formatter.formatShortFileSize(c, release.size)}", muted = true)
                Spacer(Modifier.height(4.dp))
                release.news(remember { Updates.installed(c) }).forEach { Label(it, lines = 8) }
            }
            val note = when (phase) {
                Phase.Asking -> R.string.own_update_allow
                Phase.Offline -> R.string.own_update_offline
                Phase.Failed -> R.string.own_update_failed
                else -> null
            }
            if (note != null) { Label(stringResource(note), muted = true, lines = 4); Spacer(Modifier.height(12.dp)) }
            val busy = phase == Phase.Loading || phase == Phase.Installing
            Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(colorResource(R.color.ink))
                .clickable(!busy, role = Role.Button) { Updates.install(c) }, Alignment.Center) {
                Label(when (phase) {
                    Phase.Loading -> stringResource(R.string.own_update_loading, percent)
                    Phase.Installing -> stringResource(R.string.own_update_installing)
                    Phase.Offline, Phase.Failed -> stringResource(R.string.own_update_again)
                    else -> stringResource(R.string.own_update_do)
                }, inverted = true, weight = FontWeight.SemiBold)
            }
        }
    }
}

private tailrec fun activity(c: Context): Activity? = when (c) { is Activity -> c; is ContextWrapper -> activity(c.baseContext); else -> null }

@Composable
internal fun UpdateSettings() {
    val c = LocalContext.current
    val check = Updates.check.collectAsState().value
    var auto by remember { mutableStateOf(Updates.automatic(c)) }
    val name = remember { c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty() }
    Card {
        Toggle(stringResource(R.string.own_update_auto), stringResource(R.string.own_update_auto_note), auto) { auto = it; Updates.setAutomatic(c, it) }
        Rule()
        Entry(stringResource(R.string.own_update_check), stringResource(R.string.own_update_version, name), when (check) {
            Check.None -> ""
            Check.Running -> stringResource(R.string.own_update_checking)
            Check.Current -> stringResource(R.string.own_update_current)
            Check.Unknown -> stringResource(R.string.own_update_unknown)
        }, { Updates.look(c) })
    }
}
