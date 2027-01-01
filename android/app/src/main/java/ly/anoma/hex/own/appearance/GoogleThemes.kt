package ly.anoma.hex.own

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R

/** Gboard's dynamic colours: the ones Android takes from the wallpaper, in the roles Gboard gives them. */
internal object GoogleThemes {
    const val PHONE = "phone"

    fun phone(context: Context): Theme {
        if(android.os.Build.VERSION.SDK_INT < 31) {
            // Wallpaper-derived system tonal resources were introduced in Android 12. Use our bundled
            // classic day/night Gboard-style palette on Android 10/11, not nonexistent system colors.
            val row=context.assets.open("themes/google.txt").bufferedReader().useLines{lines->lines.first{it.startsWith("google\t")}.split('\t')}
            return Theme(PHONE,context.getString(R.string.theme_phone_classic),Themes.palette(row[2]),Themes.palette(row[3]))
        }
        fun colour(id: Int) = context.getColor(id)
        // Android has the neutral tones in steps of ten; Material's surfaces lie between two of them.
        fun between(darker: Int, lighter: Int, part: Float): Int {
            val from = DoubleArray(3); val to = DoubleArray(3); val mix = DoubleArray(3)
            ColorUtils.colorToLAB(colour(darker), from); ColorUtils.colorToLAB(colour(lighter), to)
            ColorUtils.blendLAB(from, to, part.toDouble(), mix)
            return ColorUtils.LABToColor(mix[0], mix[1], mix[2])
        }
        val day = Palette(
            page = between(android.R.color.system_neutral1_50, android.R.color.system_neutral1_10, 0.25f),
            sheet = Color.WHITE,
            ink = colour(android.R.color.system_neutral1_900),
            quiet = colour(android.R.color.system_neutral2_700),
            rule = ColorUtils.blendARGB(colour(android.R.color.system_neutral2_200), Color.WHITE, 0.5f),
            keyboard = between(android.R.color.system_neutral1_100, android.R.color.system_neutral1_50, 0.8f),
            key = Color.WHITE,
            modifier = colour(android.R.color.system_accent2_100),
            pressed = colour(android.R.color.system_neutral1_100),
            accent = colour(android.R.color.system_accent1_600),
            accentInk = Color.WHITE,
        )
        val high = between(android.R.color.system_neutral1_800, android.R.color.system_neutral1_700, 0.2f)
        val low = between(android.R.color.system_neutral1_900, android.R.color.system_neutral1_800, 0.2f)
        val night = Palette(
            page = between(android.R.color.system_neutral1_1000, android.R.color.system_neutral1_900, 0.6f),
            sheet = low,
            ink = colour(android.R.color.system_neutral1_100),
            quiet = colour(android.R.color.system_neutral2_200),
            rule = ColorUtils.blendARGB(colour(android.R.color.system_neutral2_700), low, 0.5f),
            keyboard = low,
            key = high,
            modifier = colour(android.R.color.system_accent2_700),
            pressed = colour(android.R.color.system_neutral2_700),
            accent = colour(android.R.color.system_accent1_200),
            accentInk = colour(android.R.color.system_accent1_800),
        )
        return Theme(PHONE, context.getString(R.string.own_theme_phone), day, night)
    }
}
