package ly.anoma.hex.own

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.ModelStore.State
import ly.anoma.hex.speech.SpeechPreferences

/** Show the same route in both model screens, including the low-memory fallback in decodeOwn. */
internal data class SpeechRoute(val active: String, val reason: String?)

@Composable
internal fun speechRoute(preferences: SpeechPreferences): SpeechRoute {
    val context = LocalContext.current
    val options = remember(preferences, preferences.spoken, preferences.candidates, preferences.fastEnglish, preferences.translation) {
        preferences.options(null)
    }
    val standard by ModelStore.small.state.collectAsState()
    val fast by ModelStore.english.state.collectAsState()
    val selected = Models.chosen(context)
    val picked = Models.all(context).firstOrNull { it.id == selected }
    val installed = picked?.store?.state?.collectAsState()?.value == State.Ready
    val compatible = if (installed) Models.of(context, options) else null
    val limited = compatible != null && !OwnSpeech.holds(compatible) && !OwnSpeech.fits(context, compatible)
    if (compatible != null && !limited) return SpeechRoute(compatible.name, null)
    val english = ly.anoma.hex.speech.engineFor(options) == ly.anoma.hex.speech.Engine.English
    val active = stringResource(when {
        !limited && english && fast == State.Ready -> R.string.model_fast
        standard == State.Ready -> R.string.model_whisper
        else -> R.string.model_bundled
    })
    val reason = when {
        picked == null -> null
        !installed -> stringResource(R.string.model_not_installed, picked.name)
        limited -> stringResource(R.string.model_voice_memory, picked.name)
        else -> stringResource(R.string.model_wrong_language, picked.name)
    }
    return SpeechRoute(active, reason)
}

/** Settings › Dictation model, in the Mac app's order for the language you dictate in: its advice, the other models that
 * write it, then those that don't. Download explicitly, then select an installed model. */
@Composable
internal fun ModelPage() {
    val context = LocalContext.current
    val chosen = Models.chosen(context)
    val all = Models.all(context)
    val refresh = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val speech = remember(refresh.intValue) { SpeechPreferences(context) }
    val options = remember(speech.language, speech.candidates, speech.translation) { speech.options(null) }
    val among = options.languages
    val language = among.singleOrNull()
    val route = speechRoute(speech)
    val selected = all.firstOrNull { it.id == chosen }
    Card {
        ly.anoma.hex.Entry(stringResource(R.string.voice_now, among.joinToString { it.label }),
            listOfNotNull(selected?.let { stringResource(R.string.selected_model, it.name) },
                stringResource(R.string.using_model, route.active), route.reason).joinToString("\n"), noteLines = Int.MAX_VALUE)
        if (selected != null && !selected.writes(options)) {
            val language = (among + DictationLanguage.entries).firstOrNull(selected::writes)
            if (language != null) {
                val text = stringResource(if (options.translate) R.string.voice_use_original else R.string.voice_switch, language.label)
                Action(text) {
                    speech.language = language
                    if (options.translate) speech.translation = false
                    refresh.intValue++
                }
            }
        }
    }
    val advice = remember(options) { Models.advice(context, language).filter { it.first.writes(options) } }
    LaunchedEffect(Unit) { all.forEach { it.store.refresh(context) } }
    Card(Modifier.selectableGroup()) {
        Line(stringResource(R.string.models_auto), stringResource(R.string.own_model_hex), chosen == "") { Models.choose(context, "") }
    }
    val rest = all - advice.map { it.first }.toSet()
    val (writes, others) = rest.partition { model -> model.writes(options) }
    val name = among.joinToString { it.label }
    Group(stringResource(R.string.own_model_advised, name), advice, chosen, route)
    Label(stringResource(R.string.own_model_advice), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    Group(stringResource(R.string.own_model_also, name), writes.map { it to null }, chosen, route)
    Group(stringResource(R.string.own_model_not, name), others.map { it to null }, chosen, route)
}

@Composable
private fun Group(title: String, models: List<Pair<Model, Badge?>>, chosen: String, route: SpeechRoute) {
    if (models.isEmpty()) return
    Label(title, size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 16.dp, top = 8.dp))
    Card(Modifier.selectableGroup()) {
        models.forEachIndexed { i, (model, badge) ->
            if (i != 0) Rule()
            key(model.id) { Choice(model, badge, model.id == chosen, route) }
        }
    }
}

