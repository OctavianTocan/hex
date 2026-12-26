package ly.anoma.hex.own

import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Part of SpeechMenu. The title and back control stay above its scroll area. */
internal fun GrammarReview.fill(body: LinearLayout, redraw: () -> Unit, close: () -> Unit) {
    val context = body.context
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    fun label(words: CharSequence, size: Float, color: Int = R.color.ink, weight: Int = 450) = TextView(context).apply {
        text = words; textSize = size; useInter(weight); setTextColor(context.getColor(color))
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
    val one = current
    val heading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    val title = one?.kind ?: if (selected) R.string.grammar_selection else R.string.grammar
    heading.addView(label(context.getString(title), 14f, R.color.quiet, 550), LinearLayout.LayoutParams(0, -2, 1f))
    if (canUndo) heading.addView(button(R.string.own_tool_undo) { change(true); redraw() })
    if (issues.size > 1) heading.addView(button(R.string.grammar_next) { next(); redraw() },
        LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
    page.addView(heading)
    if (one != null) {
        val (left, right) = this.context(one)
        val message = SpannableStringBuilder(left)
        fun span(style: Any, start: Int) = message.setSpan(style, start, message.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val from = message.length
        fun visible(text: String) = if (one.kind == R.string.grammar_spacing) text.replace(" ", "·") else text
        message.append(visible(one.original))
        span(StrikethroughSpan(), from)
        span(ForegroundColorSpan(context.getColor(R.color.quiet)), from)
        message.append("  ")
        val to = message.length
        message.append(visible(one.suggestion))
        span(StyleSpan(android.graphics.Typeface.BOLD), to)
        span(UnderlineSpan(), to)
        message.append(right)
        page.addView(label(message, 18f).apply {
            contentDescription = context.getString(R.string.grammar_change, one.original, one.suggestion)
        })
        page.addView(label(context.getString(one.why), 15f, R.color.quiet))
    } else {
        val description = when (state) {
            GrammarReview.State.Empty -> R.string.grammar_empty
            GrammarReview.State.Changed -> R.string.grammar_changed
            GrammarReview.State.Unavailable -> R.string.grammar_unavailable
            GrammarReview.State.TooLong -> R.string.grammar_long
            GrammarReview.State.Applied, GrammarReview.State.Ignored -> R.string.grammar_finished
            GrammarReview.State.Ready -> R.string.grammar_clean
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
    if (checking) page.addView(label(context.getString(R.string.grammar_checking), 14f, R.color.quiet))
    feedback?.let { page.addView(label(context.getString(it), 14f, R.color.quiet)) }
    if (canCheck && PhoneWriter.available(context)) {
        page.addView(button(if (PhoneWriter.ready(context)) R.string.grammar_nano else R.string.grammar_deep) {
            deeper(redraw)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    } else if (canCheck && (Language.able || PhoneWriter.status.value != PhoneWriter.Status.Unsupported)) page.addView(button(R.string.grammar_setup) { settings() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    if (Grammar.live(context)) page.addView(label(context.getString(if (muted) R.string.grammar_resume else R.string.grammar_pause),
        14f, R.color.quiet).apply {
        gravity = Gravity.CENTER; isFocusable = true; minimumHeight = dp(44)
        setOnClickListener { pause(); redraw() }
    })
}
