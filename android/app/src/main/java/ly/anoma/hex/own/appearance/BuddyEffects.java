package ly.anoma.hex.own;

import static ly.anoma.hex.own.BuddyMath.*;
import ly.anoma.hex.own.BuddyMotion.Beat;

/** Six original reactions and their little key marks. The artist sees only ephemeral geometry
 * and time, and reuses a bounded set of paths/brushes/samples each frame. */
final class BuddyEffects {
    private static final int WHITE=0xffffffff;
    private static final int CORAL=0xffea4f70, CORAL_SHADE=0xffc83658, CORAL_LIGHT=0xffffd6d3;
    private static final int INK=0xffa87add, INK_DARK=0xff7850b5, INK_LIGHT=0xffe7d4ff;
    private static final int WATER=0xff4aafea, WATER_DARK=0xff327fbf, WATER_LIGHT=0xffcbedff;
    private static final int GREEN=0xff53c976, GREEN_DARK=0xff329657, GREEN_LIGHT=0xffd0f7a4;
    private static final int THUNDER=0xffffcc53, THUNDER_DARK=0xffdca43e, THUNDER_LIGHT=0xfffff2b5;
    private static final int HONEY=0xffffbd48, HONEY_DARK=0xffbd7624, HONEY_LIGHT=0xffffe8a1;
    private static final int SPELL=0xffa58ae8, SPELL_DARK=0xff7c64b9, SPELL_LIGHT=0xffe8ddff;
    private static final BuddyArt.Brush PINK=BuddyArt.Brush.solid(0xffed6796);
    private static final BuddyArt.Brush TONGUE_BEAD=BuddyArt.Brush.radial(-.29f,-.27f,1.30f,0xffffbdd2,0xfff477a2,0xffcf3c76);
    private static final BuddyArt.Brush INK_FILL=BuddyArt.Brush.radial(-.28f,-.35f,1.3f,INK_LIGHT,INK,INK_DARK);
    private static final BuddyArt.Brush WATER_FILL=BuddyArt.Brush.radial(-.31f,-.28f,1.4f,0xffa6e5ff,WATER,WATER_DARK);
    private static final BuddyArt.Brush WATER_TAIL=BuddyArt.Brush.solid(WATER);
    private static final BuddyArt.Brush WATER_BEAD=BuddyArt.Brush.radial(-.30f,-.28f,1.30f,0xffecfaff,0xff79d3fa,0xff2a99e0,0xff287ebd);
    private static final BuddyArt.Brush GREEN_FILL=BuddyArt.Brush.radial(-.21f,-.31f,1.3f,GREEN_LIGHT,GREEN,GREEN_DARK);
    private static final BuddyArt.Brush SPELL_FILL=BuddyArt.Brush.radial(-.23f,-.28f,1.3f,SPELL_LIGHT,SPELL,SPELL_DARK);
    private static final BuddyArt.Brush SPELL_TAIL=BuddyArt.Brush.solid(SPELL);
    private static final BuddyArt.Brush SPELL_CORE=BuddyArt.Brush.solid(SPELL_LIGHT);
    private static final BuddyArt.Brush HONEY_FILL=BuddyArt.Brush.radial(-.28f,-.35f,1.42f,0xffffefb0,HONEY,0xffe6a439);

    /** A trajectory through a small real strip slot. Its first part exits downward before
     * bending toward another key; in a gallery the same motion is simply the full curve. */
    private static final class Route {
        float sx,sy,ex,ey,c1x,c1y,c2x,c2y,exitX,exitY,prefix,px1,py1,px2,py2;
        void set(float x,float y,float endX,float endY,float ax,float ay,float bx,float by,
                 float keyTop,float perchLeft,float perchRight,float margin,float radius){
            sx=x;sy=y;ex=endX;ey=endY;c1x=ax;c1y=ay;c2x=bx;c2y=by;prefix=0;
            if(keyTop<=0||y>=keyTop||endY<=keyTop)return;
            float side=endX>=x?1:-1;float min=perchLeft+margin,max=perchRight-margin;
            if(min>max){min=max=(perchLeft+perchRight)*.5f;}
            exitX=clamp(x+side*radius*.055f,min,max);
            exitY=Math.min(endY,keyTop+margin);
            float departure=length(exitX-x,exitY-y),remaining=length(endX-exitX,endY-exitY);
            prefix=clamp(departure/Math.max(1,departure+remaining),.08f,.48f);
            float dx=side*Math.min(radius*.86f,Math.abs(endX-exitX)*.27f);
            float dy=Math.min(radius*.48f,Math.max(0,endY-exitY)*.45f);
            px1=x;py1=mix(y,exitY,.36f);
            // Equal tangent direction on both sides of the actual strip boundary, no visible elbow.
            px2=exitX-dx*.29f;py2=exitY-dy*.29f;
            c1x=exitX+dx;c1y=exitY+dy;
            c2x=bx;c2y=Math.max(exitY,by);
        }
        float x(float t){
            if(prefix==0)return cubic(sx,c1x,c2x,ex,t);
            if(t<prefix)return cubic(sx,px1,px2,exitX,t/prefix);
            return cubic(exitX,c1x,c2x,ex,(t-prefix)/(1-prefix));
        }
        float y(float t){
            if(prefix==0)return cubic(sy,c1y,c2y,ey,t);
            if(t<prefix)return cubic(sy,py1,py2,exitY,t/prefix);
            return cubic(exitY,c1y,c2y,ey,(t-prefix)/(1-prefix));
        }
        float beyond(float t){return prefix==0?t:clamp((t-prefix)/(1-prefix),0,1);}
        void clear(){sx=sy=ex=ey=c1x=c1y=c2x=c2y=exitX=exitY=prefix=px1=py1=px2=py2=0f;}
    }
    private final BuddyArt.Vector ribbon=new BuddyArt.Vector(768), contour=new BuddyArt.Vector(256), stamp=new BuddyArt.Vector(160);
    private final float[] px=new float[42],py=new float[42],nx=new float[42],ny=new float[42],arc=new float[42];
    private final Route route=new Route();

