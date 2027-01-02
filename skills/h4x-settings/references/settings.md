# Every h4x setting a file can change

Made by `scripts/own/settings-reference.py` from `SettingsSchema.kt`. Don’t edit it by hand.

“Usual” is what a fresh install has. It says nothing about what somebody has now.

## Import rules

`format = 1` is required. Only explicitly named settings change; one unknown path or invalid value rejects the entire file. A press preset supplies its eight values, except the independent `press.popups` switch; explicit settings override the preset irrespective of file order.

Theme and dictation model ids depend on the exact build. The in-app shared guide lists available choices; a supported model is not necessarily installed or downloaded. Changing the selector never grants Android permissions or installs a model by itself.

## Only by hand

- Private typing, clipboard history, local analytics and usage stats (including word history): they decide what is kept.
- Dictation’s words in the field, live words at the cursor and names from screenshots: they read what is on your screen.
- Android’s spell checker and h4x as Android’s spell checker, speech service or voice keyboard: they connect h4x to other apps or to Android.
- Word replacements: they come in a words file (.hexwords), opened in Vocabulary and replacements.
- Vocabulary packs: they are picked in Vocabulary and replacements.
- Annotation screen video at start: it chooses whether a new explicitly started screen annotation includes a continuous local movie; the person changes it in Recorders.
- Annotation microphone at start: it chooses whether a new explicitly started screen annotation includes voice; the person changes it in Recorders.
- Temporary annotation upload access and automatic sharing: the device enrolls with a private credential and the person chooses whether completed screen annotations are uploaded as fixed 24-hour public links, in Recording controls or annotation settings.
- Dictation processing modes, app rules and transformation instructions: they contain personal prompts, not reusable switches.
- Thumb practice and profiles, your dictionary and imported words, rewriting samples, a background photo and single sounds: they are your data, not switches.

## Retired paths

- `look.smart_font` is now part of `look.font`; use the replacement instead.

## [keyboard]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `keyboard.layout` | `"automatic"`, `"en"`, `"es"`, `"de"`, `"nb"`, `"fr"`, `"it"`, `"pt"`, `"ru"`, `"hu"`, `"sv"`, `"tr"`, `"el"`, `"ar"`, `"ko"`, `"nl"`, `"pl"`, `"ro"`, `"ca"`, `"cs"`, `"sk"`, `"hr"`, `"sl"`, `"lt"`, `"lv"`, `"da"`, `"fi"`, `"is"`, `"id"`, `"ms"`, `"fil"`, `"uk"`, `"bg"`, `"mk"`, `"sr"`, `"he"`, `"fa"`, `"ur"`, `"vi"`, `"hi"`, `"mr"`, `"ne"`, `"bn"`, `"gu"`, `"pa"`, `"ta"`, `"te"`, `"kn"`, `"ml"`, `"ja"` | `"automatic"` | Letter layout; choices without a typing model are literal or local script composition (Telex, basic Kana); ar and ko also need arabic_layout or korean_layout |
| `keyboard.second_language` | `"automatic"`, `"none"`, `"en"`, `"es"`, `"de"`, `"fr"`, `"it"`, `"nb"`, `"pt"` | `"automatic"` | Typed on the same keys |
| `keyboard.height` | `"extra_short"`, `"short"`, `"mid_short"`, `"normal"`, `"mid_tall"`, `"tall"`, `"extra_tall"` | `"normal"` |  |
| `keyboard.custom_height` | `true` or `false` | `false` | Uses custom_height_percent in place of height |
| `keyboard.custom_height_percent` | 75 to 125 percent |  |  |
| `keyboard.number_row` | `true` or `false` | `false` |  |
| `keyboard.letter_symbols` | `true` or `false` | `true` | Hold a letter for its symbol |
| `keyboard.local_currency` | `true` or `false` | `true` |  |
| `keyboard.split_unfolded` | `true` or `false` | `false` | Two halves on an unfolded phone or tablet |
| `keyboard.swiftkey_layout` | `true` or `false` | `false` |  |
| `keyboard.compact_german` | `true` or `false` | `false` |  |
| `keyboard.hungarian_qwerty` | `true` or `false` | `false` |  |
| `keyboard.arabic_layout` | `true` or `false` | `false` |  |
| `keyboard.korean_layout` | `true` or `false` | `false` |  |
| `keyboard.side_key` | `"emoji"`, `"switch"`, `"none"`, `"comma"` | `"comma"` | The key beside the space bar |
| `keyboard.voice_key` | `"none"`, `"hold_comma"`, `"hold_period"`, `"comma"`, `"period"` | `"none"` |  |
| `keyboard.one_handed` | `"both"`, `"left"`, `"right"` | `"both"` |  |
| `keyboard.honeycomb` | `true` or `false` | `false` | Hexagonal keys. Turns thumb fitting and side keys off while it is on |

