package ly.anoma.hex.own

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.*
import ly.anoma.hex.R
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.text.NumberFormat

@Composable internal fun TypingStatsPage() {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var enabled by remember{mutableStateOf(TypingStats.enabled)}
    var words by remember{mutableStateOf(TypingStats.words)}
    var details by remember{mutableStateOf(TypingStats.detailsEnabled)}
    var showDetails by remember{mutableStateOf(false)}
    var confirmExactExport by remember{mutableStateOf(false)}
    var exactPeriod by remember{mutableStateOf<TypingStats.Period?>(null)}
    var period by remember{mutableStateOf(TypingStats.Period.Week)}
    var refresh by remember{mutableIntStateOf(0)}
    var notice by remember{mutableStateOf("")}
    var saving by remember{mutableStateOf<TypingStats.Snapshot?>(null)}
    val data by produceState<TypingStats.Snapshot?>(null,period,refresh){ value=null;value=TypingStats.snapshot(period) }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        val snapshot=saving;saving=null
        if(uri!=null&&snapshot!=null)scope.launch {
            val ok=withContext(Dispatchers.IO){runCatching{
                context.contentResolver.openOutputStream(uri,"wt")?.use{it.write(snapshot.export().toByteArray(Charsets.UTF_8))}!=null
            }.getOrDefault(false)}
            notice=context.getString(if(ok)R.string.stats_exported else R.string.storage_error_log)
        }
    }
    val exactExport=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        val selected=exactPeriod;exactPeriod=null
        if(uri!=null&&selected!=null)scope.launch {
            val rows=TypingStats.exactExportSnapshot(selected)
            val ok=!TypingStats.failed&&withContext(Dispatchers.IO){runCatching{
                context.contentResolver.openOutputStream(uri,"wt")?.use{it.write(TypingStats.exportDetails(rows).toByteArray(Charsets.UTF_8))}!=null
            }.getOrDefault(false)}
            notice=context.getString(if(ok)R.string.stats_exact_exported else R.string.storage_error_log)
        }
    }
    val recentDetails by produceState<List<TypingStats.Detail>?>(null,period,refresh,showDetails){
        value=if(showDetails)TypingStats.detailSnapshot(period,12)else null
    }
    if(confirmExactExport)ConfirmDialog(stringResource(R.string.stats_exact_export),{confirmExactExport=false},stringResource(R.string.stats_exact_export_warning)){
        confirmExactExport=false;exactPeriod=period
        try{exactExport.launch("h4x-correction-details.json")}catch(_:RuntimeException){exactPeriod=null;notice=context.getString(R.string.storage_error_log)}
    }
    Label(stringResource(R.string.stats_intro),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=12.dp))
    Card {
        Toggle(stringResource(R.string.stats_enable),stringResource(R.string.stats_enable_note),enabled,default=false){ on->
            if(TypingStats.configure(on)){enabled=TypingStats.enabled;words=TypingStats.words;details=TypingStats.detailsEnabled;refresh++}
            else notice=context.getString(R.string.storage_error_log)
        }
    }
    Choice(listOf(R.string.stats_day,R.string.stats_week,R.string.stats_month,R.string.stats_year),period.ordinal,default=null,showReset=false){period=TypingStats.Period.entries[it]}
    data?.let { tally ->
        val start=LocalDate.ofEpochDay(tally.from);val end=LocalDate.ofEpochDay(tally.through)
        val date=DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(context.resources.configuration.locales[0])
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){
            Label(if(start==end)date.format(start)else "${date.format(start)} – ${date.format(end)}",size=13,muted=true,mod=Modifier.weight(1f))
            Action(stringResource(R.string.refresh_log)){refresh++}
        }
        val keys=tally.total("key");val active=tally.total("active_ms");val letters=tally.total("committed_letter")
        val wordsEnded=tally.total("word_ended");val takes=tally.total("dictation");val days=tally.activeDays()
        if(keys==0L&&takes==0L&&tally.total("correction_opportunity")==0L)Card {
            EmptyStats(enabled)
        }else{
            ActivityRecap(tally,period,keys,active,days,wordsEnded,letters)
            CorrectionRecap(tally)
            DictationRecap(tally)
            SignalsRecap(tally)
        }
        Card {
            Toggle(stringResource(R.string.stats_words),stringResource(R.string.stats_words_note),words,enabled=enabled,default=false){ on->
                if(TypingStats.configureWords(on)){words=TypingStats.words;details=TypingStats.detailsEnabled;refresh++}else notice=context.getString(R.string.storage_error_log)
            }
            Rule();StatsTitle(stringResource(R.string.stats_top_words))
            Ranking(tally.ranks("word").take(8),stringResource(R.string.stats_words_empty))
            Rule();StatsTitle(stringResource(R.string.stats_changed_spelling))
            Ranking(tally.ranks("changed_spelling").take(8),stringResource(R.string.stats_spelling_empty))
            Label(stringResource(R.string.stats_word_note),size=13,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(12.dp))
            Rule();Toggle(stringResource(R.string.stats_exact_history),stringResource(R.string.stats_exact_history_note),details,enabled=enabled&&words,default=false){on->
                if(TypingStats.configureDetails(on)){details=TypingStats.detailsEnabled;refresh++}else notice=context.getString(R.string.storage_error_log)
            }
            Rule();Entry(stringResource(R.string.stats_exact_show),stringResource(R.string.stats_exact_show_note),value=if(showDetails)"⌃" else "⌄",expanded=showDetails,action={showDetails=!showDetails})
            if(showDetails){
                StatsTitle(stringResource(R.string.stats_exact_words),stringResource(R.string.stats_exact_words_note))
                Ranking(tally.ranks("exact_word").take(8),stringResource(R.string.stats_words_empty))
                val recent=recentDetails
                if(recent==null)Label(stringResource(R.string.stats_loading),size=13,mod=Modifier.padding(12.dp))
                else if(recent.isEmpty())Label(stringResource(R.string.stats_exact_empty),size=13,muted=true,mod=Modifier.padding(12.dp))
                else for(event in recent)DetailRow(event)
            }
            Rule();Entry(stringResource(R.string.stats_exact_export),stringResource(R.string.stats_exact_export_note),action={if(exactPeriod==null)confirmExactExport=true})
            Rule();ConfirmAction(stringResource(R.string.stats_exact_clear)){scope.launch{val ok=TypingStats.clearDetails();notice=context.getString(if(ok)R.string.history_deleted else R.string.storage_error_log);refresh++}}
            Rule();ConfirmAction(stringResource(R.string.stats_clear_words)){scope.launch{val ok=TypingStats.clear(true);notice=context.getString(if(ok)R.string.history_deleted else R.string.storage_error_log);refresh++}}
        }
        Card {
            Entry(stringResource(R.string.stats_export),stringResource(R.string.stats_export_note),action={
                if(saving==null){saving=tally;try{export.launch("h4x-stats.json")}catch(_:RuntimeException){saving=null;notice=context.getString(R.string.storage_error_log)}}
            })
            Rule();ConfirmAction(stringResource(R.string.stats_clear_all)){scope.launch{val ok=TypingStats.clear(false);notice=context.getString(if(ok)R.string.history_deleted else R.string.storage_error_log);refresh++}}
        }
    }?:Label(stringResource(R.string.stats_loading),size=14,muted=true,mod=Modifier.padding(16.dp))
    if(notice.isNotEmpty())Label(notice,size=14,mod=Modifier.padding(12.dp))
    if(TypingStats.failed)Label(stringResource(R.string.storage_error_log),size=14,mod=Modifier.padding(12.dp))
}

