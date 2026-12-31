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

    fun of(context: Context,motion:BackgroundTouch?=null): Drawable {
        val colour = context.getColor(R.color.keyboard)
        val look = KeyLook(context)
        if (look.ground != Ground.Photo) held = null
        val still = when (look.ground) {
            Ground.Plain -> ColorDrawable(colour)
            Ground.Gradient -> GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(colour, ColorUtils.blendARGB(colour, context.getColor(R.color.accent), look.gradient / 100f)))
            Ground.Photo -> photo(context)?.let { Picture(it, ColorUtils.setAlphaComponent(colour, look.veil * 255 / 100)) } ?: ColorDrawable(colour)
        }
        if (look.backgroundScene == BackgroundScene.Off || look.sceneStrength == 0) return still
        val ink = ly.anoma.hex.keyboard.legibleOnKeyboard(colour, context.getColor(R.color.ink))
        return Living(context, still, look.backgroundScene, colour, ink, context.getColor(R.color.accent), look.sceneStrength,!look.borders,look.sceneSpeed,look.scenePaused,motion)
    }

    /** Beneath Android's own buttons. From Android 15 the keyboard itself reaches there; before, the bar is a strip of one colour. */
    fun bar(context: Context): Int = when {
        KeyLook(context).ground == Ground.Plain && (KeyLook(context).backgroundScene == BackgroundScene.Off || KeyLook(context).sceneStrength == 0) -> context.getColor(R.color.keyboard)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> Color.TRANSPARENT
        else -> context.getColor(R.color.keyboard)
    }

    /** The keycaps let a little of a photo through. */
    fun cap(look: KeyLook, colour: Int, ink: Int, quiet: Int): Int {
        val alpha = SceneContrast.capFor(look.backgroundScene,look.sceneStrength,look.sceneThroughKeys,look.ground==Ground.Photo,colour,ink,quiet)
        return ColorUtils.setAlphaComponent(colour, minOf(Color.alpha(colour), alpha))
    }

    private class Living(private val context: Context, private val still: Drawable, private val scene: BackgroundScene,
                         base: Int, ink: Int, accent: Int, strength: Int, bare: Boolean, private val speed: Int,
                         private val paused:Boolean,private val motion:BackgroundTouch?) : Drawable() {
        private val painter=BackgroundPainter(scene,base,ink,accent,strength,bare,vivid=!bare)
        private val safe=BackgroundPainter(scene,base,ink,accent,strength,true)
        override fun onBoundsChange(bounds: Rect) { still.bounds = bounds }
        override fun draw(canvas: Canvas) {
            still.draw(canvas)
            val time=BackgroundFrames.time(context,scene,paused,speed)
            if(motion?.hasPlane==true)painter.draw(canvas,bounds.left+motion.left,bounds.top+motion.top,motion.wide,motion.high,time,
                motion.takeIf{BackgroundFrames.moving(context,scene,paused)},android.os.SystemClock.uptimeMillis())
            else safe.draw(canvas,bounds.left.toFloat(),bounds.top.toFloat(),bounds.width().toFloat(),bounds.height().toFloat(),time)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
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
