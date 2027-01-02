package ly.anoma.hex.own

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Fold
import ly.anoma.hex.Available
import ly.anoma.hex.Needs
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.CustomHeightRows
import ly.anoma.hex.Entry
import ly.anoma.hex.KeyClickRows
import ly.anoma.hex.KeyVibrationRows
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import android.net.Uri
import android.provider.Settings
import ly.anoma.hex.keyboard.ClipboardHistory
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.KeyClick
import ly.anoma.hex.label
import ly.anoma.hex.speech.DictationFixStore
import ly.anoma.hex.typing.AdaptiveTouchModel
import ly.anoma.hex.typing.AdaptiveTouchStore
import ly.anoma.hex.typing.TypingPreferences

/** Settings › Typing: what happens to the words and marks as they are typed. */
@Composable
internal fun CorrectionsPage(typing: TypingPreferences, revision: Int) {
    val autocorrect = remember(revision) { typing.autocorrect }
    Heading(R.string.typing_corrections)
    Card {
        Switch(R.string.settings_autocorrect, R.string.settings_autocorrect_detail, autocorrect) { typing.autocorrect = it }
        Rule()
        Needs(autocorrect, R.string.settings_autocorrect) {
            SentenceCheckRow()
            Rule(); CorrectionNotice()
        }
    }
    Heading(R.string.typing_marks)
    Card {
        Switch(R.string.settings_auto_capitalisation, R.string.settings_auto_capitalisation_detail,
            remember(revision) { typing.autoCapitalize }) { typing.autoCapitalize = it }
        // The two halves of one habit: the space before a mark goes, the one after it comes.
        Rule(); Switch(R.string.marks_take_fix_space, R.string.own_marks_against,
            remember(revision) { typing.marksTakeFixSpace }) { typing.marksTakeFixSpace = it }
        Rule(); Switch(R.string.marks_keep_space, R.string.own_marks_space,
            remember(revision) { typing.marksKeepSpace }) { typing.marksKeepSpace = it }
        Rule(); Switch(R.string.closing_quote_takes_space, R.string.closing_quote_takes_space_detail,
            remember(revision) { typing.closingQuoteTakesSpace }) { typing.closingQuoteTakesSpace = it }
        Rule(); Toggle(stringResource(R.string.smart_quotes), stringResource(R.string.smart_quotes_detail),
            remember(revision) { typing.smartQuotes }) { typing.smartQuotes = it }
    }
}

/** Settings › Tap accuracy: which letter or word a tap means. The first switch is what all the others stand on. */
@Composable
internal fun AccuracyPage(typing: TypingPreferences, revision: Int) {
    val spatial = remember(revision) { typing.spatial }
    Label(stringResource(R.string.accuracy_note), size = 14, muted = true, lines = Int.MAX_VALUE,
        mod = Modifier.padding(horizontal = 16.dp))
    Card { Switch(R.string.settings_spatial, R.string.settings_spatial_detail, spatial) { typing.spatial = it } }
    Card { TouchRows(typing, revision) }
    Card { Needs(spatial, R.string.settings_spatial) {
        Toggle(stringResource(R.string.fast_taps), stringResource(R.string.fast_taps_detail),
            remember(revision) { typing.fastTaps }, noteLines = Int.MAX_VALUE) { typing.fastTaps = it }
        Rule(); Toggle(stringResource(R.string.letter_spaces), stringResource(R.string.letter_spaces_detail),
            remember(revision) { typing.letterSpaces }) { typing.letterSpaces = it }
        Rule(); Toggle(stringResource(R.string.shifted_words), stringResource(R.string.shifted_words_detail),
            remember(revision) { typing.shiftedWords }) { typing.shiftedWords = it }
    } }
}

/** Settings › Reset learning: every way to make the keyboard forget. What it learns is switched in [VocabularyPage] and [AccuracyPage]. */
@Composable
internal fun LearningPage(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    Label(stringResource(R.string.learning_forget_note), size = 13, muted = true, lines = Int.MAX_VALUE,
        mod = Modifier.padding(horizontal = 16.dp))
    Card {
        HabitForget()
        Rule(); ConfirmEntry(R.string.fit_reset_centres, R.string.forget_centres_note, remember(revision) { AdaptiveTouchStore.stored(context) }) {
            AdaptiveTouchStore.clear(context)
        }
        // While it is on the keyboard holds what it tuned and would write it again.
        Rule(); ConfirmEntry(R.string.forget_gain, R.string.forget_gain_note, !remember(revision) { typing.fastTaps }) { typing.forgetFastTapsGain() }
        Rule(); RefinementForget(typing,revision)
    }
    // The only one that clears fixes from dictation, and everything learned from touch with them.
    Card {
        ConfirmEntry(R.string.learn_fixes_delete, R.string.fit_delete_all, true) {
            DictationFixStore(context).clear(); AdaptiveTouchStore.clear(context); typing.forgetFastTapsGain()
            ThumbProfiles(context).forgetTraining()
        }
    }
}