## [top_bar]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `top_bar.tools` | `true` or `false` | `true` |  |
| `top_bar.order` | a list, in order, of `"emoji"`, `"edit"`, `"clipboard"`, `"meeting"`, `"names"`, `"grammar"`, `"rewrite"`, `"read"`, `"theme"`, `"settings"`, `"one_handed"`, `"paste"`, `"private"`, `"annotate"`, `"undo"`, `"audio_attachment"`. What is left out is hidden |  |  |
| `top_bar.tools_between_words` | `true` or `false` | `false` |  |
| `top_bar.clipboard_keys` | `true` or `false` | `false` |  |
| `top_bar.microphone_left` | `true` or `false` | `false` |  |
| `top_bar.volume_in_menu` | `true` or `false` | `false` |  |
| `top_bar.rounded_corners` | `true` or `false` | `true` |  |

## [editing_toolbar]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `editing_toolbar.enabled` | `true` or `false` | `false` |  |
| `editing_toolbar.order` | a list, in order, of `"start"`, `"all"`, `"up"`, `"left"`, `"select"`, `"right"`, `"down"`, `"copy"`, `"paste"`, `"end"`, `"undo"`, `"redo"`, `"delete"`, `"lookup"`. What is left out is hidden |  |  |
| `editing_toolbar.height` | 100 to 150 percent | `100` |  |
| `editing_toolbar.repeat_arrows` | `true` or `false` | `true` |  |
| `editing_toolbar.join` | `"line"`, `"blend"`, `"fade"`, `"hide"`, `"tinted"` | `"line"` | How it meets the bar under it, and what it does while you dictate |

## [voice_bar]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `voice_bar.from_menu` | `true` or `false` | `false` |  |
| `voice_bar.open_first` | `true` or `false` | `false` | Needs from_menu |
| `voice_bar.editing_toolbar` | `true` or `false` | `false` |  |
| `voice_bar.tools` | `true` or `false` | `true` |  |
| `voice_bar.suggestions` | `true` or `false` | `false` |  |

## [typing]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `typing.autocorrect` | `true` or `false` | `true` |  |
| `typing.check_sentence` | `true` or `false` | `true` | Corrects the sentence once more at its end |
| `typing.mark_corrections` | `true` or `false` | `true` |  |
| `typing.auto_capitals` | `true` or `false` | `true` |  |
| `typing.marks_join_word` | `true` or `false` | `true` | Takes the space before a comma or period away |
| `typing.space_after_marks` | `true` or `false` | `true` |  |
| `typing.closing_quote_joins_word` | `true` or `false` | `true` |  |
| `typing.smart_quotes` | `true` or `false` | `false` |  |

## [accuracy]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `accuracy.spatial` | `true` or `false` | `true` | Reads where each tap landed. The others here need it |
| `accuracy.adaptive_touch` | `true` or `false` | `true` |  |
| `accuracy.improve_fit` | `true` or `false` |  | Needs a practiced thumb profile |
| `accuracy.looser_fast_taps` | `true` or `false` | `false` |  |
| `accuracy.letters_as_spaces` | `true` or `false` | `false` |  |
| `accuracy.shifted_words` | `true` or `false` | `false` |  |

## [learning]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `learning.how_you_write` | `true` or `false` | `true` |  |
| `learning.new_words` | `true` or `false` | `true` |  |

