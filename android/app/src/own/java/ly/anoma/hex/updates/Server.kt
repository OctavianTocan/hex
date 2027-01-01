package ly.anoma.hex.updates

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import ly.anoma.hex.R
import ly.anoma.hex.own.most
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Optional immutable separately verified starter package-set publication.
 * The ordinary full APK fields remain unchanged and usable by older apps. */
internal data class StarterPublication(val file:String,val bytes:Long,val sha:String)

/** A version on our server. Its number counts the minutes since 1970. */
internal class Release(private val said: JSONObject) {
    val code = said.getLong("versionCode")
    val name: String = said.getString("versionName")
    val minSdk = said.optInt("minSdk", 31)
    val size = said.getLong("size")
    val hash: String = said.getString("sha256")
    val key: String get() = "$code:$hash"
    val file: String = said.getString("file").also { if (!it.matches(Regex("[a-z0-9.-]+\\.apk"))) throw JSONException("file") }
    // A missing/malformed optional route must not remove the ordinary full fallback.
    val starter:StarterPublication?=runCatching{
        val entry=said.getJSONObject("starter")
        val filename=entry.getString("file");val bytes=entry.getLong("size");val sha=entry.getString("sha256")
        require(filename=="hex-$code-features.json"&&bytes in 1..100_000L&&sha.matches(Regex("[a-f0-9]{64}")))
        StarterPublication(filename,bytes,sha)
    }.getOrNull()

    /** What came after one version, up to this one or an [upTo] before it, newest first. */
    fun news(after: Long, upTo: Long = code): List<News> {
        val all = said.optJSONArray("news") ?: JSONArray()
        return (0 until all.length()).map(all::getJSONObject)
            .map { one -> News(one.getLong("code"), one.optString("name"), one.getJSONArray("notes").let { notes -> List(notes.length(), notes::getString) }) }
            .filter { it.code in after + 1..upTo }.sortedByDescending { it.code }
    }
    override fun toString() = said.toString()
}

/** What one change brought, and its minute. */
internal class News(val code: Long, val name: String, val notes: List<String>)

/** Reads `latest.json` and the package beside it (scripts/own/publish.sh puts both there). */
internal class Server(private val context: Context) {
    val file = File(context.cacheDir, "own-update.apk")
    /** Tells Android which code to compile while it installs. Without it an update works too, only less smoothly at first. */
    val hints = File(context.cacheDir, "own-update.dm")

    fun clear() { file.delete(); hints.delete() }

    fun latest() = try { Release(JSONObject(open("latest.json").inputStream.use { String(it.most(100_000) ?: throw IOException("too long")) })) }
        catch (e: JSONException) { throw IOException(e) }

    /** Whether the whole package is on this phone. */
    fun here(release: Release) = file.length() == release.size && hash() == release.hash

    fun download(release: Release, progress: (Int) -> Unit) {
        if (here(release)) return
        clear()
        try { open(release.file.replace(".apk", ".dm")).inputStream.use { from -> hints.writeBytes(from.most(1_000_000) ?: throw IOException("too long")) } }
        catch (_: IOException) { hints.delete() }
        open(release.file).inputStream.use { from -> file.outputStream().use { to ->
            val part = ByteArray(65536)
            var size = 0L
            var told = -1
            while (true) {
                val n = from.read(part)
                if (n < 0) break
                size += n
                if (size > release.size) throw IOException("too long")
                to.write(part, 0, n)
                val now = (size * 100 / release.size).toInt()
                if (now != told) { told = now; progress(now) }
            }
        } }
        if (!here(release)) { clear(); throw IOException("damaged") }
    }

    private fun open(name: String) = (URL(context.getString(R.string.own_update_server) + name).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 30_000
        useCaches = false
        if (responseCode != 200) throw IOException("$name: $responseCode")
    }

    private fun hash(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { from ->
            val part = ByteArray(65536)
            while (true) { val n = from.read(part); if (n < 0) break; digest.update(part, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
