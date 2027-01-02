package ly.anoma.hex.own

import ly.anoma.hex.keyboard.FloatingVoiceHold
import org.junit.Assert.*
import org.junit.Test

class FloatingRecordingOptionsTest {
    @Test fun tapOrHoldOnlyStartsOnceAndTheSamePointerReleases(){
        val g=FloatingVoiceHold();g.down(FloatingStartGesture.TapHold,100f,100f,1000,7,-1)
        assertFalse(g.due(1349,350));assertEquals(FloatingVoiceHold.Release.Tap,g.release(1100,7,350))
        g.down(FloatingStartGesture.TapHold,100f,100f,1000,7,-1)
        assertTrue(g.due(1350,350));g.started(true);assertFalse(g.due(1500,350))
        assertEquals(FloatingVoiceHold.Release.Finish,g.release(1600,7,350))
        g.down(FloatingStartGesture.TapHold,100f,100f,1000,7,-1);assertTrue(g.due(1350,350));g.started(false)
        assertEquals(FloatingVoiceHold.Release.None,g.release(1600,7,350))
        g.down(FloatingStartGesture.TapHold,100f,100f,1000,7,-1)
        assertFalse(g.motion(140f,100f,1200,7,350,10,56));assertEquals(FloatingVoiceHold.State.Moving,g.state)
        assertFalse(g.due(1400,350));assertEquals(FloatingVoiceHold.Release.Move,g.release(1600,7,350))
    }
    @Test fun slideCancelIsReversibleAndOwnerLossCannotFinish(){
        val g=FloatingVoiceHold();g.down(FloatingStartGesture.SlideCancel,100f,100f,1000,7,-1)
        assertTrue(g.due(1350,350));g.started(true)
        g.motion(40f,100f,1400,7,350,10,56);assertTrue(g.armed)
        g.motion(80f,100f,1430,7,350,10,56);assertFalse(g.armed)
        assertEquals(FloatingVoiceHold.Release.Finish,g.release(1500,7,350))
        g.down(FloatingStartGesture.SlideCancel,10f,100f,1000,7,1);assertTrue(g.due(1350,350));g.started(true)
        g.motion(70f,100f,1400,7,350,10,56);assertTrue(g.armed);assertEquals(FloatingVoiceHold.Release.Cancel,g.release(1500,7,350))
        g.down(FloatingStartGesture.SlideCancel,100f,100f,1000,7,-1);assertTrue(g.due(1350,350));g.started(true);g.clear()
        assertEquals(FloatingVoiceHold.Release.None,g.release(1500,7,350))
        g.down(FloatingStartGesture.SlideCancel,100f,100f,1000,7,-1);assertEquals(FloatingVoiceHold.Release.None,g.release(1400,7,350))
    }
    @Test fun actualMeterMappingIsBoundedMonotone(){
        assertEquals(0f,RecorderMeter.normalized(0),.001f);assertEquals(1f,RecorderMeter.normalized(32768),.001f)
        assertTrue((0..32768 step 127).map{RecorderMeter.normalized(it)}.zipWithNext().all{(a,b)->b>=a})
        assertEquals(0f,RecorderMeter.normalized(-1),.001f);assertEquals(1f,RecorderMeter.normalized(100000),.001f)
    }
}
