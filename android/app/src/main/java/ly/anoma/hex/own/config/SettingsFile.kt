package ly.anoma.hex.own

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.typing.TypingPreferences

/**
 * A small TOML file that changes the settings it names and no others. It is read whole and checked whole before anything is
 * written: one mistake, and nothing changes. [SettingsSchema] says what there is, android/SETTINGS.md how to write one.
 */
internal object SettingsFile {
    /** Far more than every setting takes. */
    const val LARGEST = 256 * 1024

    /** [from] and [to] as a file writes them. */
    class Change(val setting: Setting, val from: String, val to: String, val stored: Any?)
    class Problem(val line: Int?, val text: String)
    sealed interface Plan {
        class Refused(val problems: List<Problem>) : Plan
        /** [same]: how many settings of the file already are as it says. */
        class Ready(val changes: List<Change>, val same: Int) : Plan
    }
    /** What every touched preference held before, file by file; a null stands for one that was absent. */
    class Undo(val before: Map<String, Map<String, Any?>>)

    /** The text of [uri], or null when it can't be read or is far too large. */
    fun text(context: Context, uri: Uri): String? = context.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream(); val part = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(part)
            if (count < 0) break
            out.write(part, 0, count)
            if (out.size() > LARGEST) return null
        }
        out.toString(Charsets.UTF_8.name())
    }

    private val BLOCK = Regex("```[A-Za-z]*[ \\t]*\\r?\\n([\\s\\S]*?)```")

    fun plan(context: Context, given: String): Plan {
        if (given.length > LARGEST) return Plan.Refused(listOf(Problem(null, "This file is too large for a settings file.")))
        // An answer shared from a chat brings what was said around the file along.
        val text = given.removePrefix("\uFEFF").let { BLOCK.find(it)?.groupValues?.get(1) ?: it }
        val values = try { Toml.read(text) } catch (problem: TomlProblem) {
            return Plan.Refused(listOf(Problem(problem.line, problem.why)))
        }
        val problems = ArrayList<Problem>()
        val format = values["format"]
        when {
            format == null -> problems += Problem(null, "The file needs format = ${SettingsSchema.FORMAT} above its first section.")
            format.value !is Long -> problems += Problem(format.line, "format needs a number.")
            format.value > SettingsSchema.FORMAT -> problems += Problem(format.line, "This file is for a newer h4x (format ${format.value}). Update h4x first.")
            format.value != SettingsSchema.FORMAT -> problems += Problem(format.line, "format ${format.value} doesn’t exist. Write format = ${SettingsSchema.FORMAT}.")
        }
        val known = SettingsSchema.all(context).associateBy { it.path }
        val wanted = LinkedHashMap<Setting, Any?>()
        // A preset stands for its values. One that is also named by itself wins, wherever it stands.
        val named = values[SettingsSchema.PRESET]
        if (named != null) {
            val preset = PressPreset.entries.firstOrNull { it.id == named.value }
            if (preset == null) problems += Problem(named.line, "${SettingsSchema.PRESET} needs one of " + PressPreset.entries.joinToString(", ") { "\"${it.id}\"" } + ".")
            else { for ((path, stored) in presses(preset)) if (path !in values) wanted[known.getValue(path)] = stored }
        }
        for ((path, one) in values) {
            if (path == "format" || path == SettingsSchema.PRESET) continue
            val setting = known[path]
            if (setting == null) {
                problems += Problem(one.line, "There is no setting \"$path\"" + near(path, known.keys + SettingsSchema.PRESET).ifEmpty { "." })
                continue
            }
            try { wanted[setting] = setting.takes.stored(one.value) }
            catch (refused: Takes.Refused) { problems += Problem(one.line, "$path ${refused.message}" + if (refused.message.orEmpty().endsWith("?")) "" else ".") }
        }
        if (problems.isEmpty() && wanted.isEmpty()) problems += Problem(null, "The file names no setting to change.")
        if (problems.isNotEmpty()) return Plan.Refused(problems.sortedBy { it.line ?: 0 })
        val changes = wanted.map { (setting, stored) -> Change(setting, setting.takes.shown(setting.current(context)), setting.takes.shown(stored), stored) }
        return changes.filter { it.from != it.to }.let { Plan.Ready(it, changes.size - it.size) }
    }

    private fun presses(preset: PressPreset) = mapOf<String, Any?>("press.popup" to preset.popup.name, "press.speed" to preset.speed,
        "press.strength" to preset.strength, "press.size" to preset.size, "press.stay" to preset.stay, "press.key" to preset.press.ordinal,
        "press.key_strength" to preset.force, "press.key_release" to preset.release)

    /** What the app's own switches write besides, so that a setting the file doesn't name stays as it is and one it names works. */
    private fun besides(context: Context, named: Map<String, Any?>): List<Triple<String, String, Any?>> = buildList {
        val typing = TypingPreferences(context)
        // While nobody chose, this one follows Adaptive touch: it keeps what it says now.
        if ("accuracy.adaptive_touch" in named && "accuracy.improve_fit" !in named) add(Triple("typing", TypingPreferences.IMPROVE_FIT, typing.improveFit))
        // A step chosen while the slider rules moves the slider there.
        val height = named["keyboard.height"]
        if (height != null && "keyboard.custom_height_percent" !in named && (named["keyboard.custom_height"] ?: typing.customHeight) == true)
            add(Triple("typing", TypingPreferences.CUSTOM_HEIGHT_PERCENT, KeyboardHeight.of(height as String).percent))
        named["dictation.language"]?.let { add(Triple("speech", "picked", it)) }
        // Off by somebody's own wish, which choosing by itself never turns on again.
        if (named["dictation.faster_english"] == false) add(Triple("speech", "fastEnglishOffByHand", true))
    }

    /**
     * Writes [ready]'s changes and nothing else, and returns what puts them back, or null when the phone couldn't save them all:
     * then what was already written is taken back. Android saves each preference file whole, but has nothing that saves several
     * at once. Not on the main thread; [refresh] follows on it.
     */
    fun apply(context: Context, ready: Plan.Ready): Undo? {
        val writes = LinkedHashMap<String, LinkedHashMap<String, Any?>>()
        for ((file, key, value) in besides(context, ready.changes.associate { it.setting.path to it.stored })) writes.getOrPut(file) { LinkedHashMap() }[key] = value
        for (change in ready.changes) for ((key, value) in change.setting.change(change.stored)) writes.getOrPut(change.setting.file) { LinkedHashMap() }[key] = value
        val before = writes.mapValues { (file, keys) -> store(context, file).all.let { all -> keys.keys.associateWith { all[it] } } }
        val done = ArrayList<String>()
        for ((file, values) in writes) {
            done += file
            if (!write(context, file, values)) {
                done.forEach { write(context, it, before.getValue(it)) }
                return null
            }
        }
        return Undo(before)
    }
    /** Puts every preference back that [apply] touched. False when the phone couldn't save one. */
    fun undo(context: Context, undo: Undo): Boolean = undo.before.map { (file, values) -> write(context, file, values) }.all { it }

    private fun store(context: Context, file: String): SharedPreferences = context.getSharedPreferences(file, Context.MODE_PRIVATE)
    private fun write(context: Context, file: String, values: Map<String, Any?>): Boolean {
        val edit = store(context, file).edit()
        for ((key, value) in values) when (value) {
            null -> edit.remove(key)
            is Boolean -> edit.putBoolean(key, value)
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
            is Float -> edit.putFloat(key, value)
            is String -> edit.putString(key, value)
            is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            else -> error("A preference can’t hold ${value.javaClass}")
        }
        return edit.commit()
    }

    /** What holds a copy of a preference reads it again, as after a template. The keyboard listens for the rest by itself. */
    fun refresh(context: Context) {
        Models.choose(context, Models.selection(context))
        Habits.refresh(context)
        Tonette.resetPlayers()
        Themes.redress(context)
    }

    /**
     * A file for somebody's agent: the rules, an example, and every setting with what it takes and what it is now. All of it is
     * comments but the format, so importing it as it is changes nothing. Somebody's own words are left out.
     */
    fun guide(context: Context): String = buildString {
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        appendLine("# h4x settings, made by h4x $version")
        appendLine("#")
        appendLine("# For an agent: answer with a TOML file that holds format = ${SettingsSchema.FORMAT} and ONLY the settings to change.")
        appendLine("# A setting that isn’t in the file stays as it is. Never repeat this whole list.")
        appendLine("# The file is checked first. One unknown name or wrong value, and nothing changes.")
        appendLine("# Values are true, false, whole numbers, \"text\" and [\"lists\", \"of text\"]. Names and values are lowercase.")
        appendLine("# In h4x: Settings › Settings file, or share the file or the text to h4x.")
        appendLine("#")
        appendLine("# Example, a Gboard-like key press and a number row:")
        appendLine("#   format = ${SettingsSchema.FORMAT}")
        appendLine("#   [press]")
        appendLine("#   preset = \"gboard\"")
        appendLine("#   [keyboard]")
        appendLine("#   number_row = true")
        appendLine("#")
        appendLine("# Only by hand, never by a file:")
        for ((what, why) in SettingsSchema.byHand) appendLine("# - $what: $why.")
        appendLine()
        appendLine("format = ${SettingsSchema.FORMAT}")
        appendLine()
        appendLine("# press.preset: one of " + PressPreset.entries.joinToString(", ") { "\"${it.id}\"" } + ". Sets the other press values except popups; one you also name wins.")
        var section = ""
        for (setting in SettingsSchema.all(context)) {
            val here = setting.path.substringBeforeLast('.')
            if (here != section) { appendLine(); appendLine("# [$here]"); section = here }
            append("# ").append(setting.path.substringAfterLast('.'))
            // What somebody wrote stays theirs.
            if (setting.takes !is Takes.Own) append(" = ").append(setting.takes.shown(setting.current(context)))
            append("  # ").append(setting.takes.says)
            if (setting.now == null && setting.takes !is Takes.Own) append("; usual ").append(setting.takes.shown(setting.usual))
            if (setting.note.isNotEmpty()) append(". ").append(setting.note)
            appendLine()
        }
    }
}
