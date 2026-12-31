package ly.anoma.hex.verify

import java.io.File
import ly.anoma.hex.own.CaptureClock
import ly.anoma.hex.own.InkMode
import ly.anoma.hex.own.InkMotion
import ly.anoma.hex.own.RecordingLease

/** Actual production pause clock, exact upstream fade/laser intervals and OS lock routing. */
internal object Recording {
    enum class Event { Tick, Pause, Resume, Stop }
    @JvmStatic fun main(args:Array<String>){
        var traces=0
        val trace=ArrayList<Event>()
        fun go(depth:Int){
            if(depth>0){for(e in Event.entries){trace.add(e);go(depth-1);trace.removeAt(trace.lastIndex)};return}
            val clock=CaptureClock(100L);var now=100L;var elapsed=0L;var expected=CaptureClock.State.Recording
            for(e in trace){
                now+=83;if(expected==CaptureClock.State.Recording)elapsed+=83
                when(e){
                    Event.Pause->{check(clock.pause(now)==(expected==CaptureClock.State.Recording));if(expected==CaptureClock.State.Recording)expected=CaptureClock.State.Paused}
                    Event.Resume->{check(clock.resume(now)==(expected==CaptureClock.State.Paused));if(expected==CaptureClock.State.Paused)expected=CaptureClock.State.Recording}
                    Event.Stop->{check(clock.stop(now)==elapsed);expected=CaptureClock.State.Stopped}
                    Event.Tick->Unit
                }
                check(clock.state==expected&&clock.elapsed(now)==elapsed)
            };traces++
        }
        go(8)
        var pixels=0
        for(mode in InkMode.entries){var before=1f;for(t in 0L..2000L){val a=InkMotion.opacity(mode,t);check(a in 0f..before);before=a
            when(mode){InkMode.Permanent,InkMode.Pin->check(a==1f&&!InkMotion.animated(mode,t));InkMode.Fade->{if(t<=650)check(a==1f);if(t>=1300)check(a==0f&&!InkMotion.animated(mode,t))};InkMode.Laser->{if(t>=420)check(a==0f&&!InkMotion.animated(mode,t))}};pixels++}}
        val file=File(args[0],"synthetic-recording-lease.lock")
        repeat(128){val one=RecordingLease.take(file)?:error("missing owner");check(RecordingLease.take(file)==null);one.close();RecordingLease.take(file)!!.close()};file.delete()
        println("$traces paused/resumed/stopped recording-clock traces, $pixels actual ink fade/laser time samples, 128 exclusive OS file-lease cycles; zero broken")
    }
}
