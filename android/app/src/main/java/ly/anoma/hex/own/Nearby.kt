package ly.anoma.hex.own

import android.content.Context
import android.graphics.ImageDecoder
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.R
import ly.anoma.hex.Toggle
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingWord

/** Names and other words no dictionary has that stand around the cursor: in the field, and on the screen where somebody lets
 * Hex read it. Dictation listens for them and typing knows how they are spelled. They are only in memory, and gone with the
 * next app. */
internal object Nearby {
    private const val MOST = 60
    /** So many are told to the dictation models, whose memory for them is short. */
    private const val SAID = 30
    private val WORD = Regex("[\\p{L}][\\p{L}\\p{N}]*(?:['’_-][\\p{L}\\p{N}]+)*")
    @Volatile private var field = emptyList<String>()
    @Volatile private var screen = emptyList<String>()
    @Volatile private var spelled = emptyMap<String, String>()

    // A worker still reading an old field must never refill the next field, even in the same app.
    @Volatile var session = Any()
        private set
    @Synchronized fun forget() { session = Any(); field = emptyList(); screen = emptyList(); spelled = emptyMap() }
    fun read(at: Any, texts: List<String>, models: List<TypingModel>, fromScreen: Boolean) {
        val found = pick(texts, models, titles = fromScreen)
        synchronized(this) {
            if (at !== session) return
            if (fromScreen) screen = found else field = found
            join()
        }
    }
    @Synchronized fun clearPicture(at: Any) {
        if (at === session) { screen = emptyList(); join() }
    }
    private fun join() { spelled = (screen + field).associateBy { it.lowercase().replace('’', '\'') } }

    fun hasNames() = screen.isNotEmpty()
    fun hintsForSession(): () -> List<String> {
        val owner = session
        return {
            synchronized(this) {
                if (owner !== session) emptyList()
                else (field.take(SAID / 2) + screen).distinct().take(SAID)
            }
        }
    }
    fun spelling(word: String): String? = spelled[word]
    fun completions(prefix: String): List<String> = if (spelled.isEmpty()) emptyList() else
        spelled.entries.filter { it.key.length > prefix.length && it.key.startsWith(prefix) }.map { it.value }.take(2)

    /** The words worth knowing among [texts]: those with a capital or a number inside, and names and terms no list has, the
     * ones that come most first. A capital that begins a text says something only where that may be a title ([titles]). */
    private fun pick(texts: List<String>, models: List<TypingModel>, titles: Boolean): List<String> {
        val times = LinkedHashMap<String, Int>()
        for (text in texts) for (found in WORD.findAll(text.take(4_000))) {
            val word = found.value
            if (word.length !in 3..24 || text.getOrNull(found.range.first - 1)?.let { it in "@/.:_#" } == true ||
                text.getOrNull(found.range.last + 1)?.let { it in "@/_" } == true) continue
            val plain = word.lowercase().replace('’', '\'')
            if (models.any { it.index(plain) >= 0 || it.known(plain) }) continue
            val letters = word.count(Char::isLetter)
            // Times, prices, codes and made-up numbers.
            if (letters * 2 < word.length || word.count(Char::isDigit) > 3) continue
            val odd = word.drop(1).any(Char::isUpperCase) || word.any(Char::isDigit)
            if (!odd && word[0].isLowerCase() && letters < 5) continue
            val name = word[0].isUpperCase() && (titles || !TypingWord.startsSentence(text.substring(0, found.range.first).takeLast(8)))
            times.merge(word, if (odd || name) 3 else 1, Int::plus)
        }
        // A small word seen once is as likely a typo.
        return times.entries.filter { it.value > 1 }.sortedByDescending { it.value }.take(MOST).map { it.key }
    }
}

/** A deliberate request from the current input field, using only a picture already available for paste.
 * No continuous screen capture. Never write OCR results into the clipboard or personal dictionary. */
internal object PictureNames {
    private val main = Handler(Looper.getMainLooper())
    private var request = 0
    private fun saved(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun allowed(context: Context) = saved(context).getBoolean("pictureNames", false)
    fun allow(context: Context, on: Boolean) {
        saved(context).edit { putBoolean("pictureNames", on) }
        if (!on) { request++; Nearby.clearPicture(Nearby.session) }
    }
    fun scan(ime: HexKeyboard) {
        fun say(message: Int) = Toast.makeText(ime, message, Toast.LENGTH_SHORT).show()
        val at = Nearby.session
        val id = ++request
        Nearby.clearPicture(at)
        fun valid() = id == request && at === Nearby.session && ime.isInputViewShown &&
            allowed(ime) && !ime.engine.secure && ime.engine.learnsTyping && !PrivateTyping.on(ime)
        if (!valid()) return
        val photo = ime.pictures.forNames() ?: return say(R.string.own_screen_missing)
        val models = ime.engine.lists
        say(R.string.own_screen_scanning)
        Thread({
            val names = runCatching {
                val source = ImageDecoder.createSource(ime.contentResolver, photo.uri)
                val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 2048) decoder.setTargetSampleSize((longest + 2047) / 2048)
                }
                val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    val task = reader.process(InputImage.fromBitmap(image, 0))
                    com.google.android.gms.tasks.Tasks.await(task, 15, java.util.concurrent.TimeUnit.SECONDS)
                        .textBlocks.take(60).map { it.text.take(500) }
                } finally { reader.close() }
            }.getOrNull()
            main.post {
                if (!valid()) return@post
                if (names == null) { say(R.string.own_screen_unavailable); return@post }
                if (names.isEmpty()) { say(R.string.own_screen_empty); return@post }
                Nearby.read(at, names, models, fromScreen = true)
                say(if (Nearby.hasNames()) R.string.own_screen_ready else R.string.own_screen_empty)
                main.postDelayed({ if (id == request) Nearby.clearPicture(at) }, 120_000L)
            }
        }, "Hex picture names").start()
    }
}

@Composable
internal fun ScreenRows() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(PictureNames.allowed(context)) }
    Toggle(stringResource(R.string.own_screen), stringResource(R.string.own_screen_detail), on) {
        on = it; PictureNames.allow(context, it)
    }
}
