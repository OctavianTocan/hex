package ly.anoma.hex.verify

import java.io.File
import ly.anoma.hex.own.CaptureClock
import ly.anoma.hex.own.InkMode
import ly.anoma.hex.own.InkMotion
import ly.anoma.hex.own.RecordingLease
import ly.anoma.hex.own.GapCause
import ly.anoma.hex.own.MeetingBoundary
import ly.anoma.hex.own.MeetingGap
import ly.anoma.hex.own.MeetingReasons
import ly.anoma.hex.own.MeetingRules
import org.json.JSONObject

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
        meetingBoundaries(File(args[0], "synthetic-meeting-gap.json"))
        println("$traces paused/resumed/stopped recording-clock traces, $pixels actual ink fade/laser time samples, 128 exclusive OS file-lease cycles; zero broken")
    }

    private enum class MeetingEvent { ManualOn, ManualOff, DictationOn, DictationOff, Fail, Read, GapRead, StaleRead, Stop }
    private fun meetingBoundaries(file: File) {
        val trace=ArrayList<MeetingEvent>()
        var traces=0
        fun replay() {
            var control=MeetingRules.Control(); val boundary=MeetingBoundary()
            var manual=false; var dictation=false; var stopped=false; var epoch=0L
            val pending=mutableSetOf("start")
            fun open()=!manual&&!dictation&&!stopped
            for (event in trace) {
                val before=Triple(manual,dictation,stopped); val old=control
                when (event) {
                    MeetingEvent.ManualOn->{if(!stopped)manual=true;control=control.hold(MeetingRules.Hold.Person)}
                    MeetingEvent.ManualOff->{manual=false;control=control.release(MeetingRules.Hold.Person)}
                    MeetingEvent.DictationOn->{if(!stopped)dictation=true;control=control.hold(MeetingRules.Hold.Dictation)}
                    MeetingEvent.DictationOff->{dictation=false;control=control.release(MeetingRules.Hold.Dictation)}
                    MeetingEvent.Stop->{manual=false;dictation=false;stopped=true;control=control.stop()}
                    MeetingEvent.Fail->{if(open())pending += "microphone";boundary.microphoneFailed(epoch,control)}
                    MeetingEvent.Read, MeetingEvent.GapRead->{
                        val missing=if(event==MeetingEvent.GapRead)1600L else 0L
                        val expected=if(!open())null else {
                            val found=if(missing>0)pending.toSet().ifEmpty{setOf("unknown")} else pending.toSet()-"start"
                            pending.clear();found
                        }
                        val actual=boundary.accept(epoch,control,missing)?.map{it.wire}?.toSet()
                        check(actual==expected){"block acceptance/cause union: $trace $event $actual != $expected"}
                    }
                    MeetingEvent.StaleRead->{check(boundary.accept(epoch-1,control,1600)==null)}
                }
                if(before!=Triple(manual,dictation,stopped)){
                    epoch++;if(manual)pending += "manual";if(dictation)pending += "dictation"
                    boundary.changed(old,control)
                }
                check(boundary.epoch==epoch && control.open==open()){"hold or epoch: $trace $event"}
                check(boundary.pending.map{it.wire}.toSet()==pending){"pending gap causes: $trace $event"}
            }
            check(boundary.end().map{it.wire}.toSet()==pending.toSet()-"start" && boundary.pending.isEmpty())
            traces++
        }
        fun go(depth:Int){if(depth==0){replay();return};for(e in MeetingEvent.entries){trace.add(e);go(depth-1);trace.removeAt(trace.lastIndex)}}
        go(6)
        var files=0
        try {
            for(mask in 1 until (1 shl GapCause.entries.size)) {
                val causes=GapCause.entries.filterIndexed{i,_->mask and (1 shl i)!=0}.toSet()
                for(duration in listOf(0L,380L,60_000L)) {
                    val original=MeetingGap(1234L,duration,causes)
                    file.writeText(original.json().toString());val read=MeetingGap.read(JSONObject(file.readText()))
                    check(read.startMs==1234L&&read.durationMs==duration&&read.causes==causes)
                    check(MeetingReasons.readGap(null,read.why)==causes);files++
                }
            }
            check(MeetingGap.read(JSONObject().put("start_ms",42).put("duration_ms",10)).causes==setOf(GapCause.Unknown))
            check(MeetingGap.read(JSONObject().put("why","paused")).causes==setOf(GapCause.Manual))
            check(MeetingGap.read(JSONObject().put("why","dictation")).causes==setOf(GapCause.Dictation))
            check(MeetingReasons.readGap(listOf("manual","unrecognized"),"dictation")==setOf(GapCause.Manual,GapCause.Unknown))
        } finally {file.delete()}
        val unknown=MeetingReasons.readHolds(null,true)
        check(unknown==setOf(MeetingRules.Hold.Unknown)&&MeetingReasons.state(unknown)==MeetingReasons.State.Unknown)
        val held=MeetingRules.Control(unknown)
        check(!held.release(MeetingRules.Hold.Person).release(MeetingRules.Hold.Dictation).release(MeetingRules.Hold.Unknown).open)
        val both=MeetingReasons.readHolds(listOf("manual","dictation"),true)
        check(MeetingReasons.state(both)==MeetingReasons.State.Both && MeetingReasons.holdNames(both)==listOf("manual","dictation"))
        check(MeetingReasons.readHolds(emptyList(),false).isEmpty())
        check(MeetingReasons.readHolds(listOf("unknown-future"),false)==unknown)
        println("$traces actual meeting pause, epoch and pending-gap oracle traces; $files actual legacy/explicit reason-set JSON file roundtrips; unknown/dual hold controls; 0 broken")
    }
}
