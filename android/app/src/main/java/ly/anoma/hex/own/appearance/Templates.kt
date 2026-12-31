package ly.anoma.hex.own

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import java.io.File
import org.json.JSONObject
import org.json.JSONArray
import ly.anoma.hex.*
import ly.anoma.hex.R

/** Only preferences owned by the keyboard. Never include the template library in a template. */
internal class Templates(val c: Context) {
    val library = c.getSharedPreferences("own.templates", Context.MODE_PRIVATE)
    private val files = listOf("own.look", "own.theme", "own.moves", "own.typing", "own.keyAudio",
        "own.haptics", "own.cues", "own.tonette", "typing", "speech", "own")
    private val skip = setOf("fieldWords", "fieldGrant", "liveCursor", "liveCompose", "liveCursorConsent", "liveComposeConsent",
        "gboardFirst", "fastTapsGain", "pinnedEmoji", "recentLanguages",
        "vocabularyTerms", "wordReplacements", "clipboardHistory", "dictationFixes", "dictationFixesOff",
        "wordsUndo", "wordsImports", "importedWordsCount", "importedWordsRevision", "importedWords", "packs",
        "private", "unwanted", "signatureText", "voiceOnly", "learnWords", "learnFixes", "habits", "adaptiveTouch", "improveFit")
    private fun prefs(file: String) = c.getSharedPreferences(file, Context.MODE_PRIVATE)
    // Pair rejection counters are stored under a base64-encoded digest in typing.
    private val refusal = Regex("[A-Za-z0-9+/]{43}=")
    private fun include(file: String, key: String) = key !in skip && (file != "own" || key == "model") &&
        !(file == "typing" && refusal.matches(key))
    // Previous releases saved signature text in templates. Scrub saved items and both undo slots.
    fun sanitized(key: String, data: String, portable: Boolean = false): String {
        if (!key.startsWith("item.") && key != "undo" && key != "recover") return data
        val root = JSONObject(data)
        for (file in root.keys().asSequence().toList()) {
            if (file !in files) { root.remove(file); continue }
            val values = root.getJSONObject(file)
            for (name in values.keys().asSequence().toList()) {
                if (!include(file, name) || portable && !PortableSettings.portable(file, name)) values.remove(name)
            }
            if (portable && file == "own.look" && values.optInt("ground") == Ground.Photo.ordinal) values.remove("ground")
        }
        return root.toString()
    }
    fun migrate() {
        val updates = library.edit()
        for ((key, data) in library.all) if (data is String) {
            val safe = runCatching { sanitized(key, data) }.getOrNull() ?: continue
            if (safe != data) updates.putString(key, safe)
        }
        updates.apply()
    }
    private val picture = File(c.filesDir, "own-background.jpg")
    private fun photo(id: Long) = File(c.filesDir, "template-photo-$id.jpg")

    fun capture(): String {
        val root = JSONObject()
        for (file in files) {
            val objectFile = JSONObject()
            for ((key, value) in prefs(file).all) if (include(file, key)) objectFile.put(key, when (value) {
                is Long -> JSONObject().put("long", value.toString())
                is Float -> JSONObject().put("float", value.toDouble())
                is Set<*> -> JSONArray(value.toList())
                else -> value
            })
            root.put(file, objectFile)
        }
        val stamp = prefs("own.look").getLong("photo", 0)
        if (stamp > 0 && picture.isFile && !photo(stamp).exists()) {
            val temp = File.createTempFile("photo", ".tmp", c.filesDir)
            try { picture.copyTo(temp, overwrite = true); check(temp.renameTo(photo(stamp))) } finally { temp.delete() }
        }
        return root.toString()
    }

    fun load(data: String) {
        val root = JSONObject(data)
        val edits = files.map { file ->
            val editor = prefs(file).edit()
            prefs(file).all.keys.filter { include(file, it) }.forEach { editor.remove(it) }
            val values = root.optJSONObject(file) ?: JSONObject()
            for (key in values.keys()) if (include(file, key)) when (val v = values[key]) {
                is Boolean -> editor.putBoolean(key, v)
                is Int -> editor.putInt(key, v)
                is String -> editor.putString(key, v)
                is JSONArray -> editor.putStringSet(key, List(v.length(), v::getString).toSet())
                is JSONObject -> if (v.has("long")) editor.putLong(key, v.getString("long").toLong())
                    else editor.putFloat(key, v.getDouble("float").toFloat())
                else -> error("Unknown preference")
            }
            editor
        }
        val stamp = root.optJSONObject("own.look")?.optJSONObject("photo")?.optLong("long") ?: 0L
        if (stamp > 0 && photo(stamp).isFile) {
            val temp = File.createTempFile("restore", ".tmp", c.filesDir)
            try { photo(stamp).copyTo(temp, overwrite = true); check(temp.renameTo(picture)) } finally { temp.delete() }
        }
        if (root.optJSONObject("own.look")?.optInt("ground") == Ground.Photo.ordinal &&
            (stamp <= 0 || !photo(stamp).isFile)) {
            edits[files.indexOf("own.look")].remove("ground").remove("photo")
        }
        edits.forEach { it.apply() }
        Models.choose(c, prefs("own").getString("model", "").orEmpty())
        Habits.refresh(c)
        Tonette.resetPlayers()
        Themes.redress(c)
    }

