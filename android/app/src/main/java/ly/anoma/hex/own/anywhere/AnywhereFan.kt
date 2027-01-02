package ly.anoma.hex.own

import ly.anoma.hex.keyboard.PillPlacement
import kotlin.math.*

private typealias Box = PillPlacement.Box
private typealias Area = PillPlacement.Area

/** Compute the menu around the actual safe-screen bubble, never by relocating its centre.
 * All rectangles are in screen pixels. A compact, adjacent grid is used only if a real fan cannot fit. */
internal object AnywhereFan {
    data class Plan(val window: Box, val body: Box, val tiles: List<Box>, val panel: Box? = null, val scroll: Boolean = false) {
        fun local(box: Box) = Box(box.x - window.x, box.y - window.y, box.w, box.h)
    }

    fun idle(body: Box) = Plan(body, body, emptyList())

    fun open(area: Area, body: Box, count: Int, tileW: Int, tileH: Int, gap: Int, radiusStep: Int, maxRadius: Int): Plan {
        if (count !in 1..5 || tileW <= 0 || tileH <= 0 || gap < 0 || !inside(body, area)) return idle(body)
        val cx = body.x + body.w / 2.0
        val cy = body.y + body.h / 2.0
        val dx = area.x + area.w / 2.0 - cx
        val dy = area.y + area.h / 2.0 - cy
        val preferred = if (abs(dx) + abs(dy) < 1) 0.0 else atan2(dy, dx)
        val begin = maxOf(body.w,body.h) / 2 + minOf(tileW,tileH) / 2 + gap
        var best: Plan? = null; var bestScore = Double.MAX_VALUE
        val around = listOf(0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6, 7, -7, 8)
        val spreads=when(count){1->listOf(0);2->listOf(55,65,75);3->listOf(85,100,115,130);4->listOf(105,120,135,150);else->listOf(130,145,160,175,190,205)}
        for (radius in begin..maxOf(begin,maxRadius) step radiusStep.coerceAtLeast(1)) for (offset in around) for(degrees in spreads) {
            val direction=preferred+offset*PI/8
            val spread=degrees*PI/180
            val items=List(count){i->
                val angle=direction+if(count==1)0.0 else spread*(i.toDouble()/(count-1)-.5)
                Box((cx+cos(angle)*radius-tileW/2.0).roundToInt(),(cy+sin(angle)*radius-tileH/2.0).roundToInt(),tileW,tileH)
            }
            if(items.any{!inside(it,area)||overlaps(it,body,gap)} || items.indices.any{i->(i+1 until items.size).any{j->overlaps(items[i],items[j],gap)}})continue
            val window=union(items+body)
            // Prefer a small total occupied rectangle, then the natural inward orientation and short orbit.
            val score=window.w.toDouble()*window.h + abs(offset)*tileW*tileH*.09 + radius*tileW*.1
            if(score<bestScore){bestScore=score;best=Plan(window,body,items)}
        }
        if(best!=null)return best
        // The small-screen fallback is a single connected grid beside the same fixed body. No overlap or clipped action.
        for(columns in listOf(2,1).filter{it<=count}.ifEmpty{listOf(1)}) {
            val rows=(count+columns-1)/columns
            val w=columns*tileW+(columns-1)*gap;val h=rows*tileH+(rows-1)*gap
            val panels=listOf(
                Box(body.x-w-gap,(cy-h/2).roundToInt(),w,h),Box(body.x+body.w+gap,(cy-h/2).roundToInt(),w,h),
                Box((cx-w/2).roundToInt(),body.y-h-gap,w,h),Box((cx-w/2).roundToInt(),body.y+body.h+gap,w,h)
            ).mapNotNull{b->if(w>area.w||h>area.h)null else b.copy(x=b.x.coerceIn(area.x,area.x+area.w-w),y=b.y.coerceIn(area.y,area.y+area.h-h))}
                .filter{inside(it,area)&&!overlaps(it,body,gap)}
            val panel=panels.minByOrNull{p->val u=union(listOf(p,body));u.w.toLong()*u.h} ?: continue
            val items=List(count){i->Box(panel.x+(i%columns)*(tileW+gap),panel.y+(i/columns)*(tileH+gap),tileW,tileH)}
            return Plan(union(listOf(panel,body)),body,items,panel)
        }
        // If a window cannot show a full grid, show a scrollable adjacent list rather than stealing the bubble's place.
        val available=listOf(
            Box(area.x,area.y,body.x-area.x-gap,area.h),
            Box(body.x+body.w+gap,area.y,area.x+area.w-body.x-body.w-gap,area.h),
            Box(area.x,area.y,area.w,body.y-area.y-gap),
            Box(area.x,body.y+body.h+gap,area.w,area.y+area.h-body.y-body.h-gap)
        ).filter{it.w>=tileW&&it.h>=tileH}
        val space=available.maxByOrNull{it.w.toLong()*it.h}?:return idle(body)
        val w=minOf(space.w,maxOf(tileW*2,tileW+gap));val h=minOf(space.h,count*tileH+(count-1)*gap)
        val panel=Box((cx-w/2).roundToInt().coerceIn(space.x,space.x+space.w-w),(cy-h/2).roundToInt().coerceIn(space.y,space.y+space.h-h),w,h)
        return Plan(union(listOf(panel,body)),body,emptyList(),panel,true)
    }

