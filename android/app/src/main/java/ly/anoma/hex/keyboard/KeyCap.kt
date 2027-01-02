package ly.anoma.hex.keyboard

import android.content.Context
import android.content.res.ColorStateList
import android.media.AudioManager
import android.graphics.Rect
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import ly.anoma.hex.own.KeyFace
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.Press
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** What a key is without keycaps: nothing, the space bar's pale pill, or a pill in its own colour. */
internal enum class KeyShape { Plain, Space, Round, Honey }

/** One key. The whole view is its touch target; its padding places the drawn keycap (KeyRowLayout sets it). */
internal class KeyCap(context: Context, fill: Int, private val paints: KeyPaints, description: String,
                      private val haptics: () -> Boolean, private val clickPercent: () -> Int?,
                      private val vibrationPercent: () -> Int?, click: () -> Unit) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    var label: TextView? = null
    /** The label's size in dp at Gboard's letter keycap; the drawn size follows this key's keycap ([KeyLabels]). */
    var labelSize = 26f
        set(value) { if (field != value) { field = value; requestLayout() } }
    /** The keycap height, in dp, this screen's keys are drawn for ([KeyRows.labelBase]). */
    var labelBase = KeyLabels.REF_HEIGHT
    val face = object:FrameLayout(context){
        override fun dispatchDraw(canvas:android.graphics.Canvas){
            val shift=(background as? ly.anoma.hex.own.KnobFace)?.labelShift()?:0f
            if(shift==0f)super.dispatchDraw(canvas)else{canvas.save();canvas.translate(0f,shift);super.dispatchDraw(canvas);canvas.restore()}
        }
    }
    /** The system's key click this key plays as it goes down, when the system's Touch sounds are on. */
    var sound = AudioManager.FX_KEYPRESS_STANDARD
    private var hint: TextView? = null
    /** TalkBack types a text entry key as the finger lifts from it (its Typing preference, as for Gboard's
     * keys); switches and enter take a double tap. */
    var textEntry = true
    /** What TalkBack names the key's long press, when it has one. */
    var longClickLabel: String? = null
    var visualDown: ((KeyCap) -> Unit)? = null
    private var downAt = 0L
    private var liftAt = 0L
    private var colour = fill
    private var colourPressed = paints.pressed
    val hintFill get() = when {
        paints.borders || shape == KeyShape.Round || shape == KeyShape.Honey -> colour
        shape == KeyShape.Space -> paints.bareFill[1]
        else -> android.graphics.Color.TRANSPARENT
    }
    var shape = KeyShape.Plain
        set(value) {
            if (field == value) return
            field = value
            // Round controls and honeycomb cells keep their fill even without borders.
            if (!paints.borders && (value == KeyShape.Round || value == KeyShape.Honey)) {
                val tint = if (colour == paints.modifier) paints.modifierInk else paints.ink
                label?.setTextColor(tint)
                for (i in 0 until face.childCount)
                    (face.getChildAt(i) as? ImageView)?.imageTintList = ColorStateList.valueOf(tint)
            }
            draw()
        }
    private companion object {
        const val ICON_SCALE = 1.15f
    }
    init {
        contentDescription = description
        // The key click below replaces View's own, which would sound again as performClick runs on lifting.
        clipChildren = false; clipToPadding = false
        isFocusable = true; isSoundEffectsEnabled = false; setOnClickListener { click() }
        face.isDuplicateParentStateEnabled = true
        face.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        fill(fill)
        addView(face, LayoutParams(-1, -1))
    }
    /** The keycap's colour, and its colour pressed: enter takes a theme's action colour in an action field. */
    fun fill(fill: Int, pressed: Int = paints.pressed) {
        colour = fill; colourPressed = pressed
        draw()
    }
    private fun draw() { face.background = KeyFace.of(paints, shape, colour, colourPressed, resources.displayMetrics.density) }
    // A tap as each key goes down, as on Gboard. The click is the system's own, so it follows Touch
    // sounds as iPhone Hex's follows Keyboard clicks; Labs › Keyboard › Key click volume sets its level ([KeyClick]).
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            isHapticFeedbackEnabled = haptics()
            visualDown?.invoke(this)
            downAt = event.eventTime; touchX = event.getX(event.actionIndex); touchY = event.getY(event.actionIndex)
            tap(context, haptics(), Tap.Press, vibrationPercent(), this)
            KeyClick.play(context, sound, clickPercent(), if (textEntry || sound != AudioManager.FX_KEYPRESS_STANDARD)
                ly.anoma.hex.own.Pressed.of(sound) else ly.anoma.hex.own.Pressed.Button)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_POINTER_UP) liftAt = event.eventTime
        return super.dispatchTouchEvent(event)
    }
    /** A key that acts as it lifts lifted: Gboard's second, lighter tick, only after a press of
     * [KeyboardMetrics.RELEASE_TICK_MS] or more (Gboard: none at 190 ms, one at 200 ms). */
    fun typedOnLift() {
        if (liftAt - downAt >= KeyboardMetrics.RELEASE_TICK_MS) tap(context, haptics(), Tap.Release, vibrationPercent(), this)
    }
    /** Row 1's digit, small in the corner, quiet enough that the key still reads as its letter. */
    fun hint(text: String?) {
        if (text == null) { if (hint?.visibility == VISIBLE) { hint?.visibility = GONE; requestLayout() }; return }
        val h = hint ?: TextView(context).apply {
            useInter(500); includeFontPadding = false; setTextColor(paints.hintInk)
            face.addView(this, LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        }.also { hint = it }
        if (h.text != text || h.visibility != VISIBLE) requestLayout()
        h.text = text; h.visibility = VISIBLE
    }

    private var hintImage: ImageView? = null
    /** A small icon in the corner where [hint]'s text goes, in the same quiet colour (SwiftKey layout's microphone on
     * the comma), or none for null. */
    fun hintIcon(res: Int?) {
        if (res == null) { if (hintImage?.visibility == VISIBLE) { hintImage?.visibility = GONE; requestLayout() }; return }
        val image = hintImage ?: ImageView(context).apply {
            imageTintList = ColorStateList.valueOf(paints.hintInk)
            face.addView(this, LayoutParams(0, 0, Gravity.TOP or Gravity.END))
        }.also { hintImage = it }
        image.setImageResource(paints.icon(res))
        if (image.visibility != VISIBLE) { image.visibility = VISIBLE; requestLayout() }
    }

    private var instead: ImageView? = null
    /** An icon where the key's label stands, or the label again for null. */
    fun instead(res: Int?) {
        label?.visibility = if (res == null) VISIBLE else INVISIBLE
        if (res == null) { instead?.visibility = GONE; return }
        val side = (24 * resources.displayMetrics.density).roundToInt()
        val image = instead ?: ImageView(context).apply {
            imageTintList = ColorStateList.valueOf(paints.plainModifierInk)
            face.addView(this, LayoutParams(side, side, Gravity.CENTER))
        }.also { instead = it }
        image.setImageResource(paints.icon(res)); image.visibility = VISIBLE
    }

    private var crown: ImageView? = null
    /** A small icon at the top of the key with its label moved down under it, as Gboard's emoji over the comma. */
    fun crown(res: Int?) {
        val dp = resources.displayMetrics.density
        label?.translationY = if (res == null) 0f else 4 * dp
        if (res == null) { crown?.visibility = GONE; return }
        val side = (13.5f * dp).roundToInt()
        val image = crown ?: ImageView(context).apply {
            imageTintList = ColorStateList.valueOf(paints.plainModifierInk)
            face.addView(this, LayoutParams(side, side, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (7 * dp).roundToInt() })
        }.also { crown = it }
        image.setImageResource(paints.icon(res)); image.visibility = VISIBLE
    }

    // The label and hint are sized for the keycap here, before they are measured: KeyRowLayout has set the
    // padding that places the keycap inside the touch target.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        fit(MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight, MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
    private val probe = TextPaint()
    private fun shape(view: TextView, text: String): TextShape {
        probe.set(view.paint); probe.textSize = 1000f
        val metrics = probe.fontMetrics
        val bounds = Rect().also { probe.getTextBounds("H", 0, 1, it) }
        val advance = text.lineSequence().maxOfOrNull { maxOf(probe.measureText(it.uppercase()), probe.measureText(it.lowercase())) } ?: 0f
        return TextShape(advance / 1000f, -metrics.ascent / 1000f, metrics.descent / 1000f, bounds.height() / 1000f)
    }
    private fun fit(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val label = label
        val shown = hint?.takeIf { it.visibility == VISIBLE }
        val mechanical=paints.knob?.let{ly.anoma.hex.own.KnobGeometry.frame(ly.anoma.hex.own.KnobBox(0f,0f,width.toFloat(),height.toFloat()))}
        val inset = if (mechanical!=null)0f else if (paints.borders) paints.silhouette.hintInset(paints.detail) * minOf(width, height) else 0f
        val measured = KeyLabels.sizes(mechanical?.face?.width?:width.toFloat(),mechanical?.face?.height?:height.toFloat(),
            resources.displayMetrics.density, labelBase, labelSize * paints.letters,
            label?.let { shape(it, it.text?.toString().orEmpty()) }, shown?.let { shape(it, it.text?.toString().orEmpty()) }, inset)
        val sizes=if(mechanical==null)measured else measured.copy(
            hintTop=measured.hintTop+mechanical.face.top-mechanical.labelShift,
            hintEnd=measured.hintEnd+width-mechanical.face.right)
        val labelPixels = if (shape == KeyShape.Honey && label?.maxLines == 2)
            minOf(sizes.label,height*.32f) else sizes.label
        if (label != null && label.textSize != labelPixels) label.setTextSize(TypedValue.COMPLEX_UNIT_PX, labelPixels)
        shown?.let { h ->
            if (h.textSize != sizes.hint) h.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizes.hint)
            val params = h.layoutParams as LayoutParams
            val top = sizes.hintTop.roundToInt(); val end = sizes.hintEnd.roundToInt()
            if (params.topMargin != top || params.marginEnd != end) { params.topMargin = top; params.marginEnd = end; h.layoutParams = params }
        }
        hintImage?.takeIf { it.visibility == VISIBLE }?.let { image ->
            // As tall as a hint's capitals would stand, a little more so its outline reads.
            val side = (sizes.hint * ICON_SCALE).roundToInt()
            val top = sizes.hintTop.roundToInt(); val end = sizes.hintEnd.roundToInt()
            val params = image.layoutParams as LayoutParams
            if (params.width != side || params.topMargin != top || params.marginEnd != end) {
                params.width = side; params.height = side; params.topMargin = top; params.marginEnd = end; image.layoutParams = params
            }
        }
    }
    // View normally posts its click after UP. Letter gestures commit on UP itself;
    // posting space or shift behind the next letter can reorder fast input.
    /** The keycap answers the finger in the chosen way ([Press]); usually only its colour does. */
    override fun setPressed(pressed: Boolean) {
        val was = isPressed
        super.setPressed(pressed)
        if (was != isPressed) react(isPressed)
    }
    private fun react(down: Boolean) {
        val moves = Moves.of(context)
        val x = ((touchX / width.coerceAtLeast(1)) * 2 - 1).coerceIn(-1f, 1f)
        val y = ((touchY / height.coerceAtLeast(1)) * 2 - 1).coerceIn(-1f, 1f)
        pressKey(face, moves.press, moves.pressStrength, moves.pressRelease, down, x, y)
    }
    private var touchX = 0f
    private var touchY = 0f
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> isPressed = true
            MotionEvent.ACTION_MOVE -> if (event.x < -slop || event.x > width + slop ||
                event.y < -slop || event.y > height + slop) isPressed = false
            MotionEvent.ACTION_UP -> { val click = isPressed; isPressed = false; if (click) performClick() }
            MotionEvent.ACTION_CANCEL -> isPressed = false
        }
        return true
    }
    // No "Button" after every key, as Gboard's keys say nothing but their names.
    override fun getAccessibilityClassName(): CharSequence = View::class.java.name
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isTextEntryKey = textEntry
        val label = longClickLabel
        if (label != null && isLongClickable) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, label))
    }
}

