package ly.anoma.hex.own

import android.graphics.Path
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.drawable.shapes.PathShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Radiance's two controls: a scalloped Cancel and a rounded square Finish. The strip, small voice bar and settings preview share them. */
internal object VoiceShapes {
    fun cancel(size: Float) = Path().apply {
        val middle = size / 2f
        for (i in 0 until 180) {
            val angle = i * 2.0 * PI / 180
            val reach = middle * (.945f + .055f * cos(12 * angle).toFloat())
            val x = middle + reach * sin(angle).toFloat()
            val y = middle - reach * cos(angle).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** [outline] is drawn on a 100 by 100 square. Pressing changes only its colour. */
    fun face(outline: Path, fill: Int, pressed: Int) = StateListDrawable().apply {
        fun tint(colour: Int) = ShapeDrawable(PathShape(outline, 100f, 100f)).apply { paint.color = colour }
        addState(intArrayOf(android.R.attr.state_pressed), tint(pressed))
        addState(intArrayOf(), tint(fill))
    }

    fun finish(size: Float) = Path().apply {
        addRoundRect(0f, 0f, size, size, size * .32f, size * .32f, Path.Direction.CW)
    }
}
