package ly.anoma.hex.own

import ly.anoma.hex.motionBlur
import android.animation.ValueAnimator
import android.content.Context
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.OneShotPreDrawListener
import ly.anoma.hex.R
import ly.anoma.hex.useInter

/**
 * Lets the suggestions change without seeming to be swapped. A word that is still offered stays, and goes over to its new place
 * where that is another one. Only what is really new comes in one of the ways of [WordMove], and what it stood for goes at the
 * same time. A word can be read within a tenth of a second or so, whatever it still does after that, and each word minds only its own
 * change: the next letter typed doesn't start the others again. [words] stand in slots, which stand in [row].
 */
internal class WordMotion(private val row: ViewGroup, private val words: List<TextView>) {
    private val moves = Moves.of(row.context)
    private val density = row.resources.displayMetrics.density
    private var distance = 1f
    private var fade = 1f
    private var spread = .5f
    private var curve = 0
    private var direction = 1f
    private var zoom = 1f
    private var glides = 170f

    /** What one word is doing: coming since [began], and on its way since [glided]. */
    private class Doing {
        var began = 0L
        var long = 1f
        var move = WordMove.Still
        var tones = emptyList<Tone>()
        /** The word that comes. */
        var of = ""
        var glided = 0L
        var from = 0f
        /** Where it was when it was last looked at, for the words as they were then. */
        var text = ""
        var left = 0f
        var inset = 0f
        var wide = 0
        var size = 0f
    }
    private val doing = List(words.size) { Doing() }
    private class Ghost(val view: TextView) { var began = 0L; var long = 1f; var move = WordMove.Still }
    private val ghosts = ArrayList<Ghost>()
    private val spare = ArrayList<TextView>()
    private var next: OneShotPreDrawListener? = null
    private var looked = false
    private var ticking = false

    private fun leftOf(word: View): Float = (word.parent as View).left + word.left + word.translationX

    /** The words are about to be others. */
    fun before() {
        // Not drawn since the last change: what the eye has is still what was looked at then.
        if (next != null) return
        if (row.clipChildren) { row.clipChildren = false; for (word in words) (word.parent as ViewGroup).clipChildren = false }
        looked = moves.words != WordMove.Still && ValueAnimator.areAnimatorsEnabled() && row.isShown && row.width > 0
        if (!looked) { stop(); return }
        words.forEachIndexed { i, word ->
            doing[i].apply { text = word.text.toString(); left = leftOf(word); inset = word.paddingLeft.toFloat(); wide = word.width; size = word.textSize }
        }
    }

