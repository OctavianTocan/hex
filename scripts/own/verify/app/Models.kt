package ly.anoma.hex.verify

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.ConnectivityManager
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executor
import ly.anoma.hex.own.Language
import ly.anoma.hex.own.LiveMeeting
import ly.anoma.hex.own.MeetingLink
import ly.anoma.hex.own.Models as Dictations
import ly.anoma.hex.own.OneModel
import ly.anoma.hex.own.PhoneWriter
import ly.anoma.hex.own.Task
import ly.anoma.hex.own.Voices
import ly.anoma.hex.own.Writer
import ly.anoma.hex.speech.ModelStore

/** One downloaded model for each task: every state that choosing, downloading, giving up, deleting, meetings and starting the app again lead to, up
 * to a number of steps, from phones that already have several. */
internal object Models {
    private var broken = 0
    private val said = HashSet<String>()
    private fun wrong(what: String, how: String) { broken++; if (said.add(what)) println("BROKEN $what\n    $how\n") }

    private class Phone(assets: File, private val disk: File) : ContextWrapper(null) {
        val kept = HashMap<String, Memory>()
        private val inside = android.content.res.AssetManager(assets)
        private val network = ConnectivityManager()
        override fun getApplicationContext(): Context = this
        override fun getAssets() = inside
        override fun getString(id: Int) = "text $id"
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = kept.getOrPut(name) { Memory() }
        override fun getNoBackupFilesDir() = disk
        override fun getMainExecutor() = Executor { it.run() }
        @Suppress("UNCHECKED_CAST") override fun <T> getSystemService(type: Class<T>): T = (if (type == ConnectivityManager::class.java) network else null) as T
    }

    /** [has]: whole files. [comes]: those on their way. [notes]: everything the app remembers. [meeting]: the model of the one that records. */
    private data class State(val has: Set<ModelStore>, val comes: Set<ModelStore>, val notes: Map<String, Map<String, Any?>>, val meeting: String?)
    private class Step(val name: String, val task: Task? = null, val id: String? = null, val gone: ModelStore? = null, val run: () -> Unit)

    private lateinit var phone: Phone
    private lateinit var disk: File
    private lateinit var tasks: List<Pair<Task, List<String>>>
    private lateinit var files: List<ModelStore>
    private val names = HashMap<ModelStore, String>()

    private fun here(store: ModelStore) = store.installed(phone) != null
    private fun meeting(on: Boolean) = MeetingLink::class.java.getDeclaredField("live").also { it.isAccessible = true }
        .set(null, if (on) LiveMeeting("a", 0, emptySet(), false, false) else null)
    private fun bring(store: ModelStore) {
        val mine = store.begin()
        RandomAccessFile(File(disk, store.fileName), "rw").use { it.setLength(store.size) }
        store.endedStopped(mine, disk)
        OneModel.arrived(phone)
    }
    private fun put(state: State) {
        // Files first: a download that is taken up writes nothing that is remembered.
        for (store in files) {
            store.deleteIn(disk)
            if (store in state.has) RandomAccessFile(File(disk, store.fileName), "rw").use { it.setLength(store.size) }
            else if (store in state.comes) store.download(phone)
        }
        for (memory in phone.kept.values) memory.held.clear()
        for ((name, notes) in state.notes) (phone.getSharedPreferences(name, 0) as Memory).held.putAll(notes)
        Dictations.choose(phone, Dictations.selection(phone))
        meeting(state.meeting != null)
    }
    private fun get(meeting: String?) = State(files.filter(::here).toSet(), files.filter { !here(it) && it.there(phone) }.toSet(),
        phone.kept.mapValues { (_, memory) -> memory.held.toMap() }.filterValues { it.isNotEmpty() }, meeting)

    private fun whole(task: Task, id: String) = task.needs(phone, id).let { (id.isEmpty() || it.isNotEmpty()) && it.all(::here) }
    /** What a task works with right now: the files of its choice, or the ones Automatic takes by itself. */
    private fun works(task: Task) = task.chosen(phone).let { id -> if (id.isEmpty() || whole(task, id)) task.keeps(phone, id).filter(::here).toSet() else null }

