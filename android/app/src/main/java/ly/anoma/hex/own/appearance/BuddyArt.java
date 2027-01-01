package ly.anoma.hex.own;

/** Original, resolution-independent character artwork, shared by Android and the design renderer.
 * Coordinates are in mascot radii. All static paths and brushes are built just once. */
public final class BuddyArt {
    // Eye expressions share the one floating openness parameter in the small rig.
    // Ordinary blinking stays in [0,1]; a sleep or delighted opening is distinct.
    static final float SLEEPING_EYES=-2f,GREETING_EYES=2f,GHOST_STRETCH=1.16f;
    static float greetingEyes(float reveal){return GREETING_EYES+BuddyMath.clamp(reveal,0,1);}
    private static boolean asleep(float value){return value<=SLEEPING_EYES;}
    private static boolean greeting(float value){return value>=GREETING_EYES;}
    private static float sleepBlend(float value){return BuddyMath.clamp(-value-1f,0f,1f);}
    private static float opening(float value){return greeting(value)?value-GREETING_EYES:value;}
    public enum Kind {
        RIPPLE(72,310,4900,350),
        HOPS(66,300,5400,390),
        CORAL(78,310,4700,320),
        NIMBUS(45,225,6100,420),
        POLLEN(100,690,5800,410),
        GLIMMER(82,370,6200,450);
        final int strikeMs,reactionMs,idlePeriodMs,idleWindowMs;
        Kind(int strikeMs,int reactionMs,int idlePeriodMs,int idleWindowMs){
            this.strikeMs=strikeMs;this.reactionMs=reactionMs;this.idlePeriodMs=idlePeriodMs;this.idleWindowMs=idleWindowMs;
        }
    }
    public interface Surface {
        void save(); void restore(); void translate(float x,float y); void scale(float x,float y); void rotate(float degrees);
        void clip(float l,float t,float r,float b);
        /** The strip cell and key area form one drawing region; neighboring controls are excluded. */
        void clipKeyboard(float l,float top,float r,float bottom,float keyTop,float perchLeft,float perchRight);
        void fill(Vector p, Brush brush, float alpha);
        void stroke(Vector p, int colour, float width, float alpha);
        void oval(float x,float y,float rx,float ry,Brush brush,float alpha);
        void ovalSolid(float x,float y,float rx,float ry,int colour,float alpha);
        void ovalStroke(float x,float y,float rx,float ry,int colour,float width,float alpha);
        void dot(float x,float y,float r,int colour,float alpha);
        void line(float x1,float y1,float x2,float y2,int colour,float width,float alpha);
        void rounded(float left,float top,float right,float bottom,float corner,int colour,float alpha);
    }
    public static final class Vector {
        public static final int MOVE=1, LINE=2, QUAD=3, CUBIC=4, CLOSE=5;
        public final float[] data;
        public int size;
        public boolean immutable;
        public Vector(int capacity){data=new float[capacity];}
        public Vector reset(){size=0;return this;}
        public Vector m(float x,float y){data[size++]=MOVE;data[size++]=x;data[size++]=y;return this;}
        public Vector l(float x,float y){data[size++]=LINE;data[size++]=x;data[size++]=y;return this;}
        public Vector q(float x,float y,float a,float b){data[size++]=QUAD;data[size++]=x;data[size++]=y;data[size++]=a;data[size++]=b;return this;}
        public Vector c(float x,float y,float a,float b,float z,float w){data[size++]=CUBIC;data[size++]=x;data[size++]=y;data[size++]=a;data[size++]=b;data[size++]=z;data[size++]=w;return this;}
        public Vector z(){data[size++]=CLOSE;return this;}
        public Vector freeze(){immutable=true;return this;}
    }
    public static final class Brush {
        public static final int SOLID=0, LINEAR=1, RADIAL=2;
        public final int kind;
        public final float x1,y1,x2,y2;
        public final int[] colours;
        public final float[] stops;
        private Brush(int kind,float x1,float y1,float x2,float y2,int[] colours,float[] stops){
            this.kind=kind;this.x1=x1;this.y1=y1;this.x2=x2;this.y2=y2;this.colours=colours;this.stops=stops;
        }
        public static Brush solid(int color){return new Brush(SOLID,0,0,0,0,new int[]{color},null);}
        public static Brush linear(float x1,float y1,float x2,float y2,int... colors){return new Brush(LINEAR,x1,y1,x2,y2,colors,stops(colors.length));}
        public static Brush radial(float x,float y,float radius,int... colors){return new Brush(RADIAL,x,y,radius,0,colors,stops(colors.length));}
        private static float[] stops(int n){float[] result=new float[n];for(int i=0;i<n;i++)result[i]=i/(float)(n-1);return result;}
    }
    private static Vector p(){return new Vector(160);}
    private static Brush solid(int c){return Brush.solid(c);}
    private static Brush grad(int... c){return Brush.linear(-.35f,-.82f,.3f,.88f,c);}
    public static int rgb(int color){return 0xff000000|color;}
    private static final int WHITE=rgb(0xffffff), INK=rgb(0x302a3d), EYE=rgb(0x252031);
    private static final Brush EYE_BODY=grad(rgb(0x544764),rgb(0x282235),rgb(0x1f1b2b));
    private static final Brush EYE_SHINE=solid(WHITE);
    private static final Brush SOFT_SHADOW=Brush.radial(0,0,1f,0x44301b46,0x22301b46,0x00301b46);
    private static final Brush GLOSS=Brush.linear(-.6f,-.8f,.3f,.5f,0xccffffff,0x33ffffff,0x00ffffff);
    private static final Brush BLUSH=Brush.radial(0,0,1f,0x99ff9ebc,0x35ff9ebc,0x00ff9ebc);
    private static final Brush MOUTH=solid(rgb(0x862d55)),HAPPY_MOUTH=solid(INK);
    private static final Brush TONGUE=grad(rgb(0xffa6c1),rgb(0xef608e),rgb(0xc03c6b));

