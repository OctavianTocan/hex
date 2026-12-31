package ly.anoma.hex.verify

import ly.anoma.hex.keyboard.*
import kotlin.math.abs

/** Actual normalized layout and held-body tap/drag model, not an Android WindowManager simulation. */
internal object FloatingCheck {
    @JvmStatic fun main(args: Array<String>) {
        var boxes = 0; var gestures = 0
        for (w in listOf(0, 100, 144, 188, 240, 320, 480, 720, 1080, 1800)) for (h in listOf(0, 48, 76, 100, 160, 320, 720, 2200))
            for (x in listOf(-200, 0, 175)) for (y in listOf(0, 31)) for (size in FloatingLook.SIZE step 5)
            for (width in FloatingLook.WIDTH step 10) for (idle in listOf(true, false)) for (ax in listOf(0, 250, 500, 750, 1000))
            for (ay in listOf(0, 250, 500, 750, 1000)) {
                val area = PillPlacement.Area(x, y, w, h); val anchor = FloatingAnchor(ax, ay)
                val side = FloatingLook.scale(48, size); val height = FloatingLook.scale(52, size)
                val minimum = FloatingLook.minimum(size, !idle); val wanted = FloatingLook.wanted(size, width, !idle)
                val box = anchor.fit(area, wanted, height, minimum); boxes++
                check(side >= 48 && height >= 52 && wanted >= minimum)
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
                        val armed = held(at); val crossed = event != 2
                        if (mode == 1 && crossed) mode = 0 else if (mode == 2 && crossed) mode = 3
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
                check(drag.pressing == (mode == 1)); check((drag.draft != null) == (mode == 3))
                drag.draft?.let { draft -> val b = draft.fit(a, 240, 76, 144)!!; check(b.w == initial.w && b.h == initial.h && b.x >= a.x && b.y >= a.y) }
            }
            gestures++
        }
        walk(emptyList())
        val t = FloatingDrag()
        t.down(initial, 280f, 630f, 0, true); check(t.up(120, threshold) == FloatingDrag.Release.Tap); check(t.up(130, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, true); t.move(a, 200f, 300f, 100, threshold, slop, old); check(t.up(200, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, true); check(t.hold(300, threshold)); check(!t.hold(500, threshold)); check(t.up(500, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, true); check(t.move(a, 200f, 300f, 320, threshold, slop, old)); check(!t.move(a, 100f, 200f, 420, threshold, slop, old)); val chosen = checkNotNull(t.draft); check(t.up(500, threshold) == FloatingDrag.Release.Save(chosen))
        t.down(initial, 280f, 630f, 0, true); t.move(a, 200f, 300f, 320, threshold, slop, old); t.interrupt(); check(t.up(500, threshold) == FloatingDrag.Release.None && t.draft == null)
        t.down(initial, 280f, 630f, 0, false); check(t.up(120, threshold) == FloatingDrag.Release.None)
        t.down(initial, 280f, 630f, 0, false); t.move(a, -50f, -100f, 320, threshold, slop, old); t.cancel(); check(t.up(500, threshold) == FloatingDrag.Release.None && t.draft == null)
        t.down(initial, 280f, 630f, 300, true); check(t.up(200, threshold) == FloatingDrag.Release.None)
        for (idle in listOf(false, true)) for (visible in listOf(false, true)) {
            val replace = FloatingMic.replaces(idle, visible)
            if (idle) check((idle && visible) xor (idle && !replace)) else check(!replace)
        }
        println("$boxes actual one-body/two-control viewport and size cases, $gestures independent-oracle tap/hold/move/cancel orders, four idle/visible states; exact 48dp minimum, one short tap and no cancelled saves; 0 broken")
    }
}
