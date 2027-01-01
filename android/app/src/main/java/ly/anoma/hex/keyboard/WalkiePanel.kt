package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.Manifest
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.Heard
import ly.anoma.hex.own.MeetingLink
import ly.anoma.hex.own.AnnotateLink
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.ReadAloud
import ly.anoma.hex.own.Readable
import ly.anoma.hex.own.Stage
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import java.util.Locale
import kotlin.math.roundToInt

/** An optional, explicitly operated conversation surface for whichever app owns the editor. No automatic reply fetching,
 * no host-app send action, no background mic, no raw-audio cache and no saved transcript. A user can dictate a draft,
 * insert it explicitly, send it in their own app, and explicitly read a copied reply or the current selection/field. */
internal class WalkiePanel(private val ime: HexKeyboard, private val leave: () -> Unit) : LinearLayout(ime) {
    private val session = ime.editorSession
    private val connection = ime.currentInputConnection
    private val original = ime.currentInputEditorInfo
    private val turn = WalkieTurn(session)
    private val moves = Moves.of(ime)
    private var reader: ReadAloud? = null
    private var readingBar: ReadBar? = null
    private var held = false
    private var holding = false
    private var message = ""
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun strings(id: Int) = context.getString(id)
    private fun shape(color: Int, corners: Int) = GradientDrawable().apply { setColor(color);cornerRadius=dp(corners).toFloat() }
    private fun text(id: Int, size: Float, color: Int = R.color.ink) = TextView(context).apply {
        useInter(500);textSize=size;setTextColor(context.hexColor(color));includeFontPadding=false;text= strings(id)
    }
    private fun button(id: Int, strong: Boolean = false, action: () -> Unit): TextView = text(id,if(strong)16f else 13f,
        if(strong) R.color.accent_ink else R.color.ink).apply {
        gravity=Gravity.CENTER;minHeight=dp(44);setPadding(dp(9),dp(6),dp(9),dp(6));isFocusable=true
        background=shape(context.hexColor(if(strong)R.color.accent else R.color.modifier),if(strong)24 else 16)
        setOnClickListener { action() }
    }
    private val header = text(R.string.walkie_mode, 17f)
    private val status = text(R.string.walkie_ready,14f).apply { setPadding(dp(8),dp(6),dp(8),dp(6));accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE;maxLines=1;ellipsize=TextUtils.TruncateAt.END }
    private val transcript = text(R.string.walkie_instruction,15f).apply { setPadding(dp(12),dp(9),dp(12),dp(9));isVerticalScrollBarEnabled=true }
    private val paper = ScrollView(context).apply { background=shape(context.hexColor(R.color.key),18);addView(transcript,android.widget.FrameLayout.LayoutParams(-1,-2)) }
    private val signal = object : View(context) {
        private val heard = Heard();private val stage=Stage(resources.displayMetrics.density)
        private var phase=SpeechPhase.Idle
        fun state(next: SpeechPhase) {
            if(next==SpeechPhase.Opening){heard.clear();heard.speed=moves.sceneSpeed/100f;heard.push(0f,SystemClock.uptimeMillis())}
            phase=next;heard.thinking=next==SpeechPhase.Transcribing
            visibility=if(next==SpeechPhase.Idle)GONE else VISIBLE;invalidate()
        }
        fun level(value: Float){if(phase==SpeechPhase.Listening)heard.push(Heard.loudness(value),SystemClock.uptimeMillis())}
        override fun onDraw(canvas: Canvas) {
            if(phase==SpeechPhase.Idle)return
            heard.step(SystemClock.uptimeMillis());stage.wide=width.toFloat();stage.high=height.toFloat()
            stage.ink=context.hexColor(R.color.ink);stage.accent=context.hexColor(if(moves.sceneAccent)R.color.accent else R.color.ink)
            moves.scene.render(canvas,stage,heard)
            if(isShown&&ValueAnimator.areAnimatorsEnabled())postInvalidateDelayed(32)
        }
    }
    private val primary = button(R.string.walkie_talk,true,::primaryAction)
    private val discard = button(R.string.walkie_discard) { cancelTurn() }
    private val copy = button(R.string.walkie_copy) { copyDraft() }
    private val listenCopy = button(R.string.walkie_listen_copy) { copiedReply()?.let(::readText) }
    private val listenField = button(R.string.walkie_listen_field) {
        if(!valid())return@button leave()
        when(val selected=ime.engine.readable()) { is Readable.Text -> readText(selected.text);else -> notice(R.string.walkie_no_text) }
    }
    private val actions=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;orientation=HORIZONTAL }
    private val hold = Runnable {
        if(holding && turn.state==WalkieTurn.State.Idle && valid()) { held=true;startTurn() }
    }
    private val watch = object : Runnable {
        override fun run() {
            if(turn.state==WalkieTurn.State.Closed)return
            if(!valid() || (turn.state in setOf(WalkieTurn.State.Recording,WalkieTurn.State.Decoding) &&
                    ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED))return leave()
            postDelayed(this,180)
        }
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();post(watch)}
    override fun onDetachedFromWindow(){close();super.onDetachedFromWindow()}
    init {
        orientation=VERTICAL;setPadding(dp(10),dp(5),dp(10),dp(8))
        addView(LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(barKey(context,ImageView(context).apply { setImageResource(R.drawable.ic_cancel) },VoiceShape.Scallop,leave).apply { contentDescription=strings(R.string.walkie_close) },LayoutParams(dp(46),dp(46)))
            addView(header,LayoutParams(0,-2,1f))
        },LayoutParams(-1,-2))
        addView(status,LayoutParams(-1,-2))
        addView(paper,LayoutParams(-1,0,1f).apply { bottomMargin=dp(5) })
        addView(signal,LayoutParams(-1,dp(26)))
        addView(primary,LayoutParams(-1,-2).apply { topMargin=dp(5);bottomMargin=dp(4) })
        addView(actions,LayoutParams(-1,-2))
        val listener=View.OnTouchListener { v,event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { if(!v.isEnabled)return@OnTouchListener true; holding=true; held=false;v.isPressed=true;if(turn.state==WalkieTurn.State.Idle)postDelayed(hold,220);true }
                MotionEvent.ACTION_UP -> { val was=held;holding=false;held=false;removeCallbacks(hold);v.isPressed=false
                    if(was)finishTurn() else if(v.isEnabled)v.performClick();true }
                MotionEvent.ACTION_CANCEL -> { val was=held;holding=false;held=false;removeCallbacks(hold);v.isPressed=false;if(was)cancelTurn();true }
                else -> true
            }
        }
        primary.setOnTouchListener(listener)
        show()
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        // A short landscape keyboard still reserves its editor and gives touch targets priority over decoration.
        val signalHeight=dp(if(h < dp(220))16 else 26)
        if(signal.layoutParams.height!=signalHeight)signal.layoutParams=signal.layoutParams.apply {height=signalHeight}
    }

    private fun valid() = turn.state!=WalkieTurn.State.Closed && connection!=null && connection===ime.currentInputConnection &&
        original?.packageName==ime.currentInputEditorInfo?.packageName && original?.fieldId==ime.currentInputEditorInfo?.fieldId &&
        ime.editorSession==session && ime.acceptsPaste(session) && ime.isInputViewShown && allowed(ime)
    private fun notice(id: Int){message=strings(id);show()}
    private fun row(vararg buttons: View) {
        actions.removeAllViews()
        actions.layoutParams=actions.layoutParams.apply { height=if(turn.state==WalkieTurn.State.Reading)dp(52) else -2 }
        buttons.forEachIndexed { index,view -> actions.addView(view,LayoutParams(0,if(view is ReadBar)-1 else -2,1f).apply { if(index>0)marginStart=dp(5) }) }
    }
    private fun show() {
        if(turn.state==WalkieTurn.State.Closed)return
        val mode=turn.state
        status.text=message.ifEmpty { strings(when(mode){ WalkieTurn.State.Idle->R.string.walkie_ready;WalkieTurn.State.Recording->R.string.walkie_recording;WalkieTurn.State.Decoding->R.string.walkie_thinking;WalkieTurn.State.Review->R.string.walkie_review;WalkieTurn.State.Reading->R.string.walkie_reading;else->R.string.walkie_ready }) }
        transcript.text=turn.draft ?: strings(if(mode==WalkieTurn.State.Idle)R.string.walkie_instruction else if(mode==WalkieTurn.State.Recording)R.string.walkie_release else if(mode==WalkieTurn.State.Decoding)R.string.walkie_thinking else R.string.walkie_reply)
        primary.text=strings(when(mode){WalkieTurn.State.Idle->R.string.walkie_talk;WalkieTurn.State.Recording->R.string.walkie_stop;WalkieTurn.State.Decoding->R.string.walkie_thinking;WalkieTurn.State.Review->R.string.walkie_insert;WalkieTurn.State.Reading->R.string.walkie_reading;else->R.string.walkie_talk})
        primary.isEnabled=mode in setOf(WalkieTurn.State.Idle,WalkieTurn.State.Recording,WalkieTurn.State.Review)
        primary.visibility=if(mode==WalkieTurn.State.Reading)GONE else VISIBLE
        primary.alpha=if(primary.isEnabled)1f else .55f
        when(mode){WalkieTurn.State.Idle->row(listenCopy,listenField);WalkieTurn.State.Review->row(copy,discard);WalkieTurn.State.Recording,WalkieTurn.State.Decoding->row(discard);WalkieTurn.State.Reading->readingBar?.let{ if(it.parent==null)row(it) };else->Unit}
    }
    private fun primaryAction() = when(turn.state){WalkieTurn.State.Idle->startTurn();WalkieTurn.State.Recording->finishTurn();WalkieTurn.State.Review->insertDraft();else->Unit}
    private fun startTurn() {
        if(!valid())return leave()
        if(ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return notice(R.string.audio_permission)
        val take=turn.begin(session)?:return
        message="";show()
        if(!ime.beginWalkieTurn(this,take)){turn.settled(session);if(message.isEmpty())notice(R.string.walkie_unavailable)else show()}
    }
    private fun finishTurn() { if(!valid())return leave();if(turn.finish(session)){message="";show();ime.finishWalkieTurn(this)} }
    fun heard(take: Long,owner: Int,words: String) {
        if(!valid())return leave()
        if(turn.heard(owner,take,words)){message="";show()}
    }
    fun phase(phase: SpeechPhase,hint: String?) {
        if(turn.state==WalkieTurn.State.Closed)return
        signal.state(phase)
        if(phase==SpeechPhase.Transcribing)turn.finish(session)
        if(phase==SpeechPhase.Idle) { turn.settled(session);if(turn.state==WalkieTurn.State.Idle&&!hint.isNullOrBlank())message=hint }
        show()
    }
    fun level(value: Float){signal.level(value)}
    private fun cancelTurn() {
        if(!valid())return leave()
        val capturing=turn.state in setOf(WalkieTurn.State.Recording,WalkieTurn.State.Decoding)
        turn.discard();message="";signal.state(SpeechPhase.Idle);if(capturing)ime.cancelWalkieTurn(this);show()
    }
    private fun copyDraft() {
        if(!valid())return leave()
        val words=turn.draft?:return
        val copied=runCatching { val clipboard=context.getSystemService(ClipboardManager::class.java)?:return@runCatching false;clipboard.setPrimaryClip(ClipData.newPlainText(strings(R.string.walkie_mode),words));true }.getOrDefault(false)
        notice(if(copied)R.string.walkie_copied else R.string.walkie_insert_failed)
    }
    private fun insertDraft() {
        if(!valid())return leave()
        if(turn.insert(session) { words ->
            if(!valid())false else {
                val done=runCatching { ime.engine.unmark();connection?.commitText(words,1)==true }.getOrDefault(false)
                if(done)runCatching { ime.engine.pasted() }
                done
            }
        })notice(R.string.walkie_inserted) else notice(R.string.walkie_insert_failed)
    }
    private fun copiedReply(): String? {
        if(!valid()){leave();return null}
        val clipboard=context.getSystemService(ClipboardManager::class.java)?:return null
        // The reply is read only in response to this labelled tap; no clipboard listeners, URI loads or sensitive clips.
        val description=runCatching { clipboard.primaryClipDescription }.getOrNull()
        if(description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE",false)==true || description?.hasMimeType("text/*")!=true){notice(R.string.walkie_no_reply);return null}
        val text=runCatching{clipboard.primaryClip?.getItemAt(0)?.text?.toString()}.getOrNull()
        if(text.isNullOrBlank()||text.length>ReadAloud.MOST){notice(R.string.walkie_no_reply);return null}
        return text
    }
    private fun readText(words: String) {
        if(!valid())return leave()
        if(words.isBlank()||words.length>ReadAloud.MOST||!turn.read(session))return
        message="";val bar=ReadBar(context,stop=::stopReader){reader?.let{if(it.state==ReadAloud.State.Paused)it.resume()else it.pause()}}
        readingBar=bar;show()
        val read=runCatching { ReadAloud(context,words,ime.engine.writes?:Locale.getDefault().language,tell={now->
            if(reader===now&&valid()){bar.show(now);when(now.state){ReadAloud.State.Over->stopReader();ReadAloud.State.NoVoice->{stopReader();notice(R.string.read_no_voice)};ReadAloud.State.Failed->{stopReader();notice(R.string.read_failed)};ReadAloud.State.Blocked->{stopReader();notice(R.string.read_blocked)};ReadAloud.State.Stalled->{stopReader();notice(R.string.read_stalled)};else->Unit}}
        },word=bar::beat) }.getOrElse { stopReader();notice(R.string.read_failed);return }
        reader=read;bar.show(read)
        when(read.state){ReadAloud.State.Over->stopReader();ReadAloud.State.NoVoice->{stopReader();notice(R.string.read_no_voice)};ReadAloud.State.Failed->{stopReader();notice(R.string.read_failed)};ReadAloud.State.Blocked->{stopReader();notice(R.string.read_blocked)};ReadAloud.State.Stalled->{stopReader();notice(R.string.read_stalled)};else->Unit}
    }
    private fun stopReader(){reader?.stop();reader=null;readingBar=null;turn.readEnded();show()}
    fun close() {
        if(turn.state==WalkieTurn.State.Closed)return
        val capturing=turn.state in setOf(WalkieTurn.State.Recording,WalkieTurn.State.Decoding)
        turn.close();holding=false;held=false;removeCallbacks(hold);removeCallbacks(watch);signal.state(SpeechPhase.Idle);reader?.stop();reader=null;readingBar=null
        if(capturing)ime.cancelWalkieTurn(this)
    }
    companion object {
        fun allowed(ime: HexKeyboard)=ime.engine.mayReadAloud&&!ime.engine.exerciseField&&ime.currentInputConnection!=null&&MeetingLink.live==null&&AnnotateLink.live==null
    }
}
