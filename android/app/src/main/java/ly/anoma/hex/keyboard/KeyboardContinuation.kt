package ly.anoma.hex.keyboard

/** Presentation is not ownership. Hiding or changing an editor never changes a live microphone ticket.
 * Notification is the supported fallback if Android hasn't granted floating-window permission. */
internal object KeyboardContinuation {
    enum class Surface { None, Keyboard, Floating, Notification, Unavailable }
    fun surface(active:Boolean,originalVisible:Boolean,overlay:Boolean,notification:Boolean):Surface=when{
        !active->Surface.None
        originalVisible->Surface.Keyboard
        overlay->Surface.Floating
        notification->Surface.Notification
        else->Surface.Unavailable
    }
}
