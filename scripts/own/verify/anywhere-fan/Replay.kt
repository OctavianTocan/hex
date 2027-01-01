package ly.anoma.hex.verify

import ly.anoma.hex.keyboard.*
import ly.anoma.hex.own.AnywhereFan
import kotlin.math.*

private typealias Box = PillPlacement.Box
private typealias Area = PillPlacement.Area
private fun inside(b:Box,a:Area)=b.w>0&&b.h>0&&b.x>=a.x&&b.y>=a.y&&b.x+b.w<=a.x+a.w&&b.y+b.h<=a.y+a.h
private fun collides(a:Box,b:Box)=a.x<b.x+b.w&&b.x<a.x+a.w&&a.y<b.y+b.h&&b.y<a.y+a.h

fun main(){
    var layouts=0;var radial=0;var grid=0;var scroll=0;var impossible=0
    for(density in listOf(1f,1.5f,2f,2.75f,3.5f))for((w,h) in listOf(160 to 180,230 to 380,280 to 550,320 to 640,360 to 720,600 to 700,700 to 300,1000 to 850))
        for(size in listOf(100,135,155,200))for(count in 1..5)for(ax in listOf(0,250,500,750,1000))for(ay in listOf(0,500,1000)){
            fun dp(n:Int)=(n*density).roundToInt()
            val area=Area(-dp(12),dp(32),dp(w),dp(h));val bsize=dp(FloatingLook.scale(48,size));val anchor=FloatingAnchor(ax,ay)
            val body=anchor.fit(area,bsize,bsize,bsize)!!
            val plan=AnywhereFan.open(area,body,count,dp(74),dp(58),dp(4),dp(4),dp(140));layouts++
            check(plan.body==body);check(inside(plan.window,area));check(inside(body,area));check(plan.local(body).x+plan.window.x==body.x&&plan.local(body).y+plan.window.y==body.y)
            val localArea=Area(0,0,plan.window.w,plan.window.h);check(inside(plan.local(body),localArea))
            if(plan.scroll){val panel=checkNotNull(plan.panel);check(inside(panel,area)&&!collides(panel,body)&&inside(plan.local(panel),localArea));check(plan.tiles.isEmpty());scroll++}
            else if(plan.tiles.isNotEmpty()){
                check(plan.tiles.size==count);if(plan.panel==null)radial++ else grid++
                for((i,tile) in plan.tiles.withIndex()){
                    check(tile.w>=dp(48)&&tile.h>=dp(48));check(inside(tile,area)&&inside(plan.local(tile),localArea));check(!collides(tile,body))
                    for(j in i+1 until plan.tiles.size)check(!collides(tile,plan.tiles[j]))
                }
            }else {impossible++;check(w<230||h<300){"unexpected unreachable settings menu at $w x $h body=$bsize count=$count"}}
            check(AnywhereFan.idle(body).body==plan.body)
        }
    // A standard right-edge anchor must be an actual inward fan, not the narrow-window grid fallback.
    for (density in listOf(1f, 2.625f, 3.5f)) {
        fun dp(n:Int)=(n*density).roundToInt()
        val wide=Area(0,0,dp(360),dp(820));val size=dp(65);val bob=FloatingAnchor(1000,500).fit(wide,size,size,size)!!
        for(count in 4..5){
            val fan=AnywhereFan.open(wide,bob,count,dp(74),dp(58),dp(4),dp(4),dp(140))
            check(fan.panel==null&&fan.tiles.size==count&&fan.body==bob)
        }
    }
    val a=Area(12,32,500,680);val old=FloatingAnchor.DEFAULT;val body=old.fit(a,64,64,64)!!
    var traces=0
    fun down(t:FloatingDrag,tap:Boolean){t.down(body,body.x+32f,body.y+32f,0,tap)}
    for(wait in listOf(220L,300L,1200L))for(tap in listOf(false,true))for(time in listOf(20L,80L,90L,100L,219L,220L,300L,1200L))for(dx in listOf(0f,5f,7f,12f,100f,-100f)){
        val d=FloatingDrag();down(d,tap);d.move(a,body.x+32f+dx,body.y+32f,time,wait,6,old)
        val crossed=abs(dx)>6;val armed=time>=wait||(wait<=300L&&time>=90L&&abs(dx)>=12)
        val outcome=d.up(time,wait)
        when{crossed&&armed->check(outcome is FloatingDrag.Release.Save);!crossed&&!armed&&tap->check(outcome==FloatingDrag.Release.Tap);else->check(outcome==FloatingDrag.Release.None)}
        check(d.draft==null);check(d.up(time,wait)==FloatingDrag.Release.None);traces++
    }
    // Short drift suppresses tap but remains available for a deliberate drag; long accessibility hold is never bypassed.
    val d=FloatingDrag();down(d,true);d.move(a,body.x+39f,body.y+32f,40,220,6,old);check(d.pressing&&!d.tapEligible&&d.draft==null)
    d.move(a,body.x-100f,body.y-100f,100,220,6,old);check(d.draft!=null);d.move(a,body.x+32f,body.y+32f,180,220,6,old);check(d.draft==old);check(d.up(190,220)==FloatingDrag.Release.Save(old));traces++
    down(d,true);d.move(a,body.x-100f,body.y-100f,100,1200,6,old);check(d.draft==null&&!d.tapEligible);d.cancel();check(d.up(1300,1200)==FloatingDrag.Release.None);traces++
    down(d,true);d.move(a,body.x-100f,body.y-100f,100,220,6,old);check(d.draft!=null);d.interrupt();check(d.up(200,220)==FloatingDrag.Release.None&&d.draft==null);traces++
    println("$layouts actual fan/grid/scroll layouts (fan=$radial grid=$grid scroll=$scroll too-small=$impossible), $traces tap/hold/move/accessibility/cancel traces. Fixed anchor and safe non-overlapping targets; no Android runtime or actual capture.")
}
