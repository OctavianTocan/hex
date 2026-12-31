package ly.anoma.hex.verify

import java.io.File
import ly.anoma.hex.own.PressPreset
import ly.anoma.hex.own.Setting
import ly.anoma.hex.own.SettingsFile
import ly.anoma.hex.own.SettingsSchema
import ly.anoma.hex.own.Takes
import ly.anoma.hex.own.Toml
import ly.anoma.hex.own.TomlProblem

/** Settings files: every setting with every value, every pair, and every way a save can fail or the app can die in between. */
internal object Settings {
    private const val HEAD = "format = 1\n"
    private var broken = 0
    private val said = HashSet<String>()
    private fun wrong(what: String, how: String = "") { broken++; if (said.add(what)) println("BROKEN $what${if (how.isEmpty()) "" else "\n    $how"}\n") }

    /** Values a file may give [setting], as it writes them. [all]: each one there is, otherwise its ends. */
    private fun values(setting: Setting, all: Boolean): List<String> = when (val takes = setting.takes) {
        Takes.Flag -> listOf("true", "false")
        is Takes.Number -> (if (all) takes.range.toList() else listOf(takes.range.first, takes.range.last)).map(Int::toString)
        is Takes.Choice -> takes.values.keys.toList().let { if (all) it else listOf(it.first(), it.last()) }.map(Toml::write)
        is Takes.Order -> takes.names.keys.toList().let { names -> listOf(emptyList(), names, names.reversed()) + if (all) names.map(::listOf) else emptyList() }.map(Toml::write)
        is Takes.Own -> if (setting.path.endsWith("vocabulary")) listOf("[]", "[\"Anomaly\", \"say \\\"hi\\\"\"]") else listOf("\"Sent from h4x\"", "\"A \\\\ b\"")
    }
    private fun shown(phone: Phone) = SettingsSchema.all(phone).associate { it.path to it.takes.shown(it.current(phone)) }
    private fun ready(phone: Phone, text: String): SettingsFile.Plan.Ready? = when (val plan = SettingsFile.plan(phone, HEAD + text)) {
        is SettingsFile.Plan.Ready -> plan
        is SettingsFile.Plan.Refused -> { wrong("A file as the guide describes it is refused", "${plan.problems.joinToString { it.text }}\n    ${text.take(300)}"); null }
    }

    /** Applies [lines] (path to value) and checks that they, and nothing else, changed, and that undo brings everything back. */
    private fun once(phone: Phone, start: Map<String, Map<String, Any?>>, was: Map<String, String>, lines: Map<String, String>) {
        phone.disk = start; phone.restart()
        val text = lines.entries.joinToString("\n") { "${it.key} = ${it.value}" }
        val plan = ready(phone, text) ?: return
        val before = phone.seen()
        val undo = SettingsFile.apply(phone, plan) ?: return wrong("A change isn't saved though every save works", text)
        phone.restart(); SettingsFile.recover(phone)
        for ((path, now) in shown(phone)) {
            val want = lines[path] ?: was.getValue(path)
            // The slider stands where the chosen step is.
            if (path == "keyboard.custom_height_percent" && path !in lines && "keyboard.height" in lines) continue
            if (now != want) wrong(if (path in lines) "$path doesn't take its value" else "${lines.keys.first { it != path }.let { if (lines.size == 1) it else lines.keys.joinToString(" with ") }} changes $path too", "$text\n    $path is $now, not $want")
        }
        if (!SettingsFile.undo(phone, undo)) wrong("Undo isn't saved though every save works", text)
        phone.restart()
        if (phone.seen() != before) wrong("Undo leaves something behind", "$text\n    ${(phone.seen().entries - before.entries)} instead of ${(before.entries - phone.seen().entries)}")
    }

