package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

/** Small, offline public API fact snapshot. No app-side lookup/download or model choice occurs here. */
internal object ModelCatalogFacts {
    data class Repository(val id:String,val publisher:String?,val created:String?,val likes:Long?,val downloads:Long?,val allTime:Long?,val snapshot:String?=null) {
        val url get()="https://huggingface.co/$id"
    }
    data class Benchmark(val language:String,val dataset:String,val metric:String,val percent:Double,val key:String,
                         val publisher:String?,val schema:Int?) {
        // A shared named dataset alone does not establish one evaluator or metric.
        val group get()=if(publisher!=null&&schema!=null)"$publisher:$schema:$language:$metric:$key" else null
        fun comparable(other:Benchmark)=group!=null&&group==other.group
    }
    data class ReportedRtf(val hardware:String,val backend:String,val value:Double)
    data class Artifact(val repo:Repository?,val upstream:List<Repository>,val sha:String,val revision:String,val filename:String,val format:String,
                        val quant:String?,val parameters:Long?,val architecture:String?,val license:String?,val verified:Boolean,
                        val benchmarks:List<Benchmark>,val reportedRtf:List<ReportedRtf>,val snapshot:String) {
        /** Upstream likes are for the source repository/family, never a particular conversion file. */
        val sourcePopularity get()=upstream.firstOrNull()?:repo?.takeIf{it.publisher!=null&&it.publisher !in setOf("handy-computer","audio-cpp")&&!it.id.contains("gguf",true)}
        fun forLanguage(language:String)=benchmarks.filter{it.language==language}
    }
    private var loaded:JSONObject?=null
    private val speechCache=HashMap<String,Artifact?>()
    private val voiceCache=HashMap<String,Artifact?>()
    private val autoCache=HashMap<String,Artifact?>()
    @Synchronized private fun data(context:Context):JSONObject=loaded?:runCatching{
        context.applicationContext.assets.open("models/catalog-metadata.json").bufferedReader().use{JSONObject(it.readText())}
    }.getOrDefault(JSONObject()).also{loaded=it}
    private fun JSONObject.text(key:String)=optString(key).takeIf{it.isNotBlank()&&it!="null"}
    private fun JSONObject.count(key:String)=if(has(key))optLong(key,-1).takeIf{it>=0}else null
    private fun repo(root:JSONObject,id:String?):Repository? {
        if(id==null)return null
        val one=root.optJSONObject("repos")?.optJSONObject(id)?:return null
        return Repository(id,one.text("publisher"),one.text("created"),one.count("likes"),one.count("downloads"),one.count("downloadsAllTime"),one.text("asOf"))
    }
    private fun artifact(root:JSONObject,kind:String,id:String):Artifact? {
        val row=root.optJSONObject(kind)?.optJSONObject(id)?:return null
        val source=repo(root,row.text("repo"));val upstream=row.optJSONArray("upstream")
        val originals=if(upstream==null)emptyList()else (0 until upstream.length()).mapNotNull{repo(root,upstream.optString(it))}
        val benchmarks=row.optJSONArray("benchmarks");val schema=row.count("benchmarkSchema")?.toInt()
        val tests=if(benchmarks==null)emptyList()else (0 until benchmarks.length()).mapNotNull{at->
            val one=benchmarks.optJSONObject(at)?:return@mapNotNull null
            val value=one.optDouble("percent",Double.NaN).takeIf{it.isFinite()&&it in 0.0..300.0}?:return@mapNotNull null
            Benchmark(one.optString("language"),one.optString("dataset"),one.optString("metric"),value,one.optString("key"),source?.publisher,schema)
        }
        val speeds=row.optJSONArray("reportedRtf")
        val rtf=if(speeds==null)emptyList()else (0 until speeds.length()).mapNotNull{at->
            val one=speeds.optJSONObject(at)?:return@mapNotNull null
            val value=one.optDouble("reported",Double.NaN).takeIf{it.isFinite()&&it>=0}?:return@mapNotNull null
            ReportedRtf(one.optString("hardware"),one.optString("backend"),value)
        }
        return Artifact(source,originals,row.optString("sha"),row.optString("revision"),row.optString("filename"),row.optString("format"),row.text("quant"),row.count("params"),row.text("architecture"),row.text("license"),row.optBoolean("pinVerified"),tests,rtf,row.text("verifiedAt")?:root.optString("completedAtUtc",root.optString("asOf")))
    }
    fun snapshot(context:Context)=data(context).optString("completedAtUtc",data(context).optString("asOf"))
    @Synchronized fun speech(context:Context,model:Model):Artifact? {
        if(model.id !in speechCache)speechCache[model.id]=artifact(data(context),"speech",model.id)
        return speechCache[model.id]?.takeIf{model.store.matchesPin(it.sha,it.revision)}
    }
    @Synchronized fun voice(context:Context,model:VoiceModel):Artifact? {
        if(model.id !in voiceCache)voiceCache[model.id]=artifact(data(context),"voices",model.id)
        return voiceCache[model.id]?.takeIf{model.files.firstOrNull()?.matchesPin(it.sha,it.revision)==true}
    }
    @Synchronized fun automatic(context:Context,id:String):Artifact? {
        val store=when(id){"whisper-small"->ly.anoma.hex.speech.ModelStore.small;"parakeet-tdt_ctc-110m"->ly.anoma.hex.speech.ModelStore.english;else->return null}
        if(id !in autoCache)autoCache[id]=artifact(data(context),"automatic",id)
        return autoCache[id]?.takeIf{store.matchesPin(it.sha,it.revision)}
    }
    fun matches(context:Context,model:Model,query:String):Boolean {
        if(query.isBlank())return true
        val facts=speech(context,model)
        val languageNames=ly.anoma.hex.speech.DictationLanguage.entries.filter(model::writes).joinToString(" "){it.label+" "+Locale.forLanguageTag(it.code).getDisplayLanguage(Locale.getDefault())}
        val names=listOf(model.id,model.name,model.languages.joinToString(" "),languageNames,facts?.repo?.id.orEmpty(),facts?.upstream?.joinToString(" "){it.id}.orEmpty(),facts?.quant.orEmpty(),facts?.architecture.orEmpty(),facts?.format.orEmpty())
        return query.lowercase(Locale.ROOT).split(Regex("\\s+")).filter(String::isNotBlank).all{part->names.any{part in it.lowercase(Locale.ROOT)}}
    }
}

