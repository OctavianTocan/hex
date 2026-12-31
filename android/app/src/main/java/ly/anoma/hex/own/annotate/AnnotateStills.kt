package ly.anoma.hex.own

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import java.io.IOException
import kotlin.math.abs

/** Pictures of the screen: the first one, one each time it changed and came to rest, and one after each stroke. Everything here and
 * every change to [made] happens on its one thread. */
internal class AnnotateStills(private val projection: MediaProjection, private val made: Annotating, private val density: Int, private val clock: () -> Long, private val failed: () -> Unit) {
    private val thread = HandlerThread("h4x stills").apply { start() }
    private val on = Handler(thread.looper)
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var width = 0
    private var height = 0
    /** What is on the screen now, with the padding its rows came with. */
    private var now: Bitmap? = null
    private var seen: IntArray? = null
    /** What the last still shows. */
    private var shown: IntArray? = null
    private var keptAt = -1L
    private var count = 0
    private var asked = -1L
    private var drawing = false
    @Volatile private var collecting=true
    @Volatile private var generation=0L
    private var attachedGeneration=0L
    private var wantedWidth=0;private var wantedHeight=0
    private val looking=Runnable {look()}

    /** Our own screen, where it was asked for, is gone by the first look. */
    fun start(wide: Int, high: Int) {size(wide,high);on.postDelayed(looking,LEAVE_MS)}

    /** One consent makes one display; pause detaches its surface and resume reattaches to that same display. */
    fun size(wide:Int,high:Int)=on.post {
        wantedWidth=wide;wantedHeight=high
        if(collecting)attach(wide,high,generation)
    }
    private fun attach(wide:Int,high:Int,epoch:Long){
        if(!collecting||epoch!=generation||wide<=0||high<=0)return
        val scale=minOf(1f,LONGEST/maxOf(wide,high));val w=(wide*scale).toInt();val h=(high*scale).toInt()
        if(w<=0||h<=0)return
        if(reader!=null&&w==width&&h==height&&attachedGeneration==epoch)return
        width=w;height=h;now=null;seen=null
        val next=runCatching{ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2)}.getOrElse{failed();return}
        val old=reader;reader=next
        val opened=runCatching {
            val there=display
            if(there!=null){there.resize(w,h,density);there.surface=next.surface}
            else display=projection.createVirtualDisplay("h4x annotate",w,h,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,next.surface,null,on)
            display!=null
        }.getOrDefault(false)
        old?.close();attachedGeneration=epoch
        if(!opened){next.close();reader=null;failed()}
    }
    /** Disable acquisition synchronously before the queued surface operation. No new display or consent is synthesized. */
    fun pause(){
        if(!collecting)return
        collecting=false;generation++
        on.post {
            on.removeCallbacks(looking);drawing=false;asked=-1
            runCatching {display?.surface=null};reader?.close();reader=null;now=null;seen=null
        }
    }
    fun resume(){
        if(collecting)return
        collecting=true;val epoch=++generation
        on.post {if(!collecting||generation!=epoch)return@post;attach(wantedWidth,wantedHeight,epoch);on.removeCallbacks(looking);on.post(looking)}
    }

    fun pen(t: Long) = on.post { tell { made.pen(t) } }
    /** A finger is on the sheet: the picture waits for the whole stroke. */
    fun drawing(now: Boolean) = on.post { drawing = now }
    fun stroke(one: org.json.JSONObject) = on.post { drawing = false; asked = clock(); tell { made.stroke(one) } }
    fun undo() = on.post { asked = clock(); tell { made.undo() } }
    private inline fun tell(change: () -> Unit) { try { change() } catch (_: IOException) {} }

    private fun look() {
        val epoch=generation
        if(!collecting||attachedGeneration!=epoch)return
        var moving = false
        val image = try { reader?.acquireLatestImage() } catch (_: IllegalStateException) { null }
        // Android sends nothing while nothing changes.
        image?.use { if(collecting&&generation==epoch){val next=sample(it);moving=seen?.let{last->differ(last,next)}?:false;seen=next;copy(it)} }
        val here = seen
        if (here != null && !drawing && collecting && generation==epoch) {
            val t = clock()
            val wanted = asked >= 0 && t - asked >= SETTLE_MS
            val new = shown?.let { differ(it, here) } ?: true
            if (wanted || new && (!moving || t - keptAt >= STIR_MS) && t - keptAt >= apart()) keep(maxOf(t, keptAt + 1), here)
        }
        if(collecting&&generation==epoch)on.postDelayed(looking,EVERY_MS)
    }
    /** A film or a game changes all the time: the longer it goes on, the fewer are kept. */
    private fun apart() = when { count < 120 -> 0L; count < 240 -> 5_000L; else -> Long.MAX_VALUE }

    private fun keep(t: Long, here: IntArray) {
        val whole = Bitmap.createBitmap(now ?: return, 0, 0, width, height).apply { setHasAlpha(false) }
        shown = here; keptAt = t; asked = -1; count++
        if (made.folder.usableSpace < MeetingRules.STOP_ROOM) return
        val file = Annotating.still(made.folder, t)
        val saved = try { file.outputStream().use { whole.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 0, it) } } catch (_: IOException) { false }
        if (saved) tell { made.still(t) } else file.delete()
    }
    private fun copy(image: Image) {
        val plane = image.planes[0]
        val wide = plane.rowStride / plane.pixelStride
        val to = now?.takeIf { it.width == wide && it.height == image.height } ?: Bitmap.createBitmap(wide, image.height, Bitmap.Config.ARGB_8888).also { now = it }
        plane.buffer.rewind(); to.copyPixelsFromBuffer(plane.buffer)
    }
    /** How bright it is at points all over the screen. */
    private fun sample(image: Image): IntArray {
        val plane = image.planes[0]
        return IntArray(GRID * GRID) { i ->
            val at = (i / GRID) * image.height / GRID * plane.rowStride + (i % GRID) * image.width / GRID * plane.pixelStride
            fun part(k: Int) = plane.buffer.get(at + k).toInt() and 255
            (part(0) * 54 + part(1) * 183 + part(2) * 19) shr 8
        }
    }
    private fun differ(a: IntArray, b: IntArray) = a.indices.sumOf { abs(a[it] - b[it]) } > a.size * CHANGED

    /** The last still, then [done] on this thread, which ends. */
    fun close(save:Boolean=true,done:()->Unit) {
        collecting=false;generation++
        on.post {
            on.removeCallbacksAndMessages(null)
            val here=seen
            if(save&&here!=null&&(asked>=0||shown?.let{differ(it,here)}!=false))keep(maxOf(clock(),keptAt+1),here)
            runCatching{display?.release()};display=null;reader?.close();reader=null;now=null
            done();thread.quitSafely()
        }
    }

    private companion object {
        const val EVERY_MS = 220L
        const val LEAVE_MS = 700L
        /** So long after a stroke its last part is on the screen. */
        const val SETTLE_MS = 100L
        const val STIR_MS = 1_500L
        const val GRID = 48
        const val CHANGED = 4
        const val LONGEST = 2_400f
    }
}