/** Builds keys with the keyboard's colours and haptics setting. */
internal class KeyCaps(private val context: Context, val paints: KeyPaints, private val labelBase: Float,
                       private val haptics: () -> Boolean, private val clickPercent: () -> Int? = { null },
                       private val vibrationPercent: () -> Int? = { null }, private val visualDown: ((KeyCap) -> Unit)? = null) {
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    companion object {
        /** Gboard 18's letters and digits; its earlier ones were 26. */
        const val LETTER = 23.5f
        const val DIGIT = 21.5f
        const val MODE = 14f
    }
    val ink = paints.letterInk
    val key = paints.key
    val modifier = paints.modifier
    private fun on(fill: Int) = if (paints.knob!=null&&fill==paints.delete)paints.deleteInk else if (fill == modifier) paints.plainModifierInk else ink

    /** Letters are Gboard's size (19.4 dp capitals) on its Pixel 8 keycap; labels such as ?123 are smaller. [size]
     * is in dp at that keycap: the drawn size follows each key's own ([KeyLabels]). */
    fun cap(s: String, desc: String, fill: Int = key, size: Float = LETTER, click: () -> Unit): KeyCap {
        val c = KeyCap(context, fill, paints, desc, haptics, clickPercent, vibrationPercent, click).apply { this.visualDown = this@KeyCaps.visualDown }
        c.labelSize = size; c.labelBase = labelBase
        c.label = TextView(context).apply {
            text = s; useInter(if (size >= 20f) 400 else 500)
            gravity = Gravity.CENTER; includeFontPadding = false
            maxLines = 1; setTextColor(on(fill))
            c.face.addView(this, FrameLayout.LayoutParams(-1, -1))
        }
        return c
    }
    fun icon(res: Int, desc: String, fill: Int, click: () -> Unit, tint: Int = on(fill), size: Int = 24): KeyCap {
        val c = KeyCap(context, fill, paints, desc, haptics, clickPercent, vibrationPercent, click).apply { this.visualDown = this@KeyCaps.visualDown }
        val image = ImageView(context).apply {
            setImageResource(paints.icon(res)); imageTintList = ColorStateList.valueOf(tint)
        }
        c.face.addView(image, FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER))
        return c
    }
}