    /** They are, but not laid out yet. */
    fun after() {
        next?.removeListener(); next = null
        if (!looked) return
        val style = moves.words
        val pace = moves.wordSpeed / 100f
        distance = moves.wordDistance / 100f
        fade = moves.wordFade / 100f
        spread = moves.wordStagger / 100f
        curve = moves.wordCurve
        direction = if (moves.wordDirection == 0) 1f else -1f
        zoom = moves.wordZoom / 100f
        glides = moves.wordGlideTime / pace
        val exit = when (moves.wordDeparture) { 1 -> WordMove.Fade; 2 -> WordMove.Still; else -> style }
        val duration = (GONE[exit.ordinal] * moves.wordExit / 100f / pace).coerceIn(1f, 300f)
        val now = SystemClock.uptimeMillis()
        val old = doing.map { it.text }
        val fresh = words.map { it.text.toString() }
        /** From which place each word comes: its own, another's, or none. */
        val from = fresh.mapIndexed { i, text ->
            when { text.isEmpty() -> -1; text == old[i] -> i; moves.wordsGlide -> old.indexOf(text); else -> -1 }
        }
        val kept = IntArray(words.size)
        words.forEachIndexed { i, word ->
            val one = doing[i]
            if (from[i] == i) {
                if (one.of != fresh[i]) { one.began = 0L; one.tones = emptyList() }
                dress(word, one.tones); return@forEachIndexed
            }
            one.began = 0L; one.tones = emptyList(); one.glided = 0L; rest(word)
            if (fresh[i].isEmpty() || from[i] >= 0) return@forEachIndexed
            one.began = now; one.of = fresh[i]; one.move = style; one.long = LONG[style.ordinal] / pace
            val same = if (style == WordMove.Letters) old[i].commonPrefixWith(fresh[i]).length else 0
            kept[i] = same
            one.tones = when {
                style == WordMove.Cascade -> fresh[i].indices.map { Tone(it, it + 1, it.toFloat() / fresh[i].length) }
                same in 1 until fresh[i].length -> listOf(Tone(same, fresh[i].length, 0f))
                else -> emptyList()
            }
            for (tone in one.tones) tone.show(0f)
            // Only letters went: nothing is left to come.
            if (same == fresh[i].length) one.began = 0L
            dress(word, one.tones)
        }
        next = OneShotPreDrawListener.add(row) {
            next = null
            val drawn = SystemClock.uptimeMillis()
            words.forEachIndexed { i, word ->
                val one = doing[i]
                if (one.began == now) one.began = drawn
                val was = when { from[i] >= 0 -> doing[from[i]]; kept[i] > 0 -> one; else -> null }
                val here = (word.parent as View).left + word.left
                // The letters that stay keep their place first, a whole word its middle.
                val gap = if (was == null || fresh[i].isEmpty() || was.wide == 0) 0f
                    else if (kept[i] > 0) was.left + was.inset - here - word.paddingLeft else was.left + was.wide / 2f - here - word.width / 2f
                if (moves.wordsGlide && kotlin.math.abs(gap) > density) { one.from = gap; one.glided = drawn }
                else if (from[i] != i) one.glided = 0L
            }
            // Never stack two generations of disappearing text on a fast update.
            ghosts.toList().forEach(::drop)
            // What is nowhere any more goes from where it was.
            old.forEachIndexed { i, text ->
                if (exit != WordMove.Still && text.isNotEmpty() && text !in fresh && kept[i] == 0 && doing[i].wide > 0) {
                    // Start the replacement after most of the outgoing ink has faded. Touch stays live.
                    if (doing[i].began == drawn) doing[i].began += (duration * .75f).toLong()
                    leave(i, text, exit, drawn, duration)
                }
            }
            show()
        }
    }