    void clear(){
        java.util.Arrays.fill(px,0f);java.util.Arrays.fill(py,0f);
        java.util.Arrays.fill(nx,0f);java.util.Arrays.fill(ny,0f);java.util.Arrays.fill(arc,0f);
        java.util.Arrays.fill(ribbon.data,0f);java.util.Arrays.fill(contour.data,0f);java.util.Arrays.fill(stamp.data,0f);
        ribbon.reset();contour.reset();stamp.reset();
        route.clear();
    }
    private static BuddyArt.Vector starShape(){
        float[] x=new float[10],y=new float[10];for(int i=0;i<10;i++){
            float a=-PI/2+i*PI/5,q=i%2==0?1f:.46f;x[i]=cos(a)*q;y[i]=sin(a)*q;
        }
        // Rounded star tips read as tiny toy-like lights, not sharp asterisks.
        BuddyArt.Vector p=new BuddyArt.Vector(128);
        p.m(mix(x[9],x[0],.83f),mix(y[9],y[0],.83f));
        for(int i=0;i<10;i++){
            int next=(i+1)%10,prev=(i+9)%10;float round=i%2==0?.16f:.11f;
            if(i>0)p.l(mix(x[prev],x[i],1-round),mix(y[prev],y[i],1-round));
            p.q(x[i],y[i],mix(x[i],x[next],round),mix(y[i],y[next],round));
        }
        return p.z().freeze();
    }
    private static BuddyArt.Vector inkShape(){
        BuddyArt.Vector p=new BuddyArt.Vector(160);
        for(int i=0;i<5;i++){
            float a=-PI/2+i*2*PI/5,b=a+PI/5,z=a+2*PI/5;
            if(i==0)p.m(cos(a)*.42f,sin(a)*.42f);
            p.q(cos(a+.23f)*1.12f,sin(a+.23f)*1.12f,cos(b)*.66f,sin(b)*.66f);
            p.q(cos(z-.23f)*1.04f,sin(z-.23f)*1.04f,cos(z)*.42f,sin(z)*.42f);
        }
        return p.z().freeze();
    }
    private static final BuddyArt.Vector STAR_SHAPE=starShape(),INK_SHAPE=inkShape();
    private static final BuddyArt.Vector WATER_SHAPE=new BuddyArt.Vector(64).m(0,-1).q(.90f,-.04f,.72f,.43f)
        .c(.46f,.96f,-.43f,.96f,-.72f,.43f).q(-.94f,-.03f,0,-1).z().freeze();
    private static final BuddyArt.Vector LILY_PAD=new BuddyArt.Vector(96).m(.10f,-.04f).l(.89f,-.35f)
        .c(.65f,-.77f,.18f,-.90f,-.34f,-.72f).c(-.82f,-.58f,-1.02f,-.22f,-.91f,.19f)
        .c(-.83f,.54f,-.47f,.77f,.02f,.76f).c(.47f,.76f,.81f,.56f,.92f,.23f)
        .q(.94f,.13f,.87f,.11f).l(.10f,-.04f).z().freeze();
    private static final float[] POLLEN_X={cos(-PI*.7f)*.56f,cos(-PI*.05f)*.56f,cos(PI*.60f)*.56f};
    private static final float[] POLLEN_Y={sin(-PI*.7f)*.56f,sin(-PI*.05f)*.56f,sin(PI*.60f)*.56f};
    private void star(BuddyArt.Surface c,float x,float y,float r,float angle,BuddyArt.Brush fill,int edge,float opacity){
        c.save();c.translate(x,y);c.rotate(angle);c.scale(r,r);
        c.fill(STAR_SHAPE,fill,opacity);c.stroke(STAR_SHAPE,edge,.145f,opacity*.88f);c.dot(-.14f,-.23f,.14f,WHITE,opacity*.88f);c.restore();
    }
    private void inkBloom(BuddyArt.Surface c,float x,float y,float r,int seed,float opacity){
        // Rounded petal-shaped ink splashes accumulate on the lower half of pressed caps.
        c.save();c.translate(x,y);c.rotate(random(seed)*50);c.scale(r,r);
        c.fill(INK_SHAPE,INK_FILL,opacity);c.stroke(INK_SHAPE,INK_DARK,.132f,opacity*.84f);c.dot(0,0,.26f,INK_DARK,opacity*.85f);
        c.dot(-.22f,-.26f,.12f,INK_LIGHT,opacity*.95f);c.dot(.81f,-.56f,.18f,INK,opacity*.72f);c.dot(-.94f,.35f,.12f,INK_LIGHT,opacity*.86f);c.restore();
    }
    private void waterDrop(BuddyArt.Surface c,float x,float y,float r,float angle,float opacity){
        c.save();c.translate(x,y);c.rotate(angle);c.scale(r,r);
        c.fill(WATER_SHAPE,WATER_FILL,opacity);c.stroke(WATER_SHAPE,WATER_DARK,.13f,opacity*.89f);c.ovalSolid(-.23f,-.05f,.14f,.26f,WHITE,opacity*.84f);c.restore();
    }
    private void pollenMark(BuddyArt.Surface c,float x,float y,float r,int seed,float alpha){
        c.save();c.translate(x,y);c.rotate((random(seed)-.5f)*40);c.scale(r,r);
        for(int i=0;i<3;i++){float cx=POLLEN_X[i],cy=POLLEN_Y[i];
            c.oval(cx,cy,.48f,.43f,HONEY_FILL,alpha*.98f);
            // A warm darker rim keeps the little honey stamp visible even on a
            // gold keyboard theme, without putting a neutral plate over the key.
            c.ovalStroke(cx,cy,.48f,.43f,HONEY_DARK,.15f,alpha*.94f);
            c.dot(cx-.11f,cy-.16f,.12f,HONEY_LIGHT,alpha);}
        c.dot(0,0,.29f,0xffb76b22,alpha*.96f);c.dot(-.1f,-.13f,.11f,WHITE,alpha*.86f);c.restore();
    }
    private void greenMark(BuddyArt.Surface c,float x,float y,float r,int seed,float alpha){
        c.save();c.translate(x,y);c.rotate(random(seed)*55-26);c.scale(r,r);
        // A little notched pond pad and pink flower bud, rather than a generic
        // green leaf. Its silhouette remains recognizable at keyboard scale.
        c.fill(LILY_PAD,GREEN_FILL,alpha);c.stroke(LILY_PAD,GREEN_DARK,.14f,alpha*.87f);
        c.line(-.61f,.25f,-.06f,-.02f,GREEN_LIGHT,.12f,alpha*.74f);
        c.ovalSolid(-.25f,-.06f,.23f,.32f,0xffe77e9f,alpha*.93f);
        c.ovalSolid(-.30f,-.15f,.12f,.15f,0xffffc4d2,alpha*.94f);
        c.dot(.18f,.39f,.10f,GREEN_LIGHT,alpha*.78f);c.restore();
    }
    void marks(BuddyArt.Surface c,BuddyArt.Kind kind,Beat b,long now,float radius){
        long age=now-b.impact;if(age<0||age>=BuddyMotion.MARK_LIFE)return;
        float a=fading(age,BuddyMotion.MARK_HOLD,BuddyMotion.MARK_LIFE);if(a<.018f||b.markRadius<=.01f)return;float grow=.68f+.32f*out(age/105f);float r=b.markRadius*grow;
        float dx=(random(b.seed*3)-.5f)*b.markRadius*.38f;
        float dy=(random(b.seed*7)-.5f)*b.markRadius*.42f;
        float x=b.markX+dx,y=b.markY+dy;
        switch(kind){
            case CORAL:inkBloom(c,x,y,r,b.seed,a);break;
            case RIPPLE:
                c.ovalStroke(x,y,r*1.04f,r*.62f,0xff286da8,r*.16f,a*.94f);c.ovalStroke(x,y,r*.58f,r*.32f,WATER_LIGHT,r*.17f,a*.96f);
                c.dot(x+r*.51f,y-r*.61f,r*.19f,WATER,a*.88f);break;
            case HOPS:greenMark(c,x,y,r,b.seed,a);break;
            case NIMBUS:
                // After a flash the cloud leaves a tiny cluster of blue rain spots.
                // Keeping these separate from Wisp's purple stars makes each companion recognisable.
                waterDrop(c,x-r*.53f,y+r*.04f,r*.43f,13f,a);
                waterDrop(c,x+r*.23f,y-r*.25f,r*.55f,8f,a);
                waterDrop(c,x+r*.10f,y+r*.60f,r*.32f,17f,a*.94f);
                break;
            case POLLEN:pollenMark(c,x,y,r,b.seed,a);break;
            case GLIMMER:
                star(c,x,y,r*1.14f,random(b.seed)*47-23,SPELL_FILL,SPELL_DARK,a);break;
        }
    }
    void impact(BuddyArt.Surface c,BuddyArt.Kind kind,Beat b,long now,float radius){
        long age=now-b.impact;if(age<0||age>=260)return;
        // The small impact burst rises and settles into its lasting mark, never a screen flash.
        float u=age/260f;float fade=1-u;
        float r=b.markRadius*(.68f+.32f*out(age/105f));
        float x=b.markX+(random(b.seed*3)-.5f)*b.markRadius*.38f;
        float y=b.markY+(random(b.seed*7)-.5f)*b.markRadius*.42f;
        int color=kind==BuddyArt.Kind.CORAL?INK:kind==BuddyArt.Kind.RIPPLE?WATER:kind==BuddyArt.Kind.HOPS?GREEN:
            kind==BuddyArt.Kind.NIMBUS?THUNDER:kind==BuddyArt.Kind.POLLEN?HONEY:SPELL;
        for(int j=0;j<4;j++){
            float angle=-PI*.92f+j*PI*.61f+random(b.seed+j)*.5f,distance=radius*(.15f+.58f*out(u));
            c.dot(x+cos(angle)*distance,y+sin(angle)*distance-radius*.29f*u,r*(.22f-.10f*u),color,fade*.9f);
        }
        if(kind==BuddyArt.Kind.NIMBUS)c.dot(x+r*.83f,y-r*.54f,r*.16f,THUNDER,fade);
    }
    private float widthAt(float thick,float q){
        // Plump root, a slowly thinning mid-limb, rounded tapered tip.
        return thick*(.34f+.66f*cos(q*PI*.50f));
    }
    private void normals(int count){
        arc[0]=0;
        for(int i=0;i<count;i++){
            int p=Math.max(0,i-1),n=Math.min(count-1,i+1);
            float dx=px[n]-px[p],dy=py[n]-py[p],l=length(dx,dy);
            if(l<.0001f){nx[i]=0;ny[i]=1;}else{nx[i]=-dy/l;ny[i]=dx/l;}
            if(i>0)arc[i]=arc[i-1]+length(px[i]-px[i-1],py[i]-py[i-1]);
        }
    }
    private void edge(BuddyArt.Vector p,int count,float thick,int side,boolean reverse){
        int start=reverse?count-1:0,finish=reverse?0:count-1,step=reverse?-1:1;
        float q=start/(float)(count-1),w=widthAt(thick,q)*side;
        float x=px[start]+nx[start]*w,y=py[start]+ny[start]*w;
        if(!reverse)p.m(x,y);else p.l(x,y);
        for(int i=start+step;i!=finish;i+=step){
            float q0=i/(float)(count-1),w0=widthAt(thick,q0)*side;
            float ax=px[i]+nx[i]*w0,ay=py[i]+ny[i]*w0;
            int n=i+step;float q1=n/(float)(count-1),w1=widthAt(thick,q1)*side;
            p.q(ax,ay,(ax+px[n]+nx[n]*w1)*.5f,(ay+py[n]+ny[n]*w1)*.5f);
        }
        float finalW=widthAt(thick,finish/(float)(count-1))*side;p.l(px[finish]+nx[finish]*finalW,py[finish]+ny[finish]*finalW);
    }
    private void shapeRibbon(BuddyArt.Surface c,int count,float thick,BuddyArt.Brush fill,int edge,float alpha){
        ribbon.reset();edge(ribbon,count,thick,1,false);edge(ribbon,count,thick,-1,true);ribbon.z();
        c.stroke(ribbon,edge,Math.max(.44f,thick*.19f),alpha*.9f);
        c.fill(ribbon,fill,alpha);
    }
    private void ribbonLine(BuddyArt.Vector p,int count,float thick,float side){
        float w=widthAt(thick,0)*side;
        p.reset().m(px[0]+nx[0]*w,py[0]+ny[0]*w);
        for(int i=1;i<count-1;i++){
            float a=widthAt(thick,i/(float)(count-1))*side,b=widthAt(thick,(i+1)/(float)(count-1))*side;
            float x=px[i]+nx[i]*a,y=py[i]+ny[i]*a;
            p.q(x,y,(x+px[i+1]+nx[i+1]*b)/2,(y+py[i+1]+ny[i+1]*b)/2);
        }
        w=widthAt(thick,1)*side;p.l(px[count-1]+nx[count-1]*w,py[count-1]+ny[count-1]*w);
    }
    private static final BuddyArt.Brush CORAL_FILL=BuddyArt.Brush.solid(CORAL);
    /** A swept tapered tentacle, with little suction rings along the actual curve. Unlike a line to the key,
     * the ribbon bends, stretches and coils back even during overlapping rapid taps. */
    void tentacle(BuddyArt.Surface c,Beat b,float hx,float hy,float radius,long age,float keyTop,float perchLeft,float perchRight,float left,float right,float holdingWave){
        // The reference reaches in about 2–3 30fps frames, stays for a short beat,
        // then retracts in a visibly curled 4-frame gesture. Keep this snappy cadence.
        if(age<0||age>=285)return;
        float reach=age<78?out(age/78f):age<151?1f:1f-smooth((age-151)/134f);
        if(reach<.018f)return;
        float side=b.x<hx?-1:1;
        float sx=hx+side*(.35f+(b.seed%3)*.075f)*radius,sy=hy+radius*(.46f+(b.seed%2)*.07f);
        float dx=b.x-sx,dy=b.y-sy,dist=length(dx,dy);
        float turn=(b.seed%3-1)*.28f, curl=age>151?(1-reach)*radius*(2.18f+random(b.seed)):0;
        float naturalSide=Math.abs(dx)<radius*.85f?(b.seed%2==0?1f:-1f):Math.signum(dx);
        float c1x=sx+dx*.13f+naturalSide*radius*.31f*reach,c1y=sy+radius*.93f*reach;
        float c2x=sx+dx*.83f+dy*.14f*turn+naturalSide*radius*.28f,c2y=sy+dy*.41f-dx*.045f*turn;
        route.set(sx,sy,b.x,b.y,c1x,c1y,c2x,c2y,keyTop,perchLeft,perchRight,radius*.32f,radius);
        if(keyTop>0){
            float room=Math.min(Math.min(sx-left,right-sx),Math.min(b.x-left,right-b.x));
            curl=Math.min(curl,Math.max(radius*.18f,room-radius*.46f));
        }
        float coil=route.prefix==0?curl:curl*clamp((reach-route.prefix)*3.7f,0,1);
        int count=(int)clamp(14+dist*reach/(radius*1.04f),age>151?22:14,33);for(int i=0;i<count;i++){
            float p=i/(float)(count-1),u=p*reach;
            float bend=route.prefix==0?p:clamp((u-route.prefix)/Math.max(.001f,reach-route.prefix),0,1);
            // The root exits its actual strip cell before coiling. The last curl gathers
            // around the perch instead of a long translucent arm sweeping across controls.
            float innerSide=hx>(left+right)*.5f?-1:1;
            float sway=holdingWave==0?0:innerSide*radius*(.37f+.15f*Math.abs(holdingWave))*sin(route.beyond(u)*PI);
            px[i]=route.x(u)+naturalSide*coil*sin(bend*PI*1.72f)*bend+sway;
            py[i]=route.y(u)+coil*(1-cos(bend*PI*1.45f))*.64f*bend;
        }
        normals(count);
        float thickness=radius*(.21f+.067f*reach),alpha=fading(age,242,285);
        shapeRibbon(c,count,thickness,CORAL_FILL,CORAL_SHADE,alpha);
        ribbonLine(contour,count,thickness,-.60f);
        c.stroke(contour,CORAL_SHADE,radius*.076f,alpha*.29f);
        ribbonLine(contour,count,thickness,.51f);
        c.stroke(contour,CORAL_LIGHT,radius*.064f,alpha*.63f);
        // Arc length, not parametric sample index, makes suction cups look physically
        // attached to the skin as the tentacle stretches and contracts.
        float total=arc[count-1];int cups=(int)clamp(total/(radius*.29f),2,25);int i=1;
        for(int j=1;j<=cups;j++){
            float distance=total*j/(cups+1);while(i<count-2&&arc[i]<distance)i++;
            float t=clamp((distance-arc[i-1])/Math.max(.001f,arc[i]-arc[i-1]),0,1);
            float q=(i-1+t)/(count-1);float w=widthAt(thickness,q);
            float fx=mix(px[i-1],px[i],t),fy=mix(py[i-1],py[i],t);
            float sideX=mix(nx[i-1],nx[i],t),sideY=mix(ny[i-1],ny[i],t);
            float x=fx-sideX*w*.12f,y=fy-sideY*w*.12f,rr=w*.46f;
            c.ovalSolid(x,y,rr,rr,0xffffbfce,alpha*.88f);c.ovalStroke(x,y,rr*.74f,rr*.74f,0xffcf5079,rr*.24f,alpha*.85f);
            if(rr>=1f)c.dot(x-rr*.19f,y-rr*.24f,rr*.20f,WHITE,alpha*.79f);
        }
        float tip=radius*.158f;float ex=px[count-1],ey=py[count-1];
        c.ovalSolid(ex,ey,tip,tip,CORAL_LIGHT,alpha);c.ovalStroke(ex,ey,tip,tip,CORAL_SHADE,radius*.026f,alpha*.87f);c.dot(ex,ey,tip*.42f,CORAL,alpha*.9f);
    }
    void frogTongue(BuddyArt.Surface c,Beat b,float sx,float sy,float r,long age,float keyTop,float perchLeft,float perchRight){
        if(age<14||age>=290)return;
        float reach=age<80?out((age-14)/66f):age<119?1:1-smooth((age-119)/171f);
        if(reach<.025f)return;
        float ex=b.x,ey=b.y,dx=ex-sx,dy=ey-sy,len=Math.max(1,length(dx,dy));
        float bend=(b.seed%2==0?1:-1)*r*(.32f+.40f*sin(reach*PI));
        float c1x=mix(sx,ex,.08f),c1y=sy+r*.79f;
        float c2x=mix(sx,ex,.57f)-dy/len*bend,c2y=mix(sy,ey,.64f)+dx/len*bend;
        float curl=age>119?(1-reach)*r*.9f:0f;
        route.set(sx,sy,ex,ey,c1x,c1y,c2x,c2y,keyTop,perchLeft,perchRight,r*.20f,r);
        int count=23;
        for(int i=0;i<count;i++){
            float t=i/(float)(count-1)*reach,q=route.prefix==0?i/(float)(count-1):route.beyond(t);
            px[i]=route.x(t)+curl*sin(q*PI)*q;
            py[i]=route.y(t)+curl*sin(q*PI*1.5f)*q;
        }
        normals(count);
        float thick=r*(.135f+.035f*(1-reach));
        shapeRibbon(c,count,thick,PINK,0xffad3867,1);
        ribbonLine(contour,count,thick,.40f);c.stroke(contour,0xffffb1c9,r*.052f,.90f);
        float tx=px[count-1],ty=py[count-1];
        c.save();c.translate(tx,ty);c.scale(r*.235f,r*.235f);
        c.oval(0,0,.98f,.95f,TONGUE_BEAD,1);c.ovalStroke(0,0,.98f,.95f,0xffae3e6e,.096f,.85f);
        c.ovalSolid(-.22f,-.27f,.25f,.19f,0xffffdfeb,.98f);c.dot(.21f,.31f,.10f,0xffffb0ce,.76f);c.restore();
    }
    private void waterBead(BuddyArt.Surface c,float x,float y,float r,float a){
        c.save();c.translate(x,y);c.scale(r,r);
        c.oval(0,0,.98f,.95f,WATER_BEAD,a);c.ovalStroke(0,0,.98f,.95f,WATER_DARK,.09f,a*.7f);
        c.ovalSolid(-.25f,-.29f,.22f,.19f,WHITE,a*.92f);c.dot(.24f,.37f,.09f,0xffbdedff,a*.72f);
        c.restore();
    }
    void splash(BuddyArt.Surface c,Beat b,float hx,float hy,float r,long age,float keyTop,float perchLeft,float perchRight){
        if(age<0||age>=310)return;
        float sx=hx,sy=hy+r*.48f,dx=b.x-sx,dy=b.y-sy;
        // A watery rubber-hose curve ends in a glossy round bead, as in the actual reference.
        // Pull the root down first, then spring towards the target; after impact the visible
        // tail shrinks while a separate little splash plays on the pressed cap.
        float side=Math.abs(dx)<r*.7f?-1:Math.signum(dx);
        float len=Math.max(1,length(dx,dy)),bow=Math.min(r*2.35f,len*.20f);
        float c1x=sx+dx*.03f-side*r*.16f,c1y=sy+r*(.79f+Math.min(.6f,Math.abs(dx)/(r*12)));
        float c2x=sx+dx*.56f+side*bow*.43f*Math.abs(dy)/len;
        float c2y=sy+dy*.52f+bow*(.42f+.58f*Math.abs(dx)/len);
        route.set(sx,sy,b.x,b.y,c1x,c1y,c2x,c2y,keyTop,perchLeft,perchRight,r*.33f,r);
        if(age<196){
            float reach=age<120?out(age/120f):1-smooth((age-120)/76f);
            float tailAlpha=age<120?1:1-smooth((age-120)/76f);
            if(reach>0.02f){
                int n=(int)clamp(10+length(dx,dy)*reach/(r*1.35f),12,27);
                for(int i=0;i<n;i++){
                    float q=i/(float)(n-1),t=q*reach;
                    float bend=route.prefix==0?q:route.beyond(t);
                    float wiggle=sin(bend*PI)*sin(reach*PI)*r*.38f;
                    float curl=age>120?(1-reach)*r*1.12f*sin(bend*PI)*bend:0;
                    px[i]=route.x(t)+side*(wiggle+curl);
                    py[i]=route.y(t)+curl*.31f;
                }
                normals(n);float thick=r*(.20f+.035f*reach);
                shapeRibbon(c,n,thick,WATER_TAIL,WATER_DARK,tailAlpha*.96f);
                ribbonLine(contour,n,thick,.41f);c.stroke(contour,WATER_LIGHT,r*.095f,tailAlpha*.94f);
                float ex=px[n-1],ey=py[n-1];
                if(age<120)waterBead(c,ex,ey,r*(.27f+.055f*reach),.98f);
                else waterBead(c,ex,ey,r*.16f,tailAlpha*.72f);
                if(age>40&&age<120){
                    float t=Math.max(0,reach-.15f);waterDrop(c,route.x(t),route.y(t)-r*.14f,r*.105f,side*27f,.74f);
                }
            }
        }
        if(age>=120){
            float u=(age-120)/190f;float a=1-smooth(u);
            c.ovalStroke(b.x,b.y,r*(.28f+u*.90f),r*(.12f+u*.43f),WATER_DARK,r*.061f,a*.78f);
            c.ovalStroke(b.x,b.y,r*(.20f+u*.58f),r*(.08f+u*.29f),WATER_LIGHT,r*.048f,a*.78f);
            for(int j=0;j<5;j++){
                float angle=-PI*.96f+j*PI*.44f;float dist=r*(.18f+.85f*out(u));
                waterDrop(c,b.x+cos(angle)*dist,b.y+sin(angle)*dist-r*.39f*sin(u*PI),r*(.19f-.065f*u),(float)Math.toDegrees(angle)+90,a*.88f);
            }
        }
    }
    void lightning(BuddyArt.Surface c,Beat b,float hx,float hy,float r,long age,float keyTop,float perchLeft,float perchRight){
        if(age<0||age>=BuddyArt.Kind.NIMBUS.reactionMs)return;
        float reach=out(age/(float)BuddyArt.Kind.NIMBUS.strikeMs),a=fading(age,96,BuddyArt.Kind.NIMBUS.reactionMs);
        float sx=hx,sy=hy+r*.48f,dx=b.x-sx,dy=b.y-sy,len=Math.max(1,length(dx,dy));
        float nX=-dy/len,nY=dx/len;
        route.set(sx,sy,b.x,b.y,sx,sy+r*.70f,mix(sx,b.x,.68f),mix(sy,b.y,.68f),
            keyTop,perchLeft,perchRight,r*.17f,r);
        contour.reset().m(sx,sy);
        if(route.prefix>0){
            float q=Math.min(reach,route.prefix);
            contour.l(route.x(q*.55f),route.y(q*.55f)).l(route.x(q),route.y(q));
        }
        // Keep the bolt continuous inside the actual keyboard. Its irregular jagged sections
        // start only after the little cloud exits the reserved strip cell.
        int pieces=(int)clamp(len/(r*1.12f),4,14);
        float lastX=route.x(Math.min(reach,route.prefix)),lastY=route.y(Math.min(reach,route.prefix));
        float branchX=lastX,branchY=lastY;boolean hasBranch=false;
        if(reach>route.prefix){
            float progress=route.beyond(reach);
            for(int i=1;i<=pieces;i++){
                float jitter=i==pieces?0:(random(b.seed*31+i)-.5f)*.49f/pieces;
                float p=clamp(i/(float)pieces+jitter,0,1),q=Math.min(p,progress);
                float t=route.prefix+(1-route.prefix)*q;
                float offset=i==pieces?0:(i%2==0?-.61f:.61f)*r*(.39f+.85f*random(b.seed+i*3));
                if(p>progress)offset*=clamp(progress/p,0,1);
                float x=route.x(t)+nX*offset,y=route.y(t)+nY*offset;
                if(keyTop>0)y=Math.max(keyTop+r*.17f,y);
                if(q>=.999f){x=b.x;y=b.y;}
                contour.l(x,y);lastX=x;lastY=y;
                if(i==Math.max(1,pieces-3)&&p<=progress){branchX=x;branchY=y;hasBranch=true;}
                if(p>=progress)break;
            }
        }
        // A warm broad halo, darker gold outline and white-hot centre are small and local.
        c.stroke(contour,THUNDER_LIGHT,r*.45f,a*.22f);c.stroke(contour,THUNDER_DARK,r*.18f,a*.94f);
        c.stroke(contour,THUNDER,r*.135f,a);c.stroke(contour,0xfffffae0,r*.052f,a*.98f);
        if(age>=76&&hasBranch&&len>r*3){
            float x=branchX+nX*r*.53f+dx*.055f,y=branchY+nY*r*.53f+dy*.055f;
            float tx=branchX+nX*r*.98f+dx*.11f,ty=branchY+nY*r*.98f+dy*.11f;
            if(keyTop>0){y=Math.max(keyTop+r*.10f,y);ty=Math.max(keyTop+r*.10f,ty);}
            stamp.reset().m(branchX,branchY).l(x,y).l(tx,ty);
            c.stroke(stamp,THUNDER_LIGHT,r*.12f,a*.80f);c.stroke(stamp,THUNDER,r*.062f,a*.96f);
        }
        if(age>=76){
            // A short jagged spark at impact, then only the cloud's blue rain marks.
            // The one lasting star belongs to Glimmer, not to the thunder cloud.
            float u=(age-76)/149f,q=out(u);float sparkAlpha=a*(1-q*.34f);
            for(int j=0;j<4;j++){
                float angle=-PI*.82f+j*PI*.52f+(random(b.seed+j)-.5f)*.33f;
                float near=r*(.16f+.33f*q),far=near+r*(.26f-.12f*u);
                float x1=b.x+cos(angle)*near,y1=b.y+sin(angle)*near;
                float x2=b.x+cos(angle+.14f)*far,y2=b.y+sin(angle+.14f)*far;
                c.line(x1,y1,x2,y2,THUNDER_LIGHT,r*.105f,sparkAlpha*.80f);
                c.line(x1,y1,x2,y2,THUNDER,r*.046f,sparkAlpha);
            }
            c.dot(b.x,b.y,r*(.14f+.065f*sin(u*PI)),0xfffffae0,sparkAlpha*.84f);
        }
    }
    /** Under very rapid typing, the bee can turn before its previous landing. The tiny pollen
     * bead completes that prior key's visual reaction from the bee's actual turning point. */
    void beeSpill(BuddyArt.Surface c,Beat b,long now,float r){
        if(!b.skipped||now<b.skipAt||now>=b.impact)return;
        float u=out((now-b.skipAt)/(float)Math.max(1,b.impact-b.skipAt));
        float dx=b.x-b.spillX,dy=b.y-b.spillY;
        float arc=r*.36f*sin(u*PI),x=b.spillX+dx*u,y=b.spillY+dy*u-arc;
        for(int i=2;i>=1;i--){
            float q=Math.max(0,u-i*.12f),a=(1-i*.20f)*(1-u*.48f);
            c.dot(b.spillX+dx*q,b.spillY+dy*q-r*.36f*sin(q*PI),r*(.06f+i*.015f),HONEY_LIGHT,a);
        }
        c.ovalSolid(x,y,r*.15f,r*.13f,HONEY,.95f);c.ovalStroke(x,y,r*.15f,r*.13f,HONEY_DARK,r*.026f,.85f);
        c.dot(x-r*.04f,y-r*.05f,r*.042f,HONEY_LIGHT,.95f);
    }
    void wisp(BuddyArt.Surface c,Beat b,float hx,float hy,float r,long age,float keyTop,float perchLeft,float perchRight){
        if(age<0||age>=440)return;
        float side=b.x<hx?-1:1;
        float sx=hx+side*r*.64f,sy=hy+r*(.29f-.13f*sin(clamp(age/220f,0,1)*PI));
        float rise=Math.min(r*.75f,Math.max(0,(b.y-sy)*.38f));
        route.set(sx,sy,b.x,b.y,mix(sx,b.x,.26f),sy+r*.50f,mix(sx,b.x,.72f),b.y-rise,
            keyTop,perchLeft,perchRight,r*.37f,r);
        // A little spectral comet leaves the hand. Its taper runs from the faint
        // disappearing tail to the brighter travelling head, not a row of separate stars.
        float t=out(age/138f),tail=out((age-84)/138f);
        float x=route.x(t),y=route.y(t),length=length(x-route.x(tail),y-route.y(tail));
        float a=fading(age,126,262);
        if(t-tail>.008f&&length>r*.08f){
            int count=(int)clamp(7+length/(r*.28f),9,25);
            for(int i=0;i<count;i++){
                float u=i/(float)(count-1),q=mix(tail,t,u);
                px[i]=route.x(q);py[i]=route.y(q);
            }
            normals(count);
            for(int layer=0;layer<2;layer++){
                float width=r*(layer==0?.40f:.19f);ribbon.reset();
                for(int direction=0;direction<2;direction++){
                    int first=direction==0?0:count-1,delta=direction==0?1:-1;
                    for(int i=first;i>=0&&i<count;i+=delta){
                        float u=i/(float)(count-1),w=width*(.05f+.95f*u*u)*delta;
                        float xx=px[i]+nx[i]*w,yy=py[i]+ny[i]*w;
                        if(direction==0&&i==0)ribbon.m(xx,yy);else ribbon.l(xx,yy);
                    }
                }
                ribbon.z();c.fill(ribbon,layer==0?SPELL_TAIL:SPELL_CORE,a*(layer==0?.46f:.36f));
            }
        }
        // Two tiny lavender puffs briefly trail the comet, then dissolve at the
        // actual landing point. Only one rounded star remains as its key stamp.
        for(int j=2;j>=1;j--){
            float lag=j*36f,u=clamp((age-lag)/138f,0,1);if(u<=0||u>=1)continue;
            float q=out(u),puffAlpha=fading(age-(long)lag,117,185)*a;
            float xx=route.x(q),yy=route.y(q),rr=r*(j==2?.115f:.19f);
            c.ovalSolid(xx,yy,rr,rr*.83f,SPELL,puffAlpha*.57f);
            c.ovalSolid(xx-rr*.19f,yy-rr*.20f,rr*.67f,rr*.57f,SPELL_LIGHT,puffAlpha*.64f);
        }
        if(age<138){
            float headRadius=r*(.25f+.14f*smooth(age/62f));
            star(c,x,y,headRadius,(age/138f-.5f)*35f,SPELL_FILL,SPELL_DARK,a);
        }else if(age<250){
            float u=(age-138)/112f,settle=1-smooth(u);
            c.ovalStroke(b.x,b.y,r*(.31f+.54f*out(u)),r*(.20f+.39f*out(u)),SPELL_LIGHT,r*.046f,settle*.67f);
            star(c,b.x,b.y,r*(.40f+.16f*sin(u*PI)),21f+u*28f,SPELL_FILL,SPELL_DARK,settle*.85f);
        }
    }

}
