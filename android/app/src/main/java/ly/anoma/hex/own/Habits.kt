package ly.anoma.hex.own

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import ly.anoma.hex.Entry
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.typing.TypingModel
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.exp
import kotlin.math.ln

/** How somebody writes in one language: how often they use each of the model's words, and each after which. It makes those
 * words likelier wherever the model is asked, so for corrections, completions, next words and swipes alike. It stays in one
 * file on the phone, which no backup copies. */
internal class Habits private constructor(private val model: TypingModel, private val file: File) {
    private val words = ConcurrentHashMap<Int, Float>()
    private val pairs = ConcurrentHashMap<Long, Float>()
    /** For each word, what was written after it. */
    private val after = ConcurrentHashMap<Int, ConcurrentHashMap<Int, Float>>()
    private val firsts = ConcurrentHashMap<Int, Float>()
    /** Spellings the model lacks, counted until they are worth keeping. Only in memory. */
    private val strange = HashMap<String, Int>()
    @Volatile private var total = 0f
    /** One bit for each word of the model that was ever used, as this is asked thousands of times for one tap. */
    private val used = LongArray((model.words + 63) / 64)
    private var unsaved = 0

    /** What [word] costs after [previous] when the model alone says [cost], in nats. Never more. */
    fun cost(previous: Int, word: Int, cost: Double): Double {
        if (word < 0 || word >= model.words) return cost
        if (used[word shr 6] ushr (word and 63) and 1L == 0L) return cost
        val seen = total
        val trust = ALONE * seen / (seen + ALONE_AFTER)
        var share = (1 - trust) * exp(-cost) + trust * (words[word] ?: 0f) / seen.coerceAtLeast(1f)
        val before = if (previous >= 0) firsts[previous] ?: 0f else 0f
        if (before > 0f) {
            val sure = PAIRED * before / (before + PAIRED_AFTER)
            share = (1 - sure) * share + sure * (pairs[key(previous, word)] ?: 0f) / before
        }
        return minOf(cost, -ln(share.coerceAtLeast(1e-12)))
    }

    /** What was written after [previous] more than once, the commonest first. */
    fun next(previous: Int, most: Int = 6): List<Int> = after[previous]?.entries?.filter { it.value >= TWICE }
        ?.sortedByDescending { it.value }?.take(most)?.map { it.key }.orEmpty()

    /** The words used more than once that go on from [prefix], the likeliest after [previous] first. */
    fun completions(prefix: String, previous: Int, most: Int = 2): List<Int> = if (prefix.isEmpty()) emptyList() else
        words.entries.asSequence().filter { it.value >= TWICE && model.begins(it.key, prefix) }
            .map { it.key }.toList().let { model.likeliest(it, previous, most) }

    /** [word] was written after [previous], both lowercase. True when it is a spelling the model lacks that has now been
     * written often enough to be a word of its own. */
    @Synchronized fun wrote(previous: String?, word: String): Boolean {
        val id = model.index(word)
        if (id < 0) {
            if (strange.size > MOST_STRANGE) strange.clear()
            val times = (strange[word] ?: 0) + 1
            strange[word] = times
            return times == OFTEN
        }
        put(previous?.let(model::index) ?: -1, id, 1f)
        if (total > MOST) fade()
        if (++unsaved == SAVE_EVERY) writer.execute(this::save)
        return false
    }

    private fun put(previous: Int, id: Int, times: Float) {
        words.merge(id, times, Float::plus); total += times
        used[id shr 6] = used[id shr 6] or (1L shl (id and 63))
        if (previous >= 0) pair(previous, id, times)
    }
    private fun pair(previous: Int, id: Int, times: Float) {
        val now = pairs.merge(key(previous, id), times, Float::plus) ?: times
        firsts.merge(previous, times, Float::plus)
        after.getOrPut(previous) { ConcurrentHashMap() }[id] = now
    }

