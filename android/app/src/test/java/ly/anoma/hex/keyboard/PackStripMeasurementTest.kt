package ly.anoma.hex.keyboard

import ly.anoma.hex.own.KeyboardStats
import org.junit.Assert.*
import org.junit.Test

class PackStripMeasurementTest {
    private data class Event(val task:String,val result:String,val lang:String,val counts:Map<String,Long>)
    @Test fun proposalDrawAndPickAreDistinctAndTerminalIsUnique(){
        val session=KeyboardStats.Session();var now=1100L;val output=ArrayList<Event>()
        val trace=PackStripMeasurement(7,session,null,17,1000,{now},{session}){task,result,lang,_,counts->output.add(Event(task,result,lang,counts))}
        trace.query("en","early",mapOf("prefixMatches" to 2));trace.query("en","early",mapOf("prefixMatches" to 3))
        trace.query("es","settled",mapOf("prefixMatches" to 1))
        val pack=PackStripMeasurement.Source("Word",true,listOf("lab","bad raw text"),listOf("science"))
        val typed=PackStripMeasurement.Source("Typed",false,emptyList(),emptyList())
        trace.publish(true){listOf(typed,pack,null)};val old=trace.slot(2)!!
        trace.publish(false){listOf(typed,pack,null)};assertSame(old,trace.slot(2));old.draw();old.draw()
        trace.publish(true){listOf(typed,pack,null)};val next=trace.slot(2)!!;old.draw();now=1120;next.draw();next.draw();trace.pick(next,true);trace.finish("edited")
        assertEquals(3,output.size);val end=output.last();assertEquals("picked",end.result)
        assertEquals(2L,end.counts["publications"]);assertEquals(2L,end.counts["offeredPackSlots"]);assertEquals(2L,end.counts["drawnPackSlots"]);assertEquals(1L,end.counts["acceptedPackSlots"])
        assertEquals(1L,end.counts["pickedDrawn"]);assertEquals(2L,end.counts["pack_lab_drawn_slot"]);assertTrue(end.counts.keys.none{it.contains("bad raw text")});assertEquals(3L,end.counts["queryCalls"])
    }
    @Test fun staleSlotAndRevokedConsentCannotCreateAnImpression(){
        val session=KeyboardStats.Session();var allowed:KeyboardStats.Session?=session;val output=ArrayList<Event>()
        val trace=PackStripMeasurement(1,session,null,1,1000,{1001},{allowed}){task,result,lang,_,counts->output.add(Event(task,result,lang,counts))}
        val pack=PackStripMeasurement.Source("Word",true,listOf("lab"),emptyList())
        trace.publish(true){listOf(pack)};val stale=trace.slot(1)!!;trace.publish(true){listOf(pack)};stale.draw();assertFalse(stale.drawn)
        allowed=null;trace.slot(1)?.draw();trace.finish("field hidden");assertTrue(output.isEmpty())
    }
}
