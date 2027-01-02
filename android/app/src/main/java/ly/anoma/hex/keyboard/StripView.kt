package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.animation.ValueAnimator
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import ly.anoma.hex.own.ConcentricPill
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.safeDisplay
import ly.anoma.hex.own.BAR_ICON
import ly.anoma.hex.own.BAR_ICON_SOLID
import ly.anoma.hex.own.BarRow
import ly.anoma.hex.own.BarTool
import ly.anoma.hex.own.fadeIn
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.PictureChip
import ly.anoma.hex.own.Themes
import ly.anoma.hex.own.WordMotion
import ly.anoma.hex.own.appear
import ly.anoma.hex.own.turnInto
import ly.anoma.hex.own.use
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.useInter
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The strip above the keys, with the Hex mark at its trailing end where Gboard has its mic (its leading end
 * with Labs › Keyboard › Hex key on the left).
 * Idle it shows three suggestions (the likeliest, or the autocorrection in a small chip, in the
 * middle) or a hint and the Hex menu button. Dictating, the mark becomes ✓ and the strip becomes
 * the recording bar: the dot waveform's well grows out of it, with ✕ at the opposite end.
 * [compact] is Labs › Keyboard › Hardware keyboard's strip without keys: no Hex menu key, and no tools or emoji
 * panel whose page the keys are needed for. */
