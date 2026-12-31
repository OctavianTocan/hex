package ly.anoma.hex.verify

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.view.inputmethod.SurroundingText
import android.view.inputmethod.TextAttribute

/** An app's text field as Android's own BaseInputConnection edits one: composing text, batches, and cursor reports that wait in
 * [late] until the keyboard hears them. */
class Field(var text: String, var from: Int = text.length, var to: Int = from) : InputConnection {
    class Report(val oldFrom: Int, val oldTo: Int, val from: Int, val to: Int, val composeFrom: Int, val composeTo: Int)
    var composeFrom = -1; private set
    var composeTo = -1; private set
    val late = ArrayDeque<Report>()
    private var depth = 0
    private var told = listOf(from, to, -1, -1)
    /** How many edits of the text the keyboard asked for. */
    var writes = 0
    var extractAvailable = true
    var surroundOffsetKnown = true
    var snapshotsRead = 0
    /** What the app lets in of a text put from here to there, as its own filters decide. */
    var filter: (String, Int, Int) -> String = { new, _, _ -> new }
    val left get() = text.substring(0, minOf(from, to))
    val right get() = text.substring(maxOf(from, to))
    val marked get() = text.substring(minOf(from, to), maxOf(from, to))

    private inline fun edit(change: () -> Unit): Boolean {
        depth++
        change()
        if (--depth == 0) tell()
        return true
    }
    private fun tell() {
        val now = listOf(from, to, composeFrom, composeTo)
        if (now == told) return
        late += Report(told[0], told[1], from, to, composeFrom, composeTo)
        told = now
    }
    private fun put(a: Int, b: Int, wanted: CharSequence, cursor: Int, composing: Boolean) {
        writes++
        val new = filter(wanted.toString(), a, b)
        val caret = if (cursor > 0) a + new.length + cursor - 1 else a + cursor
        text = text.substring(0, a) + new + text.substring(b)
        from = caret.coerceIn(0, text.length); to = from
        if (composing && new.isNotEmpty()) { composeFrom = a; composeTo = a + new.length } else { composeFrom = -1; composeTo = -1 }
    }
    private fun place(new: CharSequence, cursor: Int, composing: Boolean) =
        if (composeFrom >= 0) put(composeFrom, composeTo, new, cursor, composing) else put(minOf(from, to), maxOf(from, to), new, cursor, composing)

    override fun commitText(new: CharSequence, cursor: Int) = edit { place(new, cursor, false) }
    override fun setComposingText(new: CharSequence, cursor: Int) = edit { place(new, cursor, true) }
    override fun setComposingRegion(start: Int, end: Int) = edit {
        val a = minOf(start, end).coerceIn(0, text.length); val b = maxOf(start, end).coerceIn(0, text.length)
        if (a < b) { composeFrom = a; composeTo = b } else { composeFrom = -1; composeTo = -1 }
    }
    override fun finishComposingText() = edit { composeFrom = -1; composeTo = -1 }
    override fun replaceText(start: Int, end: Int, new: CharSequence, cursor: Int, attribute: TextAttribute?) = edit {
        put(start.coerceIn(0, text.length), end.coerceIn(0, text.length), new, cursor, false)
    }
    override fun deleteSurroundingText(before: Int, after: Int) = edit {
        writes++
        var a = minOf(from, to); var b = maxOf(from, to)
        if (composeFrom >= 0) { a = minOf(a, composeFrom); b = maxOf(b, composeTo) }
        val start = maxOf(0, a - before); val end = minOf(text.length, b + after)
        text = text.substring(0, start) + text.substring(a, b) + text.substring(end)
        val moved = a - start
        from -= moved; to -= moved
        if (composeFrom >= 0) { composeFrom -= moved; composeTo -= moved }
    }
    override fun deleteSurroundingTextInCodePoints(before: Int, after: Int): Boolean {
        val a = minOf(from, to); val b = maxOf(from, to)
        val back = a - text.offsetByCodePoints(a, -minOf(before, text.codePointCount(0, a)))
        val on = text.offsetByCodePoints(b, minOf(after, text.codePointCount(b, text.length))) - b
        return deleteSurroundingText(back, on)
    }
    override fun setSelection(start: Int, end: Int): Boolean {
        if (start !in 0..text.length || end !in 0..text.length) return true
        return edit { from = start; to = end }
    }
    override fun beginBatchEdit(): Boolean { depth++; return true }
    override fun endBatchEdit(): Boolean { if (depth > 0 && --depth == 0) tell(); return depth > 0 }

    override fun getTextBeforeCursor(count: Int, flags: Int): CharSequence = left.takeLast(count)
    override fun getTextAfterCursor(count: Int, flags: Int): CharSequence = right.take(count)
    override fun getSelectedText(flags: Int): CharSequence? = marked.ifEmpty { null }
    override fun getSurroundingText(before: Int, after: Int, flags: Int): SurroundingText {
        snapshotsRead++
        val a = minOf(from, to); val b = maxOf(from, to)
        val start = maxOf(0, a - before)
        return SurroundingText(text.substring(start, minOf(text.length, b + after)), a - start, b - start, if (surroundOffsetKnown) start else -1)
    }
    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? {
        snapshotsRead++
        return if (!extractAvailable) null else ExtractedText().also {
            it.text = text; it.startOffset = 0; it.partialStartOffset = -1; it.partialEndOffset = -1; it.selectionStart = from; it.selectionEnd = to
        }
    }
    override fun getCursorCapsMode(modes: Int) = android.text.TextUtils.getCapsMode(text, minOf(from, to), modes)

