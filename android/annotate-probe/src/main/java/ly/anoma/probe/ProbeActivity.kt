package ly.anoma.probe

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The steps, in order, and what came of them. */
class ProbeActivity : Activity() {
    private lateinit var report: TextView
    private lateinit var stills: LinearLayout
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 120, 40, 120) }
        fun step(name: String, act: () -> Unit) = page.addView(Button(this).apply { text = name; setOnClickListener { act() } })
        step("1. Turn on the probe keyboard") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        page.addView(EditText(this).apply { hint = "2. Tap here, choose the probe keyboard, try the pen here and in other apps" })
        step("3. Start capture (screen and microphone)") { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1) }
        step("4. Stop capture") { startService(Intent(this, ProbeCapture::class.java).setAction(ProbeCapture.STOP)) }
        step("5. Share the report") { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Report.text), null)) }
        step("Clear") { Report.clear(this); show() }
        report = TextView(this).apply { textSize = 12f; setTextIsSelectable(true) }
        stills = LinearLayout(this)
        page.addView(report); page.addView(stills)
        setContentView(ScrollView(this).apply { addView(page) })
    }
    override fun onResume() { super.onResume(); Report.changed = { runOnUiThread(::show) }; show() }
    override fun onPause() { Report.changed = null; super.onPause() }
    private fun show() {
        report.text = Report.text
        stills.removeAllViews()
        // On this phone only: they show whether the keyboard and the ink are in the stills.
        Report.pictures(this).listFiles().orEmpty().sorted().forEach { file ->
            stills.addView(ImageView(this).apply { setImageBitmap(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })) }, LinearLayout.LayoutParams(0, 600, 1f))
        }
    }
    override fun onRequestPermissionsResult(code: Int, names: Array<String>, results: IntArray) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != 0) { Report.add("no microphone permission"); return }
        @Suppress("DEPRECATION") startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 2)
    }
    @Deprecated("Deprecated in Java") override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (code != 2) return
        if (result != RESULT_OK || data == null) { Report.add("screen capture refused"); return }
        startForegroundService(Intent(this, ProbeCapture::class.java).putExtra(ProbeCapture.DATA, data))
    }
}
