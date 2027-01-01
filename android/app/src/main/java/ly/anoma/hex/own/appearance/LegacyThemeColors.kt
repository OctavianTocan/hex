package ly.anoma.hex.own

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.R

/** Android 10 has no supported resource-table loader. Resolve H4X's own palette roles directly in its
 * programmatic keyboard and Compose UI. Other Android resources and the original XML fallback are unchanged. */
internal object LegacyThemeColors {
    private var day:Palette?=null
    private var night:Palette?=null
    private var borders=true
    fun put(theme:Theme?,shade:Shade,borders:Boolean) {
        day=if(shade==Shade.Dark)theme?.night else theme?.day
        night=if(shade==Shade.Light)theme?.day else theme?.night
        this.borders=borders
    }
    private fun palette(c:Context)=if(c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES)night else day
    fun light(c:Context)=palette(c)?.light
    fun color(c:Context,id:Int):Int? {
        val p=palette(c)?:return null
        return when(id){
            R.color.page->p.page;R.color.sheet->p.sheet;R.color.ink->p.ink;R.color.quiet->p.quiet;R.color.rule->p.rule
            R.color.keyboard->if(borders)p.keyboard else p.bare;R.color.key->p.key;R.color.modifier->p.modifier
            R.color.pressed->p.pressed;R.color.accent->p.accent;R.color.accent_ink->p.accentInk
            R.color.emoji_pressed->p.ink and 0xffffff or 0x38000000
            else->null
        }
    }
}
internal fun Context.hexColor(id:Int):Int = if(Build.VERSION.SDK_INT>=30)getColor(id) else LegacyThemeColors.color(this,id)?:getColor(id)
internal fun Context.hexLightBars():Boolean=if(Build.VERSION.SDK_INT>=30)resources.getBoolean(R.bool.light_bars) else LegacyThemeColors.light(this)?:resources.getBoolean(R.bool.light_bars)
@Composable internal fun hexColorResource(id:Int):Color {
    if(Build.VERSION.SDK_INT>=30)return androidx.compose.ui.res.colorResource(id)
    Themes.changes // The chosen palette can change while this screen is visible.
    return Color(LocalContext.current.hexColor(id))
}
@Composable internal fun hexBooleanResource(id:Int):Boolean {
    if(Build.VERSION.SDK_INT>=30||id!=R.bool.light_bars)return androidx.compose.ui.res.booleanResource(id)
    Themes.changes
    return LocalContext.current.hexLightBars()
}
