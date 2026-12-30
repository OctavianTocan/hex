package ly.anoma.hex.own

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.inter
import ly.anoma.hex.speech.VocabularyPacks

/** Settings › Vocabulary packs: any number of them at once, each with its own switch. */
@Composable
internal fun PacksPage() {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(VocabularyPacks.chosen(context)) }
    var search by remember { mutableStateOf("") }
    val packs by produceState(emptyList<VocabularyPacks.Pack>()) { value = withContext(Dispatchers.IO) { VocabularyPacks.all(context) } }
    fun choose(ids: Set<String>) { VocabularyPacks.choose(context, ids); chosen = ids }
    val ink = colorResource(R.color.ink)
    val hint = stringResource(R.string.packs_search)
    Label(stringResource(R.string.packs_about), size = 14, muted = true, mod = Modifier.padding(horizontal = 8.dp))
    Card {
        BasicTextField(search, { search = it }, Modifier.fillMaxWidth().semantics { contentDescription = hint }.padding(16.dp), singleLine = true,
            textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp), cursorBrush = SolidColor(ink),
            decorationBox = { field -> Box { if (search.isEmpty()) Label(hint, muted = true); field() } })
        val on = packs.count { it.id in chosen }
        if (on > 0) {
            Rule()
            Action(pluralStringResource(R.plurals.packs_clear, on, on)) { choose(emptySet()) }
        }
    }
    val words = search.trim()
    val shown = packs.filter { pack -> words.isEmpty() || pack.name.contains(words, true) || pack.group.contains(words, true) || pack.terms.any { it.contains(words, true) } }
    if (shown.isEmpty() && packs.isNotEmpty()) Label(stringResource(R.string.packs_none), muted = true, mod = Modifier.padding(horizontal = 8.dp))
    for ((group, some) in shown.groupBy { it.group }) {
        Label(group, weight = FontWeight.Medium, mod = Modifier.padding(horizontal = 8.dp))
        Card {
            some.forEachIndexed { i, pack ->
                if (i > 0) Rule()
                // What was searched for first, so that it is clear why this pack is here.
                val sample = (pack.terms.filter { words.isNotEmpty() && it.contains(words, true) } + pack.terms).distinct().take(6).joinToString()
                val language = if (pack.lang == "*") stringResource(R.string.packs_any) else Locale.forLanguageTag(pack.lang).let { it.getDisplayLanguage(it) }
                Toggle(pack.name, stringResource(R.string.packs_detail, pack.terms.size, language, sample), pack.id in chosen) { now ->
                    choose(if (now) chosen + pack.id else chosen - pack.id)
                }
            }
            if (some.size > 1 && words.isEmpty()) {
                Rule()
                val ids = some.map { it.id }.toSet()
                val all = chosen.containsAll(ids)
                Action(stringResource(if (all) R.string.packs_group_off else R.string.packs_group_on, group)) { choose(if (all) chosen - ids else chosen + ids) }
            }
        }
    }
}
