package ly.anoma.hex.own

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test

class InkPressureTest {
    @Test fun lightAndFirmUseSelectedBrushWithAVisibleRange(){
        val pen=InkPressure(0f,1f,6f)
        val light=pen.read(.05f,0).width
        val firm=(1..20).map{pen.read(.95f,it*8L).width}
        assertTrue(firm.zipWithNext().all{(a,b)->b>=a})
        assertTrue(firm.last()>light*3)
        assertTrue(firm.last()<=12f)
        val fade=(21..40).map{pen.read(.05f,it*8L).width}
        assertTrue(fade.zipWithNext().all{(a,b)->b<=a})
        assertEquals(light,fade.last(),.05f)
    }
    @Test fun calibratedPressureAndReleaseDoNotCreateSyntheticZero(){
        val pen=InkPressure(.2f,1.4f,4f)
        assertEquals(500,pen.read(.8f,0).pressure)
        assertEquals(1000,pen.read(5f,8).pressure)
        val up=pen.read(0f,16,released=true)
        assertEquals(1000,up.pressure)
        assertEquals(1000,pen.read(Float.NaN,24).pressure)
        assertTrue(up.width in .75f..24f)
    }
    @Test fun onlyKnownStylusWithRealAxisVaries(){
        assertTrue(InkPressure.eligible(MotionEvent.TOOL_TYPE_STYLUS,0f,1f))
        assertFalse(InkPressure.eligible(MotionEvent.TOOL_TYPE_FINGER,0f,1f))
        assertFalse(InkPressure.eligible(MotionEvent.TOOL_TYPE_UNKNOWN,0f,1f))
        assertFalse(InkPressure.eligible(MotionEvent.TOOL_TYPE_ERASER,0f,1f))
        assertFalse(InkPressure.eligible(MotionEvent.TOOL_TYPE_STYLUS,1f,1f))
        assertFalse(InkPressure.eligible(MotionEvent.TOOL_TYPE_STYLUS,Float.NaN,1f))
    }
}