    private fun every(phone: Phone): Int {
        val list = SettingsSchema.all(phone)
        var count = 0
        // From a new phone, and from one where every setting is at its other end.
        for (used in listOf(false, true)) {
            phone.disk = emptyMap(); phone.restart()
            if (used) SettingsFile.apply(phone, ready(phone, list.joinToString("\n") { "${it.path} = ${values(it, false).last()}" }) ?: return count)
            phone.restart()
            val start = phone.disk; val was = shown(phone)
            for (one in list) for (value in values(one, true)) { once(phone, start, was, mapOf(one.path to value)); count++ }
            // One that follows another setting is also given the value it has.
            fun some(one: Setting) = if (one.now == null) values(one, false) else (values(one, false) + was.getValue(one.path)).distinct()
            for ((i, a) in list.withIndex()) for (b in list.drop(i + 1)) for (x in some(a)) for (y in some(b)) {
                once(phone, start, was, linkedMapOf(a.path to x, b.path to y)); count++
            }
        }
        return count
    }

    /** One wrong value or name among right ones: refused whole. */
    private fun refused(phone: Phone): Int {
        phone.disk = emptyMap(); phone.restart()
        var count = 0
        fun no(text: String) {
            count++
            if (SettingsFile.plan(phone, text) !is SettingsFile.Plan.Refused) wrong("A wrong file is taken", text)
        }
        val good = "keyboard.number_row = true\n"
        for (one in SettingsSchema.all(phone)) {
            val bad = when (val takes = one.takes) {
                Takes.Flag -> listOf("1", "\"true\"", "[]")
                is Takes.Number -> listOf("${takes.range.first - 1}", "${takes.range.last + 1}", "true", "\"${takes.range.first}\"", "[]")
                is Takes.Choice -> listOf("\"no such thing\"", "1", "true", "[]") + takes.byHand.values.map { "\"$it\"" }
                is Takes.Order -> listOf("[\"no such thing\"]", "true", "\"${takes.names.keys.first()}\"", takes.names.keys.first().let { "[\"$it\", \"$it\"]" })
                is Takes.Own -> listOf("1", "true") + if (one.path.endsWith("vocabulary")) listOf("[\"\"]", "[\"a\", \"a\"]") else listOf("\"\"", "\"a\\nb\"", "\"${"a".repeat(2000)}\"")
            }
            for (value in bad) { no(HEAD + good + "${one.path} = $value"); no(HEAD + "${one.path} = $value\n" + good) }
            no(HEAD + good + "${one.path}x = ${values(one, false).first()}")
            no("${one.path} = ${values(one, false).first()}")
            no("format = 2\n${one.path} = ${values(one, false).first()}")
            no("format = 0\n${one.path} = ${values(one, false).first()}")
        }
        for ((old, replacement) in SettingsSchema.moved) {
            count++
            val refused = SettingsFile.plan(phone, HEAD + good + "$old = true\n") as? SettingsFile.Plan.Refused
            if (refused == null || refused.problems.none { old in it.text && replacement in it.text }) wrong("Retired setting does not explain its replacement", "$old → $replacement")
        }
        no(""); no(HEAD)
        if (phone.seen().isNotEmpty()) wrong("Reading a file writes something")
        return count
    }

    private fun presets(phone: Phone): Int {
        var count = 0
        for (preset in PressPreset.entries) {
            phone.disk = emptyMap(); phone.restart()
            val was = shown(phone)
            SettingsFile.apply(phone, ready(phone, "press.preset = \"${preset.id}\"") ?: continue)
            val whole = shown(phone); count++
            whole.forEach { (path, now) -> if (now != was[path] && !path.startsWith("press.")) wrong("A preset changes $path") }
            for (one in SettingsSchema.all(phone).filter { it.path.startsWith("press.") }) for (value in values(one, false)) for (first in listOf(true, false)) {
                phone.disk = emptyMap(); phone.restart(); count++
                val lines = listOf("press.preset = \"${preset.id}\"", "${one.path} = $value").let { if (first) it else it.reversed() }
                SettingsFile.apply(phone, ready(phone, lines.joinToString("\n")) ?: continue)
                val now = shown(phone)
                for ((path, at) in now) if (at != if (path == one.path) value else whole.getValue(path)) wrong("A preset with ${one.path} makes $path something else", "$lines: $at")
            }
        }
        return count
    }

