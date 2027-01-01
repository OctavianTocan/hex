package ly.anoma.hex.own

import android.content.Context
import android.media.SoundPool
import ly.anoma.hex.keyboard.KeyClick
import ly.anoma.hex.speech.DictationSounds
import ly.anoma.hex.speech.SoundCue
import ly.anoma.hex.typing.TypingPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.speech.SoundSet
import ly.anoma.hex.speech.SpeechPreferences

/** Exact effects with per-item hashes. Only selected events enter the keyboard’s SoundPool; the migration keeps the original bank temporarily. */
internal object Tonette {
    data class Effect(val path: String, val offset: Long, val length: Long, val ms: Long, val sha256: String) {
        val group get() = path.substringBefore('/')
        val name get() = pretty(path.substringAfter('/'))
        fun load(c: Context, pool: SoundPool) = TonetteAssets.load(c,this,pool)
    }

    fun pretty(value: String) = value.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
    fun prefs(c: Context) = c.getSharedPreferences("own.tonette", 0)
    @Volatile private var bank: Map<String, Effect>? = null
    fun all(c: Context): Map<String, Effect> = bank ?: synchronized(this) {
        bank ?: c.assets.open("tonette.tsv").bufferedReader().useLines { rows ->
            val hashPattern = Regex("[0-9a-f]{64}")
            rows.map {
                val (path, start, length, duration, sha256) = it.split('\t')
                require(sha256.matches(hashPattern))
                Effect(path, start.toLong(), length.toLong(), duration.toLong(), sha256)
            }.associateBy { it.path }
        }.also { bank = it }
    }

    fun assigned(c: Context, event: String): Effect? {
        val id = prefs(c).getString(event, null) ?: return null
        return all(c)[id]
    }
    val keys = linkedMapOf("letter" to R.string.own_mix_letter, "space" to R.string.own_mix_space,
        "delete" to R.string.own_mix_delete, "enter" to R.string.own_mix_enter, "word" to R.string.own_mix_word,
        "button" to R.string.own_mix_button)
    val cues = linkedMapOf("start" to R.string.cue_start, "stop" to R.string.cue_stop,
        "done" to R.string.cue_done, "cancel" to R.string.cue_cancel, "error" to R.string.cue_error)
    private val map = listOf("key", "press", "backspace", "enter", "suggestion", "click", "mic-on", "mic-off", "complete", "close", "error")
    fun preset(group: String) = (keys.keys + cues.keys).zip(map).associate { (event, name) -> event to "$group/$name" }
    fun clearFamily(context: Context, events: Set<String>) {
        val prefs = prefs(context)
        val editor = prefs.edit()
        events.forEach { editor.remove(it) }
        editor.apply()
        resetPlayers()
    }
    fun resetPlayers() { KeySounds.resetBank(); DictationSounds.invalidateAssignments() }
}

/** Resetting a family must restore its custom assignments on Undo, without touching the other family. */
@Composable
internal fun <T : Any> SoundFamilyTitle(title: Int, value: T, default: T, events: Set<String>, revision: Int, set: (T) -> Unit) {
    val context = LocalContext.current
    val prefs = Tonette.prefs(context)
    val overrides = remember(revision, events) {
        events.mapNotNull { event -> prefs.getString(event, null)?.let { event to it } }.toMap()
    }
    SettingTitle(title, value to overrides, default to emptyMap<String, String>()) { (family, saved) ->
        set(family)
        val edit = prefs.edit()
        events.forEach { edit.remove(it) }
        saved.forEach { (event, id) -> edit.putString(event, id) }
        edit.apply()
        Tonette.resetPlayers()
    }
}