    /** The six silhouettes have distinct anatomy, not recoloured circles. */
    private static final Vector DROP=p().m(-.02f,-.96f).c(.15f,-.59f,.79f,-.19f,.81f,.23f)
        .c(.83f,.66f,.49f,.87f,.04f,.88f).c(-.42f,.90f,-.82f,.64f,-.80f,.24f)
        .c(-.79f,-.16f,-.22f,-.60f,-.02f,-.96f).z().freeze();
    private static final Vector DROP_INNER=p().m(-.05f,-.78f).c(-.18f,-.51f,-.49f,-.29f,-.57f,.01f)
        .c(-.63f,.19f,-.61f,.31f,-.55f,.39f).c(-.78f,.15f,-.53f,-.22f,-.22f,-.57f)
        .q(-.09f,-.70f,-.05f,-.78f).z().freeze();
    private static final Vector DROP_HIGHLIGHT=p().m(-.47f,-.23f).c(-.42f,-.35f,-.33f,-.45f,-.22f,-.53f)
        .c(-.15f,-.56f,-.10f,-.50f,-.16f,-.44f).c(-.28f,-.31f,-.34f,-.19f,-.36f,-.08f)
        .c(-.40f,.02f,-.55f,-.05f,-.47f,-.23f).z().freeze();
    private static final Vector DROP_BOTTOM=p().m(-.66f,.47f).c(-.43f,.78f,.40f,.83f,.66f,.46f)
        .c(.60f,.71f,.31f,.85f,.02f,.86f).c(-.31f,.87f,-.58f,.72f,-.66f,.47f).z().freeze();
    private static final Brush DROP_BODY=Brush.linear(-.46f,-.8f,.38f,.9f,rgb(0xb9f2ff),rgb(0x65ccff),rgb(0x3c9ce7),rgb(0x377dcc));
    private static final Brush DROP_LIGHT=Brush.radial(-.36f,-.24f,.75f,0x88ffffff,0x30d6f7ff,0x00ffffff);
    private static final Brush DROP_LOW=Brush.linear(0,.35f,0,.91f,0x00415cba,0x66374b9a);

    private static final Vector FROG=p().m(-.76f,-.12f).c(-.86f,-.30f,-.79f,-.62f,-.58f,-.73f)
        .c(-.40f,-.83f,-.23f,-.70f,-.18f,-.58f).q(0,-.63f,.19f,-.58f)
        .c(.24f,-.74f,.43f,-.82f,.61f,-.72f).c(.82f,-.59f,.88f,-.31f,.77f,-.12f)
        .c(.95f,.15f,.84f,.47f,.63f,.60f).c(.36f,.81f,-.38f,.82f,-.65f,.59f)
        .c(-.86f,.45f,-.94f,.16f,-.76f,-.12f).z().freeze();
    private static final Vector FROG_LEFT_FOOT=p().m(-.46f,.48f).c(-.70f,.47f,-.89f,.63f,-.82f,.71f)
        .q(-.78f,.76f,-.68f,.73f).q(-.60f,.79f,-.49f,.74f).q(-.38f,.76f,-.35f,.69f)
        .q(-.31f,.58f,-.46f,.48f).z().freeze();
    private static final Vector FROG_BELLY=p().m(-.46f,.43f).c(-.46f,.27f,-.25f,.24f,0,.24f)
        .c(.27f,.24f,.46f,.30f,.47f,.44f).c(.48f,.63f,.25f,.70f,-.01f,.70f)
        .c(-.29f,.70f,-.48f,.60f,-.46f,.43f).z().freeze();
    private static final Vector FROG_HEAD_GLOSS=p().m(-.67f,-.33f).q(-.59f,-.54f,-.39f,-.56f).q(-.21f,-.54f,-.22f,-.45f)
        .q(-.41f,-.40f,-.52f,-.27f).q(-.65f,-.19f,-.67f,-.33f).z().freeze();
    private static final Brush FROG_BODY=grad(rgb(0xb0f18a),rgb(0x76d861),rgb(0x43b75b),rgb(0x27914e));
    private static final Brush FROG_BELLY_PAINT=grad(rgb(0xf2ffc5),rgb(0xc7ef8b),rgb(0xa6d877));
    private static final Brush FROG_FOOT=grad(rgb(0x84e480),rgb(0x40b65d),rgb(0x28944d));
    private static final Brush FROG_EYE=grad(rgb(0xfffff3),rgb(0xf2fbd6),rgb(0xbde69b));
    private static final Brush FROG_LID=grad(rgb(0xc5f59d),rgb(0x87d969),rgb(0x5cbf55));
    private static final Brush FROG_RIM=Brush.radial(-.33f,-.37f,1.3f,0x45f6ffd4,0x14e4ffc1,0x005cab40);
    private static final Brush FROG_CHEEK_PAINT=Brush.radial(0,0,1f,0xccffa3a2,0x50ffa3a2,0x00ffa3a2);
    private static final Brush BELLY_GLOW=Brush.radial(-.11f,.36f,.59f,0x80fffbd5,0x10fffbd5,0x00ffffff);