internal class StripView(context: Context, private val ime: HexKeyboard, private val host: KeyboardView,
                         private val compact: Boolean = false) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private fun px(value: Float) = (value * density).roundToInt()
    private fun color(id: Int) = ly.anoma.hex.own.PhoneLook.keyboardColor(context,id)
    private val ink = color(R.color.ink)
    private val quiet = color(R.color.quiet)
    private val key = color(R.color.key)
    private val barIcon = if (host.paints.google) BAR_ICON_SOLID else BAR_ICON
    /** With Google's icons the tools and the microphone stand on scalloped faces and there is no Hex mark, as on a Pixel. */
    private val pixel = host.paints.google
    private val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val stripHeight = px(if (landscape) KeyboardMetrics.STRIP_LANDSCAPE else KeyboardMetrics.STRIP)
    private val centre = px(if (landscape) KeyboardMetrics.STRIP_CENTER_LANDSCAPE else KeyboardMetrics.STRIP_CENTER)
    private val side = px(KeyboardMetrics.SIDE)
    private val hexWidth = maxOf(dp(46), px(KeyboardMetrics.HEX_KEY))
    private val pill = px(KeyboardMetrics.PILL)
    /** Gboard's places: Cancel and Finish 34.5 dp from the edges, Hide keys at 78. Their targets meet between them. */
    private val cancelWidth = dp(54)
    private val collapseWidth = dp(44)
    private val face = px(ly.anoma.hex.own.VoiceFace.FACE)
    private val shift = ly.anoma.hex.own.VoiceFace.EDGE * density - side - cancelWidth / 2f
    private val look = ly.anoma.hex.own.KeyLook(context)

    private val idleRow = ly.anoma.hex.own.UnveilRow(context)
    /** A reserved cell beside, not on top of, the microphone or a suggestion. The mascot isn't an input control. */
    private var companionSuppressed=false
    private val buddyRest=View(context).apply { visibility=GONE;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable=false;isFocusable=false }
    private val statusText = TextView(context)
    private val slotRow = LinearLayout(context)
    // Android's inline autofill suggestions (Labs › Keyboard › Password manager suggestions), in the
    // slots' place while the service has any: its own chips, which Hex lays out and never reads.
    private val inlineArea = ly.anoma.hex.own.AutofillRow(context)
    // Android can post a click after ACTION_UP. Bind it to the word under the
    // finger, including long presses, even if a delayed refresh arrives meanwhile.
    private inner class SuggestionSlot(val index: Int) : FrameLayout(this@StripView.context) {
        private var held: (() -> KeyboardEngine.SlotAction?)? = null
        private var pointer=-1
        private var rawX=0f;private var rawY=0f
        private var consumed=false
        private var removal:SuggestionDrag?=null
        val locked get() = held != null
        private fun feedbackValid(action:KeyboardEngine.SlotAction)=choice()===action&&refusable[index]&&action.valid()&&
            !ime.engine.secure&&isShown&&isEnabled&&idle&&!choosing
        private fun soft(action:KeyboardEngine.SlotAction):Boolean{
            val kind=displayedSlots.getOrNull(index)?.kind
            return ime.engine.mayReduceSuggestions()&&SuggestionFeedback.valid(action.text)&&(kind==Suggestion.Kind.Word||kind==Suggestion.Kind.Next)
        }
        private fun commit(action:KeyboardEngine.SlotAction,less:Boolean){
            if(!feedbackValid(action))return
            host.flushRollover()
            if(!feedbackValid(action))return
            if(less){if(soft(action))ime.suggestLessOften(action.text)}else ime.leaveOut(action.text)
        }
        fun startFeedback():Boolean{
            val action=choice()?.takeIf{feedbackValid(it)}?:return false
            val less=soft(action)
            if(pointer<0||held==null){feedbackMenu(this,action,less,{feedbackValid(action)}){commit(action,it)};return true}
            consumed=true;isPressed=false
            val popup=SuggestionDrag(host,this,action.text,if(less)R.string.suggestion_feedback_title else R.string.suggestion_feedback_never,
                words[index].typeface,words[index].textSize,pointer,{feedbackValid(action)&&(!less||soft(action))}){commit(action,less)}
            if(popup.show(rawX,rawY))removal=popup
            else feedbackMenu(this,action,less,{feedbackValid(action)}){commit(action,it)}
            return true
        }
        fun cancelFeedback(){removal?.close();removal=null;isPressed=false}
        private fun cancelFramework(event:MotionEvent){
            val cancel=MotionEvent.obtain(event);cancel.action=MotionEvent.ACTION_CANCEL
            try{super.dispatchTouchEvent(cancel)}finally{cancel.recycle()}
        }
        fun choice(): KeyboardEngine.SlotAction? {
            val action = held?.let { it() } ?: if (held == null) actions[index] else null
            return action?.takeIf { isShown && it.valid() && it.text == offered[index] }
        }
        private fun unlock() {
            held = null
            if (slotViews.none { it.locked }) {
                val next = deferred
                deferred = null
                if (next != null && next.editor == ime.editorSession && next.revision == ime.engine.editRevision &&
                    next.generation == ime.engine.choiceRevision && next.connection === ime.currentInputConnection &&
                    next.range == ime.engine.wordOffer && !ime.engine.secure)
                    showSuggestions(next.slots,next.token)
            }
        }

        private val impressionBounds=Rect()
        override fun dispatchDraw(canvas:Canvas){
            super.dispatchDraw(canvas)
            val action=actions[index]
            val carry=action!=null&&onlyNext&&shownToken.isEmpty()&&drawnNext[index]!==action
            if((carry||action?.pendingImpression==true)&&isShown&&isEnabled&&alpha>0f&&windowVisibility==VISIBLE&&
                width>0&&height>0&&getGlobalVisibleRect(impressionBounds)&&!impressionBounds.isEmpty&&!canvas.clipBounds.isEmpty){
                if(carry&&action?.valid()==true&&words[index].isShown&&words[index].alpha>0f)drawnNext[index]=action
                if(action?.pendingImpression==true)action.drawn()
            }
        }
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            val kind=event.actionMasked
            if (kind == MotionEvent.ACTION_DOWN) {
                cancelFeedback();dismissFeedbackMenu();consumed=false;pointer=event.getPointerId(0)
                rawX=event.rawX;rawY=event.rawY
                val action = actions[index]
                // Capture even a null action: a later frame must never supply
                // a replacement for the choice that was under this finger.
                held = { action }
            }
            if(kind==MotionEvent.ACTION_POINTER_DOWN){
                // No second finger may complete the original held suggestion.
                cancelFeedback();dismissFeedbackMenu();cancelFramework(event);consumed=true;pointer=-1;unlock();return true
            }
            if(consumed){
                when(kind){
                    MotionEvent.ACTION_MOVE->{if(event.pointerCount!=1||event.getPointerId(0)!=pointer||removal?.move(pointer,event.rawX,event.rawY)==false)cancelFeedback()}
                    MotionEvent.ACTION_UP->{
                        val drag=removal;removal=null
                        if(event.pointerCount==1&&event.getPointerId(0)==pointer)drag?.release(pointer,event.rawX,event.rawY)else drag?.close()
                        cancelFramework(event);pointer=-1;consumed=false;unlock()
                    }
                    MotionEvent.ACTION_CANCEL->{cancelFeedback();cancelFramework(event);pointer=-1;consumed=false;unlock()}
                }
                return true
            }
            if(kind==MotionEvent.ACTION_MOVE&&event.pointerCount==1){rawX=event.rawX;rawY=event.rawY}
            val handled = super.dispatchTouchEvent(event)
            if (kind == MotionEvent.ACTION_UP) {
                pointer=-1
                val action = held
                post { if (held === action) unlock() }
            } else if (kind == MotionEvent.ACTION_CANCEL || !handled) {pointer=-1;unlock()}
            return handled
        }
    }
    private class Deferred(val slots: List<Suggestion?>, val token: String, val editor: Int, val revision: Int,
                           val generation: Long,val connection: Any?,val range: EditorWord?)
    private var deferred: Deferred? = null
    private val slotViews: List<SuggestionSlot> = List(3) { SuggestionSlot(it) }
    private val stripTypography=look.suggestionTypography
    private val suggestionLayout = SuggestionLayout(slotRow,slotViews,dp(56).toFloat(),look.phoneEqualSlots,stripTypography)
    private val words = suggestionLayout.words
    private val wordMotion = WordMotion(slotRow, words)
    // While somebody types fast the words on show stay as they are until a pause (Moves.wordsWait). They are only a picture then:
    // each choice belongs to the edit it was made for, so an old one can't be inserted, and a tap brings the present ones.
    private var shownToken = ""
    private var shownEditor = -1
    private var shownRevision = -1
    private val settling = ly.anoma.hex.own.Settling()
    private var waiting: Pair<List<Suggestion?>, String>? = null
    private var waitingEditor = -1
    private var waitingRevision = -1
    private var waitingGeneration = -1L
    private var waitingConnection: Any? = null
    private val showWaiting = Runnable { settle() }
    /** Shows what waits. When the text went on without saying so, nothing old stays on show. */
    private fun settle() {
        val pending = waiting ?: return
        waiting = null; removeCallbacks(showWaiting)
        if (waitingEditor != ime.editorSession || waitingConnection !== ime.currentInputConnection || ime.engine.secure) return showSuggestions(emptyList(), "")
        if (waitingRevision == ime.engine.editRevision && waitingGeneration == ime.engine.choiceRevision) showSuggestions(pending.first, pending.second)
        else showSuggestions(emptyList(), "")
    }
    private val dividers = List(2) { View(context) }
    private var offered = arrayOfNulls<String>(3)
    private var displayedSlots:List<Suggestion?> = emptyList()
    private val expandedKey=toolButton(R.drawable.ic_own_down,R.string.expanded_suggestions,barIcon){
        if(host.expandedShowing)host.backInMenu()
        else host.openExpanded(expandedLeading())
    }.apply{visibility=GONE}
    /** Actual still-bound chips lead the chooser. Emoji and older-word offers
     * retain their existing surfaces rather than becoming arbitrary picks. */
    private fun expandedLeading()=listOf(1,0,2).mapNotNull{i->
        val slot=displayedSlots.getOrNull(i)
        val action=actions[i]
        if(slot!=null&&slot.kind!=Suggestion.Kind.Emoji&&action!=null&&action.valid()&&slotViews[i].isShown)
            KeyboardEngine.ExpandedChoice(slot,action)else null
    }

    private val drawnNext=arrayOfNulls<KeyboardEngine.SlotAction>(Suggestion.SLOTS)
    private val actions = arrayOfNulls<KeyboardEngine.SlotAction>(3)
    private val refusable = BooleanArray(3)
    private val menuKey = TextView(context)
    // The tools in the hint's place while the strip has nothing else to show (Labs › Keyboard ›
    // Keyboard tools): emoji, paste, Hex's settings and undo of the last autocorrection.
    // Ours are more, and spread over the line (BarTools.kt).
    private val toolsRow = BarRow(context, BarTool.entries.associateWith { tool ->
        toolButton(tool.icon, tool.title, barIcon) { host.use(tool, ime) }
    }, if (host.paints.google) (cancelWidth / 2f - shift) / density else null)
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    // Labs › Keyboard › Keyboard tools between words: a key at the line's start that swaps the suggestions for the
    // tools and back. The tools stay until the suggestions change (typing, a pick, another field).
    // In our Hex the key is always there: otherwise it opens the Hex menu, and goes back a page while that is open.
    private val toolsKey = toolButton(R.drawable.ic_tools, R.string.keyboard_menu, barIcon) {
        when {
            choosing -> host.backInMenu()
            swapping -> { toolsPinned = !toolsPinned; update() }
            else -> host.openMenu()
        }
    }
    private val review = FrameLayout(context).apply {
        isFocusable = true; visibility = GONE
        setOnClickListener { host.flushRollover(); host.openGrammar() }
    }
    private val badge = TextView(context).apply {
        gravity = Gravity.CENTER; useInter(650); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        setTextColor(color(R.color.accent_ink))
        background = shape(color(R.color.accent), dp(12).toFloat())
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var issues = 0
    fun issueCount(number: Int) {
        if (number == issues) return
        issues = number
        badge.text = if (number > 9) "9+" else number.toString()
        review.contentDescription = context.getString(R.string.grammar_count, number)
        update()
    }
    private val toolsFace = ly.anoma.hex.own.VoiceFace(context, ly.anoma.hex.own.VoiceShape.Scallop, color(R.color.modifier))
    private val toolsBack = icon(R.drawable.ic_back).apply { alpha = 0f }
    private var swapping = false
    private var toolsPinned = false
    // Labs › Keyboard › Clipboard keys: Copy, Paste and Clipboard right beside the Hex key while the strip is idle.
    private val clipKeysRow = LinearLayout(context)
    private val clipCopy = toolButton(R.drawable.ic_copy, R.string.keyboard_tool_copy) { ime.copyField() }
    private val clipPaste = toolButton(R.drawable.ic_paste, R.string.keyboard_tool_paste) { ime.pasteClipboard() }
    private val clipHistory = toolButton(R.drawable.ic_clipboard, R.string.keyboard_menu_clipboard) { host.openClipboard() }
    // Undo dictation, in the slots' place after a dictation (iPhone Hex's chip).
    private val undoChip = TextView(context)
    private val undoBox = FrameLayout(context)
    private var undoing = false
    /** The hint line holds a dictation's note ("No speech heard", "Stopped at 10 minutes"), not the idle hint. */
    private var noting = false
    private val expireSpeechNote = Runnable { dismissSpeechNote() }

    // A speech failure must not keep the grammar badge and tools hidden after editing resumes.
    fun dismissSpeechNote(keepWithUndo: Boolean = false) {
        if (!noting || !idle || (keepWithUndo && undoing)) return
        removeCallbacks(expireSpeechNote)
        noting = false
        hint = ime.idleHint()
        if (!choosing) statusText.text = hint
        update()
    }

    // A dismissible line in the hint's place (Hex Preview's update): it goes for this field once typing starts.
    private val noticeRow = LinearLayout(context)
    private val noticeText = TextView(context)
    private val noticeClose = FrameLayout(context)
    private var notice: StripNotice? = null
    // Labs › Keyboard › Offer what I just copied: the text copied in the last minutes, once, until something is typed.
    private val copyRow = LinearLayout(context)
    /** The whole text, then what is inside it. */
    private val copyChips = List(3) { TextView(context) }
    private var copyParts = emptyList<ly.anoma.hex.own.Copied.Part>()
    /** The line holds nothing that was typed: next words at most, which a fresh copy goes before. */
    private var onlyNext = true
    private val copyClose = FrameLayout(context)
    private var copy: CopiedText? = null
    private val copyExpired = Runnable { update() }

    /** A new screenshot or copied picture, in the suggestions' place until something is typed. */
    private val pictureChip = PictureChip(context) { host.flushRollover(); ime.pictures.paste(it) }

    private val well = FrameLayout(context)
    // Same bounds as the strip. Keep the retiring glow below the actionable keys.
    internal val sceneExit = FrameLayout(context).apply {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    private val language = TextView(context)
    private val speech = TextView(context)
    private var slim = false
    /** Standard and Compact: the field is the whole strip. Radiance and Tide fill it; other scenes stay between the control faces. */
    private var glow = false
    private fun glows() = !idle && !floatingRecording() && !panel && (!slim || singleLine)
    private val singleLine get() = slim && !compact
    private var transcriptTail = ""
    private var compactWordsLook:ly.anoma.hex.own.CompactWordsLook?=null
    private var fallback = R.string.keyboard_recording

    /** Compact: the animation is as large as in Standard. The words, once there are any, stand in front of it and it steps back. */
    private fun showWords() {
        val selected=Moves.of(context).compactWords
        if(compactWordsLook!=selected){compactWordsLook=selected;CompactSpeechText.apply(speech,color(R.color.ink),color(R.color.keyboard),look=selected)}
        CompactSpeechText.update(speech,transcriptTail,selected)
        val back = CompactSpeechText.sceneAlpha(transcriptTail,scope)
        if (!floatingRecording() && scope.alpha != back) scope.animate().alpha(back).setDuration(220).start()
    }

    // The retiring scene lives in the host overlay, above the idle row, and uncovers it. A new take can interrupt the exit.
    private val scope = DotScopeView(context,idleRow.veil,keyboardPalette=true)
    private val panelState = ly.anoma.hex.own.PanelStatus(context).apply {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO // Announced by the live region on the strip.
        visibility = GONE
    }
    private val restore = ly.anoma.hex.own.panelAction(context, R.string.voice_restore).apply {
        setPadding(dp(6),0,dp(6),0)
        setAutoSizeTextTypeUniformWithConfiguration(11,14,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        visibility = GONE
    }
    private var panel = false
    private var minimized = false
    /** Hide keys sits beside Cancel. A minimized transcript has Restore there, and a password needs its keys. */
    private var collapsing = false
    private fun collapses() = !idle && !floatingRecording() && !compact && !(panel && minimized) && !ime.engine.secure && !ime.instructing
    /** The light goes out as the keyboard slides away, and is back if it stays after all. */
    internal fun light(on: Boolean) { if (floatingRecording()) return; scope.animate().alpha(if (on) 1f else 0f).setDuration(80).start() }
    fun panel(show: Boolean, minimized: Boolean = false) {
        panel = show && !floatingRecording()
        this.minimized = minimized
        if (glow != glows() || collapsing != collapses()) placeVoiceControls()
        well.background?.alpha = if (panel || glow) 0 else 255
        panelState.processing(panel && finishing)
        panelState.visibility = if (panel) VISIBLE else GONE
        panelState.layoutParams = LayoutParams(-1,-1).apply {
            if (minimized) {
                marginStart = dp(108)
            }
        }
        scope.visibility = if (panel || floatingRecording()) INVISIBLE else VISIBLE
        restore.visibility = if (panel && minimized && !finishing) VISIBLE else GONE
        if (restore.visibility == VISIBLE) {
            restore.requestFocus()
            restore.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }
    private val cancelKey = FrameLayout(context)
    private val hexKey = FrameLayout(context)
    private val hexFace = View(context)
    private val cancelFace = View(context)
    private val collapseKey = FrameLayout(context)
    private val collapseFace = View(context)
    private val finishShape = ly.anoma.hex.own.VoiceFace(context, ly.anoma.hex.own.VoiceShape.Round,
        androidx.core.graphics.ColorUtils.setAlphaComponent(color(R.color.modifier), 0))
    private val mark = ImageView(context)
    private val buddyMic = ly.anoma.hex.own.BuddyMicrophoneView(context)
    private val check = ly.anoma.hex.own.FinishIcon(context)

    private var idle = true
    private var renderedIdle = true
    private var floating = FloatingPresentation.Hidden
    private fun idleMicReplaced() = idle && (floating.replaces(idle)||ly.anoma.hex.own.AnywhereLink.keyboardExternalControls)
    private fun floatingRecording() = !idle && floating.replaces(idle)
    private fun ordinaryRowVisible() = idle || floatingRecording()
    // Keep an existing native push-to-talk gesture attached to its own button through its release.
    val interactingMic get() = tracking || held

    /** Only the matching, attached popup replaces native controls; disappearance restores the original route immediately. */
    fun externalControlsChanged(){if(idle){placeVoiceControls();update()}}
    fun floatingPresentation(next: FloatingPresentation) {
        if (next == floating) return
        val before = floating.replaces(idle)
        floating = next
        if (before == floating.replaces(idle)) return
        placeVoiceControls()
        if (idle) { update(); return }
        showIdle(false)
        recordingSurface()
        update()
    }
    private fun recordingSurface() {
        val own = floatingRecording()
        sceneExit.visibility = if (own) GONE else VISIBLE
        if (own) {
            reveal?.cancel(); reveal = null
            scope.suspendDrawing()
            panelState.processing(false); panelState.visibility = GONE
            restore.visibility = GONE
            check.processing(false); check.visibility = GONE
        } else {
            check.visibility = if (idle) GONE else VISIBLE
            check.processing(finishing)
            if (!idle && !panel) scope.run(finishing)
        }
        updateBuddyMic()
    }
    /** Labs › Keyboard › Hex key on the left, as [placeHexKey] last laid the strip out. */
    private var hexKeyLeft = false
    private var reveal: ValueAnimator? = null
    private val holdHint = context.getString(R.string.keyboard_hint_hold)
    var hint = holdHint
        private set
    /** The Hex menu replaces the keys. */
    var choosing = false
    val recording get() = !idle
    // Keep the composing draft in place on the initial press as well as on release.
    fun onFinishControl(x: Float, y: Float) = recording && hexKey.isShown &&
        x >= hexKey.x && x < hexKey.x + hexKey.width && y >= hexKey.y && y < hexKey.y + hexKey.height

    // The Hex key: a tap dictates (✓ then finishes), a still hold of 350 ms is push to talk, and
    // a slide of 10 dp opens the menu, as on iPhone. It stays mounted while it turns into ✓, so
    // a hold's own finger-up finishes the dictation it started.
    private var finishing = false
    private var startedAsCheck = false
    private var allowStartAfter = 0L
    private var held = false
    private var tracking = false
    private var originX = 0f
    private var originY = 0f
    private val slide = 10 * density
    private val hold = Runnable { if (tracking) held = ime.beginSpeech() }
    /** ✓ held: the recording becomes an instruction for the text. A press that began as the microphone's is push to talk. */
    private val change = Runnable {
        if (!tracking || !startedAsCheck || !recording || finishing) return@Runnable
        tracking = false; hexKey.isPressed = false
        ly.anoma.hex.keyboard.ButtonFeel.hold(context)
        ime.finishAsChange()
    }

    init {
        // Everything centres on the line Gboard's toolbar icons sit on, a little above the middle.
        setPadding(0, 0, 0, (stripHeight - 2 * centre).coerceAtLeast(0))
        clipChildren = false

        statusText.apply {
            useInter(500); setTextColor(quiet); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, dp(4), 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setOnClickListener { if (choosing) host.backInMenu() }
        }
        toolsKey.visibility = GONE
        toolsKey.addView(toolsBack, LayoutParams(dp(barIcon), dp(barIcon), Gravity.CENTER))
        if (pixel) {
            toolsKey.getChildAt(0).background = toolsFace
            toolsKey.getChildAt(0).layoutParams = LayoutParams(face, face, Gravity.CENTER)
            for (i in 0 until toolsKey.childCount) toolsKey.getChildAt(i).translationX = shift
        }
        idleRow.keep = { if (toolsKey.visibility == VISIBLE) toolsKey.width else 0 }
        idleRow.addView(toolsKey, LinearLayout.LayoutParams(if (pixel) cancelWidth else dp(44), -1))
        review.addView(badge, LayoutParams(dp(28), dp(24), Gravity.CENTER))
        idleRow.addView(review, LinearLayout.LayoutParams(dp(44), -1))
        idleRow.addView(statusText, LinearLayout.LayoutParams(0, -1, 1f))
        noticeText.apply {
            // Two lines when it must, shrinking from 14 dp down to 10 only as far as it must, as a dictation's note beside
            // the ↶ chip does: "Swipe typing isn’t available in Nederlands yet" names its language even at 360 dp.
            useInter(500); setTextColor(ink); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false; setLineSpacing(0f, 0.85f)
            setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_DIP)
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, dp(4), 0); isFocusable = true
            setOnClickListener { notice?.let { notice = null; update(); it.tap() } }
        }
        noticeClose.apply {
            isFocusable = true
            addView(icon(R.drawable.ic_cancel), LayoutParams(dp(16), dp(16), Gravity.CENTER))
            setOnClickListener { notice?.let { notice = null; update(); it.dismiss() } }
        }
        noticeRow.addView(noticeText, LinearLayout.LayoutParams(0, -1, 1f))
        noticeRow.addView(noticeClose, LinearLayout.LayoutParams(dp(40), -1))
        noticeRow.visibility = GONE
        idleRow.addView(noticeRow, LinearLayout.LayoutParams(0, -1, 1f))
        for (i in 0..2) {
            if (i > 0) slotRow.addView(dividers[i - 1].apply { setBackgroundColor(color(R.color.rule)) },
                LinearLayout.LayoutParams(StripText.dividerPixels(density),dp(20)).apply { gravity = Gravity.CENTER_VERTICAL })
            words[i].apply {
                useInter(450); gravity = Gravity.CENTER; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_DIP,stripTypography.nominal)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
                setPadding(dp(stripTypography.spacing),0,dp(stripTypography.spacing),0);importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            slotViews[i].apply {
                isFocusable = true
                setOnClickListener {
                    if (waiting != null) { settle(); return@setOnClickListener }
                    val original = choice()
                    host.flushRollover()
                    original?.pick?.invoke()
                }
                // A tap is still the exact captured editor action. A hold merely lifts
                // the visual chip; only release on its labeled target changes feedback.
                // TalkBack's long click opens the same explicit choices without a drag.
                setOnLongClickListener {
                    isHapticFeedbackEnabled = ime.feedback.haptics
                    startFeedback()
                }
                addView(words[i],LayoutParams(LayoutParams.WRAP_CONTENT,px(stripTypography.labelHeight(stripHeight/density)),Gravity.CENTER))
            }
            slotRow.addView(slotViews[i], LinearLayout.LayoutParams(0, -1, 1f))
        }
        idleRow.addView(slotRow, LinearLayout.LayoutParams(0, -1, 1f))
        idleRow.addView(expandedKey,LinearLayout.LayoutParams(dp(StripText.EXPANDED_WIDTH),-1))
        inlineArea.visibility = GONE
        idleRow.addView(inlineArea, LinearLayout.LayoutParams(0, -1, 1f))
        toolsRow.visibility = GONE
        idleRow.addView(toolsRow, LinearLayout.LayoutParams(0, -1, 1f))
        undoBox.apply {
            undoChip.apply {
                text = context.getString(R.string.keyboard_undo); contentDescription = context.getString(R.string.keyboard_undo_dictation); useInter(500); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); setTextColor(ink)
                gravity = Gravity.CENTER; includeFontPadding = false; isFocusable = true
                background = shape(key, dp(30)/2f)
                val undoMark = context.getDrawable(host.paints.icon(R.drawable.ic_undo))?.mutate()
                val markWidth = undoMark?.intrinsicWidth?.coerceAtLeast(0) ?: dp(16)
                val spacing = ConcentricPill.labeled(dp(30), markWidth, dp(12))
                minimumWidth = markWidth + 2 * dp(13)
                setPaddingRelative(spacing.leading, 0, spacing.trailing, 0)
                compoundDrawablePadding = dp(6)
                setCompoundDrawablesRelativeWithIntrinsicBounds(undoMark?.apply {
                    setTint(ink)
                }, null, null, null)
                setOnClickListener { host.flushRollover(); ime.engine.undoDictation() }
            }
            addView(undoChip, LayoutParams(LayoutParams.WRAP_CONTENT, dp(30), Gravity.CENTER))
            visibility = GONE
        }
        idleRow.addView(undoBox, LinearLayout.LayoutParams(0, -1, 1f))
        copyChips.forEachIndexed { i, chip -> chip.apply {
            useInter(500); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); setTextColor(ink)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL or Gravity.START; includeFontPadding = false; isFocusable = true
            // As tall as the line to the finger, a pill to the eye.
            fun capsule(fill: Int) = android.graphics.drawable.LayerDrawable(arrayOf(shape(fill, dp(32)/2f))).apply {
                setLayerHeight(0, dp(32)); setLayerGravity(0, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)
            }
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), capsule(color(R.color.pressed)))
                addState(intArrayOf(), capsule(key))
            }
            val spacing = ConcentricPill.labeled(dp(32), dp(16), dp(12))
            setPaddingRelative(spacing.leading, 0, spacing.trailing, 0)
            compoundDrawablePadding = dp(6)
            setOnClickListener {
                host.flushRollover()
                val part = copyParts.getOrNull(i)
                copy?.let { ClipboardHistory.offered(it.copiedAt); copy = null; if (part != null) ime.pasteCopied(part.text); update() }
            }
        } }
        copyClose.apply {
            isFocusable = true; contentDescription = context.getString(R.string.keyboard_note_dismiss)
            addView(icon(R.drawable.ic_cancel), LayoutParams(dp(16), dp(16), Gravity.CENTER))
            setOnClickListener { copy?.let { ClipboardHistory.offered(it.copiedAt); copy = null; update() } }
        }
        copyRow.gravity = Gravity.CENTER_VERTICAL
        copyChips.forEach { copyRow.addView(it, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(4) }) }
        copyRow.addView(copyClose, LinearLayout.LayoutParams(dp(40), -1))
        copyRow.visibility = GONE
        idleRow.addView(copyRow, LinearLayout.LayoutParams(0, -1, 1f))
        pictureChip.visibility = GONE
        idleRow.addView(pictureChip, LinearLayout.LayoutParams(0, -1, 1f))
        menuKey.apply {
            useInter(550); gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); setTextColor(ink)
            setOnClickListener { host.flushRollover(); if (choosing) host.closeMenu() else host.openMenu() }
            setPadding(dp(8), 0, dp(8), 0); isFocusable = true; minimumWidth = dp(40)
        }
        idleRow.addView(menuKey, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, -1))
        if (compact) menuKey.visibility = GONE
        clipKeysRow.gravity = Gravity.CENTER_VERTICAL
        listOf(clipCopy, clipPaste, clipHistory).forEach { clipKeysRow.addView(it, LinearLayout.LayoutParams(dp(36), -1)) }
        clipKeysRow.visibility = GONE
        idleRow.addView(clipKeysRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, -1))
        idleRow.addView(buddyRest,LinearLayout.LayoutParams(dp(if(landscape)36 else 44),-1))
        if(!compact)look.knobPalette.colors?.let{idleRow.background=ly.anoma.hex.own.KnobDisplay(it,density)}
        addView(idleRow, LayoutParams(-1, -1))

        well.background = shape(color(R.color.sheet), pill / 2f)
        well.clipToOutline = true
        language.apply {
            gravity = Gravity.CENTER
            setTextColor(color(R.color.accent_ink))
            background = shape(color(R.color.accent), dp(14) * 1f)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
        }
        speech.apply {
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(color(R.color.ink))
            useInter(500)
            isSingleLine = true
            includeFontPadding = false
            ellipsize = android.text.TextUtils.TruncateAt.START
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        }
        well.addView(language, LayoutParams(dp(46), dp(28), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = dp(5) })
        well.addView(speech, LayoutParams(-1, -1).apply { marginStart = dp(60); marginEnd = dp(60) })
        well.addView(panelState, LayoutParams(-1,-1))
        well.addView(scope, 0, LayoutParams(-1, -1))
        // Announce the state from the well, which stays visible when the waveform stops.
        well.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        well.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        addView(well, LayoutParams(-1, pill, Gravity.CENTER_VERTICAL))
        addView(sceneExit, LayoutParams(-1, -1))
        addView(restore, LayoutParams(-1, dp(48), Gravity.CENTER_VERTICAL))
        restore.setOnClickListener { host.restoreTranscript() }

        cancelKey.apply {
            contentDescription = context.getString(R.string.keyboard_cancel_dictation); isFocusable = true
            setTag(R.id.own_felt, true) // Dictation has cues of its own.
            voiceClick { cancelTake() }
            cancelFace.isDuplicateParentStateEnabled = true
            cancelFace.background = ly.anoma.hex.own.VoiceFace(context, ly.anoma.hex.own.VoiceShape.Scallop, color(R.color.modifier))
            addView(cancelFace, LayoutParams(face, face, Gravity.CENTER))
            addView(icon(R.drawable.ic_cancel), glyph(R.drawable.ic_cancel))
        }
        addView(cancelKey, LayoutParams(cancelWidth, -1))
        collapseKey.apply {
            contentDescription = context.getString(R.string.own_hide_keys); isFocusable = true; visibility = GONE
            collapseFace.isDuplicateParentStateEnabled = true
            collapseFace.background = ly.anoma.hex.own.VoiceFace(context, ly.anoma.hex.own.VoiceShape.Round, key)
            val round = px(ly.anoma.hex.own.VoiceFace.ROUND)
            addView(collapseFace, LayoutParams(round, round, Gravity.CENTER))
            addView(icon(R.drawable.ic_own_collapse), glyph(R.drawable.ic_own_collapse))
            voiceClick { ime.collapseKeys(stays = true) }
        }
        addView(collapseKey, LayoutParams(collapseWidth, -1))

        hexKey.apply {
            isFocusable = true
            hexFace.isDuplicateParentStateEnabled = true
            hexFace.background = finishShape
            addView(hexFace, LayoutParams(face, face, Gravity.CENTER))
            mark.setImageResource(if (pixel||look.phoneIcons) host.paints.icon(R.drawable.ic_own_dictate) else R.drawable.hex_mark)
            mark.imageTintList = ColorStateList.valueOf(ink)
            val size = px(if (pixel||look.phoneIcons) look.voiceIcon(R.drawable.ic_own_dictate) else KeyboardMetrics.MARK)
            addView(mark, LayoutParams(size, size, Gravity.CENTER))
            check.setImageResource(host.paints.icon(R.drawable.ic_check)); check.imageTintList = ColorStateList.valueOf(ink)
            addView(check, glyph(R.drawable.ic_check))
            addView(buddyMic, LayoutParams(face,face,Gravity.CENTER))
            setTag(R.id.own_felt, true)
            setOnClickListener { ime.toggleSpeech() }
            // For TalkBack: touches are ours.
            setOnLongClickListener { (recording && !finishing).also { if (it) ime.finishAsChange() } }
            setOnTouchListener { v, e -> hexTouch(v, e) }
        }
        addView(hexKey, LayoutParams(hexWidth, -1))
        placeHexKey()
        showIdle(true)
    }

    /** The idle mic follows the keyboard preference. Recording always puts Cancel on
     * the left and Finish on the right, with the same targets during transcription. */
    fun placeHexKey() {
        val left = ime.feedback.hexKeyLeft
        hexKeyLeft = left
        placeVoiceControls()
        val params = clipKeysRow.layoutParams
        idleRow.removeView(clipKeysRow)
        if (left) idleRow.addView(clipKeysRow, 0, params) else idleRow.addView(clipKeysRow, params)
        // Keep the companion at the far end of the actual free row; the independently placed mic keeps its target.
        val perchParams=buddyRest.layoutParams;idleRow.removeView(buddyRest);idleRow.addView(buddyRest,perchParams)
    }
    internal fun companionUnavailable(){companionSuppressed=true;buddyRest.visibility=GONE}
    internal fun companionCell():View?=buddyRest.takeIf{it.visibility==VISIBLE&&idleRow.isShown&&it.width>0&&it.height>0&&idle}

    /** Keep the optional mascot mic on the same real target as Finish, including its centre inset. */
    private fun idleVoiceWidth() = if (pixel || look.buddyMicActive) cancelWidth else hexWidth

    private fun placeVoiceControls() {
        val left = idle && hexKeyLeft
        val idleHex = if (floating.replaces(idle)) 0 else idleVoiceWidth()
        val hex = if (idle) idleHex else cancelWidth
        idleRow.layoutParams = (idleRow.layoutParams as LayoutParams).apply {
            marginStart = side + if (hexKeyLeft) idleHex else 0
            marginEnd = side + if (hexKeyLeft) 0 else idleHex
        }
        // Tide and Radiance run across the bar under the controls, with no separate sheet
        // flashing behind any scene. Preserve the transcript layouts.
        glow = glows()
        scope.open = glow
        collapsing = collapses()
        collapseKey.visibility = if (collapsing) VISIBLE else GONE
        scope.between(this, if (collapsing) collapseFace else cancelFace, hexFace)
        collapseKey.layoutParams = LayoutParams(collapseWidth, -1, Gravity.START).apply { marginStart = side + cancelWidth }
        well.background?.alpha = if (panel || glow) 0 else 255
        well.layoutParams = (well.layoutParams as LayoutParams).apply {
            // The field is taller than its controls and reaches past them, so both corners stay visible.
            height = if (glow) -1 else pill
            marginStart = if (glow) px(FIELD) else side + cancelWidth + if (collapsing) collapseWidth else dp(4)
            marginEnd = if (glow) px(FIELD) else side + cancelWidth + dp(4)
        }
        well.clipToOutline = !glow
        // In a field that runs behind the controls the words keep clear of them. Elsewhere the field already does.
        if (singleLine) speech.layoutParams = LayoutParams(-1, -1).apply {
            marginStart = if (glow) side + cancelWidth + collapseWidth - px(FIELD) + dp(4) else dp(14)
            marginEnd = if (glow) side + cancelWidth - px(FIELD) + dp(4) else dp(14)
        }
        dressControls()
        restore.layoutParams = LayoutParams(dp(104), dp(48), Gravity.CENTER_VERTICAL or Gravity.START)
            .apply { marginStart = side + cancelWidth }
        cancelKey.layoutParams = LayoutParams(cancelWidth, -1, Gravity.START).apply { marginStart = side }
        hexKey.layoutParams = LayoutParams(hex, -1, if (left) Gravity.START else Gravity.END).apply {
            if (left) marginStart = side else marginEnd = side
        }
        micVisibility()
    }

    /** Recording gives the faces their shapes and places in every layout. The touch targets keep their outer edges, so a
     * held key keeps its finger. */
    private fun dressControls() {
        val modifier = color(R.color.modifier)
        when {
            !idle -> finishShape.become(ly.anoma.hex.own.VoiceShape.Square, modifier, ly.anoma.hex.own.VoiceFace.STRONG)
            pixel -> finishShape.become(ly.anoma.hex.own.VoiceShape.Scallop, modifier)
            Themes.gboard(context) -> finishShape.become(ly.anoma.hex.own.VoiceShape.Round, key)
            else -> finishShape.become(ly.anoma.hex.own.VoiceShape.Round, androidx.core.graphics.ColorUtils.setAlphaComponent(modifier, 0))
        }
        for (i in 0 until cancelKey.childCount) cancelKey.getChildAt(i).translationX = shift
        val inset = when { idle && !pixel && !look.buddyMicActive -> 0f; idle && hexKeyLeft -> shift; else -> -shift }
        for (i in 0 until hexKey.childCount) hexKey.getChildAt(i).translationX = inset
        val size = if (landscape) .82f else 1f
        for (face in listOf(cancelFace, collapseFace, hexFace, buddyMic)) { face.scaleX = size; face.scaleY = size }
    }

    private var lastCancelX = -1
    private var cancelUntil = 0L
    private fun cancelTake() {
        lastCancelX = cancelKey.left
        cancelUntil = android.os.SystemClock.uptimeMillis() + 300L
        ime.cancelSpeech()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // The menu (or a previous take) can replace × between the two taps.
        if (event.actionMasked == MotionEvent.ACTION_DOWN && event.eventTime < cancelUntil &&
            event.x >= lastCancelX && event.x < lastCancelX + cancelWidth) return true
        // What the light still hides can't be pressed.
        if (event.actionMasked == MotionEvent.ACTION_DOWN && idleRow.veil.active && idle && (idleMicReplaced() || event.x < hexKey.left)) return true
        return super.dispatchTouchEvent(event)
    }

    private fun hexTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (finishing || idle && e.eventTime < allowStartAfter) {
                    tracking = false; held = false; return true
                }
                startedAsCheck = recording
                // The same press tint responds on contact. Release confirms, sliding off cancels.
                if (!startedAsCheck) host.flushRollover()
                held = false; tracking = true; originX = e.x; originY = e.y
                v.drawableHotspotChanged(e.x, e.y); v.isPressed = true
                if (!recording) postDelayed(hold, 350)
                else postDelayed(change, android.view.ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (tracking) {
                if (recording) {
                    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                    if (e.x < -slop || e.x > v.width + slop || e.y < -slop || e.y > v.height + slop) {
                        tracking = false; v.isPressed = false; removeCallbacks(change)
                    }
                } else if (!held && hypot(originX - e.x, originY - e.y) > slide) {
                    removeCallbacks(hold); host.openMenu()
                    tracking = false; v.isPressed = false
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(hold); removeCallbacks(change); v.isPressed = false
                if (held) ime.finishSpeech()
                else if (tracking && startedAsCheck == recording && !finishing) v.performClick()
                held = false; tracking = false
                host.refreshFloating()
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold); removeCallbacks(change)
                // A system touch cancellation relinquishes the held gesture, not the live recording.
                held = false; tracking = false; v.isPressed = false
                host.refreshFloating()
            }
        }
        return true
    }

    private var feedbackPopup:android.widget.PopupWindow?=null
    private fun dismissFeedbackMenu(){feedbackPopup?.let{if(it.isShowing)it.dismiss()};feedbackPopup=null}
    private fun feedbackMenu(anchor:View,action:KeyboardEngine.SlotAction,less:Boolean,valid:()->Boolean,commit:(Boolean)->Unit){
        dismissFeedbackMenu();if(!valid()||!anchor.isAttachedToWindow)return
        val screen=context.getSystemService(android.view.WindowManager::class.java)?.let{it.safeDisplay(context,host)}?:return
        val bounds=screen.bounds;val bars=screen.insets
        val left=bounds.left+bars.left+dp(6);val right=bounds.right-bars.right-dp(6);val top=bounds.top+bars.top+dp(6);val bottom=bounds.bottom-bars.bottom-dp(6)
        if(right-left<dp(120)||bottom-top<dp(90))return
        val width=minOf(dp(308),right-left)
        lateinit var window:android.widget.PopupWindow
        val body=LinearLayout(context).apply{
            orientation=LinearLayout.VERTICAL;setPadding(dp(8),dp(8),dp(8),dp(8));background=shape(key,dp(22).toFloat())
            addView(TextView(context).apply{useInter(650);text=action.text;setTextColor(ink);setTextSize(TypedValue.COMPLEX_UNIT_SP,16f);maxLines=2;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.CENTER;setPadding(dp(10),dp(8),dp(10),dp(8))},LinearLayout.LayoutParams(-1,-2))
            fun choice(label:Int,clicked:()->Unit){addView(TextView(context).apply{
                useInter(550);text=context.getString(label);setTextColor(ink);setTextSize(TypedValue.COMPLEX_UNIT_SP,14f);gravity=Gravity.CENTER_VERTICAL;minHeight=dp(48)
                setPadding(dp(14),dp(8),dp(14),dp(8));background=pressable(Color.TRANSPARENT);isFocusable=true
                setOnClickListener{dismissFeedbackMenu();if(valid())clicked()}
            },LinearLayout.LayoutParams(-1,-2))}
            if(less)choice(R.string.suggestion_feedback_title){commit(true)}
            choice(R.string.suggestion_feedback_never){commit(false)}
            choice(R.string.home_cancel){}
        }
        body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        val height=body.measuredHeight.coerceAtMost(bottom-top)
        val scroll=android.widget.ScrollView(context).apply{background=shape(key,dp(22).toFloat());addView(body);isFillViewport=true}
        window=android.widget.PopupWindow(scroll,width,height,true).apply{
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));isOutsideTouchable=true;inputMethodMode=android.widget.PopupWindow.INPUT_METHOD_NOT_NEEDED
            elevation=dp(6).toFloat();setIsLaidOutInScreen(true);setIsClippedToScreen(true);animationStyle=0
            setOnDismissListener{if(feedbackPopup===this)feedbackPopup=null}
        }
        val at=IntArray(2);anchor.getLocationOnScreen(at)
        val x=(at[0]+anchor.width/2-width/2).coerceIn(left,right-width)
        val y=(at[1]-height-dp(8)).coerceIn(top,bottom-height)
        feedbackPopup=window
        try{window.showAtLocation(host,Gravity.TOP or Gravity.LEFT,x,y)}catch(_:RuntimeException){dismissFeedbackMenu()}
    }

    /** The slots left to right, as placed ([Suggestion.place], [SteadyStrip]): with what was typed among
     * them, typed in quotes on the left then the fix (in a chip) or the likeliest word in the middle;
     * otherwise the likeliest word in the middle and the next on the left, as Gboard and iPhone place
     * them. The emoji always keeps the last slot (Labs › Keyboard › Emoji suggestions). */
    fun suggestions(slots: List<Suggestion?>, token: String = "") {
        val moves = ly.anoma.hex.own.Moves.of(context)
        if (shownEditor != ime.editorSession) settling.forget()
        val wait = settling.after(ime.engine.editRevision, moves.wordPause.toLong(), SystemClock.uptimeMillis())
        // Never for another field, an offer to correct an older word, a swipe or somebody who has the words read aloud. An empty
        // strip has nothing to keep still, and one that is to be empty makes way for the tools.
        if (moves.wordsWait && wait > 0 && shownEditor == ime.editorSession && !ime.engine.secure && ime.engine.wordOffer == null && !ime.engine.swiping &&
            offered.any { it != null } && slots.any { it != null } &&
            context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled != true) {
            waitingEditor = ime.editorSession
            waitingRevision = ime.engine.editRevision
            waitingGeneration = ime.engine.choiceRevision
            waitingConnection = ime.currentInputConnection
            waiting = slots to token
            removeCallbacks(showWaiting); postDelayed(showWaiting, wait)
        } else showSuggestions(slots, token)
    }
    private fun showSuggestions(slots: List<Suggestion?>, token: String) {
        if(shownEditor!=ime.editorSession||shownRevision!=ime.engine.editRevision||ime.engine.secure){slotViews.forEach{it.cancelFeedback()};dismissFeedbackMenu()}
        waiting = null; removeCallbacks(showWaiting)
        // Android may post the actual click after ACTION_UP. Hold the visible
        // choices through that click, then apply only a still-current update.
        if (slotViews.any { it.locked } && token == shownToken && shownEditor == ime.editorSession &&
            shownRevision == ime.engine.editRevision && !ime.engine.secure) {
            deferred = Deferred(slots,token,ime.editorSession,ime.engine.editRevision,
                ime.engine.choiceRevision,ime.currentInputConnection,ime.engine.wordOffer)
            return
        }
        deferred = null
        shownToken = token
        shownEditor = ime.editorSession
        shownRevision = ime.engine.editRevision
        // Typing or swiping started: the suggestions (a swipe's word so far) matter more than the notice, which comes
        // back in the next field.
        if (slots.any { it?.kind == Suggestion.Kind.Typed } || ime.engine.swiping) { notice = null; ime.pictures.done() }
        val shown = List(Suggestion.SLOTS) { slots.getOrNull(it) }
        displayedSlots=shown
        // Other words for one the cursor was put in are no typing either.
        onlyNext = ime.engine.wordOffer == null && shown.all { it == null || it.kind == Suggestion.Kind.Next } && !ime.engine.swiping
        val next = Array(Suggestion.SLOTS) { shown[it]?.text }
        // New suggestions (a letter typed, a word picked, another field) bring them back from the tools key's swap.
        if (!next.contentEquals(offered)) toolsPinned = false
        offered = next
        drawnNext.fill(null)
        for (i in actions.indices) actions[i] = next[i]?.let { ime.engine.bindSuggestion(it, i + 1,shown[i]) }
        wordMotion.before()
        for (i in 0..2) {
            val slot = shown[i]
            val s = slot?.text.orEmpty()
            val typed = slot?.kind == Suggestion.Kind.Typed
            val fix = slot?.kind == Suggestion.Kind.Fix
            val emoji = slot?.kind == Suggestion.Kind.Emoji
            refusable[i] = slot != null && !typed && !emoji && ' ' !in s
            // As in Gboard: no quotes and no chip. The word in the middle is bold, and a line under each says which of its
            // letters are the ones typed so far.
            val same = if (slot == null || typed || emoji) 0 else suggestionLayout.begunWith(s, token)
            val insert = ime.engine.wordOffer?.spelling == "" && s.isNotEmpty()
            this.words[i].text = if (insert) "+ $s" else if (same == 0) s else android.text.SpannableString(s).apply {
                setSpan(android.text.style.UnderlineSpan(), 0, same, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            this.words[i].useInter(if (i == 1 && !emoji) 700 else 450)
            slotViews[i].contentDescription = when {
                s.isEmpty() -> null
                insert -> context.getString(R.string.middle_insert, s)
                typed -> context.getString(R.string.keyboard_keep, s)
                fix -> context.getString(R.string.keyboard_correction, s)
                emoji -> context.getString(R.string.keyboard_suggest_emoji, s)
                else -> context.getString(R.string.keyboard_suggest, s)
            }
            slotViews[i].isEnabled = s.isNotEmpty()
            slotViews[i].isLongClickable=refusable[i]&&!ime.engine.secure
        }
        // A divider only between two filled slots.
        val filled = (0..2).map { words[it].text.isNotEmpty() }
        dividers[0].visibility = if (!filled[0] || !filled[1]) INVISIBLE else VISIBLE
        dividers[1].visibility = if (!filled[1] || !filled[2]) INVISIBLE else VISIBLE
        suggestionLayout.weigh()
        wordMotion.after()
        update()
    }
    /** A waiting/reranked list that never reached a frame does not become an incumbent.
     * Nor can the tools, dictation, password manager or a stale editor's chip leave one behind. */
    fun drawnNextWords():List<String>{
        if(!onlyNext||shownToken.isNotEmpty()||!slotRow.isShown||windowVisibility!=VISIBLE||
            shownEditor!=ime.editorSession||shownRevision!=ime.engine.editRevision||ime.engine.secure)return emptyList()
        return listOf(1,0,2).mapNotNull{i->
            drawnNext[i]?.takeIf{it===actions[i]&&it.valid()&&slotViews[i].isShown&&slotViews[i].isEnabled}?.text
        }
    }
    /** Whether [view] is one of the suggestions. */
    fun suggests(view: View) = slotViews.any { it === view }
    /** Undo dictation shows in the slots' place, or goes. */
    fun undo(shown: Boolean) { undoing = shown; update() }
    /** The notice showing now, if any. */
    val shownNotice get() = notice
    /** Shows [notice] (or none) in the hint's place until typing starts, a tap or its ✕. */
    // A child in the existing strip, above its contents. Never reserve a suggestion or resize the row.
    private var updateDot: View? = null
    private var updateAvailable = false
    fun updateOffer(offer: StripNotice?) {
        updateAvailable = offer != null
        if (offer == null) { updateDot?.visibility = GONE; updateDot?.setOnClickListener(null); return }
        val left = context.getSharedPreferences("own-updates", 0).getInt("corner", 0) == 1
        val dot = updateDot ?: FrameLayout(context).apply {
            isFocusable = true
            addView(View(context).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(color(R.color.accent))
                    setStroke(dp(1), color(R.color.page))
                }
            }, LayoutParams(dp(9), dp(9), Gravity.CENTER))
        }.also { updateDot = it; addView(it) }
        dot.layoutParams = LayoutParams(dp(19), dp(19), Gravity.TOP or if (left) Gravity.LEFT else Gravity.RIGHT)
        dot.contentDescription = offer.text
        dot.setOnClickListener { if (idle && !ime.engine.secure) offer.tap() }
        dot.visibility = if (idle && !choosing) VISIBLE else GONE
    }

    fun notice(notice: StripNotice?) {
        this.notice = notice
        noticeText.text = notice?.text; noticeText.contentDescription = notice?.text
        noticeClose.contentDescription = notice?.dismissLabel
        update()
    }
    /** Android's inline autofill suggestions in the slots' place: the service's own views, in its
     * order, which Hex lays out and never reads. [unpinned] scroll and [pinned] stay at their edge.
     * Two empty lists bring the slots and their words back; a note or notice still has the line to
     * itself, and the chips return after it. */
    fun inlineSuggestions(unpinned: List<View>, pinned: List<View>) {
        inlineArea.show(unpinned, pinned, autofillRoom)
        update()
    }
    /** What the two buttons leave between them, in pixels. */
    val autofillRoom: Int get() {
        val whole = if (width > 0) width else resources.displayMetrics.widthPixels
        val lead = if (ime.feedback.keyboardTools && !compact) (if (pixel) cancelWidth else dp(44)) else 0
        // Without the tools button the menu's ⋯ stands beside the chips.
        val menu = if (lead == 0 && !compact) dp(44) else 0
        // Keep the system's chip capacity conservative even while the actual strip gains room: a rejected or hidden
        // popup can restore its mic immediately, and existing pinned logins must still fit without a new OS request.
        return whole - 2 * side - lead - menu - idleVoiceWidth()
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
        super.onSizeChanged(w,h,oldw,oldh)
        if(oldw>0&&oldh>0&&(w!=oldw||h!=oldh)){slotViews.forEach{it.cancelFeedback()};dismissFeedbackMenu()}
        if(w!=oldw&&w>0&&look.typingBuddy!=ly.anoma.hex.own.TypingBuddy.Off)post{if(isAttachedToWindow)update()}
    }
    fun update() {
        val normal=ordinaryRowVisible()
        updateDot?.visibility = if (idle && updateAvailable && !choosing) VISIBLE else GONE
        // A dictation's note wins over the notice (Hex Preview's update line), which returns with the idle hint:
        // after typing, a tap or the next dictation.
        val spoken = idle && !choosing && noting
        val noted = idle && !choosing && notice != null && !spoken
        val undo = idle && !choosing && undoing && !noted
        // The service's own chips take the slots' place while it has any, and the strip shows nothing
        // else beside them.
        val picture = if (idle && !choosing && !spoken && !noted && !undo && !compact && !ime.engine.secure) ime.pictures.offer() else null
        pictureChip.show(picture)
        val chips = idle && !choosing && !spoken && !noted && !undo && picture == null &&
            inlineArea.filled
        // Typing uses up the copy that was offered, as a tap or its ✕ does; next words only stand back for it.
        if (!onlyNext) copy?.let { ClipboardHistory.offered(it.copiedAt) }
        val fresh = JustCopied.offer(enabled = ime.feedback.offerCopied, history = ime.feedback.clipboardHistory,
            busy = !idle || choosing || spoken || chips || undo || noted || picture != null || !onlyNext,
            secure = { ime.engine.secure }, fresh = { ClipboardHistory.fresh(context) })
        val line = normal && !choosing && !spoken && picture == null && !chips && !undo && !noted && fresh == null && offered.any { it != null }
        val swap = line && ime.feedback.toolsBetweenWords && ime.feedback.keyboardTools && !ime.engine.secure && !compact
        val pinned = swap && toolsPinned
        val show = line && !pinned
        if(!show){slotViews.forEach{it.cancelFeedback()};dismissFeedbackMenu()}
        val busy = !normal || choosing || spoken || show || chips || undo || noted || picture != null || (idle && hint != holdHint)
        showCopy(fresh)
        val tools = if (fresh != null) emptyList() else KeyboardTools.tools(enabled = ime.feedback.keyboardTools,
            busy = busy, secure = { ime.engine.secure },
            emoji = { !compact && ime.engine.emojiAvailable }, canUndo = { ime.engine.canUndoAutocorrection },
            clipboard = { ime.hasClipboard() }, history = { ime.feedback.clipboardHistory })
            // The strip without keys has no page for the clipboard history (it opens the Hex menu's page).
            .filter { !compact || it != StripTool.Clipboard }
        // Labs › Keyboard › Clipboard keys: only beside the hint, suggestions or Undo dictation, never doubling Keyboard
        // tools or the copy chip, nor squeezing a note, a notice or the password manager's chips; the strip without keys
        // has none.
        val clipKeys = ClipboardKeys.keys(enabled = ime.feedback.clipboardKeys && !compact && !show,
            free = normal && !choosing && !spoken && !noted && !chips && picture == null && tools.isEmpty() && fresh == null,
            secure = { ime.engine.secure }, history = { ime.feedback.clipboardHistory })
        clipKeysRow.visibility = if (clipKeys.isNotEmpty()) VISIBLE else GONE
        clipCopy.visibility = if (ClipKey.Copy in clipKeys) VISIBLE else GONE
        clipPaste.visibility = if (ClipKey.Paste in clipKeys) VISIBLE else GONE
        clipHistory.visibility = if (ClipKey.Clipboard in clipKeys) VISIBLE else GONE
        review.appear(issues > 0 && idle && !choosing && !spoken && !chips && !noted &&
            picture == null && fresh == null && clipKeys.isEmpty() && ime.engine.grammarAllowed)
        noticeRow.appear(noted)
        undoBox.appear(undo)
        // A note that came with text ("Stopped at 10 minutes") shares the line with Undo, which then takes only its width,
        // and the menu key shrinks to ⋯ as it does beside suggestions, so the note isn't cut short.
        val shared = undo && spoken
        (undoBox.layoutParams as LinearLayout.LayoutParams).apply {
            if ((weight == 0f) != shared) { width = if (shared) LinearLayout.LayoutParams.WRAP_CONTENT else 0; weight = if (shared) 0f else 1f; undoBox.layoutParams = this }
        }
        // Beside a note, Undo is its ↶ alone, named for TalkBack, so the note can be read whole (on two lines if it
        // needs them) at 360 dp and large text; once the note goes, the chip has its words again.
        val look = undoLook(shared)
        if (undoChip.text.isEmpty() == look.label) {
            undoChip.text = if (look.label) context.getString(R.string.keyboard_undo) else ""
            undoChip.compoundDrawablePadding = if (look.label) dp(6) else 0
            val mark = undoChip.compoundDrawablesRelative[0]?.bounds?.width() ?: dp(16)
            val spacing = ConcentricPill.labeled(dp(30), mark, dp(12))
            // Icon-only mode remains centred in the existing touch width.
            undoChip.setPaddingRelative(if (look.label) spacing.leading else dp(13), 0,
                if (look.label) spacing.trailing else dp(13), 0)
        }
        if (statusText.maxLines != look.noteLines) {
            // Two lines of 14 dp fit the strip's 44 dp only set close together, and Chinese's taller lines only a little
            // smaller: the note shrinks, down to 10 dp, only as far as it must. In dp as the strip's other words.
            statusText.maxLines = look.noteLines
            statusText.includeFontPadding = look.noteLines == 1
            statusText.setLineSpacing(0f, if (look.noteLines == 1) 1f else 0.85f)
            if (look.noteLines == 1) {
                statusText.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                statusText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            } else statusText.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_DIP)
        }
        inlineArea.visibility = if (chips) VISIBLE else GONE
        val wide=if(width>0)width else dp(resources.configuration.screenWidthDp)
        val lead=ime.feedback.keyboardTools&&!compact
        // The companion inherits a slot, never eats a microphone, autofill or essential tool
        // target. Narrow/one-handed/large-type strips get a smaller cell; if unavailable the
        // existing controls win. A reserved cell is measured, not painted over the suggestions.
        val voiceRoom=if(floating.replaces(idle))0 else idleVoiceWidth()
        // Use the toolbar's current pin, rather than whether suggestions have
        // appeared, so an ordinary first letter keeps the same mascot home.
        val menuRoom=if(compact||lead&&!toolsPinned)0 else dp(62)
        val leadRoom=if(!lead)0 else if(pixel)cancelWidth else dp(44)
        val expand=!compact&&ime.feedback.expandedSuggestions&&((show&&ime.engine.expandedAllowed())||host.expandedShowing)
        expandedKey.visibility=if(expand)VISIBLE else GONE
        expandedKey.isEnabled=expand&&(host.expandedShowing||expandedLeading().isNotEmpty())
        expandedKey.alpha=if(expandedKey.isEnabled)1f else .4f
        expandedKey.contentDescription=context.getString(if(host.expandedShowing)R.string.expanded_suggestions_back else R.string.expanded_suggestions)
        val controlRoom=2*side+voiceRoom+leadRoom+if(expand)dp(StripText.EXPANDED_WIDTH)else 0
        val ordinaryRoom=wide-controlRoom-menuRoom-dp(135)
        val wanted=dp(when{landscape->36;wide>=dp(380)->48;wide>=dp(320)->44;else->34})
        val minCell=dp(28)
        // Clipboard buttons and the grammar review button never share the same
        // row. If the configured controls leave enough room, reserve one stable
        // width for both idle and suggested words. On a particularly narrow
        // keyboard, use the smaller currently free cell or yield to real tools.
        val extraRoom=dp(clipKeys.size*36)+if(review.visibility==VISIBLE)dp(42)else 0
        val configuredRoom=maxOf(if(ime.feedback.clipboardKeys)dp(108)else 0,if(ime.engine.grammarAllowed)dp(42)else 0)
        val steadyRoom=ordinaryRoom-configuredRoom
        val availableRoom=(ordinaryRoom-extraRoom).coerceAtLeast(0)
        val cell=minOf(wanted,if(steadyRoom>=minCell)minOf(steadyRoom,availableRoom)else availableRoom)
        val companion=!companionSuppressed&&idle&&!compact&&!choosing&&!spoken&&!chips&&!undo&&!noted&&picture==null&&fresh==null&&
            wide>=dp(260)&&cell>=minCell&&this.look.typingBuddy!=ly.anoma.hex.own.TypingBuddy.Off&&!this.look.buddyMicActive&&ime.engine.companionField()
        if(companion&&buddyRest.layoutParams.width!=cell)buddyRest.layoutParams=buddyRest.layoutParams.apply{width=cell}
        buddyRest.visibility=if(companion)VISIBLE else GONE
        toolsKey.visibility = if (lead) VISIBLE else GONE
        swapping = swap
        val private = ly.anoma.hex.own.PrivateTyping.on(context)
        // The four squares open the menu. While the key only changes the line, it shows which line comes next.
        val glyph = when {
            pinned -> R.drawable.ic_own_show_words
            private -> R.drawable.ic_own_private
            swap -> R.drawable.ic_own_show_tools
            else -> R.drawable.ic_tools
        }
        if (glyph != toolsGlyph) {
            toolsGlyph = glyph
            (icon(toolsKey) as ImageView).setImageResource(host.paints.icon(glyph))
        }
        icon(toolsKey).turnInto(toolsBack, choosing)
        toolsKey.contentDescription = context.getString(when {
            choosing -> R.string.own_back
            pinned -> R.string.keyboard_tools_hide
            swap -> R.string.keyboard_tools_show
            else -> R.string.keyboard_menu
        })
        slotRow.appear(show)
        if(expand){expandedKey.isEnabled=host.expandedShowing||expandedLeading().isNotEmpty();expandedKey.alpha=if(expandedKey.isEnabled)1f else .4f}
        if (tools.isNotEmpty()) toolsRow.show(BarTool.now(ime, compact))
        toolsRow.appear(tools.isNotEmpty())
        statusText.appear(idle && !show && !chips && (!undo || spoken) && !noted && picture == null && tools.isEmpty() && fresh == null)
        statusText.setTextColor(if (choosing) ink else quiet)
        menuKey.visibility = if (compact && !choosing || lead && (!swap || show)) GONE else VISIBLE
        menuKey.text = context.getString(when {
            choosing -> R.string.keyboard_menu_done
            show || shared || chips || clipKeys.isNotEmpty() -> R.string.keyboard_menu_more
            else -> R.string.keyboard_menu_open
        })
        dressPage()
        menuKey.contentDescription = context.getString(if (choosing) R.string.keyboard_menu_done else R.string.keyboard_menu)
    }
    /** The copy chip shows [fresh] (or goes), and goes by itself once the copy is no longer fresh. */
    private fun showCopy(fresh: CopiedText?) {
        if (fresh != copy) {
            removeCallbacks(copyExpired)
            copy = fresh
            if (fresh != null) {
                copyParts = ly.anoma.hex.own.Copied.parts(fresh.text)
                copyChips.forEachIndexed { i, chip ->
                    val part = copyParts.getOrNull(i)
                    chip.visibility = if (part == null) GONE else VISIBLE
                    if (part == null) return@forEachIndexed
                    // A link reads without what every link starts with.
                    val label = JustCopied.label(part.text).let {
                        if (part.kind == ly.anoma.hex.own.Copied.Kind.Link) it.replace(Regex("^(https?://)?(www\\.)?"), "") else it
                    }
                    chip.text = label
                    chip.contentDescription = context.getString(R.string.keyboard_paste_copied, label)
                    chip.setCompoundDrawablesRelative(context.getDrawable(host.paints.icon(part.kind.icon))?.mutate()?.apply {
                        setTint(ink); setBounds(0, 0, dp(16), dp(16))
                    }, null, null, null)
                }
                postDelayed(copyExpired, (fresh.copiedAt + JustCopied.FRESH_MS - System.currentTimeMillis()).coerceAtLeast(0) + 1)
            }
        }
        copyRow.appear(fresh != null)
    }
    /** The menu opened: the hint line shows its page's title and goes back a page when tapped. */
    fun menuOpened() { statusText.isClickable = true }
    fun menuClosed() { statusText.isClickable = false; menuKey.text = context.getString(R.string.keyboard_menu_open); statusText.text = hint }
    fun title(text: String) { statusText.text = text; dressPage() }
    /** A page's line as Gboard's: a larger title after a round back key, and over Text editing no Hex key. */
    private fun dressPage() {
        if (statusText.maxLines == 1) statusText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (choosing) 17f else 14f)
        if (choosing != roundBack) {
            roundBack = choosing
            if (!pixel) toolsKey.getChildAt(0).background = pressable(if (choosing) key else android.graphics.Color.TRANSPARENT)
        }
        micVisibility()
    }
    private fun micVisibility() {
        hexKey.visibility = when {
            floatingRecording() || idleMicReplaced() -> GONE
            !idle -> VISIBLE
            choosing && statusText.text == context.getString(R.string.own_edit) -> INVISIBLE
            else -> VISIBLE
        }
        updateBuddyMic()
    }
    private fun updateBuddyMic(){
        val phase=if(idle)SpeechPhase.Idle else if(finishing)SpeechPhase.Transcribing else SpeechPhase.Listening
        val decorated=buddyMic.present(phase,look.buddyMicActive&&hexKey.visibility==VISIBLE&&!idleMicReplaced()&&!floatingRecording()&&ime.engine.companionField())
        mark.visibility=if(idle&&!decorated)VISIBLE else GONE
        check.visibility=if(!idle&&!floatingRecording()&&!decorated)VISIBLE else GONE
    }
    internal fun buddyKey(){buddyMic.typed()}
    private var roundBack = false
    /** What the tools key shows: the menu, the mask of private typing, or the line it changes to. */
    private var toolsGlyph = R.drawable.ic_tools

    /** Shows [phase]'s strip; [note] says [hint] is a dictation's note. The caller has already closed the menu if
     * dictation is running. */
    fun status(phase: SpeechPhase, hint: String, menuVisible: Boolean, note: Boolean = false) {
        this.hint = hint
        removeCallbacks(expireSpeechNote)
        noting = note && phase == SpeechPhase.Idle
        if (noting) {
            val accessibility = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
            val timeout = accessibility?.getRecommendedTimeoutMillis(3500, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT) ?: 3500
            postDelayed(expireSpeechNote, timeout.toLong())
        }
        val wasIdle = renderedIdle
        if (phase == SpeechPhase.Opening || (wasIdle && phase != SpeechPhase.Idle)) scope.clear()
        idle = phase == SpeechPhase.Idle
        updateDot?.visibility = if (idle && updateAvailable && !menuVisible && !choosing) VISIBLE else GONE
        val processing = phase == SpeechPhase.Transcribing
        finishing = processing
        if (idle && !wasIdle) allowStartAfter = android.os.SystemClock.uptimeMillis() + 220L
        hexKey.isClickable = !processing
        hexKey.isEnabled = !processing
        if (!menuVisible) { statusText.isClickable = false; menuKey.text = context.getString(R.string.keyboard_menu_open); statusText.text = hint }
        if (!idle) {
            if (wasIdle || phase == SpeechPhase.Opening) {
                slim = Moves.of(context).slimVoice
                val selected = if (ime.nextEnglish == true) "en" else ime.recordingLanguage.code
                language.text = selected.ifBlank { "Auto" }.uppercase().take(4)
                if (singleLine) {
                    transcriptTail = ""
                    // A soft edge in the keyboard's colour keeps the words clear of whatever moves behind them.
                    compactWordsLook=Moves.of(context).compactWords
                    CompactSpeechText.apply(speech,color(R.color.ink),color(R.color.keyboard),look=compactWordsLook!!)
                }
            }
            language.visibility = if (slim && !singleLine) VISIBLE else GONE
            speech.visibility = if (slim) VISIBLE else GONE
            if (singleLine) {
                fallback = when (phase) {
                    SpeechPhase.Opening -> R.string.own_voice_wait
                    SpeechPhase.Transcribing -> R.string.keyboard_transcribing
                    else -> R.string.keyboard_recording
                }
                scope.layoutParams = LayoutParams(-1, -1)
                showWords()
            } else {
                val keepText = processing && slim && speech.text.isNotEmpty() &&
                    speech.text != context.getString(R.string.own_voice_wait) && speech.text != context.getString(R.string.own_voice_heard)
                scope.layoutParams = if (!slim) LayoutParams(-1, -1) else
                    LayoutParams(dp(46), -1, Gravity.END).apply {
                        marginStart = dp(6)
                        marginEnd = dp(6)
                    }
                if (processing && !keepText) speech.text = ""
                else if (!processing && (phase != SpeechPhase.Listening || wasIdle || speech.text.isEmpty() ||
                    speech.text == context.getString(R.string.own_voice_wait))) {
                    speech.setText(if (phase == SpeechPhase.Opening) R.string.own_voice_wait else R.string.own_voice_heard)
                }
            }
        } else {
            transcriptTail = ""
            scope.animate().cancel(); scope.alpha = 1f
            if (!wasIdle) slim = false
            speech.text = ""
        }
        if (idle && !wasIdle && floating != FloatingPresentation.Recording) scope.dismiss(this)
        if (idle != wasIdle) { placeVoiceControls(); showIdle(idle) }
        // Keep the transcript mounted. Only the disabled Finish button shows progress.
        check.visibility = if (idle || floatingRecording()) GONE else VISIBLE
        check.processing(processing && !floatingRecording())
        hexKey.contentDescription = context.getString(when {
            idle -> R.string.keyboard_hex
            processing && (panel || singleLine) -> R.string.keyboard_transcribing
            processing -> R.string.h4x_finishing
            else -> R.string.keyboard_finish_dictation
        })
        // Set just after the bar shows, so the live region announces it.
        val state = context.getString(when {
            singleLine -> fallback
            !processing -> R.string.keyboard_recording
            panel -> R.string.keyboard_transcribing
            else -> R.string.h4x_finishing
        })
        well.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        well.contentDescription = if (idle) null else state
        if (panel && phase == SpeechPhase.Opening) panelState.resetMotion()
        if (panel && processing) panel(true) else panelState.processing(false)
        if (idle) scope.clear()
        if (idle) panel(false)
        scope.visibility = if (panel || floatingRecording()) INVISIBLE else VISIBLE
        recordingSurface()
    }
    /** Before [status]: this phase's hint and whether it is idle, so the caller can close the menu first. */
    fun prepare(phase: SpeechPhase, hint: String) { this.hint = hint; idle = phase == SpeechPhase.Idle }
    fun clearTranscript() {
        transcriptTail = ""
        if (singleLine && recording) showWords() else transcript("")
    }

    fun transcript(text: String): Boolean {
        if (singleLine && recording) {
            if (text.isNotBlank()) {
                transcriptTail = CompactSpeechText.tail(text)
                showWords()
            }
        } else if (slim && (recording || finishing)) {
            speech.ellipsize = android.text.TextUtils.TruncateAt.START
            speech.text = text.takeLast(160).replace('\n', ' ')
        }
        return slim
    }
    fun completed() { if (!floatingRecording()) scope.completed(this) }
    fun setLevel(value: Float) {
        if (floatingRecording()) return
        buddyMic.level(value)
        if (panel) panelState.level(value) else scope.push(value)
    }

    /** Idle: suggestions and the Hex mark. Dictating: the mark is ✓ and the well grows out of it, leftwards. */
    private fun showIdle(idle: Boolean) {
        reveal?.cancel(); reveal = null
        // The tools button is there at once in Cancel's place. The light uncovers the rest of the row, or it fades in without one.
        idleRow.animate().cancel(); idleRow.alpha = 1f
        renderedIdle=idle
        idleRow.visibility = if (ordinaryRowVisible()) VISIBLE else GONE
        if (idle && scope.folding && toolsKey.visibility == VISIBLE && pixel) toolsFace.afterglow()
        if (idle && !scope.exiting && isShown) idleRow.fadeIn()
        mark.animate().cancel(); mark.alpha = 1f; mark.scaleX = 1f; mark.scaleY = 1f
        if (idle && isShown && ValueAnimator.areAnimatorsEnabled()) {
            mark.alpha = 0f; mark.scaleX = .7f; mark.scaleY = .7f
            mark.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
        }
        well.visibility = if (idle || floatingRecording()) GONE else VISIBLE
        cancelKey.visibility = if (idle || floatingRecording()) GONE else VISIBLE
        updateBuddyMic()
        dressControls()
        well.clipBounds = null
        cancelKey.alpha = 1f
        // Scenes open from the middle by themselves. A second reveal would cut them in half.
        if (idle || floatingRecording() || slim || !panel || !ValueAnimator.areAnimatorsEnabled()) return
        cancelKey.alpha = 0f
        reveal = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240; interpolator = DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                val w = well.width
                if (w > 0) well.clipBounds = Rect((w * (1 - f)).roundToInt(), 0, w, well.height)
                cancelKey.alpha = f
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (reveal === animation) { well.clipBounds = null; cancelKey.alpha = 1f; reveal = null }
                }
            })
            start()
        }
    }

    fun cancelGestures() {
        slotViews.forEach{it.cancelFeedback()};dismissFeedbackMenu()
        removeCallbacks(hold); removeCallbacks(change)
        held = false; tracking = false
        hexKey.isPressed = false
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(expireSpeechNote)
        removeCallbacks(copyExpired)
        removeCallbacks(showWaiting); waiting = null; waitingConnection = null; settling.forget(); deferred = null; shownToken = ""; wordMotion.stop()
        actions.fill(null)
        offered.fill(null)
        cancelGestures()
        reveal?.cancel(); reveal = null; well.clipBounds = null
        super.onDetachedFromWindow()
    }

    /** One of the strip's tools: its icon on the strip's line, with the cancel key's round press. */
    private fun toolButton(res: Int, label: Int, size: Int = 19, action: () -> Unit) = FrameLayout(context).apply {
        isFocusable = true; contentDescription = context.getString(label)
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = pressable(android.graphics.Color.TRANSPARENT) },
            LayoutParams(pill, pill, Gravity.CENTER))
        addView(ly.anoma.hex.own.ToolbarIcon(context, minOf(size, 17)).apply {
            setImageResource(host.paints.icon(res))
            imageTintList = ColorStateList.valueOf(ink)
        }, LayoutParams(dp(size), dp(size), Gravity.CENTER))
        setOnClickListener { host.flushRollover(); action() }
    }
    private fun icon(button: FrameLayout) = button.getChildAt(1)
    private fun glyph(res: Int) = px(look.voiceIcon(res)).let { LayoutParams(it, it, Gravity.CENTER) }
    private fun icon(res: Int) = ImageView(context).apply { setImageResource(host.paints.icon(res)); imageTintList = ColorStateList.valueOf(ink) }
    private fun shape(fill: Int, radius: Float) = GradientDrawable().apply { setColor(fill); cornerRadius = radius }
    private fun pressable(fill: Int) = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color(R.color.pressed)) })
        addState(intArrayOf(), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) })
    }

    private companion object {
        /** From the screen's edge to the scene's field, as in Gboard. */
        const val FIELD = 12.5f
    }
}

/** How Undo dictation looks beside the hint line: while a dictation's note shares the line ([shared]) the chip is its
 * ↶ alone and the note may take two lines; otherwise the chip says "Undo" and the line is one. */
internal data class UndoLook(val label: Boolean, val noteLines: Int)
internal fun undoLook(shared: Boolean) = if (shared) UndoLook(label = false, noteLines = 2) else UndoLook(label = true, noteLines = 1)
