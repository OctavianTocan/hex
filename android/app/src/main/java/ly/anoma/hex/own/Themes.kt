package ly.anoma.hex.own

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.graphics.Color
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.view.drawToBitmap
import ly.anoma.hex.R
import java.io.FileOutputStream

/** Somebody else's theme in Hex's colours, by day and by night. scripts/own/themes.mjs makes OpenCode's. */
internal class Theme(val id: String, val name: String, val day: Palette, val night: Palette, val from: Source)

/** Where a theme comes from. The desktop app and the command line draw most of theirs differently, so both are here. */
internal enum class Source(val file: String, val title: Int) {
    /** Gboard's own. The first of them, in the phone's colours, is not in the file: [GoogleThemes] makes it. */
    Google("google.txt", R.string.own_theme_google),
    Desktop("opencode.txt", R.string.own_theme_desktop),
    CommandLine("opencode-cli.txt", R.string.own_theme_cli),
}

/** Hex's colours in the order of `NAMES` in themes.mjs. */
internal class Palette(private val colours: IntArray) {
    constructor(page: Int, sheet: Int, ink: Int, quiet: Int, rule: Int, keyboard: Int, key: Int, modifier: Int, pressed: Int, accent: Int,
                accentInk: Int) : this(intArrayOf(page, sheet, ink, quiet, rule, keyboard, key, modifier, pressed, accent, accentInk))
    val page get() = colours[0]
    val sheet get() = colours[1]
    val ink get() = colours[2]
    val quiet get() = colours[3]
    val rule get() = colours[4]
    val keyboard get() = colours[5]
    val key get() = colours[6]
    val modifier get() = colours[7]
    val pressed get() = colours[8]
    val accent get() = colours[9]
    val accentInk get() = colours[10]
    /** The keyboard's background when its letters have no keycaps, where the theme has another one for that. */
    val bare get() = colours.getOrElse(11) { keyboard }
    /** Whether dark writing belongs on it. */
    val light get() = ColorUtils.calculateLuminance(page) > 0.5

    override fun equals(other: Any?) = other is Palette && colours.contentEquals(other.colours)
    override fun hashCode() = colours.contentHashCode()
}

/** When a theme shows its dark colours. */
internal enum class Shade { Automatic, Light, Dark }

/**
 * The colours of the app and its keyboard. Hex names its colours in its resources, and a theme is a second set of the same
 * resources that Android looks into first, so nothing that draws has to know about themes. Without one, Hex is untouched.
 */
internal object Themes {
    private const val FILE = "own.theme"
    const val HEX = "hex"
    private val loader = ResourcesLoader()
    private var known: List<Theme>? = null
    private var shown: Theme? = null
    /** Counts the changes, so that the keyboard knows when what it shows is old. */
    var changes = 0
        private set
    private val watchers = mutableSetOf<() -> Unit>()

    /** The phone's own colours, which follow its wallpaper, then those in the files. */
    fun all(context: Context): List<Theme> = listOf(GoogleThemes.phone(context)) + filed(context)

    private fun filed(context: Context): List<Theme> = known ?: Source.entries.flatMap { from ->
        context.assets.open("themes/${from.file}").bufferedReader().useLines { lines ->
            lines.map { line ->
                val (id, name, day, night) = line.split('\t')
                Theme(id, name, palette(day), palette(night), from)
            }.toList()
        }
    }.also { known = it }

    private fun palette(words: String) = Palette(words.split(' ').map { Color.parseColor("#$it") }.toIntArray())

    fun chosen(context: Context): String = saved(context).getString("id", GoogleThemes.PHONE) ?: GoogleThemes.PHONE

    fun name(context: Context) = chosen(context).let { id -> all(context).firstOrNull { it.id == id }?.name }.orEmpty()

    fun shade(context: Context): Shade = Shade.entries[saved(context).getInt("shade", 0).coerceIn(Shade.entries.indices)]

    /** Whether the colours are a theme's, whose accent then marks the Enter key. */
    fun worn(context: Context) = chosen(context) != HEX

    /** Whether the keys are to be coloured by Gboard's rules: Enter like ?123 or always in the accent, a pop-up like its key. */
    fun gboard(context: Context) = chosen(context).let { it == GoogleThemes.PHONE || it.startsWith("google") }