    /** What was written long ago counts for less, and what was written once goes. */
    private fun fade() {
        val oldWords = words.toMap(); val oldPairs = pairs.toMap()
        words.clear(); pairs.clear(); after.clear(); firsts.clear(); total = 0f; used.fill(0)
        for ((id, times) in oldWords) if (times / 2 >= FAINT) put(-1, id, times / 2)
        for ((both, times) in oldPairs) if (times / 2 >= FAINT) pair((both ushr 32).toInt(), both.toInt(), times / 2)
    }

    @Synchronized fun save() {
        if (unsaved == 0) return
        unsaved = 0
        val text = buildString {
            for ((id, times) in words) append(model.text(id)).append('\t').append(times).append('\n')
            for ((both, times) in pairs) append(model.text((both ushr 32).toInt())).append('\t').append(model.text(both.toInt()))
                .append('\t').append(times).append('\n')
        }
        writer.execute {
            val target = AtomicFile(file)
            runCatching {
                val out = target.startWrite()
                try { out.write(text.toByteArray()); target.finishWrite(out) } catch (failed: Throwable) { target.failWrite(out); throw failed }
            }
        }
    }

    @Synchronized private fun load() {
        if (!file.exists()) return
        runCatching {
            AtomicFile(file).openRead().bufferedReader().useLines { lines ->
                for (line in lines) {
                    val parts = line.split('\t')
                    val times = parts.last().toFloatOrNull() ?: continue
                    val id = model.index(parts[parts.size - 2])
                    if (id < 0) continue
                    if (parts.size == 2) put(-1, id, times)
                    else model.index(parts[0]).let { if (it >= 0) pair(it, id, times) }
                }
            }
        }
    }

    companion object {
        /** How far a word's own count, and its count after the word before, may outweigh the model, and after how much writing
         * half of that is reached. */
        private const val ALONE = 0.25
        private const val ALONE_AFTER = 800f
        private const val PAIRED = 0.6
        private const val PAIRED_AFTER = 6f
        private const val TWICE = 1.5f
        private const val FAINT = 0.6f
        private const val MOST = 30_000f
        private const val MOST_STRANGE = 2_000
        private const val OFTEN = 3
        private const val SAVE_EVERY = 25
        private const val PREFERENCES = "own.typing"
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "Hex habits").apply { isDaemon = true } }
        private val models = ConcurrentHashMap<String, TypingModel>()

        private fun key(previous: Int, word: Int) = (previous.toLong() shl 32) or word.toLong()
        private fun file(context: Context, language: String) = File(context.noBackupFilesDir, "habits-$language.tsv")
        private fun saved(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        fun wanted(context: Context) = saved(context).getBoolean("habits", true)

        /** [model] from now on knows the habits in its language, if they are wanted. */
        @Synchronized fun join(context: Context, model: TypingModel): TypingModel {
            models[model.language] = model
            if (model.habits == null && wanted(context)) model.habits = Habits(model, file(context, model.language)).also { writer.execute(it::load) }
            return model
        }

        fun saveAll() { for (model in models.values) model.habits?.let { writer.execute(it::save) } }

        /** The same, done when this returns. */
        fun saveNow() {
            saveAll()
            // Saving puts the writing itself after what waits already, so one turn more.
            repeat(2) { writer.submit {}.get() }
        }

        fun want(context: Context, on: Boolean) {
            saved(context).edit { putBoolean("habits", on) }
            if (!on) forget(context)
            else for (model in models.values) join(context, model)
        }

        /** What was learned becomes what the [files] of a backup hold. */
        @Synchronized fun replace(context: Context, files: Map<String, String>) {
            for (model in models.values) model.habits = null
            // On the writer's thread, so that nothing still being saved lands on top.
            writer.submit { for ((name, text) in files) File(context.noBackupFilesDir, name).writeText(text) }.get()
            if (wanted(context)) for (model in models.values) join(context, model)
        }

        /** Everything that was learned goes, from memory and from the phone. */
        @Synchronized fun forget(context: Context) {
            for (model in models.values) model.habits = null
            writer.execute { context.noBackupFilesDir.listFiles { one -> one.name.startsWith("habits-") }?.forEach { it.delete() } }
            if (wanted(context)) for (model in models.values) model.habits = Habits(model, file(context, model.language))
        }
    }
}

