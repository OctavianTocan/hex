package android.graphics;
import java.awt.geom.Path2D;
public final class Path {
    final Path2D.Float path=new Path2D.Float();
    static void finite(float... v){for(float f:v)if(!Float.isFinite(f)||Math.abs(f)>1000000)throw new AssertionError("nonfinite/excessive geometry");}
    public void rewind(){path.reset();} public void moveTo(float x,float y){finite(x,y);path.moveTo(x,y);} public void lineTo(float x,float y){finite(x,y);path.lineTo(x,y);}
    public void quadTo(float a,float b,float c,float d){finite(a,b,c,d);path.quadTo(a,b,c,d);} public void cubicTo(float a,float b,float c,float d,float e,float f){finite(a,b,c,d,e,f);path.curveTo(a,b,c,d,e,f);} public void close(){path.closePath();}
}
