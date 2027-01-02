package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.keyboard.EnterKey
import ly.anoma.hex.keyboard.KeyboardPage
import ly.anoma.hex.keyboard.KeyboardTools
import ly.anoma.hex.keyboard.LocalCurrency
import ly.anoma.hex.speech.LetterCase
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.typing.TypingWord

/** The actual effective saved appearance, shared by every settings picture.
 * No editor, clipboard, typing history, or mic is read. */
internal fun appearanceSample(context: Context, typing: TypingPreferences, look: KeyLook) = KeySample(
    look.ground, look.veil, look.borders, look.round, look.font, look.letters, look.corners, look.depth, look.icons,
    look.silhouette, look.spaceName, look.detail, look.intensity, look.gradient, typing.letterSymbols, look.honeycomb, look.weight,
    look.backgroundScene, look.sceneSpeed, look.sceneStrength, look.scenePaused, look.sceneThroughKeys, look.typingBuddy,
    PhoneSample.from(look), RailSample.from(context,typing,look),look.buddyMicrophone,look.buddyTypingEffects,look.buddyMicrophoneMotion,look.photoContrast,look.knobPalette)

internal fun sampleLanguage(context: Context, typing: TypingPreferences): Spoken =
    typing.pinnedLayout ?: SpeechPreferences(context).spoken.layout ?: Spoken.English

/** Only synthetic sample text, following the *same* empty/sentence preference
 * decision as KeyboardEngine. The preview is never a separate stored toolbar
 * mode or a prediction benchmark. It uses representative words for visuals. */
internal data class PreviewEditor(val text: String = "") {
    fun shifted(typing: TypingPreferences, language: Spoken): Boolean = typing.autoCapitalize && LetterCase.hasAutomaticCase(language.layoutCode) && TypingWord.startsSentence(text)
    fun key(c: Char, typing: TypingPreferences,language: Spoken) = PreviewEditor(if (c == '\b') text.dropLast(1) else
        (text + if(shifted(typing,language)) LetterCase.upper(c,language.layoutCode) else c).take(100))
    fun rail(rails: RailSample, language: Spoken): RailState {
        val emptyTools = KeyboardTools.showsInEmptyField(rails.toolRow,text) { "" }
        val sentenceTools = KeyboardTools.showsAfterSentence(rails.toolRow && rails.toolsBetweenWords,text)
        val token = text.takeLastWhile { !it.isWhitespace() }
        return when {
            emptyTools || sentenceTools -> RailState.Tools
            token.isNotEmpty() && token.any { it.isLetterOrDigit() } -> RailState.Suggestions
            language.hasModel -> RailState.Suggestions
            else -> RailState.Tools
        }
    }
    fun words(language: Spoken): List<String> {
        val token = text.takeLastWhile { !it.isWhitespace() }
        val samples = BuddyPreviewSample.words(language)
        if (token.isEmpty()) return if(language.hasModel) samples else emptyList()
        return (listOf(token) + if (language.hasModel) samples.filter { it.startsWith(token,true) && !it.equals(token,true) } else emptyList()).take(3)
    }
}

/** Replay actual visible letter caps in the current layout. */
internal fun previewSequence(context: Context,typing: TypingPreferences, buddy: Boolean): String {
    val language = sampleLanguage(context,typing)
    val page = KeyboardPage(language,false,false,false,false,EnterKey.from(null),
        numberRow = typing.numberRow, swiftKey = typing.swiftKeyLayout,
        currency = if (typing.localCurrency) LocalCurrency.local() else null,
        compactGerman = typing.compactGerman,hungarianQwerty = typing.hungarianQwerty)
    val letters = BuddyPreviewSample.keys(language,page.lines)
    return if(buddy) letters + " \b" else letters
}
