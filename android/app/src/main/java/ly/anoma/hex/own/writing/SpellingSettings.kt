package ly.anoma.hex.own

import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Fold
import ly.anoma.hex.Needs
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle

/** Everything the spelling check does, each part with a switch of its own. */
@Composable
internal fun SpellingSettings(on: Boolean, turn: (Boolean) -> Unit) {
    val context = LocalContext.current
    val work = rememberCoroutineScope()
    var mixups by remember { mutableStateOf(Spelling.mixups(context)) }
    var offered by remember { mutableStateOf(SpellService.offered(context)) }
    var ask by remember { mutableStateOf(SystemSpelling.on(context)) }
    var chosen by remember { mutableStateOf(SpellService.chosen(context)) }
    var alternateChecker by remember { mutableStateOf(SystemSpelling.name(context)) }
    fun refreshChecker(){SystemSpelling.refresh(context);chosen=SpellService.chosen(context);alternateChecker=SystemSpelling.name(context)}
    // The choice is made in Android's settings: look again on the way back.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refreshChecker() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    var version by remember { mutableIntStateOf(0) }
    var fixes by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    LaunchedEffect(version) { fixes = withContext(Dispatchers.IO) { Crashes.guard("fixes", emptyList()) { Habits.always(context) } } }
    Card {
        Toggle(stringResource(R.string.spelling_on), stringResource(R.string.spelling_on_note), on, default = true, change = turn)
        Rule()
        Needs(on, R.string.spelling_on) {
            Toggle(stringResource(R.string.spelling_mixups), stringResource(R.string.spelling_mixups_note), mixups) {
                mixups = it; Spelling.mixups(context, it)
            }
        }
    }
    Card {
        Toggle(stringResource(R.string.spelling_everywhere), stringResource(R.string.spelling_everywhere_note), offered) {
            offered = it; SpellService.offer(context, it);refreshChecker()
        }
        if (offered) {
            Rule()
            Entry(stringResource(if (chosen) R.string.spelling_chosen else R.string.spelling_choose_android),
                stringResource(R.string.spelling_choose_android_note), action = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
        }
        Rule()
        ly.anoma.hex.Available(alternateChecker!=null,stringResource(if(chosen)R.string.spelling_ask_self else R.string.spelling_ask_unavailable)) {
            Toggle(stringResource(R.string.spelling_ask), stringResource(R.string.spelling_ask_note), ask) {
                ask = it; SystemSpelling.turn(context, it)
            }
        }
    }
    Fold(R.string.spelling_automatic, stringResource(if (fixes.isEmpty()) R.string.spelling_automatic_none else R.string.spelling_automatic_some)) {
        Card {
            if (fixes.isEmpty()) Entry(stringResource(R.string.spelling_automatic_note))
            for ((i, fix) in fixes.withIndex()) {
                if (i > 0) Rule()
                Entry(fix.first + " → " + fix.second, stringResource(R.string.spelling_automatic_remove), action = {
                    work.launch {
                        withContext(Dispatchers.IO) { Crashes.guard("fixes", Unit) { Habits.dropAlways(context, fix.first, fix.second) } }
                        version++
                    }
                })
            }
        }
    }
}
