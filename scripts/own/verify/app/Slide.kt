package ly.anoma.hex.verify

import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import java.text.BreakIterator
import ly.anoma.hex.keyboard.DeleteSlide
import ly.anoma.hex.keyboard.DeleteDrag
import ly.anoma.hex.keyboard.FieldWipe
import ly.anoma.hex.keyboard.WipeTravel
import ly.anoma.hex.keyboard.InputConnectionTarget
import ly.anoma.hex.keyboard.KeyboardEngine
import ly.anoma.hex.keyboard.PillPlacement
import ly.anoma.hex.keyboard.TrackScale
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences

/** Hold and slide to delete, on the app's own engine: every order of holding, sliding, lifting, late cursor reports, another field
 * in front and changes by the app. The few lines of DeletePress that join them to the finger are written again in [Run]. */
internal object Slide {
    private lateinit var words: SpatialDecoder
    private var broken = 0
    private val said = HashSet<String>()
    private fun wrong(what: String, how: String) { broken++; if (said.add(what)) println("BROKEN $what\n$how\n") }

    private class Run(texts: List<String>, private val kind: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                      private val options: Int = 0, var privateNow: Boolean = false) {
        val fields = texts.map { Field(it) }
        var front = 0
        val field get() = fields[front]
        private val ime = Ime(field)
        private val target = InputConnectionTarget(ime)
        private val engine = KeyboardEngine(target, TypingPreferences(Memory()).also { it.autocorrect = false; it.swipeClear = true }, { Spoken.English }, { "en" }, { words },
            clock = { 0L }, main = Later(), privately = { privateNow }, predictionSettings = { error("Nothing is measured here") })
        var track: DeleteSlide? = null
        /** Where the cursor was when Delete was held, and whether anybody else has touched anything since. */
        var held = -1; var heldIn = 0; var alone = true

        init { start() }
        private fun start() = engine.startInput(EditorInfo().apply {
            inputType = kind; imeOptions = options; initialSelStart = field.from; initialSelEnd = field.to
        })
        fun wipe() = engine.previewFieldWipe()
        fun marked() = track?.let(engine::deleteMarked) == true
        fun hold(): Boolean {
            if (track != null) return false
            track = engine.deleteTrack() ?: return false
            held = field.from; heldIn = front; alone = field.late.isEmpty()
            return true
        }
        fun close(lift: Boolean) { val open = track!!; track = null; if (lift) { if (open.words > 0) engine.deleteMarked(open) } else open.select(0) }
        fun hear(): Boolean {
            val one = field.late.removeFirstOrNull() ?: return false
            engine.hostComposition(one.composeFrom, one.composeTo)
            engine.updateSelection(one.oldFrom, one.oldTo, one.from, one.to)
            if (track?.owns(one.from, one.to) == false) track = null
            return true
        }
        fun other() {
            // Android no longer tells of the field that is gone.
            field.late.clear()
            engine.leave(); front = 1 - front; ime.field = field; field.late.clear(); start(); alone = false
        }
    }

    private val steps = listOf<Pair<String, (Run) -> Boolean>>(
        "hold Delete" to { it.hold() },
        "slide to 0" to { it.slide(0) }, "slide to 1" to { it.slide(1) }, "slide to 2" to { it.slide(2) }, "slide to all" to { it.slide(99) },
        "lift" to { if (it.track == null) false else { it.close(true); true } },
        "cancel, or a second finger" to { if (it.track == null) false else { it.close(false); true } },
        "a report" to { it.hear() },
        "another field" to { it.other(); true },
        "the app writes at the end" to { run -> run.alone = false; run.field.rewrite(run.field.text + "x"); true },
        "the app writes in front" to { run -> val f = run.field; run.alone = false; val a = f.from; val b = f.to; f.rewrite("Z" + f.text); f.touch(a + 1, b + 1); true },
        "the app changes a letter" to { run -> val f = run.field; if (f.text.isEmpty()) false else { run.alone = false; val a = f.from; val b = f.to; f.rewrite(f.text.dropLast(1) + "q"); f.touch(a, b); true } },
        "the app empties the field" to { run -> run.alone = false; run.field.rewrite(""); true },
        "a finger moves the cursor" to { run -> if (run.field.from == 0 && run.field.to == 0) false else { run.alone = false; run.field.touch(0); true } },
    )
    private fun Run.slide(mark: Int): Boolean = track?.select(mark) == true

