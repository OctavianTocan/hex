package ly.anoma.hex.own

import android.content.Context
import androidx.core.content.edit
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.FloatingAnchor
import ly.anoma.hex.keyboard.FloatingPosition
import ly.anoma.hex.keyboard.FloatingLook
import ly.anoma.hex.keyboard.IdleBubbleLook

/** What a key itself does under the finger, besides changing its colour. */
internal enum class Press(val title: Int) {
    Still(R.string.own_press_still), Sink(R.string.own_press_sink), Squash(R.string.own_press_squash), Pop(R.string.own_press_pop), Tilt(R.string.own_press_tilt), Lift(R.string.own_press_lift), Pinch(R.string.own_press_pinch)
}

/** What follows a finger that swipes over the keys. */
internal enum class Trail(val title: Int) {
    Line(R.string.own_trail_line), Comet(R.string.own_trail_comet), Neon(R.string.own_trail_neon), Rainbow(R.string.own_trail_rainbow)
}

/** How a suggestion takes the place of another. */
internal enum class WordMove(val title: Int) {
    Letters(R.string.own_word_letters), Cascade(R.string.own_word_cascade), Fade(R.string.own_word_fade), Rise(R.string.own_word_rise),
    Drop(R.string.own_word_drop), Slide(R.string.own_word_slide), Zoom(R.string.own_word_zoom), Flip(R.string.own_word_flip),
    Focus(R.string.own_word_focus), Still(R.string.own_word_still),
    Spring(R.string.own_word_spring), Fan(R.string.own_word_fan), Stretch(R.string.own_word_stretch), Arc(R.string.own_word_arc)
}

internal enum class FloatingStartGesture(val title:Int,val note:Int){
    Move(R.string.floating_gesture_move,R.string.floating_gesture_move_note),
    TapHold(R.string.floating_gesture_tap_hold,R.string.floating_gesture_tap_hold_note),
    SlideCancel(R.string.floating_gesture_slide_cancel,R.string.floating_gesture_slide_cancel_note);
}

internal enum class FloatingRailShape(val title: Int) {
    Capsule(R.string.floating_rail_capsule), Soft(R.string.floating_rail_soft), Rounded(R.string.floating_rail_rounded)
}

internal enum class CompactWordsFont(val title:Int) { Keyboard(R.string.compact_words_font_keyboard), Inter(R.string.compact_words_font_inter), System(R.string.compact_words_font_system) }
internal enum class CompactWordsWeight(val title:Int,val weight:Int) { Follow(R.string.compact_words_weight_follow,500), Normal(R.string.compact_words_weight_normal,400), Medium(R.string.compact_words_weight_medium,500), Semibold(R.string.compact_words_weight_semibold,600), Bold(R.string.compact_words_weight_bold,700) }
internal enum class CompactWordsColor(val title:Int) { Ink(R.string.compact_words_color_ink), Accent(R.string.compact_words_color_accent), Quiet(R.string.compact_words_color_quiet) }
internal enum class CompactWordsAlign(val title:Int) { Start(R.string.compact_words_align_start), Center(R.string.compact_words_align_center), End(R.string.compact_words_align_end) }
internal enum class CompactWordsMotion(val title:Int) { Still(R.string.compact_words_motion_still), Fade(R.string.compact_words_motion_fade), Rise(R.string.compact_words_motion_rise) }
internal data class CompactWordsLook(val size:Int=100,val font:CompactWordsFont=CompactWordsFont.Keyboard,val weight:CompactWordsWeight=CompactWordsWeight.Follow,
    val color:CompactWordsColor=CompactWordsColor.Ink,val opacity:Int=100,val align:CompactWordsAlign=CompactWordsAlign.Start,val motion:CompactWordsMotion=CompactWordsMotion.Still)
internal enum class FloatingControlShape(val title:Int) { Matched(R.string.floating_controls_matched), Soft(R.string.floating_controls_soft), Expressive(R.string.floating_controls_expressive) }

/** Everything about how the keyboard moves. Nothing here needs the keys to be made again: each is looked at when it is used. */
internal class Moves private constructor(context: Context) {
    private val saved = context.getSharedPreferences("own.moves", Context.MODE_PRIVATE)
    private val floatingLayout = context.getSharedPreferences("floating_voice_geometry", Context.MODE_PRIVATE)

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
    var pressStrength by percent("pressStrength", 25..150)
    var pressRelease by percent("pressRelease", 60..400, 240)
    var press: Press
        get() = Press.entries[saved.getInt("press", 0).coerceIn(Press.entries.indices)]
        set(value) = saved.edit { putInt("press", value.ordinal) }
    var trailWidth by percent("trailWidth", 30..200)
    var trailLength by percent("trailLength", 100..800, 450)
    var trailFade by percent("trailFade", 50..500, 200)
    var trail: Trail
        get() = Trail.entries[saved.getInt("trail", 0).coerceIn(Trail.entries.indices)]
        set(value) = saved.edit { putInt("trail", value.ordinal) }

