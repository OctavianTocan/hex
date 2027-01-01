package ly.anoma.hex.updates

import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.inter
import ly.anoma.hex.own.NoteKind
import ly.anoma.hex.updates.Updates.Check
import ly.anoma.hex.updates.Updates.Phase

/** Offers the new version without blocking Settings after a person skips that exact release. */
@Composable
internal fun UpdateOver(activity: ComponentActivity) {
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos {} }
        Starts.worked(activity)
        activity.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(60_000); Updates.lookIfDue(activity.applicationContext) } }
    }
    val release = Updates.offer.collectAsState().value
    val brought = Updates.brought.collectAsState().value
    val choice = Updates.choice.collectAsState().value
    if (release != null && choice.show(release.key)) UpdatePage(release) { Updates.skip(activity, release) }
    else if (release != null) Unit
    else if (brought.isNotEmpty()) Page(stringResource(R.string.own_update_brought), null, brought, stringResource(R.string.own_update_go_on), 1f,
        { Updates.seen(activity) }, Updates.earlier.collectAsState().value) { Updates.seen(activity) }
}

/** What is shown over the whole screen: Hex's sign, a title, the news, and one button, as in our other apps. [says] stands
 * over the button; while [act] is null the button is the wave that shows how far the phone [got]. A second action can leave it. */
@Composable
private fun Page(title: String, says: String?, news: List<News>, act: String?, got: Float, back: () -> Unit,
                 earlier: List<News> = emptyList(), leave: String? = null, alternative:String?=null, alternativeTap:()->Unit={}, tap: () -> Unit) {
    val page = colorResource(R.color.page); val accent = colorResource(R.color.accent)
    val ink = Ink(accent.toArgb(), colorResource(R.color.accent_ink).toArgb(), blend(accent.toArgb(), page.toArgb(), 0.22f),
        blend(page.toArgb(), accent.toArgb(), 0.2f))
    val glow = Color(blend(page.toArgb(), accent.toArgb(), 0.12f))
    val now by rememberUpdatedState(tap)
    // A line of the news: its dot stands in the middle of the first one, whatever the font size.
    val line = with(LocalDensity.current) { 21.sp.toDp() }
    Dialog(back, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(page, glow))).safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth().fadesOut().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 528.dp).fillMaxWidth().padding(24.dp, 56.dp, 24.dp, 40.dp)) {
                    AndroidView(::Mark, Modifier.size(104.dp)) { it.colour(ink) }
                    Spacer(Modifier.height(28.dp))
                    Label(title, size = 45, weight = FontWeight.SemiBold, lines = 4, mod = Modifier.semantics { heading() })
                    Spacer(Modifier.height(28.dp))
                    // Every version by itself: several of one day once ran together under "Today", as if there were only one.
                    @Composable fun versions(some: List<News>) = some.filter { it.notes.isNotEmpty() }.forEachIndexed { at, one ->
                        if (at != 0) Spacer(Modifier.height(28.dp))
                        Label(day(one.code), weight = FontWeight.Bold, lines = 2, mod = Modifier.semantics { heading() })
                        if (one.name.isNotEmpty()) Label(one.name, size = 13, muted = true)
                        for ((kind, notes) in NoteKind.sorted(one.notes)) {
                            if (kind != NoteKind.Plain) Label(stringResource(kind.title), size = 14, weight = FontWeight.Medium, mod = Modifier.padding(top = 14.dp))
                            for (note in notes) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.height(line), Alignment.Center) { Box(Modifier.size(6.dp).background(accent, CircleShape)) }
                                Label(note, lines = Int.MAX_VALUE, mod = Modifier.weight(1f))
                            }
                        }
                    }
                    versions(news)
                    if (earlier.isNotEmpty()) {
                        Spacer(Modifier.height(44.dp))
                        Label(stringResource(R.string.notes_earlier), size = 24, weight = FontWeight.SemiBold, mod = Modifier.semantics { heading() })
                        Spacer(Modifier.height(18.dp))
                        versions(earlier)
                    }
                }
            }
            Column(Modifier.widthIn(max = 528.dp).fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                if (says != null) BasicText(says, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    TextStyle(colorResource(R.color.quiet), 16.sp, lineHeight = 24.sp, fontFamily = inter, textAlign = TextAlign.Center))
                AndroidView({ c -> WaveButton(c).apply { setOnClickListener { now() } } }, Modifier.fillMaxWidth().height(56.dp)) { it.show(act, got, ink) }
                if(alternative!=null)Action(alternative,alternativeTap)
                if (leave != null) Action(leave, back)
            }
        }
    }
}

/** What scrolls fades away over the button. */
private fun Modifier.fadesOut() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val edge = 32.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - edge, size.height),
        Offset(0f, size.height - edge), Size(size.width, edge), blendMode = BlendMode.DstIn)
}

