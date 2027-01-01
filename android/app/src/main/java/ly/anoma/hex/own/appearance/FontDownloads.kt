package ly.anoma.hex.own

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as NativeFont
import android.graphics.fonts.FontFamily as NativeFontFamily
import ly.anoma.hex.speech.ModelStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal object FontAvailability {
    private val changes = MutableStateFlow(0)
    val revision = changes.asStateFlow()
    fun changed() { changes.update { it + 1 } }
}

/** Immutable licensed source artifact. No device metadata, credentials or text
 * are needed to obtain a public font; the existing model store uses HTTPS,
 * bounded bytes, SHA-256 and atomic install in the app's private data. */
internal class FontFile(val weight: Int?, name: String, bytes: Long, hash: String, url: String, extension: String) {
    val store = ModelStore("font-$name",bytes,hash,url,extension,onReady = { FontAvailability.changed() }, resumeInForeground = false)
}

private fun publicSansFile() = FontFile(null,"public-sans-v2_001",103316L,
    "d75a7dc1a27eb9e336d5b33f55489d2ecb5621bf694d5c43b2415bce2ca830a8",
    "https://raw.githubusercontent.com/uswds/public-sans/c7923167a592d941646f99fb7b5fba17aa7d69e1/fonts/variable/PublicSans%5Bwght%5D.ttf","ttf")

private fun runde(weight: Int, style: String, bytes: Long, sha: String) =
    FontFile(weight,"open-runde-v1_0_1-$weight",bytes,sha,
        "https://raw.githubusercontent.com/lauridskern/open-runde/8a3edbe533846f88799a59aa0a77654fcc6c6b8a/src/desktop/OpenRunde-$style.otf","otf")

/** Independently selectable real fonts. The selected family is not
 * committed until all of its advertised faces are verified and Android can
 * actually open them. Never download at startup merely because a saved
 * selection or an unavailable catalogue row exists. */
internal enum class FontDownload(val version: String,val files: List<FontFile>) {
    PublicSans("2.001",listOf(publicSansFile())),
    OpenRunde("1.0.1",listOf(
        runde(400,"Regular",312956L,"8398c8adfc2b41a21cd1c0e00dbbd81c2ce3877cc5c9843bebd3e0b7b43cfbcc"),
        runde(500,"Medium",323716L,"163b5e80e397da746081f94ee0a2314d17d256f2ee4a06998f48ce372b56f056"),
        runde(600,"Semibold",315896L,"39d6c706cfbb9cad2a7ea2bfdbe12c4384185d8625a21208a39cbdfe1ea1790c"),
        runde(700,"Bold",314868L,"995f115d11590c73ed95cd58bf12db0417f8757986d95c9be773faf1583310fd")
    )),
    CalSansTextUI("2.020",listOf(FontFile(null,"cal-sans-text-ui-v2_020",283300L,
        "0d08e281e7980581dd95c6b28985f8aeb78700a1c9ae9d0768b6ef087e6932c7",
        "https://raw.githubusercontent.com/calcom/sans/7529124c86c5f94f57f95455b87f5104fc2295c2/fonts/calsans-google-fonts-text-ui/variable/CalSansTextUI%5Bwght%5D.ttf","ttf")));

    val bytes get() = files.sumOf { it.store.size }
    fun present(context: Context) = files.all { it.store.installed(context) != null }
    fun refresh(context: Context) = files.forEach { it.store.refresh(context) }
    /** Called only by an explicit download/retry action in the picker. */
    fun download(context: Context) = files.forEach { it.store.download(context) }

    fun validates(context: Context): Boolean = verifiedFaces(context) != null

    private val faces = HashMap<Int,Typeface>()
    // These are immutable hash-named private files, never overwritten or
    // removed by the font picker. Avoid filesystem checks per keycap once
    // the whole group has passed verification in this process.
    @Volatile private var opened: List<Pair<FontFile,java.io.File>>? = null
    /** All advertised faces must be intact before *any* draws. An imported
     * selection with only one installed weight still uses the default.
     * ModelStore caches SHA verification for an installed private file. */
    private fun verifiedFaces(context: Context): List<Pair<FontFile,java.io.File>>? {
        opened?.let { return it }
        if (!present(context)) return null
        val paths = files.map { component -> component to (component.store.verified(context) ?: return null) }
        if (paths.any { (component,file) -> build(component,file,component.weight ?: 400) == null }) return null
        opened = paths
        return paths
    }
    fun typeface(context: Context, weight: Int): Typeface? {
        val paths = verifiedFaces(context) ?: return null
        val (component,file) = paths.firstOrNull { it.first.weight == null }
            ?: paths.minByOrNull { kotlin.math.abs(requireNotNull(it.first.weight)-weight) } ?: return null
        return build(component,file,weight)
    }
    private fun build(component: FontFile,file: java.io.File,weight: Int): Typeface? {
        val faceWeight = component.weight ?: weight.coerceIn(100,900)
        return synchronized(faces) {
            faces[faceWeight] ?: runCatching {
                val builder = NativeFont.Builder(file)
                if (component.weight == null) builder.setWeight(faceWeight).setFontVariationSettings("'wght' $faceWeight")
                Typeface.CustomFallbackBuilder(NativeFontFamily.Builder(builder.build()).build())
                    .setSystemFallback("sans-serif").build()
            }.getOrNull()?.also { faces[faceWeight] = it }
        }
    }
}
