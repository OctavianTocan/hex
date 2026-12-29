package ly.anoma.hex.keyboard

import android.media.AudioManager
import android.view.ContextThemeWrapper
import android.view.View
import android.view.View.GONE
import android.view.View.VISIBLE
import android.view.ViewGroup
import android.widget.LinearLayout.LayoutParams
import androidx.core.view.children
import androidx.emoji2.emojipicker.EmojiPickerView
import ly.anoma.hex.R

private const val SEARCH_RESULTS = 60

/** One picker per plane. Searches temporarily restore the letter rows inside the panel. */
internal class PlaneEmojiPanel(private val plane: KeyPlaneView) {
    private val context get() = plane.context
    private val ime get() = plane.ime
    // The emoji panel: AndroidX's picker where the strip and the letter rows are, then ABC, space and delete.
    private var picker: EmojiPickerView? = null
    // Labs › Keyboard › Emoji favourites: the pinned and most used emoji, in one row above the picker's grid.
    private var favourites: EmojiFavouritesRow? = null
    var emojiOpen = false
        private set
    // Labs › Keyboard › Emoji search: the bar atop the panel that opens it, and the search itself (results and field
    // above the keys, which type into it) while it is open.
    private var searchBar: EmojiSearchBar? = null
    private var search: EmojiSearchView? = null
    private var searchGrow = 0
    private var searchStrip = 0
    /** The emoji panel opens in place of the letter rows and the strip above them ([extra]), and grows as
     * Gboard's does (124 dp above the keys), as long as the keyboard stays within 60% of the screen (two
     * thirds turned). One picker for the keys' life, hidden while closed: a new one per opening was never
     * collected (its emoji are drawn into bitmaps, about 5 MB a panel). Each opening hands it the recents
     * again, which redraws its Recently used row, and starts it at the top, as a new picker did. */
    fun openEmoji(extra: Int) {
        if (plane.searching) { endSearch(); return }
        plane.cancelGestures()
        val keyboard = plane.height + extra // the keys' and the strip's height as they are
        // Turned, the screen is short: the panel may take up to two thirds of it, with smaller cells.
        val share = if (plane.metrics.landscape) 0.67f else 0.6f
        val grow = minOf(plane.metrics.px(KeyboardMetrics.EMOJI_GROW), (plane.resources.displayMetrics.heightPixels * share).toInt() - keyboard).coerceAtLeast(0)
        // With the number row on, the panel takes its place too, so the keyboard keeps its height.
        val height = plane.metrics.upperHeight(plane.current) + plane.metrics.reach + extra + grow
        searchGrow = grow; searchStrip = extra
        // Labs › Keyboard › Emoji search: its bar takes the top of the panel, the grid the rest.
        val bar = if (ime.feedback.emojiSearch) plane.metrics.px(EmojiSearchBar.HEIGHT) else 0
        val bars = searchBar ?: if (bar > 0) EmojiSearchBar(context, plane.caps.paints.ink, plane.quiet, plane.caps.key, { felt(); plane.host.closeEmoji() }) { felt(); beginSearch() }.also { searchBar = it; plane.addView(it, 0, LayoutParams(LayoutParams.MATCH_PARENT, bar)) } else null
        bars?.visibility = if (bar > 0) VISIBLE else GONE
        // Labs › Keyboard › Emoji favourites: one row of emoji above the grid, the panel's height unchanged; nothing to
        // offer yet, and the grid keeps the whole panel.
        val favs = favouritesRow(plane.metrics.px(EmojiFavourites.HEIGHT))
        val gridHeight = height - bar - if (favs?.shown == true) plane.metrics.px(EmojiFavourites.HEIGHT) else 0
        val p = picker?.also { it.setRecentEmojiProvider(recents); it.post { it.toTop() } } ?: EmojiPickerView(ContextThemeWrapper(context, R.style.HexEmoji)).also { p ->
            p.setRecentEmojiProvider(recents)
            p.setOnEmojiPickedListener { item ->
                // Gboard's tap as an emoji is chosen; the picker's own view plays the click.
                tap(context, ime.feedback.haptics, Tap.Press, ime.feedback.vibrationPercent, plane)
                KeyClick.play(context, AudioManager.FX_KEYPRESS_STANDARD, ime.feedback.clickPercent)
                ime.engine.type(item.emoji)
            }
            picker = p; plane.addView(p, headerCount(), LayoutParams(LayoutParams.MATCH_PARENT, gridHeight))
        }
        if (pickerSized != gridHeight) {
            // Square cells about Gboard's size: nine across in portrait, more when turned. The picker sizes its rows
            // from what its grid has left after two category titles.
            val cell = if (plane.metrics.landscape) KeyboardMetrics.EMOJI_CELL_LANDSCAPE else KeyboardMetrics.EMOJI_CELL
            val columns = maxOf(9, (plane.resources.displayMetrics.widthPixels / (cell * plane.metrics.density)).toInt())
            p.emojiGridColumns = columns
            p.emojiGridRows = ((gridHeight - (KeyboardMetrics.EMOJI_HEADER + 2 * KeyboardMetrics.EMOJI_TITLE) * plane.metrics.density) /
                (plane.resources.displayMetrics.widthPixels.toFloat() / columns)).coerceAtLeast(1f)
            p.layoutParams.height = gridHeight; p.requestLayout(); pickerSized = gridHeight
        }
        plane.rows.visibility = GONE; plane.bottomRow.visibility = GONE
        p.visibility = VISIBLE; plane.emojiBottom.visibility = VISIBLE
        emojiOpen = true
    }
    /** Whether the point is on the emoji page's row of categories. */
    fun onEmojiTab(x: Float, y: Float): Boolean {
        val p = picker?.takeIf { emojiOpen && !plane.searching && it.visibility == VISIBLE } ?: return false
        return x >= p.left && x < p.right && y >= p.top && y < p.top + KeyboardMetrics.EMOJI_HEADER * plane.metrics.density
    }
    /** A button of the emoji page is felt and heard as those of the top bar are. */
    private fun felt() {
        tap(context, ime.feedback.haptics, Tap.Press, ime.feedback.vibrationPercent, plane)
        KeyClick.play(context, AudioManager.FX_KEYPRESS_STANDARD, ime.feedback.clickPercent, ly.anoma.hex.own.Pressed.Button)
    }
    fun closeEmoji() {
        if (!emojiOpen) return
        if (plane.searching) endSearch()
        plane.cancelGestures()
        picker?.visibility = GONE; plane.emojiBottom.visibility = GONE; searchBar?.visibility = GONE
        favourites?.visibility = GONE
        plane.rows.visibility = VISIBLE; plane.bottomRow.visibility = if (plane.honey == null) VISIBLE else GONE
        emojiOpen = false
    }
    private val recents by lazy { RecentEmoji(context) { ime.engine.learnsTyping && !ime.engine.secure } }

