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
    private static final long BEE_LINGER=430,BEE_RETURN=215;
    static final class Beat {
        float x,y,markX,markY,markRadius,spillX,spillY;
        long at=NEVER,impact,skipAt;
        int seed;
        boolean skipped,erase;
    }
    private static final class Pose {float x,y,vx,vy,tilt,travel,scale=1;}
    private static final class Expression {float y,tilt,squash,exert,gazeX,gazeY,eyes,rightEye,flap,mood;}
    private final BuddyArt art=new BuddyArt();
    private final Beat[] beats=new Beat[CAPACITY];
    private final BuddyEffects effects=new BuddyEffects();
    private final Beat heldDelete=new Beat();
    private long deleteStarted=NEVER,deleteReleased=NEVER,lastDeletePulse=NEVER;
    private final Expression expression=new Expression();
    private final Pose flying=new Pose();
    private int next=0,serial=0;
    private long started=NEVER,lastAt=NEVER;
    private float fromX,fromY,toX,toY,startVx,startVy,fromScale=1,flightPortal=-1;
    private long flightAt=NEVER;
    private int travelMs=110;

    public BuddyMotion(){for(int i=0;i<CAPACITY;i++)beats[i]=new Beat();}
    public void clear(){
        for(Beat b:beats){b.at=NEVER;b.impact=b.skipAt=0;b.seed=0;b.skipped=b.erase=false;b.x=b.y=b.markX=b.markY=b.markRadius=b.spillX=b.spillY=0f;}
        heldDelete.at=NEVER;heldDelete.impact=heldDelete.skipAt=0;heldDelete.seed=0;heldDelete.skipped=heldDelete.erase=false;
        heldDelete.x=heldDelete.y=heldDelete.markX=heldDelete.markY=heldDelete.markRadius=heldDelete.spillX=heldDelete.spillY=0f;
        deleteStarted=deleteReleased=lastDeletePulse=NEVER;
        next=serial=0;lastAt=started=flightAt=NEVER;
        fromX=fromY=toX=toY=startVx=startVy=0f;
        flying.x=flying.y=flying.vx=flying.vy=flying.tilt=flying.travel=0f;
        flying.scale=fromScale=1;flightPortal=-1;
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
        tapKey(kind,x,y,markY,markHalfWidth,hx,hy,radius,now,-1,false);
    }
    public void tapKey(BuddyArt.Kind kind,float x,float y,float markY,float markHalfWidth,
                       float hx,float hy,float radius,long now,float keyTop){
        tapKey(kind,x,y,markY,markHalfWidth,hx,hy,radius,now,keyTop,false);
    }
    private void tapKey(BuddyArt.Kind kind,float x,float y,float markY,float markHalfWidth,
                        float hx,float hy,float radius,long now,float keyTop,boolean erase){
        if(started==NEVER)started=now;
        int repeated=0;for(Beat old:beats)
            if(old.at!=NEVER&&now-old.at<MARK_LIFE&&Math.abs(old.x-x)<radius*.32f&&Math.abs(old.y-y)<radius*.32f)repeated++;
        Beat prior=latest();
        Beat b=beats[next];next=(next+1)%CAPACITY;
        int slot=repeated%5;float offset=(slot==0?-.18f:slot==1?.28f:slot==2?-.58f:slot==3?.62f:0f)*radius;
        float stamp=Math.min(radius*.31f,Math.max(0,markHalfWidth*.50f));
        float bounded=Math.max(0,markHalfWidth-stamp*1.45f);
        b.at=now;b.seed=++serial;b.x=x;b.y=y;b.markX=x+clamp(offset,-bounded,bounded);b.markY=markY;b.markRadius=stamp;
        b.skipped=false;b.erase=erase;b.skipAt=0;b.spillX=b.spillY=0f;
        b.impact=now+kind.strikeMs+(kind==BuddyArt.Kind.CORAL?16:0);
        if(kind==BuddyArt.Kind.POLLEN){
            position(now,radius,hx,hy,flying);
            if(prior!=null&&now<prior.impact){
                prior.skipped=true;prior.skipAt=now;prior.spillX=flying.x;prior.spillY=flying.y;
                prior.impact=now+(long)clamp(35+length(prior.x-flying.x,prior.y-flying.y)/(radius*.18f),42,112);
            }
            fromX=flying.x;fromY=flying.y;fromScale=flying.scale;toX=x;
            // Its smaller flying silhouette fits completely below the reserved
            // suggestion strip even for a top-row key on a short keyboard.
            flightPortal=keyTop>=0?keyTop+radius*.98f:-1;
            toY=flightPortal>=0?Math.max(y-radius*.88f,flightPortal):y-radius*.44f;
            // Keep the analytical velocity of the previous flight, not a jump from another origin.
            startVx=clamp(flying.vx,-radius*.09f,radius*.09f);
            startVy=clamp(flying.vy,-radius*.09f,radius*.09f);
            float cadence=lastAt==NEVER?190f:clamp(now-lastAt,60,220);
            travelMs=(int)clamp(100+length(toX-fromX,toY-fromY)/(radius*.17f),108,Math.min(188,cadence*.65f+70));
            flightAt=now;b.impact=now+travelMs;
        }
        lastAt=now;
    }
    /** A real Backspace press can keep Coral's arm attached after its normal reach.
     * This observes the existing key lifecycle; the keyboard alone owns repeats/deletion. */
    public void beginDelete(BuddyArt.Kind kind,float x,float y,float markY,float halfWidth,float hx,float hy,float r,long now,float keyTop){
        tapKey(kind,x,y,markY,halfWidth,hx,hy,r,now,keyTop,true);
        Beat b=latest();
        deleteStarted=lastDeletePulse=now;deleteReleased=NEVER;
        heldDelete.at=now;heldDelete.impact=b==null?now:b.impact;heldDelete.seed=b==null?serial:b.seed;
        heldDelete.x=x;heldDelete.y=y;heldDelete.markX=b==null?x:b.markX;heldDelete.markY=markY;heldDelete.markRadius=b==null?0:b.markRadius;heldDelete.erase=true;
    }
    public boolean repeatDelete(BuddyArt.Kind kind,float x,float y,float markY,float halfWidth,float hx,float hy,float r,long now,float keyTop){
        if(deleteStarted==NEVER){beginDelete(kind,x,y,markY,halfWidth,hx,hy,r,now,keyTop);return true;}
        if(kind==BuddyArt.Kind.CORAL)return false; // one attached arm, rather than a pile of repeating arms
        if(now-lastDeletePulse<185L)return false;
        lastDeletePulse=now;tapKey(kind,x,y,markY,halfWidth,hx,hy,r,now,keyTop,true);return true;
    }
    public boolean releaseDelete(long now){
        if(deleteStarted==NEVER)return false;
        if(now-deleteStarted>=120L)deleteReleased=now;else deleteReleased=NEVER;
        deleteStarted=NEVER;lastDeletePulse=NEVER;return true;
    }
    private boolean attachedDelete(long now){
        return deleteStarted!=NEVER&&now-deleteStarted>=120L;
    }
    private boolean retractingDelete(long now){
        return deleteReleased!=NEVER&&now-deleteReleased<134L;
    }
    /** A fast, soft landing: the reference's flying bee travels most of the
     * distance during the first two 30fps frames and eases onto the cap. A longer
     * hover keeps it there between keys instead of constantly flying home. */
    private static float flyEase(float u){float q=1-clamp(u,0,1);return 1-q*q*q*q;}
    private static float flyRate(float u,float duration){float q=1-clamp(u,0,1);return 4*q*q*q/duration;}
    private static void curve(Pose p,float x0,float y0,float x1,float y1,float x2,float y2,
                              float x3,float y3,float t,float rate){
        p.x=cubic(x0,x1,x2,x3,t);p.y=cubic(y0,y1,y2,y3,t);
        p.vx=derivative(x0,x1,x2,x3,t)*rate;p.vy=derivative(y0,y1,y2,y3,t)*rate;
    }
    private void flyTo(Pose p,float hx,float hy,float r,float t,float rate){
        float portal=flightPortal;
        if(portal>=0&&fromY<portal-r*.04f&&Math.abs(fromX-hx)<r*.7f&&toY>=portal){
            // Leave the actual suggestion cell downwards, then bank towards the key.
            // This preserves the little face as it crosses the clipping boundary.
            float dy=portal-fromY,dist=length(toX-hx,toY-portal);
            float split=clamp(dy/Math.max(1,dy+dist),.10f,.55f);
            float side=toX>=hx?1:-1;
            float bend=Math.min(r*.32f,Math.abs(toX-hx)*.20f);
            if(t<split){
                curve(p,fromX,fromY,fromX,mix(fromY,portal,.48f),hx-side*bend*.23f,portal-r*.14f,
                    hx,portal,t/split,rate/split);
            }else{
                curve(p,hx,portal,hx+side*bend,portal+r*.18f,mix(hx,toX,.71f),Math.max(portal,toY-r*.19f),
                    toX,toY,(t-split)/(1-split),rate/(1-split));
            }
        }else{
            float dx=toX-fromX,dy=toY-fromY;
            // Retarget from the current body and preserve some momentum in the new
            // curve. The previous direction never launches it beyond a cap or rail.
            float momentum=clamp(length(startVx,startVy)/(r*.095f),0,1)*.52f;
            float x1=mix(fromX+dx*.32f,fromX+startVx*travelMs/12f,momentum);
            float y1=mix(fromY+dy*.32f-r*.19f,fromY+startVy*travelMs/12f,momentum);
            if(portal>=0&&fromY>=portal)y1=Math.max(portal,y1);
            curve(p,fromX,fromY,x1,y1,mix(fromX,toX,.70f),portal>=0?Math.max(portal,toY-r*.16f):toY-r*.16f,toX,toY,t,rate);
        }
    }
    private void flyHome(Pose p,float hx,float hy,float r,float t,float rate){
        // Approach the same cell's doorway while the whole body is still in the
        // keyboard, then lift into it without flying across the suggestion words.
        if(flightPortal<0){
            curve(p,toX,toY,mix(toX,hx,.30f),toY-r*.27f,mix(toX,hx,.77f),hy+r*.18f,hx,hy,t,rate);return;
        }
        float portal=flightPortal,dist=length(toX-hx,toY-portal);
        float split=clamp(dist/Math.max(1,dist+portal-hy),.28f,.86f);
        float side=hx>=toX?1:-1,bend=Math.min(r*.30f,Math.abs(hx-toX)*.20f);
        if(t<split){
            curve(p,toX,toY,mix(toX,hx,.30f),Math.max(portal,toY-r*.23f),hx-side*bend,portal+r*.16f,
                hx,portal,t/split,rate/split);
        }else{
            curve(p,hx,portal,hx+side*bend*.18f,portal-r*.18f,hx,mix(portal,hy,.68f),
                hx,hy,(t-split)/(1-split),rate/(1-split));
        }
    }
    private void position(long now,float r,float hx,float hy,Pose pose){
        if(flightAt==NEVER){pose.x=hx;pose.y=hy;pose.vx=pose.vy=pose.tilt=pose.travel=0;pose.scale=1;return;}
        long age=Math.max(0,now-flightAt);
        if(age<travelMs){
            float u=age/(float)travelMs;flyTo(pose,hx,hy,r,flyEase(u),flyRate(u,travelMs));
            pose.travel=1;pose.scale=mix(fromScale,.86f,smooth(age/61f));
        }else if(age<BEE_LINGER){
            float t=(age-travelMs)/(float)Math.max(1,BEE_LINGER-travelMs);
            pose.x=toX;pose.y=toY+sin(t*PI*2)*r*.065f*sin(t*PI);
            pose.vx=pose.vy=0;pose.travel=.40f;pose.scale=.86f;
        }else if(age<BEE_LINGER+BEE_RETURN){
            float u=(age-BEE_LINGER)/(float)BEE_RETURN;
            flyHome(pose,hx,hy,r,flyEase(u),flyRate(u,BEE_RETURN));
            pose.travel=1;pose.scale=mix(.86f,1f,smooth((u-.24f)/.76f));
        }else{pose.x=hx;pose.y=hy;pose.vx=pose.vy=pose.travel=0;pose.scale=1;}
        pose.tilt=clamp(pose.vx/r*120,-14,14);
    }

    private Beat latest(){if(lastAt==NEVER)return null;Beat b=beats[(next+CAPACITY-1)%CAPACITY];return b.at==lastAt?b:null;}
    /** True when a short, clearly visible animation deserves a faster frame clock. */
    public boolean movingFast(BuddyArt.Kind kind,long now){
        return kind==BuddyArt.Kind.CORAL&&deleteStarted!=NEVER||retractingDelete(now)||lastAt!=NEVER&&now-lastAt<kind.reactionMs;
    }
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
        if(deleteStarted!=NEVER)return 160;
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
                p.y=hy-r*.075f*arch;p.tilt=-3.2f*sin(phase*PI*2)*arch;p.squash=-.14f*arch;p.flap=sin(phase*PI*2)*arch;break;
        }
    }
    private static float bell(long age,float center,float halfWidth){
        return 1-smooth(Math.abs(age-center)/halfWidth);
    }
    private void express(BuddyArt.Kind kind,Beat latest,long age,float hx,float hy,float r,long now){
        Expression p=expression;
        p.gazeX=latest==null?0:clamp((latest.x-hx)/(r*8),-1,1)*fading(age,210,680);
        p.gazeY=latest==null?0:clamp((latest.y-hy)/(r*8),-1,1)*fading(age,210,680);
        p.eyes=1;p.rightEye=1;p.flap=0;p.mood=0;p.y=hy;p.tilt=0;p.squash=0;p.exert=0;
        switch(kind){
            case RIPPLE:
                p.squash=.74f*bell(age,24,28)-.48f*bell(age,88,58)+.23f*bell(age,170,54);
                p.y=hy+r*(.08f*bell(age,24,28)-.16f*bell(age,95,85));p.tilt=-p.gazeX*6f*bell(age,100,150);
                p.exert=bell(age,98,130);break;
            case HOPS:
                p.squash=.37f*bell(age,16,24)-.45f*bell(age,82,60)+.22f*bell(age,176,70);
                p.y=hy+r*(.08f*bell(age,18,28)-.06f*bell(age,90,90));
                p.tilt=p.gazeX*5f*bell(age,85,110);
                // The mouth stays visibly open while the tongue retracts, closing at the end.
                if(age>=14&&age<290){
                    float reach=age<80?out((age-14)/66f):age<119?1:1-smooth((age-119)/171f);
                    p.exert=reach<.04f?0:.40f+.59f*reach;
                }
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
                p.exert=bell(age,103,170);
                if(age<440)p.flap=sin(age/67f)*fading(age,180,440);
                break;
            case POLLEN:
                p.squash=.37f*bell(age,140,80)-.13f*bell(age,52,54);
                p.exert=bell(age,130,220);break;
        }
        if(age>=72&&age<150&&latest!=null&&latest.seed%5==0){
            p.eyes=Math.min(p.eyes,.36f+Math.abs(age-110)/55f);
            p.rightEye=Math.min(p.rightEye,.40f+Math.abs(age-116)/56f);
        }
        if(kind==BuddyArt.Kind.GLIMMER&&latest!=null&&latest.seed%4==0&&age<160)p.rightEye=1-.85f*bell(age,90,65);
        if(age>710&&deleteStarted==NEVER)idleExpression(kind,hy,r,now);
        if(latest!=null&&latest.erase&&age<250)p.mood=.55f*bell(age,96,152);
        if(attachedDelete(now)){
            p.mood=kind==BuddyArt.Kind.CORAL?.98f:.54f;
            p.exert=Math.max(p.exert,.44f);
            if(kind==BuddyArt.Kind.CORAL){p.y=hy+r*.025f*sin((now-deleteStarted)/91f);p.tilt=1.5f*sin((now-deleteStarted)/112f);p.squash=.13f;}
        }else if(deleteReleased!=NEVER&&now-deleteReleased<210L){
            p.mood=Math.max(p.mood,(kind==BuddyArt.Kind.CORAL?.98f:.54f)*fading(now-deleteReleased,38,210));
        }
        if(p.mood>.05f){p.eyes=Math.min(p.eyes,1-p.mood*.44f);p.rightEye=Math.min(p.rightEye,1-p.mood*.44f);}
    }
    private float mouthX(float hx,float r,Expression p){
        float a=p.tilt*PI/180f;return hx-sin(a)*r*(1-p.squash*.12f)*.10f;
    }
    private float mouthY(float r,Expression p){
        float a=p.tilt*PI/180f;return p.y+cos(a)*r*(1-p.squash*.12f)*.10f;
    }
    public enum Layer { ALL, MARKS, ACTOR }

    /** The stamp layer changes only on impact, during its brief growth, or once an
     * independent fade advances. While stamps are steady, expensive path replay is unnecessary. */
    public long markRevision(long now,boolean animate){
        if(!animate)return 0;
        long revision=0;boolean any=false;
        for(int i=0;i<CAPACITY;i++){
            Beat b=beats[(next+i)%CAPACITY];
            if(b.at==NEVER)continue;
            long age=now-b.impact;
            if(age<0||age>=MARK_LIFE||fading(age,MARK_HOLD,MARK_LIFE)<.018f)continue;
            long phase=age<105?age/24:age<=MARK_HOLD?5:6+(age-MARK_HOLD)/48;
            revision=(revision*1099511628211L)^(b.seed*67L+phase);any=true;
        }
        return any?(revision==0?1:revision):0;
    }
    /** The static body does not need re-recording each time an older mark fades. */
    public long actorRevision(BuddyArt.Kind kind,long now,boolean animate){
        if(!animate)return 0;
        long age=idleAge(now),cycle=age%kind.idlePeriodMs;
        if(lastAt!=NEVER&&age<710||kind==BuddyArt.Kind.CORAL&&deleteStarted!=NEVER||deleteReleased!=NEVER&&now-deleteReleased<210L)return now/18+1;
        if(deleteStarted!=NEVER)return -2;
        if(age>=kind.idlePeriodMs&&cycle<kind.idleWindowMs)return now/24+1;
        return -1;
    }

    public void draw(BuddyArt.Surface c,BuddyArt.Kind kind,float l,float top,float right,float bottom,float hx,float hy,float r,long now,boolean animate){
        drawStage(c,kind,l,top,right,bottom,-1,0,0,hx,hy,r,now,animate,Layer.ALL);
    }
    public void drawKeyboard(BuddyArt.Surface c,BuddyArt.Kind kind,float l,float top,float right,float bottom,float keyTop,
                             float perchLeft,float perchRight,float hx,float hy,float r,long now,boolean animate){
        drawStage(c,kind,l,top,right,bottom,keyTop,perchLeft,perchRight,hx,hy,r,now,animate,Layer.ALL);
    }
    public void drawKeyboardLayer(BuddyArt.Surface c,BuddyArt.Kind kind,float l,float top,float right,float bottom,float keyTop,
                                  float perchLeft,float perchRight,float hx,float hy,float r,long now,boolean animate,Layer layer){
        drawStage(c,kind,l,top,right,bottom,keyTop,perchLeft,perchRight,hx,hy,r,now,animate,layer);
    }
    private void drawStage(BuddyArt.Surface c,BuddyArt.Kind kind,float l,float top,float right,float bottom,float keyTop,
                           float perchLeft,float perchRight,float hx,float hy,float r,long now,boolean animate,Layer layer){

        if(r<=0||right-l<r*3||bottom-top<r*2)return;
        c.save();
        if(keyTop>top&&keyTop<bottom&&perchLeft<perchRight)c.clipKeyboard(l,top,right,bottom,keyTop,perchLeft,perchRight);
        else c.clip(l,top,right,bottom);
        if(!animate){if(layer!=Layer.MARKS)art.portrait(c,kind,hx,hy,r,true);c.restore();return;}
        if(started==NEVER)started=now;
        if(layer!=Layer.ACTOR){
            for(int i=0;i<CAPACITY;i++){
                Beat b=beats[(next+i)%CAPACITY];if(b.at!=NEVER)effects.marks(c,kind,b,now,r);
            }
        }
        if(layer==Layer.MARKS){c.restore();return;}
        Beat latest=latest();long age=latest!=null?Math.max(0,now-latest.at):Long.MAX_VALUE;
        express(kind,latest,age,hx,hy,r,now);
        Expression p=expression;
        for(int i=0;i<CAPACITY;i++){
            Beat b=beats[(next+i)%CAPACITY];if(b.at==NEVER)continue;
            effects.impact(c,kind,b,now,r);
            if(kind==BuddyArt.Kind.POLLEN)effects.beeSpill(c,b,now,r);
        }
        int limit=kind==BuddyArt.Kind.CORAL?MAX_LIMBS:kind==BuddyArt.Kind.HOPS?1:kind==BuddyArt.Kind.NIMBUS?1:2;
        int live=0;for(int i=1;i<=CAPACITY&&live<limit;i++){
            Beat b=beats[(next+CAPACITY-i)%CAPACITY];long life=now-b.at;
            if(b.at==NEVER||life<0||life>=kind.reactionMs||kind==BuddyArt.Kind.POLLEN)break;
            live++;
        }
        boolean heldArm=kind==BuddyArt.Kind.CORAL&&(attachedDelete(now)||retractingDelete(now));
        if(heldArm){
            long life=deleteStarted!=NEVER?Math.min(now-deleteStarted,132L):151L+(now-deleteReleased);
            float wave=deleteStarted!=NEVER?.65f+.35f*sin((now-deleteStarted)/123f):0f;
            effects.tentacle(c,heldDelete,hx,p.y,r,life,keyTop,perchLeft,perchRight,l,right,wave);
        }
        for(int i=live;i>=1;i--){
            Beat b=beats[(next+CAPACITY-i)%CAPACITY];long life=now-b.at;
            if(heldArm&&b.erase&&b.at==heldDelete.at)continue;
            switch(kind){case RIPPLE:effects.splash(c,b,hx,p.y,r,life,keyTop,perchLeft,perchRight);break;case HOPS:break;
                case CORAL:effects.tentacle(c,b,hx,p.y,r,life,keyTop,perchLeft,perchRight,l,right,0);break;case NIMBUS:effects.lightning(c,b,hx,p.y,r,life,keyTop,perchLeft,perchRight);break;
                case GLIMMER:effects.wisp(c,b,hx,p.y,r,life,keyTop,perchLeft,perchRight);break;case POLLEN:break;}
        }
        if(kind==BuddyArt.Kind.POLLEN){
            position(now,r,hx,hy,flying);float x=clamp(flying.x,l+r,right-r),y=clamp(flying.y+(p.y-hy),top+r*1.12f,bottom-r);
            float flap=flying.travel>0?sin((now%10000L)/11f)*flying.travel:p.flap;
            float lookX=flying.travel>0?clamp(flying.vx/(r*.055f),-1,1)*.90f:p.gazeX;
            float lookY=flying.travel>0?clamp(.42f+flying.vy/(r*.07f),-1,1):p.gazeY;
            art.portraitMood(c,kind,x,y,r*flying.scale,p.eyes,p.rightEye,lookX,lookY,p.exert,flying.tilt+p.tilt,p.squash,flap,p.mood);
        }else{
            art.portraitMood(c,kind,hx,p.y,r,p.eyes,p.rightEye,p.gazeX,p.gazeY,p.exert,p.tilt,p.squash,p.flap,p.mood);
            // Put the tongue on the front of the frog's articulated mouth, not behind its belly.
            if(kind==BuddyArt.Kind.HOPS&&latest!=null&&live>0)
                effects.frogTongue(c,latest,mouthX(hx,r,p),mouthY(r,p),r,age,keyTop,perchLeft,perchRight);
        }
        c.restore();
    }
    /** A reserved companion remains in its strip cell when an actual editing/swipe ruler owns
     * the keys. No limb or key mark competes with the user's gesture. */
    public void perch(BuddyArt.Surface c,BuddyArt.Kind kind,float hx,float hy,float r,float mood){
        float eyes=1-mood*.40f;
        art.portraitMood(c,kind,hx,hy,r,eyes,eyes,0,0,0,0,0,0,mood);
    }
    /** The gallery may render the exact same artwork asleep or awake without creating a typing reaction. */
    public void portrait(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,boolean awake){art.portrait(c,kind,x,y,r,awake);}
    public void wake(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float progress){
        float t=clamp(progress,0,1),bounce=sin(clamp(t/.46f,0,1)*PI);
        float eyes=BuddyArt.greetingEyes(smooth((t-.72f)/.28f));
        float flap=kind==BuddyArt.Kind.POLLEN?sin(t*PI*6)*bounce:kind==BuddyArt.Kind.GLIMMER?sin(t*PI*2)*bounce:0;
        art.portraitEyes(c,kind,x,y-r*.105f*bounce,r,eyes,eyes,0,0,.33f*bounce,2f*sin(t*PI*2)*bounce,-.36f*bounce,flap);
    }
    public void rest(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float blink){
        art.portrait(c,kind,x,y,r,1-.94f*clamp(blink,0,1),0,0,0,0,0,0);
    }
    public void sleep(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float progress){
        float t=clamp(progress,0,1),closed=t>=.999f?BuddyArt.SLEEPING_EYES:1-smooth(clamp((t-.26f)/.74f,0,1));
        art.portrait(c,kind,x,y+r*.045f*sin(t*PI),r,closed,0,0,0,0,.12f*sin(t*PI),0);
    }
}
