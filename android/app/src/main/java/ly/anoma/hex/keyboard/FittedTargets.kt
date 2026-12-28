package ly.anoma.hex.keyboard

import android.media.AudioManager
import android.view.View
import android.view.ViewGroup
import ly.anoma.hex.own.FitEvidence
import ly.anoma.hex.own.ThumbReach

internal enum class Aim { Saved, Trial, Live }

internal class FitBoard(
    val host: ViewGroup,
    val rows: ViewGroup,
    val bottom: ViewGroup,
    val letters: Map<Char, KeyCap>,
    val spaceKey: KeyCap,
    val side: Float,
    val reach: Int,
    val letterPitch: Int,
    val digitPitch: Int,
    val rowHeight: Int,
    val bottomExtra: Int,
)

internal class FittedTargets(
    private val board: FitBoard,
    private val current: () -> KeyboardPage?,
    private val learned: () -> ThumbReach?,
    private val evidence: () -> FitEvidence?,
    private val available: () -> Boolean,
    private val canRefine: () -> Boolean,
    private val isAction: (KeyCap) -> Boolean,
) {

    /** Resolve the user's aim against the actual laid-out controls, including
     * variable-width actions. Only DOWN is adjusted. Pointer movement, hold
     * slop, swipe samples and the word decoder see the original coordinates. */
    private fun fittedKey(x: Float,y: Float,aim: Aim): KeyCap? {
        val map = learned() ?: return null
        val page = current() ?: return null
        val pitch = (board.host.width - 2*board.side)/10f
        val rowPitch = if (page.digits != null) board.letterPitch.toFloat()
            else (board.rows.height-board.reach-(if (page.pad == null) 0 else board.rowHeight+board.bottomExtra))/3f
        if (pitch <= 0 || rowPitch <= 0) return null
        val origin = board.rows.top+board.reach+(if (page.digits == null) 0 else board.digitPitch)
        val u = (x-board.side)/pitch
        val v = (y-origin)/rowPitch
        val stats = evidence()?.takeIf { aim != Aim.Saved && canRefine() && v >= 0f && v < 3f }
        val region = stats?.region(u,v) ?: 0
        val dx = stats?.delta(region,"X",aim == Aim.Trial) ?: 0f
        val dy = stats?.delta(region,"Y",aim == Aim.Trial) ?: 0f
        val savedX = board.side + map.x(u,v)*pitch
        val savedY = origin + map.y(u,v)*rowPitch
        fun find(group: ViewGroup, localX: Float, localY: Float): KeyCap? {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child.visibility != View.VISIBLE || localX < child.left || localX >= child.right ||
                    localY < child.top || localY >= child.bottom) continue
                if (child is KeyCap) return child
                if (child is ViewGroup) return find(child,localX-child.left,localY-child.top)
            }
            return null
        }
        fun target(x: Float, y: Float): KeyCap? {
            val parent = if (board.bottom.visibility == View.VISIBLE && y >= board.bottom.top) board.bottom else board.rows
            return find(parent,x.coerceIn(0f,board.host.width-1f)-parent.left,y.coerceIn(0f,board.host.height-1f)-parent.top)
        }
        val saved = target(savedX,savedY)
        // Evidence from words may only change a letter into another letter.
        // Keep the trained boundary with Space and the number row intact.
        if (dx == 0f && dy == 0f || saved == null || saved !in board.letters.values) return saved
        return target(savedX-dx*pitch,savedY-dy*rowPitch)?.takeIf { it in board.letters.values } ?: saved
    }

    /** Android keeps the physical owner for holds, swipes and multi-touch.
     * Only a plain tap can borrow a neighboring printable key. Never enlarge
     * an action such as Delete, Enter, a mode change or a voice shortcut. */
    fun borrowedKey(key: KeyCap, x: Float, y: Float, aim: Aim = Aim.Live): KeyCap? {
        if (!available()) return null
        fun printable(cap: KeyCap) = cap.textEntry && cap.label != null && !isAction(cap) &&
            cap.sound != AudioManager.FX_KEYPRESS_DELETE && cap.sound != AudioManager.FX_KEYPRESS_RETURN
        if (!printable(key)) return null
        if (kotlin.math.abs(x-key.width/2f) < key.width*.27f &&
            kotlin.math.abs(y-key.height/2f) < key.height*.27f) return null
        val row = key.parent as? KeyRowLayout ?: return null
        var px = key.left+x
        var py = key.top+y
        var parent: android.view.ViewParent? = row
        while (parent !== board.host) {
            val view = parent as? View ?: return null
            px += view.left-view.scrollX
            py += view.top-view.scrollY
            parent = view.parent
        }
        // Never borrow through the symbol pad's scrollable operator column.
        if (current()?.pad == Pad.Symbols && px < board.side+(board.host.width - 2*board.side)*.18f) return null
        // Refinement is justified only by letter evidence. Even the edge of
        // a digit or Space keeps its saved practice mapping on every page.
        val saved = fittedKey(px,py,Aim.Saved)
        val candidate = if (aim == Aim.Saved || evidence() == null || !board.letters.containsValue(key) ||
            saved == null || !board.letters.containsValue(saved)) saved
        else fittedKey(px,py,aim)?.takeIf { board.letters.containsValue(it) } ?: saved
        return candidate?.takeIf { it !== key && (printable(it) || it === board.spaceKey) }
    }
}
