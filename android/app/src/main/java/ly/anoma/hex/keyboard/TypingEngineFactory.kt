package ly.anoma.hex.keyboard

import java.util.concurrent.Executor
import ly.anoma.hex.own.Habits
import ly.anoma.hex.own.Names
import ly.anoma.hex.own.PrivateTyping
import ly.anoma.hex.own.Sentence
import ly.anoma.hex.own.SentenceCheck
import ly.anoma.hex.own.TwoLanguages
import ly.anoma.hex.own.Unwanted
import ly.anoma.hex.speech.DictationFixStore
import ly.anoma.hex.typing.AdaptiveTouchStore
import ly.anoma.hex.typing.FastTaps
import ly.anoma.hex.typing.ImportedWords
import ly.anoma.hex.typing.PersonalWords
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.TypingModel

/** Wire the engine once per IME. Preference and language callbacks read current values on each use. */
internal fun HexKeyboard.createTypingEngine(
    words: Executor,
    learnWord: (String, String, ly.anoma.hex.own.TypingStats.LearnOrigin?) -> Unit,
    swipeUnavailable: () -> Unit,
): KeyboardEngine {
    /** Labs › Learn from my fixes: the word pairs, their counts and when each was last made, and the
     * tracker's reports. */
    val fixes by lazy { DictationFixStore(this) }
    val thumbProfiles by lazy { ly.anoma.hex.own.ThumbProfiles(this) }
    val fitLabels by lazy { ly.anoma.hex.typing.AdaptiveTouch().also { it.centresEnabled = false } }

    return KeyboardEngine(InputConnectionTarget(this), feedback, { layoutLanguage }, { typingLanguage },
        { SpatialDecoder(Sentence.join(this, Habits.join(this, ly.anoma.hex.own.LeanTyping.model(this, it))).also { model -> model.leaveOut(Unwanted.all(this)) })
            .also { Sentence.loadSwipeNet(this) } },
        readPersonal = { PersonalWords.read(contentResolver, it, (if (feedback.importedWords) ImportedWords.read(this) else emptyList()) + Names.all(this, it.language)) },
        readPacks = { model -> ly.anoma.hex.speech.VocabularyPacks.typing(this, model.language) { model.index(it) >= 0 || model.known(it) } },
        background = words,
        emoji = EmojiWords(assets, words),
        learned = { if (preferences.learnFixes && !PrivateTyping.on(this)) fixes.record(it) },
        adaptiveTouch = {
            when {
                feedback.adaptiveTouch -> AdaptiveTouchStore.get(this)
                feedback.improveFit && thumbProfiles.hasPractice(ly.anoma.hex.own.ThumbLayout.of(layoutLanguage.layoutCode)) -> fitLabels
                else -> null
            }
        },
        fastTaps = { if (feedback.fastTaps) FastTaps(feedback.fastTapsGain) { feedback.fastTapsGain = it } else null },
        swipeUnavailable = swipeUnavailable,
        learnMeasured = learnWord,
        secondLanguage = { TwoLanguages.second(this, typingLanguage) },
        privately = { PrivateTyping.on(this) },
        wholeSentence = { SentenceCheck.on(this) },
        predictionSettings = {
            ly.anoma.hex.own.PredictionSettings.capture(this, feedback, thumbProfiles.active.isNotEmpty(),
                typingLanguage, TwoLanguages.second(this, typingLanguage))
        },
        underlineCorrections = { ly.anoma.hex.own.GrammarSettings.underlineFixes(this) },
        lessOftenWords = { ly.anoma.hex.own.LessOften.all(this) },
        emojiNamed = { name -> emojiSearchIndex.load {}; emojiSearchIndex.index?.search(name, 3).orEmpty() })
}