    /** Where the grid goes: after the search bar and the favourites row, the ones that are there. They are always the
     * panel's first views, so counting them gives the index. */
    private fun headerCount() = listOfNotNull(searchBar, favourites).count { it.parent === plane }

    /** Labs › Keyboard › Emoji favourites' row at [height] (0: the lab is off, or there is nothing to offer yet): the
     * emoji you pinned, then the ones you use most, in the panel's first view after its search bar. A tap types one, a
     * hold pins or unpins it. */
    private fun favouritesRow(height: Int): EmojiFavouritesRow? {
        if (ime.feedback.emojiFavourites) {
            val row = favourites ?: EmojiFavouritesRow(context, plane.quiet).also { row ->
                row.onPick = { emoji ->
                    tap(context, ime.feedback.haptics, Tap.Press, ime.feedback.vibrationPercent, plane)
                    KeyClick.play(context, AudioManager.FX_KEYPRESS_STANDARD, ime.feedback.clickPercent)
                    ime.engine.type(emoji)
                    recents.recordSelection(emoji)
                    row.show(EmojiFavourites.chips(ime.feedback.pinnedEmoji, recents.recent()))
                }
                row.onToggle = { emoji ->
                    tap(context, ime.feedback.haptics, Tap.Press, ime.feedback.vibrationPercent, plane)
                    KeyClick.play(context, AudioManager.FX_KEYPRESS_STANDARD, ime.feedback.clickPercent)
                    ime.feedback.pinnedEmoji = EmojiFavourites.toggle(ime.feedback.pinnedEmoji, emoji)
                    row.show(EmojiFavourites.chips(ime.feedback.pinnedEmoji, recents.recent()))
                }
                favourites = row
                plane.addView(row, if (searchBar != null) 1 else 0, LayoutParams(LayoutParams.MATCH_PARENT, height))
            }
            row.show(EmojiFavourites.chips(ime.feedback.pinnedEmoji, recents.recent()))
            row.layoutParams.height = height
            row.requestLayout()
            return row
        }
        // The lab off: no pins are read and the row is gone, so the panel is the picker's alone.
        favourites?.visibility = GONE
        return null
    }

