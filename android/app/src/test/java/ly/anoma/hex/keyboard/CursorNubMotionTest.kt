package ly.anoma.hex.keyboard

import org.junit.Assert.*
import org.junit.Test

class CursorNubMotionTest {
    @Test fun tapOrFastGlideNeverClaimsBeforeDeliberateNudge() {
        fun decision(ms:Long,travel:Float)=CursorNubMotion.decide(ms,120,travel)
        assertEquals(CursorNubMotion.Decision.Wait,decision(250,0f))
        assertEquals(CursorNubMotion.Decision.Wait,decision(60,.2f))
        assertEquals(CursorNubMotion.Decision.Pass,decision(50,.3f))
        assertEquals(CursorNubMotion.Decision.Pass,decision(150,.6f))
        assertEquals(CursorNubMotion.Decision.Claim,decision(140,.2f))
    }
    @Test fun axisHysteresisCenterReversalAndNoCatchUpBurst() {
        val m=CursorNubMotion()
        m.aim(.42f,.39f);assertEquals(CursorNubMotion.Direction.Right,m.step(1000));assertNull(m.step(1001))
        m.aim(.39f,.42f);assertNull(m.step(1100));assertEquals(CursorNubMotion.Direction.Right,m.step(1185))
        m.aim(.15f,.7f);assertEquals(CursorNubMotion.Direction.Down,m.step(1200))
        m.aim(.03f,-.04f);assertNull(m.step(1400));assertNull(m.untilNext(1400))
        m.aim(-.6f,.06f);assertEquals(CursorNubMotion.Direction.Left,m.step(1410))
        assertEquals(CursorNubMotion.Direction.Left,m.step(9000));assertNull(m.step(9000))
        m.reset();assertNull(m.step(10000))
    }
    @Test fun strongerPushSpeedsRepeatWithoutChangingFirstStep() {
        val slow=CursorNubMotion();val fast=CursorNubMotion()
        slow.aim(.2f,0f);fast.aim(1.05f,0f)
        for(m in listOf(slow,fast)){assertEquals(CursorNubMotion.Direction.Right,m.step(0));assertNull(m.step(184));assertEquals(CursorNubMotion.Direction.Right,m.step(185))}
        assertTrue(fast.untilNext(185)!! < slow.untilNext(185)!!)
    }
}
