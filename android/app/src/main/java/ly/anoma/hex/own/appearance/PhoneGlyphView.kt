package ly.anoma.hex.own

import android.content.Context
import android.content.SharedPreferences
import android.widget.ImageView

/** A secondary control retains its semantic glyph across theme changes; an attached overlay can
 * change icon family without recreating a recorder or accepting a different action. */
internal open class PhoneGlyphView(context: Context, initial: Int = 0) : ImageView(context) {
    private val saved = context.getSharedPreferences(KeyLook.FILE, Context.MODE_PRIVATE)
    private var semantic = initial
    private var painted = 0
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KeyLook.PHONE_ICONS) render()
    }
    init { render() }

    fun show(drawable: Int) { semantic = drawable; render() }

    private fun render() {
        val next = PhoneIcons.resolve(semantic, saved.getBoolean(KeyLook.PHONE_ICONS, false))
        if (next != painted) { painted = next; super.setImageResource(next) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        saved.registerOnSharedPreferenceChangeListener(changed)
        render()
    }

    override fun onDetachedFromWindow() {
        saved.unregisterOnSharedPreferenceChangeListener(changed)
        super.onDetachedFromWindow()
    }
}
