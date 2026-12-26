package ly.anoma.hex.own

import android.graphics.Path
import ly.anoma.hex.R

/** Only the paint changes. The bounds for touch, letters and hints stay rectangular. */
internal enum class Silhouette(val title: Int) {
    Classic(R.string.own_shape_classic), Capsule(R.string.own_shape_capsule),
    Bevel(R.string.own_shape_bevel), Pixel(R.string.own_shape_pixel),
    Slash(R.string.own_shape_slash), Leaf(R.string.own_shape_leaf),
    Shield(R.string.own_shape_shield), Hexagon(R.string.own_shape_hexagon),
    Point(R.string.honey_shape), Ticket(R.string.shape_ticket), Arch(R.string.shape_arc), Kite(R.string.shape_kite),
    Rune(R.string.shape_rune), Badge(R.string.shape_badge), Drop(R.string.shape_drop), Notch(R.string.shape_bracket);

    /** Extra clearance at the top right, shared with the settings preview. */
    fun hintInset(detail: Int): Float {
        val t = detail.coerceIn(0, 100) / 100f
        return when (this) {
            Classic, Shield -> 0f
            Capsule -> .02f + .09f * t
            Leaf -> .11f
            Bevel -> .17f * t
            Slash -> .30f * t
            Hexagon, Point, Arch, Kite, Drop -> .12f + .12f * t
            Rune, Badge, Notch, Ticket -> .08f + .09f * t
            Pixel -> .04f + .18f * t
        }
    }

    fun trace(path: Path, x: Float, y: Float, w: Float, h: Float, corner: Float = minOf(w, h) * .2f, detail: Int = 50) = with(path) {
        rewind()
        if (w <= 0 || h <= 0) return@with
        val s = minOf(w, h)
        val share = detail.coerceIn(0, 100) / 100f
        val r = s * (.055f + .33f * share)
        val b = s * (.03f + .14f * share)
        val radius = s * (.2f + .3f * share)
        val tip = s * (.02f + .16f * share)
        when (this@Silhouette) {
            Classic -> addRoundRect(0f, 0f, w, h, corner, corner, Path.Direction.CW)
            Capsule -> addRoundRect(0f, 0f, w, h, radius, radius, Path.Direction.CW)
            Leaf -> addRoundRect(0f, 0f, w, h, floatArrayOf(tip,tip,s*.48f,s*.48f,tip,tip,s*.48f,s*.48f), Path.Direction.CW)
            Bevel -> {
                moveTo(r, 0f); lineTo(w-r, 0f); lineTo(w, r); lineTo(w, h-r)
                lineTo(w-r, h); lineTo(r, h); lineTo(0f, h-r); lineTo(0f, r)
            }
            Pixel -> {
                moveTo(2*b, 0f); lineTo(w-2*b, 0f); lineTo(w-2*b,b); lineTo(w-b,b); lineTo(w-b,2*b); lineTo(w,2*b)
                lineTo(w,h-2*b); lineTo(w-b,h-2*b); lineTo(w-b,h-b); lineTo(w-2*b,h-b); lineTo(w-2*b,h)
                lineTo(2*b,h); lineTo(2*b,h-b); lineTo(b,h-b); lineTo(b,h-2*b); lineTo(0f,h-2*b)
                lineTo(0f,2*b); lineTo(b,2*b); lineTo(b,b); lineTo(2*b,b)
            }
            Slash -> {
                moveTo(0f, 0f); lineTo(w-r*1.45f,0f); lineTo(w,r*1.45f)
                lineTo(w,h); lineTo(r*1.45f,h); lineTo(0f,h-r*1.45f)
            }
            Shield -> {
                moveTo(0f,0f); lineTo(w,0f); lineTo(w,h-r)
                quadTo(w,h-b,w/2,h); quadTo(0f,h-b,0f,h-r)
            }
            Hexagon, Point -> {
                val dh = if (this@Silhouette == Point) h * (.125f + .25f * share) else h * .25f
                val dx = if (this@Silhouette == Point) 0f else minOf(w * .34f, s * (.08f + .22f * share))
                val extent = if (w > h * 1.3f) minOf(h * .42f, w/2) else w/2
                if (this@Silhouette == Hexagon && w > h * 1.3f) {
                    moveTo(dx,0f); lineTo(w-dx,0f); lineTo(w,h/2); lineTo(w-dx,h); lineTo(dx,h); lineTo(0f,h/2)
                } else {
                    val point = if (this@Silhouette == Point) dh else h * (.12f + share * .26f)
                    moveTo(extent, 0f); lineTo(w-extent, 0f); lineTo(w,point); lineTo(w,h-point)
                    lineTo(w-extent,h); lineTo(extent,h); lineTo(0f,h-point); lineTo(0f,point)
                }
            }
            Ticket -> {
                moveTo(0f,0f); lineTo(w,0f); lineTo(w,h/2-b); quadTo(w-2*b,h/2,w,h/2+b)
                lineTo(w,h); lineTo(0f,h); lineTo(0f,h/2+b); quadTo(2*b,h/2,0f,h/2-b)
            }
            Arch -> {
                moveTo(0f,h); lineTo(0f,r); quadTo(0f,0f,w/2,0f); quadTo(w,0f,w,r); lineTo(w,h)
            }
            Kite -> {
                moveTo(w/2,0f); lineTo(w, r); lineTo(w-b,h-b); lineTo(w/2,h); lineTo(b,h-b); lineTo(0f,r)
            }
            Rune -> {
                moveTo(0f,r); lineTo(r,0f); lineTo(w,0f); lineTo(w,h-r); lineTo(w-r,h); lineTo(0f,h)
            }
            Badge -> {
                moveTo(0f,b); lineTo(w/2,0f); lineTo(w,b); lineTo(w,h-b); lineTo(w/2,h); lineTo(0f,h-b)
            }
            Drop -> addRoundRect(0f,0f,w,h,floatArrayOf(r,r,tip,tip,r,r,r,r),Path.Direction.CW)
            Notch -> {
                moveTo(0f,0f); lineTo(w/2-b,0f); lineTo(w/2,b); lineTo(w/2+b,0f)
                lineTo(w,0f); lineTo(w,h-b); lineTo(w-b,h); lineTo(b,h); lineTo(0f,h-b)
            }
        }
        close()
        offset(x,y)
    }
}