    private static final Vector OCTOPUS=p().m(-.76f,.34f).c(-.83f,.17f,-.83f,-.09f,-.77f,-.34f)
        .c(-.68f,-.70f,-.37f,-.89f,.01f,-.88f).c(.44f,-.87f,.73f,-.61f,.79f,-.25f)
        .c(.85f,.03f,.77f,.25f,.76f,.38f).c(.90f,.44f,.98f,.54f,.89f,.65f)
        .c(.81f,.74f,.67f,.66f,.54f,.62f).c(.51f,.79f,.34f,.78f,.23f,.69f)
        .c(.18f,.83f,-.03f,.83f,-.12f,.70f).c(-.25f,.80f,-.43f,.77f,-.49f,.66f)
        .c(-.58f,.75f,-.76f,.74f,-.83f,.66f).c(-.95f,.59f,-.93f,.46f,-.76f,.34f).z().freeze();
    private static final Vector OCTOPUS_GLOSS=p().m(-.65f,-.31f).c(-.53f,-.61f,-.30f,-.72f,-.04f,-.72f)
        .c(.07f,-.71f,.15f,-.60f,.08f,-.55f).c(-.14f,-.51f,-.35f,-.40f,-.43f,-.23f)
        .c(-.54f,-.04f,-.72f,-.13f,-.65f,-.31f).z().freeze();
    private static final Vector OCTOPUS_LOW=p().m(-.80f,.43f).q(-.59f,.58f,-.38f,.53f).c(-.15f,.57f,.05f,.64f,.25f,.57f)
        .q(.60f,.48f,.78f,.39f).q(.93f,.49f,.89f,.65f).c(.78f,.76f,.62f,.66f,.54f,.62f)
        .q(.48f,.82f,.23f,.69f).q(.06f,.89f,-.12f,.70f).q(-.35f,.86f,-.49f,.66f)
        .q(-.74f,.84f,-.87f,.65f).q(-.95f,.52f,-.80f,.43f).z().freeze();
    private static final Brush OCTOPUS_BODY=grad(rgb(0xffbfa5),rgb(0xff9287),rgb(0xf46d76),rgb(0xd94e68));
    private static final Brush OCTOPUS_GLOWS=Brush.radial(-.38f,-.45f,.79f,0x77fff2dd,0x22fff1e0,0x00ffffff);
    private static final Brush OCTOPUS_RIM=Brush.radial(.45f,.13f,.98f,0x00e94362,0x14e94362,0x66cb3956);
    private static final Brush OCTOPUS_LOW_PAINT=Brush.linear(0,.35f,0,.81f,0x00ba355f,0x51b73b56);
    private static final Brush OCTOPUS_STRAIN=Brush.radial(0,.21f,1.1f,0x52d94a61,0x21e94e63,0x00e94e63);

    private static final Vector CLOUD=p().m(-.88f,.30f).c(-.93f,.04f,-.79f,-.12f,-.59f,-.18f)
        .c(-.58f,-.50f,-.36f,-.70f,-.08f,-.69f).c(.10f,-.70f,.25f,-.62f,.33f,-.47f)
        .c(.50f,-.51f,.69f,-.38f,.72f,-.17f).c(.89f,-.12f,.99f,.05f,.95f,.25f)
        .c(.96f,.53f,.78f,.65f,.54f,.66f).l(-.54f,.66f).c(-.79f,.65f,-.92f,.51f,-.88f,.30f).z().freeze();
    private static final Vector CLOUD_GLOSS=p().m(-.51f,-.14f).c(-.48f,-.41f,-.25f,-.56f,-.03f,-.56f)
        .q(.17f,-.55f,.23f,-.43f).c(.02f,-.49f,-.22f,-.35f,-.32f,-.18f)
        .q(-.43f,-.06f,-.51f,-.14f).z().freeze();
    private static final Vector CLOUD_LOW=p().m(-.83f,.37f).c(-.57f,.54f,.56f,.61f,.92f,.31f)
        .c(.91f,.52f,.74f,.65f,.54f,.66f).l(-.54f,.66f).q(-.85f,.64f,-.83f,.37f).z().freeze();
    private static final Brush CLOUD_BODY=grad(rgb(0xf0f6ff),rgb(0xe5edff),rgb(0xcfddf7),rgb(0xaabbe6));
    private static final Brush CLOUD_LIGHT=Brush.radial(-.18f,-.27f,.88f,0x88ffffff,0x22ffffff,0x00ffffff);
    private static final Brush CLOUD_LOBE=Brush.radial(-.28f,-.41f,.84f,0xc0ffffff,0x35ffffff,0x00ffffff);
    private static final Brush CLOUD_CHARGE=Brush.linear(0,.02f,0,.70f,0x00646ad5,0x257777c1,0x556b74c8);
    private static final Brush CLOUD_LOW_PAINT=Brush.linear(0,.38f,0,.68f,0x00b8a8e4,0x55908bd0);

    private static final Vector BEE=p().m(-.66f,-.17f).c(-.66f,-.53f,-.34f,-.71f,.01f,-.70f)
        .c(.37f,-.71f,.69f,-.48f,.71f,-.13f).c(.86f,.31f,.55f,.74f,.02f,.77f)
        .c(-.50f,.79f,-.85f,.39f,-.66f,-.17f).z().freeze();
    private static final Vector BEE_STRIPE=p().m(-.70f,.34f).c(-.40f,.48f,.40f,.49f,.72f,.33f)
        .q(.69f,.46f,.61f,.54f).c(.27f,.64f,-.31f,.63f,-.60f,.54f).q(-.67f,.46f,-.70f,.34f).z().freeze();
    private static final Vector BEE_GLOSS=p().m(-.52f,-.33f).c(-.36f,-.55f,-.10f,-.59f,.06f,-.55f)
        .q(.17f,-.52f,.10f,-.44f).c(-.14f,-.47f,-.26f,-.30f,-.38f,-.23f)
        .q(-.49f,-.18f,-.52f,-.33f).z().freeze();
    private static final Vector WING=p().m(-.09f,.02f).c(-.43f,-.62f,-.91f,-.78f,-.94f,-.37f)
        .c(-.97f,-.03f,-.59f,.22f,-.18f,.19f).q(-.10f,.13f,-.09f,.02f).z().freeze();
    private static final Vector WING_VEIN=p().m(-.22f,.08f).q(-.53f,-.29f,-.75f,-.36f).m(-.43f,-.18f).q(-.53f,-.37f,-.52f,-.48f).freeze();
    private static final Brush BEE_BODY=grad(rgb(0xffef99),rgb(0xffdc56),rgb(0xffc638),rgb(0xe9a026));
    private static final Brush BEE_GLOW=Brush.radial(-.25f,-.32f,.92f,0x66fff8b4,0x14fff8b4,0x00ffffff);
    private static final Brush BEE_STRIPE_PAINT=grad(rgb(0x584344),rgb(0x392f39),rgb(0x2d2732));
    private static final Brush WING_PAINT=grad(0xf5ffffff,0xcce7f8ff,0x99a7d8f6);