@Composable private fun DetailRow(event:TypingStats.Detail) {
    val row=remember(event){runCatching{org.json.JSONObject(event.payload)}.getOrDefault(org.json.JSONObject())}
    val typed=row.optString("typed");val candidate=row.optString("candidate")
    val label=listOf(stringResource(when(event.reason){
        "DECODER_OPPORTUNITY"->R.string.stats_detail_opportunity
        "DECODER_CANDIDATE"->R.string.stats_detail_candidate
        "CORRECTION_ON_SPACE","CORRECTION_ON_MARK","SENTENCE_CORRECTED"->R.string.stats_detail_applied
        "CORRECTION_UNDONE","SENTENCE_UNDONE"->R.string.stats_detail_undo
        "PICK_OPPORTUNITY"->R.string.stats_detail_pick_attempt
        "PICK_ACCEPTED","PACK_PICK"->R.string.stats_detail_pick_accepted
        "TYPED_KEPT"->R.string.stats_detail_kept
        "FIXED_BY_HAND"->R.string.stats_detail_manual
        "learning_eligible"->R.string.stats_detail_learn_eligible
        "learning_shape","learning_alphabet","learning_blocked","learning_known","learning_disabled","learning_stand_in"->R.string.stats_detail_learn_skipped
        "dictionary_attempt"->R.string.stats_detail_learn_attempt
        "dictionary_persisted"->R.string.stats_detail_learn_saved
        "dictionary_already_present","dictionary_duplicate"->R.string.stats_detail_learn_existing
        "dictionary_field_changed","dictionary_unavailable"->R.string.stats_detail_learn_unavailable
        else->R.string.stats_detail_other
    }),row.optString("language"),row.optString("source")).filter{it.isNotBlank()&&it!="Other"}.joinToString(" · ")
    val offered=row.optJSONArray("shown")
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=7.dp)){
        if(typed.isNotEmpty()||candidate.isNotEmpty())Label(listOf(typed,candidate).filter(String::isNotEmpty).joinToString(" → "),weight=FontWeight.Medium,lines=Int.MAX_VALUE)
        Label(label,size=13,muted=true,lines=Int.MAX_VALUE)
        if(offered!=null&&offered.length()>0){
            val words=(0 until offered.length()).mapNotNull{offered.optJSONObject(it)?.let{one->"${one.optInt("slot")}. ${one.optString("word")}"}}
            Label(stringResource(R.string.stats_exact_candidates,words.joinToString(" · ")),size=13,muted=true,lines=Int.MAX_VALUE)
        }
    }
}
@Composable private fun StatsTitle(title:String,subtitle:String?=null) {
    Column(Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,top=16.dp,bottom=8.dp)) {
        Label(title,size=20,weight=FontWeight.SemiBold)
        subtitle?.let{Label(it,size=13,muted=true,lines=Int.MAX_VALUE)}
    }
}
private fun number(n:Long)=NumberFormat.getIntegerInstance().format(n)
private fun duration(ms:Long):String {
    val minutes=ms/60_000
    return if(minutes>=60)"${minutes/60}h ${minutes%60}m" else if(minutes>0)"${minutes}m" else if(ms in 1..999)"${ms} ms" else "${ms/1000}s"
}
@Composable private fun Figure(value:String,label:String,modifier:Modifier=Modifier) {
    Column(modifier.padding(12.dp)) {
        Label(value,size=27,weight=FontWeight.SemiBold,lines=1)
        Label(label,size=13,muted=true,lines=Int.MAX_VALUE)
    }
}
@Composable private fun EmptyStats(enabled:Boolean) {
    Box(Modifier.fillMaxWidth().height(116.dp),contentAlignment=Alignment.Center){
        val accent=hexColorResource(R.color.accent);val muted=hexColorResource(R.color.rule)
        Canvas(Modifier.size(120.dp,86.dp)) {
            val w=size.width/5;val h=size.height
            listOf(.28f,.47f,.36f,.72f,.55f).forEachIndexed{i,v->drawRoundRect(if(i==3)accent else muted,Offset(i*w+3.dp.toPx(),h*(1f-v)),Size(w-6.dp.toPx(),h*v),CornerRadius(7.dp.toPx()))}
            drawCircle(accent,radius=5.dp.toPx(),center=Offset(w*3.5f,h*.16f));drawCircle(accent.copy(alpha=.45f),radius=3.dp.toPx(),center=Offset(w*4.4f,h*.28f))
        }
    }
    StatsTitle(stringResource(R.string.stats_empty_title),stringResource(if(enabled)R.string.stats_empty_on else R.string.stats_empty_off))
}
@Composable private fun ActivityRecap(tally:TypingStats.Snapshot,period:TypingStats.Period,keys:Long,active:Long,days:Int,words:Long,letters:Long) {
    Card {
        StatsTitle(stringResource(R.string.stats_activity),stringResource(R.string.stats_activity_note))
        Row(Modifier.fillMaxWidth()) {Figure(number(keys),stringResource(R.string.stats_actions),Modifier.weight(1f));Figure(duration(active),stringResource(R.string.stats_active_time),Modifier.weight(1f))}
        val points=remember(tally,period){tally.activityPoints(period)}
        ActivityChart(points,period)
        Rule()
        Row(Modifier.fillMaxWidth()){
            Figure(if(active>=10_000)number(keys*60_000/active) else "–",stringResource(R.string.stats_actions_min),Modifier.weight(1f))
            Figure(number(days.toLong()),stringResource(R.string.stats_active_days),Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()){
            Figure(number(letters),stringResource(R.string.stats_letters),Modifier.weight(1f))
            Figure(number(words),stringResource(R.string.stats_word_actions),Modifier.weight(1f))
        }
        Label(stringResource(R.string.stats_speed_note),size=13,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(12.dp))
    }
}
@Composable private fun ActivityChart(points:List<Long>,period:TypingStats.Period) {
    val accent=hexColorResource(R.color.accent);val line=hexColorResource(R.color.rule);val muted=hexColorResource(R.color.quiet)
    val peak=points.maxOrNull()?:0L;val high=peak.coerceAtLeast(1L)
    val sum=points.sum();val description=stringResource(R.string.stats_chart_description,number(sum),number(peak))
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp)){
        Canvas(Modifier.fillMaxWidth().height(118.dp).semantics{contentDescription=description}) {
            for(i in 0..3)drawLine(line.copy(alpha=.45f),Offset(0f,size.height*i/3f),Offset(size.width,size.height*i/3f),strokeWidth=1.dp.toPx())
            val pitch=size.width/points.size.coerceAtLeast(1);val gap=minOf(pitch*.22f,4.dp.toPx())
            points.forEachIndexed{i,n->val h=if(n==0L)2.dp.toPx()else (size.height*.94f*n.toDouble()/high).toFloat().coerceAtLeast(3.dp.toPx());
                drawRoundRect(if(n==0L)muted.copy(alpha=.28f)else accent.copy(alpha=if(n==high)1f else .72f),Offset(i*pitch+gap/2,size.height-h),Size((pitch-gap).coerceAtLeast(1f),h),CornerRadius(minOf(5.dp.toPx(),pitch*.2f)))
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Label(if(period==TypingStats.Period.Day)"00:00"else stringResource(R.string.stats_range_start),size=12,muted=true);Label(if(period==TypingStats.Period.Day)"23:59"else stringResource(R.string.stats_range_end),size=12,muted=true)}
    }
}
@Composable private fun Ranking(values:List<Map.Entry<String,Long>>,empty:String) {
    if(values.isEmpty()){Label(empty,size=13,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(16.dp));return}
    val high=values.maxOf{it.value}.coerceAtLeast(1)
    val accent=hexColorResource(R.color.accent);val rule=hexColorResource(R.color.rule)
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        for((name,count) in values){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Label(name,size=14,lines=2,mod=Modifier.weight(1f));Label(number(count),size=14,weight=FontWeight.Medium)}
            Box(Modifier.fillMaxWidth().height(6.dp).background(rule.copy(alpha=.5f),RoundedCornerShape(6.dp))){Box(Modifier.fillMaxWidth((count.toFloat()/high).coerceIn(0f,1f)).fillMaxHeight().background(accent,RoundedCornerShape(6.dp)))}
        }
    }
}
@Composable private fun CorrectionRecap(tally:TypingStats.Snapshot) {
    Card {
        StatsTitle(stringResource(R.string.stats_correction),stringResource(R.string.stats_correction_note))
        val applied=tally.total("correction_applied");val undo=tally.total("correction_undo")
        Row(Modifier.fillMaxWidth()){Figure(number(applied),stringResource(R.string.stats_auto),Modifier.weight(1f));Figure(number(undo),stringResource(R.string.stats_undo),Modifier.weight(1f))}
        Row(Modifier.fillMaxWidth()){Figure(number(tally.total("correction_opportunity")),stringResource(R.string.stats_opportunity),Modifier.weight(1f));Figure(number(tally.total("correction_manual")),stringResource(R.string.stats_manual),Modifier.weight(1f))}
        Row(Modifier.fillMaxWidth()){Figure(number(tally.total("correction_candidate")),stringResource(R.string.stats_candidates),Modifier.weight(1f));Figure(number(tally.total("correction_kept")),stringResource(R.string.stats_own_spelling),Modifier.weight(1f))}
        Row(Modifier.fillMaxWidth()){Figure(number(tally.total("pick_accepted")),stringResource(R.string.stats_chosen),Modifier.weight(1f));Figure(number(tally.total("pack_accepted")),stringResource(R.string.stats_pack_picks),Modifier.weight(1f))}
        Rule();StatsTitle(stringResource(R.string.stats_observed_funnel),stringResource(R.string.stats_observed_funnel_note))
        val opportunitiesTotal=tally.total("correction_opportunity");val candidatesTotal=tally.total("correction_candidate")
        val rate:(Long, Long) -> String = {a,b->if(b>0)NumberFormat.getPercentInstance().apply{maximumFractionDigits=1}.format(a.toDouble()/b)else "–"}
        Row(Modifier.fillMaxWidth()){Figure(rate(candidatesTotal,opportunitiesTotal),stringResource(R.string.stats_candidate_rate),Modifier.weight(1f));Figure(rate(applied,candidatesTotal),stringResource(R.string.stats_apply_rate),Modifier.weight(1f))}
        Row(Modifier.fillMaxWidth()){Figure(rate(tally.total("pick_accepted"),tally.total("pick_attempt")),stringResource(R.string.stats_pick_rate),Modifier.weight(1f));Figure(number(tally.total("detail_dropped")),stringResource(R.string.stats_exact_dropped),Modifier.weight(1f))}
        val boundary=tally.ranks("decoder_terminal")
        if(boundary.isNotEmpty()){
            Rule();StatsTitle(stringResource(R.string.stats_decoder_observed),stringResource(R.string.stats_decoder_observed_note))
            Row(Modifier.fillMaxWidth()){Figure(number(tally.total("decoder_dispatch")),stringResource(R.string.stats_decoder_dispatch),Modifier.weight(1f));Figure(number(tally.total("decoder_observed")),stringResource(R.string.stats_decoder_suffix),Modifier.weight(1f))}
            // Several distinct unknown terminal reasons share one reader-facing category.
            val grouped=boundary.map{(key,value)->
                val name=if(key.endsWith("later outcome unknown"))stringResource(R.string.stats_decoder_unknown)else when(key){
                    "no candidate"->stringResource(R.string.stats_decoder_no_candidate)
                    "replacement dispatch failed"->stringResource(R.string.stats_decoder_failed)
                    "retained through subsequent edit"->stringResource(R.string.stats_decoder_retained)
                    "undo dispatched"->stringResource(R.string.stats_decoder_undone)
                    "changed or relocated after observation"->stringResource(R.string.stats_decoder_changed)
                    else->key
                };name to value
            }.groupingBy{it.first}.fold(0L){n,row->n+row.second}.entries.sortedByDescending{it.value}
            Ranking(grouped,stringResource(R.string.stats_no_breakdown))
        }
        Rule();StatsTitle(stringResource(R.string.stats_sources))
        Ranking(tally.ranks("correction_applied_source").take(6),stringResource(R.string.stats_no_breakdown))
        if(tally.total("vocab_query_pass")>0||tally.total("vocab_terminal")>0){
            Rule();StatsTitle(stringResource(R.string.stats_vocab_funnel),stringResource(R.string.stats_vocab_funnel_note))
            Row(Modifier.fillMaxWidth()){Figure(number(tally.total("vocab_queryEligible")),stringResource(R.string.stats_vocab_eligible),Modifier.weight(1f));Figure(number(tally.total("vocab_prefixMatches")),stringResource(R.string.stats_vocab_matches),Modifier.weight(1f))}
            Row(Modifier.fillMaxWidth()){Figure(number(tally.total("vocab_qualified")),stringResource(R.string.stats_vocab_qualified),Modifier.weight(1f));Figure(number(tally.total("vocab_rankDroppedPack")),stringResource(R.string.stats_vocab_rank_dropped),Modifier.weight(1f))}
            Row(Modifier.fillMaxWidth()){Figure(number(tally.total("vocab_offeredPackSlots")),stringResource(R.string.stats_vocab_published),Modifier.weight(1f));Figure(number(tally.total("vocab_drawnPackSlots")),stringResource(R.string.stats_vocab_drawn),Modifier.weight(1f))}
            Row(Modifier.fillMaxWidth()){Figure(number(tally.total("vocab_acceptedPackSlots")),stringResource(R.string.stats_vocab_accepted),Modifier.weight(1f));Figure(number(tally.total("vocab_contextRejected")),stringResource(R.string.stats_vocab_context_rejected),Modifier.weight(1f))}
            StatsTitle(stringResource(R.string.stats_vocab_drawn_sources),stringResource(R.string.stats_pack_sources_note))
            Ranking(tally.ranks("vocab_pack_drawn_slot").take(8),stringResource(R.string.stats_no_breakdown))
        }
        val selectedPacks=tally.ranks("pack_source_accepted")
        if(selectedPacks.isNotEmpty()){Rule();StatsTitle(stringResource(R.string.stats_pack_sources),stringResource(R.string.stats_pack_sources_note));Ranking(selectedPacks.take(8),stringResource(R.string.stats_no_breakdown))}
        val slots=tally.ranks("pick_accepted_slot")
        if(slots.isNotEmpty()){Rule();StatsTitle(stringResource(R.string.stats_pick_slots));Ranking(slots,stringResource(R.string.stats_no_breakdown))}
        Rule();StatsTitle(stringResource(R.string.stats_languages))
        Ranking(tally.ranks("language_key").take(6),stringResource(R.string.stats_no_breakdown))
        Rule();StatsTitle(stringResource(R.string.stats_pack_setup),stringResource(R.string.stats_pack_setup_note))
        val opportunities=tally.ranks("correction_opportunity_setup").take(6)
        val appliedBy=tally.ranks("correction_applied_setup").associate{it.key to it.value}
        val undoBy=tally.ranks("correction_undo_setup").associate{it.key to it.value}
        if(opportunities.isEmpty())Ranking(emptyList(),stringResource(R.string.stats_no_breakdown))else for((name,n)in opportunities)Column(Modifier.padding(horizontal=16.dp,vertical=7.dp)){
            Label(name,size=15,weight=FontWeight.Medium);Label(stringResource(R.string.stats_setup_row,number(n),number(appliedBy[name]?:0),number(undoBy[name]?:0)),size=13,muted=true,lines=Int.MAX_VALUE)
        }
    }
}
@Composable private fun DictationRecap(tally:TypingStats.Snapshot) {
    Card {
        StatsTitle(stringResource(R.string.stats_dictation),stringResource(R.string.stats_dictation_note))
        Row(Modifier.fillMaxWidth()){Figure(number(tally.total("dictation")),stringResource(R.string.stats_takes),Modifier.weight(1f));Figure(duration(tally.total("dictation_audio_ms")),stringResource(R.string.stats_audio_time),Modifier.weight(1f))}
        val models=tally.ranks("dictation_model").take(6);val ok=tally.ranks("dictation_decoded").associate{it.key to it.value};val timing=tally.ranks("dictation_model_decode_ms").associate{it.key to it.value}
        if(models.isEmpty())Ranking(emptyList(),stringResource(R.string.stats_no_dictation))else for((name,n)in models)Column(Modifier.padding(horizontal=16.dp,vertical=8.dp)){
            Label(name,size=15,weight=FontWeight.Medium);Label(stringResource(R.string.stats_model_row,number(n),number(ok[name]?:0),duration((timing[name]?:0)/n.coerceAtLeast(1))),size=13,muted=true,lines=Int.MAX_VALUE)
        }
        Rule();StatsTitle(stringResource(R.string.stats_dictation_languages));Ranking(tally.ranks("dictation_language").take(6),stringResource(R.string.stats_no_breakdown))
    }
}
@Composable private fun SignalsRecap(tally:TypingStats.Snapshot) {
    Card {
        StatsTitle(stringResource(R.string.stats_learning),stringResource(R.string.stats_learning_note))
        Ranking(tally.ranks("learning_signal").take(6),stringResource(R.string.stats_no_breakdown))
        val gauges=listOf("providerEntries" to R.string.stats_gauge_dictionary,"packCandidates" to R.string.stats_gauge_packs,"words" to R.string.stats_gauge_words,"pairs" to R.string.stats_gauge_pairs,"pending" to R.string.stats_gauge_pending,"fixes" to R.string.stats_gauge_fixes,"javaHeapMiB" to R.string.stats_gauge_heap,
            "revision" to R.string.stats_habit_revision,"persistedRevision" to R.string.stats_habit_persisted,"dirtyRevisionDelta" to R.string.stats_habit_dirty,
            "parseRejected" to R.string.stats_habit_rejected,"parseAccepted" to R.string.stats_habit_accepted,"writeVerified" to R.string.stats_habit_verified,
            "mutation_knownWordRecorded" to R.string.stats_habit_known,"mutation_pendingUnknownAttempt" to R.string.stats_habit_unknown,"mutation_thresholdEligible" to R.string.stats_habit_threshold,
            "mutation_retractionFound" to R.string.stats_habit_retracted,"mutation_manualFixRecorded" to R.string.stats_habit_fix_recorded)
        if(gauges.any{tally.latest(it.first).isNotEmpty()}){
            Rule();StatsTitle(stringResource(R.string.stats_latest_counts),stringResource(R.string.stats_latest_counts_note))
            for((kind,title)in gauges)for(value in tally.latest(kind))Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=5.dp)){
                Label(stringResource(title)+" · "+value.name,size=14,mod=Modifier.weight(1f));Label(number(value.count),size=14,weight=FontWeight.Medium)
            }
        }
        if(tally.total("learning_used")>0){Rule();StatsTitle(stringResource(R.string.stats_learning_used));Ranking(tally.ranks("learning_used"),stringResource(R.string.stats_no_breakdown))}
        val samples=tally.ranks("diagnostic_latency_count");val times=tally.ranks("diagnostic_latency_ms").associate{it.key to it.value}
        if(samples.isNotEmpty()){
            Rule();StatsTitle(stringResource(R.string.stats_latency_observed))
            for((name,n)in samples.take(8))Column(Modifier.padding(horizontal=16.dp,vertical=6.dp)){
                Label(name,size=14);Label(stringResource(R.string.stats_latency_sample,number(n),duration((times[name]?:0)/n.coerceAtLeast(1))),size=13,muted=true)
            }
        }
        val dictionaryStages=listOf(DictionaryLoadPhase.Queue to R.string.stats_dictionary_queue,
            DictionaryLoadPhase.Personal to R.string.stats_dictionary_personal,
            DictionaryLoadPhase.Packs to R.string.stats_dictionary_packs,
            DictionaryLoadPhase.Finish to R.string.stats_dictionary_finish)
        val packLookups=tally.ranks("dictionary_pack_lookup_count")
        if(dictionaryStages.any{tally.ranks(it.first.metric+"_count").isNotEmpty()}||packLookups.isNotEmpty()){
            Rule();StatsTitle(stringResource(R.string.stats_dictionary_phases),stringResource(R.string.stats_dictionary_phases_note))
            for((phase,title)in dictionaryStages){
                val counts=tally.ranks(phase.metric+"_count");val totals=tally.ranks(phase.metric+"_ms").associate{it.key to it.value}
                for((language,count)in counts)Column(Modifier.padding(horizontal=16.dp,vertical=6.dp)){
                    Label(stringResource(title)+" · "+language,size=14)
                    Label(stringResource(R.string.stats_latency_sample,number(count),number((totals[language]?:0)/count.coerceAtLeast(1))+" ms"),size=13,muted=true)
                }
            }
            val hits=tally.ranks("dictionary_pack_cache_hits").associate{it.key to it.value}
            for((language,count)in packLookups)Column(Modifier.padding(horizontal=16.dp,vertical=6.dp)){
                Label(stringResource(R.string.stats_dictionary_cache)+" · "+language,size=14)
                Label(stringResource(R.string.stats_dictionary_cache_hits,number(hits[language]?:0),number(count)),size=13,muted=true)
            }
        }
        val reused=tally.ranks("scene_reusedFrames").associate{it.key to it.value}
        val recorded=tally.ranks("scene_recordedFrames").associate{it.key to it.value}
        val draw=tally.ranks("scene_drawUs").associate{it.key to it.value}
        val software=tally.ranks("scene_softwareFrames").associate{it.key to it.value}
        if(reused.isNotEmpty()||recorded.isNotEmpty()){
            Rule();StatsTitle(stringResource(R.string.stats_scene_cache),stringResource(R.string.stats_scene_cache_note))
            for(scene in (reused.keys+recorded.keys).take(8)){
                val hit=reused[scene]?:0;val rebuild=recorded[scene]?:0
                Column(Modifier.padding(horizontal=16.dp,vertical=6.dp)){
                    Label(scene,size=14);Label(stringResource(R.string.stats_scene_cache_row,number(hit),number(rebuild),number(software[scene]?:0),number((draw[scene]?:0)/(hit+rebuild).coerceAtLeast(1))),size=13,muted=true,lines=Int.MAX_VALUE)
                }
            }
        }
        val compared=tally.total("cue_compared")
        if(compared>0){Rule();Row(Modifier.fillMaxWidth()){Figure(number(tally.total("cue_matched")),stringResource(R.string.stats_cue_matched),Modifier.weight(1f));Figure(number(compared),stringResource(R.string.stats_cue_compared),Modifier.weight(1f))}}
        Rule();StatsTitle(stringResource(R.string.stats_model_signals));Ranking(tally.ranks("model_signal").take(6),stringResource(R.string.stats_no_breakdown))
    }
}