## [suggestions]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `suggestions.swear_words` | `true` or `false` | `false` |  |
| `suggestions.expanded_chooser` | `true` or `false` | `false` |  |
| `suggestions.text_size` | 80 to 160 percent | `100` | Height is capped to the existing strip |
| `suggestions.text_spacing` | 4 to 16 dp | `10` | Padding on each side |
| `suggestions.long_words` | `"shrink"`, `"narrow_then_shrink"`, `"shrink_then_narrow"`, `"narrow"`, `"cut_off"` | `"shrink"` |  |
| `suggestions.smallest_text` | 50 to 100 percent | `75` | Used by modes that shrink text |
| `suggestions.narrowest_letters` | 50 to 100 percent | `70` | Used by modes that narrow text |
| `suggestions.emoji` | `true` or `false` | `true` |  |
| `suggestions.emoji_search` | `true` or `false` | `true` |  |
| `suggestions.emoji_favourites` | `true` or `false` | `false` |  |
| `suggestions.copied_text` | `true` or `false` | `true` | Needs clipboard history |
| `suggestions.password_manager` | `true` or `false` | `true` | Inline chips require Android 11; older devices use system autofill |
| `suggestions.next_key` | `true` or `false` | `false` | Marks the letter that nearly always comes next |
| `suggestions.next_key_shape` | `"outline"`, `"tint"`, `"underline"`, `"corners"` | `"outline"` | Visual cue only; needs next_key |
| `suggestions.next_key_color` | `"accent"`, `"ink"`, `"warm"`, `"cool"` | `"accent"` | Adaptive contrast; needs next_key |
| `suggestions.next_key_motion` | `"expand"`, `"fade"`, `"pulse"`, `"sweep"`, `"still"` | `"expand"` | One entrance; Android motion and power policy still applies |
| `suggestions.next_key_strength` | 25 to 100 percent | `75` | Visual emphasis only |
| `suggestions.prediction_model` | `true` or `false` | `true` | Uses the downloaded model when it is there |

## [ghost_text]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `ghost_text.enabled` | `true` or `false` |  |  |
| `ghost_text.source` | `"built_in"`, `"lfm"`, `"nano"`, `"classic"` | `"built_in"` |  |
| `ghost_text.words` | 2 to 5 | `3` |  |
| `ghost_text.confidence` | `"often"`, `"balanced"`, `"only_likely"` | `"balanced"` |  |
| `ghost_text.delay` | 20 to 600 milliseconds | `50` |  |
| `ghost_text.opacity` | 35 to 85 percent | `60` |  |
| `ghost_text.make_room` | `true` or `false` | `true` |  |
| `ghost_text.at_rest` | `true` or `false` | `true` |  |
| `ghost_text.sentence_starts` | `true` or `false` | `true` |  |
| `ghost_text.space_accepts` | `true` or `false` | `true` |  |
| `ghost_text.space_hint` | `true` or `false` | `true` |  |

## [gestures]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `gestures.swipe_typing` | `true` or `false` | `true` |  |
| `gestures.delete_swiped_letters` | `true` or `false` | `false` |  |
| `gestures.hold_delete_words` | `true` or `false` | `false` |  |
| `gestures.hold_delete_delay` | 200 to 1000 milliseconds | `500` |  |
| `gestures.hold_delete_speedup` | 0 to 50 percent | `20` |  |
| `gestures.swipe_clear` | `true` or `false` | `false` | Swipe up on Delete to preview clearing an entire field; release to confirm |
| `gestures.slide_delete` | `true` or `false` | `false` | Slide away from Delete to mark text, lift to delete it |
| `gestures.word_snap` | `true` or `false` | `true` | Select a whole Latin word per mark; turn off for the precise character ruler |
| `gestures.slide_delete_step` | 5 to 16 dp | `9` | How far the finger goes for one letter |
| `gestures.cursor_nub` | `true` or `false` | `false` | Optional G/H/B cursor nub: pause then nudge, available on ordinary joined letter layouts |
| `gestures.cursor_ruler` | `true` or `false` | `false` | Shows a ruler while the cursor follows the space bar |
| `gestures.cursor_ruler_step` | 6 to 20 dp | `10` | How far the finger goes for one character |
| `gestures.hold_delay` | `"very_short"`, `"short"`, `"default"`, `"long"`, `"custom"` | `"default"` |  |
| `gestures.hold_delay_custom` | 100 to 700 milliseconds | `300` | Needs hold_delay = "custom" |
| `gestures.hold_space` | `"languages"`, `"cursor"`, `"dictation"` | `"languages"` |  |

## [hardware_keyboard]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `hardware_keyboard.enabled` | `true` or `false` | `false` |  |
| `hardware_keyboard.shortcut` | `"ctrl_space"`, `"ctrl_shift_space"`, `"shift_space"`, `"off"` | `"ctrl_space"` |  |
| `hardware_keyboard.keep_keys` | `true` or `false` | `false` | Shows the whole keyboard beside a physical one |
| `hardware_keyboard.hold_to_talk` | `true` or `false` | `false` |  |

