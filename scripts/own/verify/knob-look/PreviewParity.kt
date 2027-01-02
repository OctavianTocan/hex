package ly.anoma.hex.verify

import ly.anoma.hex.own.*

/** Calls the same compiled availability and scene-ink decisions consumed
 * by real settings/live backdrop and the settings picture. */
internal object KnobPreviewParity {
    @JvmStatic fun main(args:Array<String>){
        val flags=listOf(false,true)
        var controls=0
        for(uniform in flags)for(legacy in flags)for(savedRound in flags)for(icons in Icons.entries)
            for(roundedTop in flags)for(customFinish in flags)for(active in flags){
                val phone=PhoneControlAvailability(uniform,legacy,savedRound,icons,roundedTop,customFinish)
                val available=KnobAvailability(active,phone)
                check(if(active)!available.capStyle&&!available.finish&&!available.customPhoneFinish&&!available.sceneThrough else
                    available.capStyle==phone.capStyle&&available.finish==phone.finish&&available.customPhoneFinish==uniform&&available.sceneThrough)
                check(available.actionRounding==if(active)legacy&&icons==Icons.Google else phone.actionRounding)
                // Existing icon/shoulder availability remains independent.
                check(phone.baseIcons==(!uniform||legacy&&savedRound));check(phone.shoulders==!roundedTop)
                controls++
            }
        var sceneCases=0;var negative=0;var minimum=100.0
        for(p in KnobPalette.entries){
            val colors=p.colors
            for(ordinary in listOf(0xff14170d.toInt(),0xfff0f3f5.toInt(),0xffefb739.toInt())){
                if(colors==null){check(knobSceneInk(null,ordinary)==ordinary);sceneCases++;continue}
                val ink=knobSceneInk(colors,ordinary)
                check(ink==colors.rail.ink)
                minimum=minOf(minimum,SceneContrast.contrast(ink,colors.rail.keyboard))
                for(scene in BackgroundScene.entries.drop(1)){
                    val wanted=intArrayOf(scene.first,scene.second,colors.rail.accent)
                    val actual=SceneContrast.palette(colors.rail.keyboard,ink,wanted,88)
                    val preview=SceneContrast.palette(colors.rail.keyboard,knobSceneInk(colors,colors.ink),wanted,88)
                    check(actual.contentEquals(preview))
                    if(!SceneContrast.palette(colors.rail.keyboard,colors.ink,wanted,88).contentEquals(actual))negative++
                    sceneCases++
                }
            }
        }
        check(negative>0&&minimum>=4.5)
        println("Actual compiled control availability $controls combinations, scene palette parity $sceneCases cases, $negative cap-ink mismatch negatives, minimum rail contrast ${"%.3f".format(java.util.Locale.ROOT,minimum)}:1. Existing preferences/schema unchanged; no Android pixel or physical-device claim.")
    }
}