/** Regular families and event overrides have independent resets, each with its own Undo. */
@Composable
internal fun TonetteResets(revision: Int) {
    val prefs = Tonette.prefs(LocalContext.current)
    for ((title, events) in listOf(R.string.custom_key_sounds to Tonette.keys, R.string.custom_voice_sounds to Tonette.cues)) {
        var changed by remember { mutableStateOf(false) }
        val assignments = remember(revision, events) {
            events.keys.mapNotNull { key -> prefs.getString(key, null)?.let { key to it } }.toMap()
        }
        if (changed || assignments.isNotEmpty()) SettingTitle(title, assignments, emptyMap()) { previous ->
            val editor = prefs.edit()
            events.keys.forEach { editor.remove(it) }
            previous.forEach { (key, id) -> editor.putString(key, id) }
            editor.apply()
            changed = previous.isEmpty()
            Tonette.resetPlayers()
        }
    }
}

private class Audition(private val context: Context) {
    private val typing = TypingPreferences(context)
    private val speech = SpeechPreferences(context)
    fun stop() {
        KeySounds.cancelPreview()
        DictationSounds.endPreview()
    }
    fun listen(event: String, sample: Tonette.Effect? = null) {
        stop()
        val cue = SoundCue.entries.find { it.file == event }
        if (cue != null) DictationSounds.audition(context,speech.soundSet,cue,sample)
        else KeyClick.preview(context,typing.clickPercent,Pressed.entries.find { it.file == event } ?: Pressed.Letter,sample)
    }
    fun pack() {
        stop()
        if (!typing.silentKeys || !speech.dictationSounds) KeyClick.preview(context,typing.clickPercent)
        if (speech.dictationSounds) DictationSounds.audition(context,speech.soundSet)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TonettePage() {
    val context = LocalContext.current
    val prefs = Tonette.prefs(context)
    val player = remember { Audition(context) }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    val catalog by produceState<Map<String, Tonette.Effect>>(emptyMap()) {
        value = withContext(Dispatchers.IO) { Tonette.all(context) }
    }
    var event by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var targetMenu by rememberSaveable { mutableStateOf(false) }
    var last by remember { mutableStateOf("") }
    val selection = remember(revision) { prefs.all.mapValues { it.value.toString() } }
    val events = Tonette.keys + Tonette.cues
    fun apply(next: Map<String, String>) {
        val edit = prefs.edit()
        for (key in events.keys) {
            val id = next[key]
            if (id == null) edit.remove(key)
            else if (id != selection[key]) edit.putString(key,id)
        }
        edit.apply()
        Tonette.resetPlayers()
        revision++
    }
    fun preview(effect: Tonette.Effect) {
        player.listen(event,effect)
        last = if (Loudness.share(context) == 0f) context.getString(R.string.tonette_silent) else effect.name
    }
    fun back() {
        player.stop()
        targetMenu = false; group = ""; event = ""; search = ""; last = ""
    }
    BackHandler(group.isNotEmpty() || event.isNotEmpty()) { if (targetMenu) targetMenu = false else back() }
    val choosing = group.isNotEmpty() || event.isNotEmpty()
    val scroll = rememberLazyListState()
    val home = rememberLazyListState()
    val menu = rememberLazyListState()
    LaunchedEffect(group, event, search) { scroll.scrollToItem(0); if (!choosing && search.isNotEmpty()) home.scrollToItem(0) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (choosing) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Action(stringResource(R.string.tonette_back)) { back() }
                Label(if (group.isEmpty()) stringResource(R.string.tonette_all) else Tonette.pretty(group), mod = Modifier.weight(1f), lines = 2)
            }
        }
        Card {
            BasicTextField(search, { search = it.take(80) }, Modifier.fillMaxWidth().padding(15.dp), singleLine = true,
                textStyle = TextStyle(color = colorResource(R.color.ink), fontSize = 16.sp),
                decorationBox = { input -> Box { if (search.isEmpty()) Label(stringResource(R.string.tonette_search), muted = true); input() } })
        }
        if (event.isNotEmpty() && !targetMenu) {
            val assigned = selection[event]
            SettingTitle(events.getValue(event), assigned.orEmpty(), "") { apply(if (it.isBlank()) selection - event else selection + (event to it)) }
            Card {
                Entry(assigned?.let { catalog[it] }?.let { Tonette.pretty(it.group) + " · " + it.name } ?:
                    assigned ?: stringResource(R.string.tonette_none), value = stringResource(R.string.tonette_change),
                    action = { player.listen(event); targetMenu = true })
                Rule()
                ChoiceRow(stringResource(R.string.tonette_none),selected = assigned == null,factory = true) {
                    if (assigned != null) apply(selection - event)
                    player.listen(event)
                }
            }
            if (event == "start") Label(stringResource(R.string.tonette_hint), muted = true, size = 13)

        }
        if (last.isNotEmpty() && !targetMenu) Label(last, size = 14, muted = true, lines = 2)
        val query = search.trim().lowercase()
        val groups = remember(catalog) { catalog.values.groupBy { it.group } }
        val matches = remember(query, group, catalog, choosing) {
            if (!choosing && query.isEmpty()) emptyList() else catalog.values.filter { (group.isEmpty() || it.group == group) &&
                (it.name.contains(query, true) || it.path.contains(query, true) || Tonette.pretty(it.group).contains(query, true)) }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = if (targetMenu) menu else if (choosing) scroll else home,
            contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (catalog.isEmpty()) return@LazyColumn
            if (targetMenu) {
                item { Heading(R.string.tonette_choose) }
                items(events.keys.toList()) { id ->
                    Card { Pick(stringResource(events.getValue(id)), id == event) { event = id; player.listen(id); targetMenu = false; last = "" } }
                }
            } else if (!choosing) {
                if (query.isNotEmpty()) item {
                    Card {
                        Entry(stringResource(R.string.tonette_results, matches.size), stringResource(R.string.tonette_choose),
                            action = if (matches.isEmpty()) null else ({ event = "letter"; targetMenu = true }))
                    }
                }
                item {
                    Label(stringResource(R.string.tonette_preset_note), muted = true, size = 14)
                    SettingTitle(R.string.tonette_assign, selection, emptyMap(), ::apply)
                }
                if (query.isBlank()) {
                    for ((title, items) in listOf(R.string.tonette_keys to Tonette.keys, R.string.tonette_voice to Tonette.cues)) {
                        item {
                            Card {
                                Heading(title)
                                items.toList().forEachIndexed { at, (key, name) ->
                                    if (at > 0) Rule()
                                    val effect = selection[key]?.let { catalog[it] }
                                    Entry(stringResource(name), effect?.let { Tonette.pretty(it.group) + " · " + it.name } ?: stringResource(R.string.tonette_none),
                                        action = { event = key; player.listen(key); search = "" })
                                }
                            }
                        }
                    }
                }
                item { Heading(R.string.tonette_presets) }
                items(groups.keys.filter { Tonette.pretty(it).contains(query, true) || (it == "things" && "objects".contains(query)) }, key = { it }) { name ->
                    val sounds = groups.getValue(name)
                    val sample = catalog["$name/key"] ?: sounds.first()
                    val preset = Tonette.preset(name)
                    Card {
                        Entry(if (name == "things") stringResource(R.string.tonette_things) else Tonette.pretty(name),
                            stringResource(R.string.tonette_count, sounds.size),
                            value = stringResource(R.string.tonette_browse), action = { group = name; event = "letter"; search = ""; preview(sample) })
                        Rule()
                        androidx.compose.foundation.layout.FlowRow {
                            if (name != "things") for ((label, targets) in listOf(
                                R.string.tonette_type to Tonette.keys.keys,
                                R.string.tonette_talk to Tonette.cues.keys,
                                R.string.tonette_both to events.keys)) {
                                val active = targets.all { selection[it] == preset[it] }
                                Action((if (active) "✓ " else "") + stringResource(label)) {
                                    if (!active) apply(selection + preset.filterKeys { it in targets })
                                    if (targets == events.keys) player.pack() else player.listen(targets.first())
                                    last = context.getString(R.string.tonette_changed, Tonette.pretty(name) + " · " + context.getString(label))
                                }
                            }
                        }
                    }
                }
                item { Label(stringResource(R.string.tonette_credit), muted = true, size = 14) }
            } else {
                if (matches.isEmpty()) item { Entry(stringResource(R.string.tonette_no_match)) }
                items(matches, key = { it.path }) { effect ->
                    Card {
                        Entry(effect.name, Tonette.pretty(effect.group) + " · " + stringResource(R.string.tonette_length, effect.ms),
                            value = stringResource(R.string.tonette_listen), action = { preview(effect) })
                        Rule()
                        Pick(stringResource(R.string.models_action, stringResource(events.getValue(event))), selection[event] == effect.path) {
                            if (selection[event] != effect.path) apply(selection + (event to effect.path))
                            player.listen(event)
                            last = context.getString(R.string.tonette_changed, effect.name)
                        }
                    }
                }
            }
        }
    }
}

