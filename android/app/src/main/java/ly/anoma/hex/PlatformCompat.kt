package ly.anoma.hex

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Display
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Android 10 has real display bounds and system insets, not WindowMetrics or window-type contexts. Newer devices
 * retain the existing exact platform window metrics. On older overlays, prefer attached root insets; before attach,
 * use conservative decoration space so a movable control never needs to hide system navigation. */
internal data class SafeDisplay(val bounds: Rect, val insets: Insets)
internal fun View.compatInsets(insets: WindowInsets): WindowInsetsCompat = WindowInsetsCompat.toWindowInsetsCompat(insets, this)
internal fun View.safeInsets(mask: Int): Insets? = ViewCompat.getRootWindowInsets(this)?.getInsetsIgnoringVisibility(mask)
internal val safeSystemBars get() = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
internal fun WindowManager.safeDisplay(context: Context, view: View?, maximum: Boolean = false, mask: Int = safeSystemBars): SafeDisplay {
    if (Build.VERSION.SDK_INT >= 30) {
        val metrics = if (maximum) maximumWindowMetrics else currentWindowMetrics
        return SafeDisplay(metrics.bounds, WindowInsetsCompat.toWindowInsetsCompat(metrics.windowInsets).getInsetsIgnoringVisibility(mask))
    }
    @Suppress("DEPRECATION") val display = defaultDisplay
    val real = Point(); val usable = Point()
    @Suppress("DEPRECATION") run { display.getRealSize(real); display.getSize(usable) }
    val root = view?.safeInsets(mask)
    // getSize is the older platform's decor-adjusted area. Before an overlay has a root, reserve the unknown
    // lateral decoration on both sides; a later attached inset replaces this deliberately conservative fallback.
    val wide = (real.x - usable.x).coerceAtLeast(0)
    val high = (real.y - usable.y).coerceAtLeast(0)
    val status = context.resources.let { resources ->
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id != 0) resources.getDimensionPixelSize(id) else (24 * resources.displayMetrics.density).toInt()
    }
    val side = if ((root?.left ?: 0) + (root?.right ?: 0) > 0) 0 else wide
    val top = maxOf(status, root?.top ?: 0)
    val bottom = root?.bottom?.takeIf { it > 0 } ?: high
    return SafeDisplay(Rect(0, 0, real.x, real.y), Insets.of(maxOf(side, root?.left ?: 0), top, maxOf(side, root?.right ?: 0), bottom))
}
internal fun Context.overlayWindowContext(): Context {
    val onDisplay = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.let { createDisplayContext(it) } ?: this
    return if (Build.VERSION.SDK_INT >= 30) onDisplay.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) else onDisplay
}
internal fun Context.phoneVibrator(): Vibrator? = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
internal fun Vibrator.effectSupport(effect: Int): Int = if (Build.VERSION.SDK_INT >= 30) areAllEffectsSupported(effect) else Vibrator.VIBRATION_EFFECT_SUPPORT_UNKNOWN
internal fun View.motionBlur(radius: Float) {
    if (Build.VERSION.SDK_INT >= 31) setRenderEffect(if (radius < .5f) null else RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL))
}
internal fun Notification.Builder.immediateForeground(): Notification.Builder = apply {
    if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
}
internal fun Context.newMediaRecorder(): MediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
/** API 29 supports mediaProjection/mediaPlayback types but the microphone type itself arrived in API 30. The
 * original explicit visible notification and permission rules remain in force; never replace a type on newer OSes. */
internal fun Service.startTypedForeground(id: Int, note: Notification, types: Int) {
    val supported = if (Build.VERSION.SDK_INT == 29) types and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE.inv() else types
    startForeground(id, note, supported)
}
