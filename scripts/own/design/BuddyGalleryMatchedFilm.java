import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyHabitat;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Same production mini stage at a matched 160×184 card scale. Reference first
 * visible action frames are explicitly observed; the actual touch is estimated. */
public final class BuddyGalleryMatchedFilm {
    private static final long[] FIRST={409,360,904,466,525,793};
    private static final int[] OFFSETS={-27,-17,-6,0,2,4,7,10,15,20,24,30},ONSET={-5,-4,-3,-2,-1,0,1,2,3,4,5,6,7,8,9};
    private static final String[] NAMES={"Ripple","Hops","Coral","Nimbus","Pollen","Glimmer"};
    private static final int[] TINT={0xff70d4ee,0xff88d6a5,0xfff4a19c,0xffc7d4ee,0xffffce64,0xffc7b3ff};
    private static final int[] SHADE={0xff347caf,0xff398754,0xffaa4d56,0xff6873a2,0xff976323,0xff7963bc};
    private static BufferedImage panel(BuddyArt.Kind kind,BuddyHabitat stage,long time){
        int w=160,h=184,base=0xfffffcff,quiet=0xff746d77,ink=0xff312a38;float scale=w/118f;
        BufferedImage im=new BufferedImage(w*2,h*2,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=im.createGraphics();g.scale(2*scale,2*scale);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(base,true));g.fill(new java.awt.geom.Rectangle2D.Float(0,0,118,h/scale+.5f));g.setColor(new Color(SHADE[kind.ordinal()],true));g.setStroke(new BasicStroke(1.7f));
        g.draw(new RoundRectangle2D.Float(1,1,116,h/scale-2,46,46));
        Graphics2D card=(Graphics2D)g.create();card.translate(1,9);
        stage.draw(new BuddyRender(card),kind,116,94,time,true,true,0f,0f,base,quiet,TINT[kind.ordinal()]);card.dispose();
        g.setColor(new Color(ink,true));g.setFont(new Font("SansSerif",Font.BOLD,14));String title=NAMES[kind.ordinal()];
        g.drawString(title,59-g.getFontMetrics().stringWidth(title)/2f,120);g.dispose();
        BufferedImage small=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);Graphics2D out=small.createGraphics();out.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);out.drawImage(im,0,0,w,h,null);out.dispose();return small;
    }
    public static void main(String[] args)throws Exception{
        File output=new File(args[0]);output.mkdirs();
        int[] offsets=args.length>1&&args[1].equals("onset")?ONSET:OFFSETS;
        for(BuddyArt.Kind kind:BuddyArt.Kind.values()){
            File dir=new File(output,kind.name().toLowerCase());dir.mkdirs();BuddyHabitat stage=new BuddyHabitat();int j=0;
            for(int offset:offsets){long source=FIRST[kind.ordinal()]+offset;if(source<0||source>914)continue;
                long time=Math.max(0,BuddyHabitat.FIRST_TOUCH_MS+17+offset*1000L/30);
                ImageIO.write(panel(kind,stage,time),"png",new File(dir,String.format("%02d.png",j++)));
            }
        }
    }
}
