package ly.anoma.hex.verify

import android.os.SystemClock
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.stream.IntStream
import ly.anoma.hex.speech.CaptureDecoder
import ly.anoma.hex.speech.CaptureTicket
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.FinishWindow
import ly.anoma.hex.speech.Heard
import ly.anoma.hex.speech.PreparedSpeech
import ly.anoma.hex.speech.Recognizer
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.Style
import ly.anoma.hex.speech.VoiceTrack

/**
 * Whether a dictation keeps every word, once and in order: recordings whose words are known go through the app's own decoder, which
 * reads ahead while somebody speaks, settles what is finished and reads the rest at the end. The speech model here hears a word
 * where all of its sound is and says so where only a part of it is. It may be fast or slow and may fail at any reading. The few
 * lines of MicCapture that join the recorder to the decoder are written again in [Take].
 */
internal object Dictation {
    private val broken = AtomicInteger()
    private val settled = AtomicInteger(); private val early = AtomicInteger(); private val parted = AtomicInteger()
    private val said = HashSet<String>()
    private fun wrong(what: String, how: String) = synchronized(said) { broken.incrementAndGet(); if (said.add(what)) println("BROKEN $what\n    $how\n") }

    private const val BLOCK = 640
    /** Words of [long] ms with [gaps] between them in turn, up to [seconds]. A sound's height says which word it is. */
    class Sound(val gaps: List<Int>, val long: Int, seconds: Int) {
        val pcm = ShortArray(16_000 * seconds)
        val words = ArrayList<IntRange>()
        init {
            var seed = 7
            fun next(): Int { seed = seed * 1103515245 + 12345; return seed ushr 16 and 0x7fff }
            for (i in pcm.indices) pcm[i] = (next() % 81 - 40).toShort()
            var at = 16 * 500
            while (at + 16 * long < pcm.size - 16_000) {
                val high = 1000 + 40 * words.size
                for (i in at until at + 16 * long) pcm[i] = (if (next() and 1 == 0) high else -high).toShort()
                words += at until at + 16 * long
                at += 16 * long + 16 * gaps[(words.size - 1) % gaps.size]
            }
        }
        fun hear(audio: ShortArray): String {
            val out = ArrayList<String>(); var i = 0
            while (i < audio.size) {
                val high = kotlin.math.abs(audio[i].toInt()); val from = i
                if (high < 1000) { i++; continue }
                while (i < audio.size && kotlin.math.abs(audio[i].toInt()) == high) i++
                out += "w${(high - 1000) / 40}" + if (i - from < 16 * long) "cut" else ""
            }
            return out.joinToString(" ")
        }
    }

    /** [slow]: blocks that pass while the model reads. [fails]: which readings fail. [voices]: 0 no language told, 1 always one, 2 it changes its mind. */
    private class Take(val sound: Sound, val stopAt: Int, val slow: Int, val fails: Set<Int>, val throws: Boolean, live: Boolean, val voices: Int, model: String) : Recognizer {
        private val main = Later()
        private val jobs = ArrayDeque<Runnable>()
        private val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false, modelId = model,
            candidates = if (voices == 0) emptyList() else listOf(DictationLanguage.English, DictationLanguage.Spanish))
        val ticket = CaptureTicket(options, 0, null, null, live, null)
        val shown = ArrayList<String>()
        private val decoder = CaptureDecoder(Phone(File(".")), this, { jobs += it }, main, { !stopped }, { true }, { text, _ -> shown += text })
        private val voice = VoiceTrack(true)
        var count = 0; var stopped = false; var readings = 0; var early = false; var parts = 0
        private var ending = false; private var job = -1L; private var aborted = false
        var failedAtEnd = false; var result: PreparedSpeech? = null; var done = false; var problem: Throwable? = null

        override fun decode(pcm: ShortArray, count: Int, options: SpeechOptions, job: Long): Heard {
            val number = readings++
            if (ending) parts++
            this.job = job; aborted = false
            repeat(slow) { listen() }
            this.job = -1
            if (aborted) return Heard(null)
            if (number in fails) { if (ending) failedAtEnd = true; if (throws) error("The model fails"); return Heard(null) }
            val spoken = when (voices) { 0 -> null; 1 -> DictationLanguage.English; else -> if (number % 2 == 0) DictationLanguage.English else DictationLanguage.Spanish }
            return Heard(sound.hear(pcm.copyOf(count)), null, spoken)
        }
        override fun abort(job: Long) { if (job == this.job) aborted = true }

