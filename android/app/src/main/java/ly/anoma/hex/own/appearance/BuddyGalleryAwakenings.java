package ly.anoma.hex.own;

/** The gallery is a small habitat: a visited companion remains awake for a while after
 * another is chosen, blinks occasionally, then settles to sleep. Six local timestamps,
 * no per-key/text state, no persistent history and no continuous idle animation clock. */
public final class BuddyGalleryAwakenings {
    private static final long AWAKE_MS=15500, MIN_GRACE_MS=3200;
    private static final long FIRST_BLINK_MS=3100,SECOND_BLINK_MS=8600,BLINK_HALF_MS=78;
    private static final long SELECTED_FIRST=BuddyHabitat.DURATION+850,SELECTED_SECOND=BuddyHabitat.DURATION+4600;
    private static final long NONE=Long.MIN_VALUE/4;
    private static final BuddyArt.Kind[] KINDS=BuddyArt.Kind.values();
    private final long[] chosenAt=new long[KINDS.length];
    private final long[] sleepAt=new long[chosenAt.length];
    private BuddyArt.Kind selected;
    private long replayToken=NONE;

    public BuddyGalleryAwakenings(){java.util.Arrays.fill(chosenAt,NONE);java.util.Arrays.fill(sleepAt,NONE);}
    public void choose(BuddyArt.Kind next,long now){
        if(next==selected)return;
        if(next==null){
            // Off quiets the entire habitat in one short, deliberate sleep
            // transition. The real keyboard companion disappears immediately.
            for(int i=0;i<chosenAt.length;i++)if(chosenAt[i]!=NONE&&(sleepAt[i]==NONE||sleepAt[i]>now))sleepAt[i]=now;
            selected=null;return;
        }
        if(selected!=null){int i=selected.ordinal();sleepAt[i]=Math.max(now+MIN_GRACE_MS,chosenAt[i]+AWAKE_MS);}
        selected=next;int i=next.ordinal();chosenAt[i]=now;sleepAt[i]=NONE;
    }
    /** The selected card's new replay gets a fresh finite idle performance.
     * Scrolling or changing Android's motion policy must not reset its age. */
    public void chooseReplay(BuddyArt.Kind kind,long token,long now){
        if(kind!=selected){choose(kind,now);replayToken=token;}
        else if(token!=replayToken){replayToken=token;if(kind!=null)chosenAt[kind.ordinal()]=now;}
    }
    public float sleep(BuddyArt.Kind kind,long now){
        if(kind==selected)return 0;
        long at=sleepAt[kind.ordinal()];
        if(at==NONE)return 1;
        return BuddyMath.clamp((now-at)/(float)BuddyHabitat.RETIRE_MS,0,1);
    }
    private long blinkAt(BuddyArt.Kind kind,long after){
        return chosenAt[kind.ordinal()]+after+kind.ordinal()*113L;
    }
    private static float blink(long now,long centre){return 1-BuddyMath.smooth(Math.abs(now-centre)/(float)BLINK_HALF_MS);}
    public float blink(BuddyArt.Kind kind,long now){
        if(chosenAt[kind.ordinal()]==NONE)return 0;
        if(kind==selected)return Math.max(blink(now,blinkAt(kind,SELECTED_FIRST)),blink(now,blinkAt(kind,SELECTED_SECOND)));
        if(sleep(kind,now)>0)return 0;
        return Math.max(blink(now,blinkAt(kind,FIRST_BLINK_MS)),blink(now,blinkAt(kind,SECOND_BLINK_MS)));
    }
    /** Only wake on a finite blink transition or a sleep deadline. The selected tile has
     * its own short demonstration; every untouched/sleeping tile stays static. */
    public long delay(long now){
        long next=Long.MAX_VALUE;
        for(BuddyArt.Kind kind:KINDS){
            int i=kind.ordinal();
            // A selected creature also has two small, finite post-show blinks.
            // There is no permanent gallery animating in the background.
            if(kind==selected){
                for(int j=0;j<2;j++){
                    long centre=blinkAt(kind,j==0?SELECTED_FIRST:SELECTED_SECOND),start=centre-BLINK_HALF_MS,end=centre+BLINK_HALF_MS;
                    if(now>=start&&now<end)return 24;
                    if(now<start)next=Math.min(next,start);
                }
                continue;
            }
            long sleeping=sleepAt[i];
            if(sleeping==NONE||now>=sleeping+BuddyHabitat.RETIRE_MS)continue;
            if(now>=sleeping)return 24;
            next=Math.min(next,sleeping);
            for(int j=0;j<2;j++){
                long centre=blinkAt(kind,j==0?FIRST_BLINK_MS:SECOND_BLINK_MS),start=centre-BLINK_HALF_MS,end=centre+BLINK_HALF_MS;
                if(now>=start&&now<end&&now<sleeping)return 24;
                if(now<start&&start<sleeping)next=Math.min(next,start);
            }
        }
        return next==Long.MAX_VALUE?-1:Math.max(1,next-now);
    }
}