@Composable private fun exactNumber(value:Long)=NumberFormat.getIntegerInstance().format(value)
@Composable internal fun ModelCatalogFacts.Artifact.summary():String {
    val formatLabel=listOfNotNull(format.takeIf(String::isNotEmpty),quant?.uppercase(Locale.ROOT),parameters?.let{number->
        val n=NumberFormat.getNumberInstance().apply{maximumFractionDigits=2}
        stringResource(if(number>=1_000_000_000)R.string.model_facts_params_b else R.string.model_facts_params_m,n.format(if(number>=1_000_000_000)number/1_000_000_000.0 else number/1_000_000.0))
    }).joinToString(" · ")
    val likes=sourcePopularity?.likes?.let{stringResource(R.string.model_facts_source_likes,exactNumber(it))}
    return listOfNotNull(formatLabel.takeIf(String::isNotEmpty),likes).joinToString(" · ")
}

@Composable private fun RepositoryRow(repo:ModelCatalogFacts.Repository,upstream:Boolean) {
    val uri=LocalUriHandler.current
    val title=stringResource(if(upstream)R.string.model_facts_upstream else R.string.model_facts_artifact_repo)
    val figures=listOfNotNull(repo.likes?.let{stringResource(R.string.model_facts_likes,exactNumber(it))},repo.downloads?.let{stringResource(R.string.model_facts_downloads,exactNumber(it))},repo.allTime?.let{stringResource(R.string.model_facts_all_time,exactNumber(it))}).joinToString(" · ")
    val note=listOfNotNull(repo.id,repo.created?.let{stringResource(R.string.model_facts_repo_created,it)},repo.snapshot?.let{stringResource(R.string.model_facts_snapshot,it)},figures.takeIf(String::isNotBlank)).joinToString("\n")
    Entry(title,note,value="↗",action={runCatching{uri.openUri(repo.url)}})
}

/** Detailed views use the exact bundled manifest pin: no popularity or benchmark is silently inherited by a changed file. */
@Composable internal fun ArtifactDetails(facts:ModelCatalogFacts.Artifact?,language:String?=null,showTests:Boolean=true) {
    if(facts==null){Label(stringResource(R.string.model_facts_missing),size=14,muted=true);return}
    val uri=LocalUriHandler.current
    Label(facts.filename,size=14)
    Label(facts.summary(),size=14)
    if(showTests&&facts.parameters==null)Label(stringResource(R.string.model_facts_params_unknown),size=13,muted=true)
    facts.architecture?.let{Label(stringResource(R.string.model_facts_architecture,it),size=14)}
    facts.license?.let{Label(stringResource(R.string.model_facts_license,it),size=14)}
    Label(stringResource(R.string.model_facts_snapshot,facts.snapshot),size=12,muted=true)
    facts.upstream.forEach{RepositoryRow(it,true)}
    facts.repo?.let{RepositoryRow(it,false)}
    if(facts.verified&&facts.repo!=null)Entry(stringResource(R.string.model_facts_pinned_source),facts.revision.take(12),value="↗",action={runCatching{uri.openUri("${facts.repo.url}/tree/${facts.revision}")}})
    Label(stringResource(R.string.model_facts_popularity_note),size=13,muted=true)
    if(!showTests)return
    val tests=if(language==null)facts.benchmarks else facts.forLanguage(language)
    if(tests.isEmpty())Label(stringResource(R.string.model_facts_no_exact_test),size=14,muted=true)
    else {
        val format=NumberFormat.getNumberInstance().apply{maximumFractionDigits=2;minimumFractionDigits=1}
        Label(stringResource(R.string.model_facts_exact_tests),size=14)
        for(test in tests)Label(stringResource(R.string.model_facts_test_row,test.metric,format.format(test.percent),test.dataset,test.language.uppercase(Locale.ROOT)),size=13)
        Label(stringResource(R.string.model_facts_test_note),size=13,muted=true)
    }
    if(facts.reportedRtf.isNotEmpty())GuideDetails(R.string.model_facts_rtf){
        val format=NumberFormat.getNumberInstance().apply{maximumFractionDigits=2}
        for(one in facts.reportedRtf)Label("${one.hardware.replace('_',' ')} · ${one.backend} · ${format.format(one.value)}",size=13)
        Label(stringResource(R.string.model_facts_rtf_note),size=13,muted=true)
    }
}