        private fun listen() {
            SystemClock.pass(40); main.pass(main.now + 40)
            if (stopped) return
            voice.observe(sound.pcm, count, BLOCK)
            count += BLOCK
            if (count + BLOCK > stopAt) return stop()
            if (!ticket.looking && !ending && voice.edges.first >= 0) decoder.considerPreview(ticket, sound.pcm, count, voice.edges, SystemClock.elapsedRealtime(), 16_000)
        }
        private fun stop() {
            stopped = true; ticket.signal.stop()
            val window = FinishWindow.final(voice.edges.first, voice.edges.last, count)
            ticket.finalWindow = window
            if (ticket.runningWindow != window) decoder.stopLooking(ticket)
            val ready = ticket.preview?.takeIf { it.window == window }
            if (ready != null) { ticket.preview = null; result = ready.ready; early = true; done = true; return }
            jobs += Runnable {
                ending = true
                try { result = decoder.finalResult(ticket, sound.pcm, window) } catch (e: Throwable) { problem = e }
                done = true
            }
        }
        fun run() {
            var left = 100_000
            while (!done && left-- > 0) { val next = jobs.removeFirstOrNull(); if (next != null) next.run() else listen() }
            main.pass(main.now + 1000)
            if (left <= 0) problem = IllegalStateException("It never ends")
        }
    }

    private fun one(sound: Sound, stopAt: Int, slow: Int, fails: Set<Int>, throws: Boolean, live: Boolean, voices: Int, model: String) {
        val take = Take(sound, stopAt, slow, fails, throws, live, voices, model); take.run()
        val whole = sound.words.indices.filter { sound.words[it].last < take.count }.map { "w$it" }
        val how = "words of ${sound.long} ms, gaps ${sound.gaps}, stopped at ${stopAt / 16_000f} s, a reading takes ${slow * 40} ms, readings $fails fail${if (throws) " loudly" else ""}, live $live, languages $voices, \"$model\""
        val text = take.result?.text
        if (take.problem?.message == "It never ends") wrong("A dictation never ends", how)
        else if (text == null) { if (!take.failedAtEnd) wrong("A dictation is lost though its last reading worked", "$how: ${take.problem}") }
        else {
            val got = text.split(' ').filter { it.isNotEmpty() && !(it.endsWith("cut") && it.removeSuffix("cut") !in whole) }
            if (got != whole) wrong(when {
                got.any { it.endsWith("cut") } -> "A word was cut in two"
                got.distinct().size < got.size -> "A word is there twice"
                got.size < whole.size -> "Words are missing"
                else -> "The words are in another order"
            }, "$how\n    got $got\n    of  $whole")
        }
        for (words in take.shown) {
            val ids = words.removePrefix("… ").split(' ').filter(String::isNotEmpty).map { it.removePrefix("w").removeSuffix("cut").toInt() }
            if (ids.zipWithNext().any { (a, b) -> b != a + 1 }) wrong("The words shown while speaking aren't in order", "$how: $words")
        }
        if (take.ticket.prefix != null) settled.incrementAndGet()
        if (take.early) early.incrementAndGet()
        if (take.parts > 1) parted.incrementAndGet()
    }

    @JvmStatic fun main(args: Array<String>) {
        val gaps = listOf(130, 400, 1300, 6000)
        val patterns = gaps.map(::listOf) + gaps.flatMap { a -> gaps.filter { it != a }.map { listOf(a, a, a, it) } } + listOf(listOf(130, 130, 130, 130, 130, 130, 130, 130, 400), listOf(400, 130, 1300, 130, 6000))
        val sounds = patterns.flatMap { pattern -> listOf(Sound(pattern, 320, 24), Sound(pattern, 700, 24), Sound(pattern, 450, 130)) }
        val cases = ArrayList<() -> Unit>()
        for (sound in sounds) for (stop in listOf(sound.pcm.size, sound.pcm.size * 2 / 3, sound.pcm.size / 2 + 5000, sound.pcm.size / 5)) for (slow in listOf(0, 12, 50, 200))
            for (fails in listOf(emptySet(), setOf(0), setOf(1), setOf(2), setOf(3), setOf(1, 2, 3), setOf(0, 2, 4, 6))) for (throws in if (fails.isEmpty()) listOf(false) else listOf(false, true))
                for (live in listOf(true, false)) for (voices in 0..2) for (model in listOf("", "Moonshine")) cases += { one(sound, stop, slow, fails, throws, live, voices, model) }
        val step = args.getOrNull(0)?.toInt() ?: 1
        IntStream.range(0, cases.size / step).parallel().forEach { cases[it * step]() }
        println("${cases.size / step} dictations: ${settled.get()} with words settled while speaking, ${early.get()} ready when it stopped, ${parted.get()} read in parts or twice at the end")
        println("${broken.get()} broken")
        kotlin.system.exitProcess(if (broken.get() == 0) 0 else 1)
    }
}