    private static final Vector GHOST=p().m(-.70f,.20f).c(-.77f,.04f,-.79f,-.14f,-.74f,-.35f)
        .c(-.66f,-.68f,-.36f,-.86f,.01f,-.86f).c(.39f,-.86f,.71f,-.63f,.76f,-.28f)
        .c(.79f,-.08f,.75f,.07f,.75f,.17f).c(.87f,.17f,.96f,.27f,.86f,.35f)
        .q(.76f,.42f,.66f,.36f).l(.65f,.61f).q(.65f,.81f,.46f,.78f)
        .q(.33f,.76f,.26f,.66f).q(.03f,.51f,-.15f,.72f).q(-.35f,.86f,-.49f,.69f)
        .q(-.67f,.83f,-.70f,.58f).l(-.70f,.37f).q(-.88f,.43f,-.91f,.31f)
        .q(-.91f,.21f,-.70f,.20f).z().freeze();
    private static final Vector GHOST_GLOSS=p().m(-.57f,-.31f).c(-.47f,-.56f,-.26f,-.70f,-.04f,-.70f)
        .q(.08f,-.70f,.10f,-.61f).c(-.15f,-.56f,-.28f,-.42f,-.37f,-.23f)
        .q(-.50f,-.07f,-.57f,-.31f).z().freeze();
    private static final Brush GHOST_BODY=grad(rgb(0xfaf5ff),rgb(0xe7dafb),rgb(0xbfa6ef),rgb(0xa18ada));
    private static final Brush GHOST_LOW_PAINT=Brush.linear(0,.36f,0,.85f,0x009879ce,0x778776cc);
    private static final Brush GHOST_GLOW=Brush.radial(-.22f,-.32f,.74f,0xaaffffff,0x24ffffff,0x00ffffff);

    private final Vector detail=new Vector(160);
    private final Vector movingGhost=new Vector(192);
    private final Vector movingOctopus=new Vector(192);
    private final Vector movingDrop=new Vector(128);
    private final Vector movingCloud=new Vector(160);
    private float mood;
    private final boolean spacious;
    public BuddyArt(){this(false);}
    BuddyArt(boolean spacious){this.spacious=spacious;}

