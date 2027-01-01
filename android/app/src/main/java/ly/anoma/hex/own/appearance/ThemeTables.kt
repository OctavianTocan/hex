package ly.anoma.hex.own

import android.content.Context
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.annotation.RequiresApi
import java.io.FileOutputStream
import ly.anoma.hex.R

/** Keep these Android 11 classes out of the Android 10 runtime and verifier. */
@RequiresApi(30)
internal object ThemeTables {
    private val loader = ResourcesLoader()
    fun wear(context: Context) { context.resources.addLoaders(loader) }
    fun put(context: Context, theme: Theme?, shade: Shade, borders: Boolean) {
        // The ones before are not closed: what is still being drawn may look into them.
        loader.providers = if(theme == null) emptyList() else listOf(provider(context,theme,shade,borders))
    }

    private fun provider(context: Context, theme: Theme, shade: Shade, borders: Boolean): ResourcesProvider {
        val day = if (shade == Shade.Dark) theme.night else theme.day
        val night = if (shade == Shade.Light) theme.day else theme.night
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

}
