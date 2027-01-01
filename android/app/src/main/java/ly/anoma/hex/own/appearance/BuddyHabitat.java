package ly.anoma.hex.own;

/** The real companion gallery stage: its tiny key ledge, wake transition, three sample touches
 * and sleeping poses share the same drawing commands on Android and in the desktop design view. */
public final class BuddyHabitat {
    public static final long GREETING_MS=920L,FIRST_TOUCH_MS=940L,LAST_TOUCH_MS=2920L,ACTIVE_ACTION_MS=970L,ACTIVE_PREVIEW_MS=LAST_TOUCH_MS+ACTIVE_ACTION_MS,DURATION=5900L,RETIRE_MS=510L,PREVIEW_DELETE_HOLD_MS=680L;
    private static final long[] TAPS={FIRST_TOUCH_MS,1540L,LAST_TOUCH_MS};
    private static final int[] SAMPLE_KEYS={0,2,0};
    private static final float[] CENTERS={.196f,.50f,.804f};
    private final BuddyMotion stage=new BuddyMotion(true);
    private long lastTime=-1;
    private int index;
    private BuddyArt.Kind kind;
    private boolean wasSelected;
    private float lastWidth=-1,lastHeight=-1;
    private static int mix(int a,int b,float t){
        int x=(int)((a>>>16&255)*(1-t)+(b>>>16&255)*t);
        int y=(int)((a>>>8&255)*(1-t)+(b>>>8&255)*t);
        int z=(int)((a&255)*(1-t)+(b&255)*t);
        return 0xff000000|x<<16|y<<8|z;
    }
    private void reset(BuddyArt.Kind next){stage.clear();index=0;lastTime=-1;kind=next;}
    private static float smooth(float u){u=Math.min(1,Math.max(0,u));return u*u*(3-2*u);}
    private static void z(BuddyArt.Surface c,float x,float y,float size,int colour,float alpha){
        c.line(x-size*.32f,y-size*.34f,x+size*.32f,y-size*.34f,colour,size*.16f,alpha);
        c.line(x+size*.32f,y-size*.34f,x-size*.32f,y+size*.34f,colour,size*.16f,alpha);
        c.line(x-size*.32f,y+size*.34f,x+size*.32f,y+size*.34f,colour,size*.16f,alpha);
    }
    public void draw(BuddyArt.Surface c,BuddyArt.Kind next,float width,float height,long time,
                     boolean selected,boolean animate,float restSleep,float restBlink,int base,int quiet,int accent){
        if(width<=1||height<=1)return;
        // Reconstruct the tiny synthetic timeline when the card changes size,
        // so a rotation/fold never leaves a stamp in the previous card geometry.
        if(kind!=next||time<lastTime||selected!=wasSelected||lastWidth!=width||lastHeight!=height||(!animate&&index>0))reset(next);
        lastTime=time;wasSelected=selected;lastWidth=width;lastHeight=height;
        float portraitShare=next==BuddyArt.Kind.POLLEN?.27f:next==BuddyArt.Kind.NIMBUS?.28f:next==BuddyArt.Kind.HOPS?.30f:.29f;
        float r=Math.min(width*portraitShare,height*portraitShare),homeX=width*.50f;
        float homeY=height*(next==BuddyArt.Kind.NIMBUS?.43f:next==BuddyArt.Kind.GLIMMER?.445f:next==BuddyArt.Kind.CORAL?.415f:next==BuddyArt.Kind.RIPPLE||next==BuddyArt.Kind.POLLEN?.43f:.45f);
        if(selected&&animate&&time<FIRST_TOUCH_MS){
            // In the supplied gallery the delighted character begins a little
            // above the ledge, then sinks into its ready pose before the first
            // tap. Match that breathing action, not an instantaneous flat smile.
            float start=next==BuddyArt.Kind.HOPS?.22f:next==BuddyArt.Kind.NIMBUS?.17f:next==BuddyArt.Kind.GLIMMER?.34f:.31f;
            float late=next==BuddyArt.Kind.HOPS?.10f:next==BuddyArt.Kind.NIMBUS?.095f:next==BuddyArt.Kind.GLIMMER?.21f:.18f;
            float settle=time<700?start+(late-start)*smooth(time/700f):late*(1-smooth((time-700)/(float)(FIRST_TOUCH_MS-700)));
            homeY-=r*settle;
        }
        float top=height*.665f,high=height*.272f,keyWidth=width*.299f,corner=Math.min(high*.25f,keyWidth*.22f);
        int normal=mix(base,quiet,.060f),low=mix(base,quiet,.10f),pressed=mix(base,accent,.16f);
        // A quiet shallow ledge beneath the star of each card. Fine seams keep
        // the three keys legible as a row without heavy competing squares.
        for(int i=0;i<3;i++){
            boolean down=false;
            if(selected&&animate)for(int j=0;j<TAPS.length;j++)
                if(SAMPLE_KEYS[j]==i&&time>=TAPS[j]&&time-TAPS[j]<145)down=true;
            float x=width*CENTERS[i]-keyWidth/2;
            c.rounded(x,top+high*.04f,x+keyWidth,top+high+high*.04f,corner,low,.48f);
            c.rounded(x,top,x+keyWidth,top+high,corner,down?pressed:normal,1);
        }
        if(!selected){
            float sleep=animate?smooth(restSleep):restSleep>=1?1f:0f;
            homeY-=r*.12f*sleep;
            if(sleep<=0)stage.rest(c,next,homeX,homeY,r,animate?restBlink:0f);
            else if(sleep<1)stage.sleep(c,next,homeX,homeY,r,sleep);
            else stage.portrait(c,next,homeX,homeY,r,false);
            int sleepInk=mix(accent,quiet,.25f);
            float zAlpha=smooth((sleep-.45f)/.55f);
            if(zAlpha>0){
                z(c,homeX+r*.91f,homeY-r*.62f,r*.22f,sleepInk,.72f*zAlpha);
                z(c,homeX+r*1.14f,homeY-r*.90f,r*.29f,sleepInk,.87f*zAlpha);
            }
            return;
        }
        if(!animate){stage.portrait(c,next,homeX,homeY,r,true);return;}
        if(time>=DURATION){stage.rest(c,next,homeX,homeY,r,restBlink);return;}
        if(time<GREETING_MS){stage.wake(c,next,homeX,homeY,r,time/(float)GREETING_MS);return;}
        while(index<TAPS.length&&time>=TAPS[index]){
            int target=SAMPLE_KEYS[index];
            // In the reference's card the creature travels towards the outer
            // little caps, with the mark near the lower corner. Use the actual
            // cap interior rather than an arbitrary centre-only effect.
            float x=width*(target==0?.17f:target==2?.83f:.50f),y=top+high*.53f;
            float mark=width*(target==0?.087f:target==2?.913f:.50f);
            stage.tapGallery(next,x,y,mark,top+high*.93f,keyWidth*.45f,homeX,homeY,r,TAPS[index]);index++;
        }
        stage.draw(c,next,0,0,width,height,homeX,homeY,r,time,true);
    }
}
