package ly.anoma.hex.own

import android.content.Context
import android.graphics.Color
import ly.anoma.hex.R

/** Optional, keyboard-local palettes. No wallpaper sampling or host-window access; the frost is painted here. */
internal enum class PhonePalette(val title: Int, private val day: Palette?, private val night: Palette?) {
    Off(R.string.phone_style_off,null,null),
    Frost(R.string.phone_style_frost, palette(0xE2DFDA,0xFAF8F5,0x262420,0x655F57,0xBDB7AE,0xD4D4D9,0x145EC7),
        palette(0x292824,0x45443F,0xF9F7F1,0xD3CBC0,0x5D5950,0x5A5853,0x1765D5)),
    Porcelain(R.string.phone_style_porcelain, palette(0xDADDE2,0xF9FAFC,0x23252B,0x59606B,0xADB3BF,0xD6DAE1,0x175FC7),
        palette(0x25272B,0x42464E,0xF8F9FC,0xCDD3DE,0x565D68,0x555C68,0x1765D5)),
    Mist(R.string.phone_style_mist, palette(0xC8D9E5,0xEDF6FB,0x202B36,0x4C647B,0x99AFBF,0xC4D9E8,0x1B60C6),
        palette(0x233541,0x3D5362,0xF0F7FE,0xC0D4E5,0x576F80,0x4B6577,0x1765D5));

    fun colors(dark: Boolean) = if (dark) night else day
    fun colors(context: Context) = colors(!context.hexLightBars())
    companion object {
        fun read(name: String?) = entries.firstOrNull { it.name == name } ?: Off
    }
}
private fun palette(base: Int, cap: Int, ink: Int, quiet: Int, rule: Int, pressed: Int, action: Int): Palette {
    fun rgb(color: Int) = color or Color.BLACK
    return Palette(rgb(base),rgb(cap),rgb(ink),rgb(quiet),rgb(rule),rgb(base),rgb(cap),rgb(cap),rgb(pressed),rgb(action),Color.WHITE)
}
internal object PhoneLook {
    /** The new mechanical palette is local to the keyboard, never Anywhere/floating recording or app settings. */
    fun keyboardColor(context:Context,id:Int):Int = KeyLook(context).knobPalette.colors?.rail?.let{color(context,id,it)}?:color(context,id)
    fun color(context: Context, id: Int): Int {
        val palette = KeyLook(context).phonePalette.colors(context) ?: return context.hexColor(id)
        return color(context,id,palette)
    }
    private fun color(context:Context,id:Int,palette:Palette):Int {
        return when(id) {
            R.color.keyboard, R.color.page -> palette.keyboard
            R.color.sheet -> palette.sheet
            R.color.key -> palette.key
            R.color.modifier -> palette.modifier
            R.color.ink -> palette.ink
            R.color.quiet -> palette.quiet
            R.color.rule -> palette.rule
            R.color.pressed -> palette.pressed
            R.color.accent -> palette.accent
            R.color.accent_ink -> palette.accentInk
            R.color.emoji_pressed -> palette.pressed
            else -> context.hexColor(id)
        }
    }
    fun compact(look: KeyLook, page: ly.anoma.hex.keyboard.KeyboardPage, plain: Boolean = true) =
        look.phoneCompactRow && plain && !page.symbols && !page.swiftKey && page.pad == null &&
            !look.honeycomb && page.kind == ly.anoma.hex.keyboard.FieldKind.Text && look.voiceKey == VoiceKey.None &&
            look.sideKey in listOf(SideKey.Emoji, SideKey.Comma)
}

internal data class PhoneSample(val palette:PhonePalette=PhonePalette.Off,val uniform:Boolean=false,val compactRow:Boolean=false,
    val equalSlots:Boolean=false,val cornerLanguage:Boolean=false,val roundedTop:Boolean=false,val emojiSearchFirst:Boolean=false,val icons:Boolean=false,val customFinish:Boolean=false) {
    companion object {
        fun from(look:KeyLook)=PhoneSample(look.phonePalette,look.phoneUniformCaps,look.phoneCompactRow,look.phoneEqualSlots,
            look.phoneCornerLanguage,look.phoneRoundedTop,look.phoneEmojiSearchFirst,look.phoneIcons,look.phoneCustomFinish)
    }
}

/** Settings availability follows the existing effective rendering, not the mere selection of any phone option.
 * Old inferred fonts and the separate editing keyboard still have readers of some saved choices. */
internal data class PhoneControlAvailability(
    val uniform:Boolean, val legacyFont:Boolean, val savedRound:Boolean, val savedIcons:Icons, val roundedTop:Boolean,val customFinish:Boolean=false
) {
    val capStyle get() = !uniform
    val finish get() = !uniform||customFinish
    val actionRounding get() = !uniform || (legacyFont && savedIcons == Icons.Google)
    val baseIcons get() = !uniform || (legacyFont && savedRound)
    val shoulders get() = !roundedTop

    companion object {
        fun from(look:KeyLook) = PhoneControlAvailability(look.phoneUniformCaps,look.legacyFontUsesStyle,look.round,look.icons,look.phoneRoundedTop,look.uniformCustomFinish)
    }
}
