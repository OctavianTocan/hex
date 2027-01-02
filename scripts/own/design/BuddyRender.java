import ly.anoma.hex.own.BuddyArt;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import javax.imageio.ImageIO;
import java.io.File;

/** Desktop artwork preview using the exact production vector artwork rather than a second mock design.
 * Java2D uses the same path commands, transforms, gradient coordinates and alpha as the Android adapter. */
public final class BuddyRender implements BuddyArt.Surface {
    private Graphics2D g;
    private final ArrayDeque<Graphics2D> stack=new ArrayDeque<>();
    private final IdentityHashMap<BuddyArt.Vector,Path2D.Float> paths=new IdentityHashMap<>();
    private final IdentityHashMap<BuddyArt.Brush,Paint> brushes=new IdentityHashMap<>();
    public BuddyRender(Graphics2D graphics){g=graphics;g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);}
    public void save(){stack.push(g);g=(Graphics2D)g.create();}
    public void restore(){g.dispose();g=stack.pop();}
    public void translate(float x,float y){g.translate(x,y);}public void scale(float x,float y){g.scale(x,y);}public void rotate(float d){g.rotate(Math.toRadians(d));}
    public void clip(float l,float t,float r,float b){g.clip(new Rectangle2D.Float(l,t,r-l,b-t));}
    public void clipKeyboard(float l,float top,float r,float bottom,float keyTop,float perchLeft,float perchRight){
        Path2D.Float clip=new Path2D.Float();clip.moveTo(perchLeft,top);clip.lineTo(perchRight,top);
        clip.lineTo(perchRight,keyTop);clip.lineTo(r,keyTop);clip.lineTo(r,bottom);clip.lineTo(l,bottom);
        clip.lineTo(l,keyTop);clip.lineTo(perchLeft,keyTop);clip.closePath();g.clip(clip);
    }
    private Path2D.Float path(BuddyArt.Vector v){if(v.immutable&&paths.containsKey(v))return paths.get(v);Path2D.Float p=new Path2D.Float();int i=0;
        while(i<v.size)switch((int)v.data[i++]){case BuddyArt.Vector.MOVE:p.moveTo(v.data[i++],v.data[i++]);break;case BuddyArt.Vector.LINE:p.lineTo(v.data[i++],v.data[i++]);break;case BuddyArt.Vector.QUAD:p.quadTo(v.data[i++],v.data[i++],v.data[i++],v.data[i++]);break;case BuddyArt.Vector.CUBIC:p.curveTo(v.data[i++],v.data[i++],v.data[i++],v.data[i++],v.data[i++],v.data[i++]);break;case BuddyArt.Vector.CLOSE:p.closePath();break;default:throw new AssertionError("path");}
        if(v.immutable)paths.put(v,p);return p;}
    private Paint paint(BuddyArt.Brush b){Paint p=brushes.get(b);if(p!=null)return p;if(b.kind==BuddyArt.Brush.SOLID)p=new Color(b.colours[0],true);else{Color[] colors=new Color[b.colours.length];for(int i=0;i<colors.length;i++)colors[i]=new Color(b.colours[i],true);p=b.kind==BuddyArt.Brush.LINEAR?new LinearGradientPaint(b.x1,b.y1,b.x2,b.y2,b.stops,colors):new RadialGradientPaint(b.x1,b.y1,b.x2,b.stops,colors);}brushes.put(b,p);return p;}
    private void alpha(float a){g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0,Math.min(1,a))));}
    private void solid(int c,float a){alpha(a);g.setPaint(new Color(c,true));}
    private void pen(int c,float w,float a){solid(c,a);g.setStroke(new BasicStroke(w,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));}
    private Ellipse2D.Float ellipse(float x,float y,float rx,float ry){return new Ellipse2D.Float(x-rx,y-ry,2*rx,2*ry);}
    public void fill(BuddyArt.Vector p,BuddyArt.Brush b,float a){alpha(a);g.setPaint(paint(b));g.fill(path(p));}
    public void stroke(BuddyArt.Vector p,int c,float w,float a){pen(c,w,a);g.draw(path(p));}
    public void oval(float x,float y,float rx,float ry,BuddyArt.Brush b,float a){alpha(a);g.setPaint(paint(b));g.fill(ellipse(x,y,rx,ry));}
    public void ovalSolid(float x,float y,float rx,float ry,int c,float a){solid(c,a);g.fill(ellipse(x,y,rx,ry));}
    public void ovalStroke(float x,float y,float rx,float ry,int c,float w,float a){pen(c,w,a);g.draw(ellipse(x,y,rx,ry));}
    public void dot(float x,float y,float r,int c,float a){ovalSolid(x,y,r,r,c,a);}
    public void line(float x,float y,float z,float w,int c,float width,float a){pen(c,width,a);g.draw(new Line2D.Float(x,y,z,w));}
    public void rounded(float l,float t,float r,float b,float corner,int colour,float alpha){solid(colour,alpha);g.fill(new RoundRectangle2D.Float(l,t,r-l,b-t,corner*2,corner*2));}
    private static void rounded(Graphics2D g,int c,float x,float y,float w,float h,float r){g.setColor(new Color(c,true));g.fill(new RoundRectangle2D.Float(x,y,w,h,r*2,r*2));}
    private static void center(Graphics2D g,String s,float x,float y){FontMetrics m=g.getFontMetrics();g.drawString(s,x-m.stringWidth(s)/2f,y);}
    public static void main(String[] args)throws Exception {
        File output=new File(args[0]);output.mkdirs();BuddyArt artist=new BuddyArt();
        int[] tints={0xffc7eafa,0xffd5f3d9,0xffffdedf,0xffe6e8fa,0xffffebbc,0xffece0ff};
        String[] names={"Ripple","Hops","Coral","Nimbus","Pollen","Glimmer"};
        BufferedImage im=new BufferedImage(1120,790,BufferedImage.TYPE_INT_ARGB);Graphics2D g=im.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        rounded(g,0xfff5f2ee,0,0,1120,790,0);g.setColor(new Color(0xff2e2b34,true));g.setFont(new Font("SansSerif",Font.BOLD,26));g.drawString("H4X / Typing Buddies · actual shared artwork",30,45);
        BuddyRender c=new BuddyRender(g);for(int i=0;i<6;i++){
            float x=30+(i%3)*362,y=70+(i/3)*345;
            rounded(g,tints[i],x,y,338,326,24);rounded(g,0xfffcfbfa,x+14,y+14,310,242,22);
            artist.portrait(c,BuddyArt.Kind.values()[i],x+169,y+127,104,true);
            g.setComposite(AlphaComposite.SrcOver);g.setColor(new Color(0xff302a3d,true));g.setFont(new Font("SansSerif",Font.BOLD,17));center(g,names[i],x+169,y+282);
            artist.portrait(c,BuddyArt.Kind.values()[i],x+53,y+293,20,true);
            artist.portrait(c,BuddyArt.Kind.values()[i],x+96,y+293,20,false);
            rounded(g,0xff302b36,x+254,y+270,73,43,12);artist.portrait(c,BuddyArt.Kind.values()[i],x+289,y+290,19,true);
        }
        g.dispose();ImageIO.write(im,"png",new File(output,"portraits.png"));
    }
}
