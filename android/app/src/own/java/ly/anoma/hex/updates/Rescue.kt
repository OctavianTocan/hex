package ly.anoma.hex.updates

import ly.anoma.hex.own.hexColor

import android.app.Activity
import android.app.AppComponentFactory
import android.app.Application
import android.app.Service
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.updates.Updates.Phase

/** Counts the starts of the app that never reached a first picture, separately for every version. */
internal object Starts {
    private fun kept(c: Context) = c.getSharedPreferences("own-starts", Context.MODE_PRIVATE)
    private fun key(c: Context) = Updates.installed(c).toString()
    fun broken(c: Context) = kept(c).getInt(key(c), 0) >= 2
    /** Written at once: the app may die right after. */
    fun begin(c: Context) { val n = kept(c).getInt(key(c), 0); kept(c).edit().clear().putInt(key(c), n + 1).commit() }
    fun worked(c: Context) = kept(c).edit().clear().apply()
}

/** Shows [Rescue] in place of the app when this version died at its last two starts. */
class Parts : AppComponentFactory() {
    private var app: Application? = null
    override fun instantiateApplication(loader: ClassLoader, name: String) = super.instantiateApplication(loader, name).also { app = it }
    override fun instantiateActivity(loader: ClassLoader, name: String, intent: Intent?): Activity {
        val c = app
        if (c != null && name == MainActivity::class.java.name) { if (Starts.broken(c)) return Rescue() else Starts.begin(c) }
        return super.instantiateActivity(loader, name, intent)
    }

    /** The keyboard lives in the app's process and would take [Rescue] and the nightly update down with it. After three
     * starts it didn't outlive by a few seconds, one without keys stands in for the rest of this process. */
    override fun instantiateService(loader: ClassLoader, name: String, intent: Intent?): Service {
        val c = app
        if (c == null || name != HexKeyboard::class.java.name) return super.instantiateService(loader, name, intent)
        val kept = c.getSharedPreferences("own-keyboard-starts", Context.MODE_PRIVATE)
        val key = Updates.installed(c).toString()
        val died = kept.getInt(key, 0)
        Handler(Looper.getMainLooper()).postDelayed({ kept.edit().clear().apply() }, LIVES_MS)
        if (died >= 3) return InputMethodService()
        kept.edit().clear().putInt(key, died + 1).commit()
        return super.instantiateService(loader, name, intent)
    }
    private companion object { const val LIVES_MS = 5_000L }
}

/** The way to a newer version when this one doesn't open anymore. It needs nothing but Android and the updater. */
class Rescue : Activity() {
    private lateinit var says: TextView
    private lateinit var update: Button

    override fun onCreate(state: Bundle?) {
        super.onCreate(null)
        val gap = (24 * resources.displayMetrics.density).toInt()
        says = TextView(this).apply { textSize = 16f; setTextColor(hexColor(R.color.quiet)); setPadding(0, gap / 2, 0, gap) }
        update = Button(this).apply { setOnClickListener { if (Updates.offer.value == null) Updates.look(context) else Updates.install(context) } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(gap, gap, gap, gap)
            addView(TextView(context).apply { textSize = 30f; setTextColor(hexColor(R.color.ink)); setText(R.string.own_broken_title) })
            addView(says)
            addView(update, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            addView(Button(context).apply {
                setText(R.string.own_broken_open)
                setOnClickListener {
                    Starts.worked(context)
                    startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
            }, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        })
    }

    override fun onResume() { super.onResume(); Updates.appOpened(this); show() }
    override fun onPause() { super.onPause(); update.removeCallbacks(again) }

    private val again = Runnable { show() }
    private fun show() {
        if (isDestroyed) return
        val new = Updates.offer.value != null
        val phase = Updates.phase.value
        says.text = when (phase) {
            Phase.Asking -> getString(R.string.own_update_allow)
            Phase.Offline -> getString(R.string.own_update_offline)
            Phase.Failed -> if (Updates.full) Updates.why.value else getString(R.string.own_update_failed) + "\n" + Updates.why.value
            Phase.Installing -> getString(R.string.own_update_closes)
            else -> getString(when {
                new -> R.string.own_update_title
                Updates.check.value == Updates.Check.Running -> R.string.own_update_checking
                Updates.check.value == Updates.Check.Unknown -> R.string.own_update_unknown
                Updates.check.value == Updates.Check.Current -> R.string.own_update_current
                else -> R.string.own_broken_note
            })
        }
        update.isEnabled = phase != Phase.Loading
        update.text = if (phase == Phase.Loading) getString(R.string.own_update_loading, Updates.percent.value)
            else getString(if (new) R.string.own_update_do else R.string.own_update_check)
        update.removeCallbacks(again)
        update.postDelayed(again, 500)
    }
}