    /** Something else than the keyboard: a finger in the text, or the app itself. */
    fun touch(start: Int, end: Int = start) = setSelection(start, end)
    fun rewrite(new: String, caret: Int = new.length) = edit { text = new; from = caret; to = caret; composeFrom = -1; composeTo = -1 }

    override fun commitCompletion(text: CompletionInfo?) = false
    override fun commitCorrection(correctionInfo: CorrectionInfo?) = true
    override fun performEditorAction(editorAction: Int) = true
    override fun performContextMenuAction(id: Int) = false
    override fun sendKeyEvent(event: KeyEvent?) = false
    override fun clearMetaKeyStates(states: Int) = true
    override fun reportFullscreenMode(enabled: Boolean) = true
    override fun performPrivateCommand(action: String?, data: Bundle?) = false
    override fun requestCursorUpdates(cursorUpdateMode: Int) = false
    override fun getHandler(): Handler? = null
    override fun closeConnection() {}
    override fun commitContent(inputContentInfo: InputContentInfo, flags: Int, opts: Bundle?) = false
}

/** The keyboard's service, with [field] in front. */
class Ime(var field: Field?) : InputMethodService() {
    override fun getCurrentInputConnection(): InputConnection? = field
    override fun sendDefaultEditorAction(fromEnterKey: Boolean) = false
    override fun sendDownUpKeyEvents(code: Int) { if (code == KeyEvent.KEYCODE_DEL) field?.deleteSurroundingTextInCodePoints(1, 0) }
}

/** The main thread's queue: what was put off runs once [now] has reached it, in order. */
class Later : Handler() {
    private class Job(val at: Long, val order: Int, val run: Runnable)
    var now = 100_000L
    private var count = 0
    private val jobs = ArrayList<Job>()
    override fun post(run: Runnable) = postDelayed(run, 0)
    override fun postDelayed(run: Runnable, delay: Long) = jobs.add(Job(now + delay, count++, run))
    override fun removeCallbacks(run: Runnable) { jobs.removeAll { it.run === run } }
    /** Runs what is due by [until]. Returns false once a job keeps coming back without end. */
    fun pass(until: Long) {
        var left = 10_000
        while (true) {
            val next = jobs.filter { it.at <= until }.minWithOrNull(compareBy({ it.at }, { it.order })) ?: break
            jobs.remove(next)
            now = maxOf(now, next.at)
            next.run.run()
            check(left-- > 0) { "Something runs again and again without waiting" }
        }
        now = until
    }
}

/** One preference file. As on Android a save that fails still counts until the app is started again. [save] writes it to the disk. */
class Memory(held: Map<String, Any?> = emptyMap(), private val save: (Map<String, Any?>) -> Boolean = { true }) : SharedPreferences {
    val held = LinkedHashMap(held)
    override fun getAll(): MutableMap<String, *> = HashMap(held)
    override fun getString(key: String?, other: String?) = held[key] as? String ?: other
    @Suppress("UNCHECKED_CAST") override fun getStringSet(key: String?, other: MutableSet<String>?) = (held[key] as? Set<String>)?.toMutableSet() ?: other
    override fun getInt(key: String?, other: Int) = held[key] as? Int ?: other
    override fun getLong(key: String?, other: Long) = held[key] as? Long ?: other
    override fun getFloat(key: String?, other: Float) = held[key] as? Float ?: other
    override fun getBoolean(key: String?, other: Boolean) = held[key] as? Boolean ?: other
    override fun contains(key: String?) = key in held
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val new = LinkedHashMap<String, Any?>()
        private var all = false
        private fun put(key: String?, value: Any?) = apply { new[key!!] = value }
        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values?.toSet())
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)
        override fun remove(key: String?) = put(key, null)
        override fun clear() = apply { all = true }
        override fun commit(): Boolean {
            if (all) held.clear()
            for ((key, value) in new) if (value == null) held.remove(key) else held[key] = value
            return save(HashMap(held))
        }
        override fun apply() { commit() }
    }
}

/** A phone with the app's preference files on its [disk]. */
class Phone(private val folder: java.io.File) : ContextWrapper(null) {
    class Died : Error()
    var disk = emptyMap<String, Map<String, Any?>>()
    private val live = HashMap<String, Memory>()
    /** What happens to each save from now on, by its number: '+' works, '-' fails, 'x' the app dies before it. Later ones work. */
    var fate = ""
    var saves = 0
    override fun getApplicationContext(): Context = this
    override fun getPackageName() = "ly.anoma.hex"
    override fun getColor(id: Int) = 0x808080
    override fun getString(id: Int) = "text $id"
    override fun getResources() = object : android.content.res.Resources(null, null, null) {
        override fun getResourceEntryName(id: Int): String = names.getValue(id)
    }
    private val names by lazy { ly.anoma.hex.R.string::class.java.fields.associate { it.getInt(null) to it.name } }
    override fun getAssets() = android.content.res.AssetManager(folder)
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = live.getOrPut(name) {
        Memory(disk[name].orEmpty()) { all ->
            when (fate.getOrElse(saves++) { '+' }) {
                'x' -> throw Died()
                '-' -> false
                else -> { disk = disk + (name to all); true }
            }
        }
    }
    /** The app is started again: only what reached the disk is left. */
    fun restart() { for ((name, file) in live) { file.held.clear(); file.held.putAll(disk[name].orEmpty()) }; fate = ""; saves = 0 }
    /** What the app sees now, without the files that hold nothing. */
    fun seen() = (disk.keys + live.keys).associateWith { getSharedPreferences(it, 0).all.toMap() }.filterValues { it.isNotEmpty() }
}
