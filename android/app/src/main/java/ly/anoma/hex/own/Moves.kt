package ly.anoma.hex.own

import android.content.Context
import androidx.core.content.edit
import ly.anoma.hex.R

/** What a key itself does under the finger, besides changing its colour. */
internal enum class Press(val title: Int) {
    Still(R.string.own_press_still), Sink(R.string.own_press_sink), Squash(R.string.own_press_squash), Pop(R.string.own_press_pop), Tilt(R.string.own_press_tilt)
}

/** What follows a finger that swipes over the keys. */
internal enum class Trail(val title: Int) {
    Line(R.string.own_trail_line), Comet(R.string.own_trail_comet), Neon(R.string.own_trail_neon), Rainbow(R.string.own_trail_rainbow)
}

/** How a suggestion takes the place of another. */
internal enum class WordMove(val title: Int) {
    Letters(R.string.own_word_letters), Cascade(R.string.own_word_cascade), Fade(R.string.own_word_fade), Rise(R.string.own_word_rise),
    Drop(R.string.own_word_drop), Slide(R.string.own_word_slide), Zoom(R.string.own_word_zoom), Flip(R.string.own_word_flip),
    Focus(R.string.own_word_focus), Still(R.string.own_word_still)
}

/** Everything about how the keyboard moves. Nothing here needs the keys to be made again: each is looked at when it is used. */
internal class Moves private constructor(context: Context) {
    private val saved = context.getSharedPreferences("own.moves", Context.MODE_PRIVATE)

    var popup: Motion
        get() = saved.getString("popup", null).let { name -> Motion.entries.firstOrNull { it.name == name } } ?: Motion.Rise
        set(value) = saved.edit { putString("popup", value.name) }
    var speed by percent("speed", SPEEDS)
    var strength by percent("strength", STRENGTHS)
    var size by percent("size", SIZES)
    /** How long a pop-up stays after its key lifts, in milliseconds. */
    var stay: Int
        get() = saved.getInt("stay", STAY).coerceIn(STAYS)
        set(value) = saved.edit { putInt("stay", value.coerceIn(STAYS)) }
    var press: Press
        get() = Press.entries[saved.getInt("press", 0).coerceIn(Press.entries.indices)]
        set(value) = saved.edit { putInt("press", value.ordinal) }
    var trail: Trail
        get() = Trail.entries[saved.getInt("trail", 0).coerceIn(Trail.entries.indices)]
        set(value) = saved.edit { putInt("trail", value.ordinal) }

    var words: WordMove
        get() = saved.getString("words", null).let { name -> WordMove.entries.firstOrNull { it.name == name } } ?: WordMove.Letters
        set(value) = saved.edit { putString("words", value.name) }
    var wordSpeed by percent("wordSpeed", SPEEDS)
    /** A suggestion that stays goes over to its new place. */
    var wordsGlide by switch("wordsGlide", true)
    /** While somebody types fast the suggestions wait for a short pause. */
    var wordsWait by switch("wordsWait", false)
    /** What is to be seen while somebody speaks, whether it has the theme's colour, and how strongly it answers the voice. */
    var scene: Scene
        get() = saved.getString("scene", null).let { name -> Scene.entries.firstOrNull { it.name == name } } ?: Scene.Dots
        set(value) = saved.edit { putString("scene", value.name) }
    var sceneAccent by switch("sceneAccent", false)
    var sceneGain by percent("sceneGain", GAINS)
    /** What is said shows while it is said. */
    var liveWords by switch("liveWords", true)

    /** The pop-ups as they come. */
    fun usual() = saved.edit { for (one in listOf("popup", "speed", "strength", "size", "stay")) remove(one) }
    val isUsual get() = popup == Motion.Rise && speed == 100 && strength == 100 && size == 100 && stay == STAY

    private fun percent(name: String, range: IntRange) = object : kotlin.properties.ReadWriteProperty<Moves, Int> {
        override fun getValue(thisRef: Moves, property: kotlin.reflect.KProperty<*>) = saved.getInt(name, 100).coerceIn(range)
        override fun setValue(thisRef: Moves, property: kotlin.reflect.KProperty<*>, value: Int) = saved.edit { putInt(name, value.coerceIn(range)) }
    }
    private fun switch(name: String, usual: Boolean) = object : kotlin.properties.ReadWriteProperty<Moves, Boolean> {
        override fun getValue(thisRef: Moves, property: kotlin.reflect.KProperty<*>) = saved.getBoolean(name, usual)
        override fun setValue(thisRef: Moves, property: kotlin.reflect.KProperty<*>, value: Boolean) = saved.edit { putBoolean(name, value) }
    }

    companion object {
        val SPEEDS = 40..200
        val STRENGTHS = 25..200
        val SIZES = 80..140
        val STAYS = 0..400
        val GAINS = 50..200
        private const val STAY = 50
        @Volatile private var one: Moves? = null
        fun of(context: Context): Moves = one ?: Moves(context.applicationContext ?: context).also { one = it }
    }
}
