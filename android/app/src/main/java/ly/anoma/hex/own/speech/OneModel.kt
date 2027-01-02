package ly.anoma.hex.own

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechPreferences

/** Something h4x does with one downloaded model at a time. Its choices go by id, and "" is what works without choosing. */
internal sealed class Task(val key: String) {
    abstract fun chosen(context: Context): String
    abstract fun choose(context: Context, id: String)
    /** What a choice needs on the phone. */
    abstract fun needs(context: Context, id: String): List<ModelStore>
    /** What stays while it is the choice. */
    open fun keeps(context: Context, id: String) = needs(context, id)
    open fun readyWithoutFiles(id:String)=id.isEmpty()
    /** Everything that could be downloaded for this, by name. */
    abstract fun files(context: Context): List<Pair<String, List<ModelStore>>>
    open fun delete(context: Context, file: ModelStore) = file.delete(context)
    /** Something still works with the choice before, so nothing may go yet. */
    open val busy get() = false

    object Dictation : Task("dictation") {
        override fun chosen(context: Context) = Models.selection(context)
        override fun choose(context: Context, id: String) = Models.choose(context, id)
        /** Automatic has Hex's own two, the second only for those who turned it on. */
        override fun needs(context: Context, id: String) =
            (if (id.isEmpty()) listOfNotNull(ModelStore.small, ModelStore.english.takeIf { SpeechPreferences(context).fastEnglish })
            else listOfNotNull(Models.all(context).firstOrNull { it.id == id }?.store)) + LeanSpeechAssets.requiredDownloads(context,id)
        override fun keeps(context: Context, id: String) = if (id.isEmpty()) listOf(ModelStore.small, ModelStore.english)+LeanSpeechAssets.requiredDownloads(context,id) else needs(context, id)
        // Shared immutable support data may serve other models. A canceled
        // pending model or old-model cleanup must not delete it.
        override fun delete(context:Context,file:ModelStore){if(!LeanSpeechAssets.isDependency(file))super.delete(context,file)}
        override fun files(context: Context) = Models.all(context).map { it.name to listOf(it.store) } +
            listOf(context.getString(R.string.model_whisper) to listOf(ModelStore.small), context.getString(R.string.model_fast) to listOf(ModelStore.english))
        /** A meeting and an annotation keep the model that they began with. */
        override val busy get() = MeetingLink.live != null || AnnotateLink.live != null || ly.anoma.hex.speech.SpeechModel.captureInUse
    }

    /** Explicit optional second pin. Choosing None does not delete the user's previously
     * downloaded backup; ordinary primary spare-file management is still available. */
    object BackupDictation:Task("dictation.backup") {
        override fun chosen(context:Context)=Models.backupSelection(context)
        override fun choose(context:Context,id:String)=Models.chooseBackup(context,id)
        override fun needs(context:Context,id:String):List<ModelStore>{
            val model=Models.backupModelId(id)?:return emptyList()
            return if(model.isEmpty())LeanSpeechAssets.requiredDownloads(context,model) else Dictation.needs(context,model)
        }
        override fun keeps(context:Context,id:String):List<ModelStore>{
            val model=Models.backupModelId(id)?:return emptyList()
            return Dictation.keeps(context,model)
        }
        override fun readyWithoutFiles(id:String)=id.isEmpty()||id==Models.AUTOMATIC_BACKUP
        override fun files(context:Context):List<Pair<String,List<ModelStore>>> = emptyList()
        override fun delete(context:Context,file:ModelStore){if(!LeanSpeechAssets.isDependency(file))super.delete(context,file)}
        override val busy get()=Dictation.busy
    }

    /** Correcting or rewriting. Both take their models from the same ones. */
    class Writing(private val grammar: Boolean) : Task(if (grammar) "grammar" else "rewrite") {
        override fun chosen(context: Context) = PhoneWriter.choice(context, grammar)?.name.orEmpty()
        override fun choose(context: Context, id: String) = PhoneWriter.choose(context, grammar, writer(id))
        override fun needs(context: Context, id: String) = listOfNotNull(writer(id)?.model?.store)
        /** Automatic has whichever it would take, as Gemini Nano doesn't answer everywhere. */
        override fun keeps(context: Context, id: String) =
            if (id.isEmpty()) listOfNotNull(PhoneWriter.automatic(context, grammar)?.model?.store) else needs(context, id)
        override fun files(context: Context) = Writer.entries.map { context.getString(it.title) to listOf(it.model.store) }
        override fun delete(context: Context, file: ModelStore) = Writer.entries.first { it.model.store === file }.model.delete(context)
        private fun writer(id: String) = Writer.entries.firstOrNull { it.name == id }
    }

    /** Reading one language aloud, by "model/speaker". */
    class Reading(private val language: String) : Task("read.$language") {
        override fun chosen(context: Context) = Voices.choice(context, language).orEmpty()
        override fun choose(context: Context, id: String) = Voices.choose(context, language, id.ifEmpty { null })
        override fun needs(context: Context, id: String): List<ModelStore> {
            val model = model(context, id) ?: return emptyList()
            return model.files + listOfNotNull(model.speakers.firstOrNull { it.id == id.substringAfter('/') }?.store)
        }
        /** Another speaker of the same model is one of its small files away. */
        override fun keeps(context: Context, id: String) = model(context, id)?.everything.orEmpty()
        override fun files(context: Context) = Voices.all(context).map { it.name to it.everything }
        override fun delete(context: Context, file: ModelStore) { Voices.forget(); file.delete(context) }
        private fun model(context: Context, id: String) = Voices.all(context).firstOrNull { it.id == id.substringBefore('/') }
    }