    private fun gestures(depth: Int, texts: List<String>): Int {
        val path = IntArray(depth)
        var count = 0
        while (true) {
            val run = Run(texts); var bad = depth; var trail = "    \"${texts[0]}\", and \"${texts[1]}\" behind it"
            for (i in 0 until depth) {
                val (name, take) = steps[path[i]]
                val text = run.fields.map { it.text }; val marked = run.field.marked; val left = run.field.left; val right = run.field.right
                val shows = run.track?.marked.orEmpty(); val open = run.track != null; val alone = run.alone
                if (!take(run)) { bad = i; break }
                trail += "\n    $name  ->  \"${run.field.left}[${run.field.marked}]${run.field.right}\"" + if (run.track == null) "" else ", marked \"${run.track!!.marked}\""
                val now = run.fields.map { it.text }
                var why: String? = null
                if (name == "lift") {
                    val went = now[run.front] != text[run.front]
                    if (now[1 - run.front] != text[1 - run.front]) why = "Lifting changed a field that isn't in front"
                    else if (went && (now[run.front] != left + right || marked != shows || marked.isEmpty())) why = "Lifting deleted something that wasn't marked"
                    else if (!went && alone && shows.isNotEmpty()) why = "Lifting deleted nothing"
                } else if (name != "another field" && !name.startsWith("the app") && now != text) why = "\"$name\" changed the text"
                if (why == null && open && run.track == null && alone) {
                    if (name == "a report") why = "Our own selection closed the track"
                    else if (run.field.from != run.field.to) why = "Something is left selected"
                    else if (name.startsWith("cancel") && run.field.from != run.held) why = "The cursor isn't back where it was"
                }
                if (why == null && run.track != null && alone && run.alone && run.field.marked != run.track!!.marked) why = "The field has something else selected than is shown"
                if (why != null) { wrong(why, trail); bad = i; break }
            }
            count++
            var i = minOf(bad, depth - 1)
            for (j in i + 1 until depth) path[j] = 0
            while (i >= 0 && ++path[i] == steps.size) path[i--] = 0
            if (i < 0) return count
        }
    }

    /** Each mark ends between two characters as people see them: the last ones one by one, then whole words, up to the beginning. */
    private fun lengths(): Int {
        val pieces = listOf("a", "B", " ", ".", "'", "e\u0301", "👍🏽", "👨‍👩‍👧", "🇪🇸", "\n", "한", "\u200d")
        var count = 0
        fun one(text: String) {
            for (cut in listOf(false, true)) {
                count++
                val got = DeleteSlide.trackLengths(text, cut).toList()
                val at = BreakIterator.getCharacterInstance().apply { setText(text) }
                val ends = generateSequence(at.last()) { at.previous().takeIf { it != BreakIterator.DONE } }.drop(1).map { text.length - it }.toList()
                val how = "    \"$text\"${if (cut) ", cut off" else ""}: $got"
                if (got != got.sorted().distinct()) wrong("Marks don't go on", how)
                if (!ends.containsAll(got)) wrong("A mark ends inside a character", how)
                val letters = ends.take(DeleteSlide.LETTERS).filter { !cut || it != text.length }
                if (got.take(letters.size) != letters) wrong("The first marks aren't one character each", how)
                if (cut && text.length in got) wrong("A mark reaches text that isn't all there", how)
                if (!cut && text.isNotEmpty() && got.lastOrNull() != text.length) wrong("The marks don't reach the beginning", how)
                for ((a, b) in got.drop(letters.size).zipWithNext()) {
                    val word = text.substring(text.length - b, text.length - a)
                    if (word.trim().isEmpty() && b != text.length) wrong("A word's mark holds only spaces", how)
                    if (text.length - b > 0 && text[text.length - b - 1].isLetter() && word.first().isLetter()) wrong("A mark cuts a word", how)
                }
            }
        }
        fun all(depth: Int, text: String, end: String) { one(text + end); if (depth > 0) for (piece in pieces) all(depth - 1, text + piece, end) }
        all(5, "", ""); all(4, "", "one two three four five six"); all(4, "", "a".repeat(24)); all(4, "one two ", " " + "a".repeat(23))
        return count
    }

