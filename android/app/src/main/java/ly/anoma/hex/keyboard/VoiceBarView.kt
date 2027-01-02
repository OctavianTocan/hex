package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import androidx.core.view.WindowInsetsCompat
import ly.anoma.hex.compatInsets
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.Backdrop
import ly.anoma.hex.own.VoiceFace
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Labs › Keyboard › Voice-only mode: the whole keyboard while its voice subtype is current. The well,
 * waveform and round keys are the strip's, so dictating from another keyboard's voice key looks the same:
 * the status and level while it records, ✓ to finish (or to start again), ✕ to go back without it.
 * [collapsed]: the keys are hidden in this field, from the recording strip or the Hex menu. A floating [VoicePill]
 * takes the full keyboard's place, waits idle for the next dictation and brings the keys back. */
internal class VoiceBarView(context: Context, private val tap: () -> Unit, private val cancel: () -> Unit,
                            expand: () -> Unit = {}, undo: () -> Unit = {}, switch: () -> Unit = {}, change: () -> Unit = {}, val collapsed: Boolean = false,
                            /** Stands in the small bar while nobody dictates. */ val middle: ly.anoma.hex.own.PillMiddle? = null,
                            /** Stands over the small bar. */ val tools: ly.anoma.hex.own.EditingRow? = null) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val look = ly.anoma.hex.own.KeyLook(context)
    private fun dp(value: Int) = (value * density).roundToInt()
    private fun px(value: Float) = (value * density).roundToInt()
    private val ink = context.hexColor(R.color.ink)
    private val pill = px(KeyboardMetrics.PILL)
    private val scope = DotScopeView(context)
    private val statusText = TextView(context)
    private val well = FrameLayout(context)
    private val row = LinearLayout(context)
    private val dockSurface = FrameLayout(context)
    private val dockLight = FrameLayout(context)
    private val check = ly.anoma.hex.own.FinishIcon(context)
    private val buddyMic=ly.anoma.hex.own.BuddyMicrophoneView(context)
    private val cancelIcon = icon(R.drawable.ic_cancel)
    private val small = if (collapsed) VoicePill(context, tap, expand, undo, switch, change, middle) else null
    private val cancelKey = FrameLayout(context).apply {
        isSoundEffectsEnabled = false
        contentDescription = context.getString(R.string.voice_only_back)
        isFocusable = true
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = VoiceFace(context, VoiceShape.Scallop, context.hexColor(R.color.modifier)) },
            FrameLayout.LayoutParams(px(VoiceFace.FACE), px(VoiceFace.FACE), Gravity.CENTER))
        addView(cancelIcon,
            glyph(R.drawable.ic_cancel))
        voiceClick { cancel() }
    }
    private val doneKey = FrameLayout(context).apply {
        isSoundEffectsEnabled = false
        contentDescription = context.getString(R.string.keyboard_finish_dictation); isFocusable = true
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = VoiceFace(context, VoiceShape.Square, context.hexColor(R.color.modifier), VoiceFace.STRONG) },
            FrameLayout.LayoutParams(px(VoiceFace.FACE), px(VoiceFace.FACE), Gravity.CENTER))
        check.setImageResource(look.icon(R.drawable.ic_check)); check.imageTintList = ColorStateList.valueOf(ink)
        addView(check, glyph(R.drawable.ic_check))
        addView(buddyMic,FrameLayout.LayoutParams(px(VoiceFace.FACE),px(VoiceFace.FACE),Gravity.CENTER))
        voiceClick { tap() }
    }

    private var moving: MovingPill? = null
    private val sceneClock=ly.anoma.hex.own.BackgroundFrameClock()
    private val backgroundFrames=if(small==null&&look.backgroundScene!=ly.anoma.hex.own.BackgroundScene.Off&&look.sceneStrength>0&&!look.scenePaused)
        ly.anoma.hex.own.BackgroundFrames(this,look.backgroundScene,look.scenePaused,sceneClock)else null
    override fun onVisibilityAggregated(isVisible:Boolean){super.onVisibilityAggregated(isVisible);backgroundFrames?.visibility(isVisible)}
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){super.onSizeChanged(w,h,oldw,oldh);backgroundFrames?.layout()}
    val undocked get() = moving?.floating == true

    init {
        if (small != null) float(small) else dock()
    }

    /** The app shows around the pill, as it does around a floating keyboard. */
    private fun float(small: VoicePill) {
        clipChildren = false; clipToPadding = false
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = this.compatInsets(insets).getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            // Just above the gesture handle, as on a Pixel. Where Android still draws its keyboard buttons, or has
            // navigation buttons, the pill stands above them.
            val buttons = maxOf(this.compatInsets(insets).getInsets(WindowInsetsCompat.Type.captionBar()).bottom, this.compatInsets(insets).getInsets(WindowInsetsCompat.Type.tappableElement()).bottom)
            val bottom = maxOf(dp(REST), if (buttons > 0) buttons + dp(6) else 0)
            if (paddingBottom != bottom || paddingLeft != dp(8) + bars.left || paddingRight != dp(8) + bars.right) {
                setPadding(dp(8) + bars.left, dp(6), dp(8) + bars.right, bottom)
                // Insets can arrive inside the layout pass that sized the window without them (KeyboardView).
                post { requestLayout() }
            }
            moving?.schedule()
            insets
        }
        setPadding(dp(8), dp(6), dp(8), dp(REST))
        orientation = VERTICAL
        moving = MovingPill(this, small, tools, ::feel)
    }

    private fun dock() {
        orientation = HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        background = Backdrop.of(context,clock=sceneClock,mechanical=false)
        setPadding(dp(8), dp(5), dp(8), dp(5))
        // The system's back and switcher buttons and gesture handle sit at the bottom of the IME window.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = this.compatInsets(insets).getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            setPadding(dp(8) + bars.left, dp(5), dp(8) + bars.right, dp(5) + bars.bottom)
            insets
        }
        statusText.apply {
            useInter(500); setTextColor(context.hexColor(R.color.quiet)); textSize = 14f
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(6), 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        scope.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        scope.contentDescription = context.getString(R.string.keyboard_recording)
        // A shared full-width rail below the actual controls, not a waveform limited to the centre well.
        // DotScopeView confines ordinary scenes to the moving face bounds; Radiance and Tide may fill it.
        dockLight.addView(View(context).apply { background = shape(R.color.sheet, pill / 2f) },
            FrameLayout.LayoutParams(-1, -1).apply { marginStart = dp(56); marginEnd = dp(56) })
        scope.corner = pill / 2f
        dockLight.addView(scope, FrameLayout.LayoutParams(-1, -1))
        dockSurface.addView(dockLight, FrameLayout.LayoutParams(-1, pill, Gravity.CENTER_VERTICAL))
        row.addView(statusText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        well.addView(row, FrameLayout.LayoutParams(-1, -1))
        dockSurface.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR
            addView(cancelKey, LayoutParams(dp(48), dp(48)))
            addView(well, LayoutParams(0, pill, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
            addView(doneKey, LayoutParams(dp(48), dp(48)))
        }, FrameLayout.LayoutParams(-1, -1))
        scope.between(dockSurface, cancelKey.getChildAt(0), doneKey.getChildAt(0))
        addView(dockSurface, LayoutParams(-1, dp(48)))
        status(SpeechPhase.Idle, context.getString(R.string.voice_only_hint))
    }

    /** [message] in the well, with the level only while recording.
     * ✓ waits only while transcribing: idle it starts a dictation, so a blocked or failed start can retry. */
    private var transcript = ""
    fun heard(words: String) {
        if (small != null) return // Its light has the whole field.
        transcript = words.takeLast(160).replace('\n',' ')
        statusText.ellipsize = TextUtils.TruncateAt.START
        statusText.maxWidth = (width * .38f).toInt().coerceAtLeast(dp(48))
        statusText.text = transcript
        scope.alpha = if (transcript.isEmpty()) 1f else if (scope.isRadiance) .65f else .4f
    }

    private val settings = ly.anoma.hex.typing.TypingPreferences(context)
    private var recording = false
    /** Every button here is felt and heard as the strip's and the pages' are ([KeyboardView]). Where Dictation sounds has
     * its own sound for what the button does, that one plays instead of the click. */
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (small == null) feel(this,event)
        return super.dispatchTouchEvent(event)
    }
    private fun feel(surface: android.view.ViewGroup, event: android.view.MotionEvent) {
        val action = event.actionMasked
        if (small?.leaving != true && (action == android.view.MotionEvent.ACTION_DOWN || action == android.view.MotionEvent.ACTION_POINTER_DOWN)) {
            val at = event.actionIndex
            ButtonFeel.under(surface, event.getX(at), event.getY(at))?.let { on ->
                val dictates = small?.dictates(on) ?: (on === doneKey || on === cancelKey && recording)
                ButtonFeel.press(on, settings, sound = !(dictates && ly.anoma.hex.speech.SpeechPreferences(context).dictationSounds))
            }
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        backgroundFrames?.visibility(visibility==VISIBLE&&isShown)
        if (visibility == VISIBLE) moving?.schedule() else moving?.stop()
    }
    override fun onDetachedFromWindow() { backgroundFrames?.detach();moving?.stop();super.onDetachedFromWindow() }

    // Swapped in under a shown keyboard, the bar has to ask where the system's bars are.
    override fun onAttachedToWindow() { super.onAttachedToWindow();backgroundFrames?.attach();if(small!=null)requestApplyInsets() }
    fun enter() { small?.enter() }
    fun leave(then: () -> Unit) { small?.leave(then) ?: then() }
    fun undo(offered: Boolean) { small?.undo(offered) }

    private var spokenPhase=SpeechPhase.Idle
    fun externalControlsChanged(){
        if(small!=null){small.externalControlsChanged();return}
        doneKey.visibility=if(spokenPhase==SpeechPhase.Idle&&ly.anoma.hex.own.AnywhereLink.keyboardExternalControls)INVISIBLE else VISIBLE
        val eligible=look.buddyMicActive&&(context as? HexKeyboard)?.engine?.companionField()==true
        val decorated=buddyMic.present(spokenPhase,eligible&&doneKey.visibility==VISIBLE)
        check.visibility=if(decorated)INVISIBLE else VISIBLE
    }
    fun status(phase: SpeechPhase, message: String) {
        spokenPhase=phase
        if (small != null) return small.status(phase, message)
        if (phase == SpeechPhase.Idle || phase == SpeechPhase.Opening) {
            transcript = ""; scope.alpha = 1f
            statusText.maxWidth = Int.MAX_VALUE
            statusText.ellipsize = TextUtils.TruncateAt.END
        }
        cancelKey.contentDescription = context.getString(
            if (phase != SpeechPhase.Idle) R.string.keyboard_cancel_dictation else R.string.voice_only_back)
        doneKey.isEnabled = phase != SpeechPhase.Transcribing
        statusText.text = if (phase == SpeechPhase.Transcribing) transcript else message
        scope.contentDescription = message
        scope.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        statusText.contentDescription = message
        recording = phase == SpeechPhase.Opening || phase == SpeechPhase.Listening
        externalControlsChanged()
        if (phase == SpeechPhase.Idle) scope.dismiss(dockLight)
        scope.visibility = if (phase != SpeechPhase.Idle) VISIBLE else GONE
        if (phase == SpeechPhase.Idle || phase == SpeechPhase.Opening) scope.clear()
        if (phase != SpeechPhase.Idle) scope.run(thinking = phase == SpeechPhase.Transcribing)
        check.processing(phase == SpeechPhase.Transcribing)
        doneKey.contentDescription = context.getString(when {
            recording -> R.string.keyboard_finish_dictation
            phase == SpeechPhase.Transcribing -> R.string.h4x_finishing
            else -> R.string.keyboard_hex
        })
    }

    fun completed() = small?.completed() ?: scope.completed(dockLight)
    fun setLevel(value: Float) {if(small!=null)small.setLevel(value) else {scope.push(value);buddyMic.level(value)}}

    private fun glyph(res: Int) = px(look.voiceIcon(res)).let { FrameLayout.LayoutParams(it, it, Gravity.CENTER) }
    private fun icon(res: Int) = ImageView(context).apply { setImageResource(look.icon(res)); imageTintList = ColorStateList.valueOf(ink) }
    private fun shape(fill: Int, radius: Float) = GradientDrawable().apply { setColor(context.hexColor(fill)); cornerRadius = radius }

    private companion object {
        /** From the pill to the screen's edge: the gesture handle lies in the middle of it. */
        const val REST = 17
    }
}