/** Follows the text as it is written and tells [Habits] about each word one word late, once it has stayed as it is: a
 * correction that was taken back, or a word deleted at once, teaches nothing. */
internal class HabitWatch {
    /** The ends of the texts the last words were learned in, so that none counts twice. */
    private val told = ArrayDeque<String>()

    /** A word ended, and [text] is what stands before the cursor. [all] when nothing more follows, so the last one counts too.
     * [habits] are those of a word's own language.
     * [learned] hears of a spelling that has become a word of its own, and the text before it. */
    fun ended(text: String, habits: (String) -> Habits?, all: Boolean, learned: (String, String) -> Unit) {
        val whole = text.trimEnd(); val line = whole.substringAfterLast('\n')
        val cut = text.length >= REACH && line.length == whole.length
        val found = WORD.findAll(line).toList()
        val last = found.lastIndex - if (all) 0 else 1
        for (at in maxOf(0, if (all) last - 1 else last)..last) {
            val one = found[at]
            // The first of a cut line may be half a word.
            if (one.range.first == 0 && cut) continue
            val end = line.substring(0, one.range.last + 1).takeLast(MARK)
            if (end in told) continue
            told.addLast(end); if (told.size > 8) told.removeFirst()
            // Part of an address, a number or a name of a file.
            val around = listOf(line.getOrNull(one.range.first - 1), line.getOrNull(one.range.last + 1))
            if (around.any { it != null && (it.isDigit() || it in "@/_#\\-") } || line.getOrNull(one.range.last + 2)?.isLetter() == true &&
                around[1] == '.') continue
            val before = found.getOrNull(at - 1)?.takeIf { line.substring(it.range.last + 1, one.range.first).isBlank() }
            if (habits(one.value)?.wrote(before?.let(::plain), plain(one)) == true) learned(one.value, line.substring(0, one.range.first))
        }
        if (all) told.clear()
    }

    fun forget() = told.clear()

    private fun plain(word: MatchResult) = word.value.replace('’', '\'').lowercase()

    private companion object {
        val WORD = Regex("\\p{L}[\\p{L}'’]*")
        /** As much of the text as the keyboard reads. */
        const val REACH = 96
        const val MARK = 40
    }
}

/** The switch for [Habits], and the way to have it all forgotten. */
@Composable
internal fun HabitRows() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(Habits.wanted(context)) }
    var forgotten by remember { mutableStateOf(false) }
    Toggle(stringResource(R.string.own_habits), stringResource(R.string.own_habits_detail), on, noteLines = Int.MAX_VALUE) { on = it; Habits.want(context, it) }
    if (on) {
        Rule()
        Entry(stringResource(if (forgotten) R.string.own_habits_forgotten else R.string.own_habits_forget), action = { Habits.forget(context); forgotten = true })
    }
}

/** Which other language the same keys type. */
@Composable
internal fun SecondLanguageRow() {
    val context = LocalContext.current
    val main = remember {
        ly.anoma.hex.speech.typingLayout(ly.anoma.hex.typing.TypingPreferences(context).pinnedLayout, ly.anoma.hex.speech.SpeechPreferences(context).spoken)?.layoutCode
    }
    var now by remember { mutableStateOf(TwoLanguages.second(context, main)) }
    val every = listOf<String?>(null) + (TwoLanguages.all - listOfNotNull(main).toSet())
    fun name(language: String?) = language?.let { java.util.Locale.forLanguageTag(it) }?.let { it.getDisplayLanguage(it) }
        ?.replaceFirstChar { it.uppercase() }
    Entry(stringResource(R.string.own_second), stringResource(R.string.own_second_detail),
        name(now) ?: stringResource(R.string.own_second_none), {
            now = every[(every.indexOf(now) + 1) % every.size]
            TwoLanguages.choose(context, now)
        }, noteLines = Int.MAX_VALUE)
}