    /** The mark under the finger for every place it can be, wherever it came from. */
    private fun scale(): Int {
        var count = 0
        for (dp in TrackScale.MIN..TrackScale.MAX) for (density in listOf(1.5f, 2.625f, 3f, 4f)) {
            val step = dp * density; val scale = TrackScale(step)
            for (was in 0..40) {
                var before = -1
                for (tenth in 0..12_000) {
                    count++
                    val at = tenth / 10f
                    val mark = scale.mark(at, was)
                    if (mark < before) wrong("A finger further on marks less", "    $dp dp, $density, $at from $was")
                    before = mark
                    if (scale.distance(mark) > at + step * TrackScale.WORD * 0.26f || scale.distance(mark + 1) < at - 0.01f) wrong("The mark isn't under the finger", "    $dp dp, $density, $at from $was: $mark")
                    if (scale.mark(at, mark) != mark) wrong("A finger that rests changes its mark", "    $dp dp, $density, $at from $was: $mark")
                }
            }
            if (scale.mark(-5f, 3) != 0) wrong("Behind the key something is marked", "    $dp dp")
            for (mark in 0..60) if (scale.mark(scale.distance(mark) + 0.01f, 0) != mark) wrong("A mark can't be reached", "    $dp dp, $density, $mark")
        }
        return count
    }

