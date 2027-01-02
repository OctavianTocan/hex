package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import ly.anoma.hex.keyboard.InputConnectionTarget
import ly.anoma.hex.keyboard.KeyboardEngine
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.keyboard.KeyboardPage
import ly.anoma.hex.keyboard.KeyboardSurface
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.KeyRect
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences

/**
 * The keyboard's own engine, as it is compiled into the app, with every order of keys, strip taps, cursor moves, late cursor
 * reports and changes by the app, up to a number of steps. After each one the text must be what that step may make of it.
 */
internal class Typing(private val assets: File) {
    /** [prompt]: an app reports the cursor after every edit; otherwise only when a step says so, and when a finger or the app moved it. [plain]: nothing is corrected
     * and no space comes by itself, so the text has to be exactly what was typed. */
    class Way(val name: String, val prompt: Boolean, val plain: Boolean, val sdk: Int, val second: String?, val steps: List<Step>, val primary: String = "en")
    sealed interface Step
    data class Type(val text: String) : Step
    data class Mark(val text: String) : Step
    data class Tap(val slot: Int) : Step
    data class Go(val name: String, val to: (Field) -> Pair<Int, Int>?) : Step { override fun toString() = name }
    data class App(val name: String, val new: (String) -> String) : Step { override fun toString() = name }
    data class Pause(val ms: Long) : Step
    data class Say(val text: String) : Step
    data object Space : Step
    data object Delete : Step
    data object DeleteWord : Step
    data object Enter : Step
    data object Undo : Step
    data object Unsay : Step
    data object Hear : Step

    private val models = HashMap<String, TypingModel>()
    private val decoders = HashMap<String, SpatialDecoder>()
    internal fun decoder(language: String) = decoders.getOrPut(language) {
        SpatialDecoder(models.getOrPut(language) { TypingModel.file(File(assets, "typing/$language.hextm"), language) })
    }
    internal val grid = run {
        val rows = KeyboardLetters.rows("en")
        KeyGrid(buildMap {
            for ((row, letters) in rows.withIndex()) for ((i, c) in letters.withIndex())
                if (c.isLetter()) put(c, KeyPoint(((10 - letters.length) / 2.0 + i + 0.5) * 40.0, (row + 0.5) * 56.0))
        }, 40.0, 56.0, KeyRect(64.0, 212.0, 304.0, 257.0))
    }

    internal class Strip : KeyboardSurface {
        var bind: (String, Int) -> KeyboardEngine.SlotAction? = { _, _ -> null }
        var slots = arrayOfNulls<KeyboardEngine.SlotAction>(3)
        var items:List<Suggestion?> = emptyList();private set
        private var paintedNext:List<KeyboardEngine.SlotAction> = emptyList()
        /** A disposable synthetic surface. Fixtures opt in to an explicit paint witness. */
        fun paintNext(){
            paintedNext=listOf(1,0,2).mapNotNull{at->slots[at]?.takeIf{items.getOrNull(at)?.kind==Suggestion.Kind.Next&&it.valid()}}
        }
        override fun drawnNextWords()=paintedNext.filter{it in slots&&it.valid()}.map{it.text}

        /** The key that is ringed as the likely next one. */
        var next: Char? = null
        override fun nextLetter(letter: Char?) { next = letter }
        override fun showPage(page: KeyboardPage) {}
        override fun shown(slots: List<Suggestion?>, typed: String) {
            items=slots;paintedNext=emptyList()
            this.slots = Array(3) { i -> slots.getOrNull(i)?.let { bind(it.text, i + 1) } }
        }
        override fun undoDictation(shown: Boolean) {}
    }

