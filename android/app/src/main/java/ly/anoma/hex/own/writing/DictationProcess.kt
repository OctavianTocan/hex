package ly.anoma.hex.own

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Desktop Hex's modes, rewrite instructions, deadline and ordered transformations, adapted to installed phone writers.
 * Nothing here saves a recording or transcript. A take receives an immutable plan before it opens its microphone. */
internal data class DictationStep(val id:String,val name:String,val prompt:String,val enabled:Boolean=true)
internal data class DictationPlan(val id:String,val name:String,val app:String="",val writer:String="",val deadline:Int=30,
                                  val minimum:Int=0,val steps:List<DictationStep>) {
    val active get()=steps.filter{it.enabled&&it.prompt.isNotBlank()}
    fun accepts(text:String)=text.isNotBlank()&&text.length<=Rewriter.LONGEST&&active.isNotEmpty()&&
        text.any{it.isLetter()}&&text.trim().split(Regex("\\s+")).size>=minimum
    val model get()=Writer.entries.firstOrNull{!it.grammarOnly&&it.model.name==writer}
}
internal class DictationProcess(context:Context){
    private val saved=context.getSharedPreferences(FILE,Context.MODE_PRIVATE)
    var enabled:Boolean
        get()=saved.getBoolean("enabled",false)
        set(value){saved.edit().putBoolean("enabled",value).apply()}
    var selected:String
        get()=saved.getString("selected",GLOBAL)?:GLOBAL
        set(value){saved.edit().putString("selected",value).apply()}
    var modes:List<DictationPlan>
        get()=runCatching{decode(saved.getString("modes",null))}.getOrDefault(defaults())
        set(value){saved.edit().putString("modes",encode(value)).apply()}
    fun plan(app:String?):DictationPlan? {
        if(!enabled)return null
        val all=modes
        return (all.firstOrNull{it.app.isNotBlank()&&it.app==app&&it.id!=GLOBAL}?:all.firstOrNull{it.id==selected}?:all.firstOrNull{it.id==GLOBAL})
            ?.takeIf{it.active.isNotEmpty()}
    }
    companion object {
        const val FILE="own.dictation.process"
        const val GLOBAL="global"
        const val MAX_MODES=8
        const val MAX_STEPS=6
        const val MAX_PROMPT=1200
        val DEADLINE=5..90
        val MINIMUM=0..100
        fun step(name:String,prompt:String)=DictationStep(UUID.randomUUID().toString(),name,prompt)
        fun mode(name:String,steps:List<DictationStep>)=DictationPlan(UUID.randomUUID().toString(),name,steps=steps)
        private const val NATURAL="Rewrite the transcript into clear, natural text while preserving the speaker's intended meaning."
        fun natural()=step("Clear and natural",NATURAL)
        private fun defaults()=listOf(DictationPlan(GLOBAL,"Global",steps=listOf(DictationStep("rewrite","Rewrite",NATURAL))))
        fun encode(modes:List<DictationPlan>):String=JSONArray().apply{modes.take(MAX_MODES).forEach{m->put(JSONObject().apply{
            put("id",m.id);put("name",m.name);put("app",m.app);put("writer",m.writer);put("deadline",m.deadline);put("minimum",m.minimum)
            put("steps",JSONArray().apply{m.steps.take(MAX_STEPS).forEach{s->put(JSONObject().put("id",s.id).put("name",s.name).put("prompt",s.prompt).put("enabled",s.enabled))}})
        })}}.toString()
        fun decode(raw:String?):List<DictationPlan>{
            if(raw.isNullOrBlank()||raw.length>100_000)return defaults()
            val source=JSONArray(raw);val modes=(0 until minOf(source.length(),MAX_MODES)).mapNotNull{index->
                val m=source.optJSONObject(index)?:return@mapNotNull null
                val id=m.optString("id").take(64).ifBlank{return@mapNotNull null}
                val rows=m.optJSONArray("steps")?:JSONArray()
                val steps=(0 until minOf(rows.length(),MAX_STEPS)).mapNotNull{j->val row=rows.optJSONObject(j)?:return@mapNotNull null
                    val key=row.optString("id").take(64).ifBlank{return@mapNotNull null}
                    DictationStep(key,row.optString("name").take(48),row.optString("prompt").take(MAX_PROMPT),row.optBoolean("enabled",true))
                }.distinctBy{it.id}
                DictationPlan(id,if(id==GLOBAL)"Global"else m.optString("name").take(48),if(id==GLOBAL)""else m.optString("app").take(180),m.optString("writer").take(80),
                    m.optInt("deadline",30).coerceIn(DEADLINE),m.optInt("minimum",0).coerceIn(MINIMUM),steps)
            }.distinctBy{it.id}
            return if(modes.any{it.id==GLOBAL})modes else (defaults()+modes).take(MAX_MODES)
        }
    }
}
