package ly.anoma.hex.own

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.UserDictionary
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.inter
import java.util.Locale

/** One entry of Android's personal dictionary: a word, or the text a shortcut stands for. */
internal class OwnWord(val id: Long, val word: String, val shortcut: String, val locale: String?)

/** Android's personal dictionary, which every keyboard on the phone shares and only the one in use may read. */
internal object OwnWords {
    private const val FREQUENCY = 250

    /** Null when Android doesn't let Hex read it, as before the keyboard is turned on: it answers with nothing then. */
    fun all(context: Context): List<OwnWord>? = try {
        val on = context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == context.packageName }
        if (!on) null else context.contentResolver.query(UserDictionary.Words.CONTENT_URI, arrayOf(UserDictionary.Words._ID, UserDictionary.Words.WORD,
            UserDictionary.Words.SHORTCUT, UserDictionary.Words.LOCALE), null, null, "${UserDictionary.Words.WORD} COLLATE NOCASE")?.use {
            buildList { while (it.moveToNext()) add(OwnWord(it.getLong(0), it.getString(1).orEmpty(), it.getString(2).orEmpty(), it.getString(3))) }
        }
    } catch (_: RuntimeException) { null }

    /** Writes a new entry, or over the one with [id]; whether Android took it. */
    fun save(context: Context, id: Long?, word: String, shortcut: String, locale: String?): Boolean = try {
        val values = ContentValues().apply {
            put(UserDictionary.Words.WORD, word)
            put(UserDictionary.Words.SHORTCUT, shortcut.ifEmpty { null })
            put(UserDictionary.Words.LOCALE, locale)
            put(UserDictionary.Words.FREQUENCY, FREQUENCY)
        }
        if (id == null) context.contentResolver.insert(UserDictionary.Words.CONTENT_URI, values) != null
        else context.contentResolver.update(ContentUris.withAppendedId(UserDictionary.Words.CONTENT_URI, id), values, null, null) > 0
    } catch (_: RuntimeException) { false }

    fun delete(context: Context, id: Long): Boolean = try {
        context.contentResolver.delete(ContentUris.withAppendedId(UserDictionary.Words.CONTENT_URI, id), null, null) > 0
    } catch (_: RuntimeException) { false }
}

private const val SHOWN = 150

