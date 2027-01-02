package ly.anoma.hex

import android.content.Context
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.own.LookPart

private val LocalRevealGroup = compositionLocalOf<() -> Unit> { {} }
internal val LocalFolds = staticCompositionLocalOf<MutableMap<String, Boolean>> { mutableMapOf() }
internal val LocalPageKey = staticCompositionLocalOf { "" }
internal val LocalAvailable = compositionLocalOf { true }

@Composable
internal fun Fold(title: Int, summary: String? = null, initial: Boolean = false, content: @Composable () -> Unit) {
    val states = LocalFolds.current
    val id = LocalPageKey.current + "/" + title + "/" + currentCompositeKeyHash
    val target = LocalSearchTarget.current
    val parent = LocalRevealGroup.current
    var discovering by remember(target) { mutableStateOf(target.isNotEmpty()) }
    val open = discovering || (states[id] ?: initial)
    // Compose the destination once to find its real labels, including translated
    // choices. Only the matching path stays open after this composition.
    val header = stringResource(title)
    if (discovering) SideEffect {
        if (target == header) { states[id] = true; parent() }
        discovering = false
    }
    val toggle = { discovering = false; states[id] = !open }
    // Expanded group labels do not need a second large filled card above
    // their actual controls. Closed groups retain their tappable card.
    if (LocalSettingsSurface.current && open) SettingsOpenSection(header, toggle)
    else Card { Entry(header, if (open) null else summary, if (open) "⌃" else "⌄", action = toggle) }
    if (open) CompositionLocalProvider(LocalRevealGroup provides {
        states[id] = true
        parent()
    }) { content() }
}

@Composable
internal fun Needs(on: Boolean, parent: Int, content: @Composable () -> Unit) =
    Available(on, stringResource(R.string.need_option, stringResource(parent)), content)

