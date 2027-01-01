package ly.anoma.hex.own

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.speech.DictationLanguage
import java.text.NumberFormat
import kotlin.math.sqrt

internal enum class ModelOrder(val title: Int, val detail: Int) {
    Accuracy(R.string.model_order_accuracy, R.string.model_order_accuracy_detail),
    Speed(R.string.model_order_speed, R.string.model_order_speed_detail),
    Size(R.string.model_order_size, R.string.model_order_size_detail)
}

/** One language's models, in an order that can be told. Only figures from one and the same test are compared, so those models
 * come first, then those with a figure from another test for [language], then those without one. */
internal class ModelRanking(context: Context, val language: DictationLanguage, models: List<Model>,
                            /** The ones that can be recommended as they are: they write every language in use. */
                            offered: List<Model>) {
    /** [same]: from the test this language is ordered by. */
    data class Errors(val percent: Double, val same: Boolean, val letters: Boolean)
    val name: String = java.util.Locale.forLanguageTag(language.code).getDisplayLanguage(java.util.Locale.getDefault()).ifBlank { language.label }
    private val able = models.filter { it.writes(language) }
    private val advised: List<Pair<Model, Badge>> = Models.advice(context, language)
    // A reviewed comparison, while its files are the reviewed ones, else the named test that most models share.
    private val study = studies.firstOrNull { it.language == language.code && it.current(models) }
    private val shared = if (study != null) null else able.mapNotNull { it.test?.takeIf { test -> test.language == language.code }?.dataset }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    private val rates = able.mapNotNull { model -> find(model)?.let { model.id to it } }.toMap()
    private val best = rates.values.filter { it.same }.takeIf { it.size > 1 }?.minOf { it.percent }
    val compared get() = best != null
    val measured get() = rates.isNotEmpty()
    private val open = offered.filter { it in able }
    private val fastest = able.mapNotNull { it.speed }.maxOrNull()

    private fun find(model: Model): Errors? {
        study?.wer?.get(model.id)?.let { return Errors(it.toDouble(), true, false) }
        val test = model.test?.takeIf { it.language == language.code } ?: return null
        return model.errors?.let { Errors(it, test.dataset != null && test.dataset == shared, test.letters) }
    }

    fun errors(model: Model) = rates[model.id]
    fun accuracy(model: Model) = errors(model)?.takeIf { it.same }?.let { rate -> best?.let { (it / rate.percent).toFloat() } }
    fun speed(model: Model) = model.speed?.let { sqrt(it.toFloat() / fastest!!) }

    private val advice: List<String> = advised.map { it.first.id }
    private fun place(model: Model): Int = advice.indexOf(model.id).let { if (it < 0) advice.size else it }

    private val recommended = advised.firstOrNull { it.second == Badge.Recommended }?.first?.id

    /** What some model is the first at among [open], and all that are level there, the advised one leading. */
    private val firsts: List<Pair<Int, List<Model>>> = listOf(
        R.string.own_badge_recommended to open.filter { it.id == recommended },
        R.string.own_badge_accurate to open.filter { rates[it.id]?.same == true }.takeIf { it.size > 1 }.level { rates.getValue(it.id).percent },
        R.string.own_badge_fastest to open.filter { it.speed != null }.level { -it.speed!!.toDouble() },
        R.string.model_smallest to open.takeIf { it.size > 1 }.level { it.bytes.toDouble() })
        .filter { it.second.isNotEmpty() }.map { (title, level) -> title to level.sortedBy(::place) }
    private fun List<Model>?.level(by: (Model) -> Double): List<Model> {
        val least = this?.minOfOrNull(by) ?: return emptyList()
        return filter { by(it) == least }
    }
    val picks: List<Pair<Int, Model>> = firsts.map { (title, level) -> title to level.first() }
    fun badges(model: Model) = firsts.filter { (_, level) -> level.any { it.id == model.id } }.map { it.first }

    fun sorted(models: List<Model>, by: ModelOrder): List<Model> {
        val accurate = compareBy<Model>({ errors(it)?.same != true }, { errors(it)?.percent ?: Double.MAX_VALUE }, { it.id != recommended }, { it.bytes })
        return models.sortedWith(when (by) {
            ModelOrder.Accuracy -> accurate
            ModelOrder.Speed -> compareByDescending<Model> { it.speed ?: 0 }.then(accurate)
            ModelOrder.Size -> compareBy<Model> { it.bytes }.then(accurate)
        })
    }
}

/** A short bar and what it stands for. An empty one can't be compared. */
@Composable
internal fun Measure(title: Int, share: Float?, value: String) {
    val name = stringResource(title)
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$name, $value" }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Label(name, size = 13, muted = true, mod = Modifier.width(66.dp))
        Box(Modifier.width(72.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(colorResource(R.color.modifier))) {
            if (share != null) Box(Modifier.fillMaxWidth(share.coerceIn(.04f, 1f)).height(6.dp).background(colorResource(R.color.accent), RoundedCornerShape(3.dp)))
        }
        Label(value, size = 13, muted = share == null, mod = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Badges(titles: List<Int>) {
    if (titles.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (title in titles) Box(Modifier.background(colorResource(R.color.modifier), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
            Label(stringResource(title), size = 12, weight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun ModelMeasures(ranking: ModelRanking, model: Model) {
    val number = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1; minimumFractionDigits = 1 }
    val errors = ranking.errors(model)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Badges(ranking.badges(model))
        if (errors != null) Measure(R.string.model_order_accuracy, ranking.accuracy(model), number.format(errors.percent).let {
            stringResource(if (errors.letters) R.string.model_errors_letters else if (errors.same || !ranking.compared) R.string.model_errors else R.string.model_errors_other, it)
        })
        if (model.speed != null) Measure(R.string.model_order_speed, ranking.speed(model), stringResource(R.string.model_speed, model.speed))
    }
}