    companion object {
        val grammar = Writing(true)
        val rewrite = Writing(false)
        fun all(context: Context) = listOf(Dictation, BackupDictation, grammar, rewrite) + Voices.all(context).flatMap { it.languages }.distinct().map(::Reading)
    }
}

/** One downloaded model for each [Task]. Another one is downloaded beside it, takes over once it is whole, and the one before it is deleted
 * then, unless another task has it too. Used from the main thread. */
internal object OneModel {
    /** Goes up with every change, for a page to look again. */
    var changes by mutableIntStateOf(0)
        private set
    private val main = Handler(Looper.getMainLooper())
    private const val LATER = 10_000L

    // Two notes for each task: what takes over once it is whole, and that the ones before it still have to go.
    private const val NEXT = "next."
    private const val CLEAR = "clear."
    private fun kept(context: Context) = context.getSharedPreferences("models", Context.MODE_PRIVATE)
    fun next(context: Context, task: Task): String? = kept(context).getString(NEXT + task.key, null)
    private fun next(context: Context, task: Task, id: String?) = kept(context).edit { putString(NEXT + task.key, id) }

    private fun whole(context: Context, task: Task, id: String) =
        task.needs(context, id).let { files -> (task.readyWithoutFiles(id) || files.isNotEmpty()) && files.all { it.installed(context) != null } }

    /** Changes to [id], downloading what it needs first. Until it is there the one before goes on, if that works. */
    fun take(context: Context, task: Task, id: String) {
        val chosen = task.chosen(context)
        val before = next(context, task)
        if (id == chosen || whole(context, task, id) || chosen.isNotEmpty() && !whole(context, task, chosen)) begin(context, task, id)
        else next(context, task, id)
        if (before != null && before != id) clear(context, task, task.needs(context, before))
        if (id != chosen || id.isNotEmpty()) task.needs(context, id).filter { it.installed(context) == null }.forEach { it.download(context) }
        changes++
    }
    private fun begin(context: Context, task: Task, id: String) {
        task.choose(context, id)
        next(context, task, null)
        kept(context).edit { putBoolean(CLEAR + task.key, true) }
        settle(context, task)
    }

    /** The next one isn't wanted after all: nothing of it stays. */
    fun leave(context: Context, task: Task) {
        val id = next(context, task) ?: return
        next(context, task, null)
        clear(context, task, task.needs(context, id))
        changes++
    }

    /** A download is whole. Comes from its own thread. */
    fun arrived(context: Context) = context.mainExecutor.execute { look(context) }
    /** Also for what came in just before the app ended. A moment later then, when it is known whether a meeting runs. */
    fun start(context: Context) { main.postDelayed({ look(context) }, LATER) }
    private fun open(context: Context) = kept(context).all.keys.any { it.startsWith(NEXT) || it.startsWith(CLEAR) }
    /** The app is opened: what somebody chose goes on downloading, on Wi-Fi if they didn't say otherwise. */
    fun resume(context: Context) {
        if (open(context)) for (task in Task.all(context)) next(context, task)?.let { task.needs(context, it) }.orEmpty().filter { it.installed(context) == null }.forEach { it.download(context) }
    }
    private fun look(context: Context) = Crashes.guard("one-model", Unit) {
        if (!open(context)) return@guard
        for (task in Task.all(context)) {
            val id = next(context, task)
            if (id != null && whole(context, task, id)) begin(context, task, id) else settle(context, task)
        }
        changes++
    }

    /** After a change, and once what was changed to is whole, the others go. */
    private fun settle(context: Context, task: Task) {
        if (!kept(context).getBoolean(CLEAR + task.key, false) || !whole(context, task, task.chosen(context))) return
        if (task.busy) { start(context); return }
        kept(context).edit { remove(CLEAR + task.key) }
        clear(context, task, task.files(context).flatMap { it.second })
    }

    /** What some task has, or is about to have. */
    private fun used(context: Context) = Task.all(context).flatMap { task ->
        task.keeps(context, task.chosen(context)) + next(context, task)?.let { task.needs(context, it) }.orEmpty()
    }.toSet()
    fun usedByOther(context:Context,owner:Task,file:ModelStore)=Task.all(context).any{task->
        task.key!=owner.key&&(file in task.keeps(context,task.chosen(context))||file in next(context,task)?.let{task.needs(context,it)}.orEmpty())
    }
    /** Explicitly cancel only an unready backup transfer that no other task uses. */
    fun stopBackupDownload(context:Context,file:ModelStore){
        if(file.installed(context)==null&&!usedByOther(context,Task.BackupDictation,file)){file.delete(context);changes++}
    }
    private fun clear(context: Context, task: Task, files: List<ModelStore>) {
        val used = used(context)
        files.filter { it !in used && it.there(context) && !(task.busy && it.installed(context) != null) }.forEach { task.delete(context, it) }
    }

    /** Models from before there was only one: their names, and what they take. None while the chosen one isn't there, as one of them may be wanted. */
    fun spare(context: Context, task: Task): Pair<List<String>, Long> {
        if (!whole(context, task, task.chosen(context))) return emptyList<String>() to 0
        val used = used(context)
        val left = task.files(context).mapNotNull { (name, files) ->
            files.filter { it !in used }.sumOf { it.installed(context)?.length() ?: 0 }.takeIf { it > 0 }?.let { name to it }
        }
        return left.map { it.first } to left.sumOf { it.second }
    }
    fun clearSpare(context: Context, task: Task) { kept(context).edit { putBoolean(CLEAR + task.key, true) }; settle(context, task); changes++ }
}
