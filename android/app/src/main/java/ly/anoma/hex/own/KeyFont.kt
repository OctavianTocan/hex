package ly.anoma.hex.own

import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.FontFamily as NativeFontFamily
import android.graphics.fonts.Font as NativeFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import ly.anoma.hex.R
import ly.anoma.hex.inter

/** The fonts the keys can have. [title] is the font's name, or null for the phone's own. A font with a [bold] file has just
 * the two weights; every other one has all of them in [file]. Letters a font lacks come from the phone's. */
internal enum class KeyFont(val title: String?, private val file: Int, private val bold: Int = 0) {
    Google("Google Sans", R.font.font_google),
    OpenCode("OpenCode", R.font.font_openmono, R.font.font_openmono_bold),
    Inter("Inter", R.font.inter_variable),
    Phone(null, 0),
    Geist("Geist", R.font.font_geist),
    Nunito("Nunito", R.font.font_nunito),
    Lexend("Lexend", R.font.font_lexend),
    Atkinson("Atkinson", R.font.font_atkinson),
    JetBrains("JetBrains Mono", R.font.font_jetbrains),
    SpaceGrotesk("Space Grotesk", R.font.font_spacegrotesk),
    Oxanium("Oxanium", R.font.font_oxanium),
    Sora("Sora", R.font.font_sora),
    Manrope("Manrope", R.font.font_manrope),
    PixelifySans("Pixelify Sans", R.font.font_pixelifysans),
    Orbitron("Orbitron", R.font.font_orbitron),
    Outfit("Outfit", R.font.font_outfit),
    Exo2("Exo 2", R.font.font_exo2),
    BricolageGrotesque("Bricolage Grotesque", R.font.font_bricolagegrotesque),
    ChivoMono("Chivo Mono", R.font.font_chivomono),
    Comfortaa("Comfortaa", R.font.font_comfortaa),
    Rubik("Rubik", R.font.font_rubik);

    /** For Compose, in its regular weight. */
    val family: FontFamily get() = when (this) {
        Phone -> FontFamily.SansSerif
        Inter -> inter
        else -> FontFamily(Font(file))
    }

    fun typeface(resources: Resources, weight: Int): Typeface = made.getOrPut(this to weight) {
        if (this == Phone) return@getOrPut Typeface.create(Typeface.SANS_SERIF, weight, false)
        val font = if (bold != 0) NativeFont.Builder(resources, if (weight >= 600) bold else file).build()
            else NativeFont.Builder(resources, file).setWeight(weight)
                .setFontVariationSettings(if (this == Inter) "'wght' $weight, 'opsz' 14" else "'wght' $weight").build()
        Typeface.CustomFallbackBuilder(NativeFontFamily.Builder(font).build()).setSystemFallback("sans-serif").build()
    }

    private companion object {
        /** One typeface per font and weight: a new one for every label would fill the keyboard's memory. */
        val made = HashMap<Pair<KeyFont, Int>, Typeface>()
    }
}
