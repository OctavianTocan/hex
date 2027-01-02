package ly.anoma.hex.own

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ly.anoma.hex.R
import ly.anoma.hex.Card
import ly.anoma.hex.Label
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle

/** Each part is independent, so selecting a palette doesn't reset an existing H4X theme, font or layout. */
@Composable internal fun PhoneSettings(look:KeyLook, sample:PhoneSample) {
    val mechanical=look.knobPalette!=KnobPalette.Off
    val available=KnobAvailability(mechanical,PhoneControlAvailability.from(look))
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Label(stringResource(R.string.phone_style_note),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
        ly.anoma.hex.SettingsSection(stringResource(R.string.phone_palette))
        Choice(PhonePalette.entries.map { it.title },sample.palette.ordinal) { look.phonePalette=PhonePalette.entries[it] }
        if(sample.palette!=PhonePalette.Off)Label(stringResource(R.string.phone_palette_overrides_theme),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
        ly.anoma.hex.SettingsSection(stringResource(R.string.settings_group_key_look))
        Card {
            Toggle(stringResource(R.string.phone_uniform_caps),stringResource(R.string.phone_uniform_caps_note),sample.uniform,default=false) { look.phoneUniformCaps=it }
            Rule()
            ly.anoma.hex.Available(!mechanical,stringResource(R.string.knob_saved_finish)){
                Toggle(stringResource(R.string.phone_custom_finish),stringResource(R.string.phone_custom_finish_note),sample.customFinish,
                    enabled=available.customPhoneFinish,default=false){look.phoneCustomFinish=it}
            }
            Rule();Toggle(stringResource(R.string.phone_icons),stringResource(R.string.phone_icons_note),sample.icons,default=false) { look.phoneIcons=it }
        }
        if(sample.uniform)Label(stringResource(if(mechanical)R.string.knob_saved_finish else if(sample.customFinish)R.string.phone_custom_finish_active else R.string.phone_uniform_saved_note),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
        ly.anoma.hex.SettingsSection(stringResource(R.string.settings_group_bar_look))
        Card {
            Toggle(stringResource(R.string.phone_compact_row),stringResource(R.string.phone_compact_row_note),sample.compactRow,default=false) { look.phoneCompactRow=it }
            Rule();Toggle(stringResource(R.string.phone_equal_slots),stringResource(R.string.phone_equal_slots_note),sample.equalSlots,default=false) { look.phoneEqualSlots=it }
            Rule();Toggle(stringResource(R.string.phone_corner_language),stringResource(R.string.phone_corner_language_note),sample.cornerLanguage,default=false) { look.phoneCornerLanguage=it }
            Rule();Toggle(stringResource(R.string.phone_rounded_top),stringResource(R.string.phone_rounded_top_note),sample.roundedTop,default=false) { look.phoneRoundedTop=it }
        }
        ly.anoma.hex.SettingsSection(stringResource(R.string.settings_group_emoji))
        Card {
            Toggle(stringResource(R.string.phone_emoji_search_first),stringResource(R.string.phone_emoji_search_first_note),sample.emojiSearchFirst,default=false) { look.phoneEmojiSearchFirst=it }
        }
    }
}