    /** Exercise the compiled production preview/commit closure, including a real InputConnectionTarget.
     * Each release/cancel/owner change is checked on both Android write paths. The fake editor models the
     * platform contract, not arbitrary OEM callbacks. No stale change is allowed to overwrite a host edit. */
    private fun wipes(): Int {
        var count = 0
        val oldSdk = android.os.Build.VERSION.SDK_INT
        try {
            for (sdk in listOf(33, 36)) {
                android.os.Build.VERSION.SDK_INT = sdk
                for (text in listOf("two words", "a\nb", "niño 👩🏽‍🚀", "x".repeat(16384))) for (action in 0..7) {
                    val r = Run(listOf(text, "different field")); val wipe = r.wipe()
                    val label = "sdk=$sdk length=${text.length} action=$action"
                    if (wipe == null) { wrong("Could not preview an eligible field", label); continue }
                    var expected = text
                    when (action) {
                        1 -> r.field.touch(0) // cursor moved; newer report has not reached the engine
                        2 -> r.field.touch(0, 1)
                        3 -> { expected = text + "!"; r.field.rewrite(expected) }
                        4 -> r.other()
                        5 -> r.privateNow = true // opt-out between arm and lift
                        6 -> { /* cancelled: never invoke the closure */ }
                    }
                    val result = action != 6 && wipe()
                    val allowed = action == 0 || action == 7
                    if (result != allowed || r.fields[0].text != (if (allowed) "" else expected) || r.fields[1].text != "different field")
                        wrong("A whole-field wipe was accepted or refused incorrectly", label)
                    if (action == 7 && wipe()) wrong("One arm cleared the field twice", label)
                    count++
                }
                val pw = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                val uri = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                val denied = listOf(Run(listOf(""), kind = InputType.TYPE_CLASS_TEXT), Run(listOf("word"), kind = pw),
                    Run(listOf("word"), kind = uri), Run(listOf("word"), kind = InputType.TYPE_NULL),
                    Run(listOf("word"), options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING),
                    Run(listOf("word"), privateNow = true), Run(listOf("x".repeat(16385))))
                for (r in denied) {
                    if (r.wipe() != null) wrong("A protected, blank or incomplete field offered a wipe", "sdk=$sdk"); count++
                }
                for (extract in listOf(true,false)) for (offset in listOf(true,false)) for (at in listOf(0,3,7)) {
                    val r=Run(listOf("one two", "other"));r.field.touch(at);r.hear()
                    r.field.extractAvailable=extract;r.field.surroundOffsetKnown=offset
                    val wipe=r.wipe();val eligible=extract||offset
                    if ((wipe != null)!=eligible || r.field.writes!=0) wrong("A complete located alternative was refused or preview edited", "sdk=$sdk extract=$extract offset=$offset at=$at")
                    if(wipe!=null && (!wipe() || r.field.text.isNotEmpty() || r.field.writes!=1 || wipe())) wrong("A located draft was not cleared exactly once", "sdk=$sdk at=$at")
                    if(wipe==null && r.field.text!="one two") wrong("Unknown location touched the draft", "sdk=$sdk")
                    count++
                }
                // The side mark may have reported its selection while the restored anchor has not reported yet.
                // The actual live caret/draft, not delayed IME bookkeeping, decides an armed vertical release.
                val cross=Run(listOf("one two", "other"));cross.field.extractAvailable=false
                val armed=cross.wipe()!!;check(cross.hold());check(cross.track!!.select(1));cross.hear();check(cross.track!!.select(0))
                if(cross.field.writes!=0 || cross.field.from!=7 || cross.field.to!=7 || !armed() || cross.field.text.isNotEmpty() || cross.fields[1].text!="other") wrong("Restored horizontal anchor refused a valid upward lift", "sdk=$sdk")
                count++
                val duplicate=Run(listOf("cat cat"));check(duplicate.hold());check(duplicate.track!!.select(1));duplicate.field.touch(2,3)
                if(duplicate.marked() || duplicate.field.text!="cat cat") wrong("Same marked letters at a different absolute selection were deleted", "sdk=$sdk")
                count++
                for (privateNow in listOf(true,false)) {
                    val r=Run(listOf("private sample"), options=if(privateNow)0 else EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, privateNow=privateNow)
                    val reads=r.field.snapshotsRead
                    if(r.wipe()!=null || r.field.snapshotsRead!=reads || r.field.writes!=0) wrong("Protected wipe inspected the draft", "sdk=$sdk private=$privateNow")
                    count++
                }
            }
        } finally { android.os.Build.VERSION.SDK_INT = oldSdk }
        return count
    }

    /** The exact direction kernel can be steered across either axis, restored through neutral, and never becomes a tap again. */
    private fun axes(): Int {
        val directions=listOf(0f to 0f,120f to 0f,0f to 120f,100f to 95f,-120f to 0f,0f to -120f)
        var cases=0
        for(way in listOf(-1,1)) for(side in listOf(false,true)) for(up in listOf(false,true)) for(trace in 0 until 46656) {
            var code=trace;val drag=DeleteDrag();var ever=false
            repeat(6) {
                val (sideDistance,rise)=directions[code%6];code/=6
                val axis=drag.move(sideDistance*way,rise,way,15f,20f,side,up)
                when {
                    sideDistance==120f && rise==0f -> check(axis==(if(side)DeleteDrag.Axis.Side else DeleteDrag.Axis.Neutral))
                    sideDistance==0f && rise==120f -> check(axis==(if(up)DeleteDrag.Axis.Up else DeleteDrag.Axis.Neutral))
                    sideDistance==0f && rise==0f || sideDistance<0 || rise<0 -> check(axis==DeleteDrag.Axis.Neutral)
                }
                ever=ever||axis!=DeleteDrag.Axis.Neutral
                check(drag.engaged==ever)
                check(axis!=DeleteDrag.Axis.Side||side);check(axis!=DeleteDrag.Axis.Up||up)
                cases++
            }
        }
        var writes=0;val attempt=FieldWipe(4){writes++;true};check(attempt.owns(4,4)&&!attempt.owns(3,4));check(writes==0);check(attempt()&&!attempt()&&writes==1)
        for (d in listOf(1f,1.5f,2f,3f,4f)) for (top in 0..1000 step 5) for (height in 20..200 step 10) for(y in 0..height step 5) {
            val travel=WipeTravel.at(top.toFloat(),height.toFloat(),d,y.toFloat())
            check(travel.top<=top+height/2f && travel.top>=0 && travel.distance>=1)
            check(kotlin.math.abs(travel.distance-maxOf(1f,top+y-travel.top))<.001f)
            cases++
        }
        return cases
    }

