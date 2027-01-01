package ly.anoma.hex.own

import kotlin.math.*

/** AndroidX M3 Expressive fast spatial (.6 damping, 800 stiffness) and fast effect
 * (critical damping, 3800 stiffness), independently applied to shape and opacity.
 * These are normalized step responses; the window rectangle itself never animates. */
internal object AnywhereMotion {
    private const val DAMPING = .6
    private val spatialOmega = sqrt(800.0)
    private val damped = spatialOmega * sqrt(1.0 - DAMPING * DAMPING)
    private val effectsOmega = sqrt(3800.0)
    fun spatial(seconds: Float): Float {
        val t = seconds.coerceAtLeast(0f).toDouble()
        return (1.0 - exp(-DAMPING * spatialOmega * t) * (cos(damped*t) + DAMPING*spatialOmega/damped*sin(damped*t))).toFloat()
    }
    fun effects(seconds: Float): Float {
        val t = seconds.coerceAtLeast(0f).toDouble() * effectsOmega
        return (1.0 - (1.0+t)*exp(-t)).toFloat().coerceIn(0f,1f)
    }
    fun smooth(t:Float):Float { val v=t.coerceIn(0f,1f);return v*v*(3f-2f*v) }
}
