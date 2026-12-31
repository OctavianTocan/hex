package ly.anoma.hex.verify

import ly.anoma.hex.keyboard.WalkieTurn

/** Actual production transition kernel. A trace contains stale and foreign callbacks, repeated controls, failed writes,
 * and a field changing during a successful synchronous commit. No host editor is involved in this bounded replay. */
internal object Walkie {
    enum class Event { Begin, BeginWrong, Finish, Result, Stale, ResultWrong, Silence, Settled, Cancel, InsertOK, InsertFailed, InsertWrong, InsertCloses, InsertReenter, Read, ReadDone, Close }
    @JvmStatic fun main(args: Array<String>) {
        val depth=args.firstOrNull()?.toInt()?:5
        val events=Event.entries;val trace=ArrayList<Event>();var runs=0L;var attempts=0L;var success=0L
        fun replay() {
            val turn=WalkieTurn(42); val commits=HashSet<Long>()
            for(e in trace) {
                val before=turn.state;val generation=turn.generation;val words=turn.draft
                when(e){
                    Event.Begin,Event.BeginWrong->{ val owner=if(e==Event.Begin)42 else 41;val take=turn.begin(owner);check((take!=null)==(owner==42&&before==WalkieTurn.State.Idle));if(take!=null)check(take>generation) }
                    Event.Finish->check(turn.finish(42)==(before==WalkieTurn.State.Recording))
                    Event.Result,Event.Stale,Event.ResultWrong,Event.Silence->{ val owner=if(e==Event.ResultWrong)41 else 42;val token=if(e==Event.Stale)generation-1 else generation;val text=if(e==Event.Silence)"" else "hello, draft $generation"; val accepted=turn.heard(owner,token,text);check(accepted==(before in setOf(WalkieTurn.State.Recording,WalkieTurn.State.Decoding)&&owner==42&&token==generation&&text.isNotBlank()));if(accepted)check(turn.draft==text)else check(turn.draft==words) }
                    Event.Settled->turn.settled(42)
                    Event.Cancel->turn.discard()
                    Event.InsertOK,Event.InsertFailed,Event.InsertWrong,Event.InsertCloses,Event.InsertReenter->{var called=0;val owner=if(e==Event.InsertWrong)41 else 42;val done=turn.insert(owner){ draft->called++;attempts++;check(draft==words);check(before==WalkieTurn.State.Review&&owner==42);if(e==Event.InsertCloses)turn.close();if(e==Event.InsertReenter)check(!turn.insert(owner){error("reentered commit")});if(e==Event.InsertFailed)false else{check(commits.add(generation));success++;true}};check(called==if(before==WalkieTurn.State.Review&&owner==42)1 else 0);check(done==(called==1&&e!=Event.InsertFailed));if(called==1&&e==Event.InsertFailed)check(turn.draft==words&&turn.state==WalkieTurn.State.Review) }
                    Event.Read->check(turn.read(42)==(before==WalkieTurn.State.Idle))
                    Event.ReadDone->turn.readEnded()
                    Event.Close->turn.close()
                }
                if(before==WalkieTurn.State.Closed)check(turn.state==WalkieTurn.State.Closed)
                check((turn.state==WalkieTurn.State.Review)==(turn.draft!=null));check(turn.generation>=generation)
            }
            runs++
        }
        fun go(n:Int){ if(n==0){replay();return};for(e in events){trace.add(e);go(n-1);trace.removeAt(trace.lastIndex)} }
        go(depth)
        println("$runs bounded conversation sequences, $attempts explicit editor insert attempts, $success successful draft commits, zero accidental/duplicate commits or stale accepted results")
    }
}
