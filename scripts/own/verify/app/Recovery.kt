package ly.anoma.hex.verify

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.Recovery

/** The real version gate, retry decision and pin verifier, not a second Android implementation. */
internal object VoiceRecovery {
    @JvmStatic fun main(args: Array<String>) {
        var cases = 0
        val numbers = listOf(-1, 0, 1, 2, 73, 1000000, Int.MAX_VALUE)
        for (now in numbers.drop(2)) for (marked in numbers) for (count in listOf(Int.MIN_VALUE,-1,0,1,2,3,200,Int.MAX_VALUE)) {
            val ends = Recovery.ends(now, marked, count)
            check(ends in 0..2)
            check((ends >= 2) == (marked == now && count >= 2))
            check((ends == 1) == (marked == now && count == 1))
            cases++
        }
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
        println("$cases release/loaded-model decisions, 3 actual file paths (unreadable, recovered, corrupt), 0 broken")
    }
}