/** Dispatch release before a queued decoder callback. Keep slide-off, TalkBack and keyboard clicks. */
internal fun View.voiceClick(hold: (() -> Unit)? = null, holds: () -> Boolean = { true }, action: () -> Unit): () -> Unit {
    setOnClickListener { action() }
    val held = Runnable {
        if (!isPressed) return@Runnable
        isPressed = false // The release is no click any more.
        ButtonFeel.hold(context)
        hold?.invoke()
    }
    if (hold != null) setOnLongClickListener { holds().also { if (it) hold() } } // For TalkBack: touches are ours.
    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    setOnTouchListener { view, event ->
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                view.drawableHotspotChanged(event.x, event.y) // The press spreads from the finger.
                view.isPressed = view.isEnabled
                if (hold != null && holds()) postDelayed(held, android.view.ViewConfiguration.getLongPressTimeout().toLong())
            }
            android.view.MotionEvent.ACTION_MOVE -> if (event.x < -slop || event.y < -slop ||
                event.x > view.width + slop || event.y > view.height + slop) view.isPressed = false
            android.view.MotionEvent.ACTION_UP -> {
                removeCallbacks(held)
                val hit = view.isPressed && view.isEnabled
                view.isPressed = false
                if (hit) view.performClick()
            }
            android.view.MotionEvent.ACTION_CANCEL -> { removeCallbacks(held); view.isPressed = false }
        }
        true
    }
    // A caller whose button survives an editor/popup change can explicitly retire a pending hold.
    return { removeCallbacks(held); isPressed = false }
}
