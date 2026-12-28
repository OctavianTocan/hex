package ly.anoma.hex.own

import android.content.Context
import android.content.Intent
import ly.anoma.hex.typing.TypingModel
import java.util.Locale
import java.util.TimeZone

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
