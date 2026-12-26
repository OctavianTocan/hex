package ly.anoma.hex.own

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import ly.anoma.hex.typing.TypingModel
import java.util.Locale
import java.util.TimeZone

/** Private typing, as Google's keyboard has it: while it is on nothing typed, copied or said is learned or kept. */
internal object PrivateTyping {
    private const val KEY = "private"
    private fun saved(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun on(context: Context) = saved(context).getBoolean(KEY, false)
    fun turn(context: Context, on: Boolean) {
        Pictures.excludeThrough(System.currentTimeMillis())
        if (on) SaidLately.forget()
        saved(context).edit { putBoolean(KEY, on) }
    }
}

/** The words that were held in the top bar and taken out: never suggested again, nor put in as a correction. */
internal object Unwanted {
    private const val KEY = "unwanted"
    private fun saved(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    @Volatile private var known: Set<String>? = null
    fun all(context: Context): Set<String> = known ?: saved(context).getStringSet(KEY, null).orEmpty().toSet().also { known = it }
    /** A backup put others in their place. */
    fun reread() { known = null }
    fun change(context: Context, word: String, unwanted: Boolean) {
        val plain = word.lowercase().replace('’', '\'')
        val next = if (unwanted) all(context) + plain else all(context) - plain
        known = next
        saved(context).edit { putStringSet(KEY, next) }
    }
}

/** Names people write that word lists leave out: the apps on this phone, countries, languages, big cities and well known
 * brands. They are never taken for typos and are completed with their capitals. */
internal object Names {
    private const val SHORTEST = 4
    /** A short rare place is more often a slip of an ordinary word. */
    private const val SHORTEST_PLACE = 6
    private val BRANDS = ("Android Anthropic Bluetooth Claude ChatGPT Discord Dropbox eBay Figma Firefox GitHub GitLab Gmail Google " +
        "Instagram iPhone Kotlin Lidl Linux LinkedIn MacBook Mastercard Messenger Microsoft Netflix Notion OpenAI OpenCode PayPal Pinterest Pixel " +
        "PlayStation Reddit Revolut Samsung Shopify Signal Slack Snapchat Spotify Strava Telegram TikTok Tinder Trello Twitch Uber Ubuntu " +
        "Vinted Vodafone WhatsApp Wikipedia Windows Xbox Xiaomi YouTube Zalando").split(' ')

    fun all(context: Context, language: String): List<String> {
        val words = LinkedHashMap<String, String>()
        fun add(name: String, shortest: Int) {
            for (word in name.split(' ', '-', '/', '_', '(', ')')) if (word.length in shortest..24 && word.all(Char::isLetter) && word.any(Char::isUpperCase))
                words.putIfAbsent(word.lowercase(), word)
        }
        BRANDS.forEach { add(it, SHORTEST) }
        val apps = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        runCatching {
            for (app in context.packageManager.queryIntentActivities(apps, 0)) add(app.loadLabel(context.packageManager).toString(), SHORTEST)
        }
        val here = Locale.forLanguageTag(language)
        for (country in Locale.getISOCountries()) add(Locale("", country).getDisplayCountry(here), SHORTEST_PLACE)
        for (zone in TimeZone.getAvailableIDs()) if (zone.startsWith("Europe/") || zone.startsWith("America/") || zone.startsWith("Asia/") ||
            zone.startsWith("Africa/") || zone.startsWith("Australia/")) zone.substringAfterLast('/').let { if ('_' !in it) add(it, SHORTEST_PLACE) }
        return words.values.toList()
    }

    /** The ones [model] doesn't have. */
    fun missing(context: Context, model: TypingModel) = all(context, model.language).filter { model.index(it.lowercase()) < 0 }
}

/** An address as it is said, "john dot smith at example dot com", the way it is written. Null when [text] is none. */
internal object SaidAddress {
    private val SIGNS = listOf(
        Regex("""\s*(?:\bat\b|\barroba\b|\bät\b|\barobase\b|\bchiocciola\b|\bkrøllalfa\b)\s*""", RegexOption.IGNORE_CASE) to "@",
        Regex("""\s*(?:\bdot\b|\bpunto\b|\bpunkt\b|\bpoint\b|\bponto\b|\bpunktum\b)\s*""", RegexOption.IGNORE_CASE) to ".",
        Regex("""\s*\b(?:underscore|guion bajo|guión bajo|unterstrich)\b\s*""", RegexOption.IGNORE_CASE) to "_",
        Regex("""\s*\b(?:dash|hyphen|minus|guion|guión|bindestrich|tiret|trattino)\b\s*""", RegexOption.IGNORE_CASE) to "-")
    private val ADDRESS = Regex("""[\w.+%-]+@[\w-]+(?:\.[\w-]+)+""")
    fun of(text: String): String? {
        var now = text.trim().trimEnd('.', ',', '!', '?')
        for ((said, sign) in SIGNS) now = said.replace(now, sign)
        return now.replace(Regex("\\s+"), "").lowercase().takeIf(ADDRESS::matches)
    }
}
