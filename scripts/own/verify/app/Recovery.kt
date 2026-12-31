package ly.anoma.hex.verify

import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.AssetManager
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.own.ArmFeatures
import ly.anoma.hex.own.Ears
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.Recovery
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.bloodChoice

/** The real version gate, retry decision and pin verifier, not a second Android implementation. */
internal object VoiceRecovery {
    @JvmStatic fun main(args: Array<String>) {
        // A language report is out-of-band. It can never become dictation text or replace real text on an unknown code.
        var reports = 0
        val candidates = listOf(DictationLanguage.English, DictationLanguage.Spanish, DictationLanguage.Norwegian)
        for (code in listOf("", "en", "es", "ro", "nn", "invalid", "EN", "es-419")) for (words in listOf(
            "", "Say en out loud.", "ésta es una prueba", "Word\n0\t25\tWord", "en\nAnother sentence")) {
            val heard = Ears.report("$code\n$words") ?: error("lost a valid envelope")
            check(heard.text == words.trim())
            val choice = bloodChoice(candidates, heard.language)
            if (DictationLanguage.matching(code) in candidates) check(choice != null && choice.language == DictationLanguage.matching(code) && choice.probabilities == null)
            else check(choice == null)
            reports++
        }
        check(Ears.report("truncated header") == null)
        println("$reports actual language-report routes; no metadata inserted, uncertain language never invented")
        val rows = listOf("Features : fp asimd", "Features : asimddp", "Features : asimdhp",
            "  Features : fp\tasimdhp  asimddp", "Features : asimddp2 asimdhp", "Features : asimddp asimdhp2", "Features without separator")
        var cpuCases = 0
        fun cores(lines: List<String>, allFast: Boolean, depth: Int) {
            val fast = lines.isNotEmpty() && allFast
            val parsed = ArmFeatures.fast(listOf("processor : 0") + lines)
            check(parsed == fast && ArmFeatures.speechLibrary(parsed) == if (fast) "hexears" else "hexearsbase")
            cpuCases++
            if (depth < 4) rows.forEachIndexed { index, row -> cores(lines + row, allFast && index == 3, depth + 1) }
        }
        cores(emptyList(), true, 0)
        println("$cpuCases CPU-flag routes, including mixed, missing, lookalike and malformed reports")
        var cases = 0
        for (count in listOf(Int.MIN_VALUE, -1, 0, 1, 2, 3, 200, Int.MAX_VALUE)) for (wrote in listOf(false, true)) {
            val marked = Recovery.mark(count)
            check(marked in 1..2 && (marked == 2) == (count >= 1))
            check(Recovery.finish(count, wrote) == when { wrote || count <= 0 -> 0; count == 1 -> 1; else -> 2 })
            cases++
        }
        // Exercise the real watched call without a native model: a recoverable asset exception is not a process crash.
        val prefs = Memory()
        val key = "lost ${BuildConfig.VERSION_CODE}"
        val assetFailure = IllegalStateException("synthetic read interruption")
        var observed = -1
        val context = object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
            override fun getAssets(): AssetManager { observed = prefs.getInt(key, 0); throw assetFailure }
        }
        prefs.edit().putInt("lost ${BuildConfig.VERSION_CODE-1}", 2).apply()
        check(!Ears.broken(context))
        for (before in 0..1) {
            prefs.edit().putInt(key, before).apply()
            repeat(2) {
                val error = runCatching { Ears.open(context, File("synthetic-model"), 1) }.exceptionOrNull()
                check(error === assetFailure && observed == before + 1 && prefs.getInt(key, 0) == before && !Ears.broken(context))
                cases++
            }
        }
        prefs.edit().putInt(key, 2).apply()
        check(Ears.broken(context))
        val paths = listOf<String?>(null, "chosen", "other")
        for (installed in paths) for (warm in listOf<String?>(null, "", "chosen", "other")) for (failed in paths) {
            val expected = when (warm) {
                null -> false
                "" -> installed == null || failed == installed
                else -> warm == installed
            }
            check(Recovery.reuse(warm, installed, failed) == expected)
            cases++
        }

        val file = File(args[0], "pinned-fixture").apply { mkdirs() }
        val bytes = "synthetic speech fixture".toByteArray()
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        fun fresh() = ModelStore("fixture", bytes.size.toLong(), hash, "", "bin")
        val store = fresh()
        val pinned = File(file, store.fileName)
        pinned.writeBytes(bytes)
        val permissions = Files.getPosixFilePermissions(pinned.toPath())
        try {
            Files.setPosixFilePermissions(pinned.toPath(), emptySet<PosixFilePermission>())
            check(!pinned.canRead()) { "Run the fixture as an unprivileged user" }
            check(store.verifiedIn(file) == null && pinned.exists()) { "A transient read failure removed a download" }
        } finally { Files.setPosixFilePermissions(pinned.toPath(), permissions) }
        check(store.verifiedIn(file) == pinned && pinned.readBytes().contentEquals(bytes))
        pinned.writeBytes(ByteArray(bytes.size))
        check(fresh().verifiedIn(file) == null && !pinned.exists()) { "Wrong bytes were not removed" }
        println("$cases crash-marker/loaded-model decisions, 3 actual file paths (unreadable, recovered, corrupt), 0 broken")
    }
}