@Composable
private fun Choice(model: Model, badge: Badge?, on: Boolean, route: SpeechRoute) {
    val context = LocalContext.current
    val state by model.store.state.collectAsState()
    val size = size(model.bytes)
    val note = when (val now = state) {
        is State.Loading -> stringResource(R.string.own_model_loading, now.percent, size)
        State.WaitingForWifi -> stringResource(R.string.own_model_wifi, size)
        is State.Retry -> stringResource(when (now.problem) {
            ModelStore.Problem.Connection -> R.string.own_model_offline
            ModelStore.Problem.Space -> R.string.own_model_space
            ModelStore.Problem.Server -> R.string.own_model_stopped
        }, size)
        else -> listOfNotNull(if (now == State.Ready) stringResource(R.string.own_writing_ready) else null, badge?.let { stringResource(it.title) }, languages(model), size).joinToString(" · ")
    }
    Column {
        val info = listOfNotNull(note, memory(context, model, on)).joinToString("\n")
        if (state == State.Ready) {
            val status = if (on) {
                if (route.reason == null) stringResource(R.string.model_voice_ready)
                else stringResource(R.string.model_fallback, route.active) + "\n" + route.reason
            } else stringResource(R.string.model_selectable)
            Line(model.name, info + "\n" + status, on) { Models.choose(context, model.id) }
        } else Line(model.name, info + "\n" + stringResource(if (on) R.string.voice_chosen_pending else R.string.voice_select_first), on) {
            Models.choose(context, model.id)
        }
        if (state is State.Loading) ProgressMeter((state as State.Loading).received, model.bytes)
        when (state) {
            State.Ready -> HoldAction(stringResource(R.string.own_model_delete)) { remove(context, model, on) }
            is State.Loading -> Extra(R.string.own_model_stop) { remove(context, model, on) }
            State.WaitingForWifi -> {
                Extra(R.string.own_model_mobile) { model.store.useMobileData(context) }
                Extra(R.string.own_model_stop) { remove(context, model, on) }
            }
            is State.Retry -> {
                Extra(R.string.own_model_again) { model.store.download(context) }
                HoldAction(stringResource(R.string.discard_model_download)) { model.store.discardPartial(context) }
            }
            State.Available -> Action(stringResource(R.string.models_download, size)) { model.store.download(context) }
        }
    }
}

/** As the Mac app writes it: 640 MB, 2.4 GB. */
@Composable
private fun size(bytes: Long): String =
    if (bytes < 1_000_000_000) stringResource(R.string.own_model_mb, (bytes / 1_000_000).toInt())
    else stringResource(R.string.own_model_gb, bytes / 1_000_000_000f)

/** Said before someone downloads 2 GB for nothing: the phone can never hold it, or can't right now. */
@Composable
private fun memory(context: Context, model: Model, on: Boolean): String? {
    val needs = OwnSpeech.needs(model)
    return when {
        needs > OwnSpeech.whole(context) * 6 / 10 -> stringResource(R.string.own_model_large, size(needs), size(OwnSpeech.whole(context)))
        on && !OwnSpeech.holds(model) && !OwnSpeech.fits(context, model) -> stringResource(R.string.own_model_full, size(needs), size(OwnSpeech.free(context)))
        else -> null
    }
}

private fun remove(context: Context, model: Model, on: Boolean) {
    if (on) Models.choose(context, "")
    model.store.delete(context)
}

@Composable
private fun Extra(text: Int, act: () -> Unit) = Row(Modifier.padding(start = 36.dp, bottom = 4.dp)) { Action(stringResource(text), act) }

/** The one language by name, else how many of the languages Hex offers. */
@Composable
private fun languages(model: Model): String {
    if (model.languages.size == 1 && "*" !in model.languages) {
        val here = Locale.getDefault()
        return Locale.forLanguageTag(model.languages[0]).getDisplayLanguage(here).replaceFirstChar { it.titlecase(here) }
    }
    val count = if ("*" in model.languages) DictationLanguage.entries.size else DictationLanguage.entries.count { it.code in model.languages }
    return pluralStringResource(R.plurals.own_model_languages, count, count)
}

@Composable
private fun Line(name: String, note: String, on: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = choose).heightIn(min = 60.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        val ring = colorResource(if (on) R.color.accent else R.color.quiet)
        Canvas(Modifier.size(20.dp)) {
            drawCircle(ring, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            if (on) drawCircle(ring, radius = 5.dp.toPx())
        }
        Column(Modifier.weight(1f)) {
            Label(name, lines = 2)
            Label(note, size = 14, muted = true, lines = Int.MAX_VALUE)
        }
    }
}
