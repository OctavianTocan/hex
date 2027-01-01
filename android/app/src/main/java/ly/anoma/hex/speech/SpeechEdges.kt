package ly.anoma.hex.speech

import kotlin.math.sqrt

/** Audio Whisper hears before the first voiced 40 ms block and after the last. A word's soft edges (an
 * initial "h" or "f", a final "s" or "t", a quiet speaker's last syllable) can sit under the voiced test's
 * −48 dBFS for a few hundred milliseconds. The 40 benchmark clips and 15 long ones kept the same text with
 * 0.3, 0.4 and 0.5 s after the speech; the longer end costs nothing measurable, so it gets 0.5 s. */
internal const val SPEECH_LEAD_MS = 300
internal const val SPEECH_TAIL_MS = 500

/** The part of a recording Whisper transcribes: from [SPEECH_LEAD_MS] before the speech ([first], -1 for none:
 * all of it) to [SPEECH_TAIL_MS] after it ([last], where it ends), within the [count] samples recorded ([SpeechEdges]).
 * Quiet around the speech only slows Whisper (3 s of speech in a 60 s recording took 8.5× as long) and
 * invites stray words ("you", a repeated sentence); pauses between words stay. */
internal fun speechSpan(first: Int, last: Int, count: Int, rate: Int = 16_000): IntRange =
    if (first < 0) 0 until count
    else maxOf(0, first - rate * SPEECH_LEAD_MS / 1000) until minOf(count, last + rate * SPEECH_TAIL_MS / 1000)

/** An open audio path can return a continuous line tone instead of silence. Its level
 * alone can trigger dictation and make the decoder invent words. For a pure sinusoid
 * x[i-k] + x[i+k] is a fixed multiple of x[i]. Require a close fit at two different
 * lags, without assuming a frequency or rejecting normal changes in speech level. */
private fun steadyTone(samples: ShortArray, start: Int, length: Int): Boolean {
    if (length < 160) return false
    fun fits(lag:Int):Boolean {
        // Ordinary microphone frames are short. All products and partial
        // sums for <=1,000,000 signed 16-bit samples are exactly representable
        // in a Double, so integer accumulation gives identical residuals.
        if(length<=1_000_000){
            var energy=0L;var adjacent=0L;var cross=0L
            for(i in start+lag until start+length-lag){
                val x=samples[i].toLong();val sum=(samples[i-lag]+samples[i+lag]).toLong()
                energy+=x*x;adjacent+=sum*sum;cross+=x*sum
            }
            val e=energy.toDouble();val a=adjacent.toDouble();val c=cross.toDouble()
            return e>0&&a-c*c/e<e*.0001
        }
        // Keep the original accumulation order for unusually large inputs.
        var energy=0.0;var adjacent=0.0;var cross=0.0
        for(i in start+lag until start+length-lag){
            val x=samples[i].toDouble();val sum=(samples[i-lag]+samples[i+lag]).toDouble()
            energy+=x*x;adjacent+=sum*sum;cross+=x*sum
        }
        return energy>0&&adjacent-cross*cross/energy<energy*.0001
    }
    return fits(5) && fits(13)
}

/** Voiced 40 ms blocks less than SPEECH_GAP_MS apart form a stretch, which is speech once it holds SPEECH_MIN_MS of
 * voice. A click, a knock or the tap on ✓ (one or two loud blocks) away from the speech never is, so it doesn't stretch
 * what Whisper hears; any word is longer. */
internal const val SPEECH_GAP_MS = 300
internal const val SPEECH_MIN_MS = 120

/** Where speech starts ([first], -1 for none yet) and ends ([last]) in a recording, fed its blocks in order. */
internal class SpeechEdges(private val rate: Int = 16_000) {
    var first = -1
        private set
    var last = 0
        private set
    private var start = -1
    private var end = 0
    private var voice = 0
    fun block(at: Int, n: Int, voiced: Boolean) {
        if (!voiced) return
        if (start < 0 || at - end > rate * SPEECH_GAP_MS / 1000) { start = at; voice = 0 }
        voice += n; end = at + n
        if (voice >= rate * SPEECH_MIN_MS / 1000) { if (first < 0) first = start; last = end }
    }
    /** What began [at] belongs to it too. */
    fun since(at: Int) { if (at in 0 until first) first = at }
}