    inner class Run(private val way: Way, start: String, caret: Int, kind: Int = SENTENCES,
                    private val options:Int=0,private val learning:(String,String)->Unit={_,_->},private val measured:()->Unit={},lessOftenWords:()->Set<String> = {emptySet()},set: TypingPreferences.() -> Unit = {}) {
        val field = Field(start, caret)
        private val ime = Ime(field)
        private val later = Later()
        val strip = Strip()
        private val prefs = TypingPreferences(Memory()).also {
            it.set()
            if (way.plain) { it.autocorrect = false; it.marksTakeFixSpace = false; it.marksKeepSpace = false; it.closingQuoteTakesSpace = false }
        }
        private var composed = false
        private val selectedLayout=Spoken.matching(way.primary) ?: Spoken.English
        val engine = KeyboardEngine(InputConnectionTarget(ime), prefs, { selectedLayout }, { selectedLayout.takeIf{it.hasModel}?.layoutCode }, ::decoder, clock = { later.now }, main = later,
            secondLanguage = { way.second }, wholeSentence = { !way.plain }, learnWord=learning,
            predictionSettings = { measured();error("Nothing is measured here") },lessOftenWords=lessOftenWords)
        /** Every text the field had so far, split at the cursor: what an undo may bring back. */
        private val had = arrayListOf(field.left to field.right)
        /** What the last key changed of a word that was there, as the text before that key. */
        private var changed: String? = null
        private var spacedAt = -10_000L

        init {
            engine.surface = strip
            strip.bind = { text, at -> engine.bindSuggestion(text, at) }
            engine.startInput(EditorInfo().apply {
                inputType = kind
                imeOptions=options
                initialSelStart = caret; initialSelEnd = caret
            })
            engine.configureTyping()
        }

        private fun hear() {
            val one = field.late.removeFirstOrNull() ?: return
            val was = composed
            composed = one.composeFrom in 0 until one.composeTo
            engine.hostComposition(one.composeFrom, one.composeTo)
            engine.updateSelection(one.oldFrom, one.oldTo, one.from, one.to)
            if (was && !composed && one.oldFrom == one.from && one.oldTo == one.to) engine.compositionEnded()
        }
        private fun settle() { while (way.prompt && field.late.isNotEmpty()) hear(); later.pass(later.now); while (way.prompt && field.late.isNotEmpty()) hear() }

        /** Actual host-fixture contact and swipe route for the independent fixed quality corpus.
         * Geometry is synthetic; it is not a physical touch or measured phone latency. */
        internal fun qualityTap(letter:Char, point:KeyPoint, keys:KeyGrid, held:Boolean=false){
            if(held){later.pass(later.now+prefs.holdKeysMillis);settle()}
            val shown=if(engine.uppercase)letter.uppercase()else letter.toString()
            if(letter=='\'')engine.quote(letter) else engine.letter(shown,point.x,point.y,keys,explicit=held)
            settle();later.pass(later.now+95L);settle()
        }
        internal fun qualityLiteralKey(key:Char){
            val shown=(if(engine.uppercase)ly.anoma.hex.speech.LetterCase.upper(key,selectedLayout.layoutCode)else key).toString()
            engine.letter(shown,0.0,0.0,grid);settle();later.pass(later.now+95L);settle()
        }
        internal fun qualityExplicit(text:String){
            // Same engine route as PlaneRows' held option; the literal layout does not use a model grid.
            engine.letter(text,0.0,0.0,grid,explicit=true);settle();later.pass(later.now+95L);settle()
        }
        internal fun qualityBoundary(mark:Boolean,keys:KeyGrid){
            if(mark)engine.type(".")else engine.space(grid=keys)
            settle();later.pass(later.now+180L);settle()
        }
        internal fun qualityGlide(xs:DoubleArray,ys:DoubleArray,ts:DoubleArray,keys:KeyGrid):List<String>{
            val swipe=engine.beginSwipe()?:return emptyList()
            val readings=swipe.read(xs,ys,ts,xs.size,keys,8)
            engine.endSwipe(readings);settle();later.pass(later.now+180L);settle()
            return readings
        }

        /** Takes [step]. Returns what is wrong with the outcome, null when nothing is, or "" when the step makes no sense here. */
        fun take(step: Step): String? {
            val text = field.text; val left = field.left; val right = field.right; val marked = field.marked
            val before = changed
            if (step != Space && step !is Pause && step != Hear) spacedAt = -10_000L
            var wrong: String? = null
            fun same(why: String) { if (field.text != text) wrong = why }
            when (step) {
                is Type -> for (letter in step.text) { wrong = wrong ?: letter(letter); later.pass(later.now + 90) }
                is Mark -> { if (step.text.length == 1 && step.text in "'\"") engine.quote(step.text[0]) else engine.type(step.text); settle(); wrong = mark(step.text, left, marked, right) }
                Space -> { engine.space(); settle(); wrong = mark(" ", left, marked, right) }
                Enter -> { engine.enter(); settle(); wrong = mark("\n", left, marked, right) }
                Delete -> { engine.delete(); settle(); wrong = deleted(left, marked, right, before) }
                // Where words can't be read, a held Delete goes on by letters.
                DeleteWord -> if (engine.deleteWord() >= 0) { settle(); wrong = wordDeleted(left, marked, right) } else { engine.delete(); settle(); wrong = deleted(left, marked, right, before) }
                Undo -> {
                    if (!engine.canUndoAutocorrection) return ""
                    engine.undoAutocorrection(); settle(); changed = null
                    if (field.text != text && !broughtBack(field.left, field.right)) wrong = "Undo made a text that never was"
                }
                is Tap -> {
                    val slot = strip.slots[step.slot] ?: return ""
                    val live = slot.valid()
                    slot.pick(); settle()
                    if (!live) same("A stale suggestion changed the text") else wrong = picked(slot.text, text, left, marked, right)
                }
                is Say -> { val ok = engine.insertDictation(step.text, "en"); settle(); wrong = if (ok) said(step.text, left, right) else { if (field.text != text) "A refused dictation changed the text" else null } }
                Unsay -> {
                    if (!engine.canUndoDictation) return ""
                    engine.undoDictation(); settle()
                    if (field.text != text && had.none { it.first + it.second == field.text }) wrong = "Undoing a dictation made a text that never was"
                }
                is Go -> { val (a, b) = step.to(field) ?: return ""; if (a == field.from && b == field.to) return ""; field.touch(a, b); while (field.late.isNotEmpty()) hear(); settle(); same("Moving the cursor changed the text"); changed = null }
                is App -> { val new = step.new(text); if (new == text) return ""; field.rewrite(new); while (field.late.isNotEmpty()) hear(); settle(); if (field.text != new) wrong = "The keyboard changed the app's own text by itself"; changed = null }
                is Pause -> { if (step.ms > 5_000) settle(); later.pass(later.now + step.ms); settle(); same("The text changed while nothing was done") }
                Hear -> { if (field.late.isEmpty()) return ""; hear(); later.pass(later.now); same("A cursor report changed the text") }
            }
            if (step != Hear && step !is Pause) later.pass(later.now + 120)
            if (field.marked.isEmpty() && (field.left to field.right) != had.last()) had += field.left to field.right
            if (wrong == null && field.from != field.to && step !is Go && step !is Pause && step != Hear) wrong = "Something is left selected"
            if (wrong == null && way.prompt && step !is Pause && (engine.selectionStart != field.from || engine.selectionEnd != field.to))
                wrong = "The engine thinks the cursor is at ${engine.selectionStart}, it is at ${field.from}"
            return wrong
        }

        private fun letter(letter: Char): String? {
            val left = field.left; val right = field.right
            val p = grid.centres.getValue(letter.lowercaseChar())
            val shown = if (engine.uppercase) letter.uppercase() else letter.toString()
            engine.letter(shown, p.x, p.y, grid); settle(); changed = null
            if (field.right != right) return "'$letter' changed what is after the cursor"
            val put = field.left.removePrefix(left).takeIf { field.left.startsWith(left) } ?: return "'$letter' changed the text before it"
            if (put != shown && (way.plain || put != " $shown")) return "'$letter' typed \"$put\""
            return null
        }

        /** The place in [text] where its last [count] words start. */
        private fun lastWords(text: String, count: Int): Int {
            var at = text.length
            repeat(count) { while (at > 0 && text[at - 1].isWhitespace()) at--; while (at > 0 && !text[at - 1].isWhitespace()) at-- }
            return at
        }

        private fun mark(key: String, left: String, marked: String, right: String): String? {
            changed = null
            if (field.right != right) return "'$key' changed what is after the cursor"
            val now = field.left
            if (way.plain) {
                val period = key == " " && marked.isEmpty() && left.length >= 2 && left.last() == ' ' && left[left.length - 2].isLetterOrDigit() &&
                    later.now - spacedAt <= 950
                spacedAt = if (key == " " && !period) later.now else -10_000L
                val want = if (period) left.dropLast(1) + ". " else left + key
                return if (now == want) null else "'$key' made \"$now\", not \"$want\""
            }
            if (key == " " && now == left) return null // the space a picked word already brought
            if (now.startsWith(left)) {
                val put = now.substring(left.length)
                if (put == key || put == "$key " && key in ".,!?;:" || put == " $key" && key.all(Char::isDigit)) return null
                // "Wa" becomes "Was": a correction like any other.
                if (put.firstOrNull()?.isLetter() != true) return "'$key' typed \"$put\""
            }
            // A full stop looks through its sentence, any other key at the last words.
            val keep = if (key in ".!?") left.trimEnd().dropLastWhile { it in ".!?" }.lastIndexOfAny(charArrayOf('.', '!', '?', '\n')).coerceAtLeast(0) else lastWords(left, 2)
            if (!now.startsWith(left.substring(0, keep))) return "'$key' changed an earlier part of the text: \"$left\" is \"$now\""
            if (key == " " && now == left.trimEnd() + ". ") return null
            val old = left.substring(keep).trimEnd(); val new = now.substring(keep).trimEnd().removeSuffix(key.trim()).trimEnd()
            if (old == new) return null // only spaces went or came
            changed = left
            if (!engine.canUndoAutocorrection) return "'$key' corrected \"$old\" to \"$new\" without a way back"
            return null
        }

        /** Whether the text was so before, but for a mark at its end that stays. */
        private fun broughtBack(left: String, right: String) = had.any { (a, b) -> b == right && (a == left || a.trimEnd() == left.trimEnd().trimEnd('.', ',', '!', '?').trimEnd()) }

        private fun deleted(left: String, marked: String, right: String, before: String?): String? {
            changed = null
            if (field.right != right) return "Delete changed what is after the cursor"
            val now = field.left
            if (marked.isNotEmpty()) return if (now == left) null else "Deleting a selection left \"$now\""
            if (left.isEmpty()) return if (now.isEmpty()) null else "Delete typed \"$now\""
            val one = java.text.BreakIterator.getCharacterInstance().let { it.setText(left); left.substring(0, it.preceding(left.length)) }
            if (before != null) {
                val rest = now.removePrefix(before.trimEnd()).takeIf { now.startsWith(before.trimEnd()) }
                return if (rest != null && rest.all { it in " .,!?" } && rest.length <= 2) null else "Delete after a correction left \"$now\", but \"$before\" was typed"
            }
            if (now == one || !way.plain && now == left) return null
            // "hello ." was typed as "hello. ": the first Delete puts the mark where it was typed.
            if (!way.plain && left.last() == ' ' && now == left.dropLast(2) + " " + left[left.length - 2]) return null
            if (!way.plain && (broughtBack(now, right) || now.trimEnd() == left.trimEnd().dropLast(1).trimEnd())) return null
            return "Delete made \"$now\" of \"$left\""
        }

        private fun wordDeleted(left: String, marked: String, right: String): String? {
            changed = null
            if (field.right != right) return "Deleting a word changed what is after the cursor"
            if (marked.isNotEmpty()) return if (field.text == left + marked + right) null else "Deleting a word changed a selection"
            val now = field.left
            if (!left.startsWith(now)) return "Deleting a word made \"$now\" of \"$left\""
            val gone = left.substring(now.length)
            return if (gone.trim().any(Char::isWhitespace)) "Deleting a word took \"$gone\"" else null
        }

        private fun picked(word: String, text: String, left: String, marked: String, right: String): String? {
            changed = null
            if (field.text == text) return null
            if (marked.isNotEmpty()) return "A pick changed selected text"
            fun part(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
            // The word that may go: around the cursor, or the one just before it.
            var end = left.length
            if (right.firstOrNull()?.let(::part) != true) while (end > 0 && left.length - end < 8 && !part(left[end - 1])) end--
            var start = end
            while (start > 0 && part(text[start - 1])) start--
            while (start < end && text[start] in "'’") start++
            var stop = end
            while (stop < text.length && part(text[stop])) stop++
            val gap = text.substring(stop, maxOf(stop, left.length))
            // "'teh|'": the closing quote isn't the word's.
            var bare = stop
            while (bare > end && text[bare - 1] in "'’") bare--
            val now = field.text
            // In place of that word, or added at the cursor.
            for ((a, b) in listOf(start to stop, start to bare, left.length to left.length)) {
                val head = text.substring(0, a); val tail = text.substring(b)
                if (!now.startsWith(head) || !now.endsWith(tail) || now.length < head.length + tail.length) continue
                val put = now.substring(head.length, now.length - tail.length)
                if (put.trim().equals(word, ignoreCase = false) && put.length - put.trim().length <= 2) return null
            }
            return "Picking \"$word\"$gap made \"$now\" of \"$text\""
        }

        private fun said(words: String, left: String, right: String): String? {
            changed = null
            val now = field.text
            if (!now.endsWith(right)) return "A dictation changed what is after the cursor"
            val kept = if (now.startsWith(left)) left else left.trimEnd()
            if (!now.startsWith(kept) || now.length < kept.length + right.length) return "A dictation changed the text before it: \"$now\""
            val put = now.substring(kept.length, now.length - right.length)
            return if (put.trim().trimEnd('.').equals(words.trim().trimEnd('.'), ignoreCase = true)) null else "\"$words\" went in as \"$put\""
        }
    }

    /** Every run of [depth] steps from [start]. Stops at the first broken rule and says how it came to it. */
    fun all(way: Way, depth: Int, start: String, caret: Int, part: Int, parts: Int): Long {
        Build.VERSION.SDK_INT = way.sdk
        var count = 0L
        val path = IntArray(depth)
        val steps = way.steps
        val found = LinkedHashMap<String, String>()
        while (true) {
            var bad = depth
            if ((path[0] * steps.size + path.getOrElse(1) { 0 }) % parts == part) {
                val run = Run(way, start, caret)
                // With late reports the same keys have to make the same text as with prompt ones.
                val twin = if (way.prompt) null else Run(Way(way.name, true, way.plain, way.sdk, way.second, way.steps), start, caret)
                var trail = "\"$start\""
                for (i in 0 until depth) {
                    val step = steps[path[i]]
                    var wrong = try { run.take(step) } catch (e: Exception) { "It crashed: $e at ${e.stackTrace.firstOrNull { "hex.keyboard" in it.className || "hex.typing" in it.className }}" }
                    if (twin != null && step != Hear && (wrong == null || wrong == "")) {
                        val other = twin.take(step)
                        // One of them may show no suggestion there yet, or one that is out of date and does nothing.
                        if (step is Tap && wrong == "") { bad = i; break }
                        if ((other == "") != (wrong == "") && !(step is Tap && run.field.text == twin.field.text)) wrong = "$step is only possible with ${if (wrong == "") "prompt" else "late"} reports"
                        else if (twin.field.text != run.field.text) wrong = "$step makes \"${run.field.text}\", with prompt reports \"${twin.field.text}\""
                    }
                    if (wrong == "") { bad = i; break }
                    val f = run.field
                    trail += "\n    $step  ->  \"${f.left}${if (f.marked.isEmpty()) "|" else "[" + f.marked + "]"}${f.right}\""
                    if (wrong != null) {
                        found.putIfAbsent(wrong.replace(Regex("\"[^\"]*\""), "\"…\"").replace(Regex("\\d+"), "#"), "$wrong\n    $trail")
                        bad = i; break
                    }
                }
                count++
            } else if (depth > 1) bad = 1
            // The next run: the same up to where this one ended, then the next step.
            var i = minOf(bad, depth - 1)
            for (j in i + 1 until depth) path[j] = 0
            while (i >= 0 && ++path[i] == steps.size) path[i--] = 0
            if (i < 0) break
        }
        for ((_, how) in found) println("BROKEN (${way.name}) $how\n")
        broken += found.size
        return count
    }
    var broken = 0

    companion object {
        const val SENTENCES = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        private val start = Go("cursor to the start") { 0 to 0 }
        private val end = Go("cursor to the end") { it.text.length to it.text.length }
        private val back = Go("cursor one back") { if (it.from > 0) it.from - 1 to it.from - 1 else null }
        private val select = Go("select the last word") { f -> f.text.trimEnd().let { t -> t.lastIndexOf(' ').let { a -> if (t.isEmpty()) null else a + 1 to t.length } } }
        val exact = listOf(Type("a"), Type("teh"), Space, Mark("."), Mark(","), Mark("'"), Delete, Enter, back, select, Pause(1500))
        val real = listOf(Type("teh"), Type("dont"), Type("wa"), Space, Mark("."), Mark(","), Mark("'"), Mark("4"), Delete, DeleteWord, Enter, Undo, Tap(0), Tap(1), Tap(2), Say("Hello there."),
            Unsay, back, start, end, select, App("the app empties the field") { "" }, App("the app writes its own text") { "Seen by teh" }, Pause(1500))

        @JvmStatic fun main(args: Array<String>) {
            val (assets, depth, part, parts) = args
            val typing = Typing(File(assets))
            val ways = listOf(
                Way("exactly what is typed", true, true, 36, null, exact),
                Way("exactly what is typed, before Android 14", true, true, 33, null, exact),
                Way("as the app is set up", true, false, 36, null, real),
                Way("as the app is set up, before Android 14", true, false, 33, null, real),
                Way("two languages", true, false, 36, "es", real),
                Way("late cursor reports", false, false, 36, null, real + Hear))
            var runs = 0L
            for (way in ways) for ((text, caret) in listOf("" to 0, "see you soon" to 8)) {
                val began = System.nanoTime()
                val n = typing.all(way, depth.toInt(), text, caret, part.toInt(), parts.toInt())
                runs += n
                println("${way.name}, from \"$text\": $n runs, ${(System.nanoTime() - began) / 1_000_000} ms")
            }
            println("$runs runs, ${typing.broken} broken")
            kotlin.system.exitProcess(if (typing.broken == 0) 0 else 1)
        }
    }
}
