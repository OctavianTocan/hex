package ly.anoma.hex

import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.HoldSpace
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.speech.Style

internal enum class Page(val title: Int) {
    SystemSettings(R.string.home_keyboard_settings), Setup(R.string.home_run_setup),
    Analytics(R.string.analytics_title), Stats(R.string.stats_title), Updates(R.string.app_updates_title), Changelog(R.string.release_history),
    Tonette(R.string.tonette), Templates(R.string.templates), Grammar(R.string.grammar), Suggestions(R.string.suggestions_home), NextKey(R.string.next_key_look),
    Typing(R.string.typing_title), Accuracy(R.string.accuracy_group), Fit(R.string.fit_page), Learning(R.string.settings_learning_manage),
    Vocabulary(R.string.vocabulary_title),
    Home(R.string.app_name),
    Appearance(R.string.own_appearance),
    Theme(R.string.own_theme),
    Paint(R.string.own_paint),
    Motion(R.string.own_motion),
    Scene(R.string.settings_voice_appearance), FloatingAppearance(R.string.settings_floating_appearance),
    Words(R.string.own_suggestions_title),
    Bar(R.string.own_bar), BarTools(R.string.settings_bar_tools),
    Dictionary(R.string.own_dictionary),
    Writing(R.string.settings_model_overview),
    Crashes(R.string.own_crash),
    Backup(R.string.own_backup),
    SettingsFile(R.string.settings_file),
    Model(R.string.own_model),
    Dictation(R.string.settings_dictation), DictationProcess(R.string.post_title), Anywhere(R.string.anywhere_title),
    DictationOutput(R.string.settings_output), DictationContext(R.string.settings_context), RecognitionAdvanced(R.string.settings_recognition_advanced), Recorders(R.string.settings_recorders),
    Keyboard(R.string.settings_keyboard), KeyArrangement(R.string.settings_keyboard_arrangement),
    Privacy(R.string.settings_privacy),
    Labs(R.string.settings_labs), Animations(R.string.own_animations), Audio(R.string.own_audio), Haptics(R.string.own_vibration),
    Language(R.string.settings_dictation_language),
    Layout(R.string.settings_keyboard_layout),
    Height(R.string.settings_keyboard_height),
    Styles(R.string.settings_style),
    Policy(R.string.settings_privacy_policy), Licences(R.string.settings_licences), Licence(R.string.settings_licences),
    Feedback(R.string.feedback_send_feedback), Diagnostics(R.string.diagnostics),
    Replacements(R.string.words_replacements), Packs(R.string.packs), WordsFile(R.string.words_file), KeyColors(R.string.key_color),
    HoldDelays(R.string.hold_delay), Holds(R.string.hold_space), Sounds(R.string.dictation_sound),
    Editing(R.string.own_editing_row), Live(R.string.own_live_style), Phrases(R.string.own_phrase_title),
    Clipboard(R.string.keyboard_menu_clipboard), Gestures(R.string.gestures_title), VoiceBehavior(R.string.voice_behavior),
    SoundPacks(R.string.sound_pack), PredictionModel(R.string.models_predict), GrammarModel(R.string.grammar_model_title),
    RewriteModel(R.string.rewrite_model_title), SoundMix(R.string.sound_mix_title), Voices(R.string.read_aloud), VoiceModels(R.string.read_models),
    HardwareShortcuts(R.string.hardware_shortcut);
    val parent get() = when (this) {
        Diagnostics -> Labs
        KeyColors -> Theme
        Holds, HardwareShortcuts -> Gestures
        Phrases, NextKey -> Suggestions
        Clipboard -> Privacy
        VoiceBehavior, DictationProcess, DictationOutput, DictationContext, Scene, FloatingAppearance, Language -> Dictation
        RecognitionAdvanced -> Model
        Styles -> DictationOutput
        Tonette, SoundMix, SoundPacks -> Audio
        Sounds -> SoundMix
        Model, PredictionModel, GrammarModel, RewriteModel, VoiceModels -> Writing
        Words, Motion -> Animations
        Editing, BarTools -> Bar
        Live -> Scene
        Dictionary, Replacements, Packs, WordsFile, Learning -> Vocabulary
        Layout, Height, KeyArrangement -> Keyboard
        HoldDelays -> Gestures
        Theme -> Appearance
        Paint -> Theme
        Policy, Licences -> Privacy
        Licence -> Licences
        else -> Home
    }
}