    var words: WordMove
        get() = saved.getString("words", null).let { name -> WordMove.entries.firstOrNull { it.name == name } } ?: WordMove.Letters
        set(value) = saved.edit { putString("words", value.name) }
    var wordSpeed by percent("wordSpeed", SPEEDS)
    var wordDistance by percent("wordDistance", 0..150)
    var wordDirection by percent("wordDirection", 0..1, 0)
    var wordZoom by percent("wordZoom", 20..150)
    var wordFade by percent("wordFade", 10..160)
    var wordExit by percent("wordExit", 25..200)
    var wordGlideTime by percent("wordGlideTime", 50..400, 170)
    var wordStagger by percent("wordStagger", 0..85, 50)
    /** How long nobody may have typed before the waiting suggestions show ([wordsWait]). */
    var wordPause by percent("wordPause", PAUSES, PAUSE)
    var wordDeparture by percent("wordDeparture", 0..2, 0)
    var wordCurve by percent("wordCurve", 0..2, 0)
    /** A suggestion that stays goes over to its new place. */
    var wordsGlide by switch("wordsGlide", true)
    /** While one key follows another faster than [wordPause] the suggestions stand still, and settle once the typing stops. */
    var wordsWait by switch("wordsWait", false)
    /** What is to be seen while somebody speaks, whether it has the theme's colour, and how strongly it answers the voice. */
    var scene: Scene
        get() = saved.getString("scene", null).let { name -> Scene.entries.firstOrNull { it.name == name } } ?: Scene.Dots
        set(value) = saved.edit { putString("scene", value.name) }
    var sceneAccent by switch("sceneAccent", false)
    var sceneSpeed by percent("sceneSpeed", SPEEDS)
    var sceneDecay by percent("sceneDecay", 35..200)
    var sceneScale by percent("sceneScale", 50..135)
    var sceneMirror by switch("sceneMirror", false)
    var sceneGain by percent("sceneGain", GAINS)
    /** What is said shows while it is said. */
    var fullKeys by switch("fullKeys", false)
    var slimVoice by switch("slimVoice", false)
    var floatingVoice by switch("floatingVoice", false)
    var floatingStartGesture:FloatingStartGesture
        get()=FloatingStartGesture.entries.firstOrNull{it.name==saved.getString("floatingStartGesture",null)}?:FloatingStartGesture.Move
        set(value){saved.edit{putString("floatingStartGesture",value.name)}}
    var floatingTinyIdle by switch("floatingTinyIdle",false)
    var floatingIdleSize by percent("floatingIdleSize",IdleBubbleLook.SIZE,IdleBubbleLook.DEFAULT_SIZE)
    var floatingIdleSeconds by percent("floatingIdleSeconds",IdleBubbleLook.SECONDS,IdleBubbleLook.DEFAULT_SECONDS)
    val floatingIdleLook get()=IdleBubbleLook(floatingTinyIdle,floatingIdleSize,floatingIdleSeconds)
    var floatingSize by percent("floatingSize", FloatingLook.SIZE, FloatingLook.DEFAULT_SIZE)
    var floatingWidth by percent("floatingWidth", FloatingLook.WIDTH, FloatingLook.DEFAULT_WIDTH)
    var floatingOpacity by percent("floatingOpacity", FloatingLook.OPACITY, FloatingLook.DEFAULT_OPACITY)
    var floatingRailHeight by percent("floatingRailHeight", FloatingLook.RAIL_HEIGHT, FloatingLook.DEFAULT_RAIL_HEIGHT)
    var floatingRailText by percent("floatingRailText", FloatingLook.TEXT_SIZE, 100)
    var floatingRailShape: FloatingRailShape
        get() = saved.getString("floatingRailShape", null).let { name -> FloatingRailShape.entries.firstOrNull { it.name == name } } ?: FloatingRailShape.Capsule
        set(value) = saved.edit { putString("floatingRailShape", value.name) }
    var floatingRailTransition by switch("floatingRailTransition", true)
    var floatingControlShape:FloatingControlShape
        get()=saved.getString("floatingControlShape",null).let{n->FloatingControlShape.entries.firstOrNull{it.name==n}}?:FloatingControlShape.Matched
        set(value)=saved.edit{putString("floatingControlShape",value.name)}
    // Shared actual compact/floaty words. The floating-only rail text slider is
    // an extra scale, so existing saved adjustments are not discarded.
    var compactTextSize by percent("compactTextSize",85..140)
    var compactTextOpacity by percent("compactTextOpacity",70..100)
    var compactTextFont:CompactWordsFont
        get()=saved.getString("compactTextFont",null).let{n->CompactWordsFont.entries.firstOrNull{it.name==n}}?:CompactWordsFont.Keyboard
        set(value)=saved.edit{putString("compactTextFont",value.name)}
    var compactTextWeight:CompactWordsWeight
        get()=saved.getString("compactTextWeight",null).let{n->CompactWordsWeight.entries.firstOrNull{it.name==n}}?:CompactWordsWeight.Follow
        set(value)=saved.edit{putString("compactTextWeight",value.name)}
    var compactTextColor:CompactWordsColor
        get()=saved.getString("compactTextColor",null).let{n->CompactWordsColor.entries.firstOrNull{it.name==n}}?:CompactWordsColor.Ink
        set(value)=saved.edit{putString("compactTextColor",value.name)}
    var compactTextAlign:CompactWordsAlign
        get()=saved.getString("compactTextAlign",null).let{n->CompactWordsAlign.entries.firstOrNull{it.name==n}}?:CompactWordsAlign.Start
        set(value)=saved.edit{putString("compactTextAlign",value.name)}
    var compactTextMotion:CompactWordsMotion
        get()=saved.getString("compactTextMotion",null).let{n->CompactWordsMotion.entries.firstOrNull{it.name==n}}?:CompactWordsMotion.Still
        set(value)=saved.edit{putString("compactTextMotion",value.name)}
    val compactWords get()=CompactWordsLook(compactTextSize,compactTextFont,compactTextWeight,compactTextColor,compactTextOpacity,compactTextAlign,compactTextMotion)
    var floatingPosition: FloatingPosition
        get() = FloatingPosition(FloatingAnchor(floatingLayout.getInt("x", 1000).coerceIn(0, 1000), floatingLayout.getInt("y", 1000).coerceIn(0, 1000)),
            floatingLayout.getBoolean("screenAnchor", false))
        set(value) = floatingLayout.edit {
            putInt("x", value.anchor.x.coerceIn(0, 1000)); putInt("y", value.anchor.y.coerceIn(0, 1000))
            putBoolean("screenAnchor", value.fullScreen)
        }
    var topJoin: TopJoin
        get() = TopJoin.entries[saved.getInt("topJoin", 0).coerceIn(TopJoin.entries.indices)]
        set(value) = saved.edit { putInt("topJoin", value.ordinal) }
    var expandedVoice by switch("expandedVoice", false)
    var liveWords by switch("liveWords", true)