    private fun leave(i: Int, text: String, move: WordMove, now: Long, long: Float) {
        while (ghosts.size >= words.size) drop(ghosts.first())
        val was = doing[i]
        val view = spare.removeLastOrNull() ?: TextView(row.context).apply {
            gravity = Gravity.CENTER; maxLines = 1; includeFontPadding = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val like = words[i]
        rest(view)
        view.typeface = like.typeface; view.fontVariationSettings = like.fontVariationSettings
        view.setTextColor(like.currentTextColor); view.setTextSize(TypedValue.COMPLEX_UNIT_PX, was.size); view.text = text
        view.setPadding(was.inset.toInt(), 0, was.inset.toInt(), 0)
        val high = like.height
        view.measure(View.MeasureSpec.makeMeasureSpec(was.wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY))
        val top = (like.parent as View).top + like.top
        view.layout(was.left.toInt(), top, was.left.toInt() + was.wide, top + high)
        row.overlay.add(view)
        ghosts += Ghost(view).also { it.began = now; it.long = long; it.move = move }
    }
    private fun drop(ghost: Ghost) { ghosts.remove(ghost); row.overlay.remove(ghost.view); spare += ghost.view }

    private val frame = Runnable { ticking = false; show() }

    private fun show() {
        val now = SystemClock.uptimeMillis()
        var more = false
        words.forEachIndexed { i, word ->
            val one = doing[i]
            if (one.glided != 0L) {
                val t = ((now - one.glided) / glides).coerceIn(0f, 1f)
                word.translationX = one.from * (1 - out(t))
                if (t < 1f) more = true else one.glided = 0L
            } else word.translationX = 0f
            if (one.began != 0L) {
                val t = ((now - one.began) / one.long).coerceIn(0f, 1f)
                if (one.tones.isEmpty()) come(word, one.move, t) else {
                    for (tone in one.tones) tone.show(((t - tone.late * spread) / ((1 - spread) * fade).coerceAtMost(1 - tone.late * spread)).coerceIn(0f, 1f))
                    word.invalidate()
                }
                if (t < 1f) more = true else { one.began = 0L; val x = word.translationX; rest(word); word.translationX = x }
            }
        }
        for (ghost in ghosts.toList()) {
            val t = ((now - ghost.began) / ghost.long).coerceIn(0f, 1f)
            if (t < 1f) { go(ghost.view, ghost.move, t); more = true } else drop(ghost)
        }
        if (more && !ticking) { ticking = true; row.postOnAnimation(frame) }
    }

    private fun come(view: TextView, move: WordMove, t: Float) {
        val left = (1 - out(t)) * distance
        // What moves is seen early, or the way it takes is over before anybody sees the word: then all of them are a fade.
        view.alpha = minOf(1f, t * SEEN[move.ordinal] / fade)
        when (move) {
            WordMove.Rise -> view.translationY = 15 * density * left
            WordMove.Drop -> view.translationY = -15 * density * left
            WordMove.Slide -> view.translationX += 30 * density * left * direction
            WordMove.Zoom -> { view.scaleX = maxOf(.1f, 1 - .5f * left * zoom); view.scaleY = view.scaleX }
            WordMove.Flip -> {
                // It turns up once the other has turned away.
                val half = ((t - .4f) / .6f).coerceIn(0f, 1f)
                view.cameraDistance = 4000 * density; view.rotationX = -80 * (1 - out(half)) * minOf(distance, 1.1f); view.alpha = if (half > 0f) minOf(1f, half * 2 / fade) else 0f
            }
            // Past its place, back below it and still: a swing of its own, as the easing would have ended it before the first.
            WordMove.Spring -> view.translationY = 14f * density * distance * kotlin.math.exp(-3f * t) * kotlin.math.cos(11f * t) * (1 - t)
            WordMove.Fan -> { view.rotation = -24 * left * direction; view.translationY = 8 * left * density }
            WordMove.Stretch -> { view.scaleX = maxOf(.1f, 1 - .6f * left * zoom); view.scaleY = 1 + .3f * left * zoom }
            // Over the top, where Slide keeps to the line.
            WordMove.Arc -> { view.translationX += 34 * density * left * direction; view.translationY = -13 * density * kotlin.math.sin(out(t) * 3.14159f) * distance }
            WordMove.Focus -> PopMotion.blur(view, 11 * left)
            else -> Unit
        }
    }
    private fun go(view: TextView, move: WordMove, t: Float) {
        val s = t * t * distance
        view.alpha = 1 - t
        when (move) {
            WordMove.Rise, WordMove.Cascade -> view.translationY = -9 * density * s
            WordMove.Drop -> view.translationY = 9 * density * s
            WordMove.Slide -> view.translationX = -14 * density * s * direction
            WordMove.Zoom -> { view.scaleX = 1 + .18f * s * zoom; view.scaleY = view.scaleX }
            WordMove.Flip -> { view.cameraDistance = 4000 * density; view.rotationX = minOf(88f, 80 * s) }
            WordMove.Spring -> view.translationY = -6f * density * s
            WordMove.Fan -> { view.rotation = 12 * s * direction; view.translationY = 5 * density * s }
            WordMove.Stretch -> view.scaleX = 1 + .23f * s * zoom
            WordMove.Arc -> { view.translationX = -16 * density * s * direction; view.translationY = 7 * density * s }
            WordMove.Focus -> PopMotion.blur(view, 6 * t * distance)
            else -> Unit
        }
    }
    private fun rest(view: View) {
        view.alpha = 1f; view.translationX = 0f; view.translationY = 0f; view.scaleX = 1f; view.scaleY = 1f; view.rotationX = 0f; view.rotation = 0f
        view.motionBlur(0f)
    }
    private fun out(t: Float) = when (curve) {
        1 -> t * t * (3 - 2 * t)
        2 -> t
        else -> 1 - (1 - t) * (1 - t) * (1 - t)
    }

    private fun dress(word: TextView, tones: List<Tone>) {
        if (tones.isEmpty()) return
        val text = SpannableString(word.text)
        for (tone in tones) if (tone.end <= text.length) text.setSpan(tone, tone.start, tone.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        word.text = text
    }

    /** Everything is where it belongs, at once. */
    fun stop() {
        next?.removeListener(); next = null
        row.removeCallbacks(frame); ticking = false
        for (ghost in ghosts.toList()) drop(ghost)
        doing.forEachIndexed { i, one ->
            for (tone in one.tones) tone.show(1f)
            one.tones = emptyList(); one.began = 0L; one.glided = 0L; rest(words[i]); words[i].invalidate()
        }
    }

    /** Some of a word's letters, which come by themselves, [late] being how far behind the first. */
    private inner class Tone(val start: Int, val end: Int, val late: Float) : CharacterStyle(), UpdateAppearance {
        private var part = 1f
        fun show(part: Float) { this.part = part }
        override fun updateDrawState(paint: TextPaint) {
            if (part >= 1f) return
            paint.alpha = (paint.alpha * part).toInt()
            if (moves.words == WordMove.Cascade) paint.baselineShift += (10 * density * distance * (1 - out(part))).toInt()
        }
    }

    private companion object {
        /** In the order of [WordMove], in milliseconds. */
        val LONG = floatArrayOf(130f, 280f, 140f, 210f, 210f, 220f, 220f, 260f, 240f, 1f, 430f, 270f, 250f, 290f)
        /** How soon it can be seen: 1.6 is after five eighths of its time, 5 after a fifth. */
        val SEEN = floatArrayOf(1.6f, 1.6f, 1.6f, 3.2f, 3.2f, 3.2f, 3f, 2f, 2.6f, 1f, 5f, 3.4f, 3.2f, 3.6f)
        val GONE = floatArrayOf(80f, 90f, 100f, 110f, 110f, 110f, 100f, 100f, 110f, 1f, 95f, 115f, 100f, 120f)
    }
}

/** When suggestions that wait for a pause may show: at once after a rest, and while one key follows another within the pause only
 * once nothing was typed for that long. What comes later for the same key, as a model's answer does, counts from the key. */
internal class Settling {
    private var key: Any? = null
    private var typed = 0L
    private var quick = false

    /** How long suggestions for [edit] still wait at [now], 0 for not at all. */
    fun after(edit: Any, pause: Long, now: Long): Long {
        if (edit != key) { quick = key != null && now - typed < pause; key = edit; typed = now }
        return if (quick) (typed + pause - now).coerceAtLeast(0L) else 0L
    }
    /** Another field, or nothing on show any more: the next key is the first. */
    fun forget() { key = null; quick = false }
}

/** The line of suggestions while somebody types, over and over, for the page where its movement is chosen. */
internal class WordShow(context: Context) : LinearLayout(context) {
    private val words = List(3) { TextView(context) }
    private val motion = WordMotion(this, words)
    private var at = 0
    private val settling = Settling()
    private var held = emptyList<String>()
    private val late = Runnable { put(held) }
    private val step = object : Runnable {
        override fun run() {
            // Typed at one pace, whatever is chosen, and held back by the rule the keyboard has ([Settling]).
            val moves = Moves.of(context)
            val line = STEPS[at]
            val wait = settling.after(at, moves.wordPause.toLong(), SystemClock.uptimeMillis())
            removeCallbacks(late)
            if (moves.wordsWait && wait > 0) { held = line; postDelayed(late, wait) } else put(line)
            at = (at + 1) % STEPS.size
            postDelayed(this, when (at) { 0 -> 1700L; STEPS.size - 1 -> 1100L; else -> TYPED })
        }
    }
    init {
        val density = resources.displayMetrics.density
        words.forEachIndexed { i, word ->
            word.useInter(if (i == 1) 700 else 450); word.gravity = Gravity.CENTER; word.maxLines = 1; word.includeFontPadding = false
            word.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            val side = (8 * density).toInt(); word.setPadding(side, 0, side, 0)
            val slot = FrameLayout(context)
            slot.addView(word, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, (30 * density).toInt(), Gravity.CENTER))
            addView(slot, LayoutParams(0, -1, 1f))
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        dress(); put(STEPS.last())
    }
    fun dress() = words.forEach { it.setTextColor(context.getColor(R.color.ink)) }
    private fun put(line: List<String>) { motion.before(); line.forEachIndexed { i, text -> words[i].text = text }; motion.after() }
    /** Only while its page is seen. A window that goes away hides first. */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        removeCallbacks(step); removeCallbacks(late)
        if (visibility == VISIBLE) { at = 0; postDelayed(step, 600) } else motion.stop()
    }
    override fun onDetachedFromWindow() { removeCallbacks(step); removeCallbacks(late); motion.stop(); super.onDetachedFromWindow() }

    private companion object {
        /** Between two letters, as somebody types them who knows where they are. */
        const val TYPED = 230L
        val STEPS = listOf(listOf("t", "the", "to"), listOf("to", "tomorrow", "today"), listOf("tom", "tomorrow", "Tom"),
            listOf("tomo", "tomorrow", "tomatoes"), listOf("morning", "at", "night"), listOf("evening", "afternoon", "at"))
    }
}