    private fun steps(state: State): List<Step> = tasks.flatMap { (task, ids) ->
        ids.map { id -> Step("${task.key} changes to \"$id\"", task, id) { OneModel.take(phone, task, id) } } +
            Step("${task.key} gives up what comes", task) { OneModel.leave(phone, task) } +
            Step("${task.key} deletes the rest", task) { OneModel.clearSpare(phone, task) } +
            ids.filter { it.isNotEmpty() && task === Task.Dictation }.map { id -> Step("a settings file says \"$id\"") { task.choose(phone, id) } }
    } + state.comes.map { file -> Step("${names[file]} is there") { bring(file) } } +
        state.has.map { file -> Step("${names[file]} is deleted by hand", gone = file) {
            val writer = Writer.entries.firstOrNull { it.model.store === file }
            if (writer == null) file.delete(phone) else { writer.model.delete(phone); PhoneWriter.removed(phone, writer) }
        } } + Step("a meeting ${if (state.meeting != null) "ends" else "begins"}") { meeting(state.meeting == null); look() }
    private val again = OneModel::class.java.getDeclaredMethod("look", Context::class.java).also { it.isAccessible = true }
    private fun look() { again.invoke(OneModel, phone) }

    private var whole = true
    private fun every(start: State, most: Int, seen: HashSet<State>): Int {
        var count = 0
        var edge = listOf(start to "")
        seen += start
        repeat(most) {
            val next = ArrayList<Pair<State, String>>()
            for ((state, way) in edge) for (step in steps(state)) {
                put(state)
                val before = tasks.associate { (task, _) -> task to works(task) }
                val chosen = tasks.associate { (task, _) -> task to task.chosen(phone) }
                val coming = tasks.associate { (task, _) -> task to OneModel.next(phone, task) }
                step.run()
                count++
                val meets = MeetingLink.live != null
                val now = get(if (meets) state.meeting ?: Task.Dictation.chosen(phone) else null)
                val how = "$way${step.name}\n    had ${state.has.map(names::get)}, coming ${state.comes.map(names::get)}\n    has ${now.has.map(names::get)}, coming ${now.comes.map(names::get)}, " +
                    tasks.joinToString { (task, _) -> "${task.key}=${task.chosen(phone)}${OneModel.next(phone, task)?.let { " then $it" }.orEmpty()}" }
                check(state, step, now, before, chosen, coming, meets, how)
                if (seen.add(now)) next += now to "$way${step.name}; "
            }
            edge = next
        }
        if (edge.isNotEmpty()) whole = false
        return count
    }

    private fun check(state: State, step: Step, now: State, before: Map<Task, Set<ModelStore>?>, chosen: Map<Task, String>, coming: Map<Task, String?>, meets: Boolean, how: String) {
        val used = tasks.flatMap { (task, _) -> task.keeps(phone, task.chosen(phone)) + OneModel.next(phone, task)?.let { task.needs(phone, it) }.orEmpty() }.toSet()
        for ((task, _) in tasks) {
            val id = task.chosen(phone); val next = OneModel.next(phone, task)
            // What works goes on working, whatever happens beside it.
            if (before[task] != null && works(task) == null && step.gone == null && !step.name.startsWith("a settings")) wrong("A task is left without its model", "${task.key}: $how")
            // Its model changes only when somebody chose another one and that one is whole.
            if (id != chosen[task] && !(step.task === task && step.id == id) && coming[task] != id && step.gone == null && !step.name.startsWith("a settings")) wrong("A task changes by itself", "${task.key}: $how")
            if (id != chosen[task] && before[task] != null && !whole(task, id) && step.gone == null && !step.name.startsWith("a settings") && id.isNotEmpty()) wrong("A task changes to what isn't there", "${task.key}: $how")
            // Automatic takes the better one of what came for the other writing tool, and has one either way.
            val had = before[task].orEmpty(); val has = works(task).orEmpty()
            if (id == chosen[task] && step.gone == null && step.task !== task && if (id.isEmpty()) had.isNotEmpty() && has.isEmpty() else !has.containsAll(had))
                wrong("A task loses a file it works with", "${task.key}: $how")
            if (next != null && whole(task, next)) wrong("What is whole doesn't take over", "${task.key}: $how")
            // Only one stays after a change.
            val late = state.notes["models"]?.get("clear.${task.key}") == true && step.name == "a meeting ends"
            val changed = late || step.task === task && step.id != null || coming[task] != null && next == null && id == coming[task]
            if (changed && next == null && whole(task, id) && !(task.busy && meets)) {
                val left = task.files(phone).flatMap { it.second }.filter { it !in used && it.there(phone) }
                if (left.isNotEmpty()) wrong("More than one model stays", "${task.key}: ${left.map(names::get)}, $how")
            }
            if (OneModel.spare(phone, task).second > 0 && task.keeps(phone, id).any { it in task.files(phone).flatMap { it.second } && it !in used }) wrong("A model in use counts as left over", how)
        }
        step.task?.let { task ->
            if (step.id != null) {
                if (task.chosen(phone) != step.id && OneModel.next(phone, task) != step.id) wrong("A choice is forgotten", how)
                if (!(step.id.isEmpty() && chosen[task] == "")) for (file in task.needs(phone, step.id)) if (!file.there(phone)) wrong("A choice doesn't download what it needs", how)
            }
            if (step.name.endsWith("gives up what comes") && OneModel.next(phone, task) != null) wrong("What was given up still comes", how)
        }
        // Nobody else's download starts or stops, and nothing starts that nobody chose.
        for (file in now.comes - state.comes) if (file !in used) wrong("Something downloads that nobody chose", how)
        for (file in state.has - now.has) {
            if (file === step.gone) continue
            if (file in used) wrong("A model that is chosen was deleted", how)
            if (meets && state.meeting != null && file in Task.Dictation.keeps(phone, state.meeting)) wrong("A meeting's model was deleted", how)
        }
    }

