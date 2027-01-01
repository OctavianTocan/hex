package ly.anoma.hex.verify

import ly.anoma.hex.keyboard.*
import kotlin.math.abs

/** Actual normalized layout and held-body tap/drag model, not an Android WindowManager simulation. */
internal object FloatingCheck {
    @JvmStatic fun main(args: Array<String>) {
        var boxes = 0; var gestures = 0; var viewports = 0
        for (w in listOf(0, 100, 144, 188, 240, 320, 480, 720, 1080, 1800)) for (h in listOf(0, 48, 76, 100, 160, 320, 720, 2200))
            for (x in listOf(-200, 0, 175)) for (y in listOf(0, 31)) for (size in FloatingLook.SIZE step 5)
            for (width in FloatingLook.WIDTH step 10) for (idle in listOf(true, false)) for (ax in listOf(0, 250, 500, 750, 1000))
            for (ay in listOf(0, 250, 500, 750, 1000)) {
                val area = PillPlacement.Area(x, y, w, h); val anchor = FloatingAnchor(ax, ay)
                val side = FloatingLook.side(size, !idle); val height = FloatingLook.height(size, !idle)
                val minimum = FloatingLook.minimum(size, !idle); val wanted = FloatingLook.wanted(size, width, !idle)
                val box = anchor.fit(area, wanted, height, minimum); boxes++
                check(side >= 48 && height >= 48 && wanted >= minimum)
                if (w < minimum || h < height) { check(box == null); continue }
                val b = checkNotNull(box)
                check(b.x >= x && b.y >= y && b.x + b.w <= x + w && b.y + b.h <= y + h)
                check(b.w in minimum..w && b.h == height)
                val again = FloatingAnchor.from(area, b, b.x.toFloat(), b.y.toFloat(), anchor).fit(area, wanted, height, minimum)!!
                check(abs(again.x - b.x) <= w / 1000 + 1 && abs(again.y - b.y) <= h / 1000 + 1)
                check(anchor.fit(area, wanted, height, minimum) == b)
            }
        check(FloatingLook.SIZE == 100..200 && FloatingLook.DEFAULT_SIZE == 155)
        val a = PillPlacement.Area(12, 32, 500, 680); val old = FloatingAnchor.DEFAULT; val initial = old.fit(a, 240, 76, 144)!!
        val threshold = 300L; val slop = 6
        // Independent transition oracle: 0 out, 1 short press, 2 held, 3 moved. Test real production releases for every order.
        fun walk(path: List<Int>) {
            if (path.size < 6) { for (i in 0..8) walk(path + i); return }
            val drag = FloatingDrag(); var mode = 0; var down = 0L; var mic = false
            fun held(at: Long): Boolean { if (mode == 1 && at - down >= threshold) { mode = 2; return true }; return false }
            for ((step, event) in path.withIndex()) {
                val at = step * 125L
                when (event) {
                    0, 1 -> { mode = 1; down = at; mic = event == 0; drag.down(initial, 280f, 630f, at, mic) }
                    2, 3, 4 -> {
                        var armed = held(at); val crossed = event != 2
                        if (crossed) mic = false
                        // The far synthetic movements exceed twice slop and can deliberately arm at 90ms.
                        if (mode == 1 && crossed && at - down >= 90L) { mode = 2; armed = true }
                        if (mode == 2 && crossed) mode = 3
                        val x = if (event == 2) 281f else if (event == 3) 200f else -100f
                        val y = if (event == 2) 631f else if (event == 3) 300f else -300f
                        check(drag.move(a, x, y, at, threshold, slop, old) == armed)
                    }
                    5 -> check(drag.hold(at, threshold) == held(at))
                    6 -> {
                        held(at); val release = drag.up(at, threshold)
                        when { mode == 3 -> check(release is FloatingDrag.Release.Save); mode == 1 && mic -> check(release == FloatingDrag.Release.Tap); else -> check(release == FloatingDrag.Release.None) }
                        mode = 0; check(drag.up(at, threshold) == FloatingDrag.Release.None)
                    }
                    7 -> { drag.cancel(); mode = 0 }
                    8 -> { drag.interrupt(); mode = 0 }
                }
                check(drag.pressing == (mode == 1));check(drag.tapEligible == (mode == 1 && mic)); check((drag.draft != null) == (mode == 3))
                drag.draft?.let { draft -> val b = draft.fit(a, 240, 76, 144)!!; check(b.w == initial.w && b.h == initial.h && b.x >= a.x && b.y >= a.y) }
            }
            gestures++
        }
        walk(emptyList())
        val t = FloatingDrag()
        t.down(initial, 280f, 630f, 0, true); check(t.up(120, threshold) == FloatingDrag.Release.Tap); check(t.up(130, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, true); t.move(a, 200f, 300f, 40, threshold, slop, old); check(t.up(80, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, true); t.move(a, 200f, 300f, 100, threshold, slop, old); check(t.up(200, threshold) is FloatingDrag.Release.Save)
        t.down(initial, 280f, 630f, 0, true); t.move(a, 271f, 630f, 100, threshold, slop, old); check(!t.tapEligible && t.pressing);t.move(a, 200f, 300f, 110, threshold, slop, old);check(t.up(140, threshold) is FloatingDrag.Release.Save)
        t.down(initial, 280f, 630f, 0, true);t.move(a,200f,300f,100,1200,slop,old);check(t.pressing&&!t.tapEligible&&t.draft==null);check(t.up(200,1200)==FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, true);t.move(a,200f,300f,100,1200,slop,old);t.move(a,180f,280f,1200,1200,slop,old);check(t.up(1240,1200) is FloatingDrag.Release.Save)
        t.down(initial, 280f, 630f, 0, true); check(t.hold(300, threshold)); check(!t.hold(500, threshold)); check(t.up(500, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, true); check(t.move(a, 200f, 300f, 320, threshold, slop, old)); check(!t.move(a, 100f, 200f, 420, threshold, slop, old)); val chosen = checkNotNull(t.draft); check(t.up(500, threshold) == FloatingDrag.Release.Save(chosen))
        t.down(initial, 280f, 630f, 0, true); t.move(a, 200f, 300f, 320, threshold, slop, old); t.interrupt(); check(t.up(500, threshold) == FloatingDrag.Release.None && t.draft == null)
        t.down(initial, 280f, 630f, 0, false); check(t.up(120, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, false); t.move(a, -50f, -100f, 320, threshold, slop, old); t.cancel(); check(t.up(500, threshold) == FloatingDrag.Release.None && t.draft == null)
        t.down(initial, 280f, 630f, 300, true); check(t.up(200, threshold) == FloatingDrag.Release.None)
        for (idle in listOf(false, true)) for (surface in FloatingPresentation.entries) {
            val actual = surface == if (idle) FloatingPresentation.Idle else FloatingPresentation.Recording
            val replace = surface.replaces(idle)
            check(replace == actual && actual.xor(!replace))
        }
        check(FloatingLook.holdWait(200) == 200L && FloatingLook.holdWait(500) == 220L && FloatingLook.holdWait(1200) == 1200L)
        for (size in FloatingLook.SIZE) for (width in FloatingLook.WIDTH) {
            check(FloatingLook.height(size, true) == 48 && FloatingLook.side(size, true) == 48)
            check(FloatingLook.minimum(size, true) == 144)
            check(FloatingLook.wanted(size, width, true) == FloatingLook.wanted(100, width, true))
        }
        for (w in listOf(300, 480, 1080)) for (h in listOf(300, 720, 2400)) for (x in listOf(-200, 0, 100))
            for (top in listOf(0, 60)) for (bottom in listOf(0, 90)) for (hostY in listOf(50, h / 2, h - 300))
            for (hostWidth in listOf(w / 2, w)) for (size in listOf(100, 155, 200)) for (active in listOf(true, false)) {
                val display = PillPlacement.Area(x, 0, w, h)
                val viewport = FloatingViewport.of(display, FloatingInsets(12, top, 18, bottom),
                    PillPlacement.Area(x, hostY, hostWidth, h-hostY), 8, 4, 24, 52)
                val screen = PillPlacement.Area(x+20, maxOf(top,24)+4, w-46, h-bottom-8-maxOf(top,24)-4)
                check(viewport.screen == screen)
                val wanted = FloatingLook.wanted(size, 140, active)
                val height = FloatingLook.height(size, active)
                val minimum = FloatingLook.minimum(size, active)
                val legacy = viewport.fit(FloatingPosition.DEFAULT, wanted, height, minimum)
                check(legacy == (FloatingAnchor.DEFAULT.fit(viewport.composer,wanted,height,minimum) ?: FloatingAnchor.DEFAULT.fit(screen,wanted,height,minimum)))
                for (ax in listOf(0, 500, 1000)) for (ay in listOf(0, 500, 1000)) {
                    val anchor = FloatingAnchor(ax, ay)
                    val b = viewport.fit(FloatingPosition(anchor,true), wanted, height, minimum)
                    check(b == anchor.fit(screen, wanted, height, minimum))
                    if (b != null) {
                        check(b.x>=screen.x && b.y>=screen.y && b.x+b.w<=screen.x+screen.w && b.y+b.h<=screen.y+screen.h)
                        if (ay==1000) check(b.y+b.h==h-bottom-8)
                    }
                    viewports++
                }
            }
        // Positive witness: default above the keyboard, then a single held move reaches its lower rows and can return.
        val vp=FloatingViewport.of(PillPlacement.Area(0,0,1080,2400), FloatingInsets(0,72,0,144),
            PillPlacement.Area(0,1300,1080,956),24,12,72,156)
        val start=vp.fit(FloatingPosition.DEFAULT,177,192,177)!!
        check(start.y+start.h<=1144)
        val held=FloatingDrag()
        val previous=FloatingAnchor.from(vp.screen,start,start.x.toFloat(),start.y.toFloat(),old)
        held.down(start, 800f, 900f, 0, true)
        held.move(vp.screen, 500f, 2100f, 320, threshold, slop, previous)
        val low=checkNotNull(held.draft).fit(vp.screen,177,192,177)!!
        check(low.y>1300 && low.y+low.h<=2240)
        held.move(vp.screen, 800f, 900f, 420, threshold, slop, previous)
        val restored=checkNotNull(held.draft).fit(vp.screen,177,192,177)!!
        check(abs(restored.y-start.y)<=3)
        check(held.up(500,threshold) is FloatingDrag.Release.Save)
        println("$boxes actual size/anchor boxes, $viewports safe-display/legacy viewport placements, $gestures independent-oracle tap/hold/move/cancel orders, six phase/actual-surface states; fixed active 48dp/48dp, accessibility hold and cross-keyboard witness; 0 broken")
    }
}
