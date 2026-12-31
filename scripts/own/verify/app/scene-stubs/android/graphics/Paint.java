package android.graphics;
public final class Paint {
    public static final int ANTI_ALIAS_FLAG=1;
    public enum Style{FILL,STROKE,FILL_AND_STROKE} public enum Cap{BUTT,ROUND,SQUARE}
    private int color; private Style style=Style.FILL; private Cap cap=Cap.BUTT; private float width=1;
    public Paint(int flags){} public Paint(){}
    public void setColor(int c){color=c;} public int getColor(){return color;}
    public void setStyle(Style s){style=s;} public Style getStyle(){return style;}
    public void setStrokeCap(Cap c){cap=c;} public Cap getStrokeCap(){return cap;}
    public void setStrokeWidth(float w){if(!Float.isFinite(w)||w<0)throw new AssertionError("invalid stroke");width=w;} public float getStrokeWidth(){return width;}
}
