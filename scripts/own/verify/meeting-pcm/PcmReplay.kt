package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import java.io.File
import java.io.RandomAccessFile
import java.lang.management.ManagementFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.roundToLong

private data class Slice(val from:Long,val to:Long)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private var sink=0L
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun sample(i:Long):Short=((i*40503L+127L) and 65535L).toShort()
private fun generate(path:File,samples:Long){
    check(!path.exists())
    RandomAccessFile(path,"rw").use{file->
        file.write(MeetingRules.header(samples*2));val bytes=ByteBuffer.allocate(64*1024).order(ByteOrder.LITTLE_ENDIAN)
        var at=0L;while(at<samples){val count=minOf(bytes.capacity()/2L,samples-at).toInt();bytes.clear()
            for(i in 0 until count)bytes.putShort(sample(at+i))
            file.write(bytes.array(),0,count*2);at+=count
        }
    }
}
private fun round(f:(RandomAccessFile,Long,Long)->ShortArray,file:RandomAccessFile,cases:List<Slice>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(s in cases){val result=f(file,s.from,s.to);sink+=result.size+(result.firstOrNull()?.toLong()?:0)}}
    val time=System.nanoTime()-start;val end=allocated();val calls=(cases.size*repeat).toDouble()
    return time/calls to if(initial>=0&&end>=initial)(end-initial)/calls else -1.0
}
private fun measure(label:String,a:RandomAccessFile,b:RandomAccessFile,cases:List<Slice>,repeat:Int){
    val old=MeetingSoundPrevious::read;val next=MeetingSound::read
    repeat(3){round(old,a,cases,repeat);round(next,b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(old,a,cases,repeat);y+=round(next,b,cases,repeat)}else{y+=round(next,b,cases,repeat);x+=round(old,a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val before=med(x.map{it.first});val after=med(y.map{it.first})
    println("$label ${cases.size} slices, ${cases.size*repeat} calls/round, nine alternating rounds ns/slice ${before.roundToLong()}/${after.roundToLong()} (x${"%.2f".format(Locale.ROOT,before/after)}), allocated bytes/slice ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val path=File(args[0],"synthetic-pcm.wav");val total=MeetingRules.RATE*65L
    generate(path,total)
    try{RandomAccessFile(path,"r").use{a->RandomAccessFile(path,"r").use{b->
        val random=java.util.Random(77521L);val cases=ArrayList<Slice>()
        for(start in listOf(0L,1L,31L,32767L,32768L,32769L,65535L,total-500000,total-1,total)){
            for(count in listOf(0L,1L,2L,32767L,32768L,32769L,65535L,65536L,65537L,MeetingRules.PIECE.toLong())){
                if(start+count<=total)cases+=Slice(start,start+count)
            }
        }
        repeat(1500){val start=random.nextInt(total.toInt()).toLong();val length=random.nextInt(48000).toLong().coerceAtMost(total-start);cases+=Slice(start,start+length)}
        for(s in cases){val x=MeetingSoundPrevious.read(a,s.from,s.to);val y=MeetingSound.read(b,s.from,s.to);check(x.contentEquals(y))
            check(y.indices.all{y[it]==sample(s.from+it)});check(a.filePointer==b.filePointer&&b.filePointer==MeetingRules.HEADER+s.to*2)}
        val invalid=listOf(Slice(total-2,total+1),Slice(total,total+1),Slice(1,0),Slice(-100,-99))
        for(s in invalid){val x=runCatching{MeetingSoundPrevious.read(a,s.from,s.to)}.exceptionOrNull();val y=runCatching{MeetingSound.read(b,s.from,s.to)}.exceptionOrNull();check(x!=null&&y!=null&&x.javaClass==y.javaClass)}
        println("${cases.size} exact little-endian PCM slices, real synthetic file offsets/shorts, four matching EOF/invalid exception classes; no audio recorded or played")
        val broad=(0L until 15L).map{Slice(it*1200,it*1200+MeetingRules.PIECE)}
        val shorter=(0L until 20L).map{Slice(it*1200,it*1200+MeetingRules.LIVE_PIECE)}
        val tiny=(0L until 30L).map{Slice(it*1000,it*1000+MeetingRules.RATE/10)}
        measure("30s model segment",a,b,broad,5)
        measure("12s live segment",a,b,shorter,5)
        measure("100ms small segment",a,b,tiny,50)
    }}}finally{check(path.delete())}
    println("Synthetic file removed; sink=$sink")
}