    /** The guide with every comment sign taken off its settings changes nothing, and as it is it names nothing. */
    private fun guide(phone: Phone) {
        for (start in listOf(emptyMap(), mapOf("typing" to mapOf<String, Any?>("numberRow" to true, "popups" to false), "speech" to mapOf<String, Any?>("vocabularyTerms" to "Secret", "signatureText" to "Mine")))) {
            phone.disk = start; phone.restart()
            val text = SettingsFile.guide(phone)
            if ("Secret" in text || "Mine" in text) wrong("The guide tells somebody's own words")
            val lines = text.lines()
            val body = lines.drop(lines.indexOfFirst { it.startsWith("# press.preset") } + 1)
            val on = body.joinToString("\n") { it.removePrefix("# ") }.lines().filter { it.startsWith("[") || " = " in it.substringBefore("  # ") }.joinToString("\n")
            val plan = ready(phone, on) ?: continue
            if (plan.changes.isNotEmpty()) wrong("The guide's own values change something", plan.changes.joinToString { "${it.setting.path} ${it.from} to ${it.to}" })
            val own = SettingsSchema.all(phone).count { it.takes is Takes.Own }
            if (plan.named.size + own != SettingsSchema.all(phone).size) wrong("The guide leaves a setting out", "${plan.named.size} of ${SettingsSchema.all(phone).size}")
            if (SettingsFile.plan(phone, text) is SettingsFile.Plan.Ready) wrong("The guide as it is changes something")
        }
    }

    /** Each save works, fails or never happens because the app dies: afterwards everything is as before or everything as asked. */
    private fun cut(phone: Phone): Int {
        val texts = listOf("keyboard.number_row = true", "keyboard.number_row = true\nlook.letter_size = 110", "keyboard.number_row = true\nlook.letter_size = 110\ndictation.language = \"es\"",
            "dictation.vocabulary = [\"Anomaly\"]\npress.speed = 120\ntyping.check_sentence = false\nlook.theme = \"${(SettingsSchema.all(phone).first { it.path == "look.theme" }.takes as Takes.Choice).values.keys.last()}\"")
        val used = mapOf("typing" to mapOf<String, Any?>("numberRow" to false, "swipe" to false), "speech" to mapOf<String, Any?>("spoken" to "en", "packs" to "x"), "other" to mapOf<String, Any?>("s" to setOf("a", "b"), "l" to 5L, "f" to 0.5f))
        var count = 0
        for (text in texts) for (start in listOf(emptyMap(), used)) {
            phone.disk = start; phone.restart()
            val before = phone.seen()
            val undo = SettingsFile.apply(phone, ready(phone, text) ?: continue)!!
            phone.restart(); val after = phone.seen(); val done = phone.disk
            for (back in listOf(false, true)) {
                val from = if (back) after else before; val to = if (back) before else after
                // Breadth first: a fate that ended before its last letter was used says all about the longer ones.
                val open = ArrayDeque(listOf(""))
                while (open.isNotEmpty()) {
                    val fate = open.removeFirst()
                    phone.disk = if (back) done else start; phone.restart(); phone.fate = fate + "?"
                    var used1 = 0
                    val worked: Boolean? = try {
                        if (back) SettingsFile.undo(phone, undo) else SettingsFile.apply(phone, ready(phone, text)!!) != null
                    } catch (_: Phone.Died) { null } finally { used1 = phone.saves }
                    count++
                    if (used1 > fate.length && 'x' !in fate) { for (next in "+-x") open += fate + next }
                    val how = "$text, ${if (back) "undo" else "change"}, saves $fate"
                    // The app goes on: what it sees is one or the other.
                    if (worked != null) (if (worked) to else from).let { if (phone.seen().minus(SettingsFile.PENDING) != it) wrong("After a save that ${if (worked) "worked" else "failed"} the app sees something else", "$how\n    ${phone.seen()}\n    $it") }
                    // It is started again, and putting back may fail or be cut short too.
                    val left = phone.disk
                    for (later in listOf("", "x", "+x", "++x", "+++x", "-", "+-", "++-", "+++-", "-x", "--", "+-x", "---", "----", "-----")) {
                        phone.disk = left; phone.restart(); phone.fate = later
                        try { SettingsFile.recover(phone) } catch (_: Phone.Died) {}
                        phone.restart(); SettingsFile.recover(phone); phone.restart()
                        val now = phone.seen()
                        if (now != from && now != to || worked == true && now != to || worked == false && now != from) wrong("After a new start the settings are neither as before nor as asked", "$how, then $later: $worked\n    $now")
                    }
                }
            }
        }
        return count
    }

