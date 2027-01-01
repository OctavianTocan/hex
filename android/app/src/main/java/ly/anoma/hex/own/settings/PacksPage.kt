package ly.anoma.hex.own

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.inter
import ly.anoma.hex.speech.VocabularyPacks

// Localized presentation only. Pack IDs, terms, rules, saved choices and search by exact words are unchanged.
private val packTitles=mapOf(
    "accounting" to R.string.pack_title_accounting,
    "ai" to R.string.pack_title_ai,
    "anatomia_es" to R.string.pack_title_anatomia_es,
    "anatomy" to R.string.pack_title_anatomy,
    "anglicismos_es" to R.string.pack_title_anglicismos_es,
    "anime" to R.string.pack_title_anime,
    "apps" to R.string.pack_title_apps,
    "architecture" to R.string.pack_title_architecture,
    "aviation" to R.string.pack_title_aviation,
    "baking" to R.string.pack_title_baking,
    "belleza_es" to R.string.pack_title_belleza_es,
    "biology" to R.string.pack_title_biology,
    "boardgames" to R.string.pack_title_boardgames,
    "bookish" to R.string.pack_title_bookish,
    "brain" to R.string.pack_title_brain,
    "brands" to R.string.pack_title_brands,
    "building" to R.string.pack_title_building,
    "business" to R.string.pack_title_business,
    "cancer" to R.string.pack_title_cancer,
    "cars" to R.string.pack_title_cars,
    "chemistry" to R.string.pack_title_chemistry,
    "climate" to R.string.pack_title_climate,
    "coches_es" to R.string.pack_title_coches_es,
    "cocina_es" to R.string.pack_title_cocina_es,
    "coding" to R.string.pack_title_coding,
    "common" to R.string.pack_title_common,
    "comun_es" to R.string.pack_title_comun_es,
    "crypto" to R.string.pack_title_crypto,
    "databases" to R.string.pack_title_databases,
    "datascience" to R.string.pack_title_datascience,
    "dentist" to R.string.pack_title_dentist,
    "deporte_es" to R.string.pack_title_deporte_es,
    "design" to R.string.pack_title_design,
    "devops" to R.string.pack_title_devops,
    "drinks" to R.string.pack_title_drinks,
    "earth" to R.string.pack_title_earth,
    "ecommerce" to R.string.pack_title_ecommerce,
    "electronics" to R.string.pack_title_electronics,
    "embarazo_es" to R.string.pack_title_embarazo_es,
    "estudios_es" to R.string.pack_title_estudios_es,
    "fashion" to R.string.pack_title_fashion,
    "film" to R.string.pack_title_film,
    "finance" to R.string.pack_title_finance,
    "fitness" to R.string.pack_title_fitness,
    "food" to R.string.pack_title_food,
    "football" to R.string.pack_title_football,
    "games" to R.string.pack_title_games,
    "geography" to R.string.pack_title_geography,
    "government" to R.string.pack_title_government,
    "hardware" to R.string.pack_title_hardware,
    "heart" to R.string.pack_title_heart,
    "history" to R.string.pack_title_history,
    "hogar_es" to R.string.pack_title_hogar_es,
    "homecare" to R.string.pack_title_homecare,
    "hometech" to R.string.pack_title_hometech,
    "hr" to R.string.pack_title_hr,
    "immigration" to R.string.pack_title_immigration,
    "impuestos_es" to R.string.pack_title_impuestos_es,
    "insurance" to R.string.pack_title_insurance,
    "investing" to R.string.pack_title_investing,
    "labtests" to R.string.pack_title_labtests,
    "legal" to R.string.pack_title_legal,
    "leyes_es" to R.string.pack_title_leyes_es,
    "linux" to R.string.pack_title_linux,
    "logistics" to R.string.pack_title_logistics,
    "lugares_es" to R.string.pack_title_lugares_es,
    "marketing" to R.string.pack_title_marketing,
    "maths" to R.string.pack_title_maths,
    "mechanical" to R.string.pack_title_mechanical,
    "medicine" to R.string.pack_title_medicine,
    "mind" to R.string.pack_title_mind,
    "mobiledev" to R.string.pack_title_mobiledev,
    "music" to R.string.pack_title_music,
    "names" to R.string.pack_title_names,
    "networking" to R.string.pack_title_networking,
    "nombres_es" to R.string.pack_title_nombres_es,
    "nutrition" to R.string.pack_title_nutrition,
    "palabras_es" to R.string.pack_title_palabras_es,
    "philosophy" to R.string.pack_title_philosophy,
    "photo" to R.string.pack_title_photo,
    "physics" to R.string.pack_title_physics,
    "places" to R.string.pack_title_places,
    "plants" to R.string.pack_title_plants,
    "pregnancy" to R.string.pack_title_pregnancy,
    "product" to R.string.pack_title_product,
    "programacion_es" to R.string.pack_title_programacion_es,
    "psicologia_es" to R.string.pack_title_psicologia_es,
    "realestate" to R.string.pack_title_realestate,
    "religion" to R.string.pack_title_religion,
    "romanian_names" to R.string.pack_title_romanian_names,
    "salud_es" to R.string.pack_title_salud_es,
    "science" to R.string.pack_title_science,
    "security" to R.string.pack_title_security,
    "space" to R.string.pack_title_space,
    "sports" to R.string.pack_title_sports,
    "support" to R.string.pack_title_support,
    "surnames" to R.string.pack_title_surnames,
    "tecnologia_es" to R.string.pack_title_tecnologia_es,
    "textiles" to R.string.pack_title_textiles,
    "trabajo_es" to R.string.pack_title_trabajo_es,
    "vet" to R.string.pack_title_vet,
    "vivienda_es" to R.string.pack_title_vivienda_es,
    "webdev" to R.string.pack_title_webdev,
    "woodwork" to R.string.pack_title_woodwork,
    "words" to R.string.pack_title_words,
    "worldfood" to R.string.pack_title_worldfood
)
private val packGroups=mapOf(
    "Creative" to R.string.pack_category_creative,
    "Culture" to R.string.pack_category_culture,
    "Engineering" to R.string.pack_category_engineering,
    "Español" to R.string.pack_category_espanol,
    "Everyday" to R.string.pack_category_everyday,
    "Food" to R.string.pack_category_food,
    "Games" to R.string.pack_category_games,
    "Health" to R.string.pack_category_health,
    "Home" to R.string.pack_category_home,
    "Names" to R.string.pack_category_names,
    "Science" to R.string.pack_category_science,
    "Sports" to R.string.pack_category_sports,
    "Technology" to R.string.pack_category_technology,
    "Work" to R.string.pack_category_work
)
private fun packTitle(context:android.content.Context,pack:VocabularyPacks.Pack)=packTitles[pack.id]?.let(context::getString)?:pack.name
private fun groupTitle(context:android.content.Context,group:String)=packGroups[group]?.let(context::getString)?:group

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
    val spanish=context.resources.configuration.locales[0].language=="es"
    val normalizedQuery=if(spanish)ly.anoma.hex.settingsSearchFold(words)else words
    val shown = packs.filter { pack ->
        val name=packTitle(context,pack);val group=groupTitle(context,pack.group)
        val matches=if(spanish)ly.anoma.hex.settingsSearchFold(name).contains(normalizedQuery,true)||ly.anoma.hex.settingsSearchFold(group).contains(normalizedQuery,true)
            else name.contains(normalizedQuery,true)||group.contains(normalizedQuery,true)
        words.isEmpty() || pack.name.contains(words,true) || pack.group.contains(words,true) || matches || pack.terms.any { it.contains(words,true) }
    }
    if (shown.isEmpty() && packs.isNotEmpty()) Label(stringResource(R.string.packs_none), muted = true, mod = Modifier.padding(horizontal = 8.dp))
    for ((group, some) in shown.groupBy { it.group }) key(group) {
        var open by rememberSaveable { mutableStateOf(false) }
        val all = words.isNotEmpty() || open
        Card {
            val here = some.count { it.id in chosen }
            Entry(groupTitle(context,group), pluralStringResource(R.plurals.packs_count, some.size, some.size) + if (here > 0) " · " + stringResource(R.string.packs_on, here) else "",
                if (words.isNotEmpty()) "" else if (open) "⌃" else "⌄", action = { open = !open })
            // Of a closed group those that are on.
            for (pack in some) if (all || pack.id in chosen) key(pack.id) {
                Rule()
                // What was searched for first, so that it is clear why this pack is here.
                val sample = (pack.terms.filter { words.isNotEmpty() && it.contains(words, true) } + pack.terms).distinct().take(6).joinToString()
                val language = if (pack.lang == "*") stringResource(R.string.packs_any) else Locale.forLanguageTag(pack.lang).let { it.getDisplayLanguage(it) }
                Toggle(packTitle(context,pack), stringResource(R.string.packs_detail, pack.terms.size, language, sample), pack.id in chosen) { now ->
                    choose(if (now) chosen + pack.id else chosen - pack.id)
                }
            }
            if (open && some.size > 1 && words.isEmpty()) {
                Rule()
                val ids = some.map { it.id }.toSet()
                val every = chosen.containsAll(ids)
                Action(stringResource(if (every) R.string.packs_group_off else R.string.packs_group_on, groupTitle(context,group))) { choose(if (every) chosen - ids else chosen + ids) }
            }
        }
    }
}
