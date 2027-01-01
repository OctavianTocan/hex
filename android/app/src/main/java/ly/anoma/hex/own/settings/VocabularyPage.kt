package ly.anoma.hex.own

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.Page
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.inter
import ly.anoma.hex.speech.DictationFixStore
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.words.ImportedWordsRows
import ly.anoma.hex.words.WordsRows
import ly.anoma.hex.words.WordsStore

/** Settings › Vocabulary and replacements: every word somebody gives h4x or lets it learn, for dictation and for typing. */
@Composable
internal fun VocabularyPage(speech: SpeechPreferences, typing: TypingPreferences, words: WordsStore, revision: Int, open: (Page) -> Unit) {
    val vocabulary = remember(revision) { speech.customVocabulary }
    Heading(R.string.vocabulary_dictating)
    Card {
        Toggle(stringResource(R.string.dictation_vocabulary), stringResource(R.string.vocabulary_custom_detail),
            vocabulary, noteLines = Int.MAX_VALUE) { speech.customVocabulary = it }
        if (vocabulary) Terms(speech, words, revision)
    }
    Card {
        Entry(stringResource(R.string.packs), stringResource(R.string.packs_note), action = { open(Page.Packs) })
        WordsRows(speech, words, revision, vocabulary, { open(Page.Replacements) }, { open(Page.WordsFile) })
    }
    Card { FixRows(speech, revision) }
    Heading(R.string.vocabulary_typing)
    Card { Entry(stringResource(R.string.own_dictionary), stringResource(R.string.own_dictionary_detail), action = { open(Page.Dictionary) }) }
    Card {
        Switch(R.string.learn_words, R.string.learn_words_detail, remember(revision) { typing.learnWords }) { typing.learnWords = it }
        Rule(); HabitRow()
    }
    Card { ImportedWordsRows(typing, revision) }
}

/** The names and terms, one per line. A long list scrolls in its own field, so that what follows stays near. */
@Composable
private fun Terms(speech: SpeechPreferences, words: WordsStore, revision: Int) {
    // An import or its Undo changes the terms under the editor, so it reloads them.
    val imports = remember(revision) { words.imports }
    var draft by remember(imports) { mutableStateOf(speech.vocabularyTerms.joinToString("\n")) }
    val ink = colorResource(R.color.ink)
    val name = stringResource(R.string.dictation_vocabulary_hint)
    BasicTextField(value = draft, onValueChange = {
        draft = it; speech.vocabularyTerms = it.split('\n'); words.edited()
    }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = name }.padding(horizontal = 16.dp).padding(bottom = 14.dp)
        .heightIn(min = 68.dp).clip(RoundedCornerShape(12.dp)).background(colorResource(R.color.page))
        .border(1.dp, colorResource(R.color.rule), RoundedCornerShape(12.dp)).padding(12.dp),
        maxLines = 8, textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp),
        cursorBrush = SolidColor(ink), decorationBox = { field ->
            Box { if (draft.isEmpty()) Label(name, muted = true); field() }
        })
}

/** Learn from my fixes: off, the keyboard tracks nothing, applies nothing and offers no hints; on, the learned word pairs are
 * listed with a switch each. Settings › Reset learning deletes them. */
@Composable
private fun FixRows(speech: SpeechPreferences, revision: Int) {
    val context = LocalContext.current
    val on = remember(revision) { speech.learnFixes }
    val store = remember(context) { DictationFixStore(context) }
    Toggle(stringResource(R.string.learn_fixes), stringResource(R.string.learn_fixes_detail), on, noteLines = Int.MAX_VALUE) { speech.learnFixes = it }
    if (!on) return
    val learned = remember(revision) { store.learned() }
    val off = remember(revision) { store.disabled() }
    if (learned.isEmpty()) {
        Rule()
        Label(stringResource(R.string.learn_fixes_empty), muted = true, size = 13,
            lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
    learned.forEach { fix ->
        Rule()
        Toggle(fix.heard + " → " + fix.meant, stringResource(R.string.learn_fixes_count, fix.count),
            fix.id !in off, default = true) { store.disable(fix.id, !it) }
    }
}