    private fun saved(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Once, when the app's process starts. */
    fun start(app: Application) {
        // Hex's colours were the ones everybody began with. Now Gboard's are, so whoever still had them moves along once.
        saved(app).let { if (!it.getBoolean("gboardFirst", false)) it.edit { putBoolean("gboardFirst", true); if (chosen(app) == HEX) remove("id") } }
        put(app)
        wear(app)
        app.registerActivityLifecycleCallbacks(Dress)
        app.registerComponentCallbacks(object : ComponentCallbacks {
            // A new wallpaper brings new phone colours.
            override fun onConfigurationChanged(configuration: Configuration) {
                val phone = GoogleThemes.phone(app)
                if (chosen(app) == GoogleThemes.PHONE && (phone.day != shown?.day || phone.night != shown?.night)) redress(app)
            }
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        })
    }

    /** Has `context` look its colours up in the chosen theme. */
    fun wear(context: Context) = context.resources.addLoaders(loader)

    fun choose(activity: Activity, id: String = chosen(activity), shade: Shade = shade(activity)) {
        if (id == chosen(activity) && shade == shade(activity)) return
        saved(activity).edit { putString("id", id); putInt("shade", shade.ordinal) }
        Dress.keep(activity)
        redress(activity)
        activity.recreate()
    }

    /** Has the colours and the keyboard follow a change of theme or of [KeyLook]. */
    fun redress(context: Context) {
        put(context)
        changes++
        watchers.toList().forEach { it() }
    }

    fun watch(watcher: () -> Unit) { watchers += watcher }
    fun unwatch(watcher: () -> Unit) { watchers -= watcher }

    private fun put(context: Context) {
        val id = chosen(context)
        val shade = shade(context)
        val theme = all(context).firstOrNull { it.id == id }
        shown = theme
        val before = loader.providers
        loader.providers = if (theme == null || (id == HEX && shade == Shade.Automatic)) emptyList() else listOf(provider(context, theme, shade))
        before.forEach(ResourcesProvider::close)
    }

    private fun provider(context: Context, theme: Theme, shade: Shade): ResourcesProvider {
        val day = if (shade == Shade.Dark) theme.night else theme.day
        val night = if (shade == Shade.Light) theme.day else theme.night
        val borders = KeyLook(context).borders
        val table = ThemeTable(context.resources.getResourcePackageName(R.color.page))
        fun put(id: Int, name: String, colour: (Palette) -> Int) = table.colour(id, name, colour(day), colour(night))
        put(R.color.page, "page") { it.page }
        put(R.color.sheet, "sheet") { it.sheet }
        put(R.color.ink, "ink") { it.ink }
        put(R.color.quiet, "quiet") { it.quiet }
        put(R.color.rule, "rule") { it.rule }
        put(R.color.keyboard, "keyboard") { if (borders) it.keyboard else it.bare }
        put(R.color.key, "key") { it.key }
        put(R.color.modifier, "modifier") { it.modifier }
        put(R.color.emoji_pressed, "emoji_pressed") { it.ink and 0xffffff or 0x38000000 }
        put(R.color.pressed, "pressed") { it.pressed }
        put(R.color.accent, "accent") { it.accent }
        put(R.color.accent_ink, "accent_ink") { it.accentInk }
        table.flag(R.bool.light_bars, "light_bars", day.light, night.light)
        val file = Os.memfd_create("theme", 0)
        try {
            FileOutputStream(file).write(table.bytes())
            return ParcelFileDescriptor.dup(file).use { ResourcesProvider.loadFromTable(it, null) }
        } finally {
            Os.close(file)
        }
    }

    /** Puts the theme on every screen before it is made, and fades from the old colours to the new ones. */
    private object Dress : Application.ActivityLifecycleCallbacks {
        private var before: ImageView? = null

        fun keep(activity: Activity) {
            val shown = activity.window.decorView
            if (!shown.isLaidOut) return
            before = ImageView(activity.applicationContext).apply { setImageBitmap(shown.drawToBitmap()) }
        }

        override fun onActivityPreCreated(activity: Activity, state: Bundle?) = wear(activity)

        override fun onActivityPostResumed(activity: Activity) {
            val picture = before ?: return
            before = null
            val shown = activity.window.decorView as? ViewGroup ?: return
            picture.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            shown.addView(picture, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            picture.animate().alpha(0f).setDuration(320).withEndAction { shown.removeView(picture) }.start()
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
