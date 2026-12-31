package ly.anoma.hex.verify

import android.os.Build
import java.io.File
import ly.anoma.hex.keyboard.SteadyStrip
import ly.anoma.hex.keyboard.exchange
import ly.anoma.hex.own.MeetingRules
import ly.anoma.hex.own.SpokenEdit
import ly.anoma.hex.speech.SpeechEdges
import ly.anoma.hex.speech.VocabularyPacks
import ly.anoma.hex.speech.speechSpan
import ly.anoma.hex.typing.Suggestion

/** Rules that stand by themselves, each on the app's own code and against what it promises, written down a second way here. */
internal object Rules {
    private var broken = 0
    private val said = HashSet<String>()
    private fun wrong(what: String, how: String) { broken++; if (said.add(what)) println("BROKEN $what\n    $how\n") }
    /** Every list of up to [most] of [from]. */
    private fun <T> lists(from: List<T>, most: Int): Sequence<List<T>> = sequence {
        yield(emptyList())
        if (most > 0) for (rest in lists(from, most - 1)) for (one in from) yield(listOf(one) + rest)
    }.let { if (most == 0) sequenceOf(emptyList()) else it }.distinct()

    /** A replacement goes in whole between unchanged neighbours, or is taken back, whatever the app lets in. */
    private fun exchanges(): Int {
        val filters = listOf<Pair<String, (Field) -> (String, Int, Int) -> String>>(
            "takes all" to { _ -> { new, _, _ -> new } },
            "at most 4 letters" to { f -> { new, a, b -> new.take(maxOf(0, 4 - (f.text.length - (b - a)))) } },
            "writes capitals" to { _ -> { new, _, _ -> new.uppercase() } },
            "takes no b" to { _ -> { new, _, _ -> new.filter { it != 'b' } } },
            "takes nothing" to { _ -> { _, _, _ -> "" } })
        val texts = lists(listOf("a", "b", "ß"), 4).map { it.joinToString("") }.toList(); val news = lists(listOf("a", "b", "ß"), 3).map { it.joinToString("") }.toList()
        var count = 0
        for (sdk in listOf(33, 36)) for ((kind, filter) in filters) for (text in texts) for (caret in 0..text.length) for (other in setOf(caret, text.length, 0))
            for (at in 0..text.length) for (end in at..text.length) for (new in news) {
                Build.VERSION.SDK_INT = sdk; count++
                val field = Field(text, caret, other); field.filter = filter(field)
                val from = text.substring(at, end)
                val done = exchange(field, at, from, new, caret, other)
                val how = "$kind, Android ${if (sdk < 34) "13" else "16"}: \"$text\", \"$from\" at $at to \"$new\", cursor $caret-$other: $done, \"${field.text}\""
                val asked = text.substring(0, at) + new + text.substring(end)
                if (!field.text.startsWith(text.substring(0, at)) || !field.text.endsWith(text.substring(end)) || field.text.length < text.length - from.length) wrong("A replacement changed its neighbours", how)
                if (done == true && field.text != asked && field.text != text.substring(0, at) + new.uppercase() + text.substring(end)) wrong("A replacement says it went in and didn't", how)
                if (done != true && field.text == asked && asked != text && kind == "takes all") wrong("A replacement went in and says it didn't", how)
                if (done == true && (field.from != at + new.length && field.from != at + new.uppercase().length || field.to != field.from)) wrong("The cursor isn't after the replacement", how)
                if (kind == "takes all" && done != true) wrong("A replacement is refused", how)
                if (exchange(Field(text, caret, other), at, from + "z", new, caret, other) == true) wrong("Text that isn't there was replaced", how)
            }
        return count
    }

