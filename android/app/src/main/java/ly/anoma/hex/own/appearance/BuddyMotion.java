package ly.anoma.hex.own;

import static ly.anoma.hex.own.BuddyMath.*;

/** A tiny bounded stage for the six companions. It receives positions and a monotonic clock only.
 * Rapid taps can overlap, while the flying character remains one continuous body. The last marks
 * fade independently; there is no per-letter identifier, editor content or persistent activity. */
public final class BuddyMotion {
    private static final long NEVER=Long.MIN_VALUE/4;
    private static final int CAPACITY=24;
    static final long MARK_LIFE=2700, MARK_HOLD=1500, MARK_RETIRE=140;
    public static final long SETTLE_MS=MARK_LIFE+250;
    private static final int MAX_LIMBS=4,MAX_MARKS_PER_CAP=4;
    private static final long LIMB_CROSSFADE_MS=58;
    private static final long BEE_LINGER=460,BEE_RETURN=215,HELD_DELETE_ATTACH_MS=120;
    public static final long HELD_DELETE_VISUAL_REPEAT_MS=185;
    static final class Beat {
        float x,y,markX,markY,markRadius,spillX,spillY,visualScale=1,cutReach,reachBias;
        long at=NEVER,impact,skipAt,retireAt=NEVER,cutAt=NEVER,wait;
        int seed;
        boolean skipped,erase;
        long age(long now){return (long)Math.floor((now-at-wait)/visualScale);}
        boolean acting(BuddyArt.Kind kind,long now){return at!=NEVER&&now>=at&&age(now)<kind.reactionMs;}
        float retirement(long now){return retireAt==NEVER?1f:1-smooth((now-retireAt)/(float)MARK_RETIRE);}
        float markOpacity(long now){
            long age=now-impact;if(age<0||age>=MARK_LIFE||markRadius<=.01f)return 0;
            return fading(age,MARK_HOLD,MARK_LIFE)*retirement(now);
        }
    }
    private static final class Pose {float x,y,vx,vy,tilt,travel,scale=1;}
    private static final class PerchFit {float radius,y;}
    private static final class Expression {float y,tilt,squash,exert,gazeX,gazeY,eyes,rightEye,flap,mood;float portXX,portXY,portYX,portYY;}
    private final BuddyArt art;
    private final boolean fullPortrait;
    private final Beat[] beats=new Beat[CAPACITY];
    private final BuddyEffects effects=new BuddyEffects();
    private final Beat heldDelete=new Beat();
    private final Beat frogRecoil=new Beat();
    private long frogRecoilAt=NEVER,frogRecoilDuration;
    private float frogRecoilFrom;
    private boolean frogWasRetracting;
    private long deleteStarted=NEVER,deleteReleased=NEVER,lastDeletePulse=NEVER;
    private final Expression expression=new Expression();
    private final Pose flying=new Pose();
    private final PerchFit fitted=new PerchFit();
    private int next=0,serial=0,burst=0;
    private long started=NEVER,lastAt=NEVER;
    private float fromX,fromY,toX,toY,startVx,startVy,fromScale=1,flightScale=.89f,flightPortal=-1,flightFast,flightSlow;
    private long flightAt=NEVER;
    private int travelMs=110;

