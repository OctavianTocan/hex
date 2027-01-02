package ly.anoma.hex.keyboard

import androidx.core.view.WindowInsetsCompat
import ly.anoma.hex.compatInsets
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import ly.anoma.hex.R
import ly.anoma.hex.own.Backdrop
import ly.anoma.hex.own.BackgroundFrames
import ly.anoma.hex.own.BackgroundFrameClock
import ly.anoma.hex.own.BackgroundTouch
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.HandColumn
import ly.anoma.hex.own.LiveWords
import ly.anoma.hex.own.Loudness
import ly.anoma.hex.own.appear
import ly.anoma.hex.own.fadeIn
import ly.anoma.hex.own.use
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.typing.Suggestion

/** The keyboard's root view: the strip, then the keys or the Hex menu in their place. [compact] is Labs › Keyboard ›
 * Hardware keyboard: the strip alone, the keys left out, while a Bluetooth or USB keyboard is attached. */
internal class KeyboardView(context: Context, private val ime: HexKeyboard, val compact: Boolean = false) : LinearLayout(context), KeyboardSurface {
    /** Labs › Keyboard › Key colors as these keys were built: another choice builds a new view. */
    val paints = KeyPaints(context, ime.feedback.drawnKeyColor)
    private val hand = if (compact) null else HandColumn.of(context, paints)
    private var edges = Rect()
    /** The clear band above the first row that holds the round corners, 0 without them. It belongs to the app: it takes no
     * touch and no room from it ([HexKeyboard.onComputeInsets]). */
    val rise = ly.anoma.hex.own.Shoulders.rise(context)
    private val feedback = LetterFeedback(this, paints)
    /** The rows' height these keys were built at (Settings › Keyboard › Height, or Labs › Keyboard › Custom height,
     * on this screen). */
    private val size = KeySize.of(resources, ime.feedback.heightShare)
    private val strip = StripView(context, ime, this, compact)
    private val moves = ly.anoma.hex.own.Moves.of(context)
    private val edit = if (ly.anoma.hex.own.KeyLook(context).editing) ly.anoma.hex.own.EditingRow(context, ime) else null
    private val cursorUpdates = CursorUpdates()
    private val draft = DraftPreview(ime, this, cursorUpdates)
    private val phrases = InlinePredictions(this, ime, draft)
    private val keys = KeyPlaneView(context, ime, this, feedback, size)
    private val grammar = ly.anoma.hex.own.GrammarReview(ime, this, ime.grammarWorker, strip::issueCount, cursorUpdates)
    private val menu: SpeechMenu
    private var expanded:KeyboardEngine.ExpandedSession?=null
    internal val expandedShowing get()=expanded!=null

