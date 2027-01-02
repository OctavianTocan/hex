package ly.anoma.hex.own

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/** A selected model is pinned. Only Automatic may choose a different engine. */
internal data class SpeechRoute(val active: String, val reason: String?,val automaticId:String?=null)

@Composable
internal fun speechRoute(preferences: SpeechPreferences): SpeechRoute {
    val context = LocalContext.current
    val selected = Models.chosen(context)
    val options = remember(selected,preferences.language,preferences.spoken,preferences.candidates,
        preferences.fastEnglish,preferences.translation) { preferences.options(null) }
    val standard by ModelStore.small.state.collectAsState()
    val fast by ModelStore.english.state.collectAsState()
    val dependencies=LeanSpeechAssets.needs(context,selected).map{it.store.state.collectAsState().value}
    if (selected.isNotEmpty()) {
        val model = Models.pinned(context,options)
        val state = model?.store?.state?.collectAsState()?.value
        // ModelStore starts at Available before its first refresh. Use the same
        // installed-file check as capture and observe subsequent download changes.
        val bloodReady=model?.requiresBlood!=true||Ears.runs(context,model.id)
        val problem = remember(model,options,state,dependencies,bloodReady) { Models.problem(context,options) }
        val reason = if (problem == null && model != null && !OwnSpeech.holds(model) && !OwnSpeech.fits(context, model))
            stringResource(R.string.voice_memory_check, size(OwnSpeech.needs(model))) else problem
        return SpeechRoute(model?.name ?: selected, reason)
    }
    val english = ly.anoma.hex.speech.engineFor(options) == ly.anoma.hex.speech.Engine.English
    val active = stringResource(when {
        english && fast == State.Ready -> R.string.model_fast
        standard == State.Ready -> R.string.model_whisper
        else -> if(LeanSpeechAssets.tiny.bundled(context))R.string.model_bundled else R.string.lean_speech_tiny
    })
    val id=when{english&&fast==State.Ready->"parakeet-tdt_ctc-110m";standard==State.Ready->"whisper-small";else->"whisper-tiny.bin"}
    return SpeechRoute(active, NativeFeatures.speechProblem(context,options)?:LeanSpeechAssets.problem(context,options),id)
}

