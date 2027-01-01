package ly.anoma.hex.own
import ly.anoma.hex.keyboard.PillPlacement
import ly.anoma.hex.keyboard.FloatingAnchor
import kotlin.math.*

fun main(){
    val area=PillPlacement.Area(0,0,1080,2337)
    val body=PillPlacement.Box(888,1069,171,171)
    val x=973f;val y=1154f;val wait=220L;val slop=18;val anchor=FloatingAnchor(1000,460)
    val plan=AnywhereFan.open(area,body,4,205,163,13,11,385)
    require(plan.tiles.size==4)
    val g=AnywhereGesture();var runs=0
    fun down(){g.down(body,x,y,1000,7);check(g.mode==AnywhereGesture.Mode.Pressed)}
    for(t in 0L..wait-1){down();check(g.move(area,x+1,y+1,1000+t,7,wait,slop,anchor)==AnywhereGesture.Mode.Pressed);check(g.up(x+1,y+1,7)==AnywhereGesture.Release.Tap);runs++}
    for(dx in listOf(-55f,55f,-150f,150f))for(dy in listOf(-55f,55f,-300f,300f))for(t in listOf(1L,40L,120L,219L)){
        down();check(g.move(area,x+dx,y+dy,1000+t,7,wait,slop,anchor)==AnywhereGesture.Mode.Moving)
        check(!g.hold(1500,wait));check(g.move(area,x,y,1500,7,wait,slop,anchor)==AnywhereGesture.Mode.Moving)
        check(g.up(x,y,7) is AnywhereGesture.Release.Move);runs++
    }
    for(i in plan.tiles.indices){val tile=plan.tiles[i];val tx=tile.x+tile.w/2f;val ty=tile.y+tile.h/2f
        down();check(!g.hold(1219,wait));check(g.hold(1220,wait));check(!g.hold(1400,wait))
        check(g.move(area,tx,ty,1300,7,wait,slop,anchor)==AnywhereGesture.Mode.Marking)
        check(AnywhereSelection.eligible(body,plan.tiles,tx,ty)==i)
        check(g.move(area,x,y,1350,7,wait,slop,anchor)==AnywhereGesture.Mode.Marking)
        check(AnywhereSelection.eligible(body,plan.tiles,x,y)==null)
        check(g.move(area,tx,ty,1400,7,wait,slop,anchor)==AnywhereGesture.Mode.Marking)
        check(g.up(tx,ty,7)==AnywhereGesture.Release.Mark(tx,ty));runs++
        down();check(g.hold(1220,wait));g.cancel();check(g.up(tx,ty,7)==AnywhereGesture.Release.Cancel);runs++
        down();check(g.move(area,tx,ty,1220,7,wait,slop,anchor)==AnywhereGesture.Mode.Marking);check(g.up(tx,ty,8)==AnywhereGesture.Release.Cancel);runs++
    }
    // Strict release geometry: every pixel on a target interior selects exactly that nonoverlapping action;
    // the body center, gap and all sampled outside points cannot select. Hover grace cannot authorize a release.
    var hitChecks=0
    for(py in area.y until area.y+area.h step 7)for(px in area.x until area.x+area.w step 7){
        val expected=plan.tiles.indexOfFirst{px>=it.x&&px<it.x+it.w&&py>=it.y&&py<it.y+it.h}.takeIf{it>=0}
        check(AnywhereSelection.eligible(body,plan.tiles,px.toFloat(),py.toFloat())==expected);hitChecks++
    }
    for(i in plan.tiles.indices){val b=plan.tiles[i];val px=b.x-1f;val py=b.y+b.h/2f
        check(AnywhereSelection.eligible(body,plan.tiles,px,py)==null)
        check(AnywhereSelection.hover(body,plan.tiles,px,py,i,4)==i)
    }
    check(AnywhereSelection.eligible(body,plan.tiles,Float.NaN,y)==null)
    check(AnywhereMotion.spatial(0f)==0f&&AnywhereMotion.effects(0f)==0f)
    var last=0f;var peak=0f
    for(i in 0..500){val t=i/1000f;val e=AnywhereMotion.effects(t);check(e>=last-1e-6f&&e in 0f..1f);last=e;peak=max(peak,AnywhereMotion.spatial(t))}
    check(peak>1.0f&&peak<1.12f&&abs(AnywhereMotion.spatial(.32f)-1f)<.03f)
    println("PASS $runs actual gesture sequences, $hitChecks target/rest pixels, 501 monotonic effect/spring positions, no hold auto-commit")
}