    /** Language models can run in the check as on a phone. */
    private fun able() {
        Language.able
        val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null) as sun.misc.Unsafe
        val field = Language::class.java.getDeclaredField("able\$delegate")
        @Suppress("DEPRECATION") unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), lazyOf(true))
        check(Language.able)
    }

    @JvmStatic fun main(args: Array<String>) {
        val most = args[2].toInt()
        disk = File(args[1], "phone-models").also { it.deleteRecursively(); it.mkdirs() }
        phone = Phone(File(args[0]), disk)
        able()
        val speech = Dictations.all(phone).take(2)
        val voices = Voices.all(phone)
        // One in two files, one for two languages, and one whose speaker is a file of its own.
        val two = voices.first { it.files.size > 1 }; val shared = voices.first { it.speaks("en") && it.speaks("es") && it !== two }
        fun voice(language: String) = listOf("") + listOf(two, shared).filter { it.speaks(language) }.map { model -> "${model.id}/${model.speakers.first { it.speaks(language) }.id}" }
        val kinds = listOf(
            "dictation" to listOf<Pair<Task, List<String>>>(Task.Dictation to listOf("") + speech.map { it.id }),
            "writing" to listOf(Task.grammar to listOf("", Writer.Gemma.name, Writer.Lfm.name, Writer.Loqira.name), Task.rewrite to listOf("", Writer.Gemma.name, Writer.Lfm.name)),
            "reading" to listOf(Task.Reading("en") to voice("en"), Task.Reading("es") to voice("es")))
        for (task in Task.all(phone)) for ((name, list) in task.files(phone)) list.forEachIndexed { i, file -> names.getOrPut(file) { if (list.size == 1) name else "$name ${i + 1}" } }
        for (writer in Writer.entries) names[writer.model.store] = writer.name
        names[ModelStore.small] = "small"; names[ModelStore.english] = "english"
        for ((kind, list) in kinds) {
            tasks = list
            files = (list.flatMap { (task, ids) -> ids.flatMap { task.needs(phone, it) } } + if (kind == "dictation") listOf(ModelStore.english) else emptyList()).distinct()
            val seen = HashSet<State>(); var count = 0; whole = true
            // A new phone, and ones that have some or all of them from before.
            val starts = listOf(emptySet(), files.toSet()) + files.map(::setOf)
            for (has in starts) for (first in list.first().second) for (english in if (kind == "dictation") listOf(false, true) else listOf(false)) {
                put(State(has, emptySet(), emptyMap(), null))
                list.first().first.choose(phone, first)
                if (english) ly.anoma.hex.speech.SpeechPreferences(phone).fastEnglish = true
                val start = get(null)
                if (start !in seen) count += every(start, most, seen)
            }
            println("$count changes of $kind models, ${if (whole) "all " else ""}${seen.size} phones they lead to")
        }
        disk.deleteRecursively()
        println("$broken broken")
        kotlin.system.exitProcess(if (broken == 0) 0 else 1)
    }
}
