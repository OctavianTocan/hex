package ly.anoma.hex.own

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.Card
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A published build and what it brought. */
internal data class PastRelease(val code: Long, val name: String, val notes: List<String> = emptyList()) {
    // Only the production release pipeline encodes an instant in the build
    // number. A development version code or install time is not a release date.
    fun date(): String? {
        if (code !in 1..Int.MAX_VALUE.toLong()) return null
        val utc = Instant.ofEpochSecond(code*60).atZone(ZoneOffset.UTC)
        // Local own/review packages may use arbitrary codes, including 1.
        val stamp = DateTimeFormatter.ofPattern("yyyy.MM.dd-HHmm",java.util.Locale.ROOT).format(utc)
        if (!name.endsWith("-$stamp")) return null
        return utc.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
    }
}

/** The builds this one knows of, itself first: scripts/own/changelog.py packs them, so they need no connection. */
internal fun packagedReleases(context: Context): List<PastRelease> = runCatching {
    val json = context.assets.open("h4x-changelog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val releases = JSONObject(json).getJSONArray("releases")
    buildList {
        for (i in 0 until releases.length()) {
            val entry = releases.optJSONObject(i) ?: continue
            val code = entry.optLong("versionCode",-1)
            val version = (entry.opt("versionName") as? String)?.trim().orEmpty()
            val lines = entry.optJSONArray("notes") ?: continue
            if (code !in 1..Int.MAX_VALUE.toLong() || version.isBlank()) continue
            val notes = (0 until lines.length()).mapNotNull { at ->
                (lines.opt(at) as? String)?.trim()?.takeIf { it.isNotEmpty() }
            }
            add(PastRelease(code, version, notes))
        }
    }.distinctBy { it.code }.sortedByDescending { it.code }
}.getOrDefault(emptyList())

/** What kind of change a note is, by the word it starts with. A note without one comes first, with no heading. */
internal enum class NoteKind(val mark: String, val title: Int) {
    Plain("",0), New("New: ",R.string.notes_new), Better("Better: ",R.string.notes_better), Fixed("Fixed: ",R.string.notes_fixed);
    companion object {
        fun sorted(notes: List<String>): List<Pair<NoteKind,List<String>>> = notes
            .groupBy { note -> entries.drop(1).firstOrNull { note.startsWith(it.mark) } ?: Plain }
            .toSortedMap().map { (kind,some) -> kind to some.map { it.removePrefix(kind.mark).replaceFirstChar(Char::uppercaseChar) } }
    }
}

private data class History(val current: PastRelease, val previous: List<PastRelease>)

private fun history(context: Context): History {
    val installed = PastRelease(BuildConfig.VERSION_CODE.toLong(),BuildConfig.VERSION_NAME)
    val archive = packagedReleases(context)
    val own = BuildConfig.BUILD_TYPE == "own" && installed.date() != null
    val current = if (own) archive.firstOrNull { it.code == installed.code && it.name == installed.name } else null
    val previous = archive.filter { !own || it.code < installed.code }
    return History(current ?: installed,previous)
}

@Composable
internal fun ChangelogPage() {
    val context = LocalContext.current
    val history by produceState<History?>(null,context) {
        value = withContext(Dispatchers.IO) { history(context.applicationContext) }
    }
    val installed = PastRelease(BuildConfig.VERSION_CODE.toLong(),BuildConfig.VERSION_NAME)
    val own = BuildConfig.BUILD_TYPE == "own" && installed.date() != null
    Heading(R.string.release_current)
    ReleaseCard(history?.current ?: installed,
        development = !own, loaded = history != null)
    val previous = history?.previous.orEmpty()
    if (previous.isNotEmpty()) Heading(if (own) R.string.release_earlier else R.string.release_archive)
    for (release in previous) ReleaseCard(release)
}

@Composable
private fun ReleaseCard(release: PastRelease, development: Boolean = false, loaded: Boolean = true) {
    Card {
        Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(release.name,weight = FontWeight.SemiBold)
            Label(stringResource(R.string.release_build,release.code.toString()),size = 14,muted = true)
            Label(if (development) stringResource(R.string.release_development)
                else release.date() ?: stringResource(R.string.release_no_date),size = 14,muted = true)
        }
        if (loaded) {
            Rule()
            Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (release.notes.isEmpty()) Label(stringResource(R.string.release_no_notes),muted = true)
                for ((kind,some) in NoteKind.sorted(release.notes)) {
                    if (kind != NoteKind.Plain) Label(stringResource(kind.title),size = 14,muted = true,weight = FontWeight.Medium)
                    for (line in some) Label(line,lines = Int.MAX_VALUE)
                }
            }
        }
    }
}
