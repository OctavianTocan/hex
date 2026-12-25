package ly.anoma.hex.own

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.speech.WordReplacement
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** Reads the original Hex's settings for [Copy]. Turned on by the person, it opens that app, looks at Dictation, Word
 * replacements, Keyboard and Labs, turns itself off and comes back here. It looks at no other app, and on those pages it
 * only opens rows and scrolls: it never taps a switch, a button or a field. */
class CopyService : AccessibilityService() {
    private class Stop : Exception()
    /** One tappable row: its texts, and its state if it is a switch. */
    private class Row(val node: AccessibilityNodeInfo, val texts: List<String>)

    private val switches = linkedMapOf<String, Boolean>()
    private val values = linkedMapOf<String, String>()
    private val replacements = linkedMapOf<String, WordReplacement>()
    private val fields = mutableMapOf<Int, String>()
    private val details = mutableSetOf<String>()
    private lateinit var app: String
    @Volatile private var gone = false

    override fun onAccessibilityEvent(event: AccessibilityEvent) {}
    override fun onInterrupt() {}
    override fun onDestroy() { gone = true; super.onDestroy() }

    override fun onServiceConnected() {
        app = Copy.original(this) ?: return finish(null)
        Copy.phase = Copy.Phase.Reading
        thread(name = "copy") {
            val found = try { read() } catch (_: Stop) { null }
            Handler(Looper.getMainLooper()).post { finish(found) }
        }
    }

    private fun finish(found: Found?) {
        Copy.found = found
        if (found == null) Copy.phase = Copy.Phase.Failed
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        disableSelf()
    }

    private fun read(): Found {
        startActivity(packageManager.getLaunchIntentForPackage(app)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        for (page in listOf(R.string.settings_dictation, R.string.settings_keyboard, R.string.settings_labs)) {
            open(page)
            look(page)
            back(page)
        }
        open(R.string.settings_dictation)
        open(R.string.words_replacements)
        look(R.string.words_replacements)
        return Found(switches, values, fields[R.string.settings_dictation].orEmpty().split('\n').filter { it.isNotBlank() },
            replacements.values.toList(), fields[R.string.settings_labs].orEmpty())
    }

    /** Keeps what the open page shows, from its top to its end. */
    private fun look(page: Int) {
        do {
            val root = root()
            keep(root, page)
            // A row the lower edge cuts comes fully into view before the page moves on.
            val list = list(root) ?: return
            val cut = all(list).lastOrNull { tappable(it) && place(it).bottom >= place(list).bottom }
            if (cut?.performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id) == true) keep(root(), page)
        } while (scroll(root()))
        // A row the upper edge cut was read without its title, by its description: its whole self was read before.
        switches -= details
    }

    private fun keep(root: AccessibilityNodeInfo, page: Int) {
        val titles = Copy.titles(this)
        val sliders = Copy.sliders(this)
        for (row in rows(root)) {
            val title = row.texts.firstOrNull() ?: continue
            details += row.texts.drop(1)
            if (row.node.isCheckable) { if (row.node.isEnabled && ARROW !in title) switches[title] = row.node.isChecked }
            else if (title in titles && row.texts.size > 1) values[title] = row.texts.last()
        }
        all(root).forEach { node ->
            val name = node.contentDescription?.toString()
            if (name in sliders) node.rangeInfo?.let { values[name!!] = it.current.roundToInt().toString() }
            val text = node.text?.toString() ?: return@forEach
            if (node.isEditable) { if (!node.isShowingHintText) fields[page] = text }
            else if (page == R.string.words_replacements && ARROW in text)
                replacements[text] = WordReplacement(text.substringBefore(ARROW), text.substringAfter(ARROW))
        }
    }

    /** Taps the row named [title] once it is on the screen, and waits for the page of that name. */
    private fun open(title: Int) {
        val name = getString(title)
        while (true) {
            val root = root()
            val row = rows(root).firstOrNull { !it.node.isCheckable && it.texts.firstOrNull() == name }
            if (row != null) {
                row.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return wait { heading(it) == name }
            }
            if (!scroll(root)) throw Stop()
        }
    }

    private fun back(page: Int) {
        performGlobalAction(GLOBAL_ACTION_BACK)
        wait { heading(it).let { name -> name != null && name != getString(page) } }
    }

    private fun scroll(root: AccessibilityNodeInfo): Boolean {
        val list = list(root)?.takeIf { AccessibilityAction.ACTION_SCROLL_FORWARD in it.actionList } ?: return false
        return list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    private fun list(root: AccessibilityNodeInfo) = all(root).firstOrNull { it.isScrollable }

    private fun wait(until: (AccessibilityNodeInfo) -> Boolean) {
        repeat(50) { if (until(root())) return }
        throw Stop()
    }

    /** The original's window once it has stopped moving. Any other app in front is waited out, never looked at. */
    private fun root(): AccessibilityNodeInfo {
        var last: String? = null
        repeat(100) {
            if (gone) throw Stop()
            Thread.sleep(120)
            val root = rootInActiveWindow?.takeIf { it.packageName == app } ?: return@repeat
            val now = all(root).joinToString("\n") { "${it.text} ${it.isChecked} ${place(it)}" }
            if (now == last && root.childCount > 0) return root
            last = now
        }
        throw Stop()
    }

    private fun place(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    private fun tappable(node: AccessibilityNodeInfo) = node.isClickable || node.isCheckable

    private fun heading(root: AccessibilityNodeInfo) = all(root).firstOrNull { it.isHeading }?.text?.toString()

    private fun rows(root: AccessibilityNodeInfo) = all(root).filter(::tappable)
        .map { row -> Row(row, all(row).mapNotNull { it.text?.toString() }.toList()) }.toList()

    private fun all(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(all(it)) }
    }

    private companion object { const val ARROW = " → " }
}