/**
 * Usually the original -48 dBFS gate decides. With a very quiet microphone an
 * entire spoken message can fall below it. Before the first regular word only,
 * look for repeated pitched frames with real changes in loudness and pitch.
 * A quiet word still needs a speech stretch, not one click or a line tone.
 */
internal class VoiceTrack(private val quietInput: Boolean) {
    private val regular = SpeechEdges()
    val edges get() = if (regular.first < 0 && low) soft else regular
    var voiced = false
        private set
    private var soft = SpeechEdges()
    private var low = false
    private var pitched = 0
    private var firstPitch = 0
    private var changed = false
    private var highest = 0.0
    private var lowest = Double.MAX_VALUE
    private var evidenceAt = -1

    fun observe(pcm: ShortArray, at: Int, n: Int): Double {
        val energy=if(n<=1_000_000){
            var sum=0L;for(i in at until at+n){val x=pcm[i].toLong();sum+=x*x};sum.toDouble()
        }else{
            var sum=0.0;for(i in at until at+n)sum+=pcm[i].toDouble()*pcm[i];sum
        }
        val rms = sqrt(energy / n) / 32768.0
        val signal = rms > (if (quietInput && regular.first < 0) QUIET else .004) && !steadyTone(pcm, at, n)
        voiced = rms > .004 && signal
        regular.block(at, n, voiced)
        // The original detector always takes precedence once it has speech, and what was heard softly before it stays.
        if (!quietInput || regular.first >= 0) { if (low) regular.since(soft.first); return rms }
        if (!low && (evidenceAt < 0 || at - evidenceAt >= 16_000 * 3)) {
            soft = SpeechEdges()
            pitched = 0
            changed = false
            highest = 0.0
            lowest = Double.MAX_VALUE
            evidenceAt = at
        }
        soft.block(at, n, signal)
        if (low || n < 640) {
            if (low) voiced = signal
            return rms
        }
        highest = maxOf(highest, rms)
        if (rms > 0) lowest = minOf(lowest, rms)
        if (signal) {
            val pitch = period(pcm, at, n)
            if (pitch > 0) {
                if (pitched == 0) firstPitch = pitch
                if (kotlin.math.abs(pitch - firstPitch) >= 12) changed = true
                pitched++
            }
        }
        if (pitched >= 12 && changed && highest > 6 * lowest && soft.first >= 0) {
            low = true
            voiced = signal
        }
        return rms
    }

    private var pitchBuffer=DoubleArray(0)
    /** Normalized autocorrelation on decimated samples. Reject constant DC. */
    private fun period(samples: ShortArray, at: Int, n: Int): Int {
        var mean = 0.0
        for (i in at until at + n step 2) mean += samples[i]
        mean /= n / 2
        val points=(n+1)/2
        if(pitchBuffer.size<points)pitchBuffer=DoubleArray(points)
        val centered=pitchBuffer
        try {
            var energy=0.0;var k=0
            for(i in at until at+n step 2){
                val v=samples[i]-mean
                centered[k++]=v;energy+=v*v
            }
            if(energy<=0)return 0
            var best=.45*energy;var lag=0
            // Use the identical centered values and accumulation order for
            // each lag, without two repeated subtractions per pair.
            for(d in 40..224 step 4){
                var dot=0.0;val shift=d/2
                for(i in shift until points)dot+=centered[i]*centered[i-shift]
                if(dot>best){best=dot;lag=d}
            }
            return lag
        }finally{
            // Scratch is reused, never a retained extra copy of a voice frame.
            centered.fill(0.0,0,points)
        }
    }

    private companion object {
        const val QUIET = .0004
    }
}