## [recorder]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `recorder.style` | `"classic"`, `"signal"` | `"classic"` |  |
| `recorder.compact_width` | 124 to 184 dp | `136` |  |
| `recorder.opacity` | 65 to 100 percent | `100` |  |

## [anywhere]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `anywhere.menu_style` | `"bloom"`, `"arc"`, `"dial"` | `"bloom"` |  |
| `anywhere.motion_style` | `"expressive"`, `"swift"`, `"cascade"`, `"elastic"`, `"fade"` | `"expressive"` |  |
| `anywhere.close_motion` | `"follow"`, `"expressive"`, `"swift"`, `"cascade"`, `"elastic"`, `"fade"` | `"follow"` |  |
| `anywhere.select_motion` | `"follow"`, `"expressive"`, `"swift"`, `"cascade"`, `"elastic"`, `"fade"` | `"follow"` |  |
| `anywhere.morph_style` | `"follow"`, `"crossfade"`, `"turn"`, `"spring"` | `"follow"` |  |
| `anywhere.hold_style` | `"move"`, `"quick_select"` | `"move"` | Move-first holds move the closed bubble; hold-select is available from the open menu |
| `anywhere.size` | 100 to 200 percent | `135` |  |
| `anywhere.opacity` | 65 to 100 percent | `100` |  |
| `anywhere.tiny_idle` | `true` or `false` | `false` |  |
| `anywhere.idle_size` | 25 to 70 percent | `40` | Visual scale only; the touch target stays the same |
| `anywhere.idle_seconds` | 1 to 10 seconds | `3` |  |
| `anywhere.shortcuts` | a list, in order, of `"annotate"`, `"meeting"`, `"audio"`, `"dictate"`. What is left out is hidden |  | Old keyboard shortcut is ignored; if no supported shortcuts remain, the four defaults are restored. Settings is always shown and is not a recording shortcut |

