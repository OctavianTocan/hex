package ly.anoma.hex.own

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import java.io.File
import java.io.IOException

/** Captures the already-consented display only. Image arrival is our signal:
 * coalesce to a bounded 80 ms sample and retain color/local changes, a short
 * settling candidate, explicit marks, and periodic motion coverage. No global
 * touch observer, content/permission expansion or constant full-frame copies. */
internal class AnnotateStills(private val projection:MediaProjection,private val made:Annotating,private val density:Int,private val clock:()->Long,private val failed:()->Unit,private val withVideo:Boolean=false,private val videoFailed:()->Unit={}) {
    private val thread=HandlerThread("h4x stills").apply{start()}
    private val on=Handler(thread.looper)
    fun working()=thread.isAlive
    private var reader:ImageReader?=null
    private var display:VirtualDisplay?=null
    private var video:AnnotateVideoCapture?=null
    private var videoLost=false
    private val videoTick=object:Runnable{override fun run(){
        if(collecting&&video!=null&&attachedGeneration==generation){
            recordVideo(null);if(collecting&&video!=null)on.postDelayed(this,250)
        }
    }}
    private var width=0;private var height=0
    private var wantedWidth=0;private var wantedHeight=0
    private data class Snapshot(val t:Long,val signature:IntArray,val bitmap:Bitmap,val width:Int,val height:Int,val reason:StillReason)
    private var candidate:Snapshot?=null
    private var rowPixels=IntArray(0)
    private var shown:IntArray?=null
    private var keptAt=-1L
    private var routineCount=0;private var importantCount=0
    private var routineBytes=0L;private var importantBytes=0L
    private var movingSince=-1L
    private var lastTransient=-1L
    private var requested:Pair<StillReason,Long>?=null
    private var drawing=false
    @Volatile private var collecting=true
    @Volatile private var generation=0L
    private var attachedGeneration=0L
    private var readyAt=0L
    private var lastSample=Long.MIN_VALUE/2
    private var queued=false
    private var hasClosed=false
    private val attachLater=Runnable{if(collecting)attach(wantedWidth,wantedHeight,generation)}
    private val looking=Runnable{queued=false;look()}
    private val settling=Runnable{settle()}
    private val safety=object:Runnable{override fun run(){if(collecting){scheduleLook();on.postDelayed(this,SAFETY_MS)}}}