/** A row that asks first; without anything to forget it says so and does nothing. */
@Composable
private fun ConfirmEntry(title: Int, note: Int, on: Boolean, act: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    Entry(stringResource(title), stringResource(note), value = if (on) "›" else "", noteLines = Int.MAX_VALUE,
        action = if (on) ({ asking = true }) else null)
    if (asking) ConfirmDialog(stringResource(title), { asking = false }, stringResource(note)) { asking = false; act() }
}

@Composable
private fun RefinementForget(typing:TypingPreferences,revision:Int) {
    val context = LocalContext.current
    val profiles = remember { ThumbProfiles(context) }
    val name = profiles.remembered
    val spoken = ly.anoma.hex.speech.SpeechPreferences(context).spoken
    val physical = typing.pinnedLayout ?: spoken.layout ?: ly.anoma.hex.speech.Spoken.English
    val layout = ThumbLayout.of(physical.layoutCode)
    val trained = remember(profiles.revision,name,layout,revision) { layout!=null && name.isNotEmpty() && profiles.load(name,layout).trained }
    ConfirmEntry(R.string.fit_reset_refinement,R.string.forget_refinement_note,trained) { layout?.let{profiles.resetRefinement(name,it)} }
}

/** Settings › Suggestions: what is offered while typing. */
@Composable
internal fun SuggestionsPage(typing: TypingPreferences, revision: Int, phrases: () -> Unit, hintLook: () -> Unit) {
    Card {
        Entry(stringResource(R.string.own_phrase_title), stringResource(R.string.own_phrase_summary), action = phrases)
        Rule(); Switch(R.string.settings_swear_words, R.string.settings_swear_words_detail,
            remember(revision) { typing.suggestSwearWords }) { typing.suggestSwearWords = it }
        Rule(); Toggle(stringResource(R.string.next_key), stringResource(R.string.next_key_detail),
            remember(revision) { typing.nextKey }, noteLines = Int.MAX_VALUE) { typing.nextKey = it }
        Rule(); Entry(stringResource(R.string.next_key_look), stringResource(R.string.next_key_look_note), action = hintLook)
        Rule(); Switch(R.string.expanded_suggestions, R.string.expanded_suggestions_detail,
            remember(revision) { typing.expandedSuggestions }) { typing.expandedSuggestions = it }
    }
    SuggestionTypographySettings(typing,revision)
    Heading(R.string.suggestions_emoji)
    Card {
        Switch(R.string.emoji_suggestions, R.string.emoji_suggestions_detail,
            remember(revision) { typing.emojiSuggestions }) { typing.emojiSuggestions = it }
        Rule(); Switch(R.string.emoji_search, R.string.emoji_search_detail, remember(revision) { typing.emojiSearch }) { typing.emojiSearch = it }
        Rule(); Toggle(stringResource(R.string.emoji_favourites), stringResource(R.string.emoji_favourites_detail),
            remember(revision) { typing.emojiFavourites }, noteLines = Int.MAX_VALUE) { typing.emojiFavourites = it }
    }
}

/** Settings › Gestures: swiping over the letters and how long a hold takes. The held Space and Delete follow (HexSettings). */
@Composable
internal fun SwipeRows(typing: TypingPreferences, revision: Int, holds: () -> Unit) {
    Card {
        Switch(R.string.settings_swipe, R.string.settings_swipe_detail, remember(revision) { typing.swipe }) { typing.swipe = it }
        Rule(); Entry(stringResource(R.string.own_futo), stringResource(R.string.own_futo_detail), noteLines = Int.MAX_VALUE)
        Rule(); val delay = remember(revision) { typing.holdDelay }
        ResetEntry(R.string.hold_delay, stringResource(R.string.hold_delay_detail),
            value = when (delay) {
                HoldDelay.Default -> stringResource(R.string.hold_delay_millis, delay.millis)
                HoldDelay.Custom -> stringResource(delay.label) + " · " + stringResource(R.string.hold_delay_millis, typing.holdKeysMillis)
                else -> stringResource(delay.label)
            },
            current = delay, default = HoldDelay.Default, action = holds,
            defaultLabel = stringResource(R.string.hold_delay_millis, HoldDelay.Default.millis)) { typing.holdDelay = it }
    }
}

@Composable
private fun TouchRows(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val on = remember(revision) { typing.adaptiveTouch }
    val paused = touchPause(typing)
    val detail = stringResource(R.string.adaptive_touch_detail)
    Toggle(stringResource(R.string.adaptive_touch),
        if (on && paused != null) stringResource(R.string.fit_paused, detail, paused) else detail,
        on, default = true) {
        typing.adaptiveTouch = it
    }
    if (on && paused == null) {
        // How far it has learned: labelled taps on one key plane, and whether any reads your own centres.
        val (taps, active) = remember(revision) { AdaptiveTouchStore.get(context).let { it.taps to it.anyActive } }
        Label(if (active) stringResource(R.string.settings_touch_ready)
            else stringResource(R.string.settings_touch_progress,taps,AdaptiveTouchModel.ACTIVE_TAPS,AdaptiveTouchModel.ACTIVE_SESSIONS),
            muted = true, size = 13, mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
    }
}
