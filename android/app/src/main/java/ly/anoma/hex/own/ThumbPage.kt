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
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.KeySize
import ly.anoma.hex.keyboard.KeyRows
import ly.anoma.hex.typing.TypingPreferences
import kotlin.math.roundToInt

private val practice = listOf("the quick brown fox jumps over a lazy dog", "bring the blue jacket with you",
    "we can meet at the quiet cafe", "save six seats by the window", "12345 67890 @# &- () !?")

@Composable
internal fun ThumbPage(typing: TypingPreferences, onProfile: (String) -> Unit = {}) {
    val context = LocalContext.current
    val profiles = remember { ThumbProfiles(context) }
    var name by remember(profiles.revision) { mutableStateOf(profiles.active) }
    val defaultName = stringResource(R.string.fit_safe_name)
    val target = name.ifEmpty {
        generateSequence(1) { it + 1 }.map { if (it == 1) defaultName else "$defaultName $it" }
            .first { it !in profiles.names }
    }
    LaunchedEffect(name) { onProfile(name) }
    var training by remember { mutableStateOf(false) }
    var practiceMode by remember(target) { mutableIntStateOf(profiles.load(target).mode) }
    var adjusting by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val rows = KeySize.of(context.resources,typing.heightShare).rows
    val pitch = if (typing.numberRow) KeyRows.withNumberRow(rows,
        context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE).letters.pitch else rows.pitch
    val honey = KeyLook(context).honeycomb
    val layout = typing.pinnedLayout ?: ly.anoma.hex.speech.SpeechPreferences(context).spoken.layout
    if (honey || layout?.layoutCode != "en") {
        Card { Entry(stringResource(R.string.thumb_title), stringResource(if (honey) R.string.fit_conflict else R.string.need_english_fit), value = "") }
        if (name.isNotEmpty()) Card {
            Entry("Standard",name,action = { profiles.save("",profiles.load("")); name = "" })
        }
        return
    }
    if (training) {
        Dialog(onDismissRequest = { training = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding()) {
                val height = maxHeight
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(top = 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    val original = remember(target) { profiles.load(target) }
                    val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    val numbered = KeyRows.withNumberRow(rows,landscape)
                    val symbolPitch = if (typing.numberRow) (numbered.digits.pitch + 3*numbered.letters.pitch)/3 else rows.pitch
                    val bottomPitch = if (typing.numberRow && !landscape) KeyRows.bottom(rows).pitch else rows.pitch
                    val bottomInset = bottomPitch + if (landscape) KeyboardMetrics.BOTTOM_LANDSCAPE else KeyboardMetrics.BOTTOM
                    val symbols = if (typing.swiftKeyLayout) KeyboardLetters.swiftKeyNumbers() else KeyboardLetters.numbers()
                    Training(pitch,symbolPitch,bottomInset,symbols,original, { trained ->
                        profiles.save(target,trained)
                        name = target
                        training = false
                        finished = true
                    }, { training = false }, target)
                }
            }
        }
    }
    if (finished) {
        var trial by remember { mutableStateOf("") }
        Card {
            BasicTextField(trial,{ trial = it },Modifier.fillMaxWidth().padding(16.dp),
                textStyle = TextStyle(color = colorResource(R.color.ink), fontSize = 18.sp),
                decorationBox = { input -> Box { if (trial.isEmpty()) Label(stringResource(R.string.fit_try), muted = true); input() } })
            Entry(stringResource(R.string.fit_done),action = { finished = false })
        }
        return
    }
    Card {
        Available(practiceMode == 0, stringResource(R.string.fit_qwerty_only)) {
            Entry(stringResource(R.string.thumb_title),stringResource(R.string.fit_summary),
                value = stringResource(R.string.fit_start), action = { training = true })
        }
    }
    if (name.isNotEmpty() && practiceMode == 0 && typing.adaptiveTouch && typing.spatial && typing.autocorrect &&
        profiles.load(name).data.let { data -> thumbSamples.any { data.optInt("n$it") > 0 } }) {
        Label(FitEvidence.status(context,name),size = 13,muted = true,mod = Modifier.padding(horizontal = 12.dp))
    }
    val search = LocalSearchTarget.current
    var more by remember(search) { mutableStateOf(search == context.getString(R.string.fit_adjust) ||
        search == context.getString(R.string.fit_manage)) }
    Action(stringResource(if (more) R.string.fit_less else R.string.fit_more)) { more = !more }
    if (!more) return
    var open by remember { mutableStateOf(false) }
    Card {
        Entry(stringResource(R.string.fit_adjust), value = if (adjusting) "⌃" else "⌄", action = { adjusting = !adjusting })
        Rule()
        Entry(stringResource(R.string.fit_manage), value = name.ifEmpty { "Standard" },
            defaultLabel = "Standard", dropdown = true, action = { open = !open })
        if (!open) return@Card
        var draft by remember { mutableStateOf("") }
        fun select(next: String) { profiles.save(next, profiles.load(next)); name = next }
        for (profile in listOf("") + profiles.names) {
            Rule()
            ly.anoma.hex.ChoiceRow(profile.ifEmpty { "Standard" }, selected = profile == name, factory = profile.isEmpty()) { select(profile) }
        }
        BasicTextField(draft, { draft = it.take(24) }, singleLine = true,
            textStyle = TextStyle(color = colorResource(R.color.ink), fontSize = 17.sp),
            modifier = Modifier.fillMaxWidth().padding(16.dp), decorationBox = { field ->
                Box { if (draft.isEmpty()) Label("New profile name", muted = true); field() }
            })
        if (draft.isNotBlank() && draft.trim() !in profiles.names && !draft.trim().equals("Standard",true))
            Entry("Add profile", action = { select(draft.trim()); draft = "" })
    }
    if (!adjusting && !open) return
    key(target) {
        var fit by remember { mutableStateOf(profiles.load(target)) }
        val history = remember { mutableStateListOf<ThumbFit>() }
        var selected by remember { mutableStateOf<Char?>(null) }
        var reset by remember { mutableStateOf(false) }
        fun save(next: ThumbFit) {
            history.add(profiles.load(target))
            if (history.size > 24) history.removeAt(0)
            profiles.save(target,next)
            practiceMode = next.mode
            name = target
            fit = next
        }
        fun set(k: String, v: Any) = save(fit.copy().also { it.data.put(k,v) })
        if (open && name.isNotEmpty()) Card {
            listOf("QWERTY","ABC flick","かな flick","Romaji → かな").forEachIndexed { index, label ->
                ly.anoma.hex.ChoiceRow(label, selected = fit.mode == index, factory = index == 0) { set("mode",index) }
            }
            Entry("Switch layouts", stringResource(R.string.fit_switch))
            if (fit.mode == 1) Entry("Flick letters",stringResource(R.string.fit_flick))
            if (fit.mode >= 2) Entry("Convert with 変","Flick left for voicing or small kana, up for katakana, right for common kanji or down for ABC. Lift to apply. Tap 変 to return from ABC.")
            if (fit.mode == 2) Entry("Kana vowels","Tap for あ. Flick left, up, right or down for い, う, え or お in each row.")
            if (fit.mode == 3) Entry("Roman letters","Type syllables such as shi or kyo. Double n gives ん. Double the next consonant for っ.")
            Toggle("Hide letters","Keep the outlines and press feedback. Turn off to reveal labels.",fit.hidden) { set("hidden",it) }
            Toggle("Swap Shift and Delete","Move Delete to the left and Shift to the right.",fit.data.optBoolean("swap")) { set("swap",it) }
        }
        if (adjusting) {
            Action(stringResource(R.string.fit_done)) { adjusting = false }
            Label(stringResource(R.string.fit_drag),size = 14,muted = true)
            ThumbBoard(fit, pitch, selected, false, emptyList(), { selected = it }, { fit = it }, ::save)
            @Composable fun control(title: String, k: String, low: Int, high: Int, initial: Int, help: String) {
                val value = fit.number(k,initial,low,high)
                StepSlider(title,"$value%",value,low,high,5,initial,
                    { fit = fit.copy().also { next -> next.data.put(k,it) } }, { save(fit) }, detail = help)
            }
            Card {
                selected?.let { letter ->
                control("$letter width","editw$letter",60,150,100,"Widen this key by taking space from its neighbors.")
                control("$letter height","edith$letter",60,150,100,"Make the face taller and give its row more room.")
                }
                control(stringResource(R.string.fit_gap),"gap",25,175,100,"Higher leaves more space between faces. Taps in gaps still register.")
                if (fit.mode != 3) control(stringResource(R.string.fit_middle),"middle",85,110,100,"Stretch A through L toward the edges.")

                if (history.isNotEmpty()) Entry(stringResource(R.string.fit_undo_change),action = {
                    fit = history.removeAt(history.lastIndex)
                    profiles.save(target,fit)
                    practiceMode = fit.mode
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
                val minimum = fit.number("minimum",60,50,90)
                StepSlider("Minimum width","$minimum%",minimum,50,90,5,60,
                    { fit = fit.copy().also { next -> next.data.put("minimum",it) } }, { save(fit) },
                    detail = "Protect neighboring keys from shrinking.")
                Entry("Reset profile",action = { reset = true })
                if (reset) {
                    Entry("Erase training and adjustments for $name",action = { save(ThumbFit()); reset = false })
                    if (name in profiles.names.drop(3)) Entry("Delete $name and return to Standard",action = {
                        profiles.remove(name); name = ""
                    })
                    Entry("Cancel",action = { reset = false })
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
    val lines = remember { practice.map { it.filterNot(Char::isWhitespace) } }
    val all = remember { lines.joinToString("") }
    val standard = remember { ThumbFit() }
    val at = taps.size
    val c = all.getOrNull(at)
    if (c != null) {
        var pos = at
        var index = 0
        while (pos >= lines[index].length) { pos -= lines[index].length; index++ }
        val line = practice[index]
        val here = line.indices.filterNot { line[it].isWhitespace() }[pos]
        val numeric = c in thumbExtras
        val board = if (numeric) symbols else thumbRows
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
            Label(stringResource(R.string.fit_tap,c.toString()),size = 14, muted = true,mod = Modifier.padding(horizontal = 12.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Action(stringResource(R.string.fit_cancel)) { cancel() }
                Action(stringResource(R.string.fit_skip)) { if (taps.size < all.length) taps.add(null) }
                if (at > 0) Action(stringResource(R.string.fit_undo)) { if (taps.isNotEmpty()) taps.removeAt(taps.lastIndex) }
            }
            ThumbBoard(standard,if (numeric) symbolPitch else pitch,null,true,
                taps.takeLast(minOf(pos,5)).filterNotNull(), tap = { if (taps.size < all.length) taps.add(it) },lines = board)
        }
        return
    }
    // Practice is a draft. Replace aggregate samples only, retaining the
    // profile's controls, mode and edits. Raw points never leave this dialog.
    val proposed = remember(profile,at) {
        profile.copy().also { result ->
            result.clearSamples()
            taps.forEachIndexed { i,p ->
                if (p != null) result.sample(all[i],p.first,p.second,if (all[i] in thumbExtras) symbols else thumbRows)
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
        if (letters.isNotEmpty() || marks.isNotEmpty()) Entry(stringResource(R.string.fit_save,target),action = { save(proposed) })
        if (at > 0) Entry(stringResource(R.string.fit_undo),action = { taps.removeAt(taps.lastIndex) })
        Entry(stringResource(R.string.fit_cancel_practice),action = cancel)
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
                       tap: ((Pair<Float,Float>)->Unit)? = null, lines: List<String> = thumbRows) {
    // Adjust shows only explicit changes, never inferred boundaries.
    val rowHeights = remember(fit) { fit.heights() }
    val edges = remember(fit,lines) {
        lines.mapIndexed { i,line ->
            if (lines == thumbRows) fit.previewEdges(i) else {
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
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> { drag.id = -1; preview(drag.start) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_MOVE -> if (e.getPointerId(0) == drag.id) {
                val up = e.actionMasked == MotionEvent.ACTION_UP
                val distance = kotlin.math.hypot((x-drag.x)*drag.width/10,(y-drag.y)*drag.height/3)
                if (blank && up && distance <= slop*2) tap?.invoke(drag.x to drag.y)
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
                val controls = if (lines != thumbRows) listOf("= <", "⌫") else if (r == 1) listOf("変") else if (swap) listOf("⌫","⇧") else listOf("⇧","⌫")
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
