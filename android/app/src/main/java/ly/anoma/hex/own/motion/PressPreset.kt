package ly.anoma.hex.own

import ly.anoma.hex.R

/** A whole key press at once: how the pop-up moves, how long it stays and what the key itself does. Each is only a set of values
 * for the controls below it, so whoever changes one of them has their own ([of] is null then). [id] is its name in a settings
 * file. */
internal enum class PressPreset(val id: String, val title: Int, val detail: Int, val popup: Motion, val speed: Int, val strength: Int,
                                val size: Int, val stay: Int, val press: Press, val force: Int = 100, val release: Int = 240) {
    /** What a fresh install has. */
    Usual("usual", R.string.press_usual, R.string.press_usual_note, Motion.Rise, 100, 100, 100, 50, Press.Still),
    Gboard("gboard", R.string.press_gboard, R.string.press_gboard_note, Motion.Snap, 100, 100, 100, 70, Press.Still),
    Spring("soft_spring", R.string.press_spring, R.string.press_spring_note, Motion.Spring, 120, 60, 100, 60, Press.Sink, 80, 300),
    Supple("supple", R.string.press_supple, R.string.press_supple_note, Motion.Jelly, 130, 50, 105, 50, Press.Squash, 75, 340),
    Typewriter("typewriter", R.string.press_typewriter, R.string.press_typewriter_note, Motion.Stamp, 150, 55, 95, 40, Press.Sink, 140, 110),
    Float("float", R.string.press_float, R.string.press_float_note, Motion.Balloon, 110, 60, 100, 40, Press.Lift, 110, 280),
    Minimal("minimal", R.string.press_minimal, R.string.press_minimal_note, Motion.Calm, 150, 100, 100, 30, Press.Still),
    None("no_motion", R.string.press_none, R.string.press_none_note, Motion.Instant, 100, 100, 100, 0, Press.Still);

    companion object {
        /** The preset with exactly these values. A key that stands still has no use for the last two. */
        fun of(popup: Motion, speed: Int, strength: Int, size: Int, stay: Int, press: Press, force: Int, release: Int) = entries.firstOrNull {
            it.popup == popup && it.speed == speed && it.strength == strength && it.size == size && it.stay == stay &&
                it.press == press && (press == Press.Still || it.force == force && it.release == release)
        }
    }
}