    private var phase = SpeechPhase.Idle
    private var floating: FloatingDictation? = null
    private var floatingPresentation = FloatingPresentation.Hidden
    internal val dictationOutcomeRoute get()=when {
        floatingPresentation!=FloatingPresentation.Hidden -> ly.anoma.hex.speech.SpeechOutcomeMetrics.Route.Floating
        moves.slimVoice -> ly.anoma.hex.speech.SpeechOutcomeMetrics.Route.Compact
        else -> ly.anoma.hex.speech.SpeechOutcomeMetrics.Route.Keyboard
    }
    private val floatingRecording get() = phase != SpeechPhase.Idle && floatingPresentation == FloatingPresentation.Recording
    private var lastSpeechWords = ""
    private var floatingOwnsRecordingSurface = false
    private fun floatingChanged(next: FloatingPresentation) {
        floatingPresentation = next
        strip.floatingPresentation(next)
        if (floatingOwnsRecordingSurface == floatingRecording) return
        floatingOwnsRecordingSurface = floatingRecording
        if (floatingRecording) {
            // The placed recorder owns the waveform and controls. Keep the ordinary suggestion/tools row.
            live.clear()
            strip.panel(false)
            if (moves.liveWords && lastSpeechWords.isNotBlank()) floating?.heard(lastSpeechWords)
        } else {
            if (isShown && isAttachedToWindow && phase != SpeechPhase.Idle &&
                session == ime.editorSession && input != null && input === ime.currentInputConnection) {
                // Recreate only the view, not the capture, when the popup is no longer available.
                strip.panel(panel)
                live.begin(full = !compact)
                if (moves.liveWords && lastSpeechWords.isNotBlank()) {
                    if (!strip.transcript(lastSpeechWords) && !cursor && !compact) live.heard(lastSpeechWords)
                }
                if (phase == SpeechPhase.Transcribing) live.think()
            }
        }
    }
    private fun floatStatus(next: SpeechPhase) {
        val anywhere=ly.anoma.hex.own.AnywhereLink
        val shared = anywhere.owns(ime) && next != SpeechPhase.Idle
        if (anywhere.keyboardExternalControls && next==SpeechPhase.Idle || !shared && (!moves.floatingVoice || anywhere.enabled)) { floating?.dismiss(); floating = null; return }
        val control = floating ?: FloatingDictation(this, ime, ::floatingChanged, global={anywhere.owns(ime)&&phase!=SpeechPhase.Idle}) {
            !choosing && !searchingEmoji && !asking && !strip.interactingMic && audioAttachment == null &&
                reading == null && meeting == null
        }.also { floating = it }
        control.status(next)
    }
    fun refreshFloating(){floatStatus(phase);strip.externalControlsChanged()}
    /** What is said, over the keys while it is said. */
    private val live = LiveWords(context, keys) { strip.panel(true, minimized = true) }
    private var panel = false
    private var cursor = false
    private var composeSpeech = false
    private var take = 0
    private var session = -1
    private var input: android.view.inputmethod.InputConnection? = null
    fun restoreTranscript() {
        if (floatingRecording || !panel || session != ime.editorSession || phase == SpeechPhase.Idle || phase == SpeechPhase.Transcribing) return
        strip.panel(true)
        live.restore()
    }
    private val voiceChanged = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        edit?.join(phase != SpeechPhase.Idle)
        background?.invalidateSelf()
        floatStatus(phase)
        if (phase != SpeechPhase.Idle) {
            if (!moves.liveWords) {
                lastSpeechWords = ""
                live.suppressWords()
                floating?.suppressWords()
                strip.clearTranscript()
            }
            if (!moves.liveWords || !moves.liveCursor || moves.expandedVoice || moves.slimVoice ||
                composeSpeech && !moves.liveCompose) {
                cursor = false
                draft.clear()
            }
        }
    }
    private var backgroundFrames:BackgroundFrames?=null
    private val sceneMotion=BackgroundTouch()
    private val sceneClock=BackgroundFrameClock()
    private var lastSceneTouch=0L
    private var lastSceneX=0f;private var lastSceneY=0f
    private fun touchScene(event:MotionEvent) {
        if(backgroundFrames!=null){
            val index=if(event.actionMasked==MotionEvent.ACTION_POINTER_DOWN)event.actionIndex else 0
            val x=event.getX(index);val y=event.getY(index);val at=event.eventTime
            val down=event.actionMasked==MotionEvent.ACTION_DOWN||event.actionMasked==MotionEvent.ACTION_POINTER_DOWN
            val moved=event.actionMasked==MotionEvent.ACTION_MOVE&&at-lastSceneTouch>=60&&
                (kotlin.math.abs(x-lastSceneX)+kotlin.math.abs(y-lastSceneY)>resources.displayMetrics.density*24f)
            if((down||moved)&&sceneMotion.touch(x,y,at)){lastSceneTouch=at;lastSceneX=x;lastSceneY=y;backgroundFrames?.touched(at)}
        }
    }
    override fun onWindowVisibilityChanged(visibility:Int){
        super.onWindowVisibilityChanged(visibility);backgroundFrames?.visibility(visibility==VISIBLE&&isShown)
        if (visibility != VISIBLE) { floating?.dismiss();keys.clearBuddy() } else floating?.status(phase)
    }
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        backgroundFrames?.visibility(isVisible)
        if (!isVisible) {floating?.dismiss();keys.clearBuddy()} else floating?.status(phase)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        backgroundFrames?.attach()
        keys.attachBuddy()
        context.getSharedPreferences("own.moves",0).registerOnSharedPreferenceChangeListener(voiceChanged)
    }
    override fun onDetachedFromWindow() {
        keys.detachBuddy()
        backgroundFrames?.detach()
        freeStrip()
        context.getSharedPreferences("own.moves",0).unregisterOnSharedPreferenceChangeListener(voiceChanged)
        grammar.reset()
        clearPreviews()
        clearTranscript()
        super.onDetachedFromWindow()
    }
    /** Where the key held for More characters was, so TalkBack's focus can go back to it. */
    private var heldAt: IntArray? = null

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        // On edge-to-edge IME windows the system draws its back and switcher buttons and the
        // gesture handle over the bottom of our window: 48 dp, which Android 14 and later report
        // as the caption bar inside systemBars (navigationBars alone is the 24 dp handle). Keys stay
        // above it. Where the window already ends above the navigation bar (Android 12) it is 0.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = this.compatInsets(insets).getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val now = Rect(bars.left, 0, bars.right, bars.bottom)
            if (edges != now) {
                edges = now; pad()
                // Insets can arrive inside the layout pass that sized the window without them (a new view after
                // a rotation): measure again after it, or the window keeps that height and clips the bottom row.
                post { requestLayout() }
            }
            insets
        }
        pad()
        background = Backdrop.of(context,sceneMotion,sceneClock,ime.engine::measureField).let { ground ->
            if (!compact && KeyLook(context).phoneRoundedTop) ly.anoma.hex.own.PhoneTop(ground,20*resources.displayMetrics.density)
            else if (rise == 0) ground else ly.anoma.hex.own.Shoulders(ground, rise) { edit?.takeIf { it.visibility == VISIBLE }?.shade }
        }
        val sceneLook = KeyLook(context)
        if (sceneLook.backgroundScene != ly.anoma.hex.own.BackgroundScene.Off && sceneLook.sceneStrength > 0 && !sceneLook.scenePaused) backgroundFrames = BackgroundFrames(this, sceneLook.backgroundScene, sceneLook.scenePaused,sceneClock)
        if (hand != null) { clipToPadding = false; addView(hand, LayoutParams(0, 0)) }
        if (edit != null) addView(edit, LayoutParams(-1, edit.rowHeight))
        addView(strip, LayoutParams(LayoutParams.MATCH_PARENT, strip.stripHeight))
        addView(keys, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (compact) keys.visibility = GONE
        menu = SpeechMenu(context, ime, grammar, strip::title, ::closeMenu) { use(it, ime) }.apply { visibility = GONE }
        addView(menu, LayoutParams(-1, keys.menuHeight))
        // It takes no room of its own: it is laid over the keys once they have their place.
        addView(live, LayoutParams(0, 0))
        status(SpeechPhase.Idle, if (compact) ime.feedback.hardwareShortcut.hint(context)
            else context.getString(R.string.keyboard_hint_hold))
    }

    internal fun buddyKey(){
        if(phase!=SpeechPhase.Idle||!ime.engine.companionField())return
        if(floatingPresentation==FloatingPresentation.Idle)floating?.buddyKey() else strip.buddyKey()
    }
    internal fun buddyPerch(out:Rect):Boolean {
        if(compact||phase!=SpeechPhase.Idle||choosing||asking||searchingEmoji||reading!=null||audioAttachment!=null||meeting!=null||keys.visibility!=VISIBLE)return false
        val cell=strip.companionCell()?:return false
        out.set(0,0,cell.width,cell.height);offsetDescendantRectToMyCoords(cell,out);return true
    }
    /** A companion and living background may share this large custom view.
     * Keep the source's approximately 30fps acting when a scene also moves,
     * leaving the ordinary immediate key-feedback path completely untouched. */
    internal fun companionCadence(delay:Long)=if(sceneClock.moving&&delay in 0L..20L)25L else delay
    internal fun companionUnavailable(){post{if(isAttachedToWindow)strip.companionUnavailable()}}
    override fun dispatchDraw(canvas:android.graphics.Canvas){super.dispatchDraw(canvas);keys.drawBuddy(canvas)}

    private fun pad() = setPadding(edges.left + (hand?.freeLeft ?: 0), rise, edges.right + (hand?.freeRight ?: 0), edges.bottom)
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed,l,t,r,b)
        if(keys.visibility==VISIBLE&&keys.width>0&&keys.height>0)sceneMotion.plane(keys.left.toFloat(),keys.top.toFloat(),keys.width.toFloat(),keys.height.toFloat())
        else sceneMotion.plane(0f,0f,0f,0f)
        backgroundFrames?.layout()
        floatStatus(phase)
        Loudness.hush(this)
        live.measure(MeasureSpec.makeMeasureSpec(keys.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(keys.height, MeasureSpec.EXACTLY))
        live.layout(keys.left, keys.top, keys.right, keys.bottom)
        hand?.place(r - l, rise, b - t - edges.bottom, edges.left, edges.right)
    }

    /** Whether these keys are still the size Settings asks for: a new height needs a new view. */
    fun sized(share: Float) = size.share == share
    fun colored(color: KeyColor) = paints.color == color

    /** What the finger is on outside the keys, felt once it lifts there, as the touch may still become a scroll. */
    private var waiting = false
    private var holds = false
    private var downX = 0f
    private var downY = 0f

    /** Everything that can be pressed is felt and heard as a key is: suggestions, the top bar, the pages. The keys and the
     * emoji see to themselves, and so does whatever is marked own_felt. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (sliding) return true
        if (ime.engine.exerciseField) {
            keys.exerciseTouch(event)
            return true
        }
        touchScene(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.y < keys.top) phrases.clear()
                if (ime.editorPreview.active && (strip.recording || event.y < keys.top) &&
                    !strip.onFinishControl(event.x - strip.x, event.y - strip.y)) ime.editorPreview.clear()
                waiting = false; downX = event.x; downY = event.y
                // The emoji grid makes new cells as it scrolls.
                if (keys.emojiOpen) Loudness.hush(keys)
                val found = pressable(this, event.x, event.y)
                if (found != null) { if (scrolls(found)) { waiting = true; holds = found.isLongClickable } else pressed(found) }
                else if (keys.onEmojiTab(event.x - keys.left, event.y - keys.top)) pressed(null)
            }
            // A second finger, while the first is still on the last letter.
            MotionEvent.ACTION_POINTER_DOWN -> {
                val at = event.actionIndex
                pressable(this, event.getX(at), event.getY(at))?.takeIf { !scrolls(it) }?.let(::pressed)
            }
            MotionEvent.ACTION_UP -> if (waiting) {
                waiting = false
                // A hold was felt already.
                if ((!holds || event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()) && kotlin.math.hypot(event.x - downX, event.y - downY) < ViewConfiguration.get(context).scaledTouchSlop) pressed(null)
            }
            MotionEvent.ACTION_CANCEL -> waiting = false
        }
        return super.dispatchTouchEvent(event)
    }
    private fun pressed(on: View?) = ButtonFeel.press(this, ime.feedback,
        if (on != null && strip.suggests(on)) ly.anoma.hex.own.Pressed.Word else ly.anoma.hex.own.Pressed.Button)
    private fun pressable(group: ViewGroup, x: Float, y: Float) = ButtonFeel.under(group, x, y, except = keys)
    private fun scrolls(view: View): Boolean {
        var at = view.parent as? View
        while (at != null && at !== this) {
            if (at.canScrollVertically(1) || at.canScrollVertically(-1) || at.canScrollHorizontally(1) || at.canScrollHorizontally(-1)) return true
            at = at.parent as? View
        }
        return false
    }

    override fun showPage(page: KeyboardPage) {
        keys.showPage(page)
        resizeMenu()
        // What TalkBack names the keyboard as it appears, as Gboard's "English (US) (QWERTY)".
        val title = context.getString(R.string.keyboard_pane, page.language.label)
        if (accessibilityPaneTitle != title) accessibilityPaneTitle = title
    }
    private val resting = Runnable {
        if (ime.engine.exerciseField || !isShown || !ime.isInputViewShown || ime.engine.checkingWord || ime.engine.wordOffer != null || phase != SpeechPhase.Idle || strip.choosing ||
            keys.emojiOpen || asking || menu.visibility == VISIBLE || !moves.phrases || !moves.idlePredictions) return@Runnable
        phrases.atRest()
    }
    fun predictAtRest() {
        removeCallbacks(resting)
        if (moves.phrases && moves.idlePredictions && !ime.engine.checkingWord && ime.engine.wordOffer == null) postDelayed(resting, 80L)
    }
    override fun drawnNextWords()=if(isShown&&ime.isInputViewShown&&!ime.engine.exerciseField)strip.drawnNextWords()else emptyList()
    override fun shown(slots: List<Suggestion?>, typed: String) {
        if(expanded?.valid?.invoke()==false)closeMenu(configure=false)
        if (ime.engine.exerciseField) return phrases.clear()
        if (meeting != null && typed.isNotEmpty()) freeStrip() // Somebody types on.
        strip.suggestions(slots, typed)
        checkGrammar(suggestionRefresh = true)
        if (strip.recording || strip.choosing || asking || keys.emojiOpen || ime.engine.revisiting || ime.engine.checkingWord || ime.engine.wordOffer != null) return phrases.clear()
        if (typed.isEmpty()) {
            if (slots.any { it?.kind == Suggestion.Kind.Next } ||
                moves.phrases && moves.idlePredictions) phrases.schedule()
            else { phrases.clear(); predictAtRest() }
            return
        }
        // Inline completion follows the ranked center even when a secondary
        // alternative is displayed to its left.
        val word = listOfNotNull(slots.getOrNull(1),slots.getOrNull(0),slots.getOrNull(2)).firstOrNull {
            it.kind in setOf(Suggestion.Kind.Word, Suggestion.Kind.Fix) && it.text.length > typed.length &&
                it.text.startsWith(typed, ignoreCase = true)
        }
        phrases.completion(typed, word?.text?.drop(typed.length).orEmpty())
    }
    // A restart can bind the surface before Android marks it visible.
    override val correctionAllowed get() = phase == SpeechPhase.Idle && !strip.choosing && !asking && !keys.emojiOpen
    override fun pauseIdlePrediction() {
        removeCallbacks(resting)
        if (phase == SpeechPhase.Idle) phrases.clear()
    }
    override fun resumeIdlePrediction() = predictAtRest()
    override val composingPreview get() = ime.editorPreview.active
    override fun beforePredictionKey(letter: String?) = phrases.beforeKey(letter)
    override fun acceptPrediction() = !strip.recording && !strip.choosing && !asking && !keys.emojiOpen && phrases.acceptSpace()
    override fun spellingFixes(start: Int, word: String) = grammar.fixesAt(start, word)
    override fun keepSpelling(start: Int, word: String) {
        val language = grammar.keepAt(start, word) ?: return
        post { ime.offerSpelling(word, language) }
    }
    override fun acceptedSpelling(word: String, fix: String) = grammar.accepted(word, fix) {
        post { ime.askAlways(word, fix) }
    }
    override fun clearEditFeedback() {
        clearPreviews()
        strip.dismissSpeechNote()
    }
    fun clearPreviews() { removeCallbacks(resting); phrases.clear(); draft.clear() }
    fun anchor(info: android.view.inputmethod.CursorAnchorInfo?) {
        draft.position(info)
        grammar.anchor(info)
    }
    fun stopGrammar() = grammar.cancel()
    private fun checkGrammar(suggestionRefresh: Boolean = false) {
        if (menu.visibility == VISIBLE && menu.reviewing) grammar.highlight()
        else if (!strip.recording && !strip.choosing && !asking && !keys.emojiOpen && !ime.voiceEdit.working) grammar.schedule(suggestionRefresh)
        else grammar.cancel()
    }
    fun newGrammarField() {
        if (audioAttachment != null) freeStrip()
        phrases.newField()
        // Search owns the letter keys until it is explicitly closed, even on a restart.
        closeEmoji(); dropAsk()
        if (menu.visibility == VISIBLE && menu.usesDraft) closeMenu(configure = false)
        grammar.reset()
    }

    override fun undoDictation(shown: Boolean) = strip.undo(shown)
    override fun nextLetter(letter: Char?) = keys.next.show(letter)
    private var sliding = false
    /** The keyboard slides out below the screen before the small voice bar comes. False if it is on its way already. */
    fun slideAway(then: () -> Unit) {
        if (sliding) return
        if (!isShown || height == 0 || !android.animation.ValueAnimator.areAnimatorsEnabled()) return then()
        sliding = true
        strip.light(false)
        animate().translationY(height.toFloat()).setDuration(220)
            .setInterpolator(android.view.animation.PathInterpolator(.3f, 0f, .8f, .15f)).withEndAction(then).start()
    }
    /** And in again from there. */
    fun slideIn(then: () -> Unit) {
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return then()
        alpha = 0f
        doOnPreDraw {
            translationY = height.toFloat(); alpha = 1f
            animate().translationY(0f).setDuration(280)
                .setInterpolator(android.view.animation.PathInterpolator(.05f, .7f, .1f, 1f)).withEndAction(then).start()
        }
    }
    /** A field that opens during a slide gets a keyboard that stands still. */
    fun stand() {
        if (!sliding) return
        sliding = false
        animate().cancel(); translationY = 0f; strip.light(true)
    }
    override fun toolsChanged() { strip.update(); floatStatus(phase) }
    fun updateOffer(offer: StripNotice?) {
        if (ly.anoma.hex.BuildConfig.BUILD_TYPE == "own") strip.updateOffer(offer) else strip.notice(offer)
    }
    fun notice(notice: StripNotice?) = strip.notice(notice)
    /** The strip's notice showing now, if any. */
    val shownNotice get() = strip.shownNotice
    /** Android's inline autofill suggestions (the service's own views) in the strip's word slots. */
    fun inlineSuggestions(unpinned: List<View>, pinned: List<View>) =
        strip.inlineSuggestions(unpinned, pinned)
    /** How wide their row is, in pixels. */
    val autofillRoom get() = strip.autofillRoom

    /** A dictation is running, and no page opens over it. */
    val talking get() = strip.recording
    /** Emoji in place of the strip and the keys, the window's height unchanged (Gboard's panel
     * replaces its toolbar too); ABC brings both back. Never in the strip without keys, which has no page for it. */
    fun openEmoji() {
        freeStrip()
        if (asking) return // The line takes words. Its own instruction can ask for emoji.
        if (compact || strip.recording) return
        grammar.cancel(); clearPreviews(); edit?.visibility = GONE
        closeMenu(); ime.engine.clearForDictation()
        strip.visibility = GONE; keys.openEmoji(strip.stripHeight); keys.fadeIn()
    }
    /** Labs › Keyboard › Emoji search is open: Back leaves it. */
    val searchingEmoji get() = keys.emojiOpen && keys.searching || asking
    fun closeEmoji() {
        if (!keys.emojiOpen) return
        edit?.reset(); keys.closeEmoji(); keys.fadeIn(); strip.appear(); strip.update()
    }
    /** The menu takes the keys' height for the page, the number row included: opening it never resizes. */
    private fun resizeMenu() {
        val params = menu.layoutParams ?: return
        if (params.height == keys.menuHeight) return
        params.height = keys.menuHeight
        menu.layoutParams = params
    }
    fun openMenu() = showMenu(false)
    /** Inside the same IME window. Capture the old action before opening and
     * close without reconfiguring the engine before making an explicit choice. */
    fun openExpanded(leading:List<KeyboardEngine.ExpandedChoice>){
        if(compact||strip.recording||asking||strip.choosing||keys.emojiOpen)return
        val choice=ime.engine.openExpanded(leading)?:return
        showMenu(false)
        if(menu.visibility!=VISIBLE||!choice.valid()){if(menu.visibility==VISIBLE)closeMenu(configure=false);return}
        expanded=choice
        menu.expandedPage(choice.choices){selected->
            if(expanded!==choice)return@expandedPage
            closeMenu(configure=false)
            choice.pick(selected)
        }
        strip.update()
    }
    // A hardware strip stays short during checks. Expand only on an explicit review tap.
    private fun showMenu(review: Boolean) {
        if ((compact && !review) || strip.recording) return
        expanded=null
        dropAsk(); freeStrip()
        grammar.cancel(); clearPreviews(); closeEmoji()
        resizeMenu()
        keys.visibility = GONE; menu.appear()
        strip.choosing = true; strip.menuOpened(); menu.home(); strip.update()
    }
    fun postReview():Boolean {showMenu(true);if(menu.visibility!=VISIBLE)return false;menu.postReview();return true}
    fun postUpdated(){if(menu.visibility==VISIBLE)menu.postUpdated()}
    fun openLanguageMenu() { openMenu(); menu.language() }
    /** The strip's Clipboard tool: the menu's Clipboard page, which going back closes. */
    fun openClipboard(direct: Boolean = true) { openMenu(); if (menu.visibility == VISIBLE) menu.clipboardPage(direct) }
    fun openEditing(direct: Boolean = true) { if (ime.engine.secure) return; openMenu(); if (menu.visibility == VISIBLE) menu.editPage(direct) }
    fun openGrammar(direct: Boolean = true) { ime.voiceEdit.stop(); showMenu(true); if (menu.visibility == VISIBLE) menu.grammarPage(direct) }
    fun openRewriting(direct: Boolean = true) { ime.voiceEdit.stop(); openMenu(); if (menu.visibility == VISIBLE) menu.rewritePage(direct) }
    /** Somebody typed or said what to change on the page above, or nothing after all ([what] null). */
    fun rewriteAsked(kept: ly.anoma.hex.own.Written?, versions: List<String>, what: String?) {
        openRewriting(); if (menu.visibility == VISIBLE) menu.rewriteAsked(kept, versions, what)
    }
    private var reading: Pair<ly.anoma.hex.own.ReadAloud, ReadBar>? = null
    /** Reads the selection or the field aloud, in the strip's place. */
    fun readAloud() {
        if (compact || strip.recording || asking) return
        freeStrip()
        val text = when (val found = ime.engine.readable()) {
            is ly.anoma.hex.own.Readable.Text -> found.text
            else -> return android.widget.Toast.makeText(context, if (found == ly.anoma.hex.own.Readable.Empty) R.string.read_nothing
                else R.string.read_select, android.widget.Toast.LENGTH_LONG).show()
        }
        closeEmoji(); clearPreviews()
        lateinit var read: ly.anoma.hex.own.ReadAloud
        val bar = ReadBar(context, stop = ::freeStrip) { if (read.state == ly.anoma.hex.own.ReadAloud.State.Paused) read.resume() else read.pause() }
        read = ly.anoma.hex.own.ReadAloud(context, text, ime.engine.writes ?: java.util.Locale.getDefault().language, tell = { now ->
            if (reading?.first === now) {
                bar.show(now)
                // Its end is seen, and what went wrong can be read, before the strip comes back.
                if (now.state == ly.anoma.hex.own.ReadAloud.State.Over) postDelayed({ if (reading?.first === now) freeStrip() }, 350)
            }
        }, word = bar::beat)
        reading = read to bar
        bar.show(read)
        takeStrip(bar)
    }
    private var audioAttachment: AudioAttachmentBar? = null
    /** Record a voice attachment, never a dictation. It owns this strip until explicitly attached or discarded. */
    fun recordAudioAttachment() {
        if (compact || phase != SpeechPhase.Idle || asking || !AudioAttachmentBar.allowed(ime)) return
        freeStrip(); closeEmoji(); clearPreviews(); grammar.cancel()
        val audio = AudioAttachmentBar(ime, ::freeStrip)
        audioAttachment = audio
        takeStrip(audio, maxOf(strip.stripHeight, (54 * resources.displayMetrics.density).toInt()))
        audio.start()
    }
    private var meeting: ly.anoma.hex.own.MeetingBar? = null
    /** The meeting that records, in the strip's place for a moment. False while something else has that place. */
    fun showMeeting(): Boolean {
        if (strip.recording || asking || ly.anoma.hex.own.MeetingLink.live?.controlsVisible==true) return false
        freeStrip(); closeEmoji(); clearPreviews()
        meeting = ly.anoma.hex.own.MeetingBar(ime, ::freeStrip).also { takeStrip(it) }
        return true
    }
    private fun takeStrip(bar: View, height: Int = strip.stripHeight) {
        addView(bar, indexOfChild(strip), LayoutParams(-1, height))
        strip.visibility = GONE; bar.fadeIn()
    }
    /** What stands in the strip's place goes, and a voice that reads stops. */
    /** A restarted editor is a new reader destination even when Android leaves the same keyboard view on screen. */
    fun retireReader() { if (reading != null) freeStrip() }
    fun freeStrip() {
        val bar = reading?.second ?: meeting ?: audioAttachment ?: return
        reading?.first?.stop()
        audioAttachment?.close()
        reading = null; meeting = null; audioAttachment = null
        removeView(bar)
        if (!asking && !keys.emojiOpen) { strip.appear(); strip.update() }
    }
    private var ask: AskBar? = null
    /** The keys type into the keyboard's own line, so nothing may look at, mark or move in the app's field. */
    private val asking get() = ask != null
    private var askAgain: ((String?) -> Unit)? = null
    /** Type a change: its line takes the strip's place and the top bar's, so the keys stay where they are. */
    fun askForChange(kept: ly.anoma.hex.own.Written?, versions: List<String>) {
        if (compact || strip.recording || asking || ime.engine.secure) return
        freeStrip()
        closeMenu(); closeEmoji()
        grammar.cancel(); clearPreviews()
        val top = edit?.takeIf { it.visibility == VISIBLE }?.rowHeight ?: 0
        askAgain = { what -> rewriteAsked(kept, versions, what) }
        val bar = AskBar(context, if (top > 0) 3 else 1, cancel = { leaveAsk() }, send = ::sendAsk)
        ask = bar
        addView(bar, indexOfChild(strip), LayoutParams(-1, strip.stripHeight + top))
        edit?.visibility = GONE; strip.visibility = GONE
        ime.engine.searchEmoji(EmojiQuery(changed = bar::show, done = ::sendAsk, most = AskBar.MOST))
        keys.refreshSearchKeys()
        ime.emojiSearchOpen(true)
    }
    private fun sendAsk() {
        val what = ime.engine.emojiQuery?.text?.trim().orEmpty()
        if (what.isEmpty()) return
        val then = askAgain; dropAsk(); then?.invoke(what)
    }
    /** ✕ or Back: the page again, as it was. True when there was a line to leave. */
    fun leaveAsk(): Boolean {
        if (!asking) return false
        val then = askAgain; dropAsk(); then?.invoke(null)
        return true
    }
    private fun dropAsk() {
        val bar = ask ?: return
        ask = null; askAgain = null
        keys.cancelGestures()
        ime.engine.searchEmoji(null)
        keys.refreshSearchKeys()
        ime.emojiSearchOpen(false)
        removeView(bar)
        strip.visibility = VISIBLE; edit?.join(phase != SpeechPhase.Idle); strip.update()
    }
    /** The Hex menu or one of its pages stands in the keys' place. */
    val choosing get() = menu.visibility == VISIBLE
    fun selectionMoved(start: Int, end: Int, moved: Boolean) {
        keys.deletePress.selectionMoved(start, end)
        if (moved) strip.dismissSpeechNote(keepWithUndo = true)
        phrases.selectionMoved(start, end)
        if (moved && start == end) predictAtRest()
        checkGrammar()
        if (strip.recording) {
            if (cursor && (start < 0 || start != end || !ime.engine.previewsAllowed)) {
                cursor = false
                draft.clear()
            } else draft.moved(start, end)
        }
        if (!keys.emojiOpen && !asking) edit?.moved(start, end)
        if(expanded?.valid?.invoke()==false)closeMenu(configure=false)
        if (menu.visibility == VISIBLE) menu.selectionMoved(start, end)
    }
    fun openAccents(accents: List<String>, from: View) {
        openMenu(); if (menu.visibility != VISIBLE) return
        heldAt = IntArray(2).also(from::getLocationInWindow).let { intArrayOf(it[0] + from.width / 2, it[1] + from.height / 2) }
        menu.accents(accents) { accent -> closeMenu(); ime.engine.type(accent) }
    }
    fun backInMenu() { if (menu.visibility == VISIBLE) menu.back() }
    /** [configure] false: the caller sets typing up next (a new field), so the keys are drawn once. */
    fun closeMenu(configure: Boolean = true) {
        if (menu.visibility != VISIBLE) return
        expanded=null
        menu.appear(false); menu.closed(); if (!compact) keys.appear()
        strip.choosing = false; strip.menuClosed(); keys.refreshSpace()
        if (configure) ime.engine.configureTyping(keepWord = true)
        strip.update()
        if (configure) checkGrammar()
        ime.pageClosed()
        // TalkBack's focus goes back to the key that was held, as on Gboard, not to the first suggestion.
        // By place: typing on a symbol page draws its keys again.
        val at = heldAt ?: return
        heldAt = null
        keys.doOnPreDraw {
            fun find(v: View): View? = if (v is KeyCap && v.isShown && Rect().also { v.getGlobalVisibleRect(it) }.contains(at[0], at[1])) v
                else (v as? ViewGroup)?.children?.firstNotNullOfOrNull(::find)
            find(keys)?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }
    /** [note]: [hint] is a dictation's note, not the idle hint. */
    fun status(phase: SpeechPhase, hint: String, note: Boolean = false) {
        // Keep the verified partial in place until the final text replaces it.
        // Idle, a new take, any edit and cancellation still clear it.
        if (this.phase == SpeechPhase.Listening && phase == SpeechPhase.Transcribing) {
            // The input, toolbar and geometry are unchanged. Paint the acknowledgement
            // on this event, before doing any further editor reads.
            this.phase = phase
            strip.prepare(phase, hint)
            strip.status(phase, hint, menu.visibility == VISIBLE, note)
            if (!floatingRecording) live.think()
            floatStatus(phase)
            return
        }
        if (this.phase != phase || phase == SpeechPhase.Opening) clearPreviews()
        // Also when the keys come back from the small voice bar in the middle of a dictation.
        val starting = phase == SpeechPhase.Opening || this.phase == SpeechPhase.Idle && phase == SpeechPhase.Listening
        if (starting) {
            lastSpeechWords = ""
            take++
            session = ime.editorSession
            input = ime.currentInputConnection
            panel = !compact && moves.expandedVoice && !moves.slimVoice
            cursor = !moves.expandedVoice && !moves.slimVoice && moves.liveWords && moves.liveCursor &&
                !ime.earlierSpeechPending && ime.engine.previewsAllowed
            composeSpeech = cursor && moves.liveCompose
            strip.panel(panel)
        } else if (phase == SpeechPhase.Idle) {
            lastSpeechWords = ""
            take++
            input = null
            panel = false
            cursor = false
        }
        val returnedToIdle = this.phase != SpeechPhase.Idle && phase == SpeechPhase.Idle
        this.phase = phase
        if (!keys.emojiOpen) {
            if (returnedToIdle) edit?.reset() else if (phase == SpeechPhase.Idle) edit?.sync() else edit?.update()
        }
        edit?.join(phase != SpeechPhase.Idle, emoji = keys.emojiOpen)
        val idle = phase == SpeechPhase.Idle
        strip.prepare(phase, hint)
        if (!idle) { heldAt = null; closeMenu() }
        strip.status(phase, hint, menu.visibility == VISIBLE, note)
        checkGrammar()
        when (phase) {
            SpeechPhase.Opening, SpeechPhase.Listening -> if (starting && !floatingRecording) live.begin(full = !compact)
            SpeechPhase.Transcribing -> if (!floatingRecording) live.think()
            SpeechPhase.Idle -> live.rest()
        }
        // Keep the snapshotted paste language visible until this dictation has finished.
        if (idle) keys.refreshSpace()
        strip.update()
        floatStatus(phase)
    }
    /** Labs › Keyboard › Hex key on the left changed: the strip moves its Hex key to that end. */
    fun hexKeySideChanged() = strip.placeHexKey()
    fun cursorNubChanged()=keys.cursorNubChanged()
    /** What was understood so far, and the finished text. */
    fun heard(text: String) {
        if (!moves.liveWords || session != ime.editorSession || input == null || input !== ime.currentInputConnection) return
        lastSpeechWords = text.takeLast(4000).dropWhile { it.isLowSurrogate() }
        floating?.heard(text)
        if (phase == SpeechPhase.Transcribing) {
            if (!floatingRecording) { if (panel) live.heard(text) else strip.transcript(text) }
            return
        }
        if (!strip.recording || phase != SpeechPhase.Listening) return
        if (!floatingRecording && strip.transcript(text)) return
        val owner = take
        fun overKeys() {
            if (owner != take || session != ime.editorSession || input !== ime.currentInputConnection ||
                !moves.liveWords || phase != SpeechPhase.Listening) return
            cursor = false
            if (!floatingRecording && !compact && isShown) live.heard(text)
        }
        if (cursor && moves.liveCursor && !moves.expandedVoice && !moves.slimVoice &&
            ime.engine.previewsAllowed && ime.engine.selectionStart >= 0)
            draft.show(text, true, otherwise = ::overKeys, composeSpeech = composeSpeech)
        else { if (cursor) draft.clear(); overKeys() }
    }
    fun settle(text: String) {
        draft.clear()
        strip.clearTranscript()
        if (!floatingRecording) live.settle(text)
    }
    fun completed() = strip.completed()
    fun setLevel(value: Float) { if (floatingRecording) floating?.level(value) else { strip.setLevel(value); live.level(value) } }
    fun flushRollover() = keys.flushRollover()
    fun cancelGestures() { strip.cancelGestures(); keys.cancelGestures() }
    /** The editor went away: the next one starts on the letters. */
    fun clearTranscript() { take++; input = null; lastSpeechWords = ""; floating?.dismiss(); cursor = false; panel = false; strip.panel(false); draft.clear(); live.clear(); strip.clearTranscript() }
    fun reset() { freeStrip(); phrases.newField(); clearTranscript(); clearPreviews(); edit?.reset(); heldAt = null; closeMenu(); closeEmoji(); dropAsk(); grammar.reset() }
}
