package ly.anoma.hex.own

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.toArgb
import androidx.core.widget.doAfterTextChanged
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.*
import ly.anoma.hex.*
import ly.anoma.hex.R

internal object GrammarSettings {
    fun prefs(c: Context) = c.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun automatic(c: Context) = prefs(c).getBoolean("autoGrammar", true)
    fun underlineFixes(c: Context) = prefs(c).getBoolean("underlineFixes", true)
    fun pause(c: Context) = prefs(c).getInt("grammarPause", 650).coerceIn(250, 2000)
    val groups = linkedMapOf(
        R.string.grammar_words to listOf(R.string.grammar_spelling, R.string.grammar_word_choice, R.string.grammar_repeat),
        R.string.grammar_verbs to listOf(R.string.grammar_agreement, R.string.grammar_verb, R.string.grammar_pronoun,
            R.string.grammar_comparison, R.string.grammar_preposition),
        R.string.grammar_counting to listOf(R.string.grammar_article, R.string.grammar_number),
        R.string.grammar_mechanics to listOf(R.string.grammar_apostrophe, R.string.grammar_case, R.string.grammar_spacing)
    )
    fun key(c: Context, kind: Int) = "check." + c.resources.getResourceEntryName(kind)
    fun explanation(kind: Int) = when (kind) {
        R.string.grammar_spelling -> "Flag misspelled words."
        R.string.grammar_word_choice -> "Look for easily confused words in context."
        R.string.grammar_repeat -> "Flag a word typed twice in a row."
        R.string.grammar_agreement -> "Check that the verb matches its subject."
        R.string.grammar_verb -> "Look for a verb form that doesn’t fit the surrounding words."
        R.string.grammar_pronoun -> "Check pronoun forms such as I and me."
        R.string.grammar_comparison -> "Catch double comparisons such as more better."
        R.string.grammar_preposition -> "Check short connecting words such as in, on and to."
        R.string.grammar_article -> "Check a and an against the following word."
        R.string.grammar_number -> "Look for singular and plural forms that don’t match the quantity."
        R.string.grammar_apostrophe -> "Check apostrophes in contractions and possessives."
        R.string.grammar_case -> "Look for missing capitals."
        else -> "Check for missing or extra spaces."
    }
    fun check(c: Context, text: String): List<Grammar.Issue> {
        val prefs = prefs(c)
        return Grammar.check(text).filter { prefs.getBoolean(key(c, it.kind), true) }
    }
}

@Composable
internal fun CorrectionNotice() {
    val c = LocalContext.current
    var notice by remember { mutableStateOf(GrammarSettings.underlineFixes(c)) }
    Toggle(stringResource(R.string.notice_bar), stringResource(R.string.notice_bar_note), notice, default = true) {
        notice = it; GrammarSettings.prefs(c).edit().putBoolean("underlineFixes", it).apply()
    }
}

@Composable
internal fun GrammarSettingsPage(models: () -> Unit) {
    val c = LocalContext.current
    val prefs = GrammarSettings.prefs(c)
    var live by remember { mutableStateOf(Grammar.live(c)) }
    var automatic by remember { mutableStateOf(GrammarSettings.automatic(c)) }
    var pause by remember { mutableIntStateOf(GrammarSettings.pause(c)) }
    var revision by remember { mutableIntStateOf(0) }
    var sample by remember { mutableStateOf(c.getString(R.string.grammar_example)) }
    val nano by PhoneWriter.status.collectAsState()
    LaunchedEffect(Unit) { PhoneWriter.check() }
    var underline by remember { mutableStateOf(prefs.getBoolean("underlines", true)) }
    var spelling by remember { mutableStateOf(Spelling.on(c)) }
    SpellingSettings(spelling) { spelling = it; Spelling.turn(c, it) }
    Heading(R.string.grammar_quick)
    Card {
        Toggle(stringResource(R.string.grammar_hints), stringResource(R.string.grammar_intro), live, default = true) {
            live = it; Grammar.live(c, it)
        }
        Rule()
        // GrammarReview schedules both kinds of check on the same delay.
        ly.anoma.hex.Available(live || automatic || spelling, stringResource(R.string.need_grammar_checks)) {
            ly.anoma.hex.Available(android.os.Build.VERSION.SDK_INT >= 34, stringResource(R.string.need_grammar_marks)) {
                Toggle(stringResource(R.string.grammar_mark), stringResource(R.string.grammar_mark_detail), underline, default = true) {
                    underline = it
                    prefs.edit().putBoolean("underlines", it).apply()
                }
            }
            Rule()
            Percent(R.string.grammar_pace, pause, 250..2000, { pause = it }, R.string.review_millis, 650) {
                prefs.edit().putInt("grammarPause", pause).apply()
            }
        }
    }
    ly.anoma.hex.Fold(R.string.grammar_deeper, writingName(c,true)) {
    Card {
        Toggle(stringResource(R.string.grammar_auto), stringResource(R.string.grammar_auto_note), automatic,
            default = true, noteLines = Int.MAX_VALUE) {
            automatic = it; prefs.edit().putBoolean("autoGrammar", it).apply()
        }
        Rule()
        key(nano) {
            Entry(stringResource(R.string.model_role), writingName(c, true) + "\n" + stringResource(R.string.grammar_deeper_note), action = models)
        }
    }
    }
    ly.anoma.hex.Fold(R.string.rule_demo, stringResource(R.string.try_grammar)) {
    Card {
        Entry(stringResource(R.string.try_grammar))
        // Use Android’s native editor here so the keyboard can request exact glyph bounds.
        val ink = colorResource(R.color.ink).toArgb()
        androidx.compose.ui.viewinterop.AndroidView(factory = { context ->
            android.widget.EditText(context).apply {
                background = null
                textSize = 17f
                setTextColor(ink)
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setText(sample)
                doAfterTextChanged { sample = it.toString() }
            }
        }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
        Rule()
        val findings = remember(sample, revision) {
            if (sample.length <= 4000) GrammarSettings.check(c, sample) else emptyList()
        }
        if (sample.length > 4000) Entry(stringResource(R.string.grammar_long))
        else if (findings.isEmpty()) Entry(stringResource(R.string.grammar_clear))
        else for (item in findings.take(5)) {
            if (item.kind == R.string.grammar_spacing) Entry(stringResource(item.why), stringResource(item.kind))
            else Entry(item.original + " → " + item.suggestion, stringResource(item.kind))
        }
    }
    }
    for ((title, kinds) in GrammarSettings.groups) {
        ly.anoma.hex.Fold(title, kinds.take(2).joinToString(" · ") { c.getString(it) }) {
        Card {
            for ((i, kind) in kinds.withIndex()) key(kind) {
                val name = GrammarSettings.key(c, kind)
                var enabled by remember { mutableStateOf(prefs.getBoolean(name, true)) }
                if (i > 0) Rule()
                Toggle(stringResource(kind), GrammarSettings.explanation(kind), enabled, default = true) {
                    enabled = it; prefs.edit().putBoolean(name, it).apply(); revision++
                }
            }
        }
    }
}
}
