package ly.anoma.hex.own

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import android.view.WindowInsetsController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.colorResource
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import java.io.FileOutputStream

/** A pair of palettes. Game themes also carry the inspiration for search and attribution. */
internal class Theme(val id: String, val name: String, val day: Palette, val night: Palette, val game: String? = null)

/** Where a theme comes from, which its name tells when others are called the same. */
private enum class Source(val file: String, val named: (String) -> String) {
    /** Gboard's own. The first of them, in the phone's colours, is not in the file: [GoogleThemes] makes it. */
    Google("google.txt", { if (it == "Google") "Gboard" else "Gboard $it" }),
    /** OpenCode's desktop app and its command line draw most of theirs differently, so both are here. */
    Desktop("opencode.txt", { it }),
    CommandLine("opencode-cli.txt", { "$it Terminal" }),
    /** Those people use most in their editors and terminals. */
    Popular("popular.txt", { it }),
    Games("games.txt", { it }),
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
    /** What the colours in [loader] were made from. */
    private var made: List<Any?>? = null
    /** Counts the changes, for the pages that are open ([Dressed]). */
    var changes by mutableIntStateOf(0)
        private set
    private val watchers = mutableSetOf<() -> Unit>()

    /** The phone's own colours, which follow its wallpaper, then those in the files by their names, all as somebody painted them. */
    fun all(context: Context): List<Theme> {
        val painted = Paint.painted(saved(context))
        return plain(context).map { one ->
            if (one.id !in painted) one
            else Theme(one.id, one.name, paint(context, one.id, night = false).on(one.day), paint(context, one.id, night = true).on(one.night), one.game)
        }
    }
    /** The same as they come. */
    fun plain(context: Context): List<Theme> = listOf(GoogleThemes.phone(context)) + filed(context)
    fun paint(context: Context, id: String, night: Boolean) = Paint.of(saved(context), id, night)
    fun paint(context: Context, id: String, night: Boolean, paint: Paint) { Paint.put(saved(context), id, night, paint); redress(context) }

    private fun filed(context: Context): List<Theme> = known ?: Source.entries.flatMap { from ->
        context.assets.open("themes/${from.file}").bufferedReader().useLines { lines ->
            lines.map { line ->
                val parts = line.split('\t')
                val (id, name, day, night) = parts
                Theme(id, from.named(name), palette(day), palette(night), parts.getOrNull(4))
            }.toList()
        }
    }.sortedBy { it.name.lowercase() }.also { known = it }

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
                if (chosen(app) != GoogleThemes.PHONE) return
                val phone = all(app).first()
                if (phone.day != shown?.day || phone.night != shown?.night) redress(app)
            }
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        })
    }

    /** Has `context` look its colours up in the chosen theme. */
    fun wear(context: Context) = context.resources.addLoaders(loader)

    fun choose(context: Context, id: String = chosen(context), shade: Shade = shade(context)) {
        if (id == chosen(context) && shade == shade(context)) return
        saved(context).edit { putString("id", id); putInt("shade", shade.ordinal) }
        redress(context)
    }

    /** Gboard's whole look or Hex's own, keys and colours at once: the page and the keyboard change a single time. */
    fun wholeLook(context: Context, gboard: Boolean) {
        KeyLook(context).shape(gboard)
        saved(context).edit { putString("id", if (gboard) GoogleThemes.PHONE else HEX) }
        redress(context)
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
        // Another set of colours makes Android build all of the app's resources anew, so only when they are others.
        val from = listOf(id, shade, theme?.day, theme?.night, KeyLook(context).borders)
        if (from == made) return
        // The ones before are not closed: what is still being drawn may look into them. They go once nothing does.
        loader.providers = if (theme == null || id == HEX && shade == Shade.Automatic && HEX !in Paint.painted(saved(context))) emptyList() else listOf(provider(context, theme, shade))
        made = from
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

    /** Puts the theme on every screen before it is made. */
    private object Dress : Application.ActivityLifecycleCallbacks {
        override fun onActivityPreCreated(activity: Activity, state: Bundle?) = wear(activity)
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}

/** Counts [Themes.changes] for what is inside: everything there is drawn again when it moves on, and keeps its state. */
private val LocalChange = staticCompositionLocalOf { 0 }

/** Has [content] follow the colours while it is open. Android doesn't tell a page that its colours have changed. */
@Composable
internal fun Dressed(content: @Composable () -> Unit) = CompositionLocalProvider(LocalChange provides Themes.changes, content = content)

/** The window behind the page and the phone's icons over it, in the theme's colours. */
@Composable
internal fun DressWindow(activity: Activity) {
    val page = colorResource(R.color.page).toArgb()
    val light = booleanResource(R.bool.light_bars)
    LaunchedEffect(page, light) {
        val window = activity.window
        window.setBackgroundDrawable(ColorDrawable(page))
        val both = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (light) both else 0, both)
    }
}
