package ly.anoma.hex.own

import android.graphics.Paint
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.keyboard.KeyboardLetters
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.shape.RoundedCornerShape
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.KeySize
import ly.anoma.hex.keyboard.KeyRows
import ly.anoma.hex.typing.TypingPreferences
import kotlin.math.roundToInt

private val englishPractice = listOf("the quick brown fox jumps over a lazy dog", "bring the blue jacket with you",
    "we can meet at the quiet cafe", "save six seats by the window", "12345 67890 @# &- () !?")
// Direct labels only. Accent holds are explicit selections, not nearby-key misses.
private val spanishPractice = listOf("el zorro vio un kiwi junto al bosque",
    "la niña juega con un joven boxeador", "un saxofonista escucha jazz",
    "la web guarda fotos de cada mañana", "la playa tiene un grupo de amigos",
    "12345 67890 @# &- () !?")

@Composable
internal fun ThumbPage(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val profiles = remember { ThumbProfiles(context) }
    val name = remember(revision) { profiles.active }
    val remembered = profiles.remembered
    val spoken = ly.anoma.hex.speech.SpeechPreferences(context).spoken
    val layout = typing.pinnedLayout ?: spoken.layout ?: ly.anoma.hex.speech.Spoken.English
    val primaryDictionary = ly.anoma.hex.speech.typingLayout(typing.pinnedLayout,spoken)?.layoutCode
    val dictionaries = setOfNotNull(primaryDictionary,TwoLanguages.second(context,primaryDictionary))
    val currentFitLayout = ThumbLayout.of(layout.layoutCode)
    val fitLayout = currentFitLayout ?: ThumbLayout.English
    val selectedFit = remember(profiles.revision,fitLayout) { profiles.load(name,fitLayout) }
    val layoutName = stringResource(if (fitLayout == ThumbLayout.Spanish) R.string.fit_layout_spanish else R.string.fit_layout_english)
    val defaultName = stringResource(R.string.fit_safe_name)
    val target = name.ifEmpty {
        generateSequence(1) { it + 1 }.map { if (it == 1) defaultName else "$defaultName $it" }
            .first { it !in profiles.names }
    }
    val search = LocalSearchTarget.current
    var open by remember(search) { mutableStateOf(search == context.getString(R.string.fit_manage)) }
    var choosing by remember(remembered) { mutableStateOf(false) }
    var adjusting by remember(name) { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val rows = KeySize.of(context.resources,typing.heightShare).rows
    val pitch = if (typing.numberRow) KeyRows.withNumberRow(rows,
        context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE).letters.pitch else rows.pitch
    val honey = KeyLook(context).honeycomb
    val unavailable = when {
        honey -> stringResource(R.string.fit_conflict)
        currentFitLayout == null -> stringResource(R.string.need_english_fit)
        else -> null
    }
    val practiceReason = unavailable ?: if (selectedFit.mode != 0) stringResource(R.string.fit_qwerty_only) else null
    var checking by remember { mutableStateOf(false) }
    var training by remember(profiles.revision,practiceReason,pitch,typing.swiftKeyLayout,fitLayout) { mutableStateOf(false) }
    val modes = listOf(layoutName,stringResource(R.string.fit_mode_abc),stringResource(R.string.fit_mode_kana),"Romaji → かな")
    val standard = stringResource(R.string.fit_off)
    val enabled = name.isNotEmpty()
    val status = when {
        !enabled && remembered.isEmpty() -> stringResource(R.string.fit_choose_profile_start)
        !enabled -> stringResource(R.string.fit_resume_profile,remembered)
        unavailable != null -> stringResource(R.string.fit_inactive_profile,name,unavailable)
        selectedFit.mode != 0 -> stringResource(R.string.fit_practice_paused,name,modes[selectedFit.mode])
        selectedFit.trained -> stringResource(R.string.fit_practice_used,name)
        else -> stringResource(R.string.fit_practice_unsaved,name)
    }
    @Composable fun choices() {
        ChoiceRow(standard, selected = !enabled, factory = true) { profiles.select(""); open = false; choosing = false }
        for (profile in profiles.names) {
            Rule()
            val saved = profiles.load(profile,fitLayout)
            ChoiceRow(profile, modes[saved.mode] + " · " + stringResource(if(saved.trained)R.string.fit_practice_saved else R.string.fit_no_practice),
                selected = profile == name) { profiles.select(profile); choosing = false }
        }
    }
    if (choosing) Dialog(onDismissRequest = { choosing = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Card {
                Entry(stringResource(R.string.thumb_title),unavailable ?: stringResource(R.string.fit_choose_profile))
                choices()
                Available(practiceReason == null,practiceReason.orEmpty()) {
                    Entry(stringResource(R.string.fit_start),action = { choosing = false; training = true })
                }
                Entry(stringResource(R.string.fit_cancel),value = "",action = { choosing = false })
            }
        }
    }
    Card {
        key(remembered) {
            Toggle(stringResource(R.string.thumb_title),status,enabled,default = false) { on ->
                when {
                    !on -> { profiles.select(""); open = false }
                    remembered.isNotEmpty() -> profiles.select(remembered)
                    else -> choosing = true
                }
            }
        }
        if (unavailable == null) Label(stringResource(R.string.fit_layout_scope,layoutName),size = 13,muted = true,
            mod = Modifier.padding(horizontal = 16.dp,vertical = 8.dp))
        Rule()
        Entry(stringResource(R.string.fit_manage), value = if (enabled) "$name · ${modes[selectedFit.mode]}" else standard,
            defaultLabel = standard, dropdown = true, expanded = open, action = { open = !open })
        if (open) {
            Rule()
            choices()
            var draft by remember { mutableStateOf("") }
            BasicTextField(draft, { draft = it.take(24) }, singleLine = true,
                textStyle = TextStyle(color = colorResource(R.color.ink), fontSize = 17.sp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = context.getString(R.string.fit_profile_name) }
                    .padding(16.dp), decorationBox = { field ->
                    Box { if (draft.isEmpty()) Label(stringResource(R.string.fit_profile_name), muted = true); field() }
                })
            val newName = draft.trim()
            if (newName.isNotEmpty()) {
                if ((profiles.names + listOf("Standard","Off",standard)).any { it.equals(newName,true) })
                    Entry(stringResource(R.string.fit_profile_name_taken))
                else Entry(stringResource(R.string.fit_add_profile,newName), action = { profiles.save(newName,ThumbFit(layout = fitLayout)); draft = "" })
            }
        }
        Rule()
        Available(practiceReason == null, practiceReason.orEmpty()) {
            Entry(stringResource(R.string.fit_start), if (enabled) stringResource(R.string.fit_summary)
                else stringResource(R.string.fit_create_profile,target), action = { training = true })
        }
        Rule()
        Entry(stringResource(R.string.fit_check), stringResource(R.string.fit_check_no_change), action = { checking = true })
        Rule()
        val paused = when {
            !enabled -> stringResource(R.string.fit_enable_for_practice)
            practiceReason != null -> practiceReason
            !selectedFit.trained -> stringResource(R.string.fit_finish_practice)
            else -> touchPause(typing)
        }
        val improve = typing.improveFit
        val purpose = stringResource(R.string.fit_improve_detail)
        Toggle(stringResource(R.string.fit_improve),
            if (improve && paused != null) stringResource(R.string.fit_paused, purpose, paused) else purpose,
            improve, default = true) { typing.improveFit = it }
        if (enabled && selectedFit.trained) {
            if (improve && paused == null)
                Label(FitEvidence.status(context, profiles.id(name),fitLayout), size = 13, muted = true,
                    mod = Modifier.padding(horizontal = 16.dp,vertical = 8.dp))
            var reset by remember(name) { mutableStateOf(false) }
            Entry(stringResource(R.string.fit_reset_refinement),action = { reset = true })
            if (reset) ConfirmDialog(stringResource(R.string.fit_reset_refinement), { reset = false },
                stringResource(R.string.fit_reset_profile_note,"$name · $layoutName")) {
                profiles.resetRefinement(name,fitLayout)
                reset = false
            }
        } else if (search == stringResource(R.string.fit_reset_refinement)) {
            Entry(stringResource(R.string.fit_reset_refinement),stringResource(R.string.fit_choose_trained))
        }
    }
    if (checking) FitCheckPage(profiles,currentFitLayout,dictionaries,practiceReason ?: touchPause(typing)) { checking = false }
    if (training) {
        Dialog(onDismissRequest = { training = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding()) {
                val height = maxHeight
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(top = 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    val original = remember(target,fitLayout) { profiles.load(target,fitLayout) }
                    val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    val numbered = KeyRows.withNumberRow(rows,landscape)
                    val symbolPitch = if (typing.numberRow) (numbered.digits.pitch + 3*numbered.letters.pitch)/3 else rows.pitch
                    val bottomPitch = if (typing.numberRow && !landscape) KeyRows.bottom(rows).pitch else rows.pitch
                    val bottomInset = bottomPitch + if (landscape) KeyboardMetrics.BOTTOM_LANDSCAPE else KeyboardMetrics.BOTTOM
                    val symbols = if (typing.swiftKeyLayout) KeyboardLetters.swiftKeyNumbers() else KeyboardLetters.numbers()
                    Training(pitch,symbolPitch,bottomInset,symbols,original, { trained ->
                        profiles.save(target,trained,replacePractice = true)
                        training = false
                        open = false
                        adjusting = false
                        finished = true
                    }, { training = false }, target)
                }
            }
        }
    }
    if (finished) {
        var trial by remember { mutableStateOf("") }
        Card {
            BasicTextField(trial,{ trial = it },Modifier.fillMaxWidth().semantics { contentDescription = context.getString(R.string.fit_try) }.padding(16.dp),
                textStyle = TextStyle(color = colorResource(R.color.ink), fontSize = 18.sp),
                decorationBox = { input -> Box { if (trial.isEmpty()) Label(stringResource(R.string.fit_try), muted = true); input() } })
            Entry(stringResource(R.string.fit_done),action = { finished = false })
        }
    }
    Card {
        Available(unavailable == null,unavailable.orEmpty()) {
            Entry(stringResource(R.string.fit_adjust), if (enabled) null else stringResource(R.string.fit_choose_to_change),
                value = if (adjusting) "⌃" else "⌄", action = { if (!enabled) choosing = true else adjusting = !adjusting })
        }
    }
    if (!enabled || !adjusting && !open) return
    key(target,profiles.id(target),selectedFit.trained,fitLayout) {
        var fit by remember(profiles.revision) { mutableStateOf(selectedFit) }
        val history = remember { mutableStateListOf<ThumbFit>() }
        var selected by remember { mutableStateOf<Char?>(null) }
        fun save(next: ThumbFit) {
            history.add(profiles.load(target,fitLayout))
            if (history.size > 24) history.removeAt(0)
            profiles.save(target,next)
            fit = next
        }
        fun set(k: String, v: Any) = save(fit.copy().also { it.data.put(k,v) })
        if (open && name.isNotEmpty() && unavailable == null) Card {
            modes.forEachIndexed { index, label ->
                Available(fitLayout == ThumbLayout.English || index == 0,stringResource(R.string.fit_mode_english_only)) {
                    ly.anoma.hex.ChoiceRow(label, selected = fit.mode == index, factory = index == 0) {
                        if (fit.mode != index) set("mode",index)
                    }
                }
            }
            Entry(stringResource(R.string.fit_switch_layouts), stringResource(R.string.fit_switch))
            if (fit.mode == 1) Entry(stringResource(R.string.fit_flick_letters),stringResource(R.string.fit_flick))
            if (fit.mode >= 2) Entry(stringResource(R.string.fit_kana_convert),stringResource(R.string.fit_kana_convert_note))
            if (fit.mode == 2) Entry(stringResource(R.string.fit_kana_vowels),stringResource(R.string.fit_kana_vowels_note))
            if (fit.mode == 3) Entry(stringResource(R.string.fit_roman_letters),stringResource(R.string.fit_roman_note))
            Toggle(stringResource(R.string.fit_hide_letters),stringResource(R.string.fit_hide_note),fit.hidden) { set("hidden",it) }
            Toggle(stringResource(R.string.fit_swap_keys),stringResource(R.string.fit_swap_note),fit.data.optBoolean("swap")) { set("swap",it) }
        }
        if (adjusting && unavailable == null) {
            Action(stringResource(R.string.fit_done)) { adjusting = false }
            Label(stringResource(R.string.fit_drag),size = 14,muted = true)
            ThumbBoard(fit, pitch, selected, false, emptyList(), { selected = it }, { fit = it }, ::save)
            @Composable fun control(title: String, k: String, low: Int, high: Int, initial: Int, help: String) {
                val value = fit.number(k,initial,low,high)
                StepSlider(title,"$value%",value,low,high,5,initial,
                    { fit = fit.copy().also { next -> next.data.put(k,it) } }, { save(fit) }, detail = help)
            }
            Card {
                var picking by remember { mutableStateOf(false) }
                Entry(stringResource(R.string.fit_choose_letter),value = selected?.uppercaseChar()?.toString() ?: "›",dropdown = true,
                    action = { picking = true })
                if (picking) Dialog(onDismissRequest = { picking = false }) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Card {
                            for (letter in fit.layout.letters.toList().sorted()) ChoiceRow(letter.uppercaseChar().toString(),selected = letter == selected) {
                                selected = letter
                                picking = false
                            }
                            Entry(stringResource(R.string.fit_cancel),value = "",action = { picking = false })
                        }
                    }
                }
                selected?.let { letter ->
                    key(letter) {
                        control(stringResource(R.string.fit_letter_width,letter),"editw$letter",60,150,100,stringResource(R.string.fit_width_note))
                        control(stringResource(R.string.fit_letter_height,letter),"edith$letter",60,150,100,stringResource(R.string.fit_height_note))
                        control(stringResource(R.string.fit_letter_horizontal,letter),"editx$letter",-85,85,0,stringResource(R.string.fit_move_x_note))
                        control(stringResource(R.string.fit_letter_vertical,letter),"edity$letter",-85,85,0,stringResource(R.string.fit_move_y_note))
                    }
                }
                control(stringResource(R.string.fit_gap),"gap",25,175,100,stringResource(R.string.fit_gap_note))
                if (fit.mode != 3) control(stringResource(R.string.fit_middle),"middle",85,fit.layout.middleMax,100,stringResource(R.string.fit_middle_note))

                if (history.isNotEmpty()) Entry(stringResource(R.string.fit_undo_change),action = {
                    fit = history.removeAt(history.lastIndex)
                    profiles.save(target,fit)
                })
                Entry(stringResource(R.string.fit_restore),action = {
                    save(fit.copy().also { next -> next.data.keys().asSequence().toList().filter {
                        it.startsWith("edit") || it in listOf("gap","middle","minimum")
                    }.forEach { next.data.remove(it) } })
                })
            }
        }
        if (open && name.isNotEmpty()) {
            Fold(R.string.fit_tuning) {
                if (currentFitLayout != null) {
                    val minimum = fit.number("minimum",60,50,90)
                    Available(unavailable == null,unavailable.orEmpty()) {
                        StepSlider(stringResource(R.string.fit_minimum_width),"$minimum%",minimum,50,90,5,60,
                            { fit = fit.copy().also { next -> next.data.put("minimum",it) } }, { save(fit) },
                            detail = stringResource(R.string.fit_minimum_note))
                    }
                    var erase by remember { mutableStateOf(false) }
                    if (fit.trained) Entry(stringResource(R.string.fit_erase_practice),action = { erase = true })
                    if (erase) ConfirmDialog(stringResource(R.string.fit_erase_practice),{ erase = false },
                        stringResource(R.string.fit_erase_profile_note,"$name · $layoutName")) {
                        history.clear()
                        profiles.save(name,fit.copy().also { it.clearSamples() },replacePractice = true)
                        erase = false
                    }
                }
                var remove by remember { mutableStateOf(false) }
                if (name !in ThumbProfiles.builtins) Entry(stringResource(R.string.fit_delete_profile),action = { remove = true })
                if (remove) ConfirmDialog(stringResource(R.string.fit_delete_profile),{ remove = false },
                    stringResource(R.string.fit_delete_profile_all_layouts,name)) {
                    profiles.remove(name)
                    remove = false
                    open = false
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Training(pitch: Float, symbolPitch: Float, bottomInset: Float,
                                 symbols: List<String>, profile: ThumbFit, save: (ThumbFit)->Unit, cancel: ()->Unit, target: String) {
    val taps = remember { mutableStateListOf<Pair<Float,Float>?>() }
    val practice = if (profile.layout == ThumbLayout.Spanish) spanishPractice else englishPractice
    val lines = remember(practice) { practice.map { it.filterNot(Char::isWhitespace) } }
    val all = remember { lines.joinToString("") }
    val standard = remember(profile.layout) { ThumbFit(layout = profile.layout) }
    val at = taps.size
    val c = all.getOrNull(at)
    if (c != null) {
        var retry by remember(at) { mutableStateOf("") }
        var pos = at
        var index = 0
        while (pos >= lines[index].length) { pos -= lines[index].length; index++ }
        val line = practice[index]
        val here = line.indices.filterNot { line[it].isWhitespace() }[pos]
        val numeric = c in thumbExtras
        val board = if (numeric) symbols else profile.rows
        // The two groups share the actual padded viewport. On short screens
        // their natural heights extend the scroll content instead of clipping.
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label(stringResource(R.string.fit_guide,index+1,lines.size))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(lines.size) { i ->
                    val color = colorResource(if (i <= index) R.color.accent else R.color.rule)
                    Spacer(Modifier.weight(1f).height(4.dp).background(color, RoundedCornerShape(2.dp)))
                }
            }
            ThumbBoard(standard,minOf(32f,pitch),c,false,emptyList(),lines = board)
            val accent = colorResource(R.color.accent)
            val ink = colorResource(R.color.accent_ink)
            BasicText(buildAnnotatedString {
                append(line)
                addStyle(SpanStyle(color = ink, background = accent),here,here+1)
            }, style = TextStyle(fontSize = 20.sp,color = colorResource(R.color.ink)))
        }
        // Reserve the space occupied by the keyboard's bottom row.
        Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = bottomInset.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(retry + stringResource(R.string.fit_tap,c.toString()),size = 14, muted = true,
                mod = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 12.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Action(stringResource(R.string.fit_cancel)) { cancel() }
                Action(stringResource(R.string.fit_skip)) { if (taps.size < all.length) taps.add(null) }
                if (at > 0) Action(stringResource(R.string.fit_undo)) { if (taps.isNotEmpty()) taps.removeAt(taps.lastIndex) }
            }
            ThumbBoard(standard,if (numeric) symbolPitch else pitch,null,true,
                taps.takeLast(minOf(pos,5)).filterNotNull(), tap = { if (taps.size < all.length) taps.add(it) },
                rejected = { retry = it }, lines = board)
        }
        return
    }
    // Practice is a draft. Replace aggregate samples only, retaining the
    // profile's controls, mode and edits. Raw points never leave this dialog.
    val proposed = remember(profile,at) {
        profile.copy().also { result ->
            result.clearSamples()
            taps.forEachIndexed { i,p ->
                if (p != null) result.sample(all[i],p.first,p.second,if (all[i] in thumbExtras) symbols else profile.rows)
            }
        }
    }
    // Show each point on the board it came from. The review stays available
    // until Apply or Cancel, and only the aggregates above are persisted.
    val letters = remember(at) { taps.indices.filter { all[it].isLetter() }.mapNotNull { taps[it] } }
    val marks = remember(at) { taps.indices.filter { all[it] in thumbExtras }.mapNotNull { taps[it] } }
    Column(Modifier.fillMaxWidth(),verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(stringResource(R.string.fit_guide,lines.size,lines.size),mod = Modifier.padding(horizontal = 12.dp))
        Label(stringResource(R.string.fit_reach),size = 14,muted = true,mod = Modifier.padding(horizontal = 12.dp))
        if (letters.isNotEmpty()) ThumbBoard(standard,pitch,null,false,letters)
        if (marks.isNotEmpty()) ThumbBoard(standard,symbolPitch,null,false,marks,lines = symbols)
    }
    Card {
        fun recorded(fit: ThumbFit) = fit.layout.samples.sumOf { fit.data.optInt("n$it") }
        fun practicedKeys(fit: ThumbFit) = fit.layout.samples.count { fit.data.optInt("n$it") > 0 }
        if (proposed.trained) {
            Entry(stringResource(R.string.fit_retake_counts,recorded(proposed),all.length,practicedKeys(proposed)))
        } else {
            Entry(stringResource(R.string.fit_retake_empty))
        }
        if (profile.trained) {
            Entry(stringResource(R.string.fit_retake_saved,recorded(profile),practicedKeys(profile)))
            if (proposed.trained) Entry(stringResource(R.string.fit_retake_effect))
            Entry(stringResource(R.string.fit_retake_keep),action = cancel)
        }
        if (proposed.trained) {
            val label = if (profile.trained) stringResource(R.string.fit_retake_replace)
                else stringResource(R.string.fit_save,target)
            Entry(label,action = { save(proposed) })
        }
        if (at > 0) Entry(stringResource(R.string.fit_undo),action = { taps.removeAt(taps.lastIndex) })
        if (!profile.trained) Entry(stringResource(R.string.fit_cancel_practice),action = cancel)
    }
}

private class Drag {
    var start = ThumbFit()
    var x = 0f
    var y = 0f
    var key: Char? = null
    var id = -1
    var width = 1f
    var height = 1f
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ThumbBoard(fit: ThumbFit, pitch: Float, focus: Char?, blank: Boolean, marks: List<Pair<Float,Float>>,
                       select: ((Char)->Unit)? = null, preview: (ThumbFit)->Unit = {}, save: (ThumbFit)->Unit = {},
                       tap: ((Pair<Float,Float>)->Unit)? = null, rejected: (String) -> Unit = {}, lines: List<String> = fit.rows) {
    // Adjust shows only explicit changes, never inferred boundaries.
    val rowHeights = remember(fit) { fit.heights() }
    val edges = remember(fit,lines) {
        lines.mapIndexed { i,line ->
            if (lines == fit.rows) fit.previewEdges(i) else {
                val start = if (i == 2) 1.5f else 0f
                FloatArray(line.length+1) { start + it*(10-2*start)/line.length }
            }
        }
    }
    val insets = remember(fit,lines) { lines.map { line -> line.map { fit.vertical(it) } } }
    val gap = KeyboardMetrics.GAP * fit.gap/100f
    val drag = remember { Drag() }
    val slop = androidx.compose.ui.platform.LocalViewConfiguration.current.touchSlop
    val key = colorResource(R.color.key).toArgb()
    val ink = colorResource(R.color.ink).toArgb()
    val accent = colorResource(R.color.accent).toArgb()
    val contrast = colorResource(R.color.accent_ink).toArgb()
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    val singleThumb=stringResource(R.string.fit_thumb_one)+" "
    val interrupted=stringResource(R.string.fit_tap_interrupted)+" "
    val noSlide=stringResource(R.string.fit_tap_no_slide)+" "
    val touch = if (select == null && tap == null) Modifier else Modifier.pointerInteropFilter { e ->
        if (drag.width <= 1f || drag.height <= 1f) return@pointerInteropFilter false
        val x = (e.x/drag.width*10).coerceIn(0f,10f)
        val y = (e.y/drag.height*3).coerceIn(0f,3f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                drag.id = e.getPointerId(0)
                drag.x = x; drag.y = y; drag.start = fit
                val row = when { y < rowHeights[0] -> 0; y < 3-rowHeights[2] -> 1; else -> 2 }
                val hit = edges[row].indexOfFirst { it > x }.let { if (it < 0) lines[row].length else it-1 }
                drag.key = if (row == 2 || row == 1 && fit.mode == 3) lines[row].getOrNull(hit)
                    else lines[row][hit.coerceIn(0,lines[row].lastIndex)]
                drag.key?.let { select?.invoke(it) }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                if (blank && drag.id >= 0) rejected(if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN)
                    singleThumb else interrupted)
                drag.id = -1; preview(drag.start)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_MOVE -> if (e.getPointerId(0) == drag.id) {
                val up = e.actionMasked == MotionEvent.ACTION_UP
                val distance = kotlin.math.hypot((x-drag.x)*drag.width/10,(y-drag.y)*drag.height/3)
                if (blank && up && distance <= slop*2) tap?.invoke(drag.x to drag.y)
                else if (blank && up) rejected(noSlide)
                else if (!blank && distance <= slop) preview(drag.start)
                else if (!blank) drag.key?.let { c ->
                    val next = drag.start.copy()
                    for ((axis,delta) in listOf("x" to x-drag.x,"y" to y-drag.y)) {
                        val k = "edit$axis$c"
                        next.data.put(k,(drag.start.data.optInt(k)+(100*delta).roundToInt()).coerceIn(-85,85))
                    }
                    if (up) {
                        if (listOf("editx$c","edity$c").any { next.data.optInt(it) != drag.start.data.optInt(it) })
                            save(next) else preview(drag.start)
                    } else preview(next)
                }
            }
        }
        true
    }
    val context = LocalContext.current
    val hand = if (HandColumn.reachable(context)) KeyLook(context).hand else Hand.Both
    val inset = with(androidx.compose.ui.platform.LocalDensity.current) { (context.resources.displayMetrics.widthPixels * HandColumn.SHARE).toDp() }
    Box(Modifier.fillMaxWidth().padding(start = if (hand == Hand.Right) inset else 0.dp,
        end = if (hand == Hand.Left) inset else 0.dp).padding(horizontal = KeyboardMetrics.SIDE.dp).height((pitch*3).dp)
        .background(colorResource(R.color.keyboard)).then(touch).drawBehind {
        drag.width = size.width; drag.height = size.height
        val w = size.width/10; val h = size.height/3
        val canvas = drawContext.canvas.nativeCanvas
        paint.style = Paint.Style.FILL
        paint.textSize = minOf(w*.56f,h*.48f)
        var y = 0f
        if (!blank) lines.forEachIndexed { r,line ->
            val edge = edges[r]
            val height = h*rowHeights[r]
            val pad = gap.dp.toPx()/2
            if (r == 2 || (r == 1 && fit.mode == 3)) {
                val swap = fit.data.optBoolean("swap")
                val controls = if (lines != fit.rows) listOf("= <", "⌫") else if (r == 1) listOf("変") else if (swap) listOf("⌫","⇧") else listOf("⇧","⌫")
                controls.forEachIndexed { index,label ->
                    val left = if (index == 0) 0f else edge.last()*w
                    val right = if (index == 0) edge.first()*w else size.width
                    paint.color = key
                    canvas.drawRoundRect(left+pad,y+pad,right-pad,y+height-pad,6.dp.toPx(),6.dp.toPx(),paint)
                    paint.color = ink
                    canvas.drawText(label,(left+right)/2,y+(height-paint.ascent()-paint.descent())/2,paint)
                }
            }
            line.forEachIndexed { i,c ->
                val (above,below) = insets[r][i]
                val top = y+above*height
                val bottom = y+height-below*height
                paint.color = if (c == focus) accent else key
                canvas.drawRoundRect(edge[i]*w+pad,top,edge[i+1]*w-pad,bottom,6.dp.toPx(),6.dp.toPx(),paint)
                paint.color = if (c == focus) contrast else ink
                canvas.drawText(c.toString(),(edge[i]+edge[i+1])*w/2,(top+bottom-paint.ascent()-paint.descent())/2,paint)
            }
            y += height
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.dp.toPx(); paint.color = accent
        if (blank) canvas.drawRoundRect(2f,2f,size.width-2f,size.height-2f,8.dp.toPx(),8.dp.toPx(),paint)
        marks.forEach { (x,y) ->
            paint.color = accent
            paint.alpha = if (blank) 255 else 175
            canvas.drawCircle(x*w,y*h,if (blank) 8.dp.toPx() else 4.dp.toPx(),paint)
            if (!blank) {
                paint.color = key
                paint.alpha = 175
                canvas.drawCircle(x*w,y*h,2.dp.toPx(),paint)
            }
        }
    })
}