    /** Execute the shipped geometry and tokenizer, not copies of them. Repeat across fold, display, width and drag
     * extremes; every endpoint must stay on-screen and no resize may change the pill's height. */
    private fun placementAndWords(): Int {
        var count=0
        for (width in listOf(108,150,188,270,500,1080)) for (height in listOf(54,118,900,1440))
            for (bar in listOf(54,104).filter { it<=height }) for (x in -200..1400 step 41) for(y in -150..1600 step 97)
                for(w in -80..1400 step 59) {
                    val a=PillPlacement.Area(9,24,width,height)
                    val b=PillPlacement.place(a,bar,188,x.toFloat(),y.toFloat(),w.toFloat()).fit(a,bar,188)
                    if(b.x<a.x || b.y<a.y || b.w !in minOf(188,width)..width || b.x+b.w>a.x+width ||
                        b.y+b.h>a.y+height || b.h!=bar) wrong("Floating pill escaped its available area","    $a, $b")
                    count++
                }
        val choices = listOf("we", "don't", "acción", "can’t", "cafe\u0301", "OK", "中国", "🔥", "😎", ".", " ", "\n")
        for (first in choices) for (middle in choices) for (last in choices) for (cut in listOf(false,true)) {
            val text=first+middle+last
            val stops=DeleteSlide.wordTrack(text,cut)
            if(stops.toList()!=stops.distinct().sorted() || stops.any { it !in 1..text.length || cut && it==text.length }) wrong("Skipped or out-of-range word snap","    $text $cut")
            if(!cut && stops.lastOrNull()!=text.length) wrong("Whole beginning unreachable","    $text")
            for(n in stops) {
                val at=text.length-n
                if(at>0 && text[at-1].isLetter() && text[at].isLetter() &&
                    Character.UnicodeScript.of(text[at-1].code)==Character.UnicodeScript.LATIN && Character.UnicodeScript.of(text[at].code)==Character.UnicodeScript.LATIN)
                    wrong("Snapped inside Latin word","    $text at $at")
            }
            count++
        }
        for ((text, expected) in mapOf("中国don't" to listOf(5,6,7), "abc def" to listOf(3,4,7),
            "don't" to listOf(5), "d’été" to listOf(5), "I’m" to listOf(3), "mi🇪🇸" to null)) {
            if(expected!=null && DeleteSlide.wordTrack(text,false).toList()!=expected) wrong("Unexpected word snap", text)
        }
        return count
    }

    @JvmStatic fun main(args: Array<String>) {
        words = SpatialDecoder(TypingModel.file(File(args[0], "typing/en.hextm"), "en"))
        println("${placementAndWords()} floating geometry and mixed-language word-snap cases")
        println("${wipes()} whole-field release, complete alternate snapshots, restored anchor and stale-owner cases on API 33 and 36")
        println("${axes()} actual direction/neutral lifecycle transitions")
        println("${scale()} places of the finger")
        println("${lengths()} texts")
        println("${gestures(args[1].toInt(), listOf("a cat", "hi"))} gestures")
        println("${gestures(args[1].toInt(), listOf("👍🏽 ok", ""))} gestures")
        println("$broken broken")
        kotlin.system.exitProcess(if (broken == 0) 0 else 1)
    }
}
