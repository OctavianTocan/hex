package ly.anoma.hex.verify

import ly.anoma.hex.keyboard.*
import kotlin.math.abs

/** Actual normalized layout and handle-only drag model, not an Android WindowManager simulation. */
internal object FloatingCheck {
    @JvmStatic fun main(args: Array<String>) {
        var boxes = 0; var gestures = 0
        for (w in listOf(0, 100, 144, 188, 240, 320, 480, 720, 1080, 1800)) for (h in listOf(0, 48, 76, 100, 160, 320, 720, 2200))
            for (x in listOf(-200, 0, 175)) for (y in listOf(0, 31)) for (size in FloatingLook.SIZE step 5)
            for (width in FloatingLook.WIDTH step 10) for (idle in listOf(true, false)) for (ax in listOf(0, 250, 500, 750, 1000))
            for (ay in listOf(0, 250, 500, 750, 1000)) {
                val area = PillPlacement.Area(x, y, w, h); val anchor = FloatingAnchor(ax, ay)
                val side = FloatingLook.scale(48, size); val height = FloatingLook.scale(52, size)
                val minimum = if (idle) 2 * side else 3 * side + 48; val wanted = side + if (idle) side else FloatingLook.width(width, side)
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
        val a = PillPlacement.Area(12, 32, 500, 680); val old = FloatingAnchor.DEFAULT; val initial = old.fit(a, 240, 76, 144)!!
        val commands = listOf<(FloatingDrag)->Unit>({ it.down(initial, 280f, 630f) }, { it.move(a, 281f, 631f, 6, old) },
            { it.move(a, 200f, 300f, 6, old) }, { it.move(a, -100f, -300f, 6, old) }, { it.interrupt() }, { it.cancel() }, { it.up() })
        fun walk(path: List<Int>) {
            if(path.size < 6) { for(i in commands.indices) walk(path + i); return }
            val drag = FloatingDrag(); path.forEach { commands[it](drag) }; gestures++
            drag.draft?.let { draft -> val b = draft.fit(a, 240, 76, 144)!!; check(b.w == initial.w && b.h == initial.h && b.x >= a.x && b.y >= a.y) }
            drag.up(); check(drag.draft == null && drag.up() == FloatingDrag.Release.None)
        }
        walk(emptyList())
        val t = FloatingDrag(); t.down(initial, 280f, 630f); check(!t.move(a, 281f, 631f, 6, old)); check(t.up() == FloatingDrag.Release.Reset)
        t.down(initial, 280f, 630f); check(t.move(a, 200f, 300f, 6, old)); check(!t.move(a, 100f, 200f, 6, old)); val chosen = checkNotNull(t.draft); check(t.up() == FloatingDrag.Release.Save(chosen))
        t.down(initial, 280f, 630f); t.move(a, 200f, 300f, 6, old); t.interrupt(); check(t.up() == FloatingDrag.Release.None && t.draft == null)
        t.down(initial, 280f, 630f); t.move(a, 200f, 300f, 6, old); t.cancel(); check(t.up() == FloatingDrag.Release.None && t.draft == null)
        check(t.up() == FloatingDrag.Release.None)
        println("$boxes actual floating viewport/current-layout/size cases, $gestures handle-drag orders, exact 48dp minimum and cancelled/interrupted no-save; 0 broken")
    }
}