    /** Labs › Keyboard › Emoji search opens from the panel's bar: the keys come back under its field and type into it,
     * the results take the panel's extra height above it, so the keyboard keeps its height. */
    private fun beginSearch() {
        if (!emojiOpen || plane.searching) return
        plane.cancelGestures()
        val view = search ?: EmojiSearchView(context, plane.caps.paints.ink, plane.quiet, plane.caps.key, pick = { emoji ->
            tap(context, ime.feedback.haptics, Tap.Press, ime.feedback.vibrationPercent, plane)
            KeyClick.play(context, AudioManager.FX_KEYPRESS_STANDARD, ime.feedback.clickPercent)
            ime.engine.typeIntoField(emoji)
            recents.recordSelection(emoji)
        }, close = { felt(); endSearch() }).also { search = it; plane.addView(it, 0, LayoutParams(LayoutParams.MATCH_PARENT, 0)) }
        view.size(maxOf(searchGrow, plane.metrics.px(KeyboardMetrics.EMOJI_CELL)), searchStrip)
        ime.engine.searchEmoji(EmojiQuery(changed = { refreshSearch() }, done = ::endSearch))
        plane.refreshSearchKeys()
        ime.emojiSearchOpen(true)
        picker?.visibility = GONE; plane.emojiBottom.visibility = GONE; searchBar?.visibility = GONE; favourites?.visibility = GONE
        view.visibility = VISIBLE; plane.rows.visibility = VISIBLE; plane.bottomRow.visibility = if (plane.current?.pad == null && plane.honey == null) VISIBLE else GONE
        refreshSearch()
        ime.emojiSearchIndex.load { plane.post { refreshSearch() } }
    }

    /** The search's ✕, Return or the emoji key: back to the panel, the keys typing into the app's field again. */
    private fun endSearch() {
        if (!plane.searching) return
        plane.cancelGestures()
        ime.engine.searchEmoji(null)
        plane.refreshSearchKeys()
        ime.emojiSearchOpen(false)
        search?.visibility = GONE; plane.rows.visibility = GONE; plane.bottomRow.visibility = GONE
        // The panel's Recently used row again, with what the search picked.
        picker?.setRecentEmojiProvider(recents)
        picker?.visibility = VISIBLE; plane.emojiBottom.visibility = VISIBLE; searchBar?.visibility = VISIBLE
        favourites?.visibility = if (favourites?.shown == true) VISIBLE else GONE
    }

    /** The results for the query as typed: your recent emoji first while it is empty, else the index's best matches,
     * your recent ones lifted among equals. */
    private fun refreshSearch() {
        val view = search ?: return
        val text = ime.engine.emojiQuery?.text ?: return
        val index = ime.emojiSearchIndex.index
        val recent = recents.recent()
        val emoji = when {
            index == null -> emptyList()
            text.isBlank() -> emojiStarters(recent, index, SEARCH_RESULTS)
            else -> index.search(text, SEARCH_RESULTS, searchBoost(recent))
        }
        view.show(text, emoji) { index?.name(it) }
    }
    private var pickerSized = 0
    /** The picker back at Recently used: its tab for them (the icon's clickable item), tapped. */
    private fun EmojiPickerView.toTop() {
        val name = context.getString(R.string.emoji_category_recent)
        fun tab(v: View): View? = if (v.contentDescription == name) v else (v as? ViewGroup)?.children?.firstNotNullOfOrNull(::tab)
        var item = tab(this)
        while (item != null && !item.isClickable) item = item.parent as? View
        item?.performClick()
    }

}
