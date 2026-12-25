package ly.anoma.hex.updates

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.ComponentActivity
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.updates.Updates.Check
import ly.anoma.hex.updates.Updates.Phase

/** Lies over every page of the app: the newer version that waits, or once what this version brought. */
@Composable
internal fun UpdateOver(activity: ComponentActivity) {
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos {} }
        Starts.worked(activity)
        activity.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(60_000); Updates.lookIfDue(activity.applicationContext) } }
    }
    val release = Updates.offer.collectAsState().value
    val brought = Updates.brought.collectAsState().value
    if (release != null) UpdatePage(release)
    else if (brought.isNotEmpty()) Page(stringResource(R.string.own_update_brought), null, brought, { Updates.seen(activity) }) {
        Wide(stringResource(R.string.own_update_go_on), true) { Updates.seen(activity) }
    }
}

/** A title and news over the whole screen, and what stands below them. */
@Composable
private fun Page(title: String, note: String?, news: List<News>, back: () -> Unit, foot: @Composable ColumnScope.() -> Unit) {
    Dialog(back, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).systemBarsPadding().padding(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.height(40.dp))
                Label(title, size = 30, weight = FontWeight.SemiBold, lines = 3)
                if (note != null) Label(note, muted = true)
                news.groupBy { day(it.code) }.forEach { (day, brought) ->
                    Spacer(Modifier.height(4.dp))
                    Label(day, weight = FontWeight.SemiBold)
                    brought.flatMap { it.notes }.forEach { Label(it, lines = 8) }
                }
            }
            Spacer(Modifier.height(12.dp))
            foot()
        }
    }
}

/** "Today", "Yesterday", then the date, of a minute since 1970. */
private fun day(minute: Long) = DateUtils.getRelativeTimeSpanString(minute * 60_000, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString()

@Composable
private fun Wide(text: String, enabled: Boolean, tap: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(colorResource(R.color.accent))
        .clickable(enabled, role = Role.Button, onClick = tap), Alignment.Center) {
        Label(text, inverted = true, weight = FontWeight.SemiBold)
    }
}

/** Fills the app while a newer version waits, like our other apps. Back leaves the app. */
@Composable
private fun UpdatePage(release: Release) {
    val c = LocalContext.current
    val phase = Updates.phase.collectAsState().value
    val percent = Updates.percent.collectAsState().value
    // Android checks a new version while it installs it. That can take long, or end without an answer.
    var slow by remember(phase) { mutableStateOf(false) }
    if (phase == Phase.Installing && !slow) LaunchedEffect(Unit) { delay(30_000); slow = true }
    val why = Updates.why.collectAsState().value
    Page(stringResource(R.string.own_update_title), "${release.name} · ${Formatter.formatShortFileSize(c, release.size)}",
        remember(release) { release.news(Updates.installed(c)) }, { activity(c)?.moveTaskToBack(true) }) {
        val note = when {
            phase == Phase.Asking -> stringResource(R.string.own_update_allow)
            phase == Phase.Offline -> stringResource(R.string.own_update_offline)
            phase == Phase.Failed -> stringResource(R.string.own_update_failed) + if (why.isEmpty()) "" else "\n$why"
            slow -> stringResource(R.string.own_update_slow)
            phase == Phase.Installing -> stringResource(R.string.own_update_closes)
            else -> null
        }
        if (note != null) { Label(note, muted = true, lines = 6); Spacer(Modifier.height(12.dp)) }
        Wide(when {
            phase == Phase.Loading -> stringResource(R.string.own_update_loading, percent)
            phase == Phase.Offline || phase == Phase.Failed || slow -> stringResource(R.string.own_update_again)
            phase == Phase.Installing -> stringResource(R.string.own_update_installing)
            else -> stringResource(R.string.own_update_do)
        }, enabled = slow || phase != Phase.Loading && phase != Phase.Installing) { slow = false; Updates.install(c) }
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
