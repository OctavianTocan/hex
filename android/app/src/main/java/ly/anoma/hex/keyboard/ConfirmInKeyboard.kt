package ly.anoma.hex.keyboard

import android.view.View
import ly.anoma.hex.R

/** Attach the confirmation to this input window. A late answer must never affect a new field. */
internal fun View.confirmInKeyboard(message: String, action: String, act: () -> Unit) {
    val host = this.windowToken ?: return
    val dialog = android.app.AlertDialog.Builder(context)
        .setMessage(message)
        .setNegativeButton(R.string.home_cancel, null)
        .setPositiveButton(action) { _, _ -> if (windowToken == host && isShown) act() }.create()
    dialog.window?.apply {
        attributes = attributes.apply { token = host; type = android.view.WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG }
        addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    }
    val listener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) { dialog.dismiss() }
    }
    addOnAttachStateChangeListener(listener)
    dialog.setOnDismissListener { removeOnAttachStateChangeListener(listener) }
    try { dialog.show() } catch (_: android.view.WindowManager.BadTokenException) {
        removeOnAttachStateChangeListener(listener)
    }
}
