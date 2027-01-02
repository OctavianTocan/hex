package ly.anoma.hex.own

import ly.anoma.hex.keyboard.FloatingAnchor
import ly.anoma.hex.keyboard.PillPlacement
import org.junit.Assert.*
import org.junit.Test

class AnywhereOptionsTest {
    @Test fun delayedMoveCannotLaunchPetal(){
        val area=PillPlacement.Area(0,0,360,780);val b=PillPlacement.Box(283,325,64,64)
        val g=AnywhereGesture();val original=FloatingAnchor(956,454);val x=315f;val y=357f
        assertFalse(AnywhereHoldStyle.Move.marks(false));assertTrue(AnywhereHoldStyle.Move.marks(true));assertTrue(AnywhereHoldStyle.QuickSelect.marks(false))
        g.down(b,x,y,1000,7,AnywhereHoldStyle.Move.marks(false));assertTrue(g.hold(1250,220))
        assertEquals(AnywhereGesture.Mode.Moving,g.mode)
        assertEquals(AnywhereGesture.Mode.Moving,g.move(area,180f,720f,1400,7,220,12,original))
        assertTrue(g.up(180f,720f,7) is AnywhereGesture.Release.Move)
        g.down(b,x,y,1000,7,AnywhereHoldStyle.Move.marks(true));assertTrue(g.hold(1250,220))
        assertEquals(AnywhereGesture.Mode.Marking,g.mode);assertTrue(g.up(180f,600f,7) is AnywhereGesture.Release.Mark)
        g.down(b,x,y,1000,7,AnywhereHoldStyle.QuickSelect.marks(false))
        assertEquals(AnywhereGesture.Mode.Moving,g.move(area,285f,385f,1020,7,220,12,original))
        assertFalse(g.hold(1300,220));assertTrue(g.up(285f,385f,7) is AnywhereGesture.Release.Move)
    }
    @Test fun allLayoutsKeepBodyAndRealTargetsInSafeViewport(){
        fun inside(box:PillPlacement.Box,a:PillPlacement.Area)=box.x>=a.x&&box.y>=a.y&&box.x+box.w<=a.x+a.w&&box.y+box.h<=a.y+a.h
        fun intersects(a:PillPlacement.Box,b:PillPlacement.Box)=a.x<b.x+b.w&&b.x<a.x+a.w&&a.y<b.y+b.h&&b.y<a.y+a.h
        for((w,h) in listOf(230 to 380,360 to 780,600 to 700,700 to 300))for(size in listOf(48,65,96)){
            val area=PillPlacement.Area(7,13,w,h)
            for(x in listOf(7,7+(w-size)/2,7+w-size))for(y in listOf(13,13+(h-size)/2,13+h-size))for(n in 2..5){
                val body=PillPlacement.Box(x,y,size,size)
                for(plan in listOf(AnywhereFan.open(area,body,n,72,58,4,4,138),AnywhereFan.open(area,body,n,60,60,6,4,138),AnywhereFan.dial(area,body,n,142,50,5))){
                    assertEquals(body,plan.body);assertTrue(inside(plan.window,area))
                    if(plan.scroll){assertNotNull(plan.panel);assertFalse(intersects(body,plan.panel!!))}
                    else {assertEquals(n,plan.tiles.size);assertTrue(plan.tiles.all{inside(it,area)&&!intersects(it,body)})
                        assertTrue(plan.tiles.indices.all{i->(i+1 until plan.tiles.size).none{j->intersects(plan.tiles[i],plan.tiles[j])}})}
                }
            }
        }
    }
    @Test fun profilesHaveBoundedEffectsAndDistinctMotion(){
        val fingerprints=mutableSetOf<List<Float>>()
        for(profile in AnywhereMotionStyle.entries){
            val marks=(0..100).map{step->profile.spatial(profile.openMs*step/100_000f,profile.openMs)}
            val effects=(0..100).map{step->profile.effect(profile.openMs*step/100_000f,profile.openMs)}
            assertEquals(0f,marks.first(),.001f);assertEquals(1f,marks.last(),.001f)
            assertTrue(marks.all{it in -.001f..1.15f});assertTrue(effects.all{it in 0f..1f});assertTrue(effects.zipWithNext().all{(a,b)->b>=a})
            assertEquals(1f,profile.effect(profile.closeMs/1000f,profile.closeMs),.001f);assertTrue(fingerprints.add(marks))
        }
    }
}
