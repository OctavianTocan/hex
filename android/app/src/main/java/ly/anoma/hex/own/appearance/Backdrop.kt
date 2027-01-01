package ly.anoma.hex.own

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderNode
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** What lies behind the keys. */
internal enum class Ground { Plain, Gradient, Photo }

/** The keyboard's background. A photo lies under a veil of the theme's own colour, so what is written on it stays readable. */
internal object Backdrop {
    /** As large as the widest phone screens need, so that a camera's picture takes no more memory than it must. */
    private const val LONGEST = 1600
    const val CAP = 0xD0
    private var held: Pair<Long, Bitmap>? = null

    fun of(context: Context, motion: BackgroundTouch? = null, clock: BackgroundFrameClock = BackgroundFrameClock(),
           measure: () -> Boolean = { false }): Drawable {
        val colour = PhoneLook.color(context,R.color.keyboard)
        val look = KeyLook(context)
        val accent = PhoneLook.color(context,R.color.accent)
        if (look.ground != Ground.Photo) held = null
        val still = when (look.ground) {
            Ground.Plain -> if (look.phonePalette == PhonePalette.Frost) GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(colour,ColorUtils.blendARGB(colour,PhoneLook.color(context,R.color.sheet),.48f),colour)) else ColorDrawable(colour)
            Ground.Gradient -> GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(colour, ColorUtils.blendARGB(colour, accent, look.gradient / 100f)))
            Ground.Photo -> photo(context)?.let { Picture(it, ColorUtils.setAlphaComponent(colour, look.veil * 255 / 100)) } ?: ColorDrawable(colour)
        }
        if (look.backgroundScene == BackgroundScene.Off || look.sceneStrength == 0) return still
        val ink = ly.anoma.hex.keyboard.legibleOnKeyboard(colour, PhoneLook.color(context,R.color.ink))
        return Living(still, look.backgroundScene, colour, ink, accent, look.sceneStrength,!(look.borders||look.phoneUniformCaps),look.sceneSpeed,motion,clock,measure)
    }

    /** Beneath Android's own buttons. From Android 15 the keyboard itself reaches there; before, the bar is a strip of one colour. */
    fun bar(context: Context): Int = when {
        KeyLook(context).ground == Ground.Plain && (KeyLook(context).backgroundScene == BackgroundScene.Off || KeyLook(context).sceneStrength == 0) -> PhoneLook.color(context,R.color.keyboard)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> Color.TRANSPARENT
        else -> PhoneLook.color(context,R.color.keyboard)
    }

    /** The keycaps let a little of a photo through. */
    fun cap(look: KeyLook, colour: Int, ink: Int, quiet: Int): Int {
        val alpha = SceneContrast.capFor(look.backgroundScene,look.sceneStrength,look.sceneThroughKeys,look.ground==Ground.Photo,colour,ink,quiet)
        return ColorUtils.setAlphaComponent(colour, minOf(Color.alpha(colour), alpha))
    }

    private class Living(private val still: Drawable, scene: BackgroundScene, base: Int, ink: Int, accent: Int,
                         strength: Int, bare: Boolean, private val speed: Int, private val motion: BackgroundTouch?,
                         private val clock: BackgroundFrameClock, measure: () -> Boolean) : Drawable() {
        private val painter = BackgroundPainter(scene,base,ink,accent,strength,bare,vivid=!bare)
        private val safe = BackgroundPainter(scene,base,ink,accent,strength,true)
        private val cache = SceneRecordingCache()
        private val clip = Rect()
        private var node: RenderNode? = null
        private var hardwareFailed = false
        private val stats = SceneDrawStats(scene,measure)
        override fun onBoundsChange(bounds: Rect) { still.bounds = bounds; cache.invalidate() }
        override fun draw(canvas: Canvas) {
            still.draw(canvas)
            val plane = motion?.hasPlane == true
            val left = bounds.left + if (plane) motion!!.left else 0f
            val top = bounds.top + if (plane) motion!!.top else 0f
            val width = if (plane) motion!!.wide else bounds.width().toFloat()
            val height = if (plane) motion!!.high else bounds.height().toFloat()
            if (width <= 0f || height <= 0f || !canvas.getClipBounds(clip) ||
                clip.left >= left + width || clip.right <= left || clip.top >= top + height || clip.bottom <= top) return
            val art = if (plane) painter else safe
            val touches = motion.takeIf { plane && clock.moving }
            val time = clock.time(speed)
            val began = stats.begin()
            // A recording contains only the bounded scene, not keycaps, input or the system navigation band.
            // The outer IME may redraw at the screen's full rate, but the art is built once per scene sample/geometry.
            if (canvas.isHardwareAccelerated && !hardwareFailed) {
                try {
                    val layer = node ?: RenderNode("h4x background scene").also { node = it }
                    val recorded = !layer.hasDisplayList() || !cache.matches(clock.revision,width,height,plane)
                    if (recorded) {
                        val w = kotlin.math.ceil(width).toInt(); val h = kotlin.math.ceil(height).toInt()
                        layer.setPosition(0,0,w,h)
                        // Within the plane budget, cache the actual rasterized scene as a compositing layer too.
                        // Key feedback at full display rate then blends one unchanged scene instead of all its translucent paths.
                        layer.setUseCompositingLayer(w.toLong()*h <= MAX_SCENE_LAYER_PIXELS,null)
                        val recording = layer.beginRecording(w,h)
                        try { art.draw(recording,0f,0f,width,height,time,touches,clock.sampledAt) }
                        finally { layer.endRecording() }
                        cache.record(clock.revision,width,height,plane)
                    }
                    val saved = canvas.save()
                    try { canvas.translate(left,top); canvas.drawRenderNode(layer) }
                    finally { canvas.restoreToCount(saved) }
                    stats.end(began,recorded,false)
                    return
                } catch (_: RuntimeException) {
                    // A software canvas or rejected hardware recording must retain the scene, not fail the keyboard.
                    hardwareFailed = true; cache.invalidate(); node = null
                }
            }
            art.draw(canvas,left,top,width,height,time,touches,clock.sampledAt)
            stats.end(began,true,true)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
        private companion object { const val MAX_SCENE_LAYER_PIXELS = 2_500_000L }
    }

    fun photo(context: Context): Bitmap? {
        val file = file(context)
        val made = file.lastModified()
        if (made == 0L) return null
        held?.takeIf { it.first == made }?.let { return it.second }
        return BitmapFactory.decodeFile(file.path)?.also { held = made to it }
    }

    /** Copies the picture into the app, small enough, so that it stays when the original goes. Off the main thread. */
    fun keep(context: Context, from: Uri): Boolean = runCatching {
        val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, from)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val share = LONGEST.toFloat() / max(info.size.width, info.size.height)
            if (share < 1f) decoder.setTargetSize((info.size.width * share).roundToInt().coerceAtLeast(1), (info.size.height * share).roundToInt().coerceAtLeast(1))
        }
        val next = File(context.filesDir, "own-background.new")
        next.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        next.renameTo(file(context))
    }.getOrDefault(false)

    private fun file(context: Context) = File(context.filesDir, "own-background.jpg")

    /** Covers its bounds from the picture's middle. */
    private class Picture(private val picture: Bitmap, private val veil: Int) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val part = Rect()
        override fun onBoundsChange(bounds: Rect) {
            if (bounds.isEmpty) return
            val share = minOf(picture.width / bounds.width().toFloat(), picture.height / bounds.height().toFloat())
            val wide = (bounds.width() * share).toInt(); val high = (bounds.height() * share).toInt()
            part.set(0, 0, wide, high); part.offset((picture.width - wide) / 2, (picture.height - high) / 2)
        }
        override fun draw(canvas: Canvas) { canvas.drawBitmap(picture, part, bounds, paint); canvas.save(); canvas.clipRect(bounds); canvas.drawColor(veil); canvas.restore() }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }
}