## [look]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `look.theme` | a theme’s id. The guide shared from the app lists them | `"phone"` |  |
| `look.shade` | `"automatic"`, `"light"`, `"dark"` | `"automatic"` |  |
| `look.font` | `"google"`, `"open_code"`, `"inter"`, `"phone"`, `"geist"`, `"geist_mono"`, `"geist_everything"`, `"geist_markdown"`, `"geist_subtext"`, `"geist_charts"`, `"geist_hex"`, `"geist_shortcuts"`, `"geist_mono_highlight"`, `"slop_sans"`, `"nunito"`, `"lexend"`, `"atkinson"`, `"jet_brains"`, `"space_grotesk"`, `"oxanium"`, `"sora"`, `"manrope"`, `"pixelify_sans"`, `"orbitron"`, `"outfit"`, `"exo2"`, `"bricolage_grotesque"`, `"chivo_mono"`, `"comfortaa"`, `"rubik"`, `"roboto"`, `"dm_sans"`, `"figtree"`, `"plus_jakarta_sans"`, `"ibm_plex_sans"`, `"quicksand"`, `"fredoka"`, `"reddit_mono"`, `"lora"`, `"caveat"`, `"public_sans"`, `"open_runde"`, `"cal_sans_text_ui"` | `"google"` | The smart ones, such as geist_everything, also mark up what is dictated on h4x’s home. Public Sans, Open Runde and Cal Sans Text UI are licensed optional downloads; their saved choices use the bundled default font until installed. No Apple system font is included |
| `look.font_weight` | 100 to 900 | `400` | 400 is regular, 700 bold. A font without it uses its nearest |
| `look.letter_size` | 85 to 200 percent | `100` |  |
| `look.icons` | `"google"`, `"hex"`, `"open_code"` | `"google"` |  |
| `look.key_borders` | `true` or `false` | `true` |  |
| `look.round_action_keys` | `true` or `false` | `true` |  |
| `look.key_shape` | `"classic"`, `"capsule"`, `"bevel"`, `"pixel"`, `"slash"`, `"leaf"`, `"shield"`, `"hexagon"`, `"point"`, `"ticket"`, `"arch"`, `"kite"`, `"rune"`, `"badge"`, `"drop"`, `"notch"` | `"classic"` |  |
| `look.key_corners` | 0 to 100 percent | `35` | For the classic shape |
| `look.key_finish` | `"flat"`, `"edge"`, `"shadow"`, `"outline"`, `"neon"`, `"double_line"`, `"glass"`, `"arcade"` | `"flat"` |  |
| `look.space_shows_language` | `true` or `false` | `true` |  |
| `look.background` | `"plain"`, `"gradient"` | `"plain"` |  |
| `look.phone_palette` | `"off"`, `"frost"`, `"porcelain"`, `"mist"` | `"off"` | Keyboard-local palette only; explicit key colours still win |
| `look.knob_palette` | `"off"`, `"stone"`, `"ink"`, `"ember"`, `"moss"`, `"frost"` | `"off"` | Optional keyboard-local mechanical look; other settings retained |
| `look.phone_uniform_caps` | `true` or `false` | `false` |  |
| `look.phone_custom_finish` | `true` or `false` | `false` | Uses saved corners, depth and strength within uniform caps |
| `look.phone_icons` | `true` or `false` | `false` | Independent original rounded icon set; keeps the selected key shape and palette |
| `look.phone_compact_row` | `true` or `false` | `false` | Standard plain letters only; preserves dedicated voice and punctuation keys, split, secure and address fields |
| `look.phone_equal_slots` | `true` or `false` | `false` |  |
| `look.phone_corner_language` | `true` or `false` | `false` | Does not override Space shows language or translation |
| `look.phone_rounded_top` | `true` or `false` | `false` |  |
| `look.phone_emoji_search_first` | `true` or `false` | `false` |  |
| `look.typing_buddy` | `"off"`, `"ripple"`, `"hops"`, `"coral"`, `"nimbus"`, `"pollen"`, `"glimmer"` | `"off"` | Decorative reactions only; off in protected fields |
| `look.buddy_microphone` | `true` or `false` | `false` | Use the selected companion on the existing dictation button instead of a separate perch |
| `look.buddy_microphone_motion` | `true` or `false` | `true` | Animate the microphone companion only; follows system motion and power policy |
| `look.buddy_typing_effects` | `true` or `false` | `true` | Keep the companion visible without reactions to key presses; independent of microphone mode |
| `look.background_scene` | `"off"`, `"koi"`, `"aurora"`, `"rain"`, `"fireflies"`, `"ink"`, `"ocean"`, `"orbit"`, `"petals"`, `"dunes"`, `"stars"`, `"bubbles"`, `"embers"`, `"circuit"`, `"snow"`, `"clouds"` | `"off"` |  |
| `look.scene_speed` | 25 to 200 percent | `100` |  |
| `look.scene_strength` | 0 to 100 percent | `75` |  |
| `look.scene_paused` | `true` or `false` | `false` |  |
| `look.scene_through_keys` | `true` or `false` | `true` |  |
| `look.gradient` | 0 to 65 percent | `32` |  |
| `look.photo_fade` | 20 to 90 percent | `45` | For a photo chosen by hand; minimum effective fade when photo contrast is on |
| `look.photo_contrast` | `true` or `false` | `false` | Only for a selected photo; locally improves readability without changing the saved fade |
| `look.color_action_key` | `true` or `false` | `false` |  |
| `look.key_color` | `"automatic"`, `"black"`, `"white"`, `"navy"`, `"forest"`, `"ember"`, `"burgundy"` | `"automatic"` | Needs color_action_key |
| `look.shape_detail.*` | 0 to 100 percent | 50 (100 for `capsule`) | For * write one of `classic`, `capsule`, `bevel`, `pixel`, `slash`, `leaf`, `shield`, `hexagon`, `point`, `ticket`, `arch`, `kite`, `rune`, `badge`, `drop`, `notch` |
| `look.finish_strength.*` | 0 to 100 percent | 50 (0 for `flat`) | For * write one of `flat`, `edge`, `shadow`, `outline`, `neon`, `double_line`, `glass`, `arcade` |