/** A single selection owns both families. Mute switches and levels are independent. */
internal data class SoundPack(val keys: Sounds = Sounds.Soft, val voice: SoundSet = SoundSet.Classic,
                              val effects: Map<String, String> = emptyMap()) {
    fun title(c: Context): String {
        if (effects.isNotEmpty()) {
            val group = effects.values.first().substringBefore('/')
            return if (effects == Tonette.preset(group)) Tonette.pretty(group) else c.getString(R.string.mixed_pack)
        }
        if (this == SoundPack()) return c.getString(R.string.default_pack)
        return if (keys.name == voice.name) c.getString(voice.label) else c.getString(R.string.mixed_pack)
    }
    fun select(c: Context, speech: SpeechPreferences) {
        KeyLook(c).sounds = keys
        speech.soundSet = voice
        val editor = Tonette.prefs(c).edit().clear()
        effects.forEach { (event, id) -> editor.putString(event, id) }
        editor.apply()
        Tonette.resetPlayers()
    }
    companion object {
        fun read(c: Context, speech: SpeechPreferences) = SoundPack(KeyLook(c).sounds, speech.soundSet,
            Tonette.prefs(c).all.mapValues { it.value.toString() })
    }
}

@Composable
internal fun SoundPacks(speech: SpeechPreferences, revision: Int) {
    val context = LocalContext.current
    val current = remember(revision) { SoundPack.read(context, speech) }
    val player = remember { Audition(context) }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    val catalog by produceState<Map<String, Tonette.Effect>>(emptyMap()) {
        value = withContext(Dispatchers.IO) { Tonette.all(context) }
    }
    SettingTitle(R.string.sound_pack, current, SoundPack()) { it.select(context, speech) }
    Label(stringResource(R.string.pack_note), size = 14, muted = true, mod = Modifier.padding(horizontal = 12.dp))
    val builtIn = listOf(SoundPack()) + Sounds.entries.mapNotNull { keys ->
        SoundSet.entries.find { it.name == keys.name }?.let { SoundPack(keys, it) }
    }
    Card {
        builtIn.forEachIndexed { i, pack ->
            if (i > 0) Rule()
            Pick(pack.title(context), current == pack, factory = pack == SoundPack()) { if (current != pack) pack.select(context, speech); player.pack() }
        }
    }
    Heading(R.string.tonette)
    val packs = remember(catalog) { catalog.values.map { it.group }.distinct().filter { it != "things" }.sorted() }
    packs.chunked(7).forEach { batch ->
        Card {
            batch.forEachIndexed { i, group ->
                if (i > 0) Rule()
                val pack = SoundPack(effects = Tonette.preset(group))
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Pick(Tonette.pretty(group), current.effects == pack.effects) { if (current != pack) pack.select(context, speech); player.pack() }
                    }
                }
            }
        }
    }
    Label(stringResource(R.string.tonette_credit), size = 14, muted = true)
}