/** A model can be selected before download. Only Automatic may substitute another engine. */
@Composable
internal fun ModelPage(languageSettings: () -> Unit) {
    val context = LocalContext.current
    val chosen = Models.chosen(context)
    val next = remember(OneModel.changes) { OneModel.next(context, Task.Dictation) }
    val take = { id: String -> OneModel.take(context, Task.Dictation, id) }
    val all = Models.all(context)
    val family=CohereVariants.full(all)
    val primaryRows=all.filterNot{CohereVariants.additional(it.id)}
    val speech = remember { SpeechPreferences(context) }
    val options = remember(chosen, speech.language, speech.spoken, speech.candidates, speech.translation) { speech.options(null) }
    val among = Models.pinned(context,options)?.forSpeech(options)?.languages ?: options.languages
    val route = speechRoute(speech)
    val selected = all.firstOrNull { it.id == chosen }
    val now = selected?.name ?: chosen.ifEmpty { stringResource(R.string.models_auto) }
    Card {
        ly.anoma.hex.Entry(stringResource(R.string.voice_now, among.joinToString { it.label }),
            listOfNotNull(stringResource(R.string.selected_model, now),
                if (route.reason == null) stringResource(R.string.using_model, route.active) else route.reason,
                stringResource(R.string.guide_default, stringResource(R.string.models_auto))).joinToString("\n"), noteLines = Int.MAX_VALUE)
        if (selected != null && !selected.writes(options)) {
            Action(stringResource(R.string.settings_dictation_language), languageSettings)
        }
    }
    LeanSpeechReadiness()
    BackupModelPicker(speech,chosen,all)
    // Group by what the model can actually write. A compatible pin can
    // narrow Automatic, but that does not make it multilingual.
    fun covers(model: Model) = among.all(model::writes) && model.forSpeech(options)?.languages?.containsAll(among) == true
    LaunchedEffect(Unit) {
        ModelStore.small.refresh(context)
        ModelStore.english.refresh(context)
        all.forEach { it.store.refresh(context) }
    }
    Label(stringResource(R.string.one_dictation), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    Spares(Task.Dictation)
    Card(Modifier.selectableGroup()) {
        val standard by ModelStore.small.state.collectAsState()
        val coming = when {
            next == "" -> stringResource(R.string.one_next, now)
            chosen != "" && standard == State.Available -> stringResource(R.string.one_first, stringResource(R.string.own_model_mb, ModelStore.small.megabytes))
            else -> null
        }
        ly.anoma.hex.ChoiceRow(stringResource(R.string.models_auto), listOfNotNull(stringResource(R.string.own_model_hex), coming).joinToString("\n"), chosen == "", factory = true) { take("") }
        if (next == "") Downloading(ModelStore.small, standard, stringResource(R.string.models_auto)) { OneModel.leave(context, Task.Dictation) }
        AutomaticFiles()
    }
    var query by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    OutlinedTextField(query,{query=it},singleLine=true,label={Label(stringResource(R.string.model_facts_search))},modifier=Modifier.fillMaxWidth().padding(horizontal=8.dp))
    Label(stringResource(R.string.model_facts_snapshot,ModelCatalogFacts.snapshot(context)),size=12,muted=true,mod=Modifier.padding(horizontal=16.dp))
    val (compatible, incompatible) = primaryRows.partition(::covers)
    fun matches(model:Model)=ModelCatalogFacts.matches(context,model,query)||
        model.id==CohereVariants.original&&family.any{ModelCatalogFacts.matches(context,it,query)}
    val writes=compatible.filter(::matches)
    val others=incompatible.filter(::matches)
    val name = among.joinToString { it.label }
    var place by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var by by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(ModelOrder.Accuracy) }
    val shown = place.coerceIn(among.indices)
    val language = among[shown]
    val ranking = remember(language, primaryRows, among,chosen,compatible,route.automaticId) { ModelRanking(context,language,primaryRows,compatible,route.automaticId,route.active) }
    if(chosen.isEmpty()&&ModelCatalogFacts.automatic(context,route.automaticId.orEmpty())?.forLanguage(language.code).orEmpty().none{it.group!=null})
        Label(stringResource(R.string.model_facts_default_not_comparable,route.active),size=13,muted=true,mod=Modifier.padding(horizontal=16.dp))
    if(query.isNotBlank()&&writes.isEmpty()&&others.isEmpty())Label(stringResource(R.string.model_facts_no_matches),size=14,muted=true,mod=Modifier.padding(16.dp))
    if (query.isBlank()&&ranking.picks.isNotEmpty()) {
        Label(stringResource(R.string.model_picks, ranking.name), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 16.dp, top = 8.dp))
        Card(Modifier.selectableGroup()) {
            ranking.picks.groupBy({ it.second }, { it.first }).entries.forEachIndexed { i, (model, best) ->
                if (i != 0) Rule()
                ly.anoma.hex.ChoiceRow(best.map { stringResource(it) }.joinToString(" · "), model.name + (if(model.id==CohereVariants.original)" · Q8_0"else"") + " · " + size(model.bytes), model.id == chosen) { take(model.id) }
            }
        }
    }
    // Which language the order is for matters only where there are several.
    if (among.size > 1) Tabs(among.map { it.label }, shown) { place = it }
    if (writes.isNotEmpty()) {
    Tabs(ModelOrder.entries.map { stringResource(it.title) }, by.ordinal) { by = ModelOrder.entries[it] }
    val detail = if (by != ModelOrder.Accuracy) by.detail else when {
        ranking.compared -> R.string.model_order_accuracy_detail
        ranking.measured -> R.string.model_order_accuracy_few
        else -> R.string.model_order_accuracy_none
    }
    Label(stringResource(detail, ranking.name), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    }
    val sorted = ranking.sorted(writes, by)
    // Said once above them instead of on each.
    val (tested, untested) = if (by == ModelOrder.Accuracy && ranking.measured) sorted.partition { ranking.errors(it) != null } else sorted to emptyList()
    Group(stringResource(R.string.guide_group, name), tested, chosen, now, next, route, ranking,family,query)
    Group(stringResource(R.string.model_untested, ranking.name), untested, chosen, now, next, route, ranking,family,query)
    // They write this language and not the others in use, so choosing one gives those up.
    val (some, rest) = if (options.translate) emptyList<Model>() to others else others.partition { it.writes(language) }
    Group(stringResource(R.string.model_only, ranking.name), ranking.sorted(some, by), chosen, now, next, route, ranking,family,query)
    if (rest.isNotEmpty()) ly.anoma.hex.Fold(R.string.own_model_not, rest.size.toString(), initial = query.isNotBlank()||rest.any { it.id == chosen||it.id==CohereVariants.original&&CohereVariants.member(chosen)!=null }) {
        Group(null, ranking.sorted(rest, by), chosen, now, next, route, null,family,query)
    }
    if (Ears.offered) Card {
        val used = ly.anoma.hex.speech.SpeechModel.modelUsed
        ly.anoma.hex.Toggle(stringResource(R.string.ears), listOfNotNull(stringResource(when {
            !Ears.on(context) || !Ears.broken(context) -> R.string.ears_detail
            else -> R.string.ears_broken
        }), used.ifEmpty { null }?.let { stringResource(R.string.ears_last, it) }).joinToString("\n"), Ears.on(context), default = true) { on -> Ears.choose(context, on); ly.anoma.hex.speech.SpeechModel.releaseSoon() }
    }
    Comparisons(primaryRows)
}