/** Keep each child label and value accessible. Controls own their disabled state, so scrolling still works. */
@Composable
internal fun Available(on: Boolean, reason: String, content: @Composable () -> Unit) {
    if (!LocalAvailable.current || on) { content(); return }
    Label(reason, size = 14, mod = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    CompositionLocalProvider(LocalAvailable provides false) {
        Column(Modifier.fillMaxWidth().alpha(.43f).semantics { disabled() }, verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

internal val LocalSearchTarget = staticCompositionLocalOf { "" }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.revealMatch(label: String): Modifier {
    if (label.isBlank() || label != LocalSearchTarget.current) return this
    val reveal = LocalRevealGroup.current
    SideEffect { reveal() }
    val spot = remember { BringIntoViewRequester() }
    LaunchedEffect(spot) { withFrameNanos { }; withFrameNanos { }; spot.bringIntoView() }
    return bringIntoViewRequester(spot).clip(RoundedCornerShape(4.dp))
        .background(colorResource(R.color.ink).copy(alpha = .10f))
}

@Composable
internal fun SearchSettings(query: String, edit: (String) -> Unit) {
    Card {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val ink = colorResource(R.color.ink)
            val name = stringResource(R.string.find_options)
            BasicTextField(query, { edit(it.take(70)) }, Modifier.weight(1f).semantics { contentDescription = name }
                .padding(vertical = 13.dp), singleLine = true,
                textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp), cursorBrush = SolidColor(ink),
                decorationBox = { input -> Box { if (query.isEmpty()) Label(name, muted = true); input() } })
            if (query.isNotEmpty()) Action(stringResource(R.string.home_clear)) { edit("") }
        }
    }
}

@Composable
private fun HomeRow(title: String, note: String?, mark: String, mod: Modifier) =
    Row(Modifier.fillMaxWidth().then(mod).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Label(title, size = 17, weight = FontWeight.SemiBold)
            if (note != null) Label(note, size = 13, muted = true)
        }
        Box(Modifier.size(28.dp).background(colorResource(R.color.key), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center) { Label(mark, size = 18) }
    }

private data class Target(val page: Page, val caption: String, val path: String, val part: LookPart,
                          val description: String, val groupTitle: Boolean)

@Composable
private fun Match(text: String, words: List<String>, small: Boolean) {
    val ink = colorResource(R.color.ink)
    val hit = SpanStyle(fontWeight = FontWeight.Bold, color = ink, background = ink.copy(alpha = .115f))
    BasicText(buildAnnotatedString {
        append(text)
        for (word in words) {
            var start = text.indexOf(word, ignoreCase = true)
            while (start >= 0) {
                addStyle(hit, start, start + word.length)
                start = text.indexOf(word, start + word.length, ignoreCase = true)
            }
        }
    }, style = TextStyle(fontFamily = inter, fontSize = if (small) 13.sp else 16.sp,
        lineHeight = if (small) 18.sp else 22.sp, fontWeight = if (small) FontWeight.Normal else FontWeight.Medium,
        color = if (small) colorResource(R.color.quiet) else ink))
}

/** Fold accents in Spanish settings search, never in editor text or vocabulary rules. */
private val searchMarks=Regex("\\p{M}+")
internal fun settingsSearchFold(value:String)=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD).replace(searchMarks,"")

@Composable
internal fun SettingsIndex(query: String, expanded: Set<Int>, toggle: (Int) -> Unit,
                           navigate: (Page, LookPart, String) -> Unit, feedback: Boolean) {
    val context = LocalContext.current
    val groups = settingsGroups(BuildConfig.BUILD_TYPE == "own", feedback)
    if (query.isBlank()) {
        // Always in sight, above the groups that fold.
        Card {
            HomeRow(stringResource(Page.Vocabulary.title), stringResource(R.string.vocabulary_note), "›",
                Modifier.clickable(role = Role.Button) { navigate(Page.Vocabulary, LookPart.Start, "") })
        }
        for ((group, pages, summary) in groups) {
            val showing = group in expanded
            Card {
                val state = stringResource(if (showing) R.string.fold_open else R.string.fold_closed)
                HomeRow(stringResource(group), if (showing) null else stringResource(summary),
                    if (showing) "−" else "+", Modifier.semantics { stateDescription = state }.clickable(role = Role.Button) { toggle(group) })
                if (showing) for (page in pages) {
                    Rule()
                    Entry(stringResource(page.title), notes[page]?.let { stringResource(it) },
                        value = if (page == Page.SystemSettings) "↗" else "›", action = { navigate(page, LookPart.Start, "") })
                }
            }
        }
        return
    }
    // Build this only while searching. Never index the user's own words, clipboard, samples or template names.
    val index = remember(context, feedback) {
        buildList {
            for (dest in Page.entries) {
                if (dest in listOf(Page.Home, Page.Licence) || dest == Page.Diagnostics && !BuildConfig.DIAGNOSTICS) continue
                val parents = generateSequence(dest) { it.parent }.takeWhile { it != Page.Home }.toList().asReversed()
                // Vocabulary stands on the home page itself, in no group.
                val section = groups.firstOrNull { parents.first() in it.pages }?.title
                if (section == null && parents.first() != Page.Vocabulary) continue
                val path = (listOfNotNull(section) + parents.map { it.title }).map { context.getString(it) }
                fun addLabel(label: String, part: LookPart = LookPart.Start) {
                    val pageTitle = path.last() == label
                    val captionPath = if (pageTitle) path.dropLast(1) else path
                    val description = if (pageTitle) notes[dest]?.let { context.getString(it) }.orEmpty() else ""
                    add(Target(dest, label, captionPath.joinToString("  ›  "), part, description,
                        pageTitle && parents.size == 1))
                }
                addLabel(path.last())
                for (id in labels(dest).distinct()) {
                    val part = if (dest != Page.Appearance) LookPart.Start else when (id) {
                        R.string.own_font -> LookPart.Fonts
                        R.string.knob_style -> LookPart.Knob
                        R.string.own_font_weight, R.string.own_letter_size, R.string.own_lettering, R.string.own_icons, R.string.own_space_name -> LookPart.Letters
                        R.string.own_background, R.string.own_background_fade, R.string.own_gradient_amount, R.string.own_background_plain,
                        R.string.own_background_gradient, R.string.own_background_photo, R.string.scene_gallery, R.string.scene_speed,
                        R.string.scene_strength, R.string.scene_paused, R.string.scene_through_keys -> LookPart.Background
                        R.string.typing_buddies, R.string.buddy_microphone, R.string.buddy_microphone_motion, R.string.buddy_typing_effects -> LookPart.Buddies
                        R.string.phone_style, R.string.phone_palette, R.string.phone_icons, R.string.phone_style_off, R.string.phone_style_frost,
                        R.string.phone_style_porcelain, R.string.phone_style_mist, R.string.phone_uniform_caps, R.string.phone_custom_finish, R.string.phone_compact_row,
                        R.string.phone_equal_slots, R.string.phone_corner_language, R.string.phone_rounded_top, R.string.phone_emoji_search_first -> LookPart.Phone
                        else -> LookPart.Keys
                    }
                    addLabel(context.getString(id), part)
                }
                when (dest) {
                    Page.VoiceModels -> ly.anoma.hex.own.Voices.all(context).forEach { model ->
                        addLabel(model.name)
                        model.speakers.forEach { addLabel(it.name) }
                    }
                    Page.Model -> {
                        ly.anoma.hex.own.Models.all(context).forEach { addLabel(it.name) }
                        if (ly.anoma.hex.own.Ears.offered) addLabel(context.getString(R.string.ears))
                    }
                    Page.Scene -> if (ly.anoma.hex.own.KeyLook(context).editing) addLabel(context.getString(R.string.top_join))
                    Page.Theme -> ly.anoma.hex.own.Themes.all(context).forEach { addLabel(it.name) }
                    Page.Appearance -> {
                        ly.anoma.hex.own.KeyFont.entries.mapNotNull { it.title }.forEach { addLabel(it, LookPart.Fonts) }
                        addLabel(context.getString(R.string.phone_fonts_title),LookPart.Fonts)
                        ly.anoma.hex.own.TypingBuddy.entries.drop(1).forEach { addLabel(context.getString(it.title), LookPart.Buddies) }
                        ly.anoma.hex.own.KnobPalette.entries.drop(1).forEach { addLabel(context.getString(it.title),LookPart.Knob) }
                    }
                    Page.KeyArrangement -> addLabel(context.getString(R.string.own_caps_hint) + " · " + context.getString(R.string.letter_symbols))
                    Page.Fit -> addLabel(context.getString(R.string.fit_page) + " · " + context.getString(R.string.fit_off))
                    Page.Language -> ly.anoma.hex.speech.DictationLanguage.entries.forEach { addLabel(it.label) }
                    Page.Layout -> ly.anoma.hex.speech.Spoken.entries.filterNot { it.labs }.forEach { addLabel(it.label) }
                    else -> Unit
                }
            }
        }.distinct()
    }
    var limit by remember(query) { mutableIntStateOf(24) }
    val spanish=context.resources.configuration.locales[0].language=="es"
    val searchText=if(spanish)settingsSearchFold(query.trim())else query.trim()
    val words = searchText.split(Regex("\\s+")).distinct()
    val fields=remember(index,spanish){index.associateWith{hit->
        listOf(hit.caption,hit.path,hit.description).map{if(spanish)settingsSearchFold(it)else it}
    }}
    val results = index.filter { hit ->
        val (caption,path,description)=fields.getValue(hit)
        (hit.groupTitle || words.any { caption.contains(it, true) || description.contains(it, true) }) &&
            words.all { caption.contains(it, true) || path.contains(it, true) || description.contains(it, true) }
    }.sortedBy { hit -> val caption=fields.getValue(hit)[0];when {
        caption.equals(searchText, true) -> 0
        caption.startsWith(searchText, true) -> 1
        words.any { caption.contains(it, true) } -> 2
        else -> 3
    } }
    if (results.isEmpty()) Label(stringResource(R.string.find_none), muted = true)
    else Card {
        for ((i, hit) in results.take(limit).withIndex()) {
            if (i > 0) Rule()
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                val target = when {
                    hit.page == Page.KeyArrangement && hit.caption.endsWith(context.getString(R.string.letter_symbols)) ->
                        context.getString(R.string.letter_symbols)
                    hit.page == Page.Fit && hit.caption.endsWith(context.getString(R.string.fit_off)) ->
                        context.getString(R.string.fit_manage)
                    else -> hit.caption
                }
                navigate(hit.page, hit.part, target)
            }
                .padding(horizontal = 16.dp, vertical = 11.dp)) {
                Match(hit.caption, words, false)
                if (words.any { hit.description.contains(it, true) && !hit.caption.contains(it, true) })
                    Match(hit.description, words, true)
                if (hit.path.isNotEmpty()) Match(hit.path, words, true)
            }
        }
        if (results.size > limit) { Rule(); Action(stringResource(R.string.more_matches)) { limit += 24 } }
    }
}

