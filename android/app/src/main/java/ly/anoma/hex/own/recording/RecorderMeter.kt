package ly.anoma.hex.own

import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.sqrt

/** Ephemeral display-only level from PCM that has already passed the real
 * capture boundary. No new microphone read, saved audio or telemetry. */
internal class RecorderMeter {
    @Volatile private var moment=0L
    @Volatile private var level=0f
    fun accepted(samples:ShortArray,count:Int){
        var peak=0;var i=0
        val end=count.coerceIn(0,samples.size)
        while(i<end){peak=maxOf(peak,abs(samples[i].toInt()));i+=8}
        level=normalized(peak);moment=SystemClock.elapsedRealtime()
    }
    fun clear(){moment=0L;level=0f}
    fun current():Float?=if(SystemClock.elapsedRealtime()-moment in 0L..300L&&moment>0)level else null
    companion object {
        fun normalized(peak:Int)=sqrt((peak/32768f).coerceIn(0f,1f))
    }
}
