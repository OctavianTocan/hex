package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.exp
import kotlin.math.sin

/**
 * What is said, in the keys' place while it is said. New words rise out of the theme's colour into the ink's; one that was heard
 * wrong turns into the right one where it stands, and the others make room for it. At the end the finished text takes over the
 * same way, stays long enough to be seen, and the keys come back. [keys] fade under it, and a separate button brings them back.
 */
internal class LiveWords(context: Context, private val keys: View, private val minimize: () -> Unit = {}) : FrameLayout(context) {
    private class Word(var text: String, val glued: Boolean, val born: Long) {
        var x = 0f; var y = 0f
        var toX = 0f; var toY = 0f
        var placed = false
        /** When it became another word, and what it was. */
        var turned = 0L
        var was = ""
        var gone = 0L
    }
    private val density = resources.displayMetrics.density
    private val paint = Paint(TextView(context).apply { useInter(500) }.paint).apply { isAntiAlias = true; textSize = 21 * density }
    private val ink = context.getColor(R.color.ink)
    private val moves = Moves.of(context)
    private val signal = Heard()
    private val stage = Stage(density)
    private var expanded = false
    private var scene = Scene.Dots
    private var gain = 1f
    private val band = (48 * density).toInt()
    private val textHeight get() = if (expanded && !settled && thinking == 0L)
        (height-band).coerceAtLeast(0) * (if (moves.liveWords) .60f else 0f) else height.toFloat()
    private var minimized = false
    private var pending: String? = null
    private var follow = true
    private var finger = 0f
    private var limit = 0f
    private val keyboard = android.widget.ImageButton(context).apply {
        setImageResource(R.drawable.ic_keyboard)
        imageTintList = android.content.res.ColorStateList.valueOf(ink)
        contentDescription = context.getString(R.string.voice_show_keys)
        background = android.graphics.drawable.StateListDrawable().apply {
            val pressed = android.graphics.drawable.InsetDrawable(android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(context.getColor(R.color.pressed))
            }, (6 * density).toInt())
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(android.R.attr.state_focused), pressed)
        }
        setPadding(0,0,0,0)
        scaleType = android.widget.ImageView.ScaleType.CENTER
        setOnClickListener {
            if (!expanded || thinking != 0L || settled || refused) return@setOnClickListener
            minimized = true
            visibilityOfPanel(false)
            minimize()
        }
    }
    private val latest = panelAction(context, R.string.voice_latest).apply {
        setOnClickListener { follow = true; toScroll = limit; visibility = GONE; this@LiveWords.invalidate() }
    }
    private fun visibilityOfPanel(show: Boolean) {
        keys.animate().cancel()
        keys.alpha = if (show) 0f else 1f
        keys.importantForAccessibility = if (show) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else IMPORTANT_FOR_ACCESSIBILITY_AUTO
        visibility = if (show) VISIBLE else INVISIBLE
    }
    fun restore() {
        if (!expanded || !minimized || settled || refused || thinking != 0L) return
        minimized = false
        visibilityOfPanel(true)
        pending?.let { become(it) }; pending = null
        scroll = toScroll
        keyboard.requestFocus()
        keyboard.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)
        invalidate()
    }
    fun suppressWords() { forget(); contentDescription = null; if (!expanded) clear() else invalidate() }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!expanded || settled) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> finger = event.y
            MotionEvent.ACTION_MOVE -> {
                toScroll = (toScroll + finger - event.y).coerceIn(0f,limit)
                finger = event.y
                follow = toScroll >= limit
                latest.visibility = if (follow || thinking != 0L) GONE else VISIBLE
                invalidate()
            }
        }
        return true
    }
    private var style = 0
    private var pace = 1f
    private var fade = 1f
    private var glowOn = true
    private var accent = context.getColor(R.color.accent)
    private val still get() = style == 5 || !ValueAnimator.areAnimatorsEnabled()
    private val words = ArrayList<Word>()
    private val leaving = ArrayList<Word>()
    private var line = 31 * density
    private val side = 18 * density
    private var space = paint.measureText(" ")
    private var scroll = 0f
    private var toScroll = 0f
    private var last = 0L
    private var thinking = 0L
    /** The final preview still covers the keys. A tap dismisses it without typing. */
    private var settled = false
    /** A dismissed Standard preview stays dismissed until the next take. */
    private var refused = false
    private val leave = Runnable { hide() }

    init {
        visibility = GONE
        isClickable = true
        setTag(R.id.own_felt, true)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
        addView(keyboard, LayoutParams(band,band,Gravity.BOTTOM or Gravity.START))
        addView(latest, LayoutParams(-2,band,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        keyboard.visibility = GONE
        latest.visibility = GONE
        setOnClickListener { if (!expanded || settled) { refused = true; hide() } }
    }

    /** A dictation starts. */
    fun begin(full: Boolean = false) {
        removeCallbacks(leave)
        refused = false; settled = false; thinking = 0L
        style = moves.liveStyle
        pace = moves.liveSpeed / 100f
        fade = moves.liveFade / 100f
        glowOn = moves.liveGlow
        accent = ColorUtils.blendARGB(ink, context.getColor(R.color.accent), moves.liveTint / 100f)
        paint.textSize = 21 * density * moves.liveSize / 100f
        line = paint.textSize * 31 / 21
        space = paint.measureText(" ")
        if (visibility == VISIBLE) { animate().cancel(); showKeys(1f) }
        visibility = GONE; forget()
        expanded = full && moves.expandedVoice && !moves.slimVoice
        minimized = false
        keyboard.visibility = if (expanded) VISIBLE else GONE
        latest.visibility = GONE
        keys.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (expanded) {
            signal.clear()
            scene = moves.scene
            gain = moves.sceneGain / 100f
            signal.speed = moves.sceneSpeed / 100f
            signal.decay = moves.sceneDecay / 100f
            signal.scale = moves.sceneScale / 100f
            signal.mirror = moves.sceneMirror
            stage.ink = ink
            stage.accent = if (moves.sceneAccent) context.getColor(R.color.accent) else ink
            contentDescription = context.getString(R.string.keyboard_recording)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            visibility = VISIBLE; alpha = 1f; last = 0L
            visibilityOfPanel(true)
            invalidate()
        } else {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            contentDescription = null
        }
    }
    fun level(rms: Float) {
        if (expanded && visibility == VISIBLE && !settled && thinking == 0L) {
            signal.push(Heard.loudness(rms) * gain, SystemClock.uptimeMillis())
            invalidate()
        }
    }
    /** What was understood so far. */
    fun heard(text: String) {
        if (refused || settled || text.isBlank()) return
        if (minimized) {
            pending = text
            words.clear()
            leaving.clear()
            contentDescription = null
            return
        }
        if (visibility != VISIBLE) {
            visibility = VISIBLE; alpha = 1f; last = 0L
            showKeys(0f)
        }
        become(text)
    }
    /** The recording ended, and the finished text is being written. */
    fun think() {
        if ((visibility != VISIBLE && !minimized) || thinking != 0L || settled) return
        thinking = SystemClock.uptimeMillis()
        if (expanded) {
            signal.clear()
            keyboard.visibility = GONE
            latest.visibility = GONE
            if (words.isEmpty()) contentDescription = null
            lay()
            scroll = toScroll
        }
        invalidate()
    }
    /** The finished text, which is in the field already. */
    fun settle(text: String) {
        if (minimized) { clear(); return }
        if (visibility != VISIBLE) return
        keyboard.visibility = GONE
        latest.visibility = GONE
        if (moves.liveStay == 0 || !moves.liveWords || !expanded && moves.liveCursor && words.isEmpty()) { clear(); return }
        thinking = 0L; settled = true
        follow = true
        become(text)
        removeCallbacks(leave); postDelayed(leave, moves.liveStay.toLong())
    }
    /** Dictation rests. Unless the finished text is still to be seen, the keys come back. */
    fun rest() { if (!settled) clear() }

    /** Field changes cannot fade a previous draft over the next editor. */
    fun clear() {
        removeCallbacks(leave)
        animate().cancel()
        keys.animate().cancel()
        keys.alpha = 1f
        minimized = false
        keys.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        contentDescription = null
        visibility = GONE
        alpha = 1f
        refused = true
        forget()
    }

    private fun hide() {
        removeCallbacks(leave)
        if (visibility != VISIBLE) return
        settled = true
        keys.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        showKeys(1f)
        if (still || fade == 0f) { visibility = GONE; forget(); return }
        animate().alpha(0f).setDuration((140 * fade / pace).toLong()).withEndAction { visibility = GONE; alpha = 1f; forget() }.start()
    }
    private fun showKeys(alpha: Float) {
        keys.animate().cancel()
        if (!still && fade > 0) keys.animate().alpha(alpha).setDuration(((if (alpha == 0f) 120 else 180) * fade / pace).toLong()).start() else keys.alpha = alpha
    }
    private fun forget() { pending = null; follow = true; limit = 0f; latest.visibility = GONE; words.clear(); leaving.clear(); scroll = 0f; toScroll = 0f }

    private fun split(text: String): List<Pair<String, Boolean>> = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.flatMap { word ->
        // Chinese has no spaces to part it at.
        if (word.any { it.code in 0x2E80..0x9FFF }) word.mapIndexed { i, c -> c.toString() to (i > 0) } else listOf(word to false)
    }.takeLast(MOST)
    private fun plain(word: String) = word.lowercase().trim { !it.isLetterOrDigit() }

    /** The words turn into those of [text]: what is in both stays, as much of it as possible in the same order. */
    private fun become(text: String) {
        if (expanded) contentDescription = text.takeLast(960)
        val now = SystemClock.uptimeMillis()
        val next = split(text)
        val old = words.toList()
        var same = 0
        while (same < old.size && same < next.size && plain(old[same].text) == plain(next[same].first)) same++
        val a = old.drop(same); val b = next.drop(same)
        val best = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed())
            best[i][j] = if (plain(a[i].text) == plain(b[j].first)) best[i + 1][j + 1] + 1 else maxOf(best[i + 1][j], best[i][j + 1])
        words.clear()
        for (i in 0 until same) words += old[i].also { it.text = next[i].first }
        var i = 0; var j = 0; var fresh = 0
        val step = if (settled || still || pending != null) 0L else (moves.liveStep / pace).toLong()
        while (i < a.size || j < b.size) {
            if (i < a.size && j < b.size && plain(a[i].text) == plain(b[j].first)) { words += a[i].also { it.text = b[j].first }; i++; j++; continue }
            // The stretch until the next word that stays: as many as can turn into each other do.
            var toA = i; var toB = j
            while (toA < a.size || toB < b.size) {
                if (toA < a.size && toB < b.size && plain(a[toA].text) == plain(b[toB].first)) break
                if (toB >= b.size || toA < a.size && best[toA + 1][toB] >= best[toA][toB + 1]) toA++ else toB++
            }
            while (i < toA && j < toB) {
                words += a[i].also { it.was = it.text; it.text = b[j].first; it.turned = now }
                i++; j++
            }
            while (i < toA) { leaving += a[i].also { it.gone = now }; i++ }
            while (j < toB) { words += Word(b[j].first, b[j].second, if (pending != null) now-10000L else now + minOf(420L, fresh++ * step)); j++ }
        }
        lay()
        invalidate()
    }

    private fun lay() {
        if (width == 0) return
        var x = side; var y = line
        for ((i, word) in words.withIndex()) {
            val wide = paint.measureText(word.text)
            if (i > 0 && !word.glued) x += space
            if (x + wide > width - side && x > side) { x = side; y += line }
            word.toX = x; word.toY = y; x += wide
            if (!word.placed) { word.placed = true; word.x = word.toX; word.y = word.toY }
        }
        val position = if (expanded) 1 else moves.livePosition
        val dy = (textHeight - y - line * .35f).coerceAtLeast(0f) * position / 2f
        for (row in words.groupBy { it.toY }.values) {
            val text = row.joinToString(" ") { it.text }
            val bidi = java.text.Bidi(text, java.text.Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
            val visual = row.toTypedArray()
            if (!bidi.isLeftToRight) {
                var offset = 0
                val levels = ByteArray(row.size) { i ->
                    bidi.getLevelAt(offset).toByte().also { offset += row[i].text.length + 1 }
                }
                java.text.Bidi.reorderVisually(levels, 0, visual, 0, visual.size)
            }
            val slack = (width - side - row.last().toX - paint.measureText(row.last().text)).coerceAtLeast(0f)
            var cursor = side + when { position != 0 -> slack / 2; bidi.baseIsLeftToRight() -> 0f; else -> slack }
            for ((i, word) in visual.withIndex()) {
                if (i > 0 && !word.glued) cursor += space
                word.toX = cursor; word.toY += dy
                cursor += paint.measureText(word.text)
            }
        }
        limit = maxOf(0f, y + line * .6f - textHeight)
        toScroll = if (follow) limit else minOf(toScroll,limit)
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { lay() }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val still = this.still
        val passed = if (last == 0L || still) 1f else ((now - last) / 1000f).coerceIn(0f, .1f)
        last = now
        val near = if (still) 1f else 1 - exp(-passed * 16 * pace)
        scroll += (toScroll - scroll) * near
        var animating = kotlin.math.abs(toScroll - scroll) > .5f || !expanded && glowOn && thinking != 0L
        if (expanded && !settled && thinking == 0L) {
            signal.step(now)
            val button = band.toFloat()
            val waveHeight = height - textHeight - button
            stage.wide = width - 2 * side
            stage.high = waveHeight
            canvas.save()
            canvas.translate(side, textHeight)
            canvas.clipRect(0f, 0f, stage.wide, stage.high)
            scene.render(canvas, stage, signal)
            canvas.restore()
            if (moves.liveWords && words.isEmpty()) {
                val status = context.getString(R.string.own_voice_heard)
                write(canvas, status, (width - paint.measureText(status)) / 2, textHeight / 2 + line / 3, ink, .72f)
            }
            if (!settled && isShown && ValueAnimator.areAnimatorsEnabled()) postInvalidateOnAnimation()
        }
        canvas.save()
        if (expanded) canvas.clipRect(0f, 0f, width.toFloat(), textHeight)
        canvas.translate(0f, -scroll)
        for ((i, word) in words.withIndex()) {
            word.x += (word.toX - word.x) * near; word.y += (word.toY - word.y) * near
            if (kotlin.math.abs(word.toX - word.x) + kotlin.math.abs(word.toY - word.y) > .5f) animating = true
            if (word.y - scroll < 0 || word.y - scroll > height + line) continue
            val age = (now - word.born) * pace
            val t = if (still) 1f else (age / COME).coerceIn(0f, 1f)
            val opacity = if (still) 1f else (age / (COME * fade).coerceAtLeast(1f)).coerceIn(0f, 1f)
            val out = 1 - (1 - t) * (1 - t) * (1 - t)
            val warm = if (still) 1f else (age / WARM).coerceIn(0f, 1f)
            if (warm < 1f || opacity < 1f || t < 1f) animating = true
            // While the finished text is written, a soft light goes over the words.
            val glow = if (expanded || thinking == 0L || still || !glowOn) 1f else .72f + .28f * sin((now - thinking) / 190f - i * .45f)
            val turn = if (word.turned == 0L || still) 1f else ((now - word.turned) * pace / TURN).coerceIn(0f, 1f)
            if (turn < 1f) {
                animating = true
                write(canvas, word.was, word.x, word.y - (if (style == 1) 0 else 7) * density * turn, ink, (1 - turn) * (1 - turn))
                write(canvas, word.text, word.x, word.y + (if (style == 1) 0 else 7) * density * (1 - turn) * (1 - turn), ColorUtils.blendARGB(accent, ink, turn), turn)
            } else {
                val travel = density * (1 - out)
                val x = word.x + if (style == 2) 12 * travel else 0f
                val y = word.y + when (style) { 0 -> 9 * travel; 4 -> -9 * travel; else -> 0f }
                if (style == 3 && t < 1f) {
                    val scale = .8f + .2f * out
                    canvas.save(); canvas.scale(scale, scale, x + paint.measureText(word.text) / 2, y - paint.textSize / 3)
                }
                write(canvas, word.text, x, y, ColorUtils.blendARGB(accent, ink, warm), (1 - (1 - opacity) * (1 - opacity)) * glow)
                if (style == 3 && t < 1f) canvas.restore()
            }
        }
        val each = leaving.iterator()
        while (each.hasNext()) {
            val word = each.next()
            val t = if (still || fade == 0f) 1f else (now - word.gone) * pace / (GO * fade)
            if (t >= 1f) { each.remove(); continue }
            animating = true
            write(canvas, word.text, word.x, word.y - (if (style == 1) 0 else 6) * density * t, ink, 1 - t)
        }
        canvas.restore()
        if (animating && isShown && !still) postInvalidateOnAnimation()
    }
    private fun write(canvas: Canvas, text: String, x: Float, y: Float, colour: Int, alpha: Float) {
        paint.color = colour; paint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        canvas.drawText(text, x, y, paint)
    }


    override fun onDetachedFromWindow() { clear(); super.onDetachedFromWindow() }

    private companion object {
        const val MOST = 160
        /** In milliseconds: how much later each new word starts, how it comes, cools down, turns into another and goes. */
        const val COME = 260f
        const val WARM = 900f
        const val TURN = 240f
        const val GO = 160f
    }
}
