package ly.anoma.hex.keyboard

import android.os.Handler
import ly.anoma.hex.own.Crashes.guard
import ly.anoma.hex.typing.TypingWord

internal interface PredictionEditor {
    val word: TypingWord?
    val edits: Int
    val hardwareTyping: Boolean
    val swiping: Boolean
    val attached: Boolean
    fun measurementSettings(): ly.anoma.hex.own.PredictionSettings?
    val previewsAllowed: Boolean
    val canPreviewInEditor: Boolean
    fun atEnd(): Boolean
    fun before(): String
    fun predictionDraft(length: Int = ly.anoma.hex.own.PredictionWindow.DRAFT): String?
    fun smartWord(text: String): String
    fun chooseSuggestion(text: String): Boolean
    fun appendPrediction(text: String): Boolean
}

/** Read the live generation on every callback. Only the editor may commit an accepted suggestion. */
internal class PredictionSession(private val main: Handler?, private val editor: PredictionEditor) {
    internal fun completion(typed: String, suffix: String): (() -> Boolean)? {
        val w = editor.word ?: return null
        if (typed.length < 2 || typed != w.token || !editor.hardwareTyping || editor.swiping || !editor.atEnd() ||
            w.knows(typed) || w.twin?.knows(typed) == true) return null
        val start = editor.before()
        if (!start.endsWith(typed)) return null
        val generation = editor.edits
        return {
            if (generation == editor.edits && w === editor.word && w.token == typed && editor.hardwareTyping && !editor.swiping &&
                editor.atEnd() && editor.before() == start) editor.chooseSuggestion(typed + suffix) else false
        }
    }

    /** A letter inside an already validated phrase simply moves the ink boundary.
     * Require the same immediate draft, and yield to Space at any real word. */
    internal fun following(typed: String, rest: String, required: String = typed): (() -> Boolean)? {
        val w = editor.word ?: return null
        if (!editor.hardwareTyping || editor.swiping || typed != w.token || !editor.canPreviewInEditor || rest.isBlank()) return null
        if (typed.isNotEmpty() && !rest.startsWith(' ') && (w.knows(typed) || w.twin?.knows(typed) == true)) return null
        val start = editor.predictionDraft()?.takeIf { it.endsWith(required) } ?: return null
        val generation = editor.edits
        return {
            generation == editor.edits && w === editor.word && w.token == typed && editor.hardwareTyping && !editor.swiping &&
                editor.predictionDraft() == start && editor.appendPrediction(rest)
        }
    }

    /** A partial phrase only appends the remaining text. Never replace or learn the typed prefix. */
    internal fun predictSuffix(run: PredictionRun?, starters: Boolean, typed: String, limit: Int, threshold: Int, showAfter: Long, carry: String?, current: () -> Boolean,
                               ready: (String, () -> Boolean) -> Unit): Boolean {
        fun reject(reason:String):Boolean{run?.ineligible(reason);return false}
        val w = editor.word ?: return reject("no word")
        if (!editor.hardwareTyping || typed != w.token || typed.length !in 1..16 || editor.swiping) return reject("prefix unavailable")
        if(w.knows(typed)||w.twin?.knows(typed)==true)return reject("already known")
        val model = w.decoder.model
        val net = model.sentence ?: return reject("model unavailable")
        if (model.language !in ly.anoma.hex.own.Sentence.KNOWN) return reject("unsupported language")
        val start = editor.predictionDraft() ?: return reject("editor draft unavailable")
        if (!start.endsWith(typed)) return reject("editor moved")
        val prefix = start.dropLast(typed.length)
        val opener = prefix.isBlank() || prefix.endsWith('\n') || prefix.trimEnd().lastOrNull() in listOf('.', '!', '?')
        if (opener && !starters || prefix.isNotEmpty() && !prefix.last().isWhitespace()) return reject("sentence boundary")
        run?.start(if(opener)"First words" else "h4x Context")
        val generation = editor.edits
        val swears = w.suggestSwearWords
        fun valid() = editor.edits == generation && editor.word === w && w.token == typed && editor.hardwareTyping &&
            !editor.swiping && w.suggestSwearWords == swears && editor.predictionDraft() == start
        val sent = android.os.SystemClock.elapsedRealtime()
        net.enqueue {
            if (editor.edits != generation || !current()) return@enqueue
            val queued = android.os.SystemClock.elapsedRealtime()
            val suffix = guard("phrase suffix", null) { net.suffix(prefix, typed, limit, threshold, swears, carry,{editor.edits==generation&&current()},run?.phraseProbe) }
            if(!current()||editor.edits!=generation)return@enqueue
            run?.response(if (opener) "First words" else "h4x Context", if (suffix == null) "miss" else "candidate", queued - sent)
            main?.postAtTime({
                if (current() && valid()) {
                    val text = suffix?.let { editor.smartWord(if (w.addsCapitals) it else it.lowercase()) }.orEmpty()
                    ready(text) { text.isNotEmpty() && valid() && editor.appendPrediction(text) }
                }
            }, maxOf(showAfter, android.os.SystemClock.uptimeMillis()))
        }
        return true
    }

