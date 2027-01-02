package ly.anoma.hex.verify

import android.os.Build
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.keyboard.LetterFeedback
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.KeyRect
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.Random
import kotlin.math.*

/** Fixed independent synthetic quality corpus. Exercises the app's actual engine and existing host editor
 * adapter, not Android touch dispatch, a real user, ASR, or a claim that training data is disjoint. */
internal object TypingQuality {
    private data class Case(val locale:String,val context:String,val word:String,val mark:Boolean){
        val primary get()=if(locale=="mix-es"||locale=="es")"es" else "en"
        val second get()=if(locale=="mix-es")"en" else if(locale=="mix-en")"es" else null
    }
    private enum class Fault { Exact, FaintOffset, BroadOffset, Omission, Duplicate, Transposition, AdjacentKey, MissingApostrophe, JoinedMissingSpace }
    private data class Contact(val raw:Char,val point:KeyPoint)
    private class Tally {
        var cases=0;var raw=0;var right=0;var spoiled=0;var wrongRaw=0;var rescued=0;var changedPrior=0;var unknown=0;var unknownKept=0;var available=0;var first=0;var eight=0
        val times=ArrayList<Long>()
        fun report(key:String){
            val sorted=times.sorted();fun at(p:Int)=if(sorted.isEmpty())0L else sorted[(p*sorted.size-1)/100]
            println("$key cases=$cases rawCorrect=$raw editorCorrect=$right spoiled=$spoiled wrongRaw=$wrongRaw rescued=$rescued priorChanged=$changedPrior unknownExactlyTyped=$unknown unknownRetained=$unknownKept swipeAvailable=$available swipeTop1=$first swipeTop8=$eight p50Ns=${at(50)} p95Ns=${at(95)} p99Ns=${at(99)}")
        }
    }
    private fun canonical(s:String)=Normalizer.normalize(s,Normalizer.Form.NFC).lowercase(Locale.ROOT).replace('’','\'').trim()
    private fun centre(c:Char,grid:KeyGrid):KeyPoint?=grid.centres[c.lowercaseChar()]?:Normalizer.normalize(c.lowercaseChar().toString(),Normalizer.Form.NFD).firstOrNull()?.let{grid.centres[it]}
    private fun grid(lang:String,wide:Boolean=false):KeyGrid {
        val rows=KeyboardLetters.rows(lang);val max=rows.maxOf{it.length};val px=if(wide)56.0 else 40.0;val py=if(wide)44.0 else 56.0
        return KeyGrid(buildMap{for((row,line)in rows.withIndex())for((i,c)in line.withIndex())if(c.isLetter())put(c,KeyPoint(((max-line.length)/2.0+i+.5)*px,(row+.5)*py))},px,py,KeyRect(1.6*px,3.8*py,7.6*px,4.6*py))
    }
    private fun nearest(p:KeyPoint,grid:KeyGrid)=grid.centres.minBy{(_,k)->((p.x-k.x)/grid.pitchX).pow(2)+((p.y-k.y)/grid.pitchY).pow(2)}.key
    private fun random(n:Int,f:Fault,round:Int)=Random(0x71a1b3dL+n*13171L+f.ordinal*8191L+round*101L)
    private fun contacts(c:Case,g:KeyGrid,fault:Fault,index:Int,round:Int):List<Contact>? {
        val rng=random(index,fault,round);val word=canonical(c.word).toMutableList()
        if(word.isEmpty())return null
        if(' ' in word){if(fault!=Fault.JoinedMissingSpace)return null;word.removeAll{it==' '}}else if(fault==Fault.JoinedMissingSpace)return null
        val candidates=word.indices.filter{word[it].isLetter()};val at=candidates.getOrNull(if(candidates.isEmpty())0 else rng.nextInt(candidates.size))?:return null
        when(fault){
            Fault.Omission->if(word.size>2)word.removeAt(at)else return null
            Fault.Duplicate->word.add(at,word[at])
            Fault.Transposition->{val pairs=(0 until word.lastIndex).filter{word[it].isLetter()&&word[it+1].isLetter()&&word[it]!=word[it+1]};val i=pairs.getOrNull(if(pairs.isEmpty())0 else rng.nextInt(pairs.size))?:return null;val v=word[i];word[i]=word[i+1];word[i+1]=v}
            Fault.AdjacentKey->{val p=centre(word[at],g)?:return null;val base=nearest(p,g);val neighbours=g.centres.entries.filter{it.key!=base}.sortedBy{((it.value.x-p.x)/g.pitchX).pow(2)+((it.value.y-p.y)/g.pitchY).pow(2)};word[at]=neighbours[rng.nextInt(min(3,neighbours.size))].key}
            Fault.MissingApostrophe->if(!word.remove('\''))return null
            else->Unit
        }
        val spread=when(fault){Fault.FaintOffset->.18;Fault.BroadOffset->.32;else->0.0}
        return word.map{ch->
            if(ch=='\'')Contact(ch,KeyPoint(0.0,0.0))else{
                val p=centre(ch,g)?:return null
                // Independent normal contact noise with a modest lower-thumb offset. The raw
                // outcome is the nearest synthetic centre, not real Android hit-test accuracy.
                val hit=KeyPoint(p.x+rng.nextGaussian()*g.pitchX*spread,p.y+(rng.nextGaussian()*spread+spread*.27)*g.pitchY)
                val base=nearest(p,g);val actual=nearest(hit,g)
                Contact(if(actual==base)ch else actual,hit)
            }
        }
    }
    private fun run(typing:Typing,c:Case):Typing.Run {
        val context=c.context+" "
        val way=Typing.Way("quality",true,false,36,c.second,emptyList(),c.primary)
        // All held-out answers are scored case-insensitively. Disable auto-capitalisation
        // for both sides because the host SDK mock does not implement TextUtils.getCapsMode.
        // The unrelated symbol-page local-currency query also needs a real Android LocaleList.
        return typing.Run(way,context,context.length){autocorrect=true;swipe=true;autoCapitalize=false;localCurrency=false}
    }
    private fun result(c:Case,r:Typing.Run):Pair<String,Boolean>{
        val prefix=c.context+" "
        val left=r.field.left.trimEnd().removeSuffix(".").trimEnd()
        return if(left.startsWith(prefix))canonical(left.substring(prefix.length)) to false else canonical(left.substringAfterLast(' ')) to true
    }
    private fun glide(c:Case,g:KeyGrid,index:Int,noisy:Boolean):Triple<DoubleArray,DoubleArray,DoubleArray>?{
        val letters=canonical(c.word).filter{it.isLetter()};if(letters.length<3||letters.length!=canonical(c.word).length)return null
        val rng=Random(index*8191L+0x335ca1L+(if(noisy)1003 else 0))
        val points=letters.map{ch->centre(ch,g)?.let{pt->if(noisy)KeyPoint(pt.x+rng.nextGaussian()*g.pitchX*.12,pt.y+rng.nextGaussian()*g.pitchY*.12)else pt}?:return null}
        val out=ArrayList<KeyPoint>()
        // A cubic Hermite/Catmull-Rom path rather than exact corner-key polylines. Each segment samples
        // at fractions of a fixed number of frames. No upstream path algorithm or constants are used.
        for(i in 0 until points.lastIndex){
            val a=points[max(0,i-1)];val b=points[i];val d=points[i+1];val e=points[min(points.lastIndex,i+2)]
            fun component(a:Double,b:Double,d:Double,e:Double,t:Double):Double{
                val t2=t*t;val t3=t2*t
                return (2*t3-3*t2+1)*b+(t3-2*t2+t)*(d-a)*.30+(-2*t3+3*t2)*d+(t3-t2)*(e-b)*.30
            }
            for(j in 0 until 8){val t=j/8.0;out+=KeyPoint(component(a.x,b.x,d.x,e.x,t),component(a.y,b.y,d.y,e.y,t))}
        }
        out+=points.last()
        if(noisy){val p=points.last();val q=points[points.lastIndex-1];val length=hypot(p.x-q.x,p.y-q.y);if(length>0.0)out+=KeyPoint(p.x+(p.x-q.x)/length*g.pitchX*.22,p.y+(p.y-q.y)/length*g.pitchY*.22)}
        return Triple(DoubleArray(out.size){out[it].x},DoubleArray(out.size){out[it].y},DoubleArray(out.size){it*13.0})
    }
    @JvmStatic fun main(args:Array<String>){
        val asset=File(args[0]);val file=File(args[1]);val sha=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}
        check(sha=="d1382799825a87c969effde440a9efcd71edf49b8f66972f68ede80f6bfc06e6") {"Holdout changed after freeze"}
        val joined=File(file.parentFile,"joined-v1.tsv")
        val joinedSha=MessageDigest.getInstance("SHA-256").digest(joined.readBytes()).joinToString(""){"%02x".format(it)}
        check(joinedSha=="3e583ab96264ca7d035a3f03959f19020685c22bb90aa479387a2712f6ac385d") {"Joined holdout changed after freeze"}
        val cases=(file.readLines()+joined.readLines()).filter{it.isNotBlank()&&!it.startsWith('#')}.map{line->val x=line.split('\t');check(x.size==4);Case(x[0],x[1],x[2],x[3]=="mark")}
        Build.VERSION.SDK_INT=36;val typing=Typing(asset);val metrics=linkedMapOf<String,Tally>()
        val realHolds="production-holds" in args.drop(2)
        val diagnoseEs="diagnose-es" in args.drop(2)
        var heldContacts=0
        fun known(c:Case):Boolean{
            val token=canonical(c.word)
            // TypingModel.known() deliberately names only the validity/capital sidecars,
            // not entries in the ranked lexicon. Count unknown only outside BOTH.
            fun knownIn(locale:String)=typing.decoder(locale).model.let{it.index(token)>=0||it.known(token)}
            return knownIn(c.primary)||c.second?.let(::knownIn)==true
        }
        fun tally(name:String)=metrics.getOrPut(name){Tally()}
        for((i,c)in cases.withIndex())for(wide in listOf(false,true)){
            val keys=grid(c.primary,wide);val geometry=if(wide)"wide" else "portrait"
            for(f in Fault.entries)for(round in 0 until (if(f==Fault.FaintOffset||f==Fault.BroadOffset)4 else 1)){
                val taps=contacts(c,keys,f,i,round)?:continue;val rawText=canonical(taps.joinToString(""){it.raw.toString()});val wanted=canonical(c.word);val r=run(typing,c)
                val start=System.nanoTime()
                for(t in taps){
                    val held=realHolds&&t.raw.isLetter()&&t.raw.lowercaseChar() !in keys.centres
                    if(held){
                        val base=nearest(centre(t.raw,keys)?:error("No base key for held letter"),keys)
                        check(t.raw.toString() in LetterFeedback.options(base,c.primary)){"No actual held option ${t.raw} on $base (${c.primary})"}
                        heldContacts++
                    }
                    r.qualityTap(t.raw,t.point,keys,held)
                }
                r.qualityBoundary(c.mark,keys);val elapsed=System.nanoTime()-start
                val (actual,priorChanged)=result(c,r);val s=tally("tap ${c.locale} $geometry ${f.name}");s.cases++;s.times+=elapsed
                if(rawText==wanted){s.raw++;if(actual!=wanted||priorChanged)s.spoiled++}else{s.wrongRaw++;if(actual==wanted&&!priorChanged)s.rescued++}
                if(actual==wanted&&!priorChanged)s.right++;if(priorChanged)s.changedPrior++
                if(!known(c)&&rawText==wanted){s.unknown++;if(actual==wanted&&!priorChanged)s.unknownKept++}
                // Optional synthetic-only diagnosis prints exact authored case IDs and outcomes.
                // No change to the model, contacts, corpus, or scoring; never enabled in the app.
                if(diagnoseEs&&c.locale=="es"){
                    val status=when{priorChanged->"prior_changed";rawText==wanted&&actual!=wanted->"spoiled";rawText!=wanted&&actual==wanted->"rescued";actual==wanted->"retained";else->"miss"}
                    println(listOf("CASE",i,geometry,f.name,round,status,wanted,rawText,actual,c.context).joinToString("\t"))
                }
            }
            for(noisy in listOf(false,true)){
                val path=glide(c,keys,i,noisy)?:continue;val wanted=canonical(c.word);val r=run(typing,c)
                val start=System.nanoTime();val options=r.qualityGlide(path.first,path.second,path.third,keys);val elapsed=System.nanoTime()-start
                val (actual,priorChanged)=result(c,r);val s=tally("glide ${c.locale} $geometry ${if(noisy)"rounded-noisy-overshoot" else "smooth"}");s.cases++;s.times+=elapsed
                if(options.isNotEmpty())s.available++;if(options.firstOrNull()?.let(::canonical)==wanted)s.first++;if(options.any{canonical(it)==wanted})s.eight++
                if(actual==wanted&&!priorChanged)s.right++;if(priorChanged)s.changedPrior++
            }
        }
        println("holdout_sha256=$sha joined_sha256=$joinedSha cases=${cases.size} heldRoute=${if(realHolds)"production-explicit" else "synthetic-spatial-stress"} heldContacts=$heldContacts app actual engine + existing host editor adapter; timings are host and include no physical display/mic; corpus authorship independent, not model-training disjointness")
        for((name,stats)in metrics)stats.report(name)
    }
}
