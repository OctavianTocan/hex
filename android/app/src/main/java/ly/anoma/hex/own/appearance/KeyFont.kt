package ly.anoma.hex.own

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.FontFamily as NativeFontFamily
import androidx.compose.ui.text.font.FontFamily
import ly.anoma.hex.R

/** The fonts the keys can have. [title] is the font's name, or null for the phone's own. A font with a [bold] file has just
 * the two weights; every other one has all of [weights], its own axis, in [file]. Letters a font lacks come from the phone's.
 * [smart]: it also marks up text that h4x shows itself. On the keys such a font has only its plain letters. */
internal enum class KeyFont(val title: String?, private val file: Int, private val bold: Int = 0, private val weights: IntRange = 100..900, val smart: SmartFont? = null, val download: FontDownload? = null) {
    Google("Google Sans", R.font.font_google, weights = 400..700),
    OpenCode("OpenCode", R.font.font_openmono, R.font.font_openmono_bold),
    Inter("Inter", R.font.inter_variable),
    Phone(null, 0),
    Geist("Geist", R.font.font_geist),
    GeistMono("Geist Mono", R.font.font_geistmono),
    GeistEverything("Geist Everything", R.font.font_geist, smart = SmartFont.GeistEverything),
    GeistMarkdown("Geist Markdown", R.font.font_geist, smart = SmartFont.GeistMarkdown),
    GeistSubtext("Geist Subtext", R.font.font_geist, smart = SmartFont.GeistSubtext),
    GeistCharts("Geist Charts", R.font.font_geist, smart = SmartFont.GeistCharts),
    GeistHex("Geist Hex", R.font.font_geist, smart = SmartFont.GeistHex),
    GeistShortcuts("Geist Shortcuts", R.font.font_geist, smart = SmartFont.GeistShortcuts),
    GeistMonoHighlight("Geist Mono Highlight", R.font.font_geistmono, smart = SmartFont.GeistMonoHighlight),
    SlopSans("Slop Sans", 0, weights = 400..400, smart = SmartFont.SlopSans),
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
    Caveat("Caveat", R.font.font_caveat, weights = 400..700),
    // Actual open-license alternatives explicitly designed for a similar
    // system-font role; installed only on explicit request.
    PublicSans("Public Sans", 0, download = FontDownload.PublicSans),
    OpenRunde("Open Runde", 0, weights = 400..700, download = FontDownload.OpenRunde),
    CalSansTextUI("Cal Sans Text UI", 0, weights = 400..700, download = FontDownload.CalSansTextUI);

    /** Both real static weights, or the one variable resource. System/downloaded faces have none. */
    val packagedResources get() = listOf(file,bold).filter { it!=0 }.distinct()

    /** The weights to choose from, in hundreds: those the font really draws differently. */
    val choices: List<Int> get() = if (bold != 0) listOf(400, 700) else (100..900 step 100).filter { it in weights }
    /** [weight], or the nearest the font has. */
    fun nearest(weight: Int) = if (download != null && download.files.all { it.weight != null })
        choices.minBy { kotlin.math.abs(it - weight) } else weight.coerceIn(weights.first, weights.last)
    /** For Compose, in [weight], from the very typeface the keys have. */
    fun family(context: Context, weight: Int) = FontFamily(typeface(context,nearest(weight)))

    fun typeface(context: Context, weight: Int): Typeface {
        // A saved choice is not reset when a file is unavailable (offline,
        // import or interrupted download). The bundled working font still
        // draws keys until the person installs their selected font again.
        download?.let { return it.typeface(context,nearest(weight)) ?: Google.typeface(context,Google.nearest(weight)) }
        val key=Triple(file,if(file==0)smart else null,weight)
        val found=synchronized(made){
            made[key]?:runCatching{
                if(this==Phone) Typeface.create(Typeface.SANS_SERIF,weight,false)
                else {
                    // Same actual packaged font or its exact verified private face.
                    // Smart markup is separate; Slop uses its actual asset for plain keys.
                    val builder=if(file==0)PackagedFonts.smartBuilder(context,smart!!.id)
                        else PackagedFonts.resourceBuilder(context,if(bold!=0&&weight>=600)bold else file)
                    val face=builder?:return@runCatching null
                    if(file!=0&&bold==0)face.setWeight(weight)
                        .setFontVariationSettings(if(this==Inter)"'wght' $weight, 'opsz' 14" else "'wght' $weight")
                    Typeface.CustomFallbackBuilder(NativeFontFamily.Builder(face.build()).build()).setSystemFallback("sans-serif").build()
                }
            }.getOrNull()?.also{made[key]=it}
        }
        // Never cache a fallback as the missing font. Preserve its saved ID.
        return found ?: if(this==Google)Typeface.create(Typeface.SANS_SERIF,weight,false)
            else Google.typeface(context,Google.nearest(weight))
    }

    companion object {
        val phoneChoices = listOf(PublicSans,OpenRunde,CalSansTextUI)
        /** One typeface per bundled file and weight, as before. Downloaded faces have their own cache. */
        private val made = HashMap<Triple<Int,SmartFont?,Int>,Typeface>()
    }
}