    internal fun measurePrediction(): PredictionRun? {
        val session = ly.anoma.hex.own.KeyboardStats.consent ?: return null
        if (!editor.hardwareTyping || !editor.previewsAllowed) return null
        return PredictionRun(session, editor.word?.decoder?.model?.language ?: return null,
            editor.measurementSettings() ?: return null)
    }

    internal fun restToken(): String? {
        val w = editor.word ?: return null
        if (!editor.hardwareTyping || editor.swiping || !editor.atEnd()) return null
        return w.token
    }

    internal fun completedToken(typed: String): Boolean {
        val w = editor.word ?: return false
        return typed.isNotEmpty() && editor.hardwareTyping && !editor.swiping && editor.canPreviewInEditor &&
            typed == w.token && w.knows(typed)
    }

    internal var phraseProvider = ""
        private set
    internal fun predictPhrase(run: PredictionRun?, limit: Int, threshold: Int, choice: Int, starters: Boolean,
                               showAfter: Long, completed: String, current: () -> Boolean, ready: (String, () -> Boolean) -> Unit) {
        fun reject(reason:String){run?.ineligible(reason)}
        val w = editor.word ?: return reject("no word")
        val model = w.decoder.model
        if (!editor.hardwareTyping || !editor.previewsAllowed || w.token != completed || editor.swiping) return reject("editor unavailable")
        if(model.language !in ly.anoma.hex.own.Sentence.KNOWN)return reject("unsupported language")
        val net = model.sentence
        val reach = net?.windowSize() ?: ly.anoma.hex.own.PredictionWindow.DRAFT
        val start = editor.predictionDraft(reach) ?: return reject("editor draft unavailable")
        val generation = editor.edits
        val swears = w.suggestSwearWords
        fun valid() = generation == editor.edits && w === editor.word && editor.attached && editor.hardwareTyping && !editor.swiping &&
            w.token == completed && editor.predictionDraft(reach) == start && w.suggestSwearWords == swears
        val trim = start.trimEnd()
        val opening = trim.isEmpty() || start.endsWith('\n') || trim.last() in ".!?"
        // An existing draft can end in a completed word without a trailing space.
        val bare = !opening && start.last().isLetter()
        if (completed.isNotEmpty() && (!bare || !start.endsWith(completed) || !completedToken(completed))) return reject("completed token unavailable")
        if (!opening && (!bare && !start.last().isWhitespace() || start.none(Char::isLetter) || net == null)) return reject("context unavailable")
        if (bare && (!editor.canPreviewInEditor || !TypingWord.endsBareWord(start))) return reject("bare word unavailable")
        // A reopened draft has no live typing token. A partial word at its end
        // should be completed in place, without inventing a leading space.
        if (bare && completed.isEmpty() && choice == 0 && net != null) {
            val partial = TypingWord.previousWord(start)
            if (partial.length in 1..16 && !w.knows(partial) && w.twin?.knows(partial) != true) {
                val before = start.dropLast(partial.length)
                if (before.isNotEmpty() && !before.last().isWhitespace()) return reject("word boundary")
                val initial = before.isBlank() || before.endsWith('\n') || before.trimEnd().lastOrNull() in listOf('.', '!', '?')
                if (initial && !starters) return reject("starters disabled")
                run?.start("h4x Context")
                val sent=android.os.SystemClock.elapsedRealtime()
                net.enqueue {
                    if (!current() || editor.edits != generation) return@enqueue
                    val waited=android.os.SystemClock.elapsedRealtime()-sent
                    val rest = guard("resting word", null) {
                        net.suffix(before, partial, limit, threshold, swears, null,{editor.edits==generation&&current()},run?.phraseProbe)
                    }
                    if(!current()||editor.edits!=generation)return@enqueue
                    run?.response("h4x Context", if (rest == null) "miss" else "candidate",waited)
                    if (!rest.isNullOrBlank()) main?.postAtTime({
                        if (current() && valid()) {
                            val text = editor.smartWord(if (w.addsCapitals) rest else rest.lowercase())
                            phraseProvider = "h4x Context"
                            ready(text) { valid() && editor.appendPrediction(text) }
                        }
                    }, maxOf(showAfter, android.os.SystemClock.uptimeMillis()))
                }
                return
            }
        }
        if (opening) {
            if (!starters || !editor.canPreviewInEditor || trim.endsWith("...")) return reject("starters unavailable")
            val lead = if (start.isNotEmpty() && !start.last().isWhitespace()) " " else ""
            val deadline = maxOf(showAfter, android.os.SystemClock.uptimeMillis() + 390L)
            run?.start("Sentence start")
            fun deliver(starter: String?) {
                if (!current()) return
                run?.response("Sentence start", if (starter == null) "miss" else "candidate")
                if (starter == null) return
                val phrase = lead + if (w.addsCapitals) starter.replaceFirstChar { it.uppercase() } else starter.lowercase()
                main?.postAtTime({
                    if (current() && valid()) {
                        phraseProvider = if (trim.isEmpty()) "Sentence starters" else "h4x Context · sentence start"
                        ready(phrase) { valid() && editor.appendPrediction(phrase) }
                    }
                }, maxOf(deadline, android.os.SystemClock.uptimeMillis()))
            }
            if (trim.isEmpty()) {
                // With no text to condition on, use a small neutral, optional initial suggestion.
                deliver(SentenceOpeners.first(model.language)?.takeUnless { starter ->
                    starter.lowercase().split(' ').any {
                        val id = model.index(it)
                        id < 0 || model.neverSuggest.blocks(id, swears, -1)
                    }
                })
            } else net?.enqueue {
                if (current() && editor.edits == generation) deliver(guard("sentence opening", null) {
                    net.opening(start, limit, threshold, swears,{editor.edits==generation&&current()},run?.phraseProbe)
                })
            }
            return
        }
        run?.start(if(choice==0)"h4x Context" else "selected phrase model")
        val sent = android.os.SystemClock.elapsedRealtime()
        net?.enqueue {
            if (!current() || editor.edits != generation) return@enqueue
            val waited = android.os.SystemClock.elapsedRealtime() - sent
            guard("phrase", Unit) {
                var provider = ""
                net.predict(if (bare) "$start " else start, limit, threshold, swears, choice, { editor.edits == generation && current() },
                    { name, found ->
                        provider = if (choice == 2 && name != "Gemini Nano") "$name · local alternative to Nano" else name
                        run?.response(name, if (found) "candidate" else "miss", waited)
                    }, { reason -> run?.refused("Gemini Nano", reason) },run?.phraseProbe) { phrase ->
                    if (phrase != null) main?.postAtTime({
                        if (current() && valid()) {
                            phraseProvider = provider
                            val text = editor.smartWord(if (w.addsCapitals) phrase else phrase.lowercase())
                            if (bare) ready(" $text") { valid() && editor.appendPrediction(" $text") }
                            else ready(text) { valid() && editor.chooseSuggestion(text) }
                        }
                    }, maxOf(showAfter, android.os.SystemClock.uptimeMillis()))
                }
            }
        }
    }
}