    /** Labeled speed-dial rows remain inside one adjacent strip, never a
     * relocated launcher. Fit a full stack on the best inward side; otherwise
     * a real scrollable list offers the same actions. */
    fun dial(area:Area,body:Box,count:Int,tileW:Int,tileH:Int,gap:Int):Plan {
        if(count !in 1..5||tileW<=0||tileH<=0||!inside(body,area))return idle(body)
        val cx=body.x+body.w/2;val cy=body.y+body.h/2
        val wanted=count*tileH+(count-1)*gap
        val spaces=listOf(
            Box(area.x,area.y,body.x-area.x-gap,area.h),
            Box(body.x+body.w+gap,area.y,area.x+area.w-body.x-body.w-gap,area.h),
            Box(area.x,area.y,area.w,body.y-area.y-gap),
            Box(area.x,body.y+body.h+gap,area.w,area.y+area.h-body.y-body.h-gap)
        ).filter{it.w>=tileW&&it.h>=tileH}
        val room=spaces.minByOrNull{space->
            val h=minOf(space.h,wanted);val w=tileW
            val x=(cx-w/2).coerceIn(space.x,space.x+space.w-w)
            val y=(cy-h/2).coerceIn(space.y,space.y+space.h-h)
            val distance=abs(cx-(x+w/2))+abs(cy-(y+h/2))
            distance.toLong()+(wanted-h)*1000L
        }?:return open(area,body,count,minOf(tileW,tileH+tileH/4),tileH,gap,maxOf(1,gap),tileH*3)
        val height=minOf(room.h,wanted);val width=tileW
        val panel=Box((cx-width/2).coerceIn(room.x,room.x+room.w-width),(cy-height/2).coerceIn(room.y,room.y+room.h-height),width,height)
        val cells=if(height>=wanted)List(count){i->Box(panel.x,panel.y+i*(tileH+gap),tileW,tileH)}else emptyList()
        return Plan(union(listOf(panel,body)),body,cells,panel,cells.isEmpty())
    }

    private fun inside(b:Box,a:Area)=b.w>0&&b.h>0&&b.x>=a.x&&b.y>=a.y&&b.x+b.w<=a.x+a.w&&b.y+b.h<=a.y+a.h
    private fun overlaps(a:Box,b:Box,gap:Int)=a.x<b.x+b.w+gap&&b.x<a.x+a.w+gap&&a.y<b.y+b.h+gap&&b.y<a.y+a.h+gap
    private fun union(items:List<Box>):Box {
        val l=items.minOf{it.x};val t=items.minOf{it.y};return Box(l,t,items.maxOf{it.x+it.w}-l,items.maxOf{it.y+it.h}-t)
    }
}