    var livePosition by percent("livePosition", 0..2, 0)
    var liveStyle by percent("liveStyle", 0..5, 0)
    var liveSpeed by percent("liveSpeed", SPEEDS)
    var liveSize by percent("liveSize", 70..145)
    var liveTint by percent("liveTint", 0..100)
    var liveFade by percent("liveFade", 0..200)
    var liveStep by percent("liveStep", 0..100, 45)
    var liveStay by percent("liveStay", 0..2000, 0)
    var liveGlow by switch("liveGlow", true)
    var liveCompose: Boolean
        get() = saved.getBoolean("liveComposeConsent",false) && saved.getBoolean("liveCompose",false)
        set(value) = saved.edit { putBoolean("liveCompose",value); putBoolean("liveComposeConsent",value) }
    var phraseCompose by switch("phraseCompose", true)
    var liveCursor: Boolean
        get() = saved.getBoolean("liveCursorConsent",false) && saved.getBoolean("liveCursor",false)
        set(value) = saved.edit { putBoolean("liveCursor",value); putBoolean("liveCursorConsent",value) }
    var phrases: Boolean
        get() = saved.getBoolean("phrases", true) && saved.getBoolean("phraseCursor", true)
        set(value) = saved.edit { putBoolean("phrases", value); remove("phraseCursor") }
    var idlePredictions by switch("idlePredictions", true)
    var sentenceStarts by switch("sentenceStarts", true)
    var spaceHint by switch("spaceHint", true)
    var acceptSpace by switch("acceptSpace", true)
    var phraseModel by percent("phraseModel", 0..Sentence.CLASSIC, 0)
    var phraseLength by percent("phraseLength", 2..5, 3)
    var phraseThreshold by percent("phraseThreshold", 0..2, 1)
    var phrasePause by percent("phrasePause", 20..600, 50)
    var cursorOpacity by percent("cursorOpacity", 35..85, 60)
    var liveOpacity by percent("liveOpacity", 35..85, 60)

    /** All of [preset]'s values, and nothing else. */
    fun put(preset: PressPreset) = saved.edit {
        putString("popup", preset.popup.name); putInt("speed", preset.speed); putInt("strength", preset.strength)
        putInt("size", preset.size); putInt("stay", preset.stay)
        putInt("press", preset.press.ordinal); putInt("pressStrength", preset.force); putInt("pressRelease", preset.release)
    }

    private fun percent(name: String, range: IntRange, initial: Int = 100) = object : kotlin.properties.ReadWriteProperty<Moves, Int> {
        override fun getValue(thisRef: Moves, property: kotlin.reflect.KProperty<*>) = saved.getInt(name, initial).coerceIn(range)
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
        /** Ordinary typing is a key every 150 to 250 ms, so a shorter pause than that never waits for anything. */
        val PAUSES = 50..800
        const val PAUSE = 300
        private const val STAY = 50
        @Volatile private var one: Moves? = null
        fun of(context: Context): Moves = one ?: Moves(context.applicationContext ?: context).also { one = it }
    }
}
