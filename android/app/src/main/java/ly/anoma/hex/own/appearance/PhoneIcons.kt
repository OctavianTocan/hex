package ly.anoma.hex.own

import ly.anoma.hex.R

/** Original geometric, rounded-stroke glyphs drawn for H4X, not SF Symbols or third-party platform art.
 * Unmapped specialist controls retain their existing semantic icon. */
internal object PhoneIcons {
    private val drawn=mapOf(
        R.drawable.ic_mic to R.drawable.ic_phone_mic,
        R.drawable.ic_own_dictate to R.drawable.ic_phone_mic,
        R.drawable.ic_keyboard to R.drawable.ic_phone_keyboard,
        R.drawable.ic_shift to R.drawable.ic_phone_shift,
        R.drawable.ic_shift_on to R.drawable.ic_phone_shift_on,
        R.drawable.ic_caps_lock to R.drawable.ic_phone_caps,
        R.drawable.ic_delete to R.drawable.ic_phone_delete,
        R.drawable.ic_enter to R.drawable.ic_phone_enter,
        R.drawable.ic_back to R.drawable.ic_phone_left,
        R.drawable.ic_own_left to R.drawable.ic_phone_left,
        R.drawable.ic_own_right to R.drawable.ic_phone_right,
        R.drawable.ic_own_up to R.drawable.ic_phone_up,
        R.drawable.ic_own_down to R.drawable.ic_phone_down,
        R.drawable.ic_own_start to R.drawable.ic_phone_start,
        R.drawable.ic_own_end to R.drawable.ic_phone_end,
        R.drawable.ic_own_all to R.drawable.ic_phone_all,
        R.drawable.ic_own_select to R.drawable.ic_phone_select,
        R.drawable.ic_copy to R.drawable.ic_phone_copy,
        R.drawable.ic_paste to R.drawable.ic_phone_paste,
        R.drawable.ic_clipboard to R.drawable.ic_phone_paste,
        R.drawable.ic_undo to R.drawable.ic_phone_undo,
        R.drawable.ic_own_redo to R.drawable.ic_phone_redo,
        R.drawable.ic_cancel to R.drawable.ic_phone_cancel,
        R.drawable.ic_check to R.drawable.ic_phone_check,
        R.drawable.ic_action_done to R.drawable.ic_phone_check,
        R.drawable.ic_action_go to R.drawable.ic_phone_go,
        R.drawable.ic_action_next to R.drawable.ic_phone_go,
        R.drawable.ic_action_search to R.drawable.ic_phone_search,
        R.drawable.ic_action_send to R.drawable.ic_phone_send,
        R.drawable.ic_emoji to R.drawable.ic_phone_emoji,
        R.drawable.ic_own_globe to R.drawable.ic_phone_globe,
        R.drawable.ic_tools to R.drawable.ic_phone_grid,
        R.drawable.ic_own_show_tools to R.drawable.ic_phone_grid,
        R.drawable.ic_own_show_words to R.drawable.ic_phone_words,
        R.drawable.ic_own_edit to R.drawable.ic_phone_edit,
        R.drawable.ic_own_annotate to R.drawable.ic_phone_pen,
        R.drawable.ic_own_read to R.drawable.ic_phone_speaker,
        R.drawable.ic_settings to R.drawable.ic_phone_settings,
        R.drawable.ic_own_meeting to R.drawable.ic_phone_wave,
        R.drawable.ic_own_audio_attachment to R.drawable.ic_phone_attachment,
        R.drawable.ic_own_private to R.drawable.ic_phone_private,
        R.drawable.ic_own_hand to R.drawable.ic_phone_hand,
        R.drawable.ic_own_collapse to R.drawable.ic_phone_collapse,
        R.drawable.ic_own_theme to R.drawable.ic_phone_theme,
        R.drawable.ic_own_grammar to R.drawable.ic_phone_grammar,
        R.drawable.ic_own_rewrite to R.drawable.ic_phone_rewrite,
        R.drawable.ic_own_names to R.drawable.ic_phone_names
    )
    fun get(drawable:Int)=drawn[drawable]
}
