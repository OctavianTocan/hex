package ly.anoma.hex.own

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.barKey
import ly.anoma.hex.useInter

/** Meetings from the keyboard: one tap records and nothing else opens. While the keyboard is on the screen Android counts h4x as in
 * sight, so its microphone may stay on afterwards. */
internal object MeetingStart {
    /** How long the recorder may take to say that it is there. */
    private const val LATE_MS = 4_000L

    /** The keyboard's meeting key: records, or shows the meeting that is recording already. */
    fun tap(ime: HexKeyboard) {
        val live=MeetingLink.live
        if(live==null&&(AnywhereLink.detachedRecording||AnywhereLink.keyboardRecording)){Toast.makeText(ime,R.string.audio_busy,Toast.LENGTH_SHORT).show();return}
        if(live?.controlsVisible==true||live!=null&&AnywhereLink.ownsRecorder(AnywhereAction.Meeting)){
            Toast.makeText(ime,R.string.meeting_bar_tell,Toast.LENGTH_SHORT).show();return
        }
        if(live!=null){if(live.stopping||!ime.showMeeting())openLibrary(ime);return}
        // First actual participant disclosure and missing native permissions use the compact launcher.
        if(!MeetingStore(ime).told||!allowed(ime)||runCatching{ime.startForegroundService(RecordingOutcomes.offer(ime,Intent(ime,MeetingService::class.java).setAction(MeetingService.START)))}.isFailure)
            return RecorderLauncher.open(ime,RecorderLauncher.Kind.Meeting)
        val asked=SystemClock.elapsedRealtime()
        if(!android.provider.Settings.canDrawOverlays(ime)&&!ime.showMeeting())Toast.makeText(ime,R.string.meeting_bar_tell,Toast.LENGTH_LONG).show()
        ime.window?.window?.decorView?.postDelayed({
            if(!ime.isInputViewShown)return@postDelayed
            val now=MeetingLink.live
            if(now==null&&MeetingLink.seen<asked)RecorderLauncher.open(ime,RecorderLauncher.Kind.Meeting)
            else if(now!=null&&!now.controlsVisible&&!now.stopping)ime.showMeeting()
        },LATE_MS)
    }
    private fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
        MeetingService.visible(context) && context.filesDir.usableSpace >= MeetingRules.START_ROOM
    fun openLibrary(ime: HexKeyboard) = ime.startActivity(Intent(ime, MeetingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The meeting that records, in the strip's place: Stop, for how long, and Pause. It goes by itself, or with the next key. */
internal class MeetingBar(private val ime: HexKeyboard, private val leave: () -> Unit) : LinearLayout(ime) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private val dot = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.hexColor(R.color.recording) }
        override fun onDraw(canvas: Canvas) = canvas.drawCircle(width / 2f, height / 2f, dp(4).toFloat(), paint)
    }
    private val time = text().apply { fontFeatureSettings = "tnum" }
    private val line = text().apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
    private val stopKey = barKey(context, PhoneGlyphView(context,R.drawable.ic_own_stop), VoiceShape.Scallop) { MeetingService.send(ime, MeetingService.STOP) }
    private val pauseIcon = PhoneGlyphView(context)
    private val pauseKey = barKey(context, pauseIcon, VoiceShape.Square) {
        MeetingLink.live?.takeUnless { it.unknown }?.let { MeetingService.send(ime, if (it.manual) MeetingService.RESUME else MeetingService.PAUSE); stay() }
    }
    private val fresh = MeetingLink.live == null
    private val heard: () -> Unit = ::draw
    private val tick = object : Runnable { override fun run() { draw(); postDelayed(this, 500) } }
    private val gone = Runnable { leave() }
    private var over = false
    private var said = 0

    init {
        gravity = Gravity.CENTER_VERTICAL
        stopKey.contentDescription = context.getString(R.string.meeting_stop)
        addView(stopKey, LayoutParams(dp(50), -1))
        addView(object:LinearLayout(context) {
            override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
                val painted=View.MeasureSpec.getSize(heightMeasureSpec)
                val space=ConcentricPill.labeled(painted,dp(8),dp(12))
                if(paddingStart!=space.leading||paddingEnd!=space.trailing)setPaddingRelative(space.leading,0,space.trailing,0)
                super.onMeasure(widthMeasureSpec,heightMeasureSpec)
            }
        }.apply {
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply { setColor(context.hexColor(R.color.key)); cornerRadius = dp(100).toFloat() }
            addView(dot, LayoutParams(dp(8), dp(8)))
            addView(time, LayoutParams(-2, -1).apply { marginStart = dp(8) })
            addView(line, LayoutParams(0, -1, 1f).apply { marginStart = dp(8) })
            isFocusable = true
            setOnClickListener { leave(); MeetingStart.openLibrary(ime) }
        }, LayoutParams(0, -1, 1f).apply { topMargin = dp(5); bottomMargin = dp(5) })
        addView(pauseKey, LayoutParams(dp(50), -1))
        draw()
    }
    private fun text() = TextView(context).apply {
        useInter(450); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); includeFontPadding = false; setTextColor(context.hexColor(R.color.ink)); gravity = Gravity.CENTER_VERTICAL
    }
    /** Long enough to read it, then the suggestions are back. */
    private fun stay() { removeCallbacks(gone); postDelayed(gone, STAYS_MS) }

    private fun draw() {
        val live = MeetingLink.live
        if(live?.controlsVisible==true){post{leave()};return}
        val stopping = live?.stopping == true || live == null && over
        if (stopping && !over) { over = true; stay() }
        time.text = if (live == null || stopping) "" else MeetingRules.clock(SystemClock.elapsedRealtime() - live.began)
        time.visibility = if (time.text.isEmpty()) GONE else VISIBLE
        dot.alpha = if (live == null || live.held || stopping) .3f else 1f
        val now = when {
            stopping -> R.string.meeting_bar_saved
            live == null -> R.string.meeting_bar_starting
            live.held -> meetingTitle(live.holds)
            live.silenced -> R.string.meeting_bar_taken
            fresh -> R.string.meeting_bar_tell
            else -> R.string.meeting_recording
        }
        // Said once by TalkBack, and read from the moment it records.
        if (now != said) { said = now; line.setText(now); if (now == R.string.meeting_bar_tell) stay() }
        pauseIcon.show(if (live?.manual == true) R.drawable.ic_own_play else R.drawable.ic_own_pause)
        pauseKey.contentDescription = context.getString(if (live?.manual == true) R.string.meeting_resume else R.string.meeting_pause)
        stopKey.isEnabled = live != null && !stopping; stopKey.alpha = if (stopKey.isEnabled) 1f else .4f
        pauseKey.isEnabled = live != null && !stopping && !live.unknown; pauseKey.alpha = if (pauseKey.isEnabled) 1f else .4f
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); MeetingLink.heard += heard; tick.run(); stay() }
    override fun onDetachedFromWindow() { MeetingLink.heard -= heard; removeCallbacks(tick); removeCallbacks(gone); super.onDetachedFromWindow() }
    private companion object { const val STAYS_MS = 6_000L }
}