private val GIVE = android.view.animation.DecelerateInterpolator()
private val SPRING = android.view.animation.OvershootInterpolator(2.4f)

/** Live keyboard and replay in Settings use the same transform and easing. */
internal fun pressKey(face: View, way: Press, amount: Int, release: Int, down: Boolean, x: Float, y: Float) {
    if (way == Press.Still && face.scaleX == 1f && face.scaleY == 1f && face.translationY == 0f && face.rotationX == 0f && face.rotationY == 0f) return
    val dp = face.resources.displayMetrics.density
    var wide = 1f; var high = 1f; var sink = 0f; var lean = 0f; var spin = 0f
    if (down) when (way) {
        Press.Still -> Unit
        Press.Sink -> { wide = .94f; high = .94f; sink = 1.5f * dp }
        Press.Squash -> { wide = 1.05f; high = .84f; sink = 2 * dp }
        Press.Lift -> { sink = -3f * dp; wide = .97f; high = 1.03f }
        Press.Pinch -> { wide = .82f; high = 1.04f; lean = 6f }
        Press.Pop -> { wide = 1.07f; high = 1.07f }
        // It gives way on the side that was touched.
        Press.Tilt -> {
            spin = 16 * x; lean = -16 * y; wide = .97f; high = .97f
        }
    }
    if (!android.animation.ValueAnimator.areAnimatorsEnabled()) { wide = 1f; high = 1f; sink = 0f; lean = 0f; spin = 0f }
    val strength = amount / 100f
    wide = 1 + (wide - 1) * strength; high = 1 + (high - 1) * strength
    sink *= strength; lean *= strength; spin *= strength
    face.cameraDistance = 5000 * dp
    face.animate().scaleX(wide).scaleY(high).translationY(sink).rotationX(lean).rotationY(spin).setDuration(if (down) 60L else release.toLong())
        .setInterpolator(if (down) GIVE else SPRING).start()
}