    /** A face is dimensional: coloured loweriris, gloss, little highlights and articulated eyelids. */
    private void eyelid(Surface c,float rx,float ry,boolean happy,float alpha){
        float bend=happy?-ry*.88f:ry*.65f;
        detail.reset().m(-rx*1.03f,-.02f).q(0,bend,rx*1.03f,-.02f);
        c.stroke(detail,INK,.048f,alpha);
    }
    private void eye(Surface c,float x,float y,float rx,float ry,float openness,float lookX,float lookY,int iris){
        c.save();c.translate(x,y);
        // A delighted greeting opens straight out of its inverted smile, rather
        // than snapping through the ordinary sleeping lid on the way to open.
        // A brief ordinary blink retains the creature's mouth expression.
        boolean happy=greeting(openness);
        if(asleep(openness)){eyelid(c,rx,ry,false,1);c.restore();return;}
        float opening=BuddyMath.smooth((opening(openness)-.08f)/.92f);
        if(opening<.016f){eyelid(c,rx,ry,happy,1);c.restore();return;}
        if(mood>.40f)c.rotate((x<0?1f:-1f)*mood*8f);
        float vertical=ry*(.10f+.90f*opening);
        float pupil=BuddyMath.smooth((opening-.07f)/.41f);
        c.ovalSolid(0,.018f,rx*1.10f,vertical*1.10f,WHITE,.35f*pupil);
        c.oval(0,0,rx,vertical,EYE_BODY,Math.min(1,.46f+opening*1.3f));
        if(pupil>.02f){
            c.ovalSolid(0,vertical*.38f,rx*.74f,vertical*.47f,iris,.85f*pupil);
            c.ovalSolid(lookX*rx*.30f,lookY*vertical*.19f,rx*.70f,vertical*.74f,EYE,pupil);
            c.oval(-rx*.28f+lookX*rx*.15f,-vertical*.34f,rx*.35f,vertical*.34f,EYE_SHINE,pupil);
            c.dot(rx*.35f,vertical*.35f,rx*.16f,WHITE,.85f*pupil);
        }
        c.ovalStroke(0,0,rx,vertical,0xff372843,.016f,.65f*opening);
        if(opening<.40f)eyelid(c,rx,ry,happy,1-BuddyMath.smooth(opening/.40f));
        if(mood>.16f){
            // Brows tilt down toward the centre only for a deliberate Delete press.
            float inside=x<0?1f:-1f;
            detail.reset().m(-inside*rx*1.28f,-vertical*1.43f).q(0,-vertical*1.02f,inside*rx*1.07f,-vertical*(.72f-mood*.32f));
            c.stroke(detail,0xff4b2b47,.034f+.027f*mood,.94f*mood);
        }
        c.restore();
    }
    private void cheek(Surface c,float x,float y,float size){
        c.save();c.translate(x,y);c.scale(size,size*.58f);
        // A small warm centre survives when the face is only a few dozen pixels.
        c.ovalSolid(0,0,.76f,.70f,0xffff9bb8,.72f);c.oval(0,0,1,1,BLUSH,1);c.restore();
    }
    private void mouth(Surface c,float x,float y,float open,float smile,int lineColour){
        c.save();c.translate(x,y);
        if(open>.38f){
            float w=.17f+open*.13f,h=.06f+open*.14f;
            detail.reset().m(-w,-.03f).q(0,-.11f,w,-.03f).c(w*.85f,h*1.1f,-w*.82f,h*1.16f,-w,-.03f).z();
            c.fill(detail,MOUTH,1);c.stroke(detail,lineColour,.024f,.75f);c.oval(0,h*.59f,w*.62f,h*.31f,TONGUE,1);
        }else smileCurve(c,smile,lineColour,1f);
        c.restore();
    }
    private void smileCurve(Surface c,float smile,int colour,float alpha){
        float h=.07f+smile*.04f;
        if(mood>.28f)h=h*(1-mood)-.105f*mood;
        detail.reset().m(-.115f,-.02f).q(0,h,.115f,-.02f);c.stroke(detail,colour,.043f,alpha);
    }
    /** The closed-eye greeting opens into the creature's own resting mouth.
     * Its two tiny expression layers overlap only during that continuous eye
     * reveal, not as an abrupt whole-face swap on the first key. */
    private void happyMouth(Surface c,float x,float y,float reveal,float smile,boolean puckered){
        float t=BuddyMath.smooth(reveal);
        c.save();c.translate(x,y);
        float w=.085f*(1-.18f*t),h=.095f*(1-.24f*t);
        detail.reset().m(-w,-.025f).q(0,-.055f,w,-.025f).q(w*.65f,h,0,h).q(-w*.65f,h,-w,-.025f).z();
        c.fill(detail,HAPPY_MOUTH,1-t);
        if(t>.001f){
            if(puckered)softPuckeredMouth(c,0,0,t);
            else smileCurve(c,smile,INK,t);
        }
        c.restore();
    }
    private void sleepingMouth(Surface c,float x,float y,float sleep,float smile){
        c.save();c.translate(x,y);
        if(sleep<1)smileCurve(c,smile,INK,1-sleep);
        if(sleep>0)c.dot(0,0,.036f,INK,.83f*sleep);
        c.restore();
    }
    private void face(Surface c,float y,float separation,float rx,float ry,float open,float rightOpen,float lookX,float lookY,
                      float mouthOpen,float smile,int iris){
        eye(c,-separation,y,rx,ry,open,lookX,lookY,iris);
        eye(c,separation,y,rx,ry,rightOpen,lookX,lookY,iris);
        cheek(c,-separation-rx*.97f,y+ry*.95f,.142f);
        cheek(c,separation+rx*.97f,y+ry*.95f,.142f);
        float sleep=Math.min(sleepBlend(open),sleepBlend(rightOpen));
        if(sleep>0)sleepingMouth(c,0,y+ry*1.35f,sleep,smile);
        else if(greeting(open)&&greeting(rightOpen))happyMouth(c,0,y+ry*1.35f,(opening(open)+opening(rightOpen))*.5f,smile,false);
        else mouth(c,0,y+ry*1.35f,mouthOpen,smile,INK);
    }
    private void softPuckeredMouth(Surface c,float y,float exert){softPuckeredMouth(c,y,exert,1f);}
    private void softPuckeredMouth(Surface c,float y,float exert,float alpha){
        float r=.048f+exert*.065f;
        c.ovalSolid(0,y,r,r*.91f,0xff78344e,alpha);
        c.ovalSolid(0,y+r*.13f,r*.48f,r*.36f,0xffec8d9d,.94f*alpha);
        c.dot(-r*.31f,y-r*.25f,r*.14f,0xfffac7bd,.76f*alpha);
    }
    private void shadow(Surface c,float y,float rx,float ry,float alpha){
        c.save();c.translate(0,y);c.scale(rx,ry);c.oval(0,0,1,1,SOFT_SHADOW,alpha);c.restore();
    }
    /** The water crest bends towards the physical key while the full droplet keeps
     * its round lower volume. It springs back as the little bead retracts. */
    private Vector dropPose(float bend){
        if(Math.abs(bend)<.012f)return DROP;
        return movingDrop.reset().m(-.02f+bend,-.96f+.035f*Math.abs(bend))
            .c(.15f+bend*.66f,-.59f,.79f+bend*.12f,-.19f,.81f,.23f)
            .c(.83f,.66f,.49f,.87f,.04f,.88f).c(-.42f,.90f,-.82f,.64f,-.80f,.24f)
            .c(-.79f,-.16f,-.22f+bend*.63f,-.60f,-.02f+bend,-.96f+.035f*Math.abs(bend)).z();
    }
    private void drop(Surface c,float open,float rightOpen,float lookX,float lookY,float exert){
        float bend=lookX*exert*.34f;
        Vector body=dropPose(bend);
        shadow(c,.88f,.76f,.23f,.9f);c.fill(body,DROP_BODY,1);c.stroke(body,0xff3275ae,.028f,.73f);
        c.fill(body,DROP_LIGHT,1);
        c.save();c.translate(bend*.24f,0);c.fill(DROP_INNER,GLOSS,.55f);c.fill(DROP_HIGHLIGHT,GLOSS,.72f);
        c.save();c.translate(-.47f,-.21f);c.rotate(-24f);c.ovalSolid(0,0,.098f,.169f,WHITE,.89f);c.restore();c.restore();
        c.fill(DROP_BOTTOM,DROP_LOW,1);
        // A little moving lower glint suggests a watery body without drawing another busy effect.
        if(exert>.08f){
            detail.reset().m(-.38f,.60f).q(-.12f,.70f+.035f*exert,.20f,.64f).q(.36f,.59f,.43f,.51f);
            c.stroke(detail,0xffd5f7ff,.028f,.36f*exert);
        }
        c.oval(-.52f,.23f,.033f,.06f,EYE_SHINE,.65f);c.oval(.48f,.49f,.07f,.035f,EYE_SHINE,.52f);
        c.ovalSolid(0,.65f,.43f,.135f,0xffb4edff,.25f);
        face(c,.27f,.245f,.140f,.165f,open,rightOpen,lookX,lookY,exert*.20f,.8f,0xff466ba7);
        c.dot(-.46f,.48f,.025f,0xfff0f8ff,.8f);c.dot(.47f,.43f,.023f,0xfff0f8ff,.8f);
    }
    private void frog(Surface c,float open,float rightOpen,float lookX,float lookY,float exert){
        c.save();c.scale(1.08f,1f);
        shadow(c,.77f,.85f,.24f,1);c.fill(FROG,FROG_BODY,1);c.stroke(FROG,0xff438f53,.031f,.78f);
        c.fill(FROG,FROG_RIM,1);c.fill(FROG_BELLY,FROG_BELLY_PAINT,1);c.fill(FROG_BELLY,BELLY_GLOW,1);c.fill(FROG_HEAD_GLOSS,GLOSS,.42f);c.fill(FROG_LEFT_FOOT,FROG_FOOT,1);c.stroke(FROG_LEFT_FOOT,0xff33954e,.022f,.65f);
        c.save();c.scale(-1,1);c.fill(FROG_LEFT_FOOT,FROG_FOOT,1);c.stroke(FROG_LEFT_FOOT,0xff33954e,.022f,.65f);c.restore();
        for(int i=-1;i<=1;i+=2){
            float x=i*.42f;
            float eyeOpen=i<0?open:rightOpen,sclera=opening(eyeOpen);
            // The sleeping frog's eyelids are green, not bright white eye sockets.
            // Reveal the pale sclera only as the real eye opens.
            c.oval(x,-.39f,.217f,.244f,FROG_LID,1);
            if(sclera>.2f)c.oval(x,-.39f,.217f,.244f,FROG_EYE,Math.min(1,(sclera-.2f)/.46f));
            c.ovalStroke(x,-.39f,.217f,.244f,0xff5dad67,.023f,.8f);
            eye(c,x,-.385f,.153f,.181f,eyeOpen,lookX,lookY,0xff50a95b);
            c.save();c.translate(x+i*.18f,.095f);c.scale(.145f,.078f);c.ovalSolid(0,0,.70f,.63f,0xffffb3ae,.66f);c.oval(0,0,1,1,FROG_CHEEK_PAINT,.85f);c.restore();
            for(int j=0;j<2;j++)c.dot(x+i*(.09f+j*.08f),-.02f+j*.045f,.030f,0xff2f9e53,.42f);
            c.oval(x+i*.14f,-.59f,.037f,.022f,EYE_SHINE,.74f);
        }
        // The animated tongue leaves a clearly rounded little mouth. Fade
        // the broad frog grin into it continuously, rather than snapping to
        // a generic smile line as the tongue retracts.
        float gape=BuddyMath.smooth((exert-.36f)/.48f);
        if(gape<1){detail.reset().m(-.29f,.075f).q(-.04f,.31f,.28f,.075f);c.stroke(detail,0xff28643d,.048f,1-gape);}
        if(gape>0){
            float w=.10f+.12f*gape,h=.035f+.10f*gape;
            c.ovalSolid(0,.135f,w,h,0xff4a263b,.97f*gape);
            c.ovalStroke(0,.135f,w,h,0xff6e3d48,.023f,.75f*gape);
            c.ovalSolid(0,.177f,w*.62f,h*.31f,0xffde7194,.83f*gape);
        }
        c.restore();
    }
    private Vector coralPose(float lookX,float exert){
        if(exert<.018f)return OCTOPUS;
        float left=exert*(.025f+.095f*Math.max(0,-lookX));
        float right=exert*(.025f+.095f*Math.max(0,lookX));
        // The soft foot on the active side stretches just enough to connect
        // to an arm, while the dome keeps the character's recognizable shape.
        return movingOctopus.reset().m(-.76f,.34f).c(-.83f,.17f,-.83f,-.09f,-.77f,-.34f)
            .c(-.68f,-.70f,-.37f,-.89f,.01f,-.88f).c(.44f,-.87f,.73f,-.61f,.79f,-.25f)
            .c(.85f,.03f,.77f,.25f,.76f,.38f).c(.90f+right,.44f,.98f+right,.54f+right*.34f,.89f+right*.75f,.65f+right*.34f)
            .c(.81f,.74f+right*.45f,.67f,.66f,.54f,.62f).c(.51f,.79f,.34f,.78f,.23f,.69f)
            .c(.18f,.83f,-.03f,.83f,-.12f,.70f).c(-.25f,.80f,-.43f,.77f,-.49f,.66f)
            .c(-.58f,.75f,-.76f,.74f+left*.30f,-.83f-left*.60f,.66f+left*.34f)
            .c(-.95f-left,.59f+left*.32f,-.93f-left,.46f,-.76f,.34f).z();
    }
    private void coral(Surface c,float open,float rightOpen,float lookX,float lookY,float exert){
        Vector body=coralPose(lookX,exert);
        shadow(c,.79f,.9f,.22f,1);c.fill(body,OCTOPUS_BODY,1);c.stroke(body,0xffd26c63,.026f,.81f);
        c.fill(body,OCTOPUS_GLOWS,.82f);c.fill(body,OCTOPUS_RIM,1);c.fill(OCTOPUS_LOW,OCTOPUS_LOW_PAINT,1);
        if(mood>.16f)c.fill(body,OCTOPUS_STRAIN,mood);
        c.fill(OCTOPUS_GLOSS,GLOSS,.31f);
        c.oval(-.39f,-.57f,.093f,.072f,EYE_SHINE,.89f);c.oval(-.22f,-.68f,.040f,.031f,EYE_SHINE,.80f);c.oval(.06f,-.68f,.09f,.033f,EYE_SHINE,.32f);
        eye(c,-.255f,.015f,.145f,.171f,open,lookX,lookY,0xffa44267);
        eye(c,.255f,.015f,.145f,.171f,rightOpen,lookX,lookY,0xffa44267);
        cheek(c,-.445f,.195f,.12f);cheek(c,.445f,.195f,.12f);
        if(mood>.37f)mouth(c,0,.24f,0,.55f,0xff78344e);
        else if(greeting(open)&&greeting(rightOpen))happyMouth(c,0,.25f,(opening(open)+opening(rightOpen))*.5f,.6f,true);
        else softPuckeredMouth(c,.26f,asleep(open)?0f:exert); 
        c.dot(.45f,-.47f,.056f,0xffc45165,.25f);c.dot(.54f,-.37f,.037f,0xffc45165,.27f);
        for(int i=-1;i<=1;i+=2){
            c.dot(i*.58f,.24f,.041f,0xffffd6c5,.65f);c.dot(i*.66f,.16f,.028f,0xffffeed6,.70f);
        }
        for(int i=-2;i<=2;i++){c.ovalSolid(i*.25f,.64f,.068f,.026f,0xffffb3bc,.66f);}
    }
    private Vector cloudPose(float charge,float lean){
        if(charge<.02f)return CLOUD;
        // The soft lobes gather, briefly puff with the charge, and release.
        // Their shared flat belly remains stable above the actual strip.
        float lift=charge*.08f,side=lean*charge*.07f;
        return movingCloud.reset().m(-.88f,.30f).c(-.93f,.04f,-.79f,-.12f,-.59f,-.18f)
            .c(-.58f,-.50f-lift,-.36f+side,-.70f-lift,-.08f+side,-.69f-lift)
            .c(.10f+side,-.70f-lift,.25f+side,-.62f-lift,.33f+side,-.47f)
            .c(.50f,-.51f-lift*.44f,.69f,-.38f-lift*.44f,.72f,-.17f)
            .c(.89f,-.12f,.99f,.05f,.95f,.25f).c(.96f,.53f,.78f,.65f,.54f,.66f)
            .l(-.54f,.66f).c(-.79f,.65f,-.92f,.51f,-.88f,.30f).z();
    }
    private void cloud(Surface c,float open,float rightOpen,float lookX,float lookY,float exert){
        Vector body=cloudPose(exert,lookX);
        shadow(c,.71f,.9f,.23f,.83f);c.fill(body,CLOUD_BODY,1);c.stroke(body,0xff97a4c6,.026f,.82f);
        c.fill(body,CLOUD_LIGHT,.82f);c.fill(body,CLOUD_LOBE,.63f);c.fill(CLOUD_LOW,CLOUD_LOW_PAINT,1);
        if(exert>.06f)c.fill(body,CLOUD_CHARGE,exert*.70f);
        c.fill(CLOUD_GLOSS,GLOSS,1);
        c.oval(.54f,-.27f,.086f,.032f,EYE_SHINE,.68f);c.oval(-.60f,.02f,.06f,.026f,EYE_SHINE,.75f);
        face(c,.22f,.247f,.140f,.155f,open,rightOpen,lookX,lookY,exert*.16f,.56f,0xff7c84c2);
    }
    private void wing(Surface c,int side,float flap){
        c.save();c.scale(side,1);c.translate(-.46f,-.56f);// The larger gallery lets both little wings spread their full
        // translucent shape; the compact rail folds them slightly inward.
        c.rotate((spacious?11f:20f)+flap*(spacious?22f:25f));c.scale(spacious?.71f:.69f,(spacious?.70f:.72f)+.14f*flap);
        c.fill(WING,WING_PAINT,1);c.stroke(WING,0xff99c7df,.030f,.88f);c.stroke(WING_VEIN,0xffb7e5f7,.022f,.9f);
        c.oval(-.70f,-.32f,.08f,.035f,EYE_SHINE,.83f);c.restore();
    }
    private void bee(Surface c,float open,float rightOpen,float lookX,float lookY,float exert,float flap){
        shadow(c,.91f,.77f,.20f,.78f);wing(c,1,flap);wing(c,-1,-flap);
        for(int i=-1;i<=1;i+=2){
            float flex=lookX*.065f*exert+flap*.055f*i;
            float topX=i*.46f+flex,topY=-1.05f+.058f*exert*i*lookX;
            detail.reset().m(i*.23f,-.63f).q(i*.24f+flex*.45f,-.90f,topX,topY);
            // Keep the black antennae recognizable even on a bare dark
            // material, with a delicate translucent rim, not a white plate.
            c.stroke(detail,0xffd7c6de,.092f,.64f);c.stroke(detail,0xff352e3d,.058f,1);
            c.dot(topX,topY,.094f,0xffd7c6de,.58f);c.dot(topX,topY,.075f,0xff372b3b,1);c.dot(topX-.021f,topY-.029f,.019f,WHITE,.74f);
        }
        // The reference's golden body is a plump little oval (about 36×28px
        // at matched 390px scale), with the slim wings/antennae kept separate.
        c.save();c.scale(1.16f,1.19f);
        c.fill(BEE,BEE_BODY,1);c.stroke(BEE,0xffcd9c46,.029f,.80f);c.fill(BEE,BEE_GLOW,1);c.fill(BEE_STRIPE,BEE_STRIPE_PAINT,1);c.fill(BEE_GLOSS,GLOSS,.8f);
        c.oval(-.35f,-.48f,.065f,.035f,EYE_SHINE,.85f);
        eye(c,-.226f,-.073f,.130f,.166f,open,lookX,lookY,0xffaa7436);eye(c,.226f,-.073f,.130f,.166f,rightOpen,lookX,lookY,0xffaa7436);
        cheek(c,-.45f,.12f,.14f);cheek(c,.45f,.12f,.14f);
        float sleep=Math.min(sleepBlend(open),sleepBlend(rightOpen));
        if(sleep>0)sleepingMouth(c,0,.155f,sleep,.78f);
        else if(greeting(open)&&greeting(rightOpen))happyMouth(c,0,.155f,(opening(open)+opening(rightOpen))*.5f,.78f,false);
        else mouth(c,0,.155f,exert*.19f,.78f,INK);
        c.oval(0,.60f,.22f,.046f,EYE_SHINE,.10f);c.restore();
    }
    /** The ghost's little hands lift toward its target and its hem rolls like a soft fabric.
     * At rest the vector is the same cached silhouette, not a constant wavy repaint. */
    private Vector ghostPose(float lookX,float exert,float flap){
        if(exert<.015f&&Math.abs(flap)<.015f)return GHOST;
        float left=exert*(.07f+.13f*Math.max(0,-lookX)),right=exert*(.07f+.13f*Math.max(0,lookX));
        float a=flap*.070f,b=-flap*.052f,d=flap*.054f;
        return movingGhost.reset().m(-.70f,.20f-left).c(-.77f,.04f,-.79f,-.14f,-.74f,-.35f)
            .c(-.66f,-.68f,-.36f,-.86f,.01f,-.86f).c(.39f,-.86f,.71f,-.63f,.76f,-.28f)
            .c(.79f,-.08f,.75f,.07f,.75f,.17f-right).c(.87f,.17f-right,.96f,.27f-right,.86f,.35f-right)
            .q(.76f,.42f-right,.66f,.36f-right).l(.65f,.61f+a).q(.65f,.81f+a,.46f,.78f+a)
            .q(.33f,.76f+a,.26f,.66f).q(.03f,.51f+b,-.15f,.72f+b).q(-.35f,.86f+b,-.49f,.69f)
            .q(-.67f,.83f+d,-.70f,.58f+d).l(-.70f,.37f-left).q(-.88f,.43f-left,-.91f,.31f-left)
            .q(-.91f,.21f-left,-.70f,.20f-left).z();
    }
    private void ghost(Surface c,float open,float rightOpen,float lookX,float lookY,float exert,float flap){
        Vector shape=ghostPose(lookX,exert,flap);
        shadow(c,1.00f,.65f,.18f,.70f);
        // A taller soft sheet silhouette, with the face and waving hem parented
        // to the same body transform as the original ghost-like character.
        c.save();c.scale(1f,GHOST_STRETCH);
        c.fill(shape,GHOST_BODY,1);c.stroke(shape,0xffa58bc7,.024f,.79f);
        c.fill(shape,GHOST_GLOW,.83f);c.fill(shape,GHOST_LOW_PAINT,1);c.fill(GHOST_GLOSS,GLOSS,.9f);
        face(c,-.05f,.247f,.145f,.168f,open,rightOpen,lookX,lookY,exert*.19f,.72f,0xff8068b5);
        c.oval(-.53f,.49f,.075f,.030f,EYE_SHINE,.36f);c.oval(.48f,.51f,.069f,.027f,EYE_SHINE,.31f);
        if(exert>.30f){
            float side=lookX<0?-1:1,handY=.27f-exert*(.07f+.13f*Math.abs(lookX));
            c.dot(side*.76f,handY,.065f,0xffe6d6ff,exert*.72f);
        }
        c.restore();
    }

