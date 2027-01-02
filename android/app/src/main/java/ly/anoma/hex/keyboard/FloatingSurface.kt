package ly.anoma.hex.keyboard


import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import ly.anoma.hex.R
import ly.anoma.hex.own.ConcentricPill
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.own.VoiceFace
import ly.anoma.hex.own.PhoneLook
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.PhoneGlyphView
import ly.anoma.hex.own.FinishIcon
import android.content.res.ColorStateList
import android.widget.ImageView
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.FloatingRailShape
import ly.anoma.hex.own.CompactWordsLook
import ly.anoma.hex.own.FloatingControlShape
import ly.anoma.hex.own.SceneMotionSetting
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Same native surface for the actual IME-owned popup and a synthetic non-recording Settings preview.
 * It cannot read an editor, open a microphone or choose a destination. Only the real popup supplies actions. */
internal class FloatingSurface(context: Context, private val actions: Actions? = null, private val buddyAllowed:()->Boolean={true}) : FrameLayout(context) {
    data class Actions(val mic: () -> Unit, val cancel: () -> Unit, val finish: () -> Unit, val touch: (View, MotionEvent, Boolean) -> Boolean,
                       val canMove: () -> Boolean, val reset: () -> Unit, val nudge: (Int, Int) -> Unit,
                       val canFinish: () -> Boolean, val finishChange: () -> Unit,
                       val canCollapse: () -> Boolean, val collapse: () -> Unit, val chooseResult:(()->Unit)?=null,val retainMic:()->Boolean={false})
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val scope = DotScopeView(context)
    private val look = KeyLook(context)
    private fun color(id:Int) = PhoneLook.color(context,id)
    private val moves = Moves.of(context)
    private var size = -1; private var opacity = -1; private var phase = SpeechPhase.Idle
    private var railHeight = -1; private var railText = -1; private var railShape: FloatingRailShape? = null
    private var resultMode = false
    private var retainedMic=false
    private var wordsLook:CompactWordsLook?=null
    private var controlShape:FloatingControlShape?=null
    private var palette:List<Int> = emptyList()
    private var transition = true
    private var retireFinishHold: (() -> Unit)? = null
    private fun control(icon: ImageView, shape: VoiceShape, colorId: Int, strong: Boolean = false, action: () -> Unit): View =
        barKey(context,icon,shape,action).apply {
            (this as ViewGroup).getChildAt(0).background=VoiceFace(context,shape,color(colorId),if(strong)VoiceFace.STRONG else VoiceFace.SOFT,color(R.color.ink))
            icon.imageTintList=ColorStateList.valueOf(color(R.color.ink))
        }
    private val mic: View = control(PhoneGlyphView(context,R.drawable.ic_own_dictate), VoiceShape.Scallop, R.color.modifier) {
        idleVisual.engage();actions?.mic?.invoke();if(phase==SpeechPhase.Idle)idleVisual.release()
    }.apply { contentDescription = context.getString(R.string.floating_mic_action); tooltipText = contentDescription }
    private val cancel = control(PhoneGlyphView(context,R.drawable.ic_cancel), VoiceShape.Scallop, R.color.modifier) {
        actions?.cancel?.invoke()
    }.apply { contentDescription = context.getString(R.string.keyboard_cancel_dictation) }
    private val collapse = control(PhoneGlyphView(context,R.drawable.ic_own_collapse), VoiceShape.Round, R.color.key) {
        actions?.let{ if(it.canCollapse())it.collapse() }
    }.apply{contentDescription=context.getString(R.string.own_hide_keys);visibility=View.GONE}
    private val micBuddy = ly.anoma.hex.own.BuddyMicrophoneView(context)
    private val finishBuddy = ly.anoma.hex.own.BuddyMicrophoneView(context)
    private val idleVisual: IdleBubble by lazy { IdleBubble(this){scale->
        val body=mic as ViewGroup
        for(i in 0 until body.childCount){body.getChildAt(i).scaleX=scale;body.getChildAt(i).scaleY=scale}
    } }
    private val finishIcon = FinishIcon(context,R.drawable.ic_check)
    private val done = control(finishIcon, VoiceShape.Square, R.color.modifier, strong=true) {
        actions?.finish?.invoke()
    }.apply { contentDescription = context.getString(R.string.keyboard_finish_dictation) }
    private val label = TextView(context).apply {
        CompactSpeechText.apply(this,color(R.color.ink),color(R.color.sheet))
        setPadding(dp(3), 0, dp(3), 0)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val holdCue=TextView(context).apply{
        useInter(600);textSize=13f;gravity=Gravity.CENTER;maxLines=2;includeFontPadding=false
        setPadding(dp(3),0,dp(3),0);visibility=View.GONE;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val well = FrameLayout(context).apply {
        addView(label, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER_VERTICAL))
        addView(holdCue, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
    }
    fun heldCue(message:Int?,cancel:Boolean=false){
        val shown=message!=null&&phase!=SpeechPhase.Idle&&!resultMode
        if(shown){holdCue.setText(checkNotNull(message));holdCue.setTextColor(color(if(cancel)R.color.recording else R.color.ink))}
        holdCue.visibility=if(shown)View.VISIBLE else View.GONE;label.visibility=if(shown)View.INVISIBLE else View.VISIBLE
    }
    /** The root retains the original opt-in mic stream while its *one* face
     * morphs from mic to recording controls. No extra overlay or hidden
     * hit target; active ordinary taps still use the real controls below. */
    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        val act=actions
        if(act!=null&&event.actionMasked==MotionEvent.ACTION_DOWN&&phase==SpeechPhase.Idle&&act.retainMic()){
            retainedMic=act.touch(mic,event,true)
            if(retainedMic){idleVisual.engage();return true}
        }
        if(act!=null&&retainedMic){
            act.touch(mic,event,true)
            if(event.actionMasked in setOf(MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP)){
                retainedMic=false;if(phase==SpeechPhase.Idle)idleVisual.release()
            }
            return true
        }
        return super.dispatchTouchEvent(event)
    }
    private val active = LinearLayout(context).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR; gravity = Gravity.CENTER_VERTICAL
        addView(cancel, LinearLayout.LayoutParams(dp(48), -1))
        addView(collapse, LinearLayout.LayoutParams(dp(48), -1))
        addView(well, LinearLayout.LayoutParams(0, -1, 1f))
        addView(done, LinearLayout.LayoutParams(dp(48), -1))
    }
    // Only the visible scene has a narrow rail; the 48dp control band stays touchable for accessibility.
    private val rail = FrameLayout(context).apply {
        background = GradientDrawable().apply { setColor(color(R.color.sheet)); cornerRadius = dp(18).toFloat() }
        clipToOutline = true
        scope.corner = dp(18).toFloat()
        addView(scope,LayoutParams(-1,-1))
    }
    private val activeSurface = FrameLayout(context).apply {
        addView(rail,LayoutParams(-1,dp(FloatingLook.DEFAULT_RAIL_HEIGHT),Gravity.CENTER_VERTICAL))
        addView(active, LayoutParams(-1, -1))
        scope.between(this, (cancel as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))
    }
    /** The idle mic is the whole drag body. While recording, its centre is movable without borrowing Cancel or Finish. */
    private fun movable(body: View, micBody: Boolean) {
        val act = actions ?: return
        body.isFocusable = true; body.isClickable = micBody
        if(micBody)body.setOnFocusChangeListener{_,focused->idleVisual.focus(focused)}
        body.setOnTouchListener { view, event ->
            val consumed=act.touch(view,event,micBody)
            if(consumed&&micBody&&phase==SpeechPhase.Idle&&event.actionMasked==MotionEvent.ACTION_DOWN)idleVisual.engage()
            if(micBody&&phase==SpeechPhase.Idle)when(event.actionMasked){MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP->idleVisual.release()}
            consumed
        }
        fun action(id: Int, run: () -> Unit) { ViewCompat.addAccessibilityAction(body, context.getString(id)) { _, _ -> if (!act.canMove()) false else { if(micBody)idleVisual.engage();run();if(micBody)idleVisual.release();true } } }
        action(R.string.pill_up) { act.nudge(0, -32) }; action(R.string.pill_down) { act.nudge(0, 32) }
        action(R.string.pill_left) { act.nudge(-32, 0) }; action(R.string.pill_right) { act.nudge(32, 0) }
        action(R.string.floating_reset_position) { act.reset() }
    }
    /** Same Cancel / Hide keys / Finish order as the full keyboard strip. Hide keys is visible only
     * when it is a valid action and the remaining movable centre is at least 72dp wide. */
    private fun layControls(availableWidth:Int=width){
        val show=!resultMode && phase!=SpeechPhase.Idle && availableWidth>=dp(48*3+72) && (actions==null||actions.canCollapse())
        val state=if(show)View.VISIBLE else View.GONE
        if(collapse.visibility!=state){
            collapse.visibility=state
            scope.between(activeSurface, ((if(show)collapse else cancel) as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))
        }
    }
    // A compact preview changes its requested width when entering recording. Resolve visibility
    // before measuring the children, not from stale idle bounds during the same traversal.
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        layControls(MeasureSpec.getSize(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        (mic as ViewGroup).addView(micBuddy,LayoutParams(dp(38),dp(38),Gravity.CENTER))
        (done as ViewGroup).addView(finishBuddy,LayoutParams(dp(38),dp(38),Gravity.CENTER))
        addView(activeSurface, LayoutParams(-1, -1))
        addView(mic, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        movable(mic, true)
        movable(well, false)
        if (actions != null) {
            well.contentDescription = context.getString(R.string.floating_move_action); well.tooltipText = well.contentDescription
            // Retain the native finish-as-change hold and accessible collapse action without another recording strip.
            retireFinishHold = done.voiceClick(hold = actions.finishChange, holds = actions.canFinish, action = actions.finish)
            ViewCompat.addAccessibilityAction(well, context.getString(R.string.own_hide_keys)) { _, _ ->
                if (!actions.canCollapse()) false else { actions.collapse(); true }
            }
        } else {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            for (key in listOf(mic, cancel, collapse, done)) { key.setOnTouchListener(null); key.setOnClickListener(null); key.isClickable = false; key.isFocusable = false }
        }
        status(SpeechPhase.Idle, animate = false)
    }

    fun status(next: SpeechPhase, animate: Boolean = true) {
        if(resultMode){resultMode=false;finishIcon.show(R.drawable.ic_check);(cancel as ViewGroup).getChildAt(1).let{(it as PhoneGlyphView).show(R.drawable.ic_cancel)};cancel.contentDescription=context.getString(R.string.keyboard_cancel_dictation);well.contentDescription=context.getString(R.string.floating_move_action);label.ellipsize=TextUtils.TruncateAt.START;well.isClickable=false;well.setOnClickListener(null)}
        val switched = (phase == SpeechPhase.Idle) != (next == SpeechPhase.Idle)
        if (switched || next == SpeechPhase.Transcribing) retireFinishHold?.invoke()
        val opening = phase == SpeechPhase.Idle && next != SpeechPhase.Idle || next == SpeechPhase.Opening
        if (opening || next == SpeechPhase.Idle) { scope.animate().cancel(); scope.clear(); label.animate().cancel();label.alpha=1f;label.translationY=0f;label.text = ""; scope.alpha = 1f }
        phase = next
        if(next==SpeechPhase.Idle||next==SpeechPhase.Transcribing)heldCue(null)
        val idle = next == SpeechPhase.Idle
        if(switched){if(idle&&isAttachedToWindow)idleVisual.appear(initial=false)else if(!idle)idleVisual.leave()}
        mic.visibility = if (idle) View.VISIBLE else View.GONE
        activeSurface.visibility = if (idle) View.GONE else View.VISIBLE
        layControls()
        finishIcon.processing(next == SpeechPhase.Transcribing)
        refreshBuddy()
        if (switched && animate && transition && SceneMotionSetting.enabled(context)) {
            val target = if (idle) mic else activeSurface
            target.animate().cancel(); target.alpha = .45f; target.animate().alpha(1f).setDuration(150).start()
        }
        done.isEnabled = next != SpeechPhase.Transcribing
        done.alpha = if (done.isEnabled) 1f else .4f
        done.contentDescription = context.getString(if (done.isEnabled) R.string.keyboard_finish_dictation else R.string.h4x_finishing)
        if (!idle) {
            scope.run(thinking = next == SpeechPhase.Transcribing)
            if (next == SpeechPhase.Transcribing && label.text.isEmpty()) label.setText(R.string.h4x_finishing)
            scope.alpha = CompactSpeechText.sceneAlpha(label.text,scope)
        }
    }

    /** Completed detached speech is not an editable field: no microphone, no moving scene and no automatic copy. */
    fun result(words:String, caption:String, choices:Boolean) {
        resultMode=true;heldCue(null);idleVisual.leave();retireFinishHold?.invoke();scope.animate().cancel();scope.clear();scope.alpha=0f
        mic.visibility=View.GONE;activeSurface.visibility=View.VISIBLE;activeSurface.alpha=1f
        layControls();finishIcon.processing(false);finishIcon.show(R.drawable.ic_copy)
        done.isEnabled=true;done.alpha=1f;done.contentDescription=context.getString(R.string.anywhere_copy)
        refreshBuddy()
        cancel.contentDescription=context.getString(R.string.quick_close)
        label.animate().cancel();label.alpha=1f;label.translationY=0f;label.ellipsize=TextUtils.TruncateAt.END;label.text="$caption · "+words.take(160).dropLastWhile{it.isHighSurrogate()}.replace('\n',' ')
        well.isClickable=choices;if(choices)well.setOnClickListener{actions?.chooseResult?.invoke()}else well.setOnClickListener(null)
        well.contentDescription="$caption. $words"+(if(choices)". "+context.getString(R.string.anywhere_result_switch)else "")
    }

    fun heard(words: String) {
        CompactSpeechText.update(label,CompactSpeechText.tail(words),wordsLook?:moves.compactWords)
        val shade = CompactSpeechText.sceneAlpha(label.text,scope)
        if (transition && SceneMotionSetting.enabled(context)) scope.animate().alpha(shade).setDuration(220).start()
        else scope.alpha = shade
    }
    private fun refreshBuddy(){
        val allowed=look.buddyMicActive&&!resultMode&&buddyAllowed()
        val idle=phase==SpeechPhase.Idle
        val decoratedMic=micBuddy.present(phase,allowed&&idle)
        val decoratedFinish=finishBuddy.present(phase,allowed&&!idle)
        (mic as ViewGroup).getChildAt(1).visibility=if(decoratedMic)INVISIBLE else VISIBLE
        finishIcon.visibility=if(decoratedFinish)INVISIBLE else VISIBLE
    }
    fun buddyKey(){refreshBuddy();micBuddy.typed()}
    fun level(value: Float) {scope.push(value);finishBuddy.level(value)}
    /** A settings-only sample of the actual view; it has no action callbacks and cannot start a capture. */
    fun preview(recording: Boolean, sample: String) {
        check(actions == null)
        if(recording){
            if(phase==SpeechPhase.Idle)status(SpeechPhase.Listening,animate=false)
            heard(sample);level(.48f)
        }else if(phase!=SpeechPhase.Idle)clear()
    }
    fun clear() {
        retainedMic=false;heldCue(null)
        retireFinishHold?.invoke(); cancel.isPressed = false
        status(SpeechPhase.Idle, animate = false); mic.animate().cancel(); activeSurface.animate().cancel()
        mic.alpha = 1f; activeSurface.alpha = 1f
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();if(phase==SpeechPhase.Idle&&!resultMode){idleVisual.appear(initial=true);if(mic.hasFocus())idleVisual.focus(true)}}
    override fun onDetachedFromWindow() { clear();idleVisual.leave();super.onDetachedFromWindow() }
    fun retireIdleTouch(){if(phase==SpeechPhase.Idle)idleVisual.release()}
    fun previewIdleInteraction(){check(actions==null);if(phase==SpeechPhase.Idle){idleVisual.engage();idleVisual.release()}}
    private fun faceShape(key:View,style:FloatingControlShape)=when {
        key===mic -> VoiceShape.Scallop
        key===collapse -> VoiceShape.Round
        style==FloatingControlShape.Matched -> VoiceShape.Round
        style==FloatingControlShape.Soft -> VoiceShape.Square
        key===done -> VoiceShape.Square
        else -> VoiceShape.Scallop
    }
    private fun applyPalette(style:FloatingControlShape):Boolean {
        val next=listOf(color(R.color.sheet),color(R.color.ink),color(R.color.modifier),color(R.color.key),color(R.color.accent),color(R.color.quiet))
        val changed=palette!=next
        if(changed||controlShape!=style){
            palette=next;controlShape=style
            for(key in listOf(mic,cancel,collapse,done)){
                val group=key as ViewGroup;val fill=if(key===collapse)next[3] else next[2]
                val face=group.getChildAt(0);val shape=faceShape(key,style);val depth=if(key===done)VoiceFace.STRONG else VoiceFace.SOFT
                if(changed)face.background=VoiceFace(context,shape,fill,depth,next[1]) else (face.background as? VoiceFace)?.become(shape,fill,depth)
                (group.getChildAt(1) as ImageView).imageTintList=ColorStateList.valueOf(next[1])
            }
            (rail.background as GradientDrawable).setColor(next[0])
            if(opacity>=0)rail.background.alpha=(255*opacity/100f).roundToInt()
        }
        val radiance=scope.isRadiance
        scope.appearance()
        if(radiance!=scope.isRadiance&&phase!=SpeechPhase.Idle&&!resultMode){scope.animate().cancel();scope.alpha=CompactSpeechText.sceneAlpha(label.text,scope)}
        return changed
    }
    fun setLook(selected: Int, chosenOpacity: Int, thickness: Int = moves.floatingRailHeight,
                textSize: Int = moves.floatingRailText, form: FloatingRailShape = moves.floatingRailShape,
                animate: Boolean = moves.floatingRailTransition, words:CompactWordsLook=moves.compactWords,
                controls:FloatingControlShape=moves.floatingControlShape,idle:IdleBubbleLook=moves.floatingIdleLook) {
        transition = animate
        val recolored=applyPalette(controls)
        val height=thickness.coerceIn(FloatingLook.RAIL_HEIGHT)
        if (height!=railHeight || form!=railShape) {
            railHeight=height;railShape=form
            rail.layoutParams=LayoutParams(-1,dp(height),Gravity.CENTER_VERTICAL)
            label.layoutParams=LayoutParams(-1,dp(height),Gravity.CENTER_VERTICAL)
            val radius=when(form){
                FloatingRailShape.Capsule->ConcentricPill.radius(dp(height).toFloat())
                FloatingRailShape.Soft->dp(12).toFloat()
                FloatingRailShape.Rounded->dp(7).toFloat()
            }
            (rail.background as GradientDrawable).cornerRadius=radius; scope.corner=radius
            for ((key,id) in listOf(cancel to R.drawable.ic_cancel,collapse to R.drawable.ic_own_collapse,done to R.drawable.ic_check)) {
                val face=key as ViewGroup;val reference=if(key===collapse)VoiceFace.ROUND else VoiceFace.FACE
                // Equal primary face diameters, with a little breathing room inside the
                // painted rail; the actual accessible tap band remains 48dp.
                val faceDp=minOf(reference.roundToInt(),height-6)
                val side=dp(faceDp)
                face.getChildAt(0).layoutParams=LayoutParams(side,side,Gravity.CENTER)
                val glyph=(minOf(look.voiceIcon(id),faceDp-8f)*resources.displayMetrics.density).roundToInt()
                face.getChildAt(1).layoutParams=LayoutParams(glyph,glyph,Gravity.CENTER)
                if(key===done)finishBuddy.layoutParams=LayoutParams(side,side,Gravity.CENTER)
                // Circle centres of the painted outer rail, without shifting
                // the 48dp touch targets or the intentional middle action.
                // All drawn faces still fit inside those targets (6dp rail margin).
                val offset=if(form==FloatingRailShape.Capsule)ConcentricPill.radius((dp(48)-dp(height)).toFloat()) else 0f
                val shift=when(key){cancel->-offset;done->offset;else->0f}
                for(i in 0 until face.childCount)face.getChildAt(i).translationX=shift
            }
        }
        if(textSize!=railText||wordsLook!=words||recolored) {
            railText=textSize;wordsLook=words
            CompactSpeechText.apply(label,color(R.color.ink),color(R.color.sheet),textSize,words)
            if(resultMode)label.ellipsize=TextUtils.TruncateAt.END
        }
        if (selected != size) {
            size = selected
            fun scale(n: Int) = dp(FloatingLook.scale(n, selected))
            // The body covers the entire idle face. Recording's fixed 48dp touch targets and
            // full-height middle rail are deliberately independent of idle mic size.
            val face = mic as ViewGroup
            face.getChildAt(0).layoutParams = FrameLayout.LayoutParams(scale(38), scale(38), Gravity.CENTER)
            face.getChildAt(1).layoutParams = FrameLayout.LayoutParams(scale(20), scale(20), Gravity.CENTER)
            micBuddy.layoutParams=LayoutParams(scale(38),scale(38),Gravity.CENTER)
        }
        if (chosenOpacity != opacity) {
            opacity = chosenOpacity
            val alpha = opacity / 100f
            // Fade only the colored surfaces. The microphone, cancel/check glyphs and transcript remain opaque.
            for (key in listOf(mic, cancel, collapse, done)) (key as ViewGroup).getChildAt(0).alpha = alpha
            rail.background.alpha = (255 * alpha).roundToInt()
        }
        idleVisual.configure(idle,FloatingLook.scale(38,selected))
        layControls()
        refreshBuddy()
    }
}