    fun stock(theme: String, font: String, shape: String, sound: String, scene: String, animation: String) =
        JSONObject().put("own.theme", JSONObject().put("id", theme))
            .put("own.look", JSONObject().put("font", font).put("silhouette", shape).put("depth", 1)
                .put("sounds", sound).put("editing", true))
            .put("own.moves", JSONObject().put("scene", scene).put("popup", animation))
            .put("speech", JSONObject().put("soundSet", sound).put("dictationSounds", true)).toString()
}

@Composable
internal fun TemplatePage() {
    val c = LocalContext.current
    val store = remember { Templates(c).apply { migrate() } }
    val library = store.library
    var name by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val list = remember(revision) { library.all.keys.filter { it.startsWith("item.") }.sortedBy { it.lowercase() } }
    val included = remember { linkedMapOf(c.getString(R.string.template_default) to "{}",
        "Circuit" to store.stock("game-circuit", "Oxanium", "Bevel", "Laser", "Radar", "Warp"),
        "Velvet" to store.stock("game-heist", "SpaceGrotesk", "Slash", "Switch", "Silk", "Glide"),
        "Pocket" to store.stock("game-joker", "PixelifySans", "Pixel", "Chip", "Blocks", "Pixel"),
        "Cinder" to store.stock("game-ember", "Manrope", "Shield", "Forge", "Sparks", "Stamp")) }
    fun perform(block: () -> Unit) { failed = runCatching { block() }.isFailure; revision++ }
    fun applySetup(key: String, data: String) = perform {
        val old = store.capture()
        val previous = library.getString("active", null)
        store.load(data)
        library.edit().putString("undo", old).putString("previous", previous).putString("active", key).apply()
    }
    fun keep(key: String, data: String?) {
        library.edit().putString("recoverKey", key).putString("recover", library.getString(key, null)).putString(key, data).apply()
    }
    val trimmed = name.trim()
    val duplicate = (list.map { it.removePrefix("item.") } + included.keys).any { it.equals(trimmed, true) }
    Card {
        Entry(stringResource(R.string.template_new), stringResource(R.string.template_note))
        BasicTextField(name, { name = it.take(48) }, Modifier.fillMaxWidth().padding(16.dp), singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = colorResource(R.color.ink)),
            decorationBox = { input -> Box { if (name.isEmpty()) Label(stringResource(R.string.template_label), muted = true); input() } })
        if (duplicate) Entry(stringResource(R.string.template_duplicate))
        else if (trimmed.isNotBlank()) Action(stringResource(R.string.template_save)) {
            perform { library.edit().putString("item." + trimmed, store.capture()).apply(); name = "" }
        }
    }
    if (failed) Entry(stringResource(R.string.template_failed))
    if (library.contains("undo")) Card {
        Entry(stringResource(R.string.template_restore), action = {
            applySetup(library.getString("previous", "").orEmpty(), library.getString("undo", "{}")!!)
        })
    }
    if (library.contains("recover")) Card {
        Action(stringResource(R.string.template_undo)) {
            perform {
                val key = library.getString("recoverKey", "")!!
                val restored = library.getString("recover", "")!!
                val current = library.getString(key, null)
                library.edit().putString(key, restored).putString("recover", current).apply()
            }
        }
    }
    @Composable fun item(key: String, data: String, custom: Boolean) {
        val values = remember(data) { runCatching { JSONObject(data) }.getOrNull() }
        val active = library.getString("active", "") == key
        val note = if (values == null) stringResource(R.string.template_failed) else if (values.length() == 0) stringResource(R.string.template_no_changes) else {
            val count = values.keys().asSequence().sumOf { values.optJSONObject(it)?.length() ?: 0 }
            val look = values.optJSONObject("own.look")
            listOfNotNull(look?.optString("font")?.ifEmpty { null }, look?.optString("silhouette")?.ifEmpty { null },
                stringResource(R.string.template_count, count),
                stringResource(R.string.template_rest).takeIf { !custom }).joinToString(" · ")
        }
        Card {
            Entry(key.removePrefix("item."), if (active) stringResource(R.string.template_active) + " · " + note else note,
                stringResource(R.string.template_load), { applySetup(key, data) })
            if (custom) {
                Rule()
                ConfirmAction(stringResource(R.string.template_replace), key.removePrefix("item.")) { perform { keep(key, store.capture()) } }
                ConfirmAction(stringResource(R.string.template_remove), key.removePrefix("item.")) { perform { keep(key, null) } }
            }
        }
    }
    if (list.isNotEmpty()) Heading(R.string.template_saved)
    list.forEach { id -> key(id) { item(id, library.getString(id, "{}")!!, true) } }
    Heading(R.string.template_stock)
    included.forEach { (id, data) -> item(id, data, false) }
}
