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
    Size(R.string.model_order_size, R.string.model_order_size_detail),
    Popularity(R.string.model_order_popularity,R.string.model_order_popularity_detail)
}

/** One language's models, in an order that can be told. Only figures from one and the same test are compared, so those models
 * come first, then those with a figure from another test for [language], then those without one. */
internal class ModelRanking(context: Context, val language: DictationLanguage, models: List<Model>,
                            /** The ones that can be recommended as they are: they write every language in use. */
                            offered: List<Model>,automaticId:String?=null,private val automaticName:String?=null) {
    /** [same]: from the test this language is ordered by. */
    data class Errors(val percent: Double,val same:Boolean,val letters:Boolean,val dataset:String?,val group:String?)
    data class Difference(val current:Double,val candidate:Double,val dataset:String,val metric:String,val reference:String) {
        val points get()=current-candidate
        val relative get()=if(current>0)points/current*100.0 else null
    }
    val name: String = java.util.Locale.forLanguageTag(language.code).getDisplayLanguage(java.util.Locale.getDefault()).ifBlank { language.label }
    private val able = models.filter { it.writes(language) }
    private val advised: List<Pair<Model, Badge>> = Models.advice(context, language)
    private val facts=able.associateWith{ModelCatalogFacts.speech(context,it)}
    // Existing reviewed, pinned comparisons remain primary. Otherwise use only
    // exact-quant cards from the same reported evaluator schema, language and metric.
    private val study=studies.firstOrNull{it.language==language.code&&it.current(models)}
    private val published=facts.mapValues{(_,record)->record?.forLanguage(language.code).orEmpty()}
    private val shared=if(study!=null)null else published.values.flatten().mapNotNull{it.group}.groupingBy{it}.eachCount().entries
        .filter{it.value>1}.sortedWith(compareByDescending<Map.Entry<String,Int>>{it.value}.thenBy{it.key}).firstOrNull()?.key
    private val rates=able.mapNotNull{model->find(model)?.let{model.id to it}}.toMap()
    private val best=rates.values.filter{it.same}.takeIf{it.size>1}?.minOf{it.percent}
    val compared get()=best!=null
    val measured get()=rates.isNotEmpty()
    private val open=offered.filter{it in able}
    private val fastest=able.mapNotNull{it.speed}.maxOrNull()
    private val selected=models.firstOrNull{it.id==Models.chosen(context)}
    private val automatic=if(Models.chosen(context).isEmpty())automaticId?.let{ModelCatalogFacts.automatic(context,it)}?.forLanguage(language.code).orEmpty()else emptyList()
    private fun find(model:Model):Errors? {
        val reviewed=study
        if(reviewed!=null)reviewed.wer[model.id]?.let{return Errors(it.toDouble(),true,false,null,"reviewed:${reviewed.source}:${reviewed.language}")}
        val samples=published[model].orEmpty()
        val exact=samples.firstOrNull{it.group!=null&&it.group==shared}?:samples.firstOrNull{it.dataset=="FLEURS"}?:samples.firstOrNull()
        if(exact!=null)return Errors(exact.percent,exact.group!=null&&exact.group==shared,exact.metric=="CER",exact.dataset,exact.group)
        // Historical catalog values without an identical named evaluation source
        // remain useful context, never a shared denominator or numerical ranking.
        val test=model.test?.takeIf{it.language==language.code}?:return null
        return model.errors?.let{Errors(it,false,test.letters,test.dataset,null)}
    }
    fun errors(model:Model)=rates[model.id]
    fun accuracy(model:Model)=errors(model)?.takeIf{it.same}?.let{rate->best?.let{if(rate.percent==0.0)1f else (it/rate.percent).toFloat()}}
    fun speed(model:Model)=model.speed?.takeIf{it>0}?.let{fastest?.takeIf{n->n>0}?.let{top->sqrt(it.toFloat()/top)}}
    fun popularity(model:Model)=facts[model]?.sourcePopularity?.likes
    fun againstSelected(model:Model):Difference? {
        val current=selected
        if(current?.id==model.id)return null
        if(current!=null){
            val a=errors(current);val b=errors(model)
            if(a!=null&&b!=null&&a.group!=null&&a.group==b.group&&a.letters==b.letters)
                return Difference(a.percent,b.percent,b.dataset?:"reviewed",if(b.letters)"CER" else "WER",current.name)
        }
        val reference=if(current!=null)published[current].orEmpty()else automatic
        val name=current?.name?:automaticName?:return null
        for(candidate in published[model].orEmpty())for(actual in reference)if(candidate.comparable(actual))
            return Difference(actual.percent,candidate.percent,candidate.dataset,candidate.metric,name)
        return null
    }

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
        val accurate = compareBy<Model>({ errors(it)?.same != true }, { errors(it)?.takeIf{rate->rate.same}?.percent ?: Double.MAX_VALUE }, { errors(it)==null }, { it.id != recommended }, { it.bytes })
        return models.sortedWith(when (by) {
            ModelOrder.Accuracy -> accurate
            ModelOrder.Speed -> compareByDescending<Model> { it.speed ?: 0 }.then(accurate)
            ModelOrder.Size -> compareBy<Model> { it.bytes }.then(accurate)
            ModelOrder.Popularity -> compareByDescending<Model>{popularity(it)?:-1L}.then(accurate)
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
    val number = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2; minimumFractionDigits = 1 }
    val errors = ranking.errors(model)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Badges(ranking.badges(model))
        if(errors!=null) {
            val reported=if(errors.dataset!=null)stringResource(R.string.model_facts_test_row,if(errors.letters)"CER" else "WER",number.format(errors.percent),errors.dataset,ranking.language.code.uppercase(java.util.Locale.ROOT))
                else number.format(errors.percent).let{stringResource(if(errors.letters)R.string.model_errors_letters else if(errors.same||!ranking.compared)R.string.model_errors else R.string.model_errors_other,it)}
            Measure(R.string.model_order_accuracy,ranking.accuracy(model),reported)
        }
        ranking.againstSelected(model)?.let{comparison->
            val points=number.format(kotlin.math.abs(comparison.points));val relative=comparison.relative?.let{number.format(kotlin.math.abs(it))}
            val dataset=if(comparison.dataset=="reviewed")stringResource(R.string.model_facts_reviewed)else comparison.dataset
            Label(stringResource(when{comparison.points>0->R.string.model_facts_better;comparison.points<0->R.string.model_facts_worse;else->R.string.model_facts_equal},points,comparison.metric,dataset,comparison.reference),size=13,muted=true)
            if(relative!=null&&comparison.points!=0.0)Label(stringResource(if(comparison.points>0)R.string.model_facts_relative_better else R.string.model_facts_relative_worse,relative),size=12,muted=true)
        }
        if (model.speed != null) Measure(R.string.model_order_speed, ranking.speed(model), stringResource(R.string.model_speed, model.speed))
    }
}