    private fun meetings(folder: File): Int {
        var count = 0
        // Who may open the microphone again.
        val events = listOf<Pair<String, (MeetingRules.Control) -> MeetingRules.Control>>("pause" to { it.hold(MeetingRules.Hold.Person) }, "go on" to { it.release(MeetingRules.Hold.Person) },
            "dictation" to { it.hold(MeetingRules.Hold.Dictation) }, "dictation ends" to { it.release(MeetingRules.Hold.Dictation) }, "stop" to { it.stop() })
        for (steps in lists(events, 7)) {
            count++
            var now = MeetingRules.Control()
            for ((_, step) in steps) now = step(now)
            val names = steps.map { it.first }
            val paused = names.lastOrNull { it == "pause" || it == "go on" } == "pause"; val dictates = names.lastOrNull { it.startsWith("dictation") } == "dictation"
            if (now.open != !(paused || dictates || "stop" in names)) wrong("The microphone is ${if (now.open) "open" else "closed"}", names.joinToString())
        }
        // The file keeps the meeting's own time.
        val rate = MeetingRules.RATE
        for (waits in lists(listOf(0, 1600, 8000, 15999, 16000, 80000), 5)) for (opened in 0..5) {
            count++
            var written = 0L; var now = 0L
            for ((i, wait) in waits.withIndex()) {
                now += wait + 1600
                val again = i == opened
                val gap = MeetingRules.gap(written, 1600, now, again)
                if (gap < 0) wrong("A gap is less than nothing", "$waits")
                written += gap + 1600
                if (written > now) wrong("The file is ahead of the meeting", "$waits, $opened: $written of $now")
                if (now - written >= if (again) rate / 50 else rate) wrong("The file falls behind the meeting", "$waits, $opened: $written of $now")
            }
        }
        // Pieces follow on without a hole, whatever place is the quietest and however the sound comes in.
        val piece = 6
        for (more in lists(listOf(1, 4, 9, 20), 4)) for (pick in 0..3) {
            count++
            var from = 0L; var committed = 0L
            fun cuts(ending: Boolean) {
                var left = 100
                while (left-- > 0) {
                    val end = MeetingRules.cut(from, committed, ending, piece) { a, b -> listOf(a, b, (a + b) / 2, b + 100)[pick] }
                    if (end < 0) break
                    if (end <= from || end > committed || end - from > piece) wrong("A piece is wrong", "$from to $end of $committed")
                    from = maxOf(end, from + 1)
                }
                if (left <= 0) wrong("Cutting never ends", "$more")
            }
            for (one in more) { committed += one; cuts(false); if (committed - from > piece) wrong("A whole piece waits", "$from of $committed") }
            cuts(true)
            if (from != committed) wrong("The end of a meeting has no words", "$from of $committed, $more")
        }
        // A file cut off at any byte is whole again up to its last sample.
        val sound = ByteArray(24) { (it + 1).toByte() }
        for (length in 0..44 + 24) {
            count++
            val file = File(folder, "cut.wav"); file.writeBytes((MeetingRules.header(0) + sound).copyOf(length))
            val samples = MeetingRules.repair(file); val got = file.readBytes()
            val whole = maxOf(0, (length - 44) / 2)
            if (samples != whole.toLong() || !got.contentEquals(MeetingRules.header(whole * 2L) + sound.copyOf(whole * 2))) wrong("A file cut off isn't whole again", "$length bytes: $samples samples")
            file.delete()
        }
        for (bytes in listOf(0L, 2, 1000, 0xFFFF_FFFFL)) {
            val head = java.nio.ByteBuffer.wrap(MeetingRules.header(bytes)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            if (head.limit() != 44 || head.getInt(4).toLong() and 0xFFFF_FFFFL != (head.getInt(40).toLong() and 0xFFFF_FFFFL) + 36) wrong("A header's sizes don't fit", "$bytes")
        }
        // What was written down before a crash holds up to the first hole.
        val lines = listOf(null) + listOf(0L, 5, 9).flatMap { a -> listOf(0L, 5, 9, 12).map { b -> MeetingRules.Line(a, b, "x") } }
        for (some in lists(lines, 4)) {
            count++
            val kept = MeetingRules.whole(some)
            var good = 0; var at = 0L
            while (good < some.size && some[good]?.let { it.from == at && it.to > at } == true) at = some[good++]!!.to
            if (kept != some.take(good)) wrong("A transcript with a hole is read on", "$some: $kept")
        }
        // Who speaks when.
        val times = listOf(0L, 300, 900, 2000, 4000, 40000)
        val turns = times.flatMap { a -> times.filter { it > a }.flatMap { b -> listOf(MeetingRules.Turn(a, b, 0), MeetingRules.Turn(a, b, 1)) } }
        for (found in lists(turns, 3) + listOf(0, 1, 2).let { who -> lists(turns.filter { it.to <= 4000 }, 3).map { some -> some.mapIndexed { i, one -> one.copy(who = who[i]) } } }) {
            count++
            val got = MeetingRules.turns(found); val how = "$found: $got"
            for ((a, b) in got.zipWithNext()) if (b.from < a.to) wrong("Two turns overlap", how)
            for (one in got) {
                if (one.to - one.from !in 400..30_000) wrong("A turn is too short or too long", how)
                val own = found.filter { it.who == one.who }
                // Somebody's turn holds what they said and pauses of at most 1.5 s.
                var at = one.from
                while (at < one.to) {
                    if (own.none { at >= it.from && at < it.to } && !(own.any { it.to <= at && own.any { next -> next.from > at && next.from - it.to <= 1500 } })) { wrong("Somebody has a turn they didn't speak in", how); break }
                    at += 100
                }
            }
            for (one in found) if (one.to - one.from >= 400 && found.none { it !== one && it.who != one.who && it.from < one.to && it.to > one.from }) {
                var at = one.from
                while (at < one.to) { if (got.none { it.who == one.who && at >= it.from && at < it.to }) { wrong("What somebody said alone is nobody's turn", how); break }; at += 100 }
            }
        }
        return count
    }

    /** Dictations made of sentences that are words and sentences that are changes, against the same rules told sentence by sentence. */
    private fun edits(): Int {
        var count = 0
        val plain = listOf("See you on Monday.", "Bring the battery.", "Strike that deal.", "Could you change Monday to Friday?", "Change the battery to a new one.", "Forget that.")
        val changes = listOf("Scratch that.", "Change Monday to Sunday.", "Delete the word battery.", "I meant Tuesday, not Sunday.")
        val style = "Make it shorter."
        for (some in lists(plain + changes + style, 5)) {
            if (some.isEmpty()) continue
            count++
            var words = listOf<String>(); val late = ArrayList<String>()
            fun swap(old: String, new: String, sentence: String) {
                val at = words.sumOf { Regex("\\b$old\\b").findAll(it).count() }
                if (at == 0) words = words + sentence
                else if (at == 1) words = words.map { it.replace(Regex("\\b$old\\b"), new) }
                else late += sentence // the person may mean one of them: a model reads which
            }
            for (one in some) when (one) {
                "Scratch that." -> words = if (words.isEmpty()) listOf(one) else words.dropLast(1)
                "Change Monday to Sunday." -> swap("Monday", "Sunday", one)
                "I meant Tuesday, not Sunday." -> swap("Sunday", "Tuesday", one)
                "Delete the word battery." -> if (words.sumOf { Regex("\\bbattery\\b").findAll(it).count() } == 1) words = words.map { it.replace(" battery", "") } else words = words + one
                style -> if (words.isEmpty()) words = listOf(one) else late += one
                else -> words = words + one
            }
            val got = SpokenEdit.fold(some.joinToString(" "), "") { null }
            if (got.words != words.joinToString(" ") || got.late != late) wrong("A dictation with changes comes out differently", "${some.joinToString(" ")}\n    \"${got.words}\" ${got.late}\n    \"${words.joinToString(" ")}\" $late")
            if (some.all { it in plain } && (got.changed || got.words != some.joinToString(" "))) wrong("Words that ask for nothing were changed", "$some: ${got.words}")
        }
        // A tidied dictation may only leave words out.
        val letters = lists(listOf("a", "b", "c"), 5).toList()
        for (had in letters) for (has in letters) {
            count++
            var rest = had; val less = has.all { word -> rest.indexOf(word).let { at -> if (at < 0) false else { rest = rest.drop(at + 1); true } } }
            if (SpokenEdit.onlyLess(had.joinToString(" "), has.joinToString(" ")) != (less && has.isNotEmpty() && has.size * 4 >= had.size)) wrong("A tidied dictation is judged wrongly", "$had, $has")
        }
        return count
    }

    /** Every rule of every pack: by itself, with its subject around it, with every other pack, twice, and with the word already somebody's own. */
    private fun packs(assets: File): Int {
        val all = File(assets, "packs/packs.tsv").useLines { VocabularyPacks.parse(it) }
        val together = VocabularyPacks.Index(all)
        var count = 0
        fun twice(index: VocabularyPacks.Index, text: String, language: String): String {
            count++
            val once = index.apply(text, language)
            if (index.apply(once, language) != once) wrong("Packs applied twice change more", "$language \"$text\": \"$once\", then \"${index.apply(once, language)}\"")
            return once
        }
        for (pack in all) {
            val alone = VocabularyPacks.Index(listOf(pack)); val language = if (pack.lang == "*") "en" else pack.lang
            for ((i, rule) in pack.rules.withIndex()) {
                val near = pack.near.filter { it !in rule.key.split(' ') }.take(maxOf(1, rule.asks)).joinToString(" ")
                val bare = "qq ${rule.key} qq"; val within = "$near qq ${rule.key} qq"
                val next = pack.rules[(i + 1) % pack.rules.size]
                for (text in listOf(rule.key, bare, within, "$near ${rule.key} ${next.key}", "$near ${rule.key}'s qq", "$near ${rule.written} qq", "${rule.key.replaceFirstChar(Char::uppercase)}. ${rule.written}, $near")) { twice(alone, text, language); twice(together, text, language) }
                // Without its subject an ordinary word stays.
                if (rule.asks > 0 && pack.rules.none { it.asks == 0 && (" " + it.key + " ") in " ${rule.key} " } && rule.key.split(' ').none { it in pack.near } && alone.apply(bare, language) != bare)
                    wrong("An ordinary word is changed without its subject", "${pack.id}: \"$bare\": \"${alone.apply(bare, language)}\"")
                // The person's own words are left alone, by every pack.
                val own = setOf(VocabularyPacks.key(rule.key))
                val kept = together.apply(within, language, own)
                if (rule.key !in VocabularyPacks.key(kept)) wrong("A pack changed somebody's own word", "${pack.id}: \"$within\": \"$kept\"")
                if (pack.lang != "*") for (other in listOf("en", "es", "de").filter { it != pack.lang }) if (alone.apply(within, other) != within) wrong("A pack works in another language", "${pack.id} $other \"$within\"")
            }
        }
        for (a in all) for (b in all) if (a !== b && a.lang == b.lang) {
            // Two packs that want the same words differently, with neither subject around: nothing happens.
            val index = VocabularyPacks.Index(listOf(a, b)); val back = VocabularyPacks.Index(listOf(b, a)); val language = if (a.lang == "*") "en" else a.lang
            for (rule in a.rules) for (other in b.rules) if (rule.key == other.key) {
                val text = "qq ${rule.key} qq"
                if (index.apply(text, language) != back.apply(text, language)) wrong("The order of packs matters", "${a.id}, ${b.id}: $text")
                if (rule.written != other.written && rule.asks == 0 && other.asks == 0 && index.apply(text, language) != text) wrong("Packs that disagree change the text", "${a.id}, ${b.id}: $text")
                twice(index, text, language)
            }
        }
        if (together.apply("nothing to do", "xx") != "nothing to do") wrong("A pack works in no language", "")
        return count
    }

    /** The strip: what is offered is shown once, the likeliest in the middle, and a word stays where it was while it is offered. */
    private fun strips(): Int {
        val words = listOf("hello", "help", "held", "her").map { Suggestion(it, Suggestion.Kind.Word) }
        val offers = words.flatMap { a -> listOf(listOf(a)) + words.filter { it !== a }.flatMap { b -> listOf(listOf(a, b)) + words.filter { it !== a && it !== b }.map { listOf(a, b, it) } } } + listOf(emptyList())
        val typed = Suggestion("he", Suggestion.Kind.Typed); val emoji = Suggestion("👋", Suggestion.Kind.Emoji); val fix = Suggestion("the", Suggestion.Kind.Fix)
        val more = offers.filter { it.size <= 2 }.flatMap { listOf(listOf(typed) + it, it + emoji, listOf(typed, fix) + it.take(1)) }
        var count = 0
        for (first in offers + more) for (second in offers + more) for (early in listOf(false, true)) for (known in listOf(null, typed)) {
            count++
            val strip = SteadyStrip()
            val one = strip.arrange("h", first, known, early); val two = strip.arrange("he", second, known, early)
            for ((given, shown) in listOf(first to one, second to two)) {
                val how = "${first.map { it.text }}, then ${second.map { it.text }}, early $early, typed ${known != null}: ${one.map { it?.text }}, ${two.map { it?.text }}"
                val texts = shown.mapNotNull { it?.text }
                if (shown.size != Suggestion.SLOTS) wrong("The strip hasn't three places", how)
                if (texts.distinct() != texts) wrong("A word is shown twice", how)
                if (texts.any { text -> given.none { it.text == text } && text != known?.text }) wrong("The strip shows something nobody offered", how)
                val room = Suggestion.SLOTS - (if (known != null && known.text in texts && known !in given) 1 else 0)
                if (given.size <= room && given.any { it.text !in texts }) wrong("An offered word isn't shown", how)
                val likeliest = given.firstOrNull { it.kind == Suggestion.Kind.Word }
                if (likeliest != null && given.none { it.kind == Suggestion.Kind.Fix } && shown[1]?.text != likeliest.text) wrong("The likeliest word isn't in the middle", how)
            }
            for (side in listOf(0, 2)) {
                val was = one[side]?.takeIf { it.kind == Suggestion.Kind.Word } ?: continue
                val now = two.indexOfFirst { it?.text == was.text }
                if (now == 2 - side && two[side]?.kind == Suggestion.Kind.Word) wrong("A word swapped sides", "${one.map { it?.text }}, ${two.map { it?.text }}")
            }
        }
        return count
    }

    /** What is heard of a recording: from the first stretch of voice to the last, against the rule told in one sentence. */
    private fun speech(): Int {
        val block = 640; val blocks = 19
        for (voiced in 0 until (1 shl blocks)) {
            val edges = SpeechEdges()
            var first = -1; var last = 0; var start = -1; var end = 0; var voice = 0
            for (i in 0 until blocks) {
                val on = voiced shr i and 1 == 1
                edges.block(i * block, block, on)
                if (!on) continue
                if (start < 0 || (i * block - end) > 4800) { start = i * block; voice = 0 }
                voice++; end = (i + 1) * block
                if (voice >= 3) { if (first < 0) first = start; last = end }
            }
            if (edges.first != first || edges.last != last) wrong("Speech is found in the wrong place", "${voiced.toString(2)}: ${edges.first} to ${edges.last}")
            val count = blocks * block; val span = speechSpan(edges.first, edges.last, count)
            if (span.first < 0 || span.last >= count || first >= 0 && (span.first > first || span.last + 1 < last)) wrong("Speech is cut off", "${voiced.toString(2)}: $span")
        }
        return 1 shl blocks
    }

    @JvmStatic fun main(args: Array<String>) {
        val assets = File(args[0])
        println("${exchanges()} replacements")
        println("${meetings(File(args[1]))} meetings")
        println("${edits()} dictations with changes")
        println("${packs(assets)} texts with vocabulary packs")
        println("${strips()} strips")
        println("${speech()} recordings")
        println("$broken broken")
        kotlin.system.exitProcess(if (broken == 0) 0 else 1)
    }
}
