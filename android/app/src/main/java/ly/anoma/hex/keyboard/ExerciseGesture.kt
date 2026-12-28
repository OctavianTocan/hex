package ly.anoma.hex.keyboard

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import ly.anoma.hex.typing.KeyPoint

internal class ExerciseGesture {
    private var exerciseDown: KeyPoint? = null

    fun cancel() { exerciseDown = null }

    fun tap(event: MotionEvent, x: Double, y: Double, context: Context, reject: (String) -> Unit): KeyPoint? {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { exerciseDown = KeyPoint(x,y); return null }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                exerciseDown = null
                reject(if (event.pointerCount > 1) "Two fingers landed together. Try this letter again."
                    else "Tap interrupted. Try again.")
                return null
            }
        }
        val p = exerciseDown ?: return null
        if (kotlin.math.hypot(p.x-x,p.y-y) > ViewConfiguration.get(context).scaledTouchSlop*2 ||
            event.eventTime-event.downTime >= ViewConfiguration.getLongPressTimeout()) {
            exerciseDown = null
            reject("That was a drag or hold. Tap again.")
            return null
        }
        if (event.actionMasked != MotionEvent.ACTION_UP) return null
        exerciseDown = null
        return p
    }
}
