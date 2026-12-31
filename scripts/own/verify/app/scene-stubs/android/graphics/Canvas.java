package android.graphics;
import java.awt.*;import java.awt.geom.*;import java.awt.image.BufferedImage;import java.util.ArrayDeque;import java.io.*;import javax.imageio.ImageIO;
/** Host-only Java2D raster witness: the production renderer supplies geometry; this does not emulate Android UI. */
public final class Canvas {
    private final BufferedImage img; private final ArrayDeque<Graphics2D> stack=new ArrayDeque<>();private int calls=0;
    public Canvas(){this(420,232,0xff121820);} public Canvas(int w,int h,int base){img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);Graphics2D g=img.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setColor(new java.awt.Color(base,true));g.fillRect(0,0,w,h);stack.push(g);}
    private Graphics2D g(){return stack.peek();}
    public int save(){int count=stack.size();stack.push((Graphics2D)g().create());return count;}
    public void restoreToCount(int count){if(count<1||count>stack.size())throw new AssertionError("unbalanced save");while(stack.size()>count)stack.pop().dispose();}
    public void translate(float x,float y){Path.finite(x,y);g().translate(x,y);}public void rotate(float d){Path.finite(d);g().rotate(Math.toRadians(d));}
    public boolean clipRect(float l,float t,float r,float b){Path.finite(l,t,r,b);g().clip(new Rectangle2D.Float(l,t,r-l,b-t));return r>l&&b>t;}
    private void draw(Shape s,Paint p){calls++;g().setColor(new java.awt.Color(p.getColor(),true));if(p.getStyle()==Paint.Style.FILL)g().fill(s);else{g().setStroke(new BasicStroke(p.getStrokeWidth(),p.getStrokeCap()==Paint.Cap.ROUND?BasicStroke.CAP_ROUND:BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));g().draw(s);}}
    public void drawCircle(float x,float y,float r,Paint p){Path.finite(x,y,r);if(r<0)throw new AssertionError("negative radius");draw(new Ellipse2D.Float(x-r,y-r,2*r,2*r),p);}
    public void drawOval(float l,float t,float r,float b,Paint p){Path.finite(l,t,r,b);if(r<l||b<t)throw new AssertionError("negative ellipse");draw(new Ellipse2D.Float(l,t,r-l,b-t),p);}
    public void drawLine(float a,float b,float c,float d,Paint p){Path.finite(a,b,c,d);draw(new Line2D.Float(a,b,c,d),p);} public void drawPath(Path p,Paint paint){draw(p.path,paint);}
    public int drawCalls(){if(stack.size()!=1)throw new AssertionError("unbalanced canvas");return calls;}
    public long fingerprint(){long hash=0xcbf29ce484222325L;for(int y=0;y<img.getHeight();y++)for(int x=0;x<img.getWidth();x++)hash=(hash^img.getRGB(x,y))*0x100000001b3L;return hash;}
    public int pixelDifference(Canvas other){if(img.getWidth()!=other.img.getWidth()||img.getHeight()!=other.img.getHeight())throw new AssertionError("dimension mismatch");int n=0;for(int y=0;y<img.getHeight();y++)for(int x=0;x<img.getWidth();x++)if(img.getRGB(x,y)!=other.img.getRGB(x,y))n++;return n;}
    public void keyCaps(int fill,int alpha){Graphics2D g=g();g.setColor(new java.awt.Color((fill&0xffffff)|(alpha<<24),true));float w=img.getWidth()/10f,h=img.getHeight()/4f;for(int r=0;r<4;r++)for(int c=0;c<10;c++)g.fill(new RoundRectangle2D.Float(c*w+2,r*h+2,w-4,h-4,9,9));}
    public void png(String file)throws IOException{ImageIO.write(img,"PNG",new File(file));}
}
