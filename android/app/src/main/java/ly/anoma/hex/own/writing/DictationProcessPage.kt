package ly.anoma.hex.own

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.*
import ly.anoma.hex.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A short mode list, not a maze of nested menus. A mode's + appends a transformation and the sequence is executable order. */
@Composable internal fun DictationProcessPage(){
    val context=LocalContext.current;val store=remember{DictationProcess(context)}
    var enabled by remember{mutableStateOf(store.enabled)};var modes by remember{mutableStateOf(store.modes)}
    var selected by remember{mutableStateOf(store.selected)};var editing by remember{mutableStateOf(store.selected)}
    var opened by remember{mutableStateOf<String?>(null)};var add by remember{mutableStateOf(false)};var models by remember{mutableStateOf(false)}
    var apps by remember{mutableStateOf(false)};var appSearch by remember{mutableStateOf("")};var appChoices by remember{mutableStateOf<List<Pair<String,String>>?>(null)}
    var deadline by remember{mutableStateOf(false)};var minimum by remember{mutableStateOf(false)}
    LaunchedEffect(apps){
        if(!apps){appChoices=null;appSearch="";return@LaunchedEffect}
        appChoices=withContext(Dispatchers.IO){runCatching{
            val pm=context.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
                .map{it.activityInfo.packageName to it.loadLabel(pm).toString()}.distinctBy{it.first}.sortedBy{it.second.lowercase()}
        }.getOrDefault(emptyList())}
    }
    val mode=modes.firstOrNull{it.id==editing}?:modes.first()
    fun save(next:List<DictationPlan>){modes=next;store.modes=next}
    fun change(next:DictationPlan){save(modes.map{if(it.id==next.id)next else it})}
    fun step(next:DictationStep){change(mode.copy(steps=mode.steps.map{if(it.id==next.id)next else it}))}
    fun append(kind:DictationStep){if(mode.steps.size<DictationProcess.MAX_STEPS){change(mode.copy(steps=mode.steps+kind));opened=kind.id;add=false}}
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Label(stringResource(R.string.post_explanation),muted=true,size=14,mod=Modifier.padding(horizontal=7.dp))
        Card{Toggle(stringResource(R.string.post_enable),stringResource(R.string.post_enable_note),enabled,default=false){enabled=it;store.enabled=it}}
        Label(stringResource(R.string.post_modes),size=18,mod=Modifier.padding(horizontal=7.dp))
        Card{
            modes.forEachIndexed{i,preset->if(i>0)Rule();Entry(preset.name.ifBlank{stringResource(R.string.post_untitled)},
                preset.app.ifBlank{if(preset.id==selected)stringResource(R.string.post_default)else null},value=if(preset.id==mode.id)"✓"else "›",action={editing=preset.id;opened=null;add=false;models=false;apps=false;deadline=false;minimum=false})}
            if(modes.size<DictationProcess.MAX_MODES){Rule();Entry(stringResource(R.string.post_new_mode),value="+",action={val next=DictationProcess.mode(context.getString(R.string.post_untitled),listOf(DictationProcess.natural()));save(modes+next);editing=next.id;opened=null;apps=false;deadline=false;minimum=false})}
        }
        Card{
            if(mode.id!=DictationProcess.GLOBAL){PostField(mode.name,stringResource(R.string.post_mode_name),1){change(mode.copy(name=it.take(48)))};Rule()
                Entry(stringResource(R.string.post_select_app),value=mode.app.ifBlank{stringResource(R.string.post_any_app)},action={apps=!apps})
                if(apps){PostField(appSearch,stringResource(R.string.post_search_apps),1){appSearch=it.take(80)};Rule()
                    ChoiceRow(stringResource(R.string.post_any_app),selected=mode.app.isBlank()){change(mode.copy(app=""));apps=false}
                    val available=appChoices
                    if(available==null)Label(stringResource(R.string.post_loading_apps),muted=true,size=13,mod=Modifier.padding(16.dp))
                    else available.filter{it.first.contains(appSearch,true)||it.second.contains(appSearch,true)}.take(35).forEach{(id,title)->
                        val owner=modes.firstOrNull{it.id!=mode.id&&it.app==id}
                        if(owner==null)ChoiceRow(title,note=id,selected=mode.app==id){change(mode.copy(app=id));apps=false}
                        else Label("$title · ${owner.name}",muted=true,size=13,mod=Modifier.padding(horizontal=16.dp,vertical=10.dp))
                    }
                }
                Rule();PostField(mode.app,stringResource(R.string.post_app),1){change(mode.copy(app=it.trim().take(180)))};Rule()
                Label(stringResource(R.string.post_app_note),muted=true,size=12,mod=Modifier.padding(horizontal=16.dp,vertical=8.dp));Rule()}
            ChoiceRow(stringResource(R.string.post_use_default),selected=selected==mode.id){selected=mode.id;store.selected=selected}
            Rule();Entry(stringResource(R.string.post_model),value=mode.model?.let{stringResource(it.title)}?:stringResource(R.string.post_auto_model),action={models=!models})
            if(models){ChoiceRow(stringResource(R.string.post_auto_model),selected=mode.writer.isBlank()){change(mode.copy(writer=""));models=false}
                Writer.entries.filter{!it.grammarOnly&&(it.model.here(context)||it.model.name==mode.writer)}.forEach{writer->
                    ChoiceRow(stringResource(writer.title),note=if(writer.model.here(context))stringResource(R.string.post_on_phone)else stringResource(R.string.post_not_installed),selected=writer.model.name==mode.writer){change(mode.copy(writer=writer.model.name));models=false}
                }
                Label(stringResource(R.string.post_model_note),muted=true,size=12,mod=Modifier.padding(16.dp))}
            Rule();Entry(stringResource(R.string.post_deadline),value="${mode.deadline} s",action={deadline=!deadline})
            if(deadline)listOf(5,15,30,45,60,90).forEach{seconds->ChoiceRow("$seconds s",selected=mode.deadline==seconds){change(mode.copy(deadline=seconds));deadline=false}}
            Rule();Entry(stringResource(R.string.post_minimum),value=mode.minimum.toString(),action={minimum=!minimum})
            if(minimum)listOf(0,5,10,20,30,50,100).forEach{words->ChoiceRow(words.toString(),selected=mode.minimum==words){change(mode.copy(minimum=words));minimum=false}}
            if(mode.id!=DictationProcess.GLOBAL){Rule();Entry(stringResource(R.string.post_remove_mode),action={val next=modes.filterNot{it.id==mode.id};if(selected==mode.id){selected=DictationProcess.GLOBAL;store.selected=selected};save(next);editing=DictationProcess.GLOBAL;opened=null})}
        }
        Label(stringResource(R.string.post_steps),size=18,mod=Modifier.padding(horizontal=7.dp))
        Label(stringResource(R.string.post_steps_note),muted=true,size=13,mod=Modifier.padding(horizontal=7.dp))
        Card{
            mode.steps.forEachIndexed{i,row->
                if(i>0)Rule()
                Entry("${i+1} · ${row.name.ifBlank{stringResource(R.string.post_custom)}}",note=if(row.enabled)null else stringResource(R.string.keyboard_off),action={opened=if(opened==row.id)null else row.id})
                if(opened==row.id){
                    Toggle(stringResource(R.string.post_run_step),null,row.enabled,default=true){step(row.copy(enabled=it))}
                    Rule();PostField(row.name,stringResource(R.string.post_step_name),1){step(row.copy(name=it.take(48)))}
                    Rule();PostField(row.prompt,stringResource(R.string.post_instructions),6){step(row.copy(prompt=it.take(DictationProcess.MAX_PROMPT)))}
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                        if(i>0)Action(stringResource(R.string.post_up)){change(mode.copy(steps=mode.steps.toMutableList().apply{add(i-1,removeAt(i))}))}
                        if(i<mode.steps.lastIndex)Action(stringResource(R.string.post_down)){change(mode.copy(steps=mode.steps.toMutableList().apply{add(i+1,removeAt(i))}))}
                        Action(stringResource(R.string.post_remove_step)){change(mode.copy(steps=mode.steps.filterNot{it.id==row.id}));opened=null}
                    }
                }
            }
            if(mode.steps.size<DictationProcess.MAX_STEPS){if(mode.steps.isNotEmpty())Rule();Entry(stringResource(R.string.post_add),value="+",action={add=!add})}
            if(add&&mode.steps.size<DictationProcess.MAX_STEPS){
                listOf(Way.Fix,Way.Clearer,Way.Points,Way.Shorter,Way.Formal,Way.Friendlier).forEach{way->Rule();Entry(stringResource(way.title),action={append(DictationProcess.step(context.getString(way.title),way.asks))})}
                Rule();Entry(stringResource(R.string.post_coding),action={append(DictationProcess.step(context.getString(R.string.post_coding),"Rewrite this as a clear instruction for a coding agent, preserving requirements and uncertainty. Do not solve the task."))})
                Rule();Entry(stringResource(R.string.post_custom),action={append(DictationProcess.step(context.getString(R.string.post_custom),""))})
            }
        }
    }
}
@Composable private fun PostField(value:String,hint:String,lines:Int,change:(String)->Unit){
    val ink=hexColorResource(R.color.ink)
    BasicTextField(value,change,Modifier.fillMaxWidth().heightIn(min=48.dp).semantics{contentDescription=hint}.padding(horizontal=16.dp,vertical=12.dp),
        maxLines=lines,singleLine=lines==1,textStyle=TextStyle(color=ink,fontFamily=inter,fontSize=15.sp),cursorBrush=SolidColor(ink),
        decorationBox={field->Column(verticalArrangement=Arrangement.spacedBy(4.dp)){Label(hint,muted=true,size=12);field()}})
}
