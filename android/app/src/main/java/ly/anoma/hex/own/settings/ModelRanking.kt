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
import androidx.compose.ui.res.colorResource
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

/** One language's models, in an order that can be told. An error rate counts only for the language it was measured in: a
 * model without one for [language] comes after those with one, never between them. */
internal class ModelRanking(context: Context, val language: DictationLanguage, models: List<Model>) {
    /** [sure]: the source says which recordings these were. */
    data class Errors(val percent: Double, val sure: Boolean, val letters: Boolean)
    private val able = models.filter { it.writes(language) }
    private val advised = Models.advice(context, language)
    private val rates = able.mapNotNull { model -> find(models, model)?.let { model.id to it } }.toMap()
    private val best = rates.values.minOfOrNull { it.percent }
    private val fastest = able.mapNotNull { it.speed }.maxOrNull()

    private fun find(all: List<Model>, model: Model): Errors? {
        model.test?.takeIf { it.language == language.code }?.let { test -> model.errors?.let { return Errors(it, test.dataset != null, test.letters) } }
        // A second language's figures come from a reviewed comparison, while its files are the reviewed ones.
        if (language.code == "en") return null
        return studies.firstOrNull { it.language == language.code && it.current(all) }?.wer?.get(model.id)?.let { Errors(it.toDouble(), true, false) }
    }

    fun errors(model: Model) = rates[model.id]
    fun accuracy(model: Model) = errors(model)?.let { (best!! / it.percent).toFloat() }
    fun speed(model: Model) = model.speed?.let { sqrt(it.toFloat() / fastest!!) }

    /** What a model is the first at, for its badges and the picks. A single measured model is the best of nothing. */
    val picks: List<Pair<Int, Model>> = listOfNotNull(
        advised.firstOrNull { it.second == Badge.Recommended }?.let { R.string.own_badge_recommended to it.first },
        able.filter { it.id in rates }.takeIf { it.size > 1 }?.minBy { rates.getValue(it.id).percent }?.let { R.string.own_badge_accurate to it },
        able.filter { it.speed != null }.takeIf { it.size > 1 }?.maxBy { it.speed!! }?.let { R.string.own_badge_fastest to it },
        able.takeIf { it.size > 1 }?.minBy { it.bytes }?.let { R.string.model_smallest to it })
    fun badges(model: Model) = picks.filter { it.second.id == model.id }.map { it.first }

    fun sorted(models: List<Model>, by: ModelOrder): List<Model> {
        val advice = advised.map { it.first.id }
        fun place(model: Model) = advice.indexOf(model.id).let { if (it < 0) advice.size else it }
        val accurate = compareBy<Model>({ errors(it)?.percent ?: Double.MAX_VALUE }, ::place, { it.bytes })
        return models.sortedWith(when (by) {
            ModelOrder.Accuracy -> accurate
            ModelOrder.Speed -> compareByDescending<Model> { it.speed ?: 0 }.then(accurate)
            ModelOrder.Size -> compareBy<Model> { it.bytes }.then(accurate)
        })
    }
}

/** A short bar and what it stands for. An empty one says that nobody has measured it. */
@Composable
internal fun Measure(title: Int, share: Float?, value: String) {
    val name = stringResource(title)
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$name, $value" }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Label(name, size = 13, muted = true, mod = Modifier.width(66.dp))
        Box(Modifier.width(72.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(colorResource(R.color.modifier))) {
            if (share != null) Box(Modifier.fillMaxWidth(share.coerceIn(.04f, 1f)).height(6.dp).background(colorResource(R.color.accent), RoundedCornerShape(3.dp)))
        }
        Label(value, size = 13, muted = share == null)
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
        Measure(R.string.model_order_accuracy, ranking.accuracy(model), when {
            errors == null -> stringResource(R.string.model_unmeasured, ranking.language.label)
            else -> stringResource(if (errors.letters) R.string.model_errors_letters else if (errors.sure) R.string.model_errors else R.string.model_errors_about, number.format(errors.percent))
        })
        Measure(R.string.model_order_speed, ranking.speed(model), model.speed?.let { stringResource(R.string.model_speed, it) } ?: stringResource(R.string.model_speed_unknown))
    }
}