    /** Texts from [Toml]'s own pieces for toml.py, which reads each with Python's TOML too: one line each, what [Toml.read] makes of it. */
    private fun texts(pieces: List<String>, before: String, length: Int, part: Int, parts: Int) {
        val out = java.io.PrintStream(java.io.FileOutputStream(java.io.FileDescriptor.out).buffered(1 shl 16), false, "UTF-8")
        val at = IntArray(length)
        fun plain(text: String) = buildString { for (c in text) if (c.isLetterOrDigit() && c.code < 128) append(c) else append("%").append(c.code.toString(16)).append(";") }
        while (true) {
            if ((at.getOrElse(0) { 0 } * pieces.size + at.getOrElse(1) { 0 }) % parts == part) {
                val text = at.joinToString("", before) { pieces[it] }
                out.println(try {
                    Toml.read(text).entries.map { (path, value) -> plain(path) + "=" + when (val v = value.value) {
                        is String -> "s" + plain(v); is Long -> "i$v"; is Boolean -> "b$v"; is List<*> -> "l" + v.joinToString(",") { plain(it as String) }
                        else -> error("a new kind of value")
                    } }.sorted().joinToString(" ", "+")
                } catch (_: TomlProblem) { "-" } catch (e: Exception) { "! $e" })
            }
            var i = length - 1
            while (i >= 0 && ++at[i] == pieces.size) at[i--] = 0
            if (i < 0) break
        }
        out.flush()
    }

    /** Text written by [Toml.write] is read back as it was. */
    private fun written(): Int {
        val letters = ("ab \"'\\\n\r\t#=[]{},.\u0000\u0001\u001f\u007f\u0085é’\u2028" ).map(Char::toString) + "😀"
        var count = 0
        fun check(value: Any) { count++; val got = Toml.read("a = ${Toml.write(value)}\nb = 1"); if (got["a"]?.value != value || got["b"]?.value != 1L) wrong("A written value is read back differently", Toml.write(value)) }
        for (a in letters + "") for (b in letters + "") for (c in letters + "") { check(a + b + c); check(listOf(a, b + c)) }
        for (n in listOf(0L, 1, -1, Long.MAX_VALUE, Long.MIN_VALUE)) check(n)
        check(true); check(false); check(emptyList<String>())
        return count
    }

    @JvmStatic fun main(args: Array<String>) {
        if (args[0] == "texts") return texts(File(args[1]).readText().split('\u0001'), File(args[2]).readText(), args[3].toInt(), args[4].toInt(), args[5].toInt())
        val phone = Phone(File(args[0]))
        println("${written()} values written and read back")
        println("${refused(phone)} wrong files")
        println("${presets(phone)} files with a preset")
        guide(phone)
        println("${cut(phone)} ways to fail or die while saving")
        println("${every(phone)} right files")
        println("$broken broken")
        kotlin.system.exitProcess(if (broken == 0) 0 else 1)
    }
}