/** One source of truth for the six familiar groups and the search breadcrumbs. A cross-link
 * opens its real Page without duplicating any setting; Back still restores the actual origin. */
internal data class SettingsGroup(val title:Int,val pages:List<Page>,val summary:Int)
internal fun settingsGroups(own:Boolean,feedback:Boolean)=listOf(
    SettingsGroup(R.string.group_keys, listOf(Page.Keyboard,Page.Bar,Page.Dictation,Page.Voices,Page.Recorders,Page.Anywhere),R.string.settings_layout_summary),
    SettingsGroup(R.string.group_typing, listOf(Page.Typing,Page.Suggestions,Page.Accuracy,Page.Fit,Page.Gestures),R.string.settings_typing_summary),
    SettingsGroup(R.string.group_write, listOf(Page.Grammar,Page.Writing),R.string.settings_writing_summary),
    SettingsGroup(R.string.group_device, listOf(Page.Appearance,Page.Animations,Page.Audio,Page.Haptics,Page.Templates),R.string.settings_personal_summary),
    SettingsGroup(R.string.group_data, listOf(Page.Privacy,Page.Stats,Page.Analytics,Page.SettingsFile,Page.Backup,Page.Crashes),R.string.settings_data_summary),
    SettingsGroup(R.string.advanced_group, buildList {
        if(own)add(Page.Updates)
        add(Page.Changelog);add(Page.Labs);add(Page.SystemSettings);add(Page.Setup)
        if(feedback)add(Page.Feedback)
    },R.string.settings_app_summary),
)

/** A dictation style's name, in the app and the keyboard's menu. */
internal val Style.label get() = when (this) {
    Style.Polished -> R.string.style_polished
    Style.Casual -> R.string.style_casual
    Style.Notes -> R.string.style_notes
    Style.Verbatim -> R.string.style_verbatim
}

/** A Settings › Keyboard › Height step's name, as Gboard names its keyboard heights. */
internal val KeyboardHeight.label get() = when (this) {
    KeyboardHeight.ExtraShort -> R.string.keyboard_height_extra_short
    KeyboardHeight.Short -> R.string.keyboard_height_short
    KeyboardHeight.MidShort -> R.string.keyboard_height_mid_short
    KeyboardHeight.Normal -> R.string.keyboard_height_normal
    KeyboardHeight.MidTall -> R.string.keyboard_height_mid_tall
    KeyboardHeight.Tall -> R.string.keyboard_height_tall
    KeyboardHeight.ExtraTall -> R.string.keyboard_height_extra_tall
}

/** A Labs › Keyboard › Hold delay step's name. */
internal val HoldDelay.label get() = when (this) {
    HoldDelay.VeryShort -> R.string.hold_delay_very_short
    HoldDelay.Short -> R.string.hold_delay_short
    HoldDelay.Default -> R.string.hold_delay_default
    HoldDelay.Long -> R.string.hold_delay_long
    HoldDelay.Custom -> R.string.hold_delay_custom
}

/** A Labs › Keyboard › Hold space choice's name. */
internal val HoldSpace.label get() = when (this) {
    HoldSpace.Languages -> R.string.hold_space_languages
    HoldSpace.Cursor -> R.string.hold_space_cursor_choice
    HoldSpace.Dictation -> R.string.hold_space_dictation
}

/** A Labs › Keyboard › Hold space choice's line under its name. */
internal val HoldSpace.detail get() = when (this) {
    HoldSpace.Languages -> R.string.hold_space_languages_detail
    HoldSpace.Cursor -> R.string.hold_space_cursor_detail_choice
    HoldSpace.Dictation -> R.string.hold_space_dictation_detail
}
