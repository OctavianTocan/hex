package ly.anoma.hex.keyboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.media.AudioManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.children
import kotlin.math.roundToInt
import ly.anoma.hex.R
import ly.anoma.hex.own.FitCheck
import ly.anoma.hex.own.Hand
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.SideKey
import ly.anoma.hex.own.ThumbFit
import ly.anoma.hex.own.ThumbProfiles
import ly.anoma.hex.own.ThumbReach
import ly.anoma.hex.own.VoiceKey
import ly.anoma.hex.own.ThumbLayout
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.LetterCase
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.KeyRect
import ly.anoma.hex.typing.TouchPlane
import ly.anoma.hex.typing.TypingWord
import ly.anoma.hex.useInter

/** The keys: three rows from the page's layout, then ?123, comma, space, period and enter. Every
 * point outside the split gap types a key (KeyRowLayout); the bottom row stays mounted across page changes.
 * Keys that type as they lift do so in the order the fingers went down ([Rollover]). */
internal class KeyPlaneView(context: Context, internal val ime: HexKeyboard, internal val host: KeyboardView,
                            internal val feedback: LetterFeedback, size: KeySize) : LinearLayout(context) {
    internal val metrics = PlaneMetrics(resources, size, ime.feedback.numberRow)
    private val profiles = ThumbProfiles(context)
    internal val caps = KeyCaps(context, host.paints, KeyRows.labelBase(resources),
        haptics = { ime.feedback.haptics }, clickPercent = { ime.feedback.clickPercent },
        vibrationPercent = { ime.feedback.vibrationPercent }, visualDown = {
            // Delete's own listener observes its real press/repeat/release lifecycle.
            if(it.sound!=android.media.AudioManager.FX_KEYPRESS_DELETE&&look.buddyTypingEffects){
                buddy?.touch(it);if(look.buddyMicActive)host.buddyKey()
            }
        })
    internal val ink = caps.ink
    internal val modifier = caps.modifier
    internal val quiet = caps.paints.quiet
    /** The menu's height is the keys' height for the page, the number row included, so opening it
     * never resizes the keyboard. */
    val menuHeight get() = metrics.upperHeight(current) + metrics.rowHeight + metrics.bottomExtra + metrics.reach
    internal val letters = LinkedHashMap<Char, KeyCap>()
    private var grid: KeyGrid? = null
    internal val rows = LinearLayout(context)
    internal val bottomRow = KeyRowLayout(context, 10f, metrics.side, metrics.gap, metrics.insetTop, metrics.insetBottom + metrics.bottomExtra)
    internal val modeKey: KeyCap
    internal val enterKey: KeyCap
    internal val enterIcon = ImageView(context)
    internal val spaceKey: KeyCap
    // Labs › Keyboard › Split keyboard when unfolded ([SplitKeys]): the space bar's twin on the right half, the bottom
    // row's empty middle.
    internal val spaceTwin: KeyCap
    private val bottomMiddle = SplitKeys.middleView(context)
    // The cells across each split row, or null while the keys are joined; the letter rows' own cells; and how far
    // right each right-half key moved, in cells. Touches are read back in the joined rows' coordinates.
    internal var splitTotal: Float? = null
    internal var splitColumns = 10f
    internal val splitShifts = HashMap<View, Float>()
    private var splitWidthDrawn: Int? = null
    internal var deleteKey: KeyCap? = null
    private val comma: KeyCap
    /** Emoji, or on [SideKey.Switch] the next keyboard. */
    internal val emojiKey: KeyCap
    internal val look = KeyLook(context)
    private val buddy: BuddyAnimation? = look.typingBuddy.takeUnless { it == ly.anoma.hex.own.TypingBuddy.Off || look.buddyMicActive }?.let { BuddyAnimation(this,host,it) }
    private val switches = look.sideKey == SideKey.Switch
    internal val sideName = if (switches) R.string.keyboard_next else R.string.keyboard_emoji
    private val period: KeyCap
    // SwiftKey layout's {&= page: four marks between space and enter, gone on every other page.
    private val markKeys = ArrayList<KeyCap>()
    internal val emojiBottom = KeyRowLayout(context, 10f, metrics.side, metrics.gap, metrics.insetTop, metrics.insetBottom + metrics.bottomExtra)
    private val emoji = PlaneEmojiPanel(this)
    val emojiOpen get() = emoji.emojiOpen
    fun openEmoji(extra: Int) = emoji.openEmoji(extra)
    fun closeEmoji() = emoji.closeEmoji()
    fun onEmojiTab(x: Float, y: Float) = emoji.onEmojiTab(x, y)
    val searching get() = ime.engine.emojiQuery != null
    internal val roll = Rollover()
    // A slide from ?123 or shift types the key it lifts on: the keys it can type, and the one under it.
    internal val slides = HashMap<KeyCap, (KeyPoint) -> Unit>()
    /** TalkBack's long click on the =< page's < key, whose held marks the key offers; only that page gets it. */
    private val commaHolds = View.OnLongClickListener { host.openAccents(LetterFeedback.symbolHolds('<'), it); true }
    internal val bottomSlides = HashMap<KeyCap, (KeyPoint) -> Unit>()
    internal val slop = ViewConfiguration.get(context).scaledTouchSlop
    // The page the keys show; a change of shift alone relabels them in place, so a held shift key
    // stays mounted and its own finger-up ends a chord.
    internal var current: KeyboardPage? = null
        private set
    internal val caseKeys = ArrayList<Pair<Char, KeyCap>>()
    internal var shiftIcon: ImageView? = null
    // The Labs letter-symbol setting the keys were drawn with, so a change draws them when next shown.
    private var letterSymbolsDrawn = false
    /** The space bar held still, which Labs › Keyboard › Hold space decides ([HoldSpace]): the dictation-language menu,
     * the trackpad (with a click to say so), or a dictation that goes on while the key is held. */
    internal val primarySpace = SpacePress(this)
    private val secondSpace = SpacePress(this)
    internal val deletePress = DeletePress(this)
    internal val touches = PlaneTouch(this)
    private var cursorNub=if(ime.feedback.cursorNub)CursorNub(this,::cancelNubChild)else null
    private fun cancelNubChild(event:MotionEvent){super.dispatchTouchEvent(event)}
    fun cursorNubChanged(){
        if(ime.feedback.cursorNub){if(cursorNub==null)cursorNub=CursorNub(this,::cancelNubChild);cursorNub?.layout()}
        else{cursorNub?.cancel();cursorNub=null}
        invalidate()
    }
    internal val next = NextKey(this)

    /** Labs › Keyboard › Tick while sliding: a release tick for each step of a space bar or Delete slide, with Haptics on. */
    internal fun slideTick() {
        if (ime.feedback.slideTicks && ime.feedback.haptics) tap(context, true, Tap.Release, ime.feedback.vibrationPercent, this)
    }
    init {
        orientation = VERTICAL
        rows.orientation = VERTICAL
        addView(rows, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(bottomRow, LayoutParams(LayoutParams.MATCH_PARENT, metrics.rowHeight + metrics.bottomExtra))
        modeKey = caps.cap(context.getString(R.string.keyboard_numbers_label), context.getString(R.string.keyboard_numbers),
            modifier, KeyCaps.MODE, ime.engine::mode)
        modeKey.shape = KeyShape.Round
        modeKey.textEntry = false
        // ?123 switches pages as it goes down, as Gboard's; a slide onto a key types it and comes back.
        var switchFromMode: Runnable? = null
        modeKey.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    roll.down(v); v.isPressed = true; touches.endSlide()
                    val start = current
                    if (start != null && eligible(start) && !emojiShown(start) && profiles.hasProfiles) {
                        switchFromMode = Runnable {
                            if (v.isPressed && current?.symbols == true && !ime.engine.secure && v.isAttachedToWindow) {
                                roll.up(v); v.isPressed = false; touches.endSlide()
                                ime.engine.mode()
                                if (eligible(current)) nextProfile()
                            }
                        }.also { postDelayed(it,ime.feedback.holdKeysMillis) }
                    }
                    ime.engine.mode()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (e.x !in 0f..v.width.toFloat() || e.y !in 0f..v.height.toFloat())
                        switchFromMode?.let(::removeCallbacks)
                    if (v.isPressed) touches.slideOver(v,e)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    switchFromMode?.let(::removeCallbacks); switchFromMode = null
                    roll.up(v); v.isPressed = false
                    val onto = touches.slidOnto; touches.endSlide()
                    if (onto != null && e.actionMasked == MotionEvent.ACTION_UP && touches.typeSlid(onto, e)) ime.engine.mode()
                }
            }
            true
        }
        comma = caps.cap(",", context.getString(R.string.keyboard_comma), modifier) {
            if (voiceIs(VoiceKey.Comma)) ime.toggleSpeech() else ime.engine.type(commaText(current))
        }
        // On the =< page the key is <, which that page's rows have no room for, so it keeps the holds the <
        // key had there. Elsewhere it is the field's mark or a comma, a plain key as before: the long click
        // is attached only while that page shows (showPage).
        touches.typesOnLift(comma, preview = { null },
            holds = { if (current?.more == true && current?.swiftKey == false) listOf(LetterFeedback.symbolHolds('<')) else emptyList() },
            // SwiftKey layout: held on the letters, the comma dictates as the Hex key held does.
            talks = { !searching && (swiftKeyLetters(current) || voiceIs(VoiceKey.HoldComma)) },
            opens = { if (commaEmoji(current)) ({ host.openEmoji() }) else null },
            type = { option -> if (option != null) ime.engine.type(option) else comma.performClick() })
        bottomSlides[comma] = { ime.engine.type(commaText(current)) }
        // Emoji on the letters; on the symbol pages Gboard's 1234 key, which opens its number pad.
        emojiKey = caps.icon(if (switches) R.drawable.ic_own_globe else R.drawable.ic_emoji, context.getString(sideName), caps.key,
            { if (current?.symbols == true) ime.engine.pad(Pad.Symbols) else if (switches) ime.nextIme() else host.openEmoji() })
        emojiKey.face.addView(TextView(context).apply {
            text = context.getString(R.string.keyboard_pad_label); setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 13f); useInter(500); setTextColor(ink)
            gravity = Gravity.CENTER; includeFontPadding = false; setLineSpacing(0f, 0.9f); visibility = GONE
        }, FrameLayout.LayoutParams(-1, -1))
        emojiKey.textEntry = false
        touches.typesOnLift(emojiKey, preview = { null }, holds = { emptyList() }, type = { emojiKey.performClick() },
            opens = { if (eligible(current) && profiles.hasProfiles) ({ nextProfile() }) else null })
        fun newSpace(press: SpacePress) = caps.cap("", context.getString(R.string.keyboard_space), caps.key, 14f) {
            ime.engine.space(press.point, if (current?.symbols == false) geometry() else null); press.point = null
            ime.engine.spaced()
        }.also { k ->
            k.shape = KeyShape.Space
            k.sound = AudioManager.FX_KEYPRESS_SPACEBAR
            k.label?.setTextColor(caps.paints.hintInk)
            // TalkBack's long click is one action, not a hold, so it follows the choice: dictate on and off while Hold
            // space is Dictate (as the Hex key's tap does), and the language list otherwise.
            k.setOnLongClickListener {
                if (ime.feedback.holdSpace.hold == HoldSpace.Hold.Dictation) ime.toggleSpeech() else host.openLanguageMenu()
                true
            }
        }
        spaceKey = newSpace(primarySpace); spaceTwin = newSpace(secondSpace)
        spaceKey.setOnTouchListener(primarySpace)
        spaceTwin.setOnTouchListener(secondSpace)
        period = caps.cap(".", context.getString(R.string.keyboard_period), modifier) {
            if (voiceIs(VoiceKey.Period)) ime.toggleSpeech() else ime.engine.type(periodText(current))
        }
        // Held on the letters page, period offers Gboard's punctuation; on ?123 an ellipsis, and on =<
        // what its > holds.
        period.setOnLongClickListener {
            if (voiceIs(VoiceKey.HoldPeriod)) ime.toggleSpeech() else host.openAccents(periodHolds(current).flatten(), it)
            true
        }
        period.longClickLabel = context.getString(R.string.keyboard_more_characters)
        // SwiftKey layout's period on the letters: one row in its own order, and a sideways flick opens it at once.
        touches.typesOnLift(period, preview = { null }, holds = { periodHolds(current) },
            default = { when { current?.symbols != false -> 0; current?.swiftKey == true -> LetterFeedback.SWIFTKEY_PERIOD_DEFAULT
                else -> LetterFeedback.PERIOD_DEFAULT } },
            talks = { voiceIs(VoiceKey.HoldPeriod) },
            ordered = { swiftKeyLetters(current) }, flicks = { swiftKeyLetters(current) },
            type = { option -> if (option != null) ime.engine.type(option) else period.performClick() })
        bottomSlides[period] = { ime.engine.type(periodText(current)) }
        enterKey = caps.cap("", context.getString(R.string.keyboard_return), caps.paints.delete, 17f, ime.engine::enter)
        enterKey.shape = KeyShape.Round
        enterKey.sound = AudioManager.FX_KEYPRESS_RETURN
        enterKey.textEntry = false
        touches.typesOnLift(enterKey, preview = { null }, holds = { emptyList() }, type = { enterKey.performClick() })
        enterIcon.setImageResource(caps.paints.icon(R.drawable.ic_enter))
        enterIcon.imageTintList = ColorStateList.valueOf(caps.paints.knob?.accentInk?:caps.paints.modifierInk)
        enterKey.face.addView(enterIcon, FrameLayout.LayoutParams(metrics.dp(24), metrics.dp(24), Gravity.CENTER))
        repeat(KeyboardLetters.SWIFTKEY_BOTTOM.length) { i ->
            val mark = KeyboardLetters.SWIFTKEY_BOTTOM[i].toString()
            val k = caps.cap(mark, mark) { ime.engine.type(mark) }
            touches.typesOnLift(k, preview = { mark }, holds = { listOf(LetterFeedback.symbolHolds(mark[0])) },
                type = { option -> if (option != null && option != mark) ime.engine.type(option) else k.performClick() })
            bottomSlides[k] = { ime.engine.type(mark) }
            k.visibility = GONE
            markKeys.add(k)
        }
        var at = 0f
        for ((key, width) in gboardBottom()) { bottomRow.add(key, at, width); at += width }
        for (k in markKeys) bottomRow.add(k, 10f, 0f)
        for (k in listOf(spaceTwin, bottomMiddle)) { bottomRow.add(k, 10f, 0f); k.visibility = GONE }
        // Gboard's emoji panel ends with ABC and delete; Hex puts a space bar between them.
        val letters = caps.cap(context.getString(R.string.keyboard_letters_label), context.getString(R.string.keyboard_letters),
            modifier, 17f) { host.closeEmoji(); ime.engine.letters() }
        letters.shape = KeyShape.Round
        letters.textEntry = false
        touches.typesOnLift(letters, preview = { null }, holds = { emptyList() }, type = { letters.performClick() })
        val emojiSpace = caps.cap("", context.getString(R.string.keyboard_space), caps.key, 14f) { ime.engine.space() }
        emojiSpace.shape = KeyShape.Space
        emojiSpace.sound = AudioManager.FX_KEYPRESS_SPACEBAR
        touches.typesOnLift(emojiSpace, preview = { null }, holds = { emptyList() }, type = { emojiSpace.performClick() })
        emojiBottom.add(letters, 0f, KeyboardMetrics.MODE)
        emojiBottom.add(emojiSpace, KeyboardMetrics.MODE, 10f - 2 * KeyboardMetrics.MODE)
        emojiBottom.add(deletePress.newDeleteKey(), 10f - KeyboardMetrics.MODE, KeyboardMetrics.MODE)
        emojiBottom.visibility = GONE
        addView(emojiBottom, LayoutParams(LayoutParams.MATCH_PARENT, metrics.rowHeight + metrics.bottomExtra))
    }

    /** Gboard's bottom row, in tenths: ?123, comma, emoji, space, period, enter. */
    private fun gboardBottom() = listOf(modeKey to KeyboardMetrics.MODE, comma to KeyboardMetrics.COMMA, emojiKey to KeyboardMetrics.EMOJI,
        spaceKey to KeyboardMetrics.SPACE, period to KeyboardMetrics.PERIOD, enterKey to KeyboardMetrics.ENTER)

    /** The bottom row's keys for [page], moved and hidden in place so a finger already on one (?123 switching pages
     * as it goes down) keeps its press. Labs › Keyboard › SwiftKey layout: emoji before the comma on the letters; on
     * 123 no emoji key and a wider space; on {&= space, then its four marks, then enter. Off, Gboard's row. */
    internal fun layBottom(page: KeyboardPage) {
        val marks = page.bottomMarks
        val mode = KeyboardMetrics.MODE; val enter = KeyboardMetrics.ENTER
        val keys: List<Pair<KeyCap, Float>> = when {
            phoneRow(page) -> listOf(modeKey to 1.25f, emojiKey to 1.1f, spaceKey to 5.15f, enterKey to 2.5f)
            !page.swiftKey -> gboardBottom().let { if (page.symbols) it else withEmoji(it, page) }
            marks.isNotEmpty() -> listOf(modeKey to mode, spaceKey to 10f - mode - enter - marks.length) +
                markKeys.take(marks.length).map { it to 1f } + (enterKey to enter)
            page.symbols -> listOf(modeKey to mode, comma to KeyboardMetrics.COMMA, spaceKey to KeyboardMetrics.SPACE + KeyboardMetrics.EMOJI,
                period to KeyboardMetrics.PERIOD, enterKey to enter)
            else -> withEmoji(listOf(modeKey to mode, emojiKey to KeyboardMetrics.EMOJI, comma to KeyboardMetrics.COMMA,
                spaceKey to KeyboardMetrics.SPACE, period to KeyboardMetrics.PERIOD, enterKey to enter), page)
        }
        if (!page.arabic && !page.symbols) modeKey.label?.text = if (phoneRow(page)) "123" else context.getString(R.string.keyboard_numbers_label)
        val shown = keys.mapTo(HashSet()) { it.first }
        for (k in listOf(modeKey, comma, emojiKey, spaceKey, period, enterKey) + markKeys) {
            val visibility = if (k in shown) VISIBLE else GONE
            if (k.visibility != visibility) { if (visibility == GONE) k.isPressed = false; k.visibility = visibility }
        }
        // Split: each key on its half, and the space bar on both (its twin on the right), with nothing in the middle.
        val total = splitTotal
        bottomRow.cells = total ?: 10f
        val spans = ArrayList<SplitKeys.Span>()
        var twinned = false
        var at = 0f
        for ((k, width) in keys) {
            val placed = if (total == null) listOf(SplitKeys.Span(at, width, 0f))
                else SplitKeys.spans(at, width, 10f, total, twin = k === spaceKey)
            bottomRow.place(k, placed[0].start, placed[0].width)
            if (placed[0].shift != 0f) splitShifts[k] = placed[0].shift else splitShifts.remove(k)
            placed.getOrNull(1)?.let { bottomRow.place(spaceTwin, it.start, it.width); splitShifts[spaceTwin] = it.shift; twinned = true }
            spans += placed; at += width
        }
        val middle = SplitKeys.middle(spans)
        middle?.let { bottomRow.place(bottomMiddle, it.start, it.width) }
        if (!twinned && spaceTwin.visibility == VISIBLE) {
            roll.up(spaceTwin)
            secondSpace.reset()
        }
        spaceTwin.visibility = if (twinned) VISIBLE else GONE
        bottomMiddle.visibility = if (middle != null) VISIBLE else GONE
        for ((i, k) in markKeys.withIndex()) marks.getOrNull(i)?.let { k.label?.text = it.toString(); k.contentDescription = it.toString() }
    }

    /** On the comma the emoji need no key, but SwiftKey layout's comma dictates when held, so there they keep it. */
    internal fun phoneRow(page: KeyboardPage) = ly.anoma.hex.own.PhoneLook.compact(look,page,
        !ime.engine.secure && !searching && splitTotal==null)
    private fun emojiShown(page: KeyboardPage) = phoneRow(page) || look.sideKey != SideKey.None && (look.sideKey != SideKey.Comma || page.swiftKey || voiceIs(VoiceKey.HoldComma, page))
    private fun commaEmoji(page: KeyboardPage?) = look.sideKey == SideKey.Comma && page != null && !page.symbols && !page.swiftKey && !voiceIs(VoiceKey.HoldComma, page)
    /** Whether the microphone is on the letters in this way. An address keeps its marks: it needs them more. */
    private fun voiceIs(way: VoiceKey, page: KeyboardPage? = current) = look.voiceKey == way && page != null && !page.symbols && !searching &&
        (way == VoiceKey.HoldComma || way == VoiceKey.HoldPeriod || page.kind == FieldKind.Text)
    /** The letters' [row], whose space bar has the emoji key's place when that key is off. */
    private fun withEmoji(row: List<Pair<KeyCap, Float>>, page: KeyboardPage) = if (emojiShown(page)) row else row.filter { it.first != emojiKey }
        .map { (key, width) -> key to if (key == spaceKey) width + KeyboardMetrics.EMOJI else width }

    private fun swiftKeyLetters(page: KeyboardPage?) = page != null && page.swiftKey && !page.symbols

    /** What the period holds on [page]: Gboard's three rows on the letters (SwiftKey layout's one row there), and
     * the ellipsis on the symbol pages (=<'s > holds its own). */
    private fun periodHolds(page: KeyboardPage?): List<List<String>> = when {
        page == null || page.symbols -> listOf(LetterFeedback.symbolHolds(periodText(page)[0]))
        page.swiftKey -> LetterFeedback.swiftKeyPeriodHolds
        // With the microphone in its place, the full stop itself is the one under the finger.
        voiceIs(VoiceKey.Period, page) -> LetterFeedback.voicePeriodHolds
        else -> LetterFeedback.periodHolds
    }

    internal fun cased(c: Char) = current.let { page ->
        if (page != null && !page.symbols && page.shifted) LetterCase.upper(c, page.letterLayout).toString() else c.toString()
    }

    /** The bottom row's comma and period keys type the page's own ([KeyboardPage.commaText]), which is the
     * field's mark and . on the letters, , and . on ?123, and =<'s < and >. */
    private fun commaText(page: KeyboardPage?) = if(page?.letterLayout=="ja"&&!page.symbols&&(!ime.engine.explicitKanaAvailable||literalABC))page.kind.mark else page?.commaText ?: ","

    private fun periodText(page: KeyboardPage?) = if(page?.letterLayout=="ja"&&!page.symbols&&(!ime.engine.explicitKanaAvailable||literalABC))"." else page?.periodText ?: "."

    /** Types a page key's own character at [p] (its touch, when the page has one): a quote key asks the
     * engine for its smart form (Labs › Keyboard › Smart quotes), and every other key types as before.
     * A long press's picked alternate goes through [KeyboardEngine.type] instead, so it inserts exactly
     * the character it shows. */
    internal fun typeFromKey(text: String, g: KeyGrid?, p: KeyPoint?, aimed: Boolean = true, calibrated: Boolean = false) {
        if (fit?.mode == 3 && text.length == 1 && text[0].lowercaseChar() in 'a'..'z') {
            ime.engine.romaji(text.lowercase()); return
        }
        if(text=="'"&&ime.engine.japaneseRomajiLetter(text))return
        if (text.length == 1 && (text[0] == '\'' || text[0] == '"')) ime.engine.quote(text[0])
        else if (g != null && p != null) ime.engine.letter(text, p.x, p.y, g, aimed = aimed, calibrated = calibrated,
            comparison = if ((aimed || calibrated) && text.singleOrNull()?.isLetter() == true)
                compareFit(g,p) else null)
        else if (!ime.engine.vietnameseLetter(text)&&!ime.engine.japaneseRomajiLetter(text)) ime.engine.type(text)
    }

    internal var honey: HoneyGrid? = null
    private val exercise get() = if (ime.engine.exerciseField) FitCheck.active else null
    private var exerciseMode: FitCheck.Mode? = null
    private var revision = -1L
    private var explicitKanaDrawn=false
    internal var literalABC = false
        private set
    internal var fit: ThumbFit? = null
        private set
    private var learned: ThumbReach? = null
    private var evidenceGeometry: String? = null
    private var cachedEvidence: ly.anoma.hex.own.FitEvidence? = null
    private val evidence: ly.anoma.hex.own.FitEvidence? get() {
        val geometry = evidenceGeometry ?: return null
        exercise?.let { return it.evidence }
        if (revision != profiles.revision || !ime.engine.canStudyFit) return null
        cachedEvidence?.takeIf { it.available }?.let { return it }
        val layout = ThumbLayout.of(current?.letterLayout) ?: return null
        return ly.anoma.hex.own.FitEvidence.of(context,profileId,geometry,layout).also { cachedEvidence = it }
    }
    internal val targets by lazy(LazyThreadSafetyMode.NONE) {
        val board = FitBoard(this, rows, bottomRow, letters, spaceKey, metrics.side, metrics.reach, metrics.letterBand.pitch,
            metrics.digitBand.pitch, metrics.rowHeight, metrics.bottomExtra)
        FittedTargets(board,
            current = { current }, learned = { learned }, evidence = { evidence },
            available = { learned != null && revision == profiles.revision && !searching && !emojiOpen && !ime.engine.secure },
            canRefine = { ime.engine.canStudyFit || exercise != null },
            isAction = { it === enterKey || it === modeKey || it === emojiKey || it === spaceKey || it === deleteKey })
    }

    /** Compare only actual, eligible letter taps. Neither language predictions
     * nor a word accepted by autocorrect are independent evidence. */
    private fun compareFit(grid: KeyGrid, p: KeyPoint): ly.anoma.hex.typing.TapComparison? {
        val stats = evidence ?: return null
        val reachMap = learned ?: return null
        val plane = grid.plane ?: return null
        if (!ime.engine.canStudyFit || !activeProfile || literalABC || searching || emojiOpen) return null
        val raw = plane.slotAt(p.x,p.y)
        if (raw < 0) return null
        val original = plane.letters[raw]
        val cap = letters[original] ?: return null
        val row = cap.parent as View
        val x = p.x.toFloat()
        val y = p.y.toFloat()
        fun decision(aim: Aim): Char? {
            val alternative = targets.borrowedKey(cap,x-cap.left,y-row.top-cap.top,aim) ?: return original
            return letters.entries.firstOrNull { it.value === alternative }?.key
        }
        val trained = decision(Aim.Saved) ?: return null
        val shadow = decision(Aim.Trial) ?: return null
        val applied = decision(Aim.Live) ?: return null
        val pitch = (width-2*metrics.side)/10f
        val rowPitch = if (current?.digits != null) metrics.letterBand.pitch.toFloat() else (rows.height-metrics.reach)/3f
        if (pitch <= 0 || rowPitch <= 0) return null
        val u = (x-metrics.side)/pitch
        val v = (y-metrics.reach-(if (current?.digits == null) 0 else metrics.digitBand.pitch))/rowPitch
        val trainedX = metrics.side+reachMap.x(u,v)*pitch
        val trainedY = y+(reachMap.y(u,v)-v)*rowPitch
        return stats.comparison(stats.region(u,v),original,trained,shadow,applied,ime.editorSession) { label ->
            grid.centres[label]?.let { center ->
                (trainedX-center.x)/pitch to (trainedY-center.y)/rowPitch
            }
        }
    }
    private var activeProfile = false
    private var profileId = -1L
    private var manualGeometry = ""

    internal val groups = mutableListOf<Pair<KeyCap,String>>()
    private fun eligible(page: KeyboardPage?) = page != null && !page.symbols && page.pad == null &&
        !ime.engine.secure && !searching && ThumbLayout.of(page.letterLayout)?.rows == page.lines
    private fun prepareExercise(check: FitCheck) {
        if (exercise !== check || check.done || !isAttachedToWindow) return
        val page = current ?: return
        if (!eligible(page) || page.letterLayout != check.keyLayout.code || look.honeycomb || check.revision != profiles.revision ||
            !ime.engine.previewsAllowed || ime.engine.selectionStart != 0 || ime.engine.selectionEnd != 0) {
            check.explanation = context.getString(R.string.fit_exercise_layout_changed)
            return
        }
        if (exerciseMode != check.mode) {
            showPage(page)
            requestLayout()
            return
        }
        val grid = geometry() ?: return
        check.prepare(context, grid, profileId, evidenceGeometry, ime.engine::exerciseWord)
    }

    // Only the empty Settings exercise editor reaches this handler. Consume the
    // complete gesture before ordinary key listeners, learning or editor writes.
    private val exerciseGesture = ExerciseGesture()
    fun exerciseTouch(event: MotionEvent) {
        val check = exercise ?: return
        if (check.done || !isShown || !eligible(current) || current?.letterLayout != check.keyLayout.code || look.honeycomb ||
            profiles.revision != check.revision || !ime.engine.previewsAllowed ||
            ime.engine.selectionStart != 0 || ime.engine.selectionEnd != 0) {
            exerciseGesture.cancel()
            check.explanation = context.getString(R.string.fit_exercise_layout_paused)
            return
        }
        if (check.mode != exerciseMode || check.word == null) {
            prepareExercise(check)
            exerciseGesture.cancel()
            return
        }
        val x = (event.x-left-rows.left).toDouble()
        val y = (event.y-top-rows.top).toDouble()
        val p = exerciseGesture.tap(event, x, y, context, check::ignore) ?: return
        val g = geometry() ?: return
        val plane = g.plane ?: return
        if (plane.key != check.currentLayout) return
        val w = check.word ?: return
        fun inside(cap: View?): Boolean {
            if (cap == null || !cap.isShown) return false
            val rect = android.graphics.Rect(0,0,cap.width,cap.height)
            offsetDescendantRectToMyCoords(cap,rect)
            return rect.contains(p.x.toInt()+rows.left,p.y.toInt()+rows.top)
        }
        if (inside(deleteKey)) { check.backspace(); return }
        if (inside(spaceKey)) {
            if (!check.exploring && check.position == check.prompt.length)
                check.finish(ime.engine.exerciseFinish(w))
            else check.ignore(context.getString(R.string.fit_exercise_space_early))
            return
        }
        val slot = plane.slotAt(p.x,p.y)
        if (slot < 0) return check.ignore(context.getString(R.string.fit_exercise_outside))
        val raw = plane.letters[slot]
        val cap = letters[raw] ?: return
        val cell = plane.cells[slot]
        fun choice(aim: Aim): Char? {
            if (learned == null) return null
            val other = targets.borrowedKey(cap,(p.x-cell.left).toFloat(),(p.y-cell.top).toFloat(),aim) ?: return raw
            if (other === spaceKey) return ' '
            return letters.entries.firstOrNull { it.value === other }?.key
        }
        val saved = choice(Aim.Saved)
        val applied = choice(Aim.Live)
        val selected = (if (check.mode.refined) applied else saved) ?: raw
        val winner = if (selected == raw) likelier(raw,raw.toString(),p,w).single() else selected
        check.letter(raw,saved,applied,winner,g,p.x,p.y,selected != raw)
    }

    private fun nextProfile() {
        val page = current ?: return
        if (look.honeycomb) {
            android.widget.Toast.makeText(context,R.string.fit_conflict,android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        profiles.next()
        showPage(page)
        android.widget.Toast.makeText(context,profiles.active.ifEmpty { "Standard" },android.widget.Toast.LENGTH_SHORT).show()
    }
    internal var honeyLines: List<String>? = null

    internal fun toggleLiteralInput() {
        val page = current ?: return
        literalABC = !literalABC
        current = null
        showPage(page)
    }

    fun showPage(page: KeyboardPage) {
        val shown = current
        val explicitKana=page.letterLayout=="ja"&&ime.engine.explicitKanaAvailable
        val letterSymbols = ime.feedback.letterSymbols
        // Shift only recases the letters and changes nothing on the symbol pages: neither draws the keys again,
        // which would drop a key a second finger is already on (typing the first of a sentence turns shift off).
        // A changed Labs letter-symbol setting draws them again, so the next showing picks it up.
        val active = profiles.active
        val split = ime.feedback.splitUnfolded && SplitKeys.applies(resources.configuration) &&
            !look.honeycomb && look.hand == Hand.Both && active.isEmpty() &&
            page.pad == null && !ime.engine.exerciseField
        val splitWidth = if (split) resources.configuration.screenWidthDp else null
        val guided = exercise
        val chosenProfile = if (guided == null) active else if (guided.mode.fit) guided.profile else ""
        val personalized = eligible(page) && chosenProfile.isNotEmpty() && !look.honeycomb &&
            (guided == null || page.letterLayout == guided.keyLayout.code)
        if (splitWidth == splitWidthDrawn && exerciseMode == guided?.mode && revision == profiles.revision &&
            personalized == activeProfile && explicitKana==explicitKanaDrawn && shown != null && page.copy(shifted = shown.shifted, locked = shown.locked) == shown &&
            letterSymbols == letterSymbolsDrawn) {
            current = page; if (!page.symbols) relabel(page); return
        }
        // Another kind of field in the same box (the app changed its type): the keys, not the emoji panel over them.
        if (emojiOpen && !searching) host.closeEmoji()
        if (shown != null && splitWidthDrawn != splitWidth) cancelGestures()
        buddy?.clear() // Old footprints belong to the previous physical key layout.
        current = page; explicitKanaDrawn=explicitKana; letterSymbolsDrawn = letterSymbols; splitWidthDrawn = splitWidth
        clearCallout(); touches.endSlide(); touches.cancelSwipe(); grid = null; letters.clear(); caseKeys.clear(); slides.clear(); shiftIcon = null
        honey = null; honeyLines = null; groups.clear()
        if (revision != profiles.revision || shown!=null&&shown.letterLayout!=page.letterLayout) literalABC = false
        revision = profiles.revision
        activeProfile = personalized
        exerciseMode = guided?.mode
        profileId = if (personalized) profiles.id(chosenProfile) else -1
        evidenceGeometry = null
        cachedEvidence = null
        val keyLayout = ThumbLayout.of(page.letterLayout)
        val loadedProfile = if (personalized && keyLayout != null) (guided?.fit?.copy() ?: profiles.load(layout = keyLayout)).also {
            if (literalABC && it.mode >= 2) it.data.put("mode",0)
        } else null
        // Use the same physical calibration on the digits, symbols and pads.
        // Manual edits remain visible. Learned offsets never move the faces.
        val profile = loadedProfile ?: if (!look.honeycomb && !ime.engine.secure && !searching &&
            active.isNotEmpty() && keyLayout != null && (page.pad != null || page.symbols))
            profiles.load(layout = keyLayout) else null
        learned = profile?.takeIf { it.mode == 0 && !literalABC }?.let {
            ThumbReach(it, page.symbols || page.pad != null, page.digits != null).takeIf { it.trained }
        }
        val personal = if (loadedProfile?.mode == 0 && !literalABC) loadedProfile.takeIf { it.hasManualLayout } else loadedProfile
        fit = personal
        manualGeometry = personal?.geometry.orEmpty()
        ime.engine.japaneseInput(personal?.mode == 2 || personal?.mode == 3 ||
            explicitKana&&!literalABC&&page.pad==null)
        rows.removeAllViews(); splitShifts.clear(); splitTotal = null
        page.pad?.let { showPad(page, it); return }
        buildRows(page, personal, letterSymbols, splitWidth)
    }

    /** Emoji search changes what the punctuation keys do even when the layout is otherwise identical. */
    internal fun refreshSearchKeys() {
        current?.takeIf { it.pad == null }?.let { page ->
            layBottom(page)
            updatePunctuation(page)
        }
    }

    internal fun updatePunctuation(page: KeyboardPage) {
        val commaLabel = commaText(page)
        comma.label?.text = commaLabel
        comma.labelSize = if (commaLabel == "@") 19f else KeyCaps.LETTER
        val commaHeld = page.more && !page.swiftKey
        val commaEmoji = commaEmoji(page)
        val commaVoice = voiceIs(VoiceKey.Comma, page); val holdsVoice = voiceIs(VoiceKey.HoldComma, page)
        comma.crown(if (commaEmoji && !commaVoice) R.drawable.ic_emoji else null)
        comma.textEntry = !commaVoice
        comma.instead(if (commaVoice) R.drawable.ic_mic else null)
        comma.longClickLabel = if (commaHeld) context.getString(R.string.keyboard_more_characters)
            else if (commaEmoji) context.getString(R.string.keyboard_emoji) else if (holdsVoice) context.getString(R.string.own_voice_key) else null
        comma.setOnLongClickListener(if (commaHeld) commaHolds else if (commaEmoji) View.OnLongClickListener { host.openEmoji(); true }
            else if (holdsVoice) View.OnLongClickListener { ime.toggleSpeech(); true } else null)
        comma.isLongClickable = commaHeld || commaEmoji || holdsVoice
        // SwiftKey layout: a microphone in the comma's corner says its hold dictates, as SwiftKey's does.
        comma.hintIcon(if (commaVoice) (if (commaEmoji) R.drawable.ic_emoji else null) else if (!searching && (swiftKeyLetters(page) || holdsVoice)) R.drawable.ic_mic else null)
        comma.contentDescription = if (commaVoice) context.getString(R.string.own_voice_key) else when (commaLabel) {
            "@" -> context.getString(R.string.keyboard_at)
            "/" -> context.getString(R.string.keyboard_slash)
            "," -> context.getString(R.string.keyboard_comma)
            else -> commaLabel
        }
        val periodLabel = periodText(page)
        period.label?.text = periodLabel
        val periodVoice = voiceIs(VoiceKey.Period, page)
        period.textEntry = !periodVoice
        period.instead(if (periodVoice) R.drawable.ic_mic else null)
        period.hintIcon(if (voiceIs(VoiceKey.HoldPeriod, page)) R.drawable.ic_mic else null)
        period.contentDescription = if (periodVoice) context.getString(R.string.own_voice_key) else if (periodLabel == ".") context.getString(R.string.keyboard_period) else periodLabel
    }

    /** How far right of the joined rows [v] is drawn, in px: the split's move for a right-half key, else 0. */
    internal fun shiftPx(v: View): Float = splitTotal?.let { (splitShifts[v] ?: 0f) * (width - 2 * metrics.side) / it } ?: 0f

    /** A swipe's x on the letter rows, read back in the joined rows' coordinates ([SplitKeys.joined]). */
    internal fun joinedX(x: Double): Double {
        val total = splitTotal ?: return x
        val cell = (width - 2 * metrics.side) / total.toDouble()
        return metrics.side + SplitKeys.joined((x - metrics.side) / cell, splitColumns, total) * cell
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        cursorNub?.draw(canvas)
        next.draw(canvas)
        touches.drawTrail(canvas)
        deletePress.track?.draw(canvas)
        deletePress.wipe?.draw(canvas)
        (primarySpace.ruler ?: secondSpace.ruler)?.draw(canvas)
    }

    internal fun drawBuddy(canvas:Canvas)=buddy?.draw(canvas)
    internal fun clearBuddy()=buddy?.clear()
    internal fun attachBuddy()=buddy?.attach()
    internal fun detachBuddy()=buddy?.detach()
    internal fun busyBuddyGesture()=deletePress.hasGesture||primarySpace.ruler!=null||secondSpace.ruler!=null||ime.engine.swiping
    internal fun buddyDeleteGesture()=deletePress.hasGesture
    internal fun companionDeleteDown(key:KeyCap){if(look.buddyTypingEffects){buddy?.deleteDown(key);if(look.buddyMicActive)host.buddyKey()}}
    internal fun companionDeleteRepeat(key:KeyCap){if(look.buddyTypingEffects)buddy?.deleteRepeat(key)}
    internal fun companionDeleteReleased(){if(look.buddyTypingEffects)buddy?.deleteReleased()}

    /** The letter a touch types: its own key's, or a neighbour's the word list makes likelier when the
     * touch is within TypingWord.REACH dp of that neighbour's touch area (never from a key's centre). */
    internal fun likelier(c: Char, text: String, touch: KeyPoint, trial: TypingWord? = null): String {
        val own = letters[c] ?: return text
        val center = capCentre(own)
        if (kotlin.math.abs(touch.x-center.x) < own.width*.26 && kotlin.math.abs(touch.y-center.y) < own.height*.26) return text
        val near = HashMap<Char, Double>()
        for ((other, cap) in letters) {
            if (other == c) continue
            val row = cap.parent as View
            val shift = shiftPx(cap)
            val dx = maxOf(cap.left - shift - touch.x, 0.0, touch.x - cap.right + shift)
            val dy = maxOf(row.top + cap.top - touch.y, 0.0, touch.y - row.top - cap.bottom)
            val dp = Math.hypot(dx, dy) / metrics.density
            if (dp < TypingWord.REACH) near[if (text.single().isUpperCase()) LetterCase.upper(other, current?.letterLayout) else other] = dp
        }
        if (near.isEmpty()) return text
        if (trial != null) {
            if (trial.token.isEmpty()) return text
            val choice = trial.likelierKey(c,near,letters.keys)
            val second = trial.twin?.likelierKey(c,near,letters.keys)
            return if (second == null || choice == second) choice.toString() else text
        }
        return ime.engine.likelierLetter(text.single(), near, letters.keys).toString()
    }

    /** Each letter's joined keycap centre, in the rows' coordinates, which the touches use too. */
    private fun capCentre(cap: KeyCap) = KeyPoint(cap.left - shiftPx(cap) + cap.paddingLeft + (cap.width - cap.paddingLeft - cap.paddingRight) / 2.0,
        (cap.parent as View).top + cap.top + cap.paddingTop + (cap.height - cap.paddingTop - cap.paddingBottom) / 2.0)
    /** The space bar's keycap, in the joined rows' coordinates: both halves' bars read as the one bar. */
    private fun spaceRect(): KeyRect? {
        if (honey != null || spaceKey.width == 0) return null
        val bars = listOf(spaceKey, spaceTwin).filter { it.visibility == VISIBLE && it.width > 0 }
        if (bars.isEmpty()) return null
        val top = bottomRow.top - rows.top + spaceKey.paddingTop.toDouble()
        return KeyRect(bars.minOf { it.left + it.paddingLeft - shiftPx(it).toDouble() }, top,
            bars.maxOf { it.right - it.paddingRight - shiftPx(it).toDouble() }, top + spaceKey.height - spaceKey.paddingTop - spaceKey.paddingBottom)
    }
    internal fun geometry(): KeyGrid? {
        grid?.let { return it }
        // The pitch from the layout's own first two keys and the row under them: on AZERTY, q, w and a sit on
        // other rows (160 x -155 px instead of 107 x 155). The apostrophe is no letter for the touch model.
        if (honey != null && honeyLines == null) return null
        val rows = honeyLines ?: KeyboardLetters.rows((current ?: return null).letterLayout)
        val first = letters[rows[0][0]] ?: return null; val next = letters[rows[0][1]] ?: return null; val below = letters[rows[1][0]] ?: return null
        if (first.width == 0 || next.left == first.left) return null
        val centres = letters.filterKeys { it.isLetter() }.mapValues { (_, cap) -> capCentre(cap) }
        val pitchX = if (fit == null) capCentre(next).x - capCentre(first).x else (width-2*metrics.side)/10.0
        val pitchY = if (fit == null) capCentre(below).y - capCentre(first).y else metrics.bands(current).sumOf { it.pitch }/3.0
        return KeyGrid(centres, pitchX, pitchY, spaceRect(), plane(rows, pitchX, pitchY)).also { grid = it }
    }
    /** The letter keys as Labs › Keyboard › Adaptive touch learns them: each keycap, its touch cell and its row. A key
     * plane is the keyboard's width in 10 dp steps, its orientation and the number row, so a phone, an unfolded
     * foldable, split screen and landscape each learn their own. */
    private fun plane(lines: List<String>, pitchX: Double, pitchY: Double): TouchPlane {
        val keys = letters.entries.filter { it.key.isLetter() }
        val caps = keys.map { (_, cap) ->
            val top = (cap.parent as View).top; val shift = shiftPx(cap)
            KeyRect((cap.left + cap.paddingLeft - shift).toDouble(), (top + cap.top + cap.paddingTop).toDouble(),
                (cap.right - cap.paddingRight - shift).toDouble(), (top + cap.bottom - cap.paddingBottom).toDouble())
        }
        val cells = keys.map { (_, cap) ->
            val top = (cap.parent as View).top; val shift = shiftPx(cap)
            KeyRect((cap.left - shift).toDouble(), (top + cap.top).toDouble(), (cap.right - shift).toDouble(), (top + cap.bottom).toDouble())
        }
        val legacy = "${(width / metrics.density / 10).roundToInt()}|${if (metrics.landscape) "landscape" else "portrait"}|" +
            (if (current?.digits != null) "digits" else "") + when {
                splitTotal != null -> "|split"
                honey != null -> "|honey"
                activeProfile -> "|fit$profileId"
                else -> ""
            }
        val signature = "$legacy|${current?.letterLayout}|${(metrics.rowSize.pitch*10).roundToInt()}|${look.hand}|" +
            "${fit?.mode ?: 0}|$literalABC$manualGeometry"
        // A sorted custom index could have belonged to a different profile.
        // Only standard and the fixed built-in slots have a known owner.
        // TouchPlane includes actual letter/row identity in both hashes. Keep
        // existing adaptive records for standard layouts. A fitted Spanish
        // plane did not exist before this support, so never guess a legacy slot.
        val prior = legacy.takeIf { !(activeProfile && current?.letterLayout == "es") && splitTotal == null && (!activeProfile || profileId in 0L..2L) && !literalABC && (fit?.mode ?: 0) == 0 }
        return TouchPlane(signature, keys.map { it.key }.toCharArray(), caps.toTypedArray(), cells.toTypedArray(),
            keys.map { (c, _) -> lines.indexOfFirst { c in it } }.toIntArray(), pitchX, pitchY, prior)
    }
    override fun dispatchTouchEvent(event:MotionEvent):Boolean = if(cursorNub?.touch(event)==true)true else super.dispatchTouchEvent(event)
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        cursorNub?.layout()
        if (changed) grid = null
        if (activeProfile && learned != null && revision == profiles.revision && (changed || evidenceGeometry == null) && width > 0) {
            val geometry = listOf((width/(metrics.density*10)).roundToInt(),(metrics.rowSize.pitch*10).roundToInt(),
                metrics.landscape,look.hand,current?.digits != null).joinToString("|") + manualGeometry +
                (ThumbLayout.of(current?.letterLayout)?.takeIf { it != ThumbLayout.English }?.let { "|${it.fingerprint}" } ?: "")
            if (geometry != evidenceGeometry) cachedEvidence = null
            evidenceGeometry = geometry
        }
        exercise?.let { check ->
            check.refresh = { if (exercise === check && isAttachedToWindow) post { prepareExercise(check) } }
            if (check.word == null) post { prepareExercise(check) }
        }
    }
    fun clearCallout() = touches.clearCallout()
    fun refreshSpace() {
        val requested = ime.preferences.options(ime.nextEnglish)
        val next = ly.anoma.hex.own.Models.pinned(context,requested)?.forSpeech(requested) ?: requested
        // Translation is always from Spanish, also while Automatic listens for it among other languages.
        val label = if (next.translate) context.getString(R.string.keyboard_space_translate, DictationLanguage.Spanish.label)
            else next.spoken.label
        // Both languages, when two are typed, as Gboard names them.
        val second = if (next.translate) null else ime.typingLanguage?.let { main -> ly.anoma.hex.own.TwoLanguages.second(context, main)?.let { main to it } }
        val named = if (second == null) label else "${second.first.uppercase()} • ${second.second.uppercase()}"
        for (spaceKey in listOf(spaceKey, spaceTwin)) {
            spaceKey.contentDescription = context.getString(R.string.keyboard_space)
            // What TalkBack's long click does, which follows Labs › Keyboard › Hold space: dictate on and off, or the list.
            spaceKey.longClickLabel = if (ime.feedback.holdSpace.hold == HoldSpace.Hold.Dictation)
                context.getString(R.string.keyboard_space_dictate_action) else context.getString(R.string.keyboard_space_language_action, label)
            val corner = look.phoneCornerLanguage && !next.translate && current?.symbols == false && current?.pad == null
            spaceKey.label?.apply {
                text = when {
                    next.translate -> named
                    !look.spaceName -> ""
                    corner -> ime.typingLanguage?.uppercase() ?: next.spoken.layout?.layoutCode?.uppercase() ?: named
                    else -> named
                }
                gravity = if (corner) Gravity.BOTTOM or Gravity.RIGHT else Gravity.CENTER
                val edge = if (corner) (7 * resources.displayMetrics.density).roundToInt() else 0
                setPadding(edge,0,edge,if(corner) edge/2 else 0)
            }
            spaceKey.labelSize = if (corner) 11f else if (next.translate) 12f else 14f
            spaceKey.requestLayout() // A longer language name is fitted to the bar again.
        }
    }
    fun flushRollover() = roll.flush()

    private fun clearPressed(group: ViewGroup) {
        for (child in group.children) {
            child.isPressed = false
            if (child is ViewGroup) clearPressed(child)
        }
    }

    fun cancelGestures() {
        cursorNub?.cancel()
        touches.cancelSwipe()
        primarySpace.reset(); secondSpace.reset()
        clearCallout(); touches.endSlide(); roll.clear()
        deletePress.reset()
        clearPressed(rows)
        clearPressed(bottomRow)
        clearPressed(emojiBottom)
        // As the Hex key's: a dictation a held comma or held space started goes on, and ✓ finishes it.
        touches.releaseTalkKey()
        deleteKey?.isPressed = false
        ime.engine.cancelShift()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); next.attached() }
    override fun onDetachedFromWindow() {
        buddy?.clear()
        next.detached()
        exerciseGesture.cancel()
        cancelGestures()
        super.onDetachedFromWindow()
    }
}
