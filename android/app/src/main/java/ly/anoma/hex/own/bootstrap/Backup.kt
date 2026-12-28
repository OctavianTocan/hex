package ly.anoma.hex.own

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Portable preferences, word pairs and dictionary. Device-specific touch
 * data stays local in both directions, including restores of older files. */
internal object Backup {
    private const val KIND = "hex-own-backup"
    private const val LARGEST = 20_000_000
    /** What belongs to one phone or one version only. */
    private val LEFT_OUT = setOf("thumb.profiles", "adaptiveTouch", "own-starts", "own-assistant", "own-updates", "own-language", "setup", "models", "feedback")
    internal fun portable(file: String, key: String) = when (file) {
        "thumb.profiles", "adaptiveTouch" -> false
        "typing" -> key !in setOf("importedWordsCount", "importedWordsRevision", "importedWords", "voiceOnly",
            "clipboardHistory", "fastTapsGain")
        // An imported configuration must never grant editor-preview consent.
        "own.moves" -> key !in setOf("liveCursor", "liveCompose", "liveCursorConsent", "liveComposeConsent")
        "speech" -> key !in setOf("fieldWords", "fieldGrant")
        "own.look" -> key != "photo"
        else -> true
    }
    private val HABITS = Regex("habits-[a-z]{2,3}\\.tsv")

    private fun names(context: Context) = File(context.dataDir, "shared_prefs").list().orEmpty().filter { it.endsWith(".xml") }
        .map { it.removeSuffix(".xml") }.filter { it !in LEFT_OUT && '/' !in it }

    fun write(context: Context): ByteArray {
        Habits.saveNow()
        val templates = Templates(context)
        val settings = JSONObject()
        for (name in names(context)) settings.put(name, JSONObject().apply {
            for ((key, value) in context.getSharedPreferences(name, Context.MODE_PRIVATE).all) if (portable(name, key)) when (value) {
                is Boolean -> put(key, JSONArray(listOf("b", value)))
                is Int -> put(key, JSONArray(listOf("i", value)))
                is Long -> put(key, JSONArray(listOf("l", value.toString())))
                is Float -> put(key, JSONArray(listOf("f", value.toDouble())))
                is String -> put(key, JSONArray(listOf("s", if (name == "own.templates") templates.sanitized(key, value, portable = true) else value)))
                is Set<*> -> put(key, JSONArray(listOf("t", JSONArray(value.toList()))))
            }
        })
        val habits = JSONObject()
        context.noBackupFilesDir.listFiles().orEmpty().filter { HABITS.matches(it.name) }.forEach { habits.put(it.name, it.readText()) }
        val words = JSONArray()
        OwnWords.all(context).orEmpty().forEach { words.put(JSONArray(listOf(it.word, it.shortcut, it.locale.orEmpty()))) }
        return JSONObject().put("kind", KIND).put("settings", settings).put("habits", habits).put("words", words).toString().toByteArray()
    }