/** "Today", "Yesterday", then the date, of a minute since 1970, and its time: there can be several in a day. */
@Composable private fun day(minute: Long) = DateUtils.getRelativeTimeSpanString(minute * 60_000, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString() +
    " · " + DateUtils.formatDateTime(LocalContext.current, minute * 60_000, DateUtils.FORMAT_SHOW_TIME)

/** Fills the app until the person installs or leaves the offer; leaving an already-started install does not cancel it. */
@Composable
private fun UpdatePage(release: Release, away: () -> Unit) {
    val c = LocalContext.current
    val phase = Updates.phase.collectAsState().value
    val percent = Updates.percent.collectAsState().value
    // Android checks a new version while it installs it. That can take long, or end without an answer.
    var slow by remember(phase) { mutableStateOf(false) }
    if (phase == Phase.Installing && !slow) LaunchedEffect(Unit) { delay(30_000); slow = true }
    val why = Updates.why.collectAsState().value
    val compact by Updates.compactOffer.collectAsState()
    val migration=compact?.takeIf{it.key==release.key}
    val component by FeatureDelivery.state.collectAsState()
    val migrating=migration!=null&&FeatureDelivery.active(c)
    val says = when {
        migrating&&component.phase==FeatureDelivery.Phase.Preserving->stringResource(R.string.feature_migration_preserving,component.percent)
        migrating&&component.phase==FeatureDelivery.Phase.Checking->stringResource(R.string.feature_checking)
        migrating&&component.phase==FeatureDelivery.Phase.Confirm->stringResource(R.string.feature_installing)
        phase == Phase.Asking -> stringResource(R.string.own_update_allow)
        phase == Phase.Loading -> stringResource(R.string.own_update_downloading)
        phase == Phase.Offline -> stringResource(R.string.own_update_offline)
        phase == Phase.Failed && Updates.full -> why
        phase == Phase.Failed -> stringResource(R.string.own_update_failed) + if (why.isEmpty()) "" else "\n$why"
        slow -> stringResource(R.string.own_update_slow)
        phase == Phase.Installing -> stringResource(R.string.own_update_closes)
        else -> null
    }
    val act = when {
        migrating&&component.phase==FeatureDelivery.Phase.Confirm->stringResource(R.string.feature_confirm)
        migrating->null
        phase == Phase.Offline || phase == Phase.Failed || slow -> stringResource(R.string.own_update_again)
        phase == Phase.Asking -> stringResource(R.string.own_update_let)
        phase == Phase.Ready -> stringResource(R.string.own_update_do)
        else -> null
    }
    Page(stringResource(R.string.own_update_title), says, remember(release) { runCatching { release.news(Updates.installed(c)) }.getOrDefault(emptyList()) }, act,
        if(migrating&&component.phase==FeatureDelivery.Phase.Preserving)component.percent/100f else if (phase == Phase.Loading) percent / 100f else 1f, away,
        leave = stringResource(if (migrating||phase == Phase.Loading || phase == Phase.Installing) R.string.own_update_go_on else R.string.own_update_later),
        alternative=when{migrating->stringResource(R.string.home_cancel);migration!=null&&Updates.componentActionAllowed(c)->stringResource(R.string.feature_migration_action);
            ly.anoma.hex.own.NativeFeatures.starter&&Updates.componentActionAllowed(c)&&!FeatureDelivery.active(c)->stringResource(R.string.feature_full_fallback);else->null},
        alternativeTap={if(migrating)FeatureDelivery.cancel(c)else if(migration!=null)requestCompactMigration(c,migration)else Updates.installFullFallback(c)}) {
        if(migrating){if(component.phase==FeatureDelivery.Phase.Confirm)FeatureDelivery.continueConfirmation(c)}
        else{slow = false; Updates.install(c)}
    }
}


@Composable
internal fun UpdateSettings() {
    val c = LocalContext.current
    val check = Updates.check.collectAsState().value
    val offer = Updates.offer.collectAsState().value
    var auto by remember { mutableStateOf(Updates.automatic(c)) }
    val name = remember { c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty() }
    val prefs = remember { c.getSharedPreferences("own-updates", 0) }
    var corner by remember { mutableStateOf(prefs.getInt("corner", 0)) }
    Card {
        Entry(stringResource(R.string.update_corner), stringResource(R.string.update_corner_note))
        listOf(R.string.dot_right, R.string.dot_left, R.string.dot_none).forEachIndexed { index, name ->
            Rule()
            ly.anoma.hex.ChoiceRow(stringResource(name), selected = corner == index, factory = index == 0, action = {
                corner = index
                prefs.edit().putInt("corner", index).apply()
            })
        }
    }
    Card {
        Toggle(stringResource(R.string.own_update_auto), stringResource(R.string.own_update_auto_note), auto, default = true) { auto = it; Updates.setAutomatic(c, it) }
        Rule()
        Entry(stringResource(R.string.own_update_check), stringResource(R.string.own_update_version, name), when (check) {
            Check.None -> if (offer == null) "" else stringResource(R.string.own_update_available)
            Check.Running -> stringResource(R.string.own_update_checking)
            Check.Current -> stringResource(R.string.own_update_current)
            Check.Available -> stringResource(R.string.own_update_available)
            Check.Unknown -> stringResource(R.string.own_update_unknown)
        }, { Updates.look(c, manual = true) })
        if(ly.anoma.hex.own.NativeFeatures.starter&&offer!=null&&Updates.componentActionAllowed(c)&&!FeatureDelivery.active(c)){
            Rule();Action(stringResource(R.string.feature_full_fallback)){Updates.installFullFallback(c)}
        }
    }
    CompactMigrationCard()
}
