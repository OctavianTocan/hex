package ly.anoma.hex.own;

import static ly.anoma.hex.own.BuddyMath.*;

/** A tiny bounded stage for the six companions. It receives positions and a monotonic clock only.
 * Rapid taps can overlap, while the flying character remains one continuous body. The last marks
 * fade independently; there is no per-letter identifier, editor content or persistent activity. */
public final class BuddyMotion {
    private static final long NEVER=Long.MIN_VALUE/4;
    private static final int CAPACITY=24;
    static final long MARK_LIFE=2700, MARK_HOLD=1500;
    public static final long SETTLE_MS=MARK_LIFE+250;
    private static final int MAX_LIMBS=3;
    static final class Beat {
        float x,y,markX,markY;
        long at=NEVER,impact;
        int seed;
    }
    private static final class Pose {float x,y,vx,vy,tilt,travel;}
    private static final class Expression {float y,tilt,squash,exert,gazeX,gazeY,eyes,rightEye,flap;}
    private final BuddyArt art=new BuddyArt();
    private final Beat[] beats=new Beat[CAPACITY];
    private final BuddyEffects effects=new BuddyEffects();
    private final Expression expression=new Expression();
    private final Pose flying=new Pose(),previous=new Pose();
    private int next=0,serial=0;
    private long started=NEVER,lastAt=NEVER;
    private float fromX,fromY,toX,toY,startVx,startVy;
    private long flightAt=NEVER;
    private int travelMs=110;

    public BuddyMotion(){for(int i=0;i<CAPACITY;i++)beats[i]=new Beat();}
    public void clear(){
        for(Beat b:beats){b.at=NEVER;b.impact=0;b.seed=0;b.x=b.y=b.markX=b.markY=0f;}
        next=serial=0;lastAt=started=flightAt=NEVER;
        fromX=fromY=toX=toY=startVx=startVy=0f;
        flying.x=flying.y=flying.vx=flying.vy=flying.tilt=flying.travel=0f;
        previous.x=previous.y=previous.vx=previous.vy=previous.tilt=previous.travel=0f;
        effects.clear();
    }

    /** Sample the previous flight before retargeting. The bee never teleports back to its starting perch on a new tap. */
    public void tap(BuddyArt.Kind kind,float x,float y,float hx,float hy,float radius,long now){
        tapKey(kind,x,y,y,radius,hx,hy,radius,now);
    }
    /** The stroke lands on an actual key face; its mark appears near the lower edge instead
     * of replacing the glyph. Repeated taps stagger marks without retaining character IDs. */
    public void tapKey(BuddyArt.Kind kind,float x,float y,float markY,float markHalfWidth,
                       float hx,float hy,float radius,long now){
        if(started==NEVER)started=now;
        int repeated=0;for(Beat old:beats)
            if(old.at!=NEVER&&now-old.at<MARK_LIFE&&Math.abs(old.x-x)<radius*.32f&&Math.abs(old.y-y)<radius*.32f)repeated++;
        Beat b=beats[next];next=(next+1)%CAPACITY;
        int slot=repeated%5;float offset=(slot==0?-.18f:slot==1?.28f:slot==2?-.58f:slot==3?.62f:0f)*radius;
        float bounded=Math.max(0,markHalfWidth-radius*.38f);
        b.at=now;b.seed=++serial;b.x=x;b.y=y;b.markX=x+clamp(offset,-bounded,bounded);b.markY=markY;
        b.impact=now+kind.strikeMs+(kind==BuddyArt.Kind.CORAL?16:0);
        if(kind==BuddyArt.Kind.POLLEN){
            position(now,radius,hx,hy,flying);position(now-12,radius,hx,hy,previous);
            fromX=flying.x;fromY=flying.y;toX=x;toY=y-radius*.92f;
            startVx=clamp((flying.x-previous.x)/12f,-radius*.09f,radius*.09f);
            startVy=clamp((flying.y-previous.y)/12f,-radius*.09f,radius*.09f);
            float cadence=lastAt==NEVER?190f:clamp(now-lastAt,60,220);
            travelMs=(int)clamp(61+length(toX-fromX,toY-fromY)/(radius*.095f),78,Math.min(170,cadence*.83f+20));
            flightAt=now;b.impact=now+travelMs;
        }
        lastAt=now;
    }
    private void position(long now,float r,float hx,float hy,Pose pose){
        if(flightAt==NEVER){pose.x=hx;pose.y=hy;pose.vx=pose.vy=pose.tilt=pose.travel=0;return;}
        long age=Math.max(0,now-flightAt);float x,y,vx,vy;
        if(age<travelMs){
            float u=age/(float)travelMs;
            boolean takingOff=Math.abs(fromX-hx)<r*.40f&&fromY<hy+r*.58f&&toY>hy+r*.4f;
            float controlX=takingOff?fromX:fromX+startVx*travelMs/3f;
            float controlY=fromY+startVy*travelMs/3f+(takingOff?r*1.45f:-r*.23f);
            float tailX=mix(fromX,toX,.74f),tailY=toY-r*.28f;
            x=cubic(fromX,controlX,tailX,toX,u);y=cubic(fromY,controlY,tailY,toY,u);
            vx=derivative(fromX,controlX,tailX,toX,u)/travelMs;vy=derivative(fromY,controlY,tailY,toY,u)/travelMs;
            pose.travel=1;
        }else if(age<travelMs+78){x=toX;y=toY+sin((age-travelMs)/78f*PI)*r*.12f;vx=vy=0;pose.travel=.50f;}
        else if(age<travelMs+78+285){
            float u=(age-travelMs-78)/285f;
            x=cubic(toX,toX,hx,hx,u);y=cubic(toY,toY-r*.24f,hy+r*1.37f,hy,u);
            vx=derivative(toX,toX,hx,hx,u)/285f;vy=derivative(toY,toY-r*.24f,hy+r*1.37f,hy,u)/285f;
            pose.travel=1;
        }else{x=hx;y=hy;vx=vy=0;pose.travel=0;}
        pose.x=x;pose.y=y;pose.vx=vx;pose.vy=vy;pose.tilt=clamp(vx/r*170,-20,20);
    }