/** Settings › Vocabulary and replacements › Dictionary and shortcuts: the words Hex learned or was given, shortcuts that turn into longer texts, and the words it
 * was told never to suggest. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DictionaryPage() {
    val context = LocalContext.current
    val work = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var words by remember { mutableStateOf<List<OwnWord>?>(null) }
    var read by remember { mutableStateOf(false) }
    var looked by rememberSaveable { mutableStateOf("") }
    /** The entry being changed; 0 is a new one. */
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    var word by rememberSaveable { mutableStateOf("") }
    var shortcut by rememberSaveable { mutableStateOf("") }
    var locale by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    /** The entry deleted last, to bring back. */
    var gone by remember { mutableStateOf<OwnWord?>(null) }
    var refused by remember { mutableStateOf(Unwanted.all(context)) }
    var lessOften by remember { mutableStateOf(LessOften.all(context)) }
    LaunchedEffect(version) { words = withContext(Dispatchers.IO) { OwnWords.all(context) }; read = true }
    fun edit(entry: OwnWord?, start: String = "") {
        open = entry?.id ?: 0L; word = entry?.word ?: start; shortcut = entry?.shortcut.orEmpty(); locale = entry?.locale; failed = false
    }
    fun change(act: () -> Boolean) {
        work.launch {
            val done = withContext(Dispatchers.IO) { act() }
            failed = !done
            if (done) { open = null; version++ }
        }
    }

    Label(stringResource(R.string.own_dictionary_intro), muted = true, size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
    if (read && words == null) { Card { Entry(stringResource(R.string.own_dictionary_closed), titleLines = 4) }; return }
    val all = words.orEmpty()

    @Composable fun editor() {
        Field(word, stringResource(R.string.own_dictionary_word)) { word = it; failed = false }
        Rule()
        Field(shortcut, stringResource(R.string.own_dictionary_shortcut)) { shortcut = it.filterNot(Char::isWhitespace); failed = false }
        Rule()
        val every = listOf<String?>(null) + TwoLanguages.all
        val now = locale?.substringBefore('_')?.substringBefore('-')
        var choosing by remember(open) { mutableStateOf(false) }
        val allLanguages = stringResource(R.string.own_dictionary_every)
        Entry(stringResource(R.string.own_dictionary_language), value = language(now) ?: allLanguages,
            defaultLabel = allLanguages, dropdown = true, action = { choosing = !choosing })
        if (choosing) every.forEach { code ->
            Rule()
            ly.anoma.hex.ChoiceRow(language(code) ?: allLanguages, selected = now == code, factory = code == null) {
                locale = code
                choosing = false
            }
        }
        if (failed) Label(stringResource(R.string.own_dictionary_failed), muted = true, size = 13, mod = Modifier.padding(horizontal = 16.dp))
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Action(stringResource(R.string.own_dictionary_save)) {
                val plain = word.trim(); val id = open?.takeIf { it != 0L }
                if (plain.isNotEmpty()) { val (short, where) = shortcut to locale; change { OwnWords.save(context, id, plain, short, where) } }
            }
            Action(stringResource(R.string.own_dictionary_cancel)) { open = null }
            open?.takeIf { it != 0L }?.let { id ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    ly.anoma.hex.own.ConfirmAction(stringResource(R.string.own_dictionary_delete), all.firstOrNull { it.id == id }?.word) {
                        val entry = all.firstOrNull { it.id == id }
                        change { OwnWords.delete(context, id).also { if (it) gone = entry } }
                    }
                }
            }
        }
    }

    Card {
        if (open == 0L) editor() else Entry(stringResource(R.string.own_dictionary_add), value = "+", action = { edit(null) })
    }
    gone?.let { entry ->
        Card {
            Entry(stringResource(R.string.own_gone, entry.shortcut.ifEmpty { entry.word }), value = stringResource(R.string.own_gone_back), titleLines = 2, action = {
                change { OwnWords.save(context, null, entry.word, entry.shortcut, entry.locale).also { if (it) gone = null } }
            })
        }
    }
    if(read&&words!=null)Card{Entry(stringResource(R.string.typing_dictionary_counts),stringResource(R.string.typing_dictionary_counts_detail,all.count{it.shortcut.isEmpty()},all.count{it.shortcut.isNotEmpty()}),value="",titleLines=2)}
    if (all.size > 8) Card { Field(looked, stringResource(R.string.own_dictionary_search)) { looked = it } }
    val found = remember(all, looked) {
        val sought = looked.trim()
        if (sought.isEmpty()) all else all.filter { it.word.contains(sought, ignoreCase = true) || it.shortcut.contains(sought, ignoreCase = true) }
    }
    if (found.isNotEmpty()) Card {
        found.take(SHOWN).forEachIndexed { i, entry ->
            if (i > 0) Rule()
            if (open == entry.id) editor()
            else Entry(if (entry.shortcut.isEmpty()) entry.word else "${entry.shortcut} → ${entry.word}", language(entry.locale),
                action = { edit(entry) }, titleLines = 3)
        }
    }
    if (found.size > SHOWN) Label(stringResource(R.string.own_dictionary_more, SHOWN, found.size), muted = true, size = 14, lines = 2,
        mod = Modifier.padding(horizontal = 16.dp))
    if (read && found.isEmpty()) Label(stringResource(if (looked.isBlank()) R.string.own_dictionary_empty else R.string.own_dictionary_none),
        muted = true, size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
    if(lessOften.isNotEmpty()){
        Label(stringResource(R.string.suggestion_feedback_section),muted=true,size=14,mod=Modifier.padding(horizontal=16.dp).semantics{heading()})
        Card{lessOften.sorted().forEachIndexed{i,one->
            if(i>0)Rule()
            Row(Modifier.fillMaxWidth().heightIn(min=52.dp).padding(start=16.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
                Label(one,lines=2,mod=Modifier.weight(1f))
                Action(stringResource(R.string.suggestion_feedback_restore)){LessOften.change(context,one,false);lessOften=LessOften.all(context)}
            }
        }}
    }
    if (refused.isNotEmpty()) {
        Label(stringResource(R.string.own_unwanted), muted = true, size = 14, mod = Modifier.padding(horizontal = 16.dp).semantics { heading() })
        Card {
            refused.sorted().forEachIndexed { i, one ->
                if (i > 0) Rule()
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(one, lines = 2, mod = Modifier.weight(1f))
                    Action(stringResource(R.string.own_unwanted_allow)) { Unwanted.change(context, one, false); refused = Unwanted.all(context) }
                }
            }
        }
    }
}

private fun language(tag: String?): String? = tag?.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it.replace('_', '-')) }
    ?.let { it.getDisplayName(it).replaceFirstChar(Char::uppercase) }

@Composable private fun Field(value: String, hint: String, change: (String) -> Unit) {
    val ink = colorResource(R.color.ink)
    BasicTextField(value, change, Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = hint }
        .padding(horizontal = 16.dp, vertical = 14.dp), maxLines = 4,
        textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp), cursorBrush = SolidColor(ink),
        decorationBox = { field -> Box { if (value.isEmpty()) Label(hint, muted = true); field() } })
}