## [press]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `press.preset` | `"usual"`, `"gboard"`, `"soft_spring"`, `"supple"`, `"typewriter"`, `"float"`, `"minimal"`, `"no_motion"` |  | Sets every other `press` value except `popups`. One you also name wins |
| `press.popups` | `true` or `false` | `true` |  |
| `press.popup` | `"rise"`, `"spring"`, `"drop"`, `"jelly"`, `"flip"`, `"swing"`, `"balloon"`, `"stretch"`, `"calm"`, `"focus"`, `"drawer"`, `"twirl"`, `"bubble"`, `"stamp"`, `"glide"`, `"pixel"`, `"warp"`, `"dodge"`, `"coin"`, `"combo"`, `"spawn"`, `"snap"`, `"instant"` | `"rise"` |  |
| `press.speed` | 40 to 200 percent | `100` |  |
| `press.strength` | 25 to 200 percent | `100` |  |
| `press.size` | 80 to 140 percent | `100` |  |
| `press.stay` | 0 to 400 milliseconds | `50` |  |
| `press.key` | `"still"`, `"sink"`, `"squash"`, `"pop"`, `"tilt"`, `"lift"`, `"pinch"` | `"still"` | What the key itself does |
| `press.key_strength` | 25 to 150 percent | `100` |  |
| `press.key_release` | 60 to 400 milliseconds | `240` |  |

## [swipe_trail]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `swipe_trail.style` | `"line"`, `"comet"`, `"neon"`, `"rainbow"` | `"line"` |  |
| `swipe_trail.width` | 30 to 200 percent | `100` |  |
| `swipe_trail.length` | 100 to 800 milliseconds | `450` |  |
| `swipe_trail.fade` | 50 to 500 milliseconds | `200` |  |

## [suggestion_motion]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `suggestion_motion.style` | `"letters"`, `"cascade"`, `"fade"`, `"rise"`, `"drop"`, `"slide"`, `"zoom"`, `"flip"`, `"focus"`, `"none"`, `"spring"`, `"fan"`, `"stretch"`, `"arc"` | `"letters"` |  |
| `suggestion_motion.speed` | 40 to 200 percent | `100` |  |
| `suggestion_motion.fade` | 10 to 160 percent | `100` |  |
| `suggestion_motion.distance` | 0 to 150 percent | `100` |  |
| `suggestion_motion.stagger` | 0 to 85 percent | `50` | For cascade |
| `suggestion_motion.zoom` | 20 to 150 percent | `100` | For zoom and stretch |
| `suggestion_motion.direction` | `"forward"`, `"reverse"` | `"forward"` | For slide, arc and fan |
| `suggestion_motion.easing` | `"ease_out"`, `"smooth"`, `"linear"` | `"ease_out"` |  |
| `suggestion_motion.exit` | `"match"`, `"fade"`, `"none"` | `"match"` |  |
| `suggestion_motion.exit_time` | 25 to 200 percent | `100` |  |
| `suggestion_motion.move_matching_words` | `true` or `false` | `true` |  |
| `suggestion_motion.move_time` | 50 to 400 milliseconds | `170` |  |
| `suggestion_motion.wait_for_pause` | `true` or `false` | `false` |  |
| `suggestion_motion.pause` | 50 to 800 milliseconds | `300` | Needs wait_for_pause |

## [dictation]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `dictation.language` | `"automatic"`, `"en"`, `"es"`, `"de"`, `"no"`, `"fr"`, `"it"`, `"nl"`, `"pt"`, `"pl"`, `"ru"`, `"hu"`, `"sv"`, `"tr"`, `"zh"`, `"id"`, `"ar"`, `"he"`, `"el"` | `"automatic"` |  |
| `dictation.listen_for_language` | `true` or `false` |  | Used while language is automatic |
| `dictation.model` | `"automatic"` or a speech model’s id. The guide shared from the app lists them |  | Download it in the app if it isn’t there yet |
| `dictation.backup_model` | `"none"`, `"automatic"` or a speech model’s id. The guide shared from the app lists them | `"none"` | Optional. Only used if the primary fails, and only if a different installed model is available |
| `dictation.style` | `"polished"`, `"casual"`, `"notes"`, `"verbatim"` | `"polished"` |  |
| `dictation.clean_up` | `true` or `false` | `true` |  |
| `dictation.voice_edits` | `true` or `false` | `true` |  |
| `dictation.processing` | `true` or `false` | `false` | Local review-only transforms take precedence over automatic spoken edits when a mode applies |
| `dictation.translate_spanish` | `true` or `false` | `false` |  |
| `dictation.lowercase` | `true` or `false` | `false` |  |
| `dictation.end_with_period` | `true` or `false` | `true` |  |
| `dictation.format_lists` | `true` or `false` | `true` |  |
| `dictation.spoken_punctuation` | `true` or `false` | `true` |  |
| `dictation.custom_vocabulary` | `true` or `false` | `false` |  |
| `dictation.vocabulary` | a list of names and terms. It replaces your list |  | Needs custom_vocabulary |
| `dictation.learn_from_fixes` | `true` or `false` | `false` |  |
| `dictation.faster_english` | `true` or `false` | `false` | Used once its model is downloaded in Advanced recognition, and only with listen_for_language = false or English as the language |
| `dictation.pick_english_model` | `true` or `false` | `false` |  |
| `dictation.signature` | `true` or `false` | `false` |  |
| `dictation.signature_text` | one line of text |  | Needs signature |
| `dictation.signature_same_line` | `true` or `false` | `false` |  |
| `dictation.recent_languages_first` | `true` or `false` | `false` |  |