    private Beat latest(){if(lastAt==NEVER)return null;Beat b=beats[(next+CAPACITY-1)%CAPACITY];return b.at==lastAt?b:null;}
    /** True when a short, clearly visible animation deserves a faster frame clock. */
    public boolean movingFast(BuddyArt.Kind kind,long now){return lastAt!=NEVER && now-lastAt<kind.reactionMs;}
    private long idleAge(long now){
        if(started==NEVER)started=now;
        long base=lastAt!=NEVER?lastAt:started;
        return Math.max(0,now-base);
    }
    /** A short active clock, a slower residual-mark clock, or one future idle expression.
     * Each character has its own tiny finite idle action rather than a constant redraw. */
    public long delay(BuddyArt.Kind kind,long now){
        if(started==NEVER)started=now;
        if(movingFast(kind,now))return 20;
        if(lastAt!=NEVER&&now-lastAt<MARK_LIFE+210)return 54;
        long age=idleAge(now);int period=kind.idlePeriodMs;long cycle=age%period;
        if(age>=period&&cycle<kind.idleWindowMs)return 32;
        return Math.max(100,period-cycle);
    }
    private void idleExpression(BuddyArt.Kind kind,float hy,float r,long now){
        Expression p=expression;long age=idleAge(now);int period=kind.idlePeriodMs,window=kind.idleWindowMs;
        if(age<period)return;
        long cycle=age%period;if(cycle>=window)return;
        float phase=cycle/(float)window,arch=sin(phase*PI);
        switch(kind){
            case RIPPLE:
                p.eyes=p.rightEye=1-.94f*bell(cycle,160,79);
                p.squash=.35f*sin(phase*PI*2)*arch;p.y=hy-r*.035f*arch;
                p.tilt=3.0f*sin(phase*PI*2)*arch;break;
            case HOPS:
                p.eyes=1-.96f*Math.max(bell(cycle,112,64),bell(cycle,256,57));
                p.rightEye=1-.94f*Math.max(bell(cycle,119,63),bell(cycle,264,56));
                p.squash=.18f*arch;p.y=hy+r*.037f*arch;break;
            case CORAL:
                p.eyes=1-.95f*bell(cycle,155,79);p.rightEye=1-.83f*bell(cycle,168,75);
                p.y=hy+r*.027f*arch;p.tilt=2.6f*sin(phase*PI*2)*arch;p.squash=.18f*arch;break;
            case NIMBUS:
                p.eyes=p.rightEye=1-.93f*bell(cycle,230,92);
                p.squash=-.38f*arch;p.y=hy-r*.055f*arch;break;
            case POLLEN:
                p.eyes=p.rightEye=1-.90f*bell(cycle,185,69);
                p.y=hy-r*.064f*arch;p.tilt=2.0f*sin(phase*PI*2)*arch;
                p.flap=sin(cycle/13f)*arch;p.squash=-.14f*arch;break;
            case GLIMMER:
                p.eyes=1-.93f*bell(cycle,203,87);p.rightEye=1-.35f*bell(cycle,239,99);
                p.y=hy-r*.075f*arch;p.tilt=-3.2f*sin(phase*PI*2)*arch;p.squash=-.14f*arch;break;
        }
    }
    private static float bell(long age,float center,float halfWidth){
        return 1-smooth(Math.abs(age-center)/halfWidth);
    }
    private void express(BuddyArt.Kind kind,Beat latest,long age,float hx,float hy,float r,long now){
        Expression p=expression;
        p.gazeX=latest==null?0:clamp((latest.x-hx)/(r*8),-1,1)*fading(age,210,680);
        p.gazeY=latest==null?0:clamp((latest.y-hy)/(r*8),-1,1)*fading(age,210,680);
        p.eyes=1;p.rightEye=1;p.flap=0;p.y=hy;p.tilt=0;p.squash=0;p.exert=0;
        switch(kind){
            case RIPPLE:
                p.squash=.74f*bell(age,24,28)-.48f*bell(age,88,58)+.23f*bell(age,170,54);
                p.y=hy+r*(.08f*bell(age,24,28)-.16f*bell(age,95,85));p.tilt=-p.gazeX*6f*bell(age,100,150);
                p.exert=bell(age,98,130);break;
            case HOPS:
                p.squash=.37f*bell(age,16,24)-.45f*bell(age,82,60)+.22f*bell(age,176,70);
                p.y=hy+r*(.08f*bell(age,18,28)-.06f*bell(age,90,90));
                p.tilt=p.gazeX*5f*bell(age,85,110);p.exert=.84f*bell(age,92,100)+.19f*bell(age,175,85);
                break;
            case CORAL:
                p.squash=.39f*bell(age,21,34)-.36f*bell(age,88,72)+.21f*bell(age,198,75);
                p.y=hy+r*.09f*bell(age,22,44);p.tilt=p.gazeX*7.5f*bell(age,91,127);
                p.exert=bell(age,94,141);break;
            case NIMBUS:
                p.squash=.61f*bell(age,33,45)-.49f*bell(age,94,58)+.20f*bell(age,153,53);
                p.y=hy+r*(.07f*bell(age,33,43)-.12f*bell(age,90,68));p.tilt=p.gazeX*4f*bell(age,92,100);
                p.exert=bell(age,63,112);break;
            case GLIMMER:
                p.squash=-.38f*bell(age,108,115)+.26f*bell(age,241,94);
                p.y=hy-r*.21f*bell(age,112,160);p.tilt=-p.gazeX*8f*bell(age,114,175);
                p.exert=bell(age,103,170);break;
            case POLLEN:
                p.squash=.37f*bell(age,140,80)-.13f*bell(age,52,54);
                p.exert=bell(age,130,220);break;
        }
        if(age>=72&&age<150&&latest!=null&&latest.seed%5==0){
            p.eyes=Math.min(p.eyes,.36f+Math.abs(age-110)/55f);
            p.rightEye=Math.min(p.rightEye,.40f+Math.abs(age-116)/56f);
        }
        if(kind==BuddyArt.Kind.GLIMMER&&latest!=null&&latest.seed%4==0&&age<160)p.rightEye=1-.85f*bell(age,90,65);
        if(age>710)idleExpression(kind,hy,r,now);
    }
    private float mouthX(float hx,float r,Expression p){
        float a=p.tilt*PI/180f;return hx-sin(a)*r*(1-p.squash*.12f)*.10f;
    }
    private float mouthY(float r,Expression p){
        float a=p.tilt*PI/180f;return p.y+cos(a)*r*(1-p.squash*.12f)*.10f;
    }
    public void draw(BuddyArt.Surface c,BuddyArt.Kind kind,float l,float top,float right,float bottom,float hx,float hy,float r,long now,boolean animate){
        drawStage(c,kind,l,top,right,bottom,-1,0,0,hx,hy,r,now,animate);
    }
    public void drawKeyboard(BuddyArt.Surface c,BuddyArt.Kind kind,float l,float top,float right,float bottom,float keyTop,
                             float perchLeft,float perchRight,float hx,float hy,float r,long now,boolean animate){
        drawStage(c,kind,l,top,right,bottom,keyTop,perchLeft,perchRight,hx,hy,r,now,animate);
    }
    private void drawStage(BuddyArt.Surface c,BuddyArt.Kind kind,float l,float top,float right,float bottom,float keyTop,
                           float perchLeft,float perchRight,float hx,float hy,float r,long now,boolean animate){

        if(r<=0||right-l<r*3||bottom-top<r*2)return;
        c.save();
        if(keyTop>top&&keyTop<bottom&&perchLeft<perchRight)c.clipKeyboard(l,top,right,bottom,keyTop,perchLeft,perchRight);
        else c.clip(l,top,right,bottom);
        if(!animate){art.portrait(c,kind,hx,hy,r,true);c.restore();return;}
        if(started==NEVER)started=now;
        Beat latest=latest();long age=latest!=null?Math.max(0,now-latest.at):Long.MAX_VALUE;
        express(kind,latest,age,hx,hy,r,now);
        Expression p=expression;
        for(int i=0;i<CAPACITY;i++){Beat b=beats[(next+i)%CAPACITY];if(b.at!=NEVER)effects.marks(c,kind,b,now,r);}
        int limit=kind==BuddyArt.Kind.CORAL?MAX_LIMBS:kind==BuddyArt.Kind.HOPS?1:kind==BuddyArt.Kind.NIMBUS?1:2;
        int live=0;for(int i=1;i<=CAPACITY&&live<limit;i++){
            Beat b=beats[(next+CAPACITY-i)%CAPACITY];long life=now-b.at;
            if(b.at==NEVER||life<0||life>=kind.reactionMs||kind==BuddyArt.Kind.POLLEN)break;
            live++;
        }
        for(int i=live;i>=1;i--){
            Beat b=beats[(next+CAPACITY-i)%CAPACITY];long life=now-b.at;
            switch(kind){case RIPPLE:effects.splash(c,b,hx,p.y,r,life,keyTop,perchLeft,perchRight);break;case HOPS:break;
                case CORAL:effects.tentacle(c,b,hx,p.y,r,life,keyTop,perchLeft,perchRight,l,right);break;case NIMBUS:effects.lightning(c,b,hx,p.y,r,life);break;
                case GLIMMER:effects.wisp(c,b,hx,p.y,r,life,keyTop,perchLeft,perchRight);break;case POLLEN:break;}
        }
        if(kind==BuddyArt.Kind.POLLEN){
            position(now,r,hx,hy,flying);float x=clamp(flying.x,l+r,right-r),y=clamp(flying.y+(p.y-hy),top+r*1.12f,bottom-r);
            float flap=flying.travel>0?sin((now%10000L)/11f)*flying.travel:p.flap;
            art.portraitEyes(c,kind,x,y,r,p.eyes,p.rightEye,p.gazeX,p.gazeY,p.exert,flying.tilt+p.tilt,p.squash,flap);
        }else{
            art.portraitEyes(c,kind,hx,p.y,r,p.eyes,p.rightEye,p.gazeX,p.gazeY,p.exert,p.tilt,p.squash,0);
            // Put the tongue on the front of the frog's articulated mouth, not behind its belly.
            if(kind==BuddyArt.Kind.HOPS&&latest!=null&&live>0)
                effects.frogTongue(c,latest,mouthX(hx,r,p),mouthY(r,p),r,age,keyTop,perchLeft,perchRight);
        }
        c.restore();
    }
    /** The gallery may render the exact same artwork asleep or awake without creating a typing reaction. */
    public void portrait(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,boolean awake){art.portrait(c,kind,x,y,r,awake);}
    public void wake(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float progress){
        float t=clamp(progress,0,1);float bounce=sin(t*PI);
        art.portrait(c,kind,x,y-r*.055f*bounce,r,smooth(t),0,0,.24f*bounce,0,-.31f*bounce,0);
    }
}
