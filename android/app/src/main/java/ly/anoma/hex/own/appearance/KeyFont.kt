package ly.anoma.hex.own

import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.FontFamily as NativeFontFamily
import android.graphics.fonts.Font as NativeFont
import androidx.compose.ui.text.font.FontFamily
import ly.anoma.hex.R

/** The fonts the keys can have. [title] is the font's name, or null for the phone's own. A font with a [bold] file has just
 * the two weights; every other one has all of [weights], its own axis, in [file]. Letters a font lacks come from the phone's. */
internal enum class KeyFont(val title: String?, private val file: Int, private val bold: Int = 0, private val weights: IntRange = 100..900) {
    Google("Google Sans", R.font.font_google, weights = 400..700),
    OpenCode("OpenCode", R.font.font_openmono, R.font.font_openmono_bold),
    Inter("Inter", R.font.inter_variable),
    Phone(null, 0),
    Geist("Geist", R.font.font_geist),
    Nunito("Nunito", R.font.font_nunito, weights = 200..900),
    Lexend("Lexend", R.font.font_lexend),
    Atkinson("Atkinson", R.font.font_atkinson, weights = 200..800),
    JetBrains("JetBrains Mono", R.font.font_jetbrains, weights = 100..800),
    SpaceGrotesk("Space Grotesk", R.font.font_spacegrotesk, weights = 300..700),
    Oxanium("Oxanium", R.font.font_oxanium, weights = 200..800),
    Sora("Sora", R.font.font_sora, weights = 100..800),
    Manrope("Manrope", R.font.font_manrope, weights = 200..800),
    PixelifySans("Pixelify Sans", R.font.font_pixelifysans, weights = 400..700),
    Orbitron("Orbitron", R.font.font_orbitron, weights = 400..900),
    Outfit("Outfit", R.font.font_outfit),
    Exo2("Exo 2", R.font.font_exo2),
    BricolageGrotesque("Bricolage Grotesque", R.font.font_bricolagegrotesque, weights = 200..800),
    ChivoMono("Chivo Mono", R.font.font_chivomono),
    Comfortaa("Comfortaa", R.font.font_comfortaa, weights = 300..700),
    Rubik("Rubik", R.font.font_rubik, weights = 300..900),
    Roboto("Roboto", R.font.font_roboto, weights = 100..900),
    DmSans("DM Sans", R.font.font_dmsans, weights = 100..900),
    Figtree("Figtree", R.font.font_figtree, weights = 300..900),
    PlusJakartaSans("Plus Jakarta Sans", R.font.font_jakarta, weights = 200..800),
    IbmPlexSans("IBM Plex Sans", R.font.font_plex, weights = 100..700),
    Quicksand("Quicksand", R.font.font_quicksand, weights = 300..700),
    Fredoka("Fredoka", R.font.font_fredoka, weights = 300..700),
    RedditMono("Reddit Mono", R.font.font_redditmono, weights = 200..900),
    Lora("Lora", R.font.font_lora, weights = 400..700),
    Caveat("Caveat", R.font.font_caveat, weights = 400..700);

    /** The weights to choose from, in hundreds: those the font really draws differently. */
    val choices: List<Int> get() = if (bold != 0) listOf(400, 700) else (100..900 step 100).filter { it in weights }
    /** [weight], or the nearest the font has. */
    fun nearest(weight: Int) = weight.coerceIn(weights.first, weights.last)
    /** For Compose, in [weight], from the very typeface the keys have. */
    fun family(resources: Resources, weight: Int) = FontFamily(typeface(resources, nearest(weight)))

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
