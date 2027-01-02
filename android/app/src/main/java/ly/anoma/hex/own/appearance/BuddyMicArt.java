package ly.anoma.hex.own;

import static ly.anoma.hex.own.BuddyMath.*;

/** The mascot IS the mic head. A fixed yoke/stand reads as a microphone without
 * enclosing or cropping the species' silhouette. Shared actual Android/desktop
 * vector renderer. State and motion never change its reserved control bounds. */
public final class BuddyMicArt {
    private static final BuddyArt.Vector YOKE=new BuddyArt.Vector(32).m(.10f,.37f)
        .c(.10f,.60f,.23f,.78f,.50f,.78f).c(.77f,.78f,.90f,.60f,.90f,.37f).freeze();
    private static final BuddyArt.Vector CHECK=new BuddyArt.Vector(12).m(.76f,.85f).l(.81f,.90f).l(.90f,.80f).freeze();
    private static final int CORAL=0xffea4f70,CORAL_SHADE=0xffbb3659,CORAL_HIGHLIGHT=0xffffc5ce;
    private static final int WATER=0xffabdfff,THUNDER=0xfff9cb63,WISP=0xffcbb5ff;
    private final BuddyArt artist=new BuddyArt();
    private final BuddyArt.Vector curl=new BuddyArt.Vector(40),spark=new BuddyArt.Vector(24);

    public static long typingMillis(BuddyArt.Kind kind){
        switch(kind){case RIPPLE:return 260;case HOPS:return 245;case CORAL:return 320;case NIMBUS:return 225;case POLLEN:return 340;case GLIMMER:return 290;default:return 260;}
    }
    public static long idleMillis(BuddyArt.Kind kind){return kind.idlePeriodMs;}
    public static long idleWindow(BuddyArt.Kind kind){return Math.min(290,kind.idleWindowMs);}
    /** Continuous retriggerable attack/release at the bounded input redraw cadence. */
    public static float pulse(float already,long elapsed,long duration){
        if(elapsed<0||elapsed>=duration)return 0;
        long attack=Math.min(75,Math.max(1,duration/3));
        return elapsed<attack?mix(clamp(already,0,1),1,smooth(elapsed/(float)attack)):
            1-smooth((elapsed-attack)/(float)Math.max(1,duration-attack));
    }

    public void draw(BuddyArt.Surface c,BuddyArt.Kind kind,float x,float y,float side,int ink,int sheet,
                     boolean listening,float energy,float blink,float phase){
        if(kind==null||side<=0)return;
        energy=clamp(energy,0,1);blink=clamp(blink,0,1);phase=phase-(float)Math.floor(phase);
        c.save();c.translate(x-side*.5f,y-side*.5f);c.scale(side,side);
        // A thin outline and foot attach directly to the character, not another
        // pill around it. The same geometry is used for idle, listening, and check.
        c.stroke(YOKE,sheet,.087f,1);c.stroke(YOKE,ink,.047f,1);
        c.line(.50f,.78f,.50f,.94f,sheet,.087f,1);c.line(.50f,.78f,.50f,.94f,ink,.047f,1);
        c.line(.34f,.94f,.66f,.94f,sheet,.086f,1);c.line(.34f,.94f,.66f,.94f,ink,.047f,1);
        float radius,wide,tall,cy,gaze=0,gazeY=0,tilt=0,squash=0,flap=0,exert=energy;
        float sway=sin(phase*PI*2),detail=sin(phase*PI*4);
        float eyes=1-.94f*blink,rightEyes=eyes;
        // Each portrait is gently proportioned into a substantial microphone
        // head, preserving its actual eyes, cheeks, crest, feet, wings and limbs.
        switch(kind){
            case RIPPLE: radius=.345f;wide=1.12f;tall=.94f;cy=.355f;gaze=energy*sway*.36f;gazeY=energy*.12f;squash=energy*.34f;break;
            case HOPS: radius=.355f;wide=1.02f;tall=1.04f;cy=.355f;gaze=energy*sway*.22f;squash=-energy*.36f;break;
            case CORAL: radius=.365f;wide=1.00f;tall=.98f;cy=.358f;gaze=energy*sway*.40f;tilt=energy*sway*3f;squash=energy*.22f;break;
            case NIMBUS: radius=.36f;wide=.98f;tall=1.12f;cy=.355f;gazeY=-energy*.12f;squash=-energy*.28f;break;
            case POLLEN: radius=.30f;wide=1.12f;tall=.99f;cy=.35f;gaze=energy*sway*.30f;flap=detail*energy+.44f*blink;squash=energy*.14f;break;
            case GLIMMER: radius=.335f;wide=1.12f;tall=.98f;cy=.35f;gaze=energy*sway*.27f;tilt=energy*sway*2.9f;flap=sway*energy;rightEyes=1-.45f*blink;break;
            default: radius=.34f;wide=tall=1;cy=.355f;
        }
        // Listening uses the same fixed centre and body scale. Only the species'
        // internal expressions/elastic reaction change from a loudness envelope.
        c.save();c.translate(.50f,cy);c.scale(wide,tall);
        artist.portraitMood(c,kind,0,0,radius,eyes,rightEyes,gaze,gazeY,exert,tilt,squash,flap,0);
        c.restore();
        if(energy>.015f){
            switch(kind){
                case RIPPLE:
                    c.dot(.14f-.035f*energy,.51f-.09f*energy,.031f+.013f*energy,WATER,energy*.92f);
                    c.dot(.85f+.037f*energy,.56f-.068f*energy,.027f,WATER,energy*.83f);break;
                case CORAL:
                    // Two tiny expressive curls, each tethered to the actual
                    // lower scallop rather than a detached bouncing sticker.
                    for(int dir=-1;dir<=1;dir+=2){
                        float root=.50f+dir*.23f,tip=.50f+dir*(.36f+.045f*energy),wave=.059f*energy*(dir==1?sway:-sway);
                        curl.reset().m(root,.57f).c(root+dir*.05f,.64f,tip,.70f,tip,.61f+wave)
                            .q(tip-dir*.005f,.55f+wave,tip-dir*.052f,.58f+wave);
                        c.stroke(curl,CORAL_SHADE,.072f,energy*.95f);c.stroke(curl,CORAL,.054f,energy);
                        c.dot(tip-dir*.007f,.61f+wave,.018f,CORAL_HIGHLIGHT,energy*.90f);
                    }break;
                case NIMBUS:
                    float s=energy*.90f;
                    spark.reset().m(.15f,.45f).l(.10f,.53f).l(.17f,.52f).l(.12f,.62f);
                    c.stroke(spark,THUNDER,.036f,s);break;
                case GLIMMER:
                    float w=.036f*energy;
                    c.ovalSolid(.13f,.46f-w,.031f,.024f,WISP,energy*.70f);
                    c.ovalSolid(.86f,.40f+w,.022f,.018f,WISP,energy*.78f);break;
                default:break; // frog cheeks and buzzing wings already articulate in the original portrait
            }
        }
        if(listening){
            // Actual Finish affordance sits in a reserved corner; it NEVER pushes
            // the creature or stem sideways. Real processing still uses the spinner.
            c.dot(.83f,.85f,.145f,sheet,1);c.dot(.83f,.85f,.122f,ink,1);
            c.stroke(CHECK,sheet,.045f,1);
        }
        c.restore();
    }
}