## [voice]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `voice.scene` | `"dots"`, `"bars"`, `"butterfly"`, `"waves"`, `"silk"`, `"strings"`, `"ripples"`, `"sparks"`, `"meter"`, `"pulse"`, `"tide"`, `"stars"`, `"beads"`, `"helix"`, `"glow"`, `"lanterns"`, `"eclipse"`, `"ridge"`, `"loom"`, `"blocks"`, `"radar"`, `"loot"`, `"laser"`, `"pixels"`, `"shield"`, `"radiance"` | `"dots"` |  |
| `voice.layout` | `"standard"`, `"compact"`, `"expanded"` | `"standard"` |  |
| `voice.accent_color` | `true` or `false` | `false` |  |
| `voice.sensitivity` | 50 to 200 percent | `100` |  |
| `voice.speed` | 40 to 200 percent | `100` |  |
| `voice.size` | 50 to 135 percent | `100` |  |
| `voice.fall` | 35 to 200 percent | `100` |  |
| `voice.upside_down` | `true` or `false` | `false` |  |
| `voice.floating_control` | `true` or `false` | `false` | Show one optional floating microphone instead of the idle bar mic; hold and drag to move |
| `voice.floating_tiny_idle` | `true` or `false` | `false` |  |
| `voice.floating_idle_size` | 25 to 70 percent | `40` | Visual scale only; the touch target stays the same |
| `voice.floating_idle_seconds` | 1 to 10 seconds | `3` |  |
| `voice.floating_start_gesture` | `"move"`, `"tap_hold"`, `"slide_cancel"` | `"move"` |  |
| `voice.floating_size` | 100 to 200 percent | `155` | Explicit floating body size; touch targets stay at least 48dp |
| `voice.floating_width` | 80 to 140 percent | `100` | Active floating dictation width; collapsed-bar pinch stays independent |
| `voice.floating_rail_height` | 32 to 44 dp | `36` | Visual height inside independent 48dp touch targets |
| `voice.floating_rail_text` | 85 to 120 percent | `100` |  |
| `voice.floating_rail_shape` | `"capsule"`, `"soft"`, `"rounded"` | `"capsule"` |  |
| `voice.floating_rail_transition` | `true` or `false` | `true` |  |
| `voice.floating_controls_shape` | `"matched"`, `"soft"`, `"expressive"` | `"matched"` |  |
| `voice.compact_text_size` | 85 to 140 percent | `100` |  |
| `voice.compact_text_font` | `"keyboard"`, `"inter"`, `"system"` | `"keyboard"` |  |
| `voice.compact_text_weight` | `"follow"`, `"normal"`, `"medium"`, `"semibold"`, `"bold"` | `"follow"` |  |
| `voice.compact_text_color` | `"ink"`, `"accent"`, `"quiet"` | `"ink"` |  |
| `voice.compact_text_opacity` | 70 to 100 percent | `100` | Raised if needed to keep the recognized words legible |
| `voice.compact_text_align` | `"start"`, `"center"`, `"end"` | `"start"` |  |
| `voice.compact_text_motion` | `"still"`, `"fade"`, `"rise"` | `"still"` |  |
| `voice.floating_opacity` | 65 to 100 percent | `100` | Floating microphone and undocked collapsed bar surface opacity; labels and icons stay opaque |

## [read_aloud]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `read_aloud.motion` | `"glow"`, `"beads"`, `"line"`, `"still"` | `"glow"` |  |
| `read_aloud.shape` | `"capsule"`, `"soft"` | `"capsule"` |  |
| `read_aloud.color` | `"accent"`, `"ink"` | `"accent"` |  |
| `read_aloud.text_size` | 85 to 130 percent | `100` |  |

