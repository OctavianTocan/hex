package ly.anoma.probe

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.abs

/** One consent, one virtual display, a still about every 220 ms as on the desktop, and the microphone beside it. */
class ProbeCapture : Service() {
    private val worker = HandlerThread("stills").apply { start() }
    private lateinit var on: Handler
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    @Volatile private var running = false
    private var began = 0L; private var frames = 0; private var changed = 0; private var spent = 0L; private var kept = 0
    private var last: IntArray? = null
    @Volatile private var loudest = 0; @Volatile private var heard = 0L

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { finish("Stop was tapped"); return START_NOT_STICKY }
        val data = intent?.getParcelableExtra(DATA, Intent::class.java)
        if (running || data == null) return START_NOT_STICKY
        on = Handler(worker.looper)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("probe", "Annotate probe", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, ProbeCapture::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "probe").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Capturing the screen and the microphone")
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_media_pause), "Stop", stop).build()).setOngoing(true).build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        running = true; began = SystemClock.elapsedRealtime()
        projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, data)?.also { it.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = finish("Android ended the capture")
            override fun onCapturedContentResize(width: Int, height: Int) { Report.add("content is now ${width}x$height"); on.post { size(width, height) } }
            override fun onCapturedContentVisibilityChanged(visible: Boolean) = Report.add("content visible: $visible")
        }, Handler(mainLooper)) }
        val screen = getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
        on.post { size(screen.width(), screen.height()); on.post(::look) }
        thread { listen() }
        return START_NOT_STICKY
    }

    private fun size(width: Int, height: Int) {
        if (!running) return
        val scale = minOf(1f, 1600f / maxOf(width, height))
        val w = (width * scale).toInt(); val h = (height * scale).toInt()
        val old = reader
        val next = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = next; last = null
        // One token makes one display: a new size changes the one there is.
        val now = display
        if (now == null) display = projection?.createVirtualDisplay("probe", w, h, resources.configuration.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, next.surface, null, on)
        else { now.resize(w, h, resources.configuration.densityDpi); now.surface = next.surface }
        old?.close()
        Report.add("stills are ${w}x$h")
    }

    private fun look() {
        if (!running) return
        val start = SystemClock.elapsedRealtimeNanos()
        runCatching { reader?.acquireLatestImage() }.getOrNull()?.use { image ->
            frames++
            val plane = image.planes[0]
            val grid = IntArray(64 * 36) { i ->
                val x = (i % 64) * image.width / 64; val y = (i / 64) * image.height / 36
                val at = y * plane.rowStride + x * plane.pixelStride
                ((plane.buffer.get(at).toInt() and 255) * 54 + (plane.buffer.get(at + 1).toInt() and 255) * 183 + (plane.buffer.get(at + 2).toInt() and 255) * 19) shr 8
            }
            val before = last
            if (before == null || grid.indices.sumOf { abs(grid[it] - before[it]) } > grid.size * 5) {
                changed++; last = grid
                if (kept < 3 && (kept == 0 || changed % 10 == 0)) keep(image)
            }
        }
        spent += SystemClock.elapsedRealtimeNanos() - start
        if (frames > 0 && frames % 100 == 0) tell()
        on.postDelayed(::look, 220)
    }
    private fun keep(image: android.media.Image) {
        val plane = image.planes[0]
        val wide = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind(); wide.copyPixelsFromBuffer(plane.buffer)
        val folder = Report.pictures(this).apply { mkdirs() }
        File(folder, "still-${++kept}.png").outputStream().use { Bitmap.createBitmap(wide, 0, 0, image.width, image.height).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun tell() {
        val seconds = (SystemClock.elapsedRealtime() - began) / 1000
        val milliamps = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1000
        Report.add("$seconds s: $frames stills, $changed changed, ${spent / 1_000_000 / maxOf(1, frames)} ms each, sound ${heard / 16_000} s, loudest $loudest, battery $milliamps mA")
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun listen() {
        val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 64_000)
        val block = ShortArray(1_600)
        try {
            record.startRecording()
            while (running) { val n = record.read(block, 0, block.size); if (n <= 0) break; heard += n; for (i in 0 until n) loudest = maxOf(loudest, abs(block[i].toInt())) }
        } catch (why: Exception) { Report.add("microphone: ${why.javaClass.simpleName}") } finally { record.release() }
    }

    private fun finish(why: String) {
        if (running) { running = false; tell(); Report.add(why) }
        display?.release(); display = null
        projection?.let { projection = null; runCatching { it.stop() } }
        if (::on.isInitialized) on.post { reader?.close(); reader = null; worker.quitSafely() }
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    override fun onDestroy() { if (running) finish("The service ended"); super.onDestroy() }
    companion object { const val DATA = "data"; const val STOP = "stop" }
}
