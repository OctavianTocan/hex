package ly.anoma.hex.keyboard

import android.content.Context
import android.text.TextUtils
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.Moves
import ly.anoma.hex.useInter

internal class PhraseRow(context: Context, private val ime: HexKeyboard, private val preview: DraftPreview) : LinearLayout(context) {
    private val moves = Moves.of(context)
    var changed: () -> Unit = {}
    @Volatile private var revision = 0
    private var acceptVisible: (() -> Boolean)? = null
    fun acceptSpace(): Boolean {
        val accept = acceptVisible ?: return false
        val shown = !completing && label.isShown && label.isLaidOut && label.text.isNotBlank() &&
            label.layout?.let { it.lineCount == 1 && it.getEllipsisCount(0) == 0 && it.text.toString() == label.text.toString() } == true
        if (!moves.acceptSpace || !moves.phrases || correcting || !(preview.visiblePrediction || shown) ||
            anchor != ime.engine.selectionStart) return false
        clear()
        return accept()
    }
    private var completing = false
    private var anchor = -1
    private var correctedAt: Int? = null
    val correcting get() = correctedAt != null
    private val expire = Runnable { clear() }
    private val label = TextView(context).apply {
        gravity = Gravity.CENTER
        useInter(550)
        textSize = 16f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(context.getColor(R.color.ink))
    }
    private val dismiss = ImageView(context).apply {
        contentDescription = context.getString(R.string.own_phrase_dismiss)
        setImageResource(R.drawable.ic_cancel)
        setColorFilter(context.getColor(R.color.ink))
        scaleType = ImageView.ScaleType.CENTER
        setOnClickListener { clear() }
    }
    val rowHeight = (44 * resources.displayMetrics.density).toInt()
    init {
        visibility = GONE
        setBackgroundColor(context.getColor(R.color.sheet))
        addView(label, LayoutParams(0, -1, 1f))
        addView(dismiss, LayoutParams(rowHeight, -1))
    }

    private val predict = Runnable {
        val at = revision
        if (moves.phrases && isAttachedToWindow) ime.engine.predictPhrase(moves.phraseLength, moves.phraseThreshold, moves.phraseModel, { at == revision }) { phrase, accept ->
            if (at == revision && isAttachedToWindow && moves.phrases) {
                dismiss.contentDescription = context.getString(R.string.own_phrase_dismiss)
                label.text = phrase
                label.contentDescription = context.getString(R.string.own_phrase_insert, phrase)
                label.setOnClickListener {
                    if (at == revision && moves.phrases) { clear(); accept() }
                }
                anchor = ime.engine.selectionStart
                acceptVisible = accept
                visibility = VISIBLE; changed()
                if (moves.phraseCursor) post { if (at == revision) preview.show(phrase, false, phrase = true) }
            }
        }
    }
    fun suggests(view: android.view.View) = !correcting && view === label
    fun schedule() { if (moves.phrases) postDelayed(predict, moves.phrasePause.toLong()) }
    // A word in progress already has an acceptance target in the three suggestion slots.
    fun completion(typed: String, suffix: String) {
        if (!moves.phrases || !moves.phraseCursor || suffix.isBlank()) return
        val at = revision
        postDelayed({
            if (at == revision && isAttachedToWindow && ime.engine.atEnd()) {
                acceptVisible = ime.engine.completion(typed, suffix) ?: return@postDelayed
                completing = true
                anchor = ime.engine.selectionStart
                preview.show(suffix, false)
            }
        }, minOf(100L, moves.phrasePause.toLong()))
    }
    /** Some editors ignore the composing underline. Give the same correction an explicit undo target. */
    fun correction(changes: List<Pair<String, String>>, caret: Int) {
        clear()
        val at = revision
        if (!ly.anoma.hex.own.GrammarSettings.notice(context)) return
        correctedAt = caret
        val message = SpannableStringBuilder()
        for ((old, new) in changes) {
            if (message.isNotEmpty()) message.append("   ·   ")
            message.append(old).append(" → ")
            val start = message.length
            message.append(new)
            message.setSpan(UnderlineSpan(), start, message.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        label.text = message
        label.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_undo, 0, 0, 0)
        label.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(label.currentTextColor)
        label.setPadding(rowHeight / 4, 0, 0, 0)
        label.contentDescription = context.getString(R.string.own_sentence_notice, message)
        dismiss.contentDescription = context.getString(R.string.own_sentence_close)
        label.setOnClickListener {
            if (at == revision) { clear(); ime.engine.undoAutocorrection() }
        }
        visibility = VISIBLE; changed()
        postDelayed(expire, 2400)
    }
    fun selectionMoved(start: Int, end: Int) {
        // A punctuation press can report an intermediate caret before the replacement.
        if (start != end || (visibility == VISIBLE || completing) && start != (correctedAt ?: anchor) &&
            !(correcting && ime.engine.canUndoAutocorrection)) clear()
    }
    fun clear() {
        revision++
        ly.anoma.hex.own.PhoneWriter.stopPrediction()
        acceptVisible = null
        if (completing) { preview.clear(); completing = false }
        removeCallbacks(expire)
        if (correcting) {
            correctedAt = null
            label.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
            label.setPadding(0, 0, 0, 0)
        }
        removeCallbacks(predict)
        if (visibility == VISIBLE) {
            visibility = GONE; changed()
            label.text = ""; label.contentDescription = null; label.setOnClickListener(null)
            preview.clear()
        }
    }
}
