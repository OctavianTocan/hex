package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.typing.TypingPreferences

/** Only fixed labels, bounded choices and keyboard language codes. Never serialize
 * a preferences map, a profile name, a custom dictionary or any editor metadata. */
internal class PredictionSettings private constructor(val summary: String) {
    companion object {
        fun capture(context: Context, keys: TypingPreferences, fit: Boolean, primary: String?, second: String?): PredictionSettings {
            val moves = Moves.of(context)
            val requested = if (Sentence.useDownload(context)) "LFM2.5" else "built-in"
            val phrases = when (moves.phraseModel) {
                1 -> "LFM2.5"
                2 -> "Nano"
                Sentence.CLASSIC -> "classic"
                else -> "built-in"
            }
            return PredictionSettings(buildString {
                append("layout=${primary ?: "none"} second=${second ?: "off"} wordPreference=$requested")
                append(" ghost=${moves.phrases} phrasePreference=$phrases preview=${moves.phraseCompose} idle=${moves.idlePredictions}")
                append(" threshold=${moves.phraseThreshold} length=${moves.phraseLength} pauseMs=${moves.phrasePause}")
                append(" spaceAcceptsGhost=${moves.acceptSpace} autocorrect=${keys.autocorrect}")
                append(" punctuation=${keys.marksKeepSpace} pullSpace=${keys.marksTakeFixSpace}")
                append(" swipe=${keys.swipe} learnWords=${keys.learnWords} adaptive=${keys.adaptiveTouch}")
                append(" thumbFitEnabled=$fit refineSetting=${keys.improveFit}")
                append(" spatial=${keys.spatial} fastTaps=${keys.fastTaps} letterSpaces=${keys.letterSpaces} shiftedWords=${keys.shiftedWords}")
                append(" sentenceCheck=${SentenceCheck.on(context)}")
            })
        }
    }
}