private val notes = mapOf(Page.Vocabulary to R.string.vocabulary_note, Page.SettingsFile to R.string.settings_file_note, Page.Changelog to R.string.release_history_summary, Page.Analytics to R.string.analytics_summary, Page.Stats to R.string.stats_intro, Page.Updates to R.string.update_corner, Page.Bar to R.string.top_edit_note, Page.Privacy to R.string.privacy_note, Page.Grammar to R.string.shortcut_grammar, Page.Suggestions to R.string.suggestions_note, Page.NextKey to R.string.next_key_look_note,
    Page.Writing to R.string.settings_model_overview_note, Page.Templates to R.string.shortcut_templates,
    Page.Appearance to R.string.shortcut_appearance, Page.Animations to R.string.shortcut_motion,
    Page.Audio to R.string.shortcut_sounds, Page.Haptics to R.string.shortcut_haptics,
    Page.Typing to R.string.typing_note, Page.Accuracy to R.string.accuracy_summary, Page.Fit to R.string.fit_page_note,
    Page.Packs to R.string.packs_note, Page.Voices to R.string.read_appearance_note, Page.VoiceModels to R.string.voices_note, Page.Learning to R.string.settings_learning_manage_note,
    Page.Recorders to R.string.settings_recorders_note, Page.DictationOutput to R.string.settings_output_note, Page.DictationContext to R.string.settings_context_note,
    Page.RecognitionAdvanced to R.string.settings_recognition_advanced_note, Page.Scene to R.string.settings_voice_appearance_note, Page.FloatingAppearance to R.string.settings_floating_appearance_note,
    Page.KeyArrangement to R.string.settings_keyboard_arrangement_note, Page.Gestures to R.string.gestures_detail,
    Page.Keyboard to R.string.shortcut_keyboard, Page.Editing to R.string.shortcut_edit, Page.Dictation to R.string.shortcut_voice)