## [live_text]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `live_text.enabled` | `true` or `false` | `true` |  |
| `live_text.style` | `"rise"`, `"fade"`, `"float"`, `"pop"`, `"drift"`, `"plain"` | `"rise"` |  |
| `live_text.position` | `"top"`, `"middle"`, `"bottom"` | `"top"` |  |
| `live_text.size` | 70 to 145 percent | `100` |  |
| `live_text.speed` | 40 to 200 percent | `100` |  |
| `live_text.fade` | 0 to 200 percent | `100` |  |
| `live_text.tint` | 0 to 100 percent | `100` |  |
| `live_text.word_gap` | 0 to 100 milliseconds | `45` |  |
| `live_text.stay` | 0 to 2000 milliseconds | `0` |  |
| `live_text.glow` | `true` or `false` | `true` |  |
| `live_text.cursor_opacity` | 35 to 85 percent | `60` | Used by live words at the cursor, which is turned on by hand |

## [grammar]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `grammar.hints` | `true` or `false` | `true` |  |
| `grammar.automatic` | `true` or `false` | `true` |  |
| `grammar.pause` | 250 to 2000 milliseconds | `650` |  |
| `grammar.underline` | `true` or `false` | `true` |  |
| `grammar.spelling` | `true` or `false` | `true` |  |
| `grammar.word_mix_ups` | `true` or `false` | `false` |  |
| `grammar.check.*` | `true` or `false` | `true` | For * write one of `spelling`, `word_choice`, `repeat`, `agreement`, `verb`, `pronoun`, `comparison`, `preposition`, `article`, `number`, `apostrophe`, `case`, `spacing` |

## [writing]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `writing.prefer_gemini_nano` | `true` or `false` | `true` |  |
| `writing.grammar_model` | `"automatic"`, `"qwen_small"`, `"loqira"`, `"liquid"`, `"lfm"`, `"qwen"`, `"qwen_chat"`, `"gemma"` | `"automatic"` |  |
| `writing.rewrite_model` | `"automatic"`, `"qwen_small"`, `"liquid"`, `"lfm"`, `"qwen"`, `"qwen_chat"`, `"gemma"` | `"automatic"` |  |

## [sounds]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `sounds.keys` | `"soft"`, `"click"`, `"bubble"`, `"press"`, `"phone"`, `"chip"`, `"laser"`, `"switch"`, `"forge"`, `"mana"`, `"bubble_jet"`, `"glitch"`, `"radar"`, `"astro"`, `"rune"` | `"soft"` |  |
| `sounds.silent_keys` | `true` or `false` | `false` |  |
| `sounds.own_volume` | `true` or `false` | `false` | Uses volume in place of the phone’s level |
| `sounds.volume` | 5 to 100 percent | `50` |  |
| `sounds.pitch` | 65 to 150 percent | `100` |  |
| `sounds.variation` | 0 to 15 percent | `3` |  |
| `sounds.level.*` | 0 to 100 percent | `100` | For * write one of `letter`, `space`, `delete`, `enter`, `word`, `button` |
| `sounds.dictation` | `true` or `false` | `false` |  |
| `sounds.dictation_set` | `"classic"`, `"signature"`, `"click"`, `"soft"`, `"wood"`, `"analog"`, `"thock"`, `"chip"`, `"laser"`, `"switch"`, `"forge"`, `"mana"`, `"bubble_jet"`, `"glitch"`, `"radar"`, `"astro"`, `"rune"` | `"classic"` |  |
| `sounds.dictation_level.*` | 0 to 100 percent | `100` | For * write one of `start`, `stop`, `done`, `cancel`, `error` |

## [haptics]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `haptics.enabled` | `true` or `false` | `true` |  |
| `haptics.when_hold_opens` | `true` or `false` | `true` |  |
| `haptics.while_sliding` | `true` or `false` | `true` |  |
| `haptics.own_strength` | `true` or `false` | `false` | Uses strength in place of the phone’s tap |
| `haptics.strength` | 5 to 100 percent | `50` |  |
| `haptics.feel.*` | `"default"`, `"light"`, `"click"`, `"heavy"`, `"double"`, `"off"` | `"default"` | For * write one of `press`, `release`, `start`, `end`, `word` |

## [app]

| Setting | Takes | Usual | Notes |
|---|---|---|---|
| `app.test_keyboard_on_home` | `true` or `false` | `false` |  |
| `app.update_dot` | `"right"`, `"left"`, `"none"` | `"right"` |  |