/** Said of a model that Blood STT leaves to the engine before it. */
@Composable
private fun engine(context: android.content.Context, model: Model): String? {
    if (!Ears.offered || model.engine != Engine.Transcribe || model.requiresBlood) return null
    return when (Ears.instead(context, model.id)) {
        Instead.Failed -> stringResource(R.string.ears_failed)
        else -> null
    }
}

/** One of a few, side by side. */
@Composable
internal fun Tabs(names: List<String>, at: Int, choose: (Int) -> Unit) {
    Row(Modifier.selectableGroup().padding(horizontal = 4.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i, name ->
            val on = i == at
            androidx.compose.foundation.layout.Box(Modifier.heightIn(min = 44.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .background(androidx.compose.ui.res.colorResource(if (on) R.color.accent else R.color.sheet))
                .selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton) { choose(i) }.padding(horizontal = 18.dp),
                contentAlignment = androidx.compose.ui.Alignment.Center) {
                androidx.compose.foundation.text.BasicText(name, style = androidx.compose.ui.text.TextStyle(fontFamily = ly.anoma.hex.inter, fontWeight = FontWeight.Medium,
                    fontSize = 15.sp, color = androidx.compose.ui.res.colorResource(if (on) R.color.accent_ink else R.color.ink)))
            }
        }
    }
}

@Composable
private fun Group(title: String?, models: List<Model>, chosen: String, now: String, next: String?, route: SpeechRoute, ranking: ModelRanking?,family:List<Model>,query:String) {
    if (models.isEmpty()) return
    if (title != null) Label(title, size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 16.dp, top = 8.dp))
    Card(Modifier.selectableGroup()) {
        models.forEachIndexed { i, model ->
            if (i != 0) Rule()
            key(model.id) {
                if(model.id==CohereVariants.original&&family.size>1) CohereFamily(family,chosen,now,next,route,ranking,query)
                else Choice(model, ranking, model.id == chosen, now.takeIf { model.id == next }, route)
            }
        }
    }
}

@Composable
private fun CohereFamily(family:List<Model>,chosen:String,now:String,next:String?,route:SpeechRoute,ranking:ModelRanking?,query:String){
    val context=LocalContext.current
    val current=CohereVariants.member(chosen)
    val pending=next?.let(CohereVariants::member)
    var opened by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(query.isNotBlank()||pending!=null) }
    LaunchedEffect(query,pending?.id){if(query.isNotBlank()||pending!=null)opened=true}
    val show=opened
    val badges=ranking?.picks.orEmpty().filter{it.second.id==CohereVariants.original}.map{stringResource(it.first)}
    val summary=listOfNotNull(
        stringResource(R.string.cohere_full_family_detail),
        current?.let{stringResource(R.string.cohere_variant_current,it.quant)},
        pending?.let{stringResource(R.string.cohere_variant_pending,it.quant)},
        badges.takeIf{it.isNotEmpty()}?.joinToString(" · ")
    ).joinToString("\n")
    ly.anoma.hex.Entry(stringResource(R.string.cohere_full_family),summary,if(show)"⌃"else"⌄",noteLines=Int.MAX_VALUE,action={opened=!opened})
    if(show){
        Label(stringResource(R.string.cohere_quant_comparison),size=13,muted=true,mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
        for(model in family)key(model.id){
            val quant=checkNotNull(CohereVariants.member(model.id)).quant
            val special=when(model.id){
                "CohereTranscribe2Mixed"->R.string.cohere_quant_mixed
                "CohereTranscribe2Q4KM"->R.string.cohere_quant_small
                CohereVariants.original->R.string.cohere_quant_original
                else->null
            }
            val facts=ModelCatalogFacts.speech(context,model)
            val score=facts?.benchmarks?.firstOrNull{it.language=="en"&&it.metric=="WER"&&it.key in setOf("wer_librispeech_test_clean","haki0x_librispeech_test_clean_200")}
            val number=java.text.NumberFormat.getNumberInstance().apply{minimumFractionDigits=2;maximumFractionDigits=2}
            val test=score?.let{stringResource(R.string.model_facts_test_row,it.metric,number.format(it.percent),it.dataset,"EN")}
            val required=OwnSpeech.needs(model)/1_048_576+1
            val extra=listOfNotNull(stringResource(R.string.cohere_quant_admission,required.toString()),test,special?.let{stringResource(it)}).joinToString("\n")
            Rule()
            Choice(model,null,model.id==chosen,now.takeIf{model.id==next},route,quant,extra)
        }
    }
}