private fun labels(dest: Page) = when (dest) {
    Page.Appearance -> ly.anoma.hex.own.Silhouette.entries.map { it.title } + ly.anoma.hex.own.Depth.entries.map { it.title } +
        listOf(R.string.own_corners, R.string.own_round, R.string.own_space_name, R.string.own_background_plain,
        R.string.own_background_gradient, R.string.own_background_photo, R.string.own_background_fade, R.string.own_gradient_amount, R.string.own_letter_size, R.string.own_lettering, R.string.own_icons,
        R.string.own_font, R.string.own_font_weight, R.string.knob_style, R.string.own_key_style, R.string.own_shape, R.string.own_borders, R.string.key_strength, R.string.own_background,
            R.string.scene_gallery, R.string.scene_speed, R.string.scene_strength, R.string.scene_paused, R.string.scene_through_keys, R.string.typing_buddies, R.string.buddy_microphone, R.string.buddy_microphone_motion, R.string.buddy_typing_effects, R.string.phone_style, R.string.phone_palette, R.string.phone_icons, R.string.phone_style_off,
            R.string.phone_style_frost, R.string.phone_style_porcelain, R.string.phone_style_mist, R.string.phone_uniform_caps, R.string.phone_custom_finish,
            R.string.phone_compact_row, R.string.phone_equal_slots, R.string.phone_corner_language, R.string.phone_rounded_top, R.string.phone_emoji_search_first)
    Page.Keyboard -> listOf(R.string.number_row, R.string.own_second, R.string.settings_keyboard_layout, R.string.settings_keyboard_height)
    Page.KeyArrangement -> ly.anoma.hex.own.VoiceKey.entries.map { it.title } +
        listOf(R.string.split_unfolded, R.string.local_currency, R.string.own_side_key, R.string.honey_grid, R.string.own_voice_key,
        R.string.letter_symbols, R.string.own_one_handed)
    Page.Typing -> listOf(R.string.settings_autocorrect, R.string.own_sentence_check, R.string.notice_bar, R.string.settings_auto_capitalisation,
        R.string.marks_take_fix_space, R.string.marks_keep_space, R.string.closing_quote_takes_space, R.string.smart_quotes)
    Page.Accuracy -> listOf(R.string.settings_spatial, R.string.adaptive_touch, R.string.fast_taps, R.string.letter_spaces, R.string.shifted_words)
    Page.Fit -> listOf(R.string.thumb_title, R.string.fit_adjust, R.string.fit_manage, R.string.fit_start, R.string.fit_check, R.string.fit_improve)
    Page.Vocabulary -> listOf(R.string.dictation_vocabulary, R.string.learn_fixes, R.string.learn_words, R.string.own_habits, R.string.imported_words)
    Page.Learning -> listOf(R.string.learning_title,R.string.own_habits_forget, R.string.fit_reset_centres, R.string.forget_gain, R.string.fit_reset_refinement,
        R.string.learn_fixes_delete)
    Page.BarTools -> listOf(R.string.own_edit_order,R.string.settings_bar_tools) + ly.anoma.hex.own.BarTool.entries.map { it.title }
    Page.Bar -> listOf(R.string.own_shoulders, R.string.clipboard_keys, R.string.tools_between_words, R.string.keyboard_tools, R.string.hex_key_left, R.string.volume_in_menu)
    Page.Clipboard -> listOf(R.string.clipboard_history, R.string.offer_copied, R.string.own_pictures, R.string.password_manager_suggestions)
    Page.Privacy -> listOf(R.string.own_private)
    Page.Holds -> ly.anoma.hex.keyboard.HoldSpace.entries.map { it.label }
    Page.HoldDelays -> listOf(R.string.hold_delay_very_short, R.string.hold_delay_short, R.string.hold_delay_default,
        R.string.hold_delay_long, R.string.hold_delay_custom)
    Page.HardwareShortcuts -> listOf(R.string.hardware_shortcut_ctrl_space, R.string.hardware_shortcut_ctrl_shift_space,
        R.string.hardware_shortcut_shift_space, R.string.hardware_shortcut_off)
    Page.Sounds -> ly.anoma.hex.speech.SoundSet.entries.map { it.label }
    Page.Tonette -> listOf(R.string.tonette_presets, R.string.tonette_assign, R.string.tonette_search)
    Page.SettingsFile -> listOf(R.string.settings_file_open, R.string.settings_file_paste, R.string.settings_file_guide)
    Page.Backup -> listOf(R.string.own_backup_save, R.string.own_backup_open)
    Page.Templates -> listOf(R.string.template_new, R.string.template_default, R.string.template_saved, R.string.template_restore)
    Page.Live -> listOf(R.string.preview_expand, R.string.own_live_cursor, R.string.own_cursor_opacity,
        R.string.own_live_style, R.string.own_edit_position, R.string.own_live_size, R.string.own_motion_speed,
        R.string.own_live_fade, R.string.own_live_tint, R.string.own_live_step, R.string.own_live_glow, R.string.own_live_stay)
    Page.Phrases -> listOf(R.string.preview_expand, R.string.own_phrase_length,
        R.string.own_phrase_confidence, R.string.ghost_engine, R.string.accept_space, R.string.own_phrase_on, R.string.pause_offers, R.string.sentence_offers, R.string.hint_space_title, R.string.ghost_local, R.string.ghost_classic, R.string.own_cursor_opacity, R.string.own_phrase_pause)
    Page.Layout -> listOf(R.string.swiftkey_layout, R.string.compact_german, R.string.hungarian_qwerty, R.string.arabic_layout, R.string.korean_layout)
    Page.Gestures -> listOf(R.string.settings_swipe, R.string.slide_delete, R.string.slide_word_snap, R.string.slide_delete_step, R.string.swipe_clear, R.string.cursor_ruler, R.string.cursor_ruler_step, R.string.delete_words, R.string.delete_words_delay, R.string.delete_words_speedup,
        R.string.own_hardware_full, R.string.hardware_keyboard, R.string.hardware_shortcut_hold, R.string.hold_space, R.string.swipe_delete_letters)
    Page.VoiceBehavior -> listOf(R.string.quick_dictation,R.string.speech_recognizer,R.string.recent_languages_first, R.string.voice_only_mode, R.string.voice_bar_on_switch, R.string.voice_bar_first, R.string.voice_bar_from_menu, R.string.voice_bar_editing, R.string.voice_bar_tools, R.string.voice_bar_words, R.string.speech_requests)
    Page.Writing -> listOf(R.string.own_writing,R.string.models_nano, R.string.own_nano, R.string.nano_check_again)
    Page.PredictionModel -> listOf(R.string.models_words, R.string.use_prediction)
    Page.GrammarModel -> ly.anoma.hex.own.Writer.entries.map { it.title }
    Page.RewriteModel -> listOf(R.string.rewrite_mine_title) + ly.anoma.hex.own.Writer.entries.filterNot { it.grammarOnly }.map { it.title }
    Page.Grammar -> listOf(R.string.spelling_on, R.string.spelling_mixups, R.string.spelling_everywhere, R.string.spelling_ask,
        R.string.spelling_automatic, R.string.grammar_mark, R.string.grammar_hints, R.string.grammar_auto, R.string.grammar_pace,
        R.string.rule_demo, R.string.grammar_deeper) + ly.anoma.hex.own.GrammarSettings.groups.keys +
        ly.anoma.hex.own.GrammarSettings.groups.values.flatten()
    Page.Suggestions -> listOf(R.string.settings_swear_words, R.string.next_key, R.string.next_key_look, R.string.emoji_suggestions, R.string.emoji_search, R.string.emoji_favourites)
    Page.NextKey -> listOf(R.string.next_key_look, R.string.next_key_shape, R.string.next_key_color, R.string.next_key_animation, R.string.next_key_strength, R.string.next_key_pose_outline, R.string.next_key_pose_tint, R.string.next_key_pose_underline, R.string.next_key_pose_corners)
    Page.Scene -> ly.anoma.hex.own.Scene.entries.map { it.title } + listOf(R.string.own_scene,R.string.settings_voice_appearance,R.string.voice_scenes, R.string.voice_scene_controls,
        R.string.own_motion_speed, R.string.own_scene_accent, R.string.own_scene_gain,
        R.string.own_scene_scale, R.string.own_scene_decay, R.string.own_scene_mirror, R.string.own_live, R.string.voice_standard,
        R.string.voice_compact, R.string.voice_layout, R.string.voice_expanded,R.string.compact_words_title,R.string.compact_words_size,R.string.compact_words_font,R.string.compact_words_weight,R.string.compact_words_color,R.string.compact_words_opacity,R.string.compact_words_align,R.string.compact_words_motion)
    Page.FloatingAppearance -> listOf(R.string.floating_dictation, R.string.floating_size, R.string.floating_width, R.string.floating_opacity, R.string.floating_reset_position,R.string.floating_rail_height,R.string.floating_rail_text,
        R.string.floating_rail_shape,R.string.floating_rail_transition,R.string.floating_rail_position,R.string.floating_controls_shape,R.string.idle_floaty,R.string.idle_floaty_size,R.string.idle_floaty_delay,R.string.compact_words_title,R.string.compact_words_size,R.string.compact_words_font,R.string.compact_words_weight,R.string.compact_words_color,R.string.compact_words_opacity,R.string.compact_words_align,R.string.compact_words_motion)
    Page.Motion -> listOf(R.string.press_presets) + ly.anoma.hex.own.PressPreset.entries.map { it.title } + ly.anoma.hex.own.Motion.entries.map { it.title } + ly.anoma.hex.own.Press.entries.map { it.title } +
        ly.anoma.hex.own.Trail.entries.map { it.title } + listOf(R.string.own_press, R.string.own_trail, R.string.settings_popups, R.string.popup_options,
        R.string.own_motion_speed, R.string.own_motion_strength, R.string.effect_pressed, R.string.own_motion_size, R.string.own_release,
        R.string.own_motion_stay, R.string.own_trail_width, R.string.own_trail_length, R.string.own_trail_fade)
    Page.Anywhere -> listOf(R.string.anywhere_show,R.string.anywhere_hide,R.string.anywhere_tile,R.string.anywhere_shortcuts,R.string.anywhere_size,R.string.floating_opacity,R.string.anywhere_reset_position,R.string.idle_floaty,R.string.idle_floaty_size,R.string.idle_floaty_delay)
    Page.Dictation -> listOf(R.string.settings_translate, R.string.listen_for_language, R.string.settings_style, R.string.settings_dictation_language)
    Page.DictationOutput -> listOf(R.string.settings_style,R.string.voice_edit,R.string.settings_clean,R.string.dictation_lowercase,R.string.dictation_format_lists,R.string.dictation_end_with_period,R.string.dictation_spoken_punctuation,R.string.signature,R.string.signature_same_line)
    Page.DictationContext -> listOf(R.string.field_words,R.string.own_screen)
    Page.VoiceModels -> listOf(R.string.settings_voice_language,R.string.settings_voice_current,R.string.voices_phone,R.string.voices_try)
    Page.Voices -> listOf(R.string.read_appearance_title,R.string.read_motion,R.string.read_rail_shape,R.string.read_text_size,R.string.read_progress_color,R.string.read_appearance_note,R.string.read_models)
    Page.DictationProcess -> listOf(R.string.post_enable,R.string.post_modes,R.string.post_model,R.string.post_steps,R.string.post_default,R.string.post_app,R.string.post_deadline,R.string.post_minimum)
    Page.Recorders -> listOf(R.string.recording_compact_width,R.string.recording_compact_opacity,R.string.annotate_start_microphone,
        R.string.annotate_temporary_link,R.string.annotate_upload_credential,R.string.annotate_invitation,R.string.annotate_auto_upload,R.string.annotate_link_expiry)
    Page.RecognitionAdvanced -> listOf(R.string.pick_model,R.string.fast_english)
    Page.Haptics -> listOf(R.string.settings_haptics, R.string.key_vibration, R.string.hold_click, R.string.slide_ticks,
        R.string.tap_press, R.string.tap_release, R.string.tap_start, R.string.tap_end, R.string.tap_word, R.string.tap_mute)
    Page.Audio -> listOf(R.string.silent_keys, R.string.dictation_sounds, R.string.key_click_volume)
    Page.SoundMix -> ly.anoma.hex.own.Tonette.keys.values.toList() + ly.anoma.hex.own.Tonette.cues.values + listOf(R.string.own_sounds, R.string.own_mix_restore, R.string.own_pitch, R.string.own_variation, R.string.own_mix)
    Page.Labs -> listOf(R.string.test_keyboard_on_home)
    Page.Updates -> ly.anoma.hex.updates.Updates.keywords + listOf(R.string.update_corner, R.string.dot_right, R.string.dot_left, R.string.dot_none)
    Page.Stats -> listOf(R.string.stats_enable,R.string.stats_words,R.string.stats_correction,R.string.stats_activity,R.string.stats_dictation,R.string.stats_top_words,R.string.stats_changed_spelling,R.string.stats_export)
    Page.Analytics -> listOf(R.string.share_analytics, R.string.trace_name, R.string.log_speed, R.string.trace_preview, R.string.trace_clear, R.string.copy_log, R.string.erase_log)
    Page.Editing -> listOf(R.string.own_edit_height, R.string.own_edit_order, R.string.own_edit_repeat,R.string.own_edit_lookup)
    Page.Height -> listOf(R.string.custom_height) + ly.anoma.hex.keyboard.KeyboardHeight.entries.map { it.label }
    Page.KeyColors -> ly.anoma.hex.keyboard.KeyColor.entries.map { it.label }
    Page.Styles -> ly.anoma.hex.speech.Style.entries.map { it.label }
    Page.Dictionary -> listOf(R.string.own_dictionary_add, R.string.own_unwanted)
    Page.Theme -> listOf(R.string.key_colors,R.string.theme_options,R.string.own_paint,R.string.key_color)
    Page.Paint -> listOf(R.string.own_paint_tint, R.string.own_paint_vivid, R.string.own_paint_reset)
    Page.Words -> ly.anoma.hex.own.WordMove.entries.map { it.title } + listOf(R.string.own_motion_speed,
        R.string.own_incoming, R.string.own_word_curve, R.string.own_word_direction, R.string.own_word_exit,
        R.string.own_word_fade_length, R.string.own_word_distance, R.string.own_word_stagger, R.string.own_word_zoom_amount,
        R.string.own_word_exit_duration, R.string.own_word_glide_time, R.string.own_word_pause, R.string.own_word_glide, R.string.own_word_wait)
    else -> emptyList()
}
