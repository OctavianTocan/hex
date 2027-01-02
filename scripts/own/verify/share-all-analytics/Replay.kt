package ly.anoma.hex.own

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/** Actual compiled aggregate, normalized count, exact-history and manifest
 * serializers, then the actual LocalHistory ZIP writer. Input rows came
 * from the independently replayed production SQLite queries. No Android
 * context, app data, permission, device or provider is used. */
fun main(args:Array<String>){runBlocking{
    val fixture=JSONObject(File(args[0]).readText())
    val root=File(args[1]);check(root.mkdir())
    val from=fixture.getLong("from");val through=fixture.getLong("through")
    val aggregate=fixture.getJSONArray("aggregate")
    val words=fixture.getJSONArray("words")
    val exact=fixture.getJSONArray("exact")
    val events=fixture.getJSONArray("events")
    val stats=(0 until aggregate.length()).map{i->aggregate.getJSONArray(i).let{TypingStats.Tally(it.getLong(0),it.getString(1),it.getString(2),it.getLong(3))}}
    val sensitive=(0 until words.length()).map{i->words.getJSONArray(i).let{TypingStats.Tally(through,it.getString(0),it.getString(1),it.getLong(2))}}
    val snapshot=TypingStats.Snapshot(from,through,stats+sensitive)
    val raw=TypingStats.ExactSnapshot(
        (0 until events.length()).map{i->events.getJSONArray(i).let{TypingStats.Detail(it.getLong(0),it.getString(1),it.getString(2))}},
        (0 until exact.length()).map{i->exact.getJSONArray(i).let{it.getString(0) to it.getLong(1)}})
    check(raw.events.size==8000)
    val choices=listOf(
        TypingStats.ShareChoice(false,false,false,0),
        TypingStats.ShareChoice(true,false,false,1),
        TypingStats.ShareChoice(true,true,false,2),
        TypingStats.ShareChoice(true,true,true,3))
    var cases=0
    for(choice in choices){
        val directory=File(root,"choice-${choice.revision}");check(directory.mkdir())
        val sections=ArrayList<TypingStats.ShareSection>()
        if(choice.stats){
            File(directory,TypingStats.ShareKind.Stats.filename).writeText(snapshot.export())
            sections+=TypingStats.ShareSection(TypingStats.ShareKind.Stats,stats.size.toLong())
        }
        if(choice.words){
            val count=TypingStats.exportWordCounts(File(directory,TypingStats.ShareKind.Words.filename),from,through){put->
                for(i in 0 until words.length())words.getJSONArray(i).let{put(it.getString(0),it.getString(1),it.getLong(2))}
            }
            check(count==3L)
            sections+=TypingStats.ShareSection(TypingStats.ShareKind.Words,count,containsWords=count>0)
        }
        if(choice.details){
            File(directory,TypingStats.ShareKind.Exact.filename).writeText(TypingStats.exportDetails(raw))
            sections+=TypingStats.ShareSection(TypingStats.ShareKind.Exact,raw.events.size.toLong(),raw.words.size.toLong(),true)
        }
        val selection=TypingStats.ShareSnapshot(choice,sections)
        check(selection.hasData==choice.stats)
        val manifest=File(directory,"manifest.json")
        manifest.writeText(AnalyticsCopy.manifest(emptyList(),selection))
        val additional=listOf(manifest)+sections.map{File(directory,it.kind.filename)}
        val zip=File(directory,"review.zip")
        check(LocalHistory.bundle(emptyList(),"Synthetic reviewed bundle",additional){zip.outputStream()})
        ZipFile(zip).use{archive->
            val expected=listOf("README.txt")+additional.map{it.name}
            check(archive.entries().asSequence().map{it.name}.toList()==expected)
            fun read(name:String)=archive.getInputStream(checkNotNull(archive.getEntry(name))).bufferedReader(Charsets.UTF_8).use{it.readText()}
            for(file in additional)check(read(file.name)==file.readText())
            val m=JSONObject(read("manifest.json"))
            check(m.getBoolean("typingStatsOptIn")==choice.stats&&m.getBoolean("wordCountsOptIn")==choice.words&&
                m.getBoolean("exactCorrectionHistoryOptIn")==choice.details&&m.getBoolean("includesActualWords")==choice.words)
            check(m.getJSONArray("files").length()==sections.size)
            if(choice.stats){
                val values=JSONObject(read(TypingStats.ShareKind.Stats.filename)).getJSONArray("rows")
                check(values.length()==4&&!values.toString().contains("ñandú")&&!values.toString().contains("arbol"))
            }
            if(choice.words){
                val values=JSONObject(read(TypingStats.ShareKind.Words.filename))
                check(values.getBoolean("includesWords")&&values.getJSONArray("rows").length()==3&&values.toString().contains("ñandú"))
            }
            if(choice.details){
                val values=JSONObject(read(TypingStats.ShareKind.Exact.filename))
                check(values.getJSONArray("events").length()==8000&&values.getJSONArray("exactWordCounts").length()==2)
                check(values.toString().contains("Ñandú")&&!values.toString().contains("OldExactSentinel"))
            }
            if(!choice.words)check(archive.getEntry(TypingStats.ShareKind.Words.filename)==null)
            if(!choice.details)check(archive.getEntry(TypingStats.ShareKind.Exact.filename)==null)
            // Existing IO copies identical complete bytes; there is no second snapshot.
            val saved=File(directory,"saved.zip");zip.inputStream().use{input->saved.outputStream().use{input.copyTo(it)}}
            check(zip.readBytes().contentEquals(saved.readBytes()))
        }
        println("choice ${choice.revision}: stats=${choice.stats} words=${choice.words} details=${choice.details}; ${sections.size} optional files; exact ZIP/manifest/serialized content and identical copy verified")
        cases++
    }
    val empty=File(root,"empty-words.json")
    check(TypingStats.exportWordCounts(empty,from,through){}==0L)
    check(!JSONObject(empty.readText()).getBoolean("includesWords"))
    val noRows=TypingStats.ShareSnapshot(TypingStats.ShareChoice(true,true,true,4),listOf(
        TypingStats.ShareSection(TypingStats.ShareKind.Stats,0),
        TypingStats.ShareSection(TypingStats.ShareKind.Words,0),
        TypingStats.ShareSection(TypingStats.ShareKind.Exact,0)))
    check(!noRows.hasData&&!noRows.containsWords&&!JSONObject(AnalyticsCopy.manifest(emptyList(),noRows)).getBoolean("includesActualWords"))
    val missing=File(root,"missing.json")
    check(!LocalHistory.bundle(emptyList(),"must not succeed",listOf(missing)){File(root,"failed-private.zip").outputStream()})
    check(!LocalHistory.bundle(emptyList(),"must not succeed",emptyList()){
        object:OutputStream(){override fun write(b:Int){throw IOException("synthetic destination failure")}}
    })
    println("Actual ZIP writer: $cases consent combinations, stats-only with no diagnostics, text-free negative, retained exact limit, same-byte copy, missing-file and failed-output negatives. Host synthetic only.")
    // LocalHistory's process-lifetime disk executor is not an Android app in this fixture.
    kotlin.system.exitProcess(0)
}}