@Composable
private fun Choice(model: Model, ranking: ModelRanking?, on: Boolean, /** What it takes over from, when it is next. */ after: String?, route: SpeechRoute,displayName:String=model.name,extra:String?=null) {
    val context = LocalContext.current
    val unavailable=if(model.requiresBlood&&!Ears.runs(context,model.id))stringResource(R.string.granite_q4_ears_required)else null
    val available=ly.anoma.hex.LocalAvailable.current&&unavailable==null
    val take = { if(unavailable==null)OneModel.take(context, Task.Dictation, model.id) }
    val observed by model.store.state.collectAsState()
    val state = remember(model,observed) {
        when (val current = observed) {
            State.Ready, State.Available -> if (model.store.installed(context) != null) State.Ready else State.Available
            else -> current
        }
    }
    val size = size(model.bytes)
    val note = when (val now = state) {
        is State.Loading -> stringResource(R.string.own_model_loading, now.percent, size)
        State.WaitingForWifi -> stringResource(R.string.own_model_wifi, size)
        is State.Retry -> stringResource(when (now.problem) {
            ModelStore.Problem.Connection -> R.string.own_model_offline
            ModelStore.Problem.Space -> R.string.own_model_space
            ModelStore.Problem.Server -> R.string.own_model_stopped
        }, size)
        State.Available -> size
        else -> FileStatus(now) + " · " + size
    }
    val record = review(Purpose.Speech, model.id, model.store)
    val facts=remember(model){ModelCatalogFacts.speech(context,model)}
    Column {
        // The facts to choose by, then only what is unusual about its state.
        val status = when {
            after != null -> stringResource(R.string.one_next, after)
            on && state == State.Ready -> route.reason
            on && state == State.Available -> stringResource(R.string.voice_chosen_pending)
            else -> null
        }
        val shared=state==State.Ready&&OneModel.usedByOther(context,Task.Dictation,model.store)
        val info = if(extra!=null)listOfNotNull(note,extra,memory(context,model),engine(context,model),status).joinToString("\n")
        else listOfNotNull(note + " · " + languages(model), facts?.summary()?.takeIf(String::isNotBlank),
            stringResource(R.string.model_facts_ram,size(OwnSpeech.needs(model))),memory(context, model), engine(context, model), status,unavailable).joinToString("\n")
        if (state == State.Ready) InstalledModel(model.name, if(shared)R.string.cohere_remove_shared else if (on) R.string.guide_remove_pin else R.string.guide_remove_file,
            { remove(context, model) }) { androidx.compose.runtime.CompositionLocalProvider(ly.anoma.hex.LocalAvailable provides available){Line(displayName, info, on, take)} }
        else androidx.compose.runtime.CompositionLocalProvider(ly.anoma.hex.LocalAvailable provides available){Line(displayName, info, on, take)}
        if (ranking != null) ModelMeasures(ranking, model)
        SpeechDetails(model, record,ranking?.language)
        if (state == State.Available) androidx.compose.runtime.CompositionLocalProvider(ly.anoma.hex.LocalAvailable provides available){Action(stringResource(R.string.one_download, size), take)}
        Downloading(model.store, state, model.name) {
            if (after != null) OneModel.leave(context, Task.Dictation) else remove(context, model)
        }
    }
}

@Composable
internal fun size(bytes: Long): String =
    stringResource(R.string.own_model_mb, ((bytes + 500_000) / 1_000_000).toInt())

/** Said before someone downloads 2 GB for nothing: the phone can never hold it, or can't right now. */
@Composable
private fun memory(context: Context, model: Model): String? {
    val needs = OwnSpeech.needs(model)
    return when {
        needs > OwnSpeech.whole(context) * 6 / 10 -> stringResource(R.string.own_model_large, size(needs), size(OwnSpeech.whole(context)))
        else -> null
    }
}

private fun remove(context: Context, model: Model) {
    // Removing the file must not silently opt into Automatic.
    model.store.delete(context)
}

/** The one language by name, else how many of the languages Hex offers. */
@Composable
private fun languages(model: Model): String {
    val supported = DictationLanguage.entries.filter(model::writes)
    if (supported.size in 1..4) return supported.joinToString { it.label }
    if (model.languages.size == 1 && "*" !in model.languages) {
        val here = Locale.getDefault()
        return Locale.forLanguageTag(model.languages[0]).getDisplayLanguage(here).replaceFirstChar { it.titlecase(here) }
    }
    val count = supported.size
    return pluralStringResource(R.plurals.own_model_languages, count, count)
}

@Composable
private fun Line(name: String, note: String, on: Boolean, choose: () -> Unit) {
    ly.anoma.hex.ChoiceRow(name, note, on, action = choose)
}