    /** Fit the real silhouette in a reserved strip cell rather than drawing six equal circles.
     * A low cloud/octopus can be wider than a tall droplet/bee without clipping the strip. */
    public static float restRadius(Kind kind,float width,float height){
        float wide,tall;
        switch(kind){
            case RIPPLE:wide=1.78f;tall=2.03f;break;
            case HOPS:wide=2.08f;tall=1.77f;break;
            case CORAL:wide=1.96f;tall=1.78f;break;
            case NIMBUS:wide=2.02f;tall=1.53f;break;
            case POLLEN:wide=2.15f;tall=2.28f;break;
            case GLIMMER:wide=1.91f;tall=2.04f;break;
            default:wide=tall=2;
        }
        // Leave small breathing room for eye/pose movement and the cast shadow.
        // At a matched 390dp crop the source octopus is about 46px wide and
        // bee roughly 44px including wings. Keep them substantial, while the
        // small real strip cell still protects its adjacent microphone/words.
        float room=kind==Kind.CORAL?.99f:kind==Kind.POLLEN?.96f:.90f;
        return Math.max(0,Math.min(width*room/wide,height*room/tall));
    }
    public static float restCenterY(Kind kind,float top,float height,float radius){
        float shift=kind==Kind.POLLEN?.08f:kind==Kind.NIMBUS?.025f:kind==Kind.RIPPLE?-.005f:-.018f;
        return top+height*.5f+radius*shift;
    }
    /** A real face/pose, with smooth squash, tilt and gaze in the direction of the next touch. */
    public void portraitEyes(Surface c,Kind kind,float x,float y,float radius,float openness,float rightOpen,float lookX,float lookY,
                             float exert,float tilt,float squash,float flap){
        portraitMood(c,kind,x,y,radius,openness,rightOpen,lookX,lookY,exert,tilt,squash,flap,0);
    }
    public void portraitMood(Surface c,Kind kind,float x,float y,float radius,float openness,float rightOpen,float lookX,float lookY,
                             float exert,float tilt,float squash,float flap,float mood){
        this.mood=mood;
        c.save();c.translate(x,y);c.rotate(tilt);c.scale(radius*(1f+squash*.10f),radius*(1f-squash*.12f));
        switch(kind){
            case RIPPLE:drop(c,openness,rightOpen,lookX,lookY,exert);break;
            case HOPS:frog(c,openness,rightOpen,lookX,lookY,exert);break;
            case CORAL:coral(c,openness,rightOpen,lookX,lookY,exert);break;
            case NIMBUS:cloud(c,openness,rightOpen,lookX,lookY,exert);break;
            case POLLEN:bee(c,openness,rightOpen,lookX,lookY,exert,flap);break;
            case GLIMMER:ghost(c,openness,rightOpen,lookX,lookY,exert,flap);break;
        }
        c.restore();this.mood=0;
    }
    public void portrait(Surface c,Kind kind,float x,float y,float radius,float openness,float lookX,float lookY,float exert,float tilt,float squash,float flap){
        portraitEyes(c,kind,x,y,radius,openness,openness,lookX,lookY,exert,tilt,squash,flap);
    }
    public void portrait(Surface c,Kind kind,float x,float y,float r,boolean awake){portrait(c,kind,x,y,r,awake?1:SLEEPING_EYES,0,0,0,0,0,0);}
}