    public BuddyMotion(){this(false);}
    BuddyMotion(boolean fullPortrait){this.fullPortrait=fullPortrait;art=new BuddyArt(fullPortrait);for(int i=0;i<CAPACITY;i++)beats[i]=new Beat();}
    private float galleryWidth(BuddyArt.Kind kind){
        if(!fullPortrait)return 1f;
        switch(kind){case CORAL:return 1.12f;case RIPPLE:return 1.16f;case HOPS:return 1.09f;case NIMBUS:return 1.21f;case GLIMMER:return 1.08f;case POLLEN:return 1.08f;default:return 1f;}
    }
    private float galleryHeight(BuddyArt.Kind kind){
        if(!fullPortrait)return 1f;
        return kind==BuddyArt.Kind.CORAL?1.22f:kind==BuddyArt.Kind.RIPPLE?1.08f:kind==BuddyArt.Kind.POLLEN?1.14f:kind==BuddyArt.Kind.GLIMMER?.94f:1f;
    }
    private float galleryActingHeight(BuddyArt.Kind kind,float exert){
        float tall=galleryHeight(kind);
        if(fullPortrait&&(kind==BuddyArt.Kind.CORAL||kind==BuddyArt.Kind.HOPS))tall*=1f-exert*(kind==BuddyArt.Kind.CORAL?.075f:.055f);
        return tall;
    }
    private void paintPortrait(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float eye,float other,float lookX,float lookY,
                               float exert,float tilt,float squash,float flap,float mood){
        // The card has the reference's wide, full-body portrait. In the actual
        // toolbar the original compact proportions fit the reserved slot.
        float wide=galleryWidth(kind),tall=galleryActingHeight(kind,exert);
        if(wide!=1||tall!=1){c.save();c.translate(x,y);c.scale(wide,tall);x=y=0;}
        art.portraitMood(c,kind,x,y,r,eye,other,lookX,lookY,exert,tilt,squash,flap,mood);
        if(wide!=1||tall!=1)c.restore();
    }
    private static void forget(Beat b){
        b.at=b.retireAt=b.cutAt=NEVER;b.impact=b.skipAt=b.wait=0;b.seed=0;b.skipped=b.erase=false;
        b.x=b.y=b.markX=b.markY=b.markRadius=b.spillX=b.spillY=b.cutReach=b.reachBias=0f;b.visualScale=1f;
    }
    public void clear(){
        for(Beat b:beats)forget(b);forget(heldDelete);forget(frogRecoil);
        frogRecoilAt=NEVER;frogRecoilDuration=0;frogRecoilFrom=0f;frogWasRetracting=false;
        deleteStarted=deleteReleased=lastDeletePulse=NEVER;
        next=serial=burst=0;lastAt=started=flightAt=NEVER;
        fromX=fromY=toX=toY=startVx=startVy=0f;
        flying.x=flying.y=flying.vx=flying.vy=flying.tilt=flying.travel=0f;
        flying.scale=fromScale=1;flightScale=.89f;flightPortal=-1;flightFast=flightSlow=0f;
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
        burst=lastAt==NEVER||now-lastAt>920L?1:Math.min(burst+1,8);
        int repeated=0;Beat oldest=null;
        for(Beat old:beats){
            if(old.at!=NEVER&&old.retireAt==NEVER&&old.markRadius>0&&now-old.at<MARK_LIFE&&Math.abs(old.x-x)<radius*.32f&&Math.abs(old.y-y)<radius*.32f){
                repeated++;if(oldest==null||old.at<oldest.at)oldest=old;
            }
        }
        float reusedOffset=0;
        if(repeated>=MAX_MARKS_PER_CAP&&oldest!=null){
            // Repetition can keep the cap alive, not fill it with unreadable ink.
            // Its oldest footprint fades away early; any active limb or flight
            // remains owned by the original beat, independently of the stamp.
            reusedOffset=oldest.markX-x;oldest.retireAt=now;
        }
        Beat prior=latest();
        Beat b=beats[next];next=(next+1)%CAPACITY;
        int slot=repeated%MAX_MARKS_PER_CAP;
        float stamp=Math.min(radius*.31f,Math.max(0,markHalfWidth*.50f))*(repeated>=2?.86f:1f);
        float bounded=Math.max(0,markHalfWidth-stamp*1.45f);
        float offset=repeated>=MAX_MARKS_PER_CAP?reusedOffset:(slot==0?-.38f:slot==1?.58f:slot==2?-1f:1f)*bounded;
        b.at=now;b.seed=++serial;b.x=x;b.y=y;b.markX=x+clamp(offset,-bounded,bounded);b.markY=markY;b.markRadius=stamp;
        b.skipped=false;b.erase=erase;b.skipAt=b.wait=0;b.retireAt=b.cutAt=NEVER;b.spillX=b.spillY=b.cutReach=b.reachBias=0f;
        // A far key on a wide fold is still an animated reach, not a single
        // frame teleport. Nearby/ordinary-phone and matched miniature poses
        // retain their original reference timing. No timing changes to typing.
        float distance=length(x-hx,y-hy)/Math.max(1,radius);
        b.visualScale=keyTop>=0?1f+clamp((distance-12f)*.015f,0f,.32f):1f;
        // Exact 30fps gallery reference shows a full water/tongue/arm hold
        // for several frames, rather than a miniature speed-up. The cloud
        // glow lingers a fraction longer and Glimmer's mist drifts away.
        if(fullPortrait)b.visualScale=kind==BuddyArt.Kind.NIMBUS?1.12f:kind==BuddyArt.Kind.GLIMMER?.98f:1f;
        if(kind==BuddyArt.Kind.CORAL&&keyTop>=0){
            // A long shallow cast in the source flicks across the key row
            // faster than a downward reach. Keep the same endpoint/hold and
            // the safe exit out of the rail, and never affect a physical tap.
            float dx=Math.abs(x-hx),dy=Math.abs(y-hy),dominance=dx/Math.max(1,dx+dy);
            b.reachBias=clamp((dx/Math.max(1,radius)-6f)/6f,0f,1f)*smooth((dominance-.52f)/.32f);
        }
        if(kind==BuddyArt.Kind.HOPS)prepareFrog(prior,b,now);
        if(kind==BuddyArt.Kind.CORAL)relaxOldest(kind,now,3);
        else if(kind==BuddyArt.Kind.RIPPLE)relaxOldest(kind,now,2);
        else if(kind==BuddyArt.Kind.NIMBUS||kind==BuddyArt.Kind.GLIMMER)relaxOldest(kind,now,1);
        long touchLag=fullPortrait?(kind==BuddyArt.Kind.RIPPLE?24L:kind==BuddyArt.Kind.HOPS?18L:kind==BuddyArt.Kind.NIMBUS?25L:0L):0L;
        b.impact=now+b.wait+Math.round((kind.strikeMs+(kind==BuddyArt.Kind.CORAL?BuddyEffects.CORAL_CONTACT_SETTLE_MS:0))*b.visualScale)+touchLag;
        if(kind==BuddyArt.Kind.POLLEN){
            b.visualScale=1f;
            position(now,radius,hx,hy,flying);
            if(prior!=null&&now<prior.impact){
                prior.skipped=true;prior.skipAt=now;prior.spillX=flying.x;prior.spillY=flying.y;
                prior.impact=now+(long)clamp(35+length(prior.x-flying.x,prior.y-flying.y)/(radius*.18f),42,112);
            }
            fromX=flying.x;fromY=flying.y;fromScale=flying.scale;toX=x;
            // The first row has little hover room between the suggestion rail and
            // its glyph. Shrink the flying body there, rather than covering the
            // label for the whole hover or clipping its wings across the strip.
            flightPortal=keyTop>=0?keyTop+radius*.98f:-1;
            flightScale=keyTop>=0?clamp((y-keyTop)/(radius*1.95f),.59f,.89f):.84f;
            toY=keyTop>=0?Math.max(y-radius*1.24f,keyTop+radius*flightScale*.98f):Math.max(hy+radius*.14f,y-radius*1.27f);
            // Keep the analytical velocity of the previous flight, not a jump from another origin.
            startVx=clamp(flying.vx,-radius*.09f,radius*.09f);
            startVy=clamp(flying.vy,-radius*.09f,radius*.09f);
            float dx=Math.abs(toX-fromX),dy=Math.abs(toY-fromY),side=dx/Math.max(1,dx+dy);
            // Matched source frames show a quick lateral dart but a slower
            // vertical descent to the space bar. Blend monotone easing curves
            // by the actual travel direction, keeping their velocity analytic.
            flightFast=fullPortrait?0f:smooth((side-.57f)/.25f);
            flightSlow=fullPortrait?0f:1-smooth((side-.35f)/.28f);
            float cadence=lastAt==NEVER?190f:clamp(now-lastAt,60,220);
            travelMs=fullPortrait?(int)clamp(51+length(toX-fromX,toY-fromY)/(radius*.18f),56,83):
                (int)clamp(100+length(toX-fromX,toY-fromY)/(radius*.17f),108,Math.min(188,cadence*.65f+70));
            // The reference gallery bee pauses briefly on the cap and then
            // lets a honey mark appear underneath; the real keyboard retains
            // its immediate physical-contact timing.
            flightAt=now;b.impact=now+travelMs+(fullPortrait?92L:0L);
        }
        lastAt=now;
    }
    private boolean frogRecoiling(long now){return frogRecoilAt!=NEVER&&now<frogRecoilAt+frogRecoilDuration;}
    private float frogRecoilReach(long now){return frogRecoilFrom*(1-smooth((now-frogRecoilAt)/(float)Math.max(1,frogRecoilDuration)));}
    private float frogReach(Beat latest,long now){
        return frogRecoiling(now)?frogRecoilReach(now):latest!=null?BuddyEffects.frogReach(latest.age(now),fullPortrait):0f;
    }
    private void prepareFrog(Beat prior,Beat next,long now){
        // One tongue belongs to one mouth. When another tap arrives during a
        // flick, finish a tiny recoil to the mouth before launching the new
        // flick; an older tongue never abruptly switches to a different key.
        if(!frogRecoiling(now)&&prior!=null){
            float reach=BuddyEffects.frogReach(prior.age(now),fullPortrait);
            if(reach>.055f){
                frogRecoil.x=prior.x;frogRecoil.y=prior.y;frogRecoil.seed=prior.seed;
                frogRecoilAt=now;frogRecoilFrom=reach;frogWasRetracting=prior.age(now)>BuddyEffects.frogHold(fullPortrait);
                frogRecoilDuration=(long)clamp(16+reach*16,16,32);
            }
        }
        if(frogRecoiling(now))next.wait=Math.max(0,frogRecoilAt+frogRecoilDuration-now);
        // Shorten the purely decorative next flick a little during a burst;
        // input and its independent lasting marks never wait for the tongue.
        if(lastAt!=NEVER&&now-lastAt<130L)next.visualScale=Math.min(next.visualScale,.86f);
    }
    private void relaxOldest(BuddyArt.Kind kind,long now,int maxNormal){
        // Each character has its own hierarchy of concurrent reactions. The
        // last normal arm/bolt/puff gives way with a short real crossfade,
        // not an abrupt disappearance when a fast typist reaches a new cap.
        int count=0;Beat oldest=null;
        for(Beat b:beats)if(b.at!=now&&b.acting(kind,now)&&b.cutAt==NEVER){
            count++;if(oldest==null||b.at<oldest.at)oldest=b;
        }
        if(count>=maxNormal&&oldest!=null){
            oldest.cutReach=kind==BuddyArt.Kind.CORAL?BuddyEffects.tentacleReach(oldest.age(now),fullPortrait,oldest.reachBias):
                kind==BuddyArt.Kind.RIPPLE?BuddyEffects.waterReach(oldest.age(now),fullPortrait):0f;
            oldest.cutAt=now;
        }
    }
    private float cutAlpha(Beat beat,long now){return beat.cutAt==NEVER?1f:1-smooth((now-beat.cutAt)/(float)LIMB_CROSSFADE_MS);}
    /** The miniature ledge has the reference's stamps at its outer corners.
     * This is a private synthetic preview only; real editor contact uses the
     * lower interior of the actual shape and its glyph-safe mark geometry. */
    void tapGallery(BuddyArt.Kind kind,float x,float y,float markX,float markY,float markHalfWidth,
                    float hx,float hy,float radius,long now){
        tapKey(kind,x,y,markY,markHalfWidth,hx,hy,radius,now,-1,false);
        Beat beat=latest();if(beat!=null){
            beat.markX=markX;
            // The profile card's tiny corner marks are much smaller than the
            // actual artwork on a large physical key. Preserve the soft ledge.
            float share=kind==BuddyArt.Kind.RIPPLE?.72f:kind==BuddyArt.Kind.HOPS?.76f:kind==BuddyArt.Kind.CORAL?.82f:
                kind==BuddyArt.Kind.NIMBUS?.80f:kind==BuddyArt.Kind.POLLEN?.78f:.92f;
            beat.markRadius*=share;
        }
    }
    /** A real Backspace press can keep Coral's arm attached after its normal reach.
     * This observes the existing key lifecycle; the keyboard alone owns repeats/deletion. */
    public void beginDelete(BuddyArt.Kind kind,float x,float y,float markY,float halfWidth,float hx,float hy,float r,long now,float keyTop){
        tapKey(kind,x,y,markY,halfWidth,hx,hy,r,now,keyTop,true);
        Beat b=latest();
        deleteStarted=lastDeletePulse=now;deleteReleased=NEVER;
        heldDelete.at=now;heldDelete.impact=b==null?now:b.impact;heldDelete.seed=b==null?serial:b.seed;
        heldDelete.x=x;heldDelete.y=y;heldDelete.visualScale=1f;heldDelete.cutAt=NEVER;heldDelete.reachBias=0f;heldDelete.markX=b==null?x:b.markX;heldDelete.markY=markY;heldDelete.markRadius=b==null?0:b.markRadius;heldDelete.erase=true;
    }
    public boolean repeatDelete(BuddyArt.Kind kind,float x,float y,float markY,float halfWidth,float hx,float hy,float r,long now,float keyTop){
        if(deleteStarted==NEVER){beginDelete(kind,x,y,markY,halfWidth,hx,hy,r,now,keyTop);return true;}
        if(kind==BuddyArt.Kind.CORAL)return false; // one attached arm, rather than a pile of repeating arms
        if(now-lastDeletePulse<HELD_DELETE_VISUAL_REPEAT_MS)return false;
        lastDeletePulse=now;tapKey(kind,x,y,markY,halfWidth,hx,hy,r,now,keyTop,true);return true;
    }
    public boolean releaseDelete(long now){
        if(deleteStarted==NEVER)return false;
        if(now-deleteStarted>=HELD_DELETE_ATTACH_MS)deleteReleased=now;else deleteReleased=NEVER;
        deleteStarted=NEVER;lastDeletePulse=NEVER;return true;
    }
    private boolean attachedDelete(long now){
        return deleteStarted!=NEVER&&now-deleteStarted>=HELD_DELETE_ATTACH_MS;
    }
    private boolean retractingDelete(long now){
        return deleteReleased!=NEVER&&now-deleteReleased<BuddyEffects.CORAL_RETRACT_MS;
    }
    /** A fast, soft landing: the reference's flying bee travels most of the
     * distance during the first two 30fps frames and eases onto the cap. A longer
     * hover keeps it there between keys instead of constantly flying home. */
    private static float flyEase(float u){float q=1-clamp(u,0,1);return 1-q*q*q*q;}
    private static float flyRate(float u,float duration){float q=1-clamp(u,0,1);return 4*q*q*q/duration;}
    private float targetEase(float u){float q=1-clamp(u,0,1),base=1-q*q*q*q;
        return base+(1-q*q*q*q*q*q-base)*flightFast+(1-q*q-base)*flightSlow;}
    private float targetRate(float u,float duration){float q=1-clamp(u,0,1),base=4*q*q*q;
        return (base+(6*q*q*q*q*q-base)*flightFast+(2*q-base)*flightSlow)/duration;}
    private static float homeEase(float u){float q=1-clamp(u,0,1);return 1-q*q*q*q*q;}
    private static float homeRate(float u,float duration){float q=1-clamp(u,0,1);return 5*q*q*q*q/duration;}
    private float departureEase(float u){float q=1-clamp(u,0,1);return fullPortrait?1-q*q*q:1-q*q*q*q*q*q;}
    private float departureRate(float u,float duration){float q=1-clamp(u,0,1);return fullPortrait?3*q*q/duration:6*q*q*q*q*q/duration;}
    private static void curve(Pose p,float x0,float y0,float x1,float y1,float x2,float y2,
                              float x3,float y3,float t,float rate){
        p.x=cubic(x0,x1,x2,x3,t);p.y=cubic(y0,y1,y2,y3,t);
        p.vx=derivative(x0,x1,x2,x3,t)*rate;p.vy=derivative(y0,y1,y2,y3,t)*rate;
    }
    private void flyTo(Pose p,float hx,float hy,float r,float t,float rate){
        float portal=flightPortal;
        if(portal>=0&&fromY<portal-r*.04f&&Math.abs(fromX-hx)<r*.7f){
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
        long age=Math.max(0,now-flightAt),linger=fullPortrait?610:BEE_LINGER,returnMs=fullPortrait?185:BEE_RETURN;
        if(age<travelMs){
            float u=age/(float)travelMs;
            boolean leavingHome=fullPortrait||flightPortal>=0&&fromY<flightPortal-r*.04f&&Math.abs(fromX-hx)<r*.7f;
            flyTo(pose,hx,hy,r,leavingHome?departureEase(u):targetEase(u),leavingHome?departureRate(u,travelMs):targetRate(u,travelMs));
            pose.travel=1;pose.scale=mix(fromScale,flightScale,smooth(age/48f));
        }else if(age<linger){
            float t=(age-travelMs)/(float)Math.max(1,linger-travelMs);
            pose.x=toX;pose.y=toY+sin(t*PI*2)*r*.065f*sin(t*PI);
            pose.vx=pose.vy=0;pose.travel=.40f;pose.scale=flightScale;
        }else if(age<linger+returnMs){
            float u=(age-linger)/(float)returnMs;
            flyHome(pose,hx,hy,r,fullPortrait?flyEase(u):homeEase(u),fullPortrait?flyRate(u,returnMs):homeRate(u,returnMs));
            pose.travel=1;pose.scale=mix(flightScale,1f,smooth((u-.24f)/.76f));
        }else{pose.x=hx;pose.y=hy;pose.vx=pose.vy=pose.travel=0;pose.scale=1;}
        pose.tilt=clamp(pose.vx/r*120,-14,14);
    }

    private Beat latest(){if(lastAt==NEVER)return null;Beat b=beats[(next+CAPACITY-1)%CAPACITY];return b.at==lastAt?b:null;}
    private static long settleStart(BuddyArt.Kind kind){return Math.max(480L,kind.reactionMs+60L);}
    private static final long SETTLE_EXPRESSION=210L;
    private boolean settling(BuddyArt.Kind kind,long age){
        long start=settleStart(kind);return burst>=3&&age>=start&&age<start+SETTLE_EXPRESSION&&deleteStarted==NEVER;
    }
    /** True when a short, clearly visible animation deserves a faster frame clock. */
    public boolean movingFast(BuddyArt.Kind kind,long now){
        if(kind==BuddyArt.Kind.CORAL&&deleteStarted!=NEVER||retractingDelete(now)||kind==BuddyArt.Kind.HOPS&&frogRecoiling(now))return true;
        if(lastAt!=NEVER&&settling(kind,now-lastAt))return true;
        if(lastAt==NEVER)return false;
        // A distant reaction may outlive the next nearby tap by a few frames.
        for(int i=1;i<=MAX_LIMBS;i++)if(beats[(next+CAPACITY-i)%CAPACITY].acting(kind,now))return true;
        return false;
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
    /** After a short burst of typing, let a little body settle at its perch. This
     * is a brief secondary acting pose, not ongoing confetti or another key effect. */
    private void settleExpression(BuddyArt.Kind kind,long age,float r){
        if(!settling(kind,age))return;
        Expression p=expression;long since=age-settleStart(kind);
        float phase=since/(float)SETTLE_EXPRESSION,arch=sin(phase*PI);
        float blink=bell(since,81,62);
        p.eyes=Math.min(p.eyes,1-.94f*blink);p.rightEye=Math.min(p.rightEye,1-.91f*bell(since,87,61));
        switch(kind){
            case RIPPLE:p.squash+=.26f*arch;p.y+=r*.036f*arch;p.tilt+=1.2f*sin(phase*PI*2);break;
            case HOPS:p.squash+=.18f*arch;p.y+=r*.029f*arch;break;
            case CORAL:p.squash+=.25f*arch;p.y+=r*.030f*arch;p.tilt-=1.4f*sin(phase*PI*2);break;
            case NIMBUS:p.squash-=.24f*arch;p.y-=r*.039f*arch;break;
            case POLLEN:p.y-=r*.055f*arch;p.flap=sin(since/12f)*arch*.51f;break;
            case GLIMMER:p.y-=r*.055f*arch;p.flap=sin(phase*PI*2)*arch*.65f;p.tilt-=2f*sin(phase*PI*2);break;
        }
    }
    private void express(BuddyArt.Kind kind,Beat latest,long age,float hx,float hy,float r,long now){
        Expression p=expression;
        long actionAge=latest==null?age:Math.max(0,latest.age(now));
        p.gazeX=latest==null?0:clamp((latest.x-hx)/(r*8),-1,1)*fading(age,210,680);
        p.gazeY=latest==null?0:clamp((latest.y-hy)/(r*8),-1,1)*fading(age,210,680);
        p.eyes=1;p.rightEye=1;p.flap=0;p.mood=0;p.y=hy;p.tilt=0;p.squash=0;p.exert=0;
        switch(kind){
            case RIPPLE:
                p.squash=.74f*bell(actionAge,24,28)-.48f*bell(actionAge,88,58)+.23f*bell(actionAge,170,54);
                p.y=hy+r*((fullPortrait?.025f:.08f)*bell(actionAge,24,28)-(fullPortrait?.04f:.16f)*bell(actionAge,95,85));p.tilt=-p.gazeX*6f*bell(actionAge,100,150);
                p.exert=bell(actionAge,98,130);break;
            case HOPS:
                p.squash=.37f*bell(actionAge,16,24)-.45f*bell(actionAge,82,60)+.22f*bell(actionAge,176,70);
                p.y=hy+r*(.08f*bell(actionAge,18,28)-(fullPortrait?.025f:.06f)*bell(actionAge,90,90));
                p.tilt=p.gazeX*5f*bell(actionAge,85,110);
                // The mouth stays visibly open while the tongue retracts, closing at the end.
                float reach=frogReach(latest,now);
                p.exert=reach<.04f?0:.40f+.59f*reach;
                break;
            case CORAL:
                p.squash=.39f*bell(actionAge,21,34)-.36f*bell(actionAge,88,72)+.21f*bell(actionAge,222,75);
                p.y=hy+r*(fullPortrait?.04f:.09f)*bell(actionAge,22,44);p.tilt=p.gazeX*(fullPortrait?7.5f:5.0f)*bell(actionAge,91,127);
                p.exert=bell(actionAge,94,141);break;
            case NIMBUS:
                p.squash=.61f*bell(actionAge,33,45)-.49f*bell(actionAge,94,58)+.20f*bell(actionAge,153,53);
                p.y=hy+r*(.07f*bell(actionAge,33,43)-(fullPortrait?.04f:.12f)*bell(actionAge,90,68));p.tilt=p.gazeX*4f*bell(actionAge,92,100);
                p.exert=bell(actionAge,63,112);break;
            case GLIMMER:
                p.squash=-.38f*bell(actionAge,108,115)+.26f*bell(actionAge,241,94);
                p.y=hy-r*.21f*bell(actionAge,112,160);p.tilt=-p.gazeX*8f*bell(actionAge,114,175);
                p.exert=bell(actionAge,103,170);
                if(actionAge<BuddyArt.Kind.GLIMMER.reactionMs)p.flap=sin(actionAge/67f)*fading(actionAge,180,BuddyArt.Kind.GLIMMER.reactionMs);
                break;
            case POLLEN:
                p.squash=.37f*bell(actionAge,140,80)-.13f*bell(actionAge,52,54);
                p.exert=bell(actionAge,130,220);break;
        }
        if(actionAge>=72&&actionAge<150&&latest!=null&&latest.seed%5==0){
            p.eyes=Math.min(p.eyes,.36f+Math.abs(actionAge-110)/55f);
            p.rightEye=Math.min(p.rightEye,.40f+Math.abs(actionAge-116)/56f);
        }
        if(kind==BuddyArt.Kind.GLIMMER&&latest!=null&&latest.seed%4==0&&actionAge<160)p.rightEye=1-.85f*bell(actionAge,90,65);
        if(age>710&&deleteStarted==NEVER)idleExpression(kind,hy,r,now);
        settleExpression(kind,age,r);
        if(latest!=null&&latest.erase&&age<250)p.mood=.55f*bell(age,96,152);
        if(attachedDelete(now)){
            p.mood=kind==BuddyArt.Kind.CORAL?.98f:.54f;
            p.exert=Math.max(p.exert,.44f);
            if(kind==BuddyArt.Kind.CORAL){p.y=hy+r*.025f*sin((now-deleteStarted)/91f);p.tilt=1.5f*sin((now-deleteStarted)/112f);p.squash=.13f+.065f*sin((now-deleteStarted)/123f);}
        }else if(deleteReleased!=NEVER&&now-deleteReleased<210L){
            p.mood=Math.max(p.mood,(kind==BuddyArt.Kind.CORAL?.98f:.54f)*fading(now-deleteReleased,38,210));
        }
        if(p.mood>.05f){p.eyes=Math.min(p.eyes,1-p.mood*.44f);p.rightEye=Math.min(p.rightEye,1-p.mood*.44f);}
    }
    /** A shaped character must survive its extreme pose in a real, small rail
     * cell. The full gallery has no such constraint. Only reduce/shift a pose
     * when its own painted silhouette would otherwise clip into the window
     * edge or competing microphone/suggestion cells. */
    private void fitPerch(BuddyArt.Kind kind,float r,float y,float tilt,float squash,float exert,float top,float bottom,float left,float right){
        fitted.radius=r;fitted.y=y;
        if(fullPortrait||r<=0||bottom<=top||right<=left)return;
        float side,up,down;
        switch(kind){
            case RIPPLE:side=.85f;up=1f;down=.91f;break;
            case HOPS:side=1.04f;up=.84f;down=.80f;break;
            case CORAL:side=.94f+.08f*exert;up=.89f;down=.80f+.045f*exert;break;
            case NIMBUS:side=1.01f;up=.80f;down=.70f;break;
            case POLLEN:side=1.16f;up=1.22f;down=.94f;break;
            case GLIMMER:side=.99f;up=1.03f;down=.99f;break;
            default:return;
        }
        float a=tilt*PI/180f,c=Math.abs(cos(a)),s=Math.abs(sin(a));
        side*=1+squash*.10f;up*=1-squash*.12f;down*=1-squash*.12f;
        float horizontal=side*c+Math.max(up,down)*s;
        float upper=up*c+side*s,lower=down*c+side*s,margin=r*.035f;
        float scale=Math.min(1f,Math.min((right-left-2*margin)/(2*r*horizontal),(bottom-top-2*margin)/(r*(upper+lower))));
        fitted.radius=r*clamp(scale,.1f,1f);
        float low=top+margin+upper*fitted.radius,high=bottom-margin-lower*fitted.radius;
        fitted.y=low<=high?clamp(y,low,high):(top+bottom)*.5f;
    }
    /** Exact attachment space of the same transformed character portrait. Effects
     * stay attached to the right mouth, foot or hand as the body squashes and
     * turns. Compute the transform once for all simultaneous reactions. */
    private void attachmentTransform(BuddyArt.Kind kind,float r,Expression p){
        float a=p.tilt*PI/180f,cos=cos(a),sin=sin(a);
        float x=r*(1+p.squash*.10f),y=r*(1-p.squash*.12f),wide=galleryWidth(kind),tall=galleryActingHeight(kind,p.exert);
        p.portXX=wide*cos*x;p.portXY=-wide*sin*y;
        p.portYX=tall*sin*x;p.portYY=tall*cos*y;
    }
    private float attachmentX(float hx,Expression p,float localX,float localY){return hx+p.portXX*localX+p.portXY*localY;}
    private float attachmentY(Expression p,float localX,float localY){return p.y+p.portYX*localX+p.portYY*localY;}
    private void coralFromFoot(BuddyArt.Surface c,Beat b,float hx,float r,long age,Expression p,float keyTop,float perchLeft,float perchRight,float left,float top,float right,float bottom,float wave,long now){
        float side=b.x<hx?-1:1,localX=side*(.28f+(b.seed%3)*.15f),localY=.44f+(b.seed%2)*.11f;
        float cut=cutAlpha(b,now);
        effects.tentacle(c,b,hx,attachmentX(hx,p,localX,localY),
            attachmentY(p,localX,localY),r,age,keyTop,perchLeft,perchRight,left,top,right,bottom,wave,
            b.cutAt==NEVER?-1f:b.cutReach*cut,b.cutAt==NEVER?1f:cut);
    }
    private void waterFromBody(BuddyArt.Surface c,Beat b,float hx,float r,long age,Expression p,float keyTop,float perchLeft,float perchRight,long now){
        // The drop squeezes this elastic bead from its lower side; in the
        // tiny strip keep the departure a little nearer the centre.
        float side=b.x<hx?-1:1,localX=side*(fullPortrait?.46f:.34f),localY=fullPortrait?.43f:.50f;
        float cut=cutAlpha(b,now);
        effects.splash(c,b,attachmentX(hx,p,localX,localY),
            attachmentY(p,localX,localY),r,age,keyTop,perchLeft,perchRight,b.cutAt==NEVER?-1f:b.cutReach*cut,cut);
    }
    private void cloudFromBelly(BuddyArt.Surface c,Beat b,float hx,float r,long age,Expression p,float keyTop,float perchLeft,float perchRight,long now){
        float side=b.x<hx?-1:1,localX=side*.32f,localY=.49f;
        effects.lightning(c,b,attachmentX(hx,p,localX,localY),
            attachmentY(p,localX,localY),r,age,keyTop,perchLeft,perchRight,cutAlpha(b,now));
    }
    private void wispFromHand(BuddyArt.Surface c,Beat b,float hx,float r,long age,Expression p,float keyTop,float perchLeft,float perchRight,long now){
        // The spectral puffs leave the hand even as the ghost bobs and leans.
        float side=b.x<hx?-1:1,lift=p.exert*(.07f+.13f*Math.max(0,side*p.gazeX));
        float localX=side*.77f,localY=(.27f-lift)*BuddyArt.GHOST_STRETCH;
        effects.wisp(c,b,attachmentX(hx,p,localX,localY),
            attachmentY(p,localX,localY),r,age,keyTop,perchLeft,perchRight,cutAlpha(b,now));
    }
    public enum Layer { ALL, MARKS, ACTOR }

    /** The stamp layer changes only on impact, during its brief growth, or once an
     * independent fade advances. While stamps are steady, expensive path replay is unnecessary. */
    public long markRevision(long now,boolean animate){
        if(!animate)return 0;
        long revision=0;boolean any=false;
        for(int i=0;i<CAPACITY;i++){
            Beat b=beats[(next+i)%CAPACITY];
            if(b.at==NEVER||b.markRadius<=.01f)continue;
            long age=now-b.impact;
            if(b.markOpacity(now)<.018f)continue;
            long phase=age<105?age/24:age<=MARK_HOLD?5:6+(age-MARK_HOLD)/48;
            long retire=b.retireAt==NEVER?0:1+Math.max(0,now-b.retireAt)/24;
            revision=(revision*1099511628211L)^(b.seed*67L+phase+retire*31L);any=true;
        }
        return any?(revision==0?1:revision):0;
    }
    /** The static body does not need re-recording each time an older mark fades. */
    public long actorRevision(BuddyArt.Kind kind,long now,boolean animate){
        if(!animate)return 0;
        long age=idleAge(now),cycle=age%kind.idlePeriodMs;
        if(lastAt!=NEVER&&(age<710||settling(kind,age))||kind==BuddyArt.Kind.CORAL&&deleteStarted!=NEVER||deleteReleased!=NEVER&&now-deleteReleased<210L)return now/18+1;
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
        if(!animate){if(layer!=Layer.MARKS)portrait(c,kind,hx,hy,r,true);c.restore();return;}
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
        float bodyRadius=r;
        if(kind!=BuddyArt.Kind.POLLEN){
            if(keyTop>top){fitPerch(kind,r,p.y,p.tilt,p.squash,p.exert,top,keyTop,perchLeft,perchRight);bodyRadius=fitted.radius;p.y=fitted.y;}
            attachmentTransform(kind,bodyRadius,p);
        }
        for(int i=0;i<CAPACITY;i++){
            Beat b=beats[(next+i)%CAPACITY];if(b.at==NEVER)continue;
            effects.impact(c,kind,b,now,r);
            if(kind==BuddyArt.Kind.POLLEN)effects.beeSpill(c,b,now,r);
        }
        int limit=kind==BuddyArt.Kind.CORAL?MAX_LIMBS:kind==BuddyArt.Kind.HOPS?1:kind==BuddyArt.Kind.RIPPLE?3:2;
        int live=0;for(int i=1;i<=limit;i++){
            Beat b=beats[(next+CAPACITY-i)%CAPACITY];
            if(b.at==NEVER||kind==BuddyArt.Kind.POLLEN)break;
            if(b.acting(kind,now))live=i;
        }
        boolean heldArm=kind==BuddyArt.Kind.CORAL&&(attachedDelete(now)||retractingDelete(now));
        if(heldArm){
            long life=deleteStarted!=NEVER?Math.min(now-deleteStarted,BuddyEffects.CORAL_HOLD_MS-35L):BuddyEffects.CORAL_HOLD_MS+(now-deleteReleased);
            float wave=deleteStarted!=NEVER?.65f+.35f*sin((now-deleteStarted)/123f):0f;
            coralFromFoot(c,heldDelete,hx,r,life,p,keyTop,perchLeft,perchRight,l,top,right,bottom,wave,now);
        }
        for(int i=live;i>=1;i--){
            Beat b=beats[(next+CAPACITY-i)%CAPACITY];long life=b.age(now);
            if(!b.acting(kind,now)||life<0||cutAlpha(b,now)<.018f)continue;
            if(heldArm&&b.erase&&b.at==heldDelete.at)continue;
            switch(kind){case RIPPLE:waterFromBody(c,b,hx,r,life,p,keyTop,perchLeft,perchRight,now);break;case HOPS:break;
                case CORAL:coralFromFoot(c,b,hx,r,life,p,keyTop,perchLeft,perchRight,l,top,right,bottom,0,now);break;case NIMBUS:cloudFromBelly(c,b,hx,r,life,p,keyTop,perchLeft,perchRight,now);break;
                case GLIMMER:wispFromHand(c,b,hx,r,life,p,keyTop,perchLeft,perchRight,now);break;case POLLEN:break;}
        }
        if(kind==BuddyArt.Kind.POLLEN){
            position(now,r,hx,hy,flying);
            // The mini gallery may peek its outer wing at a card edge like the
            // reference. On the real keyboard the full body stays in its rail.
            float margin=keyTop>0?r:r*flying.scale*.50f;
            float x=clamp(flying.x,l+margin,right-margin),y=clamp(flying.y+(p.y-hy),top+r*1.12f,bottom-r);
            float flap=flying.travel>0?sin((now%10000L)/14f)*flying.travel:p.flap;
            float lookX=flying.travel>0?clamp(flying.vx/(r*.055f),-1,1)*.90f:p.gazeX;
            float lookY=flying.travel>0?clamp(.42f+flying.vy/(r*.07f),-1,1):p.gazeY;
            float beeRadius=r*flying.scale,beeTilt=flying.tilt+p.tilt;
            if(keyTop>top&&flying.travel==0){fitPerch(kind,beeRadius,y,beeTilt,p.squash,p.exert,top,keyTop,perchLeft,perchRight);beeRadius=fitted.radius;y=fitted.y;}
            // The reference's tiny flying bee becomes a plumper horizontal
            // oval as it leaves the card perch. Share the flight scale curve
            // so that the squash releases gradually on its way home. Keep
            // the already matched real-keyboard travel geometry unchanged.
            float billow=fullPortrait?smooth((1-flying.scale)/Math.max(.05f,1-flightScale))*.34f:0f;
            paintPortrait(c,kind,x,y,beeRadius,p.eyes,p.rightEye,lookX,lookY,p.exert,beeTilt,p.squash+billow,flap,p.mood);
        }else{
            paintPortrait(c,kind,hx,p.y,bodyRadius,p.eyes,p.rightEye,p.gazeX,p.gazeY,p.exert,p.tilt,p.squash,p.flap,p.mood);
            // Put the tongue on the front of the frog's articulated mouth, not behind its belly.
            if(kind==BuddyArt.Kind.HOPS&&latest!=null&&(live>0||frogRecoiling(now))){
                boolean recoiling=frogRecoiling(now);Beat tongue=recoiling?frogRecoil:latest;
                long life=recoiling?BuddyEffects.frogHold(fullPortrait):latest.age(now);
                float curl=recoiling?(frogWasRetracting?1f:smooth((now-frogRecoilAt)/(float)Math.max(1,frogRecoilDuration))):1f;
                effects.frogTongue(c,tongue,attachmentX(hx,p,0,.10f),attachmentY(p,0,.10f),r,life,keyTop,perchLeft,perchRight,recoiling?frogRecoilReach(now):-1f,curl);
            }
        }
        c.restore();
    }
    /** A reserved companion remains in its strip cell when an actual editing/swipe ruler owns
     * the keys. No limb or key mark competes with the user's gesture. */
    public void perch(BuddyArt.Surface c,BuddyArt.Kind kind,float hx,float hy,float r,float mood){
        float eyes=1-mood*.40f;
        paintPortrait(c,kind,hx,hy,r,eyes,eyes,0,0,0,0,0,0,mood);
    }
    /** The gallery may render the exact same artwork asleep or awake without creating a typing reaction. */
    public void portrait(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,boolean awake){
        float eyes=awake?1f:BuddyArt.SLEEPING_EYES;paintPortrait(c,kind,x,y,r,eyes,eyes,0,0,0,0,0,0,0);
    }
    private void wakePose(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float progress,float top,float bottom,float left,float right){
        float t=clamp(progress,0,1),bounce=sin(clamp(t/.46f,0,1)*PI);
        float eyes=BuddyArt.greetingEyes(smooth((t-.97f)/.03f));
        float flap=kind==BuddyArt.Kind.POLLEN?sin(t*PI*6)*bounce:kind==BuddyArt.Kind.GLIMMER?sin(t*PI*2)*bounce:0;
        float pos=y-r*.105f*bounce,tilt=2f*sin(t*PI*2)*bounce,squash=-.36f*bounce;
        if(bottom>top){fitPerch(kind,r,pos,tilt,squash,.33f*bounce,top,bottom,left,right);r=fitted.radius;pos=fitted.y;}
        paintPortrait(c,kind,x,pos,r,eyes,eyes,0,0,.33f*bounce,tilt,squash,flap,0);
    }
    public void wake(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float progress){wakePose(c,kind,x,y,r,progress,0,0,0,0);}
    public void wakeKeyboard(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float progress,float top,float bottom,float left,float right){
        c.save();c.clip(left,top,right,bottom);wakePose(c,kind,x,y,r,progress,top,bottom,left,right);c.restore();
    }
    public void rest(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float blink){
        float b=clamp(blink,0,1),open=1-.94f*b,right=open;
        float lift=0,tilt=0,squash=0,flap=0;
        switch(kind){
            case RIPPLE:squash=.16f*b;lift=-.025f*b;break;
            case HOPS:squash=.11f*b;break;
            case CORAL:tilt=1.6f*b;squash=.16f*b;break;
            case NIMBUS:lift=-.045f*b;squash=-.20f*b;break;
            case POLLEN:lift=-.06f*b;flap=.54f*b;break;
            case GLIMMER:right=1-.28f*b;lift=-.04f*b;tilt=-2f*b;flap=.35f*b;break;
        }
        paintPortrait(c,kind,x,y+r*lift,r,open,right,0,0,0,tilt,squash,flap,0);
    }
    public void sleep(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float r,float progress){
        float t=clamp(progress,0,1);
        float closed=t<.78f?1-smooth(clamp((t-.26f)/.52f,0,1)):-1-smooth((t-.78f)/.22f);
        paintPortrait(c,kind,x,y+r*.045f*sin(t*PI),r,closed,closed,0,0,0,0,.12f*sin(t*PI),0,0);
    }
}
