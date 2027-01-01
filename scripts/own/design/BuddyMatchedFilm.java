import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyMotion;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** A matched-scale motion study, not a physical screenshot or a copied UI.
 * The only imported data is the observed tap-frame timing and approximate physical
 * key geometry. All mascot pixels and animation state are the production rig. */
public final class BuddyMatchedFilm {
    private static final int W=390,H=370,SCALE=2;
    private static final float TOP=7,KEY_TOP=55,PERCH_LEFT=340,PERCH_RIGHT=388,HOME=364;
    private static final String[] ROWS={"1234567890","qwertyuiop","asdfghjkl","zxcvbnm"};
    private static final float[] Y={58,106,160,214},HEIGHT={36,39,41,40};
    private static final char[] KEYS={'h','e','l','l','o',' '};
    // First visible source movement at these 30fps frames; the physical touch
    // is not in the file, so the authored event is the preceding frame midpoint.
    private static final int[] CORAL={7,14,22,26,32,37},BEE={629,637,645,649,653,660};
    private static final class State {final BuddyMotion stage=new BuddyMotion();int step=0;}
    private static Color c(int argb){return new Color(argb,true);}
    private static float[] key(char ch){
        if(ch==' ')return new float[]{136,269,151,41};
        for(int i=0;i<ROWS.length;i++){int j=ROWS[i].indexOf(ch);if(j>=0){float pitch=38.4f,wide=33.2f;return new float[]{(W-ROWS[i].length()*pitch)/2+j*pitch+(pitch-wide)/2,Y[i],wide,HEIGHT[i]};}}
        throw new IllegalArgumentException();
    }
    private static void rounded(Graphics2D g,int col,float x,float y,float w,float h,float r){
        g.setColor(c(col));g.fill(new RoundRectangle2D.Float(x,y,w,h,2*r,2*r));
    }
    private static void center(Graphics2D g,String s,float x,float y,int size,int colour){
        g.setFont(new Font("SansSerif",Font.PLAIN,size));g.setColor(c(colour));FontMetrics m=g.getFontMetrics();
        g.drawString(s,x-m.stringWidth(s)/2f,y-m.getHeight()/2f+m.getAscent());
    }
    private static void cap(Graphics2D g,float[] p,String s,boolean down){
        rounded(g,0xffd0cdd4,p[0],p[1]+2,p[2],p[3],7);rounded(g,down?0xffefb7c8:0xfffdfbff,p[0],p[1],p[2],p[3],7);
        center(g,s,p[0]+p[2]/2,p[1]+p[3]/2,s.length()>1?12:18,0xff322c3b);
    }
    private static long time(int frame,int origin){return (frame-origin)*1000L/30;}
    private static BufferedImage panel(BuddyArt.Kind kind,State state,int frame,int origin,int[] taps){
        long now=time(frame,origin);float r=BuddyArt.restRadius(kind,PERCH_RIGHT-PERCH_LEFT,KEY_TOP-TOP),hy=BuddyArt.restCenterY(kind,TOP,KEY_TOP-TOP,r);
        while(state.step<taps.length&&time(taps[state.step],origin)-17<=now){
            int i=state.step++;float[] p=key(KEYS[i]);state.stage.tapKey(kind,p[0]+p[2]/2,p[1]+p[3]/2,BuddyContact.Flat.markY(p[1],p[3],r),BuddyContact.Flat.halfWidth(p[2],p[3],r),HOME,hy,r,time(taps[i],origin)-17,KEY_TOP);
        }
        BufferedImage im=new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_INT_RGB);Graphics2D g=im.createGraphics();g.scale(SCALE,SCALE);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        rounded(g,0xfff9f8fa,0,0,W,H,0);rounded(g,0xffe6e3e8,0,TOP,W,H-TOP,0);
        center(g,"Hello",69,31,16,0xff403a48);center(g,"there",166,31,16,0xff403a48);center(g,"you",266,31,16,0xff403a48);
        for(String row:ROWS)for(char ch:row.toCharArray()){
            boolean down=false;for(int i=0;i<taps.length;i++)if(KEYS[i]==ch&&now>=time(taps[i],origin)-17&&now-time(taps[i],origin)<100)down=true;
            cap(g,key(ch),String.valueOf(ch),down);
        }
        cap(g,new float[]{7,214,44,40},"⇧",false);cap(g,new float[]{339,214,44,40},"⌫",false);
        cap(g,new float[]{7,269,45,41},"123",false);cap(g,new float[]{57,269,34,41},"☺",false);cap(g,new float[]{97,269,34,41},",",false);
        boolean space=now>=time(taps[taps.length-1],origin)-17&&now-time(taps[taps.length-1],origin)<100;
        cap(g,key(' '),"EN · ES",space);cap(g,new float[]{292,269,33,41},".",false);cap(g,new float[]{331,269,52,41},"↵",false);
        state.stage.drawKeyboard(new BuddyRender(g),kind,0,TOP,W,325,KEY_TOP,PERCH_LEFT,PERCH_RIGHT,HOME,hy,r,now,true);
        g.dispose();BufferedImage small=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);Graphics2D out=small.createGraphics();
        out.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);out.drawImage(im,0,0,W,H,null);out.dispose();return small;
    }
    private static void run(File out,BuddyArt.Kind kind,int origin,int end,int[] taps)throws Exception{
        File dir=new File(out,kind.name().toLowerCase());dir.mkdirs();State state=new State();
        for(int frame=origin;frame<=end;frame++)ImageIO.write(panel(kind,state,frame,origin,taps),"png",new File(dir,String.format("%04d.png",frame)));
    }
    public static void main(String[] args)throws Exception{
        File out=new File(args[0]);out.mkdirs();run(out,BuddyArt.Kind.CORAL,5,45,CORAL);run(out,BuddyArt.Kind.POLLEN,624,689,BEE);
    }
}
