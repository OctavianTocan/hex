package ly.anoma.hex.own

import ly.anoma.hex.R
import kotlin.math.*

/** Independent choices: a menu's geometry never changes capture permissions. */
internal enum class AnywhereMenuStyle(val title:Int,val note:Int){
    Bloom(R.string.anywhere_style_bloom,R.string.anywhere_style_bloom_note),
    Arc(R.string.anywhere_style_arc,R.string.anywhere_style_arc_note),
    Dial(R.string.anywhere_style_dial,R.string.anywhere_style_dial_note);
}
internal enum class AnywhereHoldStyle(val title:Int,val note:Int){
    Move(R.string.anywhere_hold_move,R.string.anywhere_hold_move_note),
    QuickSelect(R.string.anywhere_hold_select,R.string.anywhere_hold_select_note);
    fun marks(expanded:Boolean)=expanded||this==QuickSelect
}

/** Distinct original motion treatments inspired by the documented interactions.
 * Timings are our own, not a reconstruction of another app's footage. The
 * effect curve stays bounded while spatial overshoot only affects appearance. */
internal enum class AnywhereMotionStyle(val title:Int,val note:Int,val openMs:Long,val closeMs:Long,val selectMs:Long,
                                        val stagger:Float,val scaleFrom:Float,val rotation:Float,val connected:Boolean){
    Expressive(R.string.anywhere_motion_expressive,R.string.anywhere_motion_expressive_note,320,195,145,.025f,.85f,1f,true),
    Swift(R.string.anywhere_motion_swift,R.string.anywhere_motion_swift_note,220,145,95,.015f,.90f,.25f,false),
    Cascade(R.string.anywhere_motion_cascade,R.string.anywhere_motion_cascade_note,360,235,155,.085f,.75f,.45f,true),
    Elastic(R.string.anywhere_motion_elastic,R.string.anywhere_motion_elastic_note,420,245,190,.04f,.78f,1.35f,true),
    Fade(R.string.anywhere_motion_fade,R.string.anywhere_motion_fade_note,180,145,100,0f,1f,0f,false);
    private fun fraction(elapsed:Float,duration:Long)=(elapsed*1000f/duration).coerceIn(0f,1f)
    fun spatial(elapsed:Float,duration:Long):Float {
        val t=fraction(elapsed,duration)
        if(t>=1f)return 1f
        return when(this){
            Expressive->AnywhereMotion.spatial(elapsed)
            Swift->1f-(1f-t).pow(3f)
            Cascade->AnywhereMotion.smooth(t)
            Elastic->{val k=elapsed.coerceAtLeast(0f).toDouble();(1-exp(-11*k)*(cos(23*k)+11.0/23.0*sin(23*k))).toFloat().coerceIn(0f,1.13f)}
            Fade->if(t>0f)1f else 0f
        }
    }
    fun effect(elapsed:Float,duration:Long):Float {
        val t=fraction(elapsed,duration)
        if(t>=1f)return 1f
        return when(this){
            Expressive->AnywhereMotion.effects(elapsed)
            Swift->1f-(1f-t).pow(3f)
            Cascade->AnywhereMotion.smooth(t)
            Elastic->1f-(1f-t).pow(4f)
            Fade->AnywhereMotion.smooth(t)
        }.coerceIn(0f,1f)
    }
}

/** Optional individual motion overrides, with the original coherent profile
 * as the default. A closing choice and selection feedback need not match. */
internal enum class AnywhereMotionOverride(val profile:AnywhereMotionStyle?,val title:Int){
    Follow(null,R.string.anywhere_motion_follow),
    Expressive(AnywhereMotionStyle.Expressive,R.string.anywhere_motion_expressive),
    Swift(AnywhereMotionStyle.Swift,R.string.anywhere_motion_swift),
    Cascade(AnywhereMotionStyle.Cascade,R.string.anywhere_motion_cascade),
    Elastic(AnywhereMotionStyle.Elastic,R.string.anywhere_motion_elastic),
    Fade(AnywhereMotionStyle.Fade,R.string.anywhere_motion_fade);
}
internal enum class AnywhereMorphStyle(val title:Int,val rotation:Float?){
    Follow(R.string.anywhere_motion_follow,null),
    Crossfade(R.string.anywhere_morph_crossfade,0f),
    Turn(R.string.anywhere_morph_turn,.75f),
    Spring(R.string.anywhere_morph_spring,1.35f);
}