    /** Puts everything back; false when [bytes] is no such file, and then nothing changed. */
    fun read(context: Context, bytes: ByteArray): Boolean {
        val all = runCatching { JSONObject(String(bytes)) }.getOrNull()?.takeIf { it.optString("kind") == KIND } ?: return false
        val settings = all.optJSONObject("settings") ?: return false
        // Read whole before anything is written.
        val templates = Templates(context)
        val read = runCatching {
            settings.keys().asSequence().filter { it !in LEFT_OUT && Regex("[\\w.-]{1,80}").matches(it) }.associateWith { name ->
                val one = settings.getJSONObject(name)
                one.keys().asSequence().filter { portable(name, it) }.associateWith { key ->
                    val (kind, value) = one.getJSONArray(key).let { it.getString(0) to it }
                    when (kind) {
                        "b" -> value.getBoolean(1)
                        "i" -> value.getInt(1)
                        "l" -> value.getString(1).toLong()
                        "f" -> value.getDouble(1).toFloat()
                        "s" -> if (name == "own.templates") templates.sanitized(key, value.getString(1), portable = true) else value.getString(1)
                        else -> value.getJSONArray(1).let { list -> List(list.length(), list::getString).toSet() }
                    }
                }
            }
        }.getOrNull() ?: return false
        // These settings use an absent key to represent their default. Clear later
        // overrides before restoring the saved entries, preserving device-local data.
        val incoming = read.toMutableMap()
        for (name in listOf("own.tonette", "own.look", "speech", "own.typing", "own.moves", "typing", "own")) incoming.putIfAbsent(name, emptyMap())
        for ((name, entries) in incoming) {
            val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            when (name) {
                "own.tonette" -> edit.clear()
                "own.look" -> edit.remove("sounds")
                "speech" -> edit.remove("soundSet").remove("signature").remove("signatureText").remove("signatureSameLine")
                    .remove("spoken").remove("picked").remove("translation").remove("listenForLanguage")
                    .remove("customVocabulary").remove("vocabularyTerms").remove("wordReplacements")
                    .remove("fastEnglish").remove("fastEnglishOffByHand").remove("pickModel")
                "typing" -> {
                    edit.remove("layout")
                    // A legacy backup has one switch. Never let it re-enable a local opt-out.
                    if ("improveFit" !in entries && entries["adaptiveTouch"] == false)
                        edit.putBoolean("improveFit", false)
                    else if ("improveFit" !in entries)
                        edit.putBoolean("improveFit", ly.anoma.hex.typing.TypingPreferences(context).improveFit)
                }
                "own.moves" -> edit.remove("phraseModel")
                "own.typing" -> edit.remove("grammarModel").remove("rewriteModel").remove("nano").remove("usePredictionModel").remove("second")
                "own" -> edit.remove("model")
            }
            for ((key, value) in entries) when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
            if (name == "own.look" && entries["ground"] == Ground.Photo.ordinal)
                edit.remove("ground").remove("photo")
            if (!edit.commit()) return false
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post { Tonette.resetPlayers() }
        Models.choose(context, context.getSharedPreferences("own", Context.MODE_PRIVATE).getString("model", "").orEmpty())
        Unwanted.reread()
        all.optJSONObject("habits")?.let { habits ->
            Habits.replace(context, habits.keys().asSequence().filter(HABITS::matches).associateWith(habits::getString))
        }
        val had = OwnWords.all(context).orEmpty().map { Triple(it.word, it.shortcut, it.locale.orEmpty()) }.toSet()
        all.optJSONArray("words")?.let { words ->
            for (i in 0 until words.length()) {
                val one = words.optJSONArray(i) ?: continue
                val entry = Triple(one.optString(0), one.optString(1), one.optString(2))
                if (entry.first.isNotBlank() && entry !in had) OwnWords.save(context, null, entry.first, entry.second, entry.third.ifEmpty { null })
            }
        }
        return true
    }

    fun load(context: Context, from: android.net.Uri): Boolean {
        val bytes = context.contentResolver.openInputStream(from)?.use { input ->
            val all = java.io.ByteArrayOutputStream(); val some = ByteArray(65_536)
            while (all.size() <= LARGEST) { val count = input.read(some); if (count < 0) break; all.write(some, 0, count) }
            all.toByteArray()
        } ?: return false
        return bytes.size <= LARGEST && read(context, bytes)
    }
}

/** Settings › Backup. */
@Composable
internal fun BackupPage() {
    val context = LocalContext.current
    val work = rememberCoroutineScope()
    var says by remember { mutableStateOf(emptyList<Int>()) }
    fun run(good: Int, bad: Int, act: () -> Boolean) {
        work.launch {
            val done = withContext(Dispatchers.IO) { runCatching(act).getOrDefault(false) }
            // The look that was restored is worn at once.
            if (done && good == R.string.own_backup_read) Themes.redress(context)
            // Android opens the dictionary only to a keyboard that is turned on.
            val without = done && withContext(Dispatchers.IO) { OwnWords.all(context) == null }
            says = if (!done) listOf(bad) else if (without) listOf(good, R.string.own_backup_words) else listOf(good)
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to ->
        if (to != null) run(R.string.own_backup_saved, R.string.own_backup_failed) {
            context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(Backup.write(context)) }; true
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from ->
        if (from != null) run(R.string.own_backup_read, R.string.own_backup_wrong) { Backup.load(context, from) }
    }
    Label(stringResource(R.string.own_backup_intro), muted = true, size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
    Card {
        Entry(stringResource(R.string.own_backup_save), value = "", action = { save.launch(ly.anoma.hex.BuildConfig.APP_TITLE.lowercase() + "-backup.json") })
        Rule()
        Entry(stringResource(R.string.own_backup_open), value = "", action = { open.launch(arrayOf("*/*")) })
    }
    if (says.isNotEmpty()) {
        Label(says.map { stringResource(it) }.joinToString(" "), size = 14, lines = Int.MAX_VALUE,
            mod = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
}
