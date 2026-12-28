package ly.anoma.hex.own

import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import kotlin.math.roundToInt

/** Part of SpeechMenu. The title and back control stay above its scroll area. */
internal fun GrammarReview.fill(body: LinearLayout, redraw: () -> Unit, close: () -> Unit) {
    val context = body.context
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    fun label(words: CharSequence, size: Float, color: Int = R.color.ink, weight: Int = 450) = TextView(context).apply {
        text = words; textSize = size; typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, weight, false); setTextColor(context.getColor(color))
        setPadding(dp(6), dp(3), dp(6), dp(3))
    }
    fun button(name: Int, main: Boolean = false, action: () -> Unit) =
        label(context.getString(name), 15f, if (main) R.color.accent_ink else R.color.ink, 550).apply {
            isFocusable = true; gravity = Gravity.CENTER; minimumHeight = dp(44)
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat(); setColor(context.getColor(if (main) R.color.accent else R.color.key))
            }
            setOnClickListener { action() }
        }
    val page = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10), 0, dp(10), dp(6))
    }
    body.addView(page, LinearLayout.LayoutParams(-1, -2))
    highlight()
    val one = current
    val heading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    val title = one?.kind ?: if (selected) R.string.grammar_selection else R.string.grammar
    val position = if (one != null && issues.size > 1) "   ·   " + context.getString(R.string.grammar_position, index + 1, issues.size) else ""
    if (one != null || selected)
        heading.addView(label(context.getString(title) + position, 14f, R.color.ink, 600), LinearLayout.LayoutParams(0, -2, 1f))
    if (canUndo) heading.addView(button(R.string.own_tool_undo) { change(true); redraw() })
    if (issues.size > 1) heading.addView(button(R.string.grammar_next) { next(); redraw() },
        LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
    if (heading.childCount > 0) page.addView(heading)
    if (one != null) {
        val (left, right) = this.context(one)
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(9))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(context.getColor(R.color.key))
            }
        }
        page.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(4) })
        fun visible(text: String) = if (one.kind == R.string.grammar_spacing) text.replace(" ", "·") else text
        val pair = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val from = label(visible(one.original), 18f, R.color.quiet, 500).apply {
            paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            gravity = Gravity.CENTER
        }
        val to = label(visible(one.suggestion), 19f, R.color.ink, 700).apply {
            gravity = Gravity.CENTER
            setPadding(dp(7), dp(6), dp(7), dp(6))
        }
        pair.contentDescription = context.getString(R.string.grammar_change, one.original, one.suggestion)
        pair.addView(from, LinearLayout.LayoutParams(0, -2, 1f))
        pair.addView(label("→", 17f))
        pair.addView(to, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(pair)
        val sentence = SpannableStringBuilder(left)
        val start = sentence.length
        sentence.append(visible(one.suggestion))
        sentence.setSpan(StyleSpan(android.graphics.Typeface.BOLD), start, sentence.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sentence.append(right)
        card.addView(label(sentence, 16f).apply { setPadding(dp(6), dp(10), dp(6), dp(3)) })
        card.addView(label(context.getString(one.why), 14f, R.color.quiet))
    } else {
        val description = when (state) {
            GrammarReview.State.Empty -> R.string.grammar_empty
            GrammarReview.State.Changed -> R.string.grammar_changed
            GrammarReview.State.Unavailable -> R.string.grammar_unavailable
            GrammarReview.State.TooLong -> R.string.grammar_long
            GrammarReview.State.Applied, GrammarReview.State.Ignored -> R.string.grammar_finished
            GrammarReview.State.Ready -> if (quick) R.string.grammar_clean else R.string.grammar_manual
        }
        page.addView(label(context.getString(description), 16f).apply { minimumHeight = dp(56); gravity = Gravity.CENTER_VERTICAL })
    }
    val row = LinearLayout(context)
    page.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    fun action(key: TextView) = row.addView(key, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
    if (one == null) {
        if (state == GrammarReview.State.Changed) action(button(R.string.grammar_again) { open(); redraw() })
        action(button(R.string.grammar_done, true, close))
    } else {
        action(button(R.string.grammar_ignore) { ignore(); redraw() })
        action(button(R.string.grammar_apply, true) { change(false); redraw() })
    }
    if (checking) page.addView(button(R.string.own_model_stop) { stopReview(); redraw() })
    if (checking) page.addView(label(context.getString(R.string.grammar_checking), 14f, R.color.quiet))
    feedback?.let { page.addView(label(context.getString(it), 14f, R.color.quiet)) }
    if (quick && canCheck) page.addView(label("Quick check · h4x rules",14f,R.color.quiet))
    reviewProvider?.let { page.addView(label(it,14f,R.color.quiet)) }
    if (canCheck && PhoneWriter.available(context, true)) {
        page.addView(button(if (PhoneWriter.ready(context, true)) R.string.grammar_nano else R.string.grammar_deep) {
            deeper(redraw)
        }.apply { text = context.getString(R.string.grammar_using, writingName(context, true)) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    } else if (canCheck) {
        val reason = when {
            PhoneWriter.choice(context, true)?.model?.broken(context) == true -> R.string.own_writing_broken
            PhoneWriter.shortOfMemory(context, true) -> R.string.own_rewrite_memory
            !Language.able && PhoneWriter.status.value == PhoneWriter.Status.Unsupported -> R.string.own_rewrite_unable
            else -> null
        }
        reason?.let { page.addView(label(context.getString(it), 14f, R.color.quiet)) }
        if (reason != R.string.own_rewrite_unable)
            page.addView(button(if (reason == null) R.string.grammar_setup else R.string.own_rewrite_open) { settings() },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }
    if (Grammar.live(context) || GrammarSettings.automatic(context)) page.addView(label(context.getString(if (muted) R.string.grammar_resume else R.string.grammar_pause),
        14f, R.color.quiet).apply {
        gravity = Gravity.CENTER; isFocusable = true; minimumHeight = dp(44)
        setOnClickListener { pause(); redraw() }
    })
}