    /** The consent screen is gone before acquiring a visible annotation frame. */
    fun start(wide:Int,high:Int){
        on.post{readyAt=SystemClock.elapsedRealtime()+LEAVE_MS;wantedWidth=wide;wantedHeight=high;attach(wide,high,generation);scheduleLook();on.postDelayed(safety,SAFETY_MS)}
    }
    /** One consent, one virtual display; a pause only detaches its surface. */
    fun size(wide:Int,high:Int)=on.post{
        wantedWidth=wide;wantedHeight=high
        if(collecting)attach(wide,high,generation)
    }
    private fun attach(wide:Int,high:Int,epoch:Long){
        if(!collecting||epoch!=generation||wide<=0||high<=0)return
        // The video source must be attached only after the consent UI has
        // gone; a truly static display then still supplies an initial frame
        // without promoting a stale pre-consent image from a texture queue.
        val now=SystemClock.elapsedRealtime()
        if(withVideo&&display==null&&now<readyAt){on.removeCallbacks(attachLater);on.postDelayed(attachLater,readyAt-now);return}
        val scale=minOf(1f,LONGEST/maxOf(wide,high));val w=(wide*scale).toInt();val h=(high*scale).toInt()
        if(w<=0||h<=0)return
        if(reader!=null&&w==width&&h==height&&attachedGeneration==epoch)return
        val rotated=width>0&&(w!=width||h!=height)
        discardCandidate();width=w;height=h;shown=null;movingSince=-1
        if(rotated)requested=StillReason.Rotation to clock()
        val next=runCatching{ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2)}.getOrElse{failed();return}
        val old=reader;reader=next
        val opened=runCatching{
            val there=display
            if(there!=null)there.surface=null
            if(withVideo&&!videoLost&&video==null){
                video=runCatching{AnnotateVideoCapture(File(made.folder,"video-parts"),w,h)}.getOrElse{loseVideo();null}
            }
            val output=video?.let{encoder->
                runCatching{encoder.attach(w,h,next.surface,on){frame->recordVideo(frame)}}.getOrElse{loseVideo();next.surface}
            }?:next.surface
            if(there!=null){there.resize(w,h,density);there.surface=output}
            else display=projection.createVirtualDisplay("h4x annotate",w,h,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,output,null,on)
            display!=null
        }.getOrDefault(false)
        old?.setOnImageAvailableListener(null,null);old?.close();attachedGeneration=epoch
        if(!opened){next.close();reader=null;failed();return}
        next.setOnImageAvailableListener({source->if(source===reader&&collecting&&attachedGeneration==generation)scheduleLook()},on)
        on.removeCallbacks(videoTick);if(video!=null)on.postDelayed(videoTick,250)
        scheduleLook()
    }
    private fun loseVideo(){
        val old=video;video=null
        if(!videoLost){videoLost=true;videoFailed()}
        runCatching{old?.close(save=true,timeUs=clock()*1000L)}
    }
    private fun recordVideo(frame:SurfaceTexture?){
        val epoch=generation
        if(!collecting||attachedGeneration!=epoch||SystemClock.elapsedRealtime()<readyAt)return
        val encoder=video?:return
        runCatching{encoder.frame(frame,clock()*1000L,requested!=null){collecting&&generation==epoch}}.onFailure{
            // Preserve screen stills and the audio session when only optional
            // video fails. The same projection returns to its normal reader.
            on.removeCallbacks(videoTick)
            runCatching{display?.surface=null}
            loseVideo()
            if(collecting&&epoch==generation&&runCatching{display?.surface=reader?.surface;display!=null}.getOrDefault(false).not())failed()
        }
    }
    private fun scheduleLook(immediate:Boolean=false){
        if(!collecting||attachedGeneration!=generation)return
        if(queued&&!immediate)return
        on.removeCallbacks(looking);queued=true
        val now=SystemClock.elapsedRealtime()
        val at=maxOf(readyAt,if(immediate)now else lastSample+SAMPLE_MS)
        on.postDelayed(looking,(at-now).coerceAtLeast(0L))
    }
    private fun discardCandidate(){on.removeCallbacks(settling);candidate?.bitmap?.recycle();candidate=null}
    /** Synchronously retire the acquisition epoch. Stale callbacks, samples
     * and settling candidates may not write after pause or scope loss. */
    fun pause(){
        if(!collecting)return
        collecting=false;generation++
        on.post{
            on.removeCallbacks(attachLater);on.removeCallbacks(looking);on.removeCallbacks(safety);on.removeCallbacks(videoTick);queued=false;drawing=false;requested=null
            discardCandidate();movingSince=-1
            runCatching{display?.surface=null};runCatching{video?.detach()}.onFailure{loseVideo()}
            reader?.setOnImageAvailableListener(null,null);reader?.close();reader=null;shown=null
        }
    }
    fun resume(){
        if(collecting)return
        collecting=true;val epoch=++generation
        on.post{if(!collecting||generation!=epoch)return@post;readyAt=maxOf(readyAt,SystemClock.elapsedRealtime());attach(wantedWidth,wantedHeight,epoch);on.removeCallbacks(safety);on.postDelayed(safety,SAFETY_MS);scheduleLook(true)}
    }

    fun pen(t:Long)=on.post{if(!collecting)return@post;tell{made.pen(t)};request(StillReason.Pen,t,true)}
    /** During a stroke the stable prior screen is already retained. Don't save
     * partial animated ink as routine navigation; capture the completed mark. */
    fun drawing(now:Boolean)=on.post{drawing=now;if(now){discardCandidate();movingSince=-1}else scheduleLook(true)}
    fun stroke(one:org.json.JSONObject)=on.post{
        if(!collecting)return@post
        drawing=false;tell{made.stroke(one)}
        val marker=one.has("pin")
        request(if(marker)StillReason.Marker else StillReason.Stroke,one.optLong("t1",clock()),marker)
    }
    fun undo()=on.post{if(collecting){tell{made.undo()};discardCandidate();shown=null;movingSince=-1;request(StillReason.Undo,clock(),false)}}
    private fun request(reason:StillReason,t:Long,immediate:Boolean){
        requested=reason to t
        if(immediate){scheduleLook(true);on.removeCallbacks(settling);on.postDelayed(settling,SETTLE_MS)}
        else{on.removeCallbacks(settling);on.postDelayed(settling,SETTLE_MS);scheduleLook()}
    }
    private inline fun tell(change:()->Unit){try{change()}catch(_:IOException){}}

    private fun snapshot(image:Image,signature:IntArray,t:Long,reason:StillReason,reuse:Bitmap?=null):Snapshot? = runCatching{
        val plane=image.planes[0]
        // Some ImageReader buffers do not include the trailing row padding.
        // Never fail a relevant screenshot just because the stride exceeds
        // the actual valid buffer; copy its real pixels in that case.
        val packed=plane.pixelStride==4&&plane.rowStride%4==0&&plane.buffer.limit().toLong()>=plane.rowStride.toLong()*image.height
        val wide=if(packed)plane.rowStride/4 else image.width
        // Keep one padded mutable candidate during motion rather than allocate
        // and crop a full-resolution bitmap on every significant image.
        val padded=reuse?.takeIf{it.width==wide&&it.height==image.height}?:Bitmap.createBitmap(wide,image.height,Bitmap.Config.ARGB_8888)
        try{
            if(packed){plane.buffer.rewind();padded.copyPixelsFromBuffer(plane.buffer)}else{
                if(rowPixels.size<image.width)rowPixels=IntArray(image.width)
                for(y in 0 until image.height){
                    for(x in 0 until image.width){
                        val at=y*plane.rowStride+x*plane.pixelStride
                        val r=plane.buffer.get(at).toInt() and 255;val g=plane.buffer.get(at+1).toInt() and 255;val b=plane.buffer.get(at+2).toInt() and 255
                        rowPixels[x]=0xff000000.toInt() or (r shl 16) or (g shl 8) or b
                    }
                    padded.setPixels(rowPixels,0,image.width,0,y,image.width,1)
                }
            }
            padded.setHasAlpha(false)
            Snapshot(t,signature,padded,width,height,reason)
        }catch(e:Exception){if(padded!==reuse)padded.recycle();throw e}
    }.getOrNull()
    private fun sample(image:Image):IntArray{
        val plane=image.planes[0];val grid=StillChange.GRID
        return IntArray(grid*grid){i->
            val y=((i/grid)*image.height+image.height/2)/grid;val x=((i%grid)*image.width+image.width/2)/grid
            val at=y.coerceAtMost(image.height-1)*plane.rowStride+x.coerceAtMost(image.width-1)*plane.pixelStride
            fun part(k:Int)=plane.buffer.get(at+k).toInt() and 255
            (part(0) shl 16) or (part(1) shl 8) or part(2)
        }
    }
    private fun look(){
        val epoch=generation
        if(!collecting||attachedGeneration!=epoch)return
        if(SystemClock.elapsedRealtime()<readyAt){scheduleLook();return}
        lastSample=SystemClock.elapsedRealtime()
        val image=runCatching{reader?.acquireLatestImage()}.getOrNull()
        if(image==null){if((candidate!=null||requested!=null)&&!on.hasCallbacks(settling))on.postDelayed(settling,SETTLE_MS);return}
        image.use{
            video?.stillConsumed()
            if(!collecting||generation!=epoch)return
            if(drawing&&requested==null)return
            val sig=runCatching{sample(it)}.getOrNull()?:return
            val t=clock()
            val before=shown
            val change=StillChange.between(before,sig)
            val previous=candidate
            val explicit=requested
            if(before==null){
                snapshot(it,sig,t,explicit?.first?:StillReason.First)?.let{frame->keep(frame,frame.reason,explicit?.second,epoch);frame.bitmap.recycle()}
                requested=null;return
            }
            if(explicit?.first==StillReason.Marker||explicit?.first==StillReason.Pen){
                // A fresh frame at the deliberate event. Even if visually
                // unchanged, retain/associate the marker; next settled frame
                // can still establish the completed on-screen change.
                discardCandidate()
                if(explicit.first==StillReason.Pen&&before.contentEquals(sig))promote(explicit.first,explicit.second)
                else {
                    val frame=snapshot(it,sig,t,explicit.first)
                    if(frame!=null){keep(frame,frame.reason,explicit.second,epoch);frame.bitmap.recycle()}else missed(explicit.first,explicit.second)
                }
                requested=null
                // A marker's actual fresh capture is kept even for a tiny
                // change below routine thresholds. Subsequent visual settling
                // is handled by the ordinary adaptive sampler, not a second
                // allegedly missed explicit action.
                if(explicit.first==StillReason.Marker)scheduleLook()
                return
            }
            if(change==StillChange.Kind.Same&&explicit==null){
                // Something appeared then disappeared before the settling
                // tick. Preserve the actual short-lived state and restoration,
                // not a guessed click/tap or a flood of animation frames.
                if(previous!=null&&t-previous.t>=TRANSIENT_MIN_MS&&(lastTransient<0||t-lastTransient>=TRANSIENT_GAP_MS)&&
                    StillBudget.allowed(t,StillReason.Transient,importantCount,importantBytes)&&
                    StillBudget.allowed(t,StillReason.Restored,importantCount+1,importantBytes)){
                    if(keep(previous,StillReason.Transient,null,epoch)){
                        snapshot(it,sig,t,StillReason.Restored)?.let{frame->keep(frame,frame.reason,null,epoch);frame.bitmap.recycle()}
                        lastTransient=t
                    }
                }
                discardCandidate();movingSince=-1;return
            }
            if(previous!=null&&StillChange.between(previous.signature,sig)==StillChange.Kind.Same){
                // Real sample confirmed that the candidate settled. Preserve
                // the visual frame's own timestamp rather than a timer time.
                if(t-previous.t>=SETTLE_MS&&!drawing)settle()
                return
            }
            if(movingSince<0)movingSince=t
            val reason=explicit?.first?:if(change==StillChange.Kind.Local)StillReason.Local else StillReason.Settled
            val next=snapshot(it,sig,t,reason,previous?.bitmap)
            if(next==null){discardCandidate();return}
            on.removeCallbacks(settling)
            if(previous?.bitmap!==next.bitmap)previous?.bitmap?.recycle()
            candidate=next
            // Fast scroll/animation can run for seconds: one periodic real
            // snapshot, then a final settled state, never every frame.
            if(!drawing&&explicit==null&&t-movingSince>=MOTION_MS){
                keep(next,StillReason.Motion,null,epoch);discardCandidate();movingSince=t
            }else on.postDelayed(settling,SETTLE_MS)
        }
    }
    private fun settle(){
        val epoch=generation
        if(!collecting||attachedGeneration!=epoch||drawing)return
        val here=candidate;val explicit=requested
        if(here!=null){keep(here,explicit?.first?:here.reason,explicit?.second,epoch);discardCandidate()}
        else if(explicit!=null)missed(explicit.first,explicit.second)
        requested=null;movingSince=-1
    }
    /** If a marker arrives on exactly the same visual screen, associate the
     * actual prior capture, rather than duplicating pixels at a false time. */
    private fun promote(reason:StillReason,at:Long,closing:Boolean=false){
        if(keptAt<0||(!collecting&&!closing)){missed(reason,at);return}
        val associated=runCatching{made.promoteStill(keptAt,reason.wire,at)}.getOrDefault(false)
        if(!associated)missed(reason,at)
    }
    private fun missed(reason:StillReason,at:Long){tell{made.missedStill(reason.wire,at)}}
    private fun keep(frame:Snapshot,reason:StillReason,eventAt:Long?,epoch:Long,closing:Boolean=false):Boolean{
        if((!collecting||generation!=epoch)&&!closing)return false
        val t=frame.t
        fun missing(){if(eventAt!=null){if(shown?.contentEquals(frame.signature)==true)promote(reason,eventAt,closing)else missed(reason,eventAt)}}
        if(t<=keptAt){missing();return false}
        val important=reason.important
        val count=if(important)importantCount else routineCount
        val bytes=if(important)importantBytes else routineBytes
        if(!StillBudget.allowed(t,reason,count,bytes)||made.folder.usableSpace<MeetingRules.STOP_ROOM){
            missing();return false
        }
        val file=Annotating.still(made.folder,t)
        // Crop padding only for an accepted keyframe, not every sampled image.
        val cropped=runCatching{Bitmap.createBitmap(frame.bitmap,0,0,frame.width,frame.height)}.getOrNull()?:run{missing();return false}
        val saved=try{file.outputStream().use{cropped.compress(Bitmap.CompressFormat.WEBP_LOSSLESS,0,it)}}catch(_:IOException){false}
            finally{if(cropped!==frame.bitmap)cropped.recycle()}
        val n=file.length();val limit=if(important)StillBudget.IMPORTANT_BYTES else StillBudget.ROUTINE_BYTES
        if(!saved||n<=0||bytes+n>limit||(!closing&&(!collecting||generation!=epoch))){file.delete();if(collecting||closing)missing();return false}
        try{made.still(t,reason.wire,eventAt)}catch(_:IOException){file.delete();missing();return false}
        shown=frame.signature;keptAt=t
        if(important){importantCount++;importantBytes+=n}else{routineCount++;routineBytes+=n}
        return true
    }
    /** Never acquire a new frame after Stop. Only a snapshot accepted during
     * the same active epoch may be finished. A paused or scope-retired image
     * is not promoted into the final export. */
    fun close(save:Boolean=true,done:()->Unit){
        val wasCollecting=collecting;val epoch=generation
        collecting=false;generation++
        on.post{
            if(hasClosed){done();return@post};hasClosed=true
            on.removeCallbacksAndMessages(null);queued=false
            val last=candidate;val explicit=requested
            if(save&&wasCollecting&&attachedGeneration==epoch&&!drawing){
                if(last!=null)keep(last,explicit?.first?:StillReason.Final,explicit?.second,epoch,closing=true)
                else if(explicit!=null)missed(explicit.first,explicit.second)
            }
            discardCandidate();requested=null
            reader?.setOnImageAvailableListener(null,null);runCatching{display?.release()};display=null
            runCatching{video?.close(save,clock()*1000L)}.onFailure{if(save&&!videoLost){videoLost=true;videoFailed()}}
            video=null;reader?.close();reader=null
            done();thread.quitSafely()
        }
    }
    private companion object {
        const val SAMPLE_MS=80L;const val SAFETY_MS=900L;const val LEAVE_MS=700L
        const val SETTLE_MS=140L;const val MOTION_MS=1250L;const val TRANSIENT_MIN_MS=65L;const val TRANSIENT_GAP_MS=420L
        const val LONGEST=2400f
    }
}
