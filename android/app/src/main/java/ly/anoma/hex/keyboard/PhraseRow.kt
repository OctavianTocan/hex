package ly.anoma.hex.keyboard

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.Moves
import ly.anoma.hex.useInter

internal class PhraseRow(context: Context, private val ime: HexKeyboard, private val preview: DraftPreview) : LinearLayout(context) {
    private val moves = Moves.of(context)
    private var revision = 0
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
        if (moves.phrases && isAttachedToWindow) ime.engine.predictPhrase(moves.phraseLength, moves.phraseThreshold) { phrase, accept ->
            if (at == revision && isAttachedToWindow && moves.phrases) {
                label.text = phrase
                label.contentDescription = context.getString(R.string.own_phrase_insert, phrase)
                label.setOnClickListener {
                    if (at == revision && moves.phrases) { clear(); accept() }
                }
                visibility = VISIBLE
                if (moves.phraseCursor) post { if (at == revision) preview.show(phrase, false) }
            }
        }
    }
    fun schedule() { if (moves.phrases) postDelayed(predict, moves.phrasePause.toLong()) }
    fun clear() {
        revision++
        removeCallbacks(predict)
        if (visibility == VISIBLE) {
            visibility = GONE
            label.text = ""; label.contentDescription = null; label.setOnClickListener(null)
            preview.clear()
        }
    }
}
