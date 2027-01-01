package ly.anoma.hex.keyboard

import android.os.Build
import android.view.inputmethod.InputConnection

/** Android has one cursor subscription per editor. A preview and grammar marks can coexist. */
internal class CursorUpdates {
    private val listeners = mutableSetOf<Any>()
    private var input: InputConnection? = null

    fun watch(owner: Any, connection: InputConnection): Boolean {
        if (input !== connection) {
            input = connection
            listeners.clear()
        }
        val mode = InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR
        val geometry = InputConnection.CURSOR_UPDATE_FILTER_INSERTION_MARKER or
            InputConnection.CURSOR_UPDATE_FILTER_EDITOR_BOUNDS or InputConnection.CURSOR_UPDATE_FILTER_CHARACTER_BOUNDS
        val filters = if (Build.VERSION.SDK_INT >= 34) geometry or
            InputConnection.CURSOR_UPDATE_FILTER_TEXT_APPEARANCE or InputConnection.CURSOR_UPDATE_FILTER_VISIBLE_LINE_BOUNDS
            else geometry
        fun request(filter: Int) = Build.VERSION.SDK_INT >= 33 && runCatching { connection.requestCursorUpdates(mode, filter) }.getOrDefault(false)
        val accepted = request(filters) || (filters != geometry && request(geometry)) ||
            runCatching { connection.requestCursorUpdates(mode) }.getOrDefault(false)
        if (accepted) listeners.add(owner)
        return accepted
    }

    fun stop(owner: Any) {
        if (listeners.remove(owner) && listeners.isEmpty()) {
            val old = input
            input = null
            runCatching { old?.requestCursorUpdates(0) }
        }
    }
}
