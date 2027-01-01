package ly.anoma.hex.own;

/** The real companion gallery stage: its tiny key ledge, wake transition, three sample touches
 * and sleeping poses share the same drawing commands on Android and in the desktop design view. */
public final class BuddyHabitat {
    public static final long GREETING_MS=850L,FIRST_TOUCH_MS=940L,DURATION=5900L,RETIRE_MS=510L;
    private static final long[] TAPS={FIRST_TOUCH_MS,1540L,2920L};
    private static final int[] SAMPLE_KEYS={0,2,0};
    private static final float[] CENTERS={.19f,.50f,.81f};
    private final BuddyMotion stage=new BuddyMotion();
    private long lastTime=-1;
    private int index;
    private BuddyArt.Kind kind;
    private boolean wasSelected;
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
        if(kind!=next||time<lastTime||selected!=wasSelected||(!animate&&index>0))reset(next);
        lastTime=time;wasSelected=selected;
        float r=Math.min(width*.27f,height*.27f),homeX=width*.50f,homeY=height*.34f;
        float top=height*.65f,high=height*.17f,keyWidth=width*.272f,corner=Math.min(high*.34f,keyWidth*.24f);
        int normal=mix(base,quiet,.115f),low=mix(base,quiet,.19f),pressed=mix(base,accent,.37f);
        // All cards have actual little key faces, not a featureless slab.
        for(int i=0;i<3;i++){
            boolean down=false;
            if(selected&&animate)for(int j=0;j<TAPS.length;j++)
                if(SAMPLE_KEYS[j]==i&&time>=TAPS[j]&&time-TAPS[j]<145)down=true;
            float x=width*CENTERS[i]-keyWidth/2;
            c.rounded(x,top+high*.075f,x+keyWidth,top+high+high*.075f,corner,low,.68f);
            c.rounded(x,top,x+keyWidth,top+high,corner,down?pressed:normal,1);
        }
        if(!selected){
            float sleep=animate?smooth(restSleep):restSleep>=1?1f:0f;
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
        if(time<GREETING_MS){stage.wake(c,next,homeX,homeY,r,time/(float)GREETING_MS);return;}
        while(index<TAPS.length&&time>=TAPS[index]){
            float x=width*CENTERS[SAMPLE_KEYS[index]],y=top+high*.5f;
            stage.tapKey(next,x,y,top+high*.82f,keyWidth*.5f,homeX,homeY,r,TAPS[index]);index++;
        }
        stage.draw(c,next,0,0,width,height,homeX,homeY,r,time,true);
    }
}
