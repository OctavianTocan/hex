package ly.anoma.hex.own

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Finalize only atomically closed real codec segments. The separate existing
 * WAV is the authority for audio: muted, scope-lost and paused intervals
 * contribute no microphone samples. Only intentional silent gaps are encoded
 * into the movie timeline, and a screen-only recording has no audio track. */
internal object AnnotateVideoFinish {
    private const val RATE=MeetingRules.RATE
    private const val MAX_SAMPLE=8*1024*1024
    private val SEGMENT=Regex("segment-(\\d+)-(\\d+)\\.mp4")
    data class Part(val file:File,val from:Long,val to:Long)
    data class Movie(val file:File,val offsetUs:Long,val endUs:Long,val audio:Boolean)
    fun parts(folder:File):List<Part> = File(folder,"video-parts").listFiles().orEmpty().mapNotNull{file->
        val match=SEGMENT.matchEntire(file.name)?:return@mapNotNull null
        val from=match.groupValues[1].toLongOrNull()?:return@mapNotNull null
        val to=match.groupValues[2].toLongOrNull()?:return@mapNotNull null
        if(!file.isFile||from<0||to<=from)null else Part(file,from,to)
    }.sortedBy{it.from}

    private fun track(extractor:MediaExtractor,mime:String):Int {
        return (0 until extractor.trackCount).singleOrNull{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)==mime}
            ?:throw IOException("Expected one $mime track")
    }
    private fun <T> read(file:File,action:(MediaExtractor)->T):T {
        val extractor=MediaExtractor()
        return try{extractor.setDataSource(file.path);action(extractor)}finally{extractor.release()}
    }
    fun validMovie(file:File,audio:Boolean):Boolean=file.isFile&&runCatching{
        read(file){actual->
            val video=track(actual,MediaFormat.MIMETYPE_VIDEO_AVC);actual.selectTrack(video)
            check(actual.sampleTime>=0&&actual.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC!=0)
            check(actual.trackCount==if(audio)2 else 1);if(audio)track(actual,MediaFormat.MIMETYPE_AUDIO_AAC)
        };true
    }.getOrDefault(false)
    private fun videoFormat(part:Part)=read(part.file){it.getTrackFormat(track(it,MediaFormat.MIMETYPE_VIDEO_AVC))}
    private fun sameFormat(first:MediaFormat,other:MediaFormat):Boolean {
        if(first.getInteger(MediaFormat.KEY_WIDTH)!=other.getInteger(MediaFormat.KEY_WIDTH)||first.getInteger(MediaFormat.KEY_HEIGHT)!=other.getInteger(MediaFormat.KEY_HEIGHT))return false
        return listOf("csd-0","csd-1").all{key->first.getByteBuffer(key)?.duplicate()==other.getByteBuffer(key)?.duplicate()}
    }
    private fun copy(extractor:MediaExtractor,muxer:MediaMuxer,target:Int,offset:Long,limit:Long,previous:Long,buffer:ByteBuffer):Long {
        var last=previous
        while(true){
            val t=extractor.sampleTime
            if(t<0)break
            val size=extractor.sampleSize
            if(size<0)break
            check(size<=buffer.capacity()){"Encoded video sample exceeds bounded buffer"}
            buffer.clear();val n=extractor.readSampleData(buffer,0)
            if(n<=0)break
            val at=t+offset
            if(at>=limit)break
            check(at>last){"Non-monotonic retained movie sample"}
            val flags=if(extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC!=0)MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            muxer.writeSampleData(target,buffer,MediaCodec.BufferInfo().apply{set(0,n,at,flags)})
            last=at;extractor.advance()
        }
        return last
    }
    private fun audio(open:Annotating,fromUs:Long,toUs:Long,available:Long,target:File):Boolean {
        val from=(fromUs*RATE/1_000_000L).coerceAtLeast(0)
        val to=(toUs*RATE/1_000_000L).coerceAtLeast(from)
        val ranges=open.audioRanges(available,true).filter{it.to>from&&it.from<to}
        if(ranges.isEmpty()||!open.sound.isFile||to<=from)return false
        val encoder=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var out:MediaMuxer?=null;var started=false;var stream=-1;var eosSent=false;var eosSeen=false
        val info=MediaCodec.BufferInfo();val bytes=ByteArray(4096)
        try{
            val format=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,RATE,1).apply{
                setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);setInteger(MediaFormat.KEY_BIT_RATE,48_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,bytes.size)
            }
            encoder.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);encoder.start()
            out=MediaMuxer(target.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val written=checkNotNull(out);var cursor=from;var rangeIndex=0;var lastProgress=SystemClock.elapsedRealtime()
            RandomAccessFile(open.sound,"r").use{wave->
                while(!eosSeen){
                    if(!eosSent){
                        val slot=encoder.dequeueInputBuffer(5_000)
                        if(slot>=0){
                            val input=checkNotNull(encoder.getInputBuffer(slot));input.clear()
                            val at=(cursor-from)*1_000_000L/RATE
                            if(cursor==to){encoder.queueInputBuffer(slot,0,0,at,MediaCodec.BUFFER_FLAG_END_OF_STREAM);eosSent=true}
                            else{
                                val n=minOf((to-cursor),bytes.size.toLong()/2,input.remaining().toLong()/2).toInt();check(n>0)
                                bytes.fill(0,0,n*2)
                                while(rangeIndex<ranges.size&&ranges[rangeIndex].to<=cursor)rangeIndex++
                                var i=rangeIndex
                                while(i<ranges.size&&ranges[i].from<cursor+n){
                                    val first=maxOf(cursor,ranges[i].from);val last=minOf(cursor+n,ranges[i].to)
                                    if(last>first){wave.seek(MeetingRules.HEADER+first*2);wave.readFully(bytes,((first-cursor)*2).toInt(),((last-first)*2).toInt())}
                                    i++
                                }
                                input.put(bytes,0,n*2);encoder.queueInputBuffer(slot,0,n*2,at,0);cursor+=n
                            }
                            lastProgress=SystemClock.elapsedRealtime()
                        }
                    }
                    val got=encoder.dequeueOutputBuffer(info,5_000)
                    if(got==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){check(!started);stream=written.addTrack(encoder.outputFormat);written.start();started=true;lastProgress=SystemClock.elapsedRealtime()}
                    else if(got>=0){
                        try{
                            if(info.size>0&&info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){check(started);written.writeSampleData(stream,checkNotNull(encoder.getOutputBuffer(got)),info)}
                            eosSeen=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                            lastProgress=SystemClock.elapsedRealtime()
                        }finally{encoder.releaseOutputBuffer(got,false)}
                    }
                    check(SystemClock.elapsedRealtime()-lastProgress<5_000){"Audio encoder stopped making progress"}
                }
            }
            check(started&&eosSeen);written.stop();started=false;return true
        }finally{
            bytes.fill(0)
            if(started)runCatching{out?.stop()};runCatching{out?.release()};runCatching{encoder.stop()};runCatching{encoder.release()}
        }
    }

    /** No arbitrary duration cap. If there is not enough room to atomically
     * join the retained segments, leave the original, playable segments and
     * separate WAV in the annotation rather than truncating or deleting them. */
    fun finish(open:Annotating,available:Long):Movie? {
        val parts=parts(open.folder)
        if(parts.isEmpty())return null
        check(parts.zipWithNext().all{(a,b)->a.to<=b.from}){"Overlapping retained video parts"}
        val first=parts.first().from;val end=parts.last().to;val length=end-first
        val format=videoFormat(parts.first());check(parts.all{sameFormat(format,videoFormat(it))}){"Changed video format"}
        val target=File(open.folder,"recording.mp4");val part=File(open.folder,"recording.mp4.part");val voice=File(open.folder,"recording-audio.m4a.part")
        val estimate=parts.sumOf{it.file.length()}+length/1_000_000L*20_000L+16_000_000L
        if(open.folder.usableSpace<estimate+MeetingRules.STOP_ROOM)throw IOException("Not enough room to finish the screen movie")
        var muxer:MediaMuxer?=null;var started=false
        try{
            val hasAudio=audio(open,first,end,available,voice)
            val out=MediaMuxer(part.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also{muxer=it}
            val videoTrack=out.addTrack(format)
            val audioTrack=if(hasAudio)read(voice){out.addTrack(it.getTrackFormat(track(it,MediaFormat.MIMETYPE_AUDIO_AAC)))}else -1
            out.start();started=true
            val buffer=ByteBuffer.allocateDirect(MAX_SAMPLE);var previous=-1L
            for(piece in parts)read(piece.file){extractor->
                extractor.selectTrack(track(extractor,MediaFormat.MIMETYPE_VIDEO_AVC))
                check(extractor.sampleTime>=0&&extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC!=0){"Missing segment sync frame"}
                previous=copy(extractor,out,videoTrack,piece.from-first,piece.to-first,previous,buffer)
            }
            check(previous>=0)
            out.writeSampleData(videoTrack,ByteBuffer.allocate(0),MediaCodec.BufferInfo().apply{set(0,0,length.coerceAtLeast(previous+1),MediaCodec.BUFFER_FLAG_END_OF_STREAM)})
            if(hasAudio)read(voice){extractor->
                extractor.selectTrack(track(extractor,MediaFormat.MIMETYPE_AUDIO_AAC));val last=copy(extractor,out,audioTrack,0,length,-1,buffer)
                check(last>=0);out.writeSampleData(audioTrack,ByteBuffer.allocate(0),MediaCodec.BufferInfo().apply{set(0,0,length.coerceAtLeast(last+1),MediaCodec.BUFFER_FLAG_END_OF_STREAM)})
            }
            out.stop();started=false;out.release();muxer=null
            // Validate actual tracks and sync before making the final name visible.
            check(validMovie(part,hasAudio));RandomAccessFile(part,"rw").use{it.fd.sync()}
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            return Movie(target,first,end,hasAudio)
        }finally{
            if(started)runCatching{muxer?.stop()};runCatching{muxer?.release()};part.delete();voice.delete()
        }
    }
}
