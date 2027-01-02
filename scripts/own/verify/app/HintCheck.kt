package ly.anoma.hex.verify

import androidx.core.graphics.ColorUtils
import java.io.File
import ly.anoma.hex.keyboard.*
import ly.anoma.hex.own.SettingsSchema
import ly.anoma.hex.own.Takes

/** Actual app appearance, consent-local aggregate state, and import schema. Not a proof of model accuracy. */
internal object HintCheck {
    @JvmStatic fun main(args: Array<String>) {
        var frames = 0; var palettes = 0; var traces = 0
        val rest = HintFrame.at(HintMotion.Still, 0, true)
        for (motion in HintMotion.entries) for (elapsed in -5L..250L) for (allowed in listOf(false, true)) {
            val f = HintFrame.at(motion, elapsed, allowed); frames++
            check(f.edge in 0f..1f && f.tint in 0f..1f && f.outsetDp in 0f..2f && f.width in 1f..1.65f && f.reveal in 0f..1f)
            if (!allowed || elapsed >= motion.durationMs || motion == HintMotion.Still) check(f == rest) else check(!f.done)
        }
        check(HintMotion.entries.map { HintFrame.at(it, 45, true) }.toSet().size == HintMotion.entries.size)
        val colors = listOf(0xff171821, 0xffeeeeef, 0xff555555, 0xffc7a6c9, 0xff547bbb, 0xffcc403b, 0xff00a78b, 0xff000000, 0xffffffff).map(Long::toInt)
        for (bg in colors) for (key in colors) for (alpha in listOf(0, 100, 255)) for (ink in colors.takeLast(2)) for (accent in colors.take(7))
            for (shape in HintShape.entries) for (color in HintColor.entries) for (strength in listOf(25, 50, 75, 100)) {
                val actualKey = ColorUtils.setAlphaComponent(key, alpha)
                val surface = ColorUtils.compositeColors(actualKey, bg)
                val p = HintPalette.make(HintLook(shape, color, strength = strength), accent, actualKey, ink, bg)
                val overlay = ColorUtils.setAlphaComponent(p.tint, p.tintAlpha)
                val edge = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(p.edge, p.edgeAlpha), surface)
                check(ColorUtils.calculateContrast(edge, surface) >= 3.0 - 1e-8) { "Insufficient final edge: $p / $surface" }
                for (motion in HintMotion.entries) {
                    val start = HintFrame.at(motion, 0, true)
                    val shown = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(p.edge, p.edgeDuring(start)), surface)
                    check(ColorUtils.calculateContrast(shown, surface) >= 3.0 - 1e-8) { "Insufficient first edge: $p / $surface / $motion" }
                    check(p.edgeDuring(start) <= p.edgeAlpha && p.edgeDuring(rest) == p.edgeAlpha)
                }
                check(ColorUtils.calculateContrast(ColorUtils.compositeColors(overlay, ink), ColorUtils.compositeColors(overlay, surface)) >= minOf(4.5, ColorUtils.calculateContrast(ink, surface)) - .02000001)
                check(p.tintAlpha in 0..100); palettes++
            }
        val steps = listOf<(HintTally) -> Unit>({ it.request() }, { it.result(false, 10) }, { it.result(true, 23) }, { it.seen(16) }, { it.seen(73) }, { it.seen(124) }, { it.finish(false) }, { it.finish(true) }, { it.finish(null) }, { it.reset() })
        fun walk(path: List<Int>) {
            if (path.size < 5) { for (i in steps.indices) walk(path + i); return }
            val tally = HintTally(); path.forEach { steps[it](tally) }; val r = tally.drain(); traces++
            check(tally.drain().isEmpty())
            if (r.isEmpty()) return
            fun n(key: String) = r.getValue(key)
            check(n("requests") == n("candidates") + n("abstained") + n("superseded"))
            check(n("candidates") == n("drawn") + n("notDrawn"))
            check(n("drawn") == n("compared") + n("notCompared"))
            check(n("matched") <= n("compared"))
            check(n("requests") == r.entries.filter { it.key.startsWith("terminal") }.sumOf { it.value })
            check(n("drawn") == n("drawWithin32ms") + n("drawWithin100ms") + n("drawOver100ms"))
        }
        walk(emptyList())
        val t = HintTally(); t.request(); t.result(true, 10); t.seen(15); t.seen(16); t.finish(true); t.finish(false)
        check(t.drain().let { it["requests"] == 1L && it["drawn"] == 1L && it["matched"] == 1L && it["drawMs"] == 15L })
        t.request(); t.result(true, 23, HintDecision.Agreement, .86, 5, 12, 6); t.seen(28, 75, 220, .4f); t.finish(true, HintEnd.NextKey, 74)
        check(t.drain().let { it["decision_Agreement"] == 1L && it["confidence85Plus"] == 1L && it["visibleLeadMs"] == 46L && it["firstRevealPartial"] == 1L && it["queueMs"] == 5L })
        repeat(48) { t.request(); t.result(false, 10); t.finish(null) }; check(t.full); check(t.drain()["requests"] == 48L); check(!t.full)
        val phone = Phone(File(args[0])); val settings = SettingsSchema.all(phone).associateBy { it.path }
        val shape = settings.getValue("suggestions.next_key_shape"); val color = settings.getValue("suggestions.next_key_color"); val motion = settings.getValue("suggestions.next_key_motion"); val strength = settings.getValue("suggestions.next_key_strength")
        check((shape.takes as Takes.Choice).values.values.toSet() == HintShape.entries.map { it.name }.toSet())
        check((color.takes as Takes.Choice).values.values.toSet() == HintColor.entries.map { it.name }.toSet())
        check((motion.takes as Takes.Choice).values.values.toSet() == HintMotion.entries.map { it.name }.toSet())
        check((strength.takes as Takes.Number).range == HintLook.STRENGTH && strength.usual == HintLook.DEFAULT_STRENGTH)
        check(shape.usual == HintShape.Outline.name && color.usual == HintColor.Accent.name && motion.usual == HintMotion.Expand.name && settings.getValue("suggestions.next_key").usual == false)
        println("Next-key: $frames motion/time/policy frames, $palettes contrast cases, $traces tally traces, exact schema and defaults; 0 broken")
    }
}
