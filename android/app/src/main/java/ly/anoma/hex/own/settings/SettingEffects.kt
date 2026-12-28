package ly.anoma.hex.own

import ly.anoma.hex.R

internal fun effect(title: Int): Int = when (title) {
    R.string.own_motion_speed -> R.string.effect_speed
    R.string.own_motion_strength -> R.string.effect_popup
    R.string.effect_pressed -> R.string.effect_press
    R.string.own_motion_size -> R.string.effect_size
    R.string.own_motion_stay -> R.string.effect_stay
    R.string.own_release -> R.string.effect_release
    R.string.own_trail_width -> R.string.effect_trail_width
    R.string.own_trail_length -> R.string.effect_trail_length
    R.string.own_trail_fade -> R.string.effect_trail_fade
    R.string.own_scene_gain -> R.string.effect_scene_gain
    R.string.own_scene_scale -> R.string.effect_scene_scale
    R.string.own_scene_decay -> R.string.effect_scene_decay
    R.string.own_word_fade_length -> R.string.effect_fade
    R.string.own_word_distance -> R.string.effect_travel
    R.string.own_word_stagger -> R.string.effect_stagger
    R.string.own_word_zoom_amount -> R.string.effect_zoom
    R.string.own_word_exit_duration -> R.string.effect_exit
    R.string.own_word_glide_time -> R.string.effect_glide
    R.string.own_word_pause -> R.string.effect_pause
    R.string.own_live_size -> R.string.effect_live_size
    R.string.own_live_fade -> R.string.effect_live_fade
    R.string.own_live_tint -> R.string.effect_live_tint
    R.string.own_live_step -> R.string.effect_live_step
    R.string.own_live_stay -> R.string.effect_live_stay
    R.string.own_cursor_opacity -> R.string.effect_opacity
    R.string.own_phrase_pause -> R.string.effect_phrase_pause
    R.string.own_letter_size -> R.string.effect_letters
    R.string.own_background_fade -> R.string.effect_picture
    R.string.own_gradient_amount -> R.string.effect_gradient
    R.string.own_corners, R.string.own_shape_curve -> R.string.effect_corners
    R.string.own_shape_cut -> R.string.effect_cut
    R.string.own_shape_pixel_step -> R.string.effect_pixel
    R.string.own_shape_slant -> R.string.effect_slant
    R.string.own_shape_leaf_tip, R.string.own_shape_shield_tip -> R.string.effect_tip
    R.string.own_shape_hex_side -> R.string.effect_hex
    R.string.own_shade_size -> R.string.effect_shadow
    R.string.own_edge_size, R.string.own_line_size -> R.string.effect_edge
    R.string.own_paint_vivid -> R.string.effect_vivid
    R.string.own_paint_tint, R.string.own_key_tint -> R.string.effect_tint
    R.string.own_pitch -> R.string.effect_pitch
    R.string.own_variation -> R.string.effect_variation
    R.string.grammar_pace -> R.string.effect_grammar
    R.string.own_edit_height -> R.string.effect_edit
    R.string.own_incoming -> R.string.effect_incoming
    R.string.own_word_direction -> R.string.effect_direction
    R.string.own_word_curve -> R.string.effect_curve
    R.string.own_word_exit -> R.string.effect_departure
    R.string.own_live_style -> R.string.effect_live_style
    R.string.own_edit_position -> R.string.effect_position
    R.string.own_phrase_length -> R.string.effect_length
    R.string.own_phrase_confidence -> R.string.effect_confidence
    R.string.own_mix_letter, R.string.own_mix_space, R.string.own_mix_delete, R.string.own_mix_enter,
    R.string.own_mix_word, R.string.own_mix_button, R.string.cue_start, R.string.cue_stop,
    R.string.cue_done, R.string.cue_cancel, R.string.cue_error -> R.string.effect_level
    R.string.key_strength -> R.string.effect_finish
    else -> 0
}

internal fun incomingEffect(style: WordMove) = when (style) {
    WordMove.Letters -> R.string.incoming_letters
    WordMove.Cascade -> R.string.incoming_cascade
    WordMove.Fade -> R.string.incoming_fade
    WordMove.Rise -> R.string.incoming_rise
    WordMove.Drop -> R.string.incoming_drop
    WordMove.Slide -> R.string.incoming_slide
    WordMove.Zoom -> R.string.incoming_zoom
    WordMove.Flip -> R.string.incoming_flip
    WordMove.Focus -> R.string.incoming_focus
    WordMove.Still -> R.string.incoming_still
    WordMove.Spring -> R.string.incoming_spring
    WordMove.Fan -> R.string.incoming_fan
    WordMove.Stretch -> R.string.incoming_stretch
    WordMove.Arc -> R.string.incoming_arc
}
