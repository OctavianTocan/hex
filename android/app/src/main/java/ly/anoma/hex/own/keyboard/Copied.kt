package ly.anoma.hex.own

import android.content.ClipData
import android.util.Patterns
import ly.anoma.hex.R

/** What the top bar can paste out of a copied text: all of it, and the link, address or number inside it, as on Google's
 * keyboard. */
internal object Copied {
    enum class Kind(val icon: Int) {
        Text(R.drawable.ic_clipboard), Link(R.drawable.ic_own_link), Mail(R.drawable.ic_own_mail), Phone(R.drawable.ic_own_phone),
        Code(R.drawable.ic_own_number)
    }
    class Part(val text: String, val kind: Kind)

    private const val MOST = 2
    /** Longer copies are looked through only this far. */
    private const val REACH = 4_000
    private val LINK = Regex("""(?:https?://|www\.)[^\s<>"“”]+""", RegexOption.IGNORE_CASE)

    /** The whole text first, then what is inside it. */
    fun parts(text: String): List<Part> {
        val whole = text.trim(); val seen = whole.take(REACH)
        val inside = ArrayList<Part>()
        fun add(found: String, kind: Kind) { if (inside.none { found in it.text }) inside.add(Part(found, kind)) }
        val links=LINK.findAll(seen).toList()
        val mail=found(Patterns.EMAIL_ADDRESS.matcher(seen))
        val phones=found(Patterns.PHONE.matcher(seen)).filter{it.first.count(Char::isDigit) in 9..15}
        // A clearly labelled number is more immediately useful than a second
        // incidental URL. Keep the whole copy and all existing part types.
        val blocked=links.map{it.range}+mail.map{it.second}+phones.map{it.second}
        CopyCode.candidates(seen,blocked).forEach{add(it,Kind.Code)}
        links.forEach { add(closed(it.value), Kind.Link) }
        mail.forEach { add(it.first, Kind.Mail) }
        phones.forEach { add(it.first.trim(), Kind.Phone) }
        val only = inside.singleOrNull()?.takeIf { it.text == whole }
        return listOf(Part(whole, only?.kind ?: Kind.Text)) + if (only != null) emptyList() else inside.take(MOST)
    }

    /** A sentence's own mark or bracket after a link is not the link's. */
    private fun closed(link: String): String {
        var end = link.length
        while (end > 0) {
            val last = link[end - 1]
            val open = when (last) { ')' -> '('; ']' -> '['; '}' -> '{'; else -> null }
            if (last in ".,;:!?'’*" || open != null && link.substring(0, end).let { all -> all.count { it == last } > all.count { it == open } }) end-- else break
        }
        return link.substring(0, end)
    }

    private fun found(matcher: java.util.regex.Matcher) = ArrayList<Pair<String,IntRange>>().apply { while (matcher.find()) add(matcher.group() to (matcher.start() until matcher.end())) }

    /** The text of what was copied: some apps copy a link as an address alone. */
    fun text(clip: ClipData): String? {
        val first = if (clip.itemCount > 0) clip.getItemAt(0) else return null
        return first.text?.toString()?.takeIf { it.isNotBlank() }
            ?: first.uri?.takeIf { it.scheme in listOf("http", "https", "mailto", "tel", "geo") }?.toString()
    }
}

/** The last dictations, to put in again. In memory only, and never one from a password or a private field. */
internal object SaidLately {
    private const val MOST = 5
    private const val LIFETIME_MS = 60 * 60 * 1000L
    private val said = ArrayDeque<Pair<Long, String>>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val expire = Runnable { recent() }
    private fun scheduleExpiry() {
        main.removeCallbacks(expire)
        val time = said.lastOrNull()?.first ?: return
        main.postDelayed(expire, (time + LIFETIME_MS - System.currentTimeMillis()).coerceIn(1L, LIFETIME_MS))
    }
    @Synchronized fun said(text: String) {
        val plain = text.trim()
        if (plain.isEmpty()) return
        said.removeAll { it.second == plain }
        said.addFirst(System.currentTimeMillis() to plain)
        while (said.size > MOST) said.removeLast()
        scheduleExpiry()
    }
    @Synchronized fun recent(): List<String> {
        val now = System.currentTimeMillis()
        said.removeAll { now - it.first !in 0 until LIFETIME_MS }
        scheduleExpiry()
        return said.map { it.second }
    }
    @Synchronized fun forget() { said.clear(); main.removeCallbacks(expire) }
}
