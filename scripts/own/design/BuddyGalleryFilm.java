import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyHabitat;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Local design canvas: actual BuddyHabitat renders every mini stage. The surrounding
 * typography/card layout mirrors the settings proportions, not a physical screenshot. */
public final class BuddyGalleryFilm {
    private static final String[] NAMES={"Ripple","Hops","Coral","Nimbus","Pollen","Glimmer"};
    private static final String[] DESCRIPTIONS={"A glossy water bead and little ripples","A quick tongue flick and lily pads","Curling arms and little ink blooms","Lightning and blue raindrops","Flies to keys and leaves honey grains","A spectral trail, then a tiny star"};
    private static final int[] TINTS={0xff70d4ee,0xff88d6a5,0xfff4a19c,0xffc7d4ee,0xffffce64,0xffc7b3ff};
    private static final int[] SHADES={0xff347caf,0xff398754,0xffaa4d56,0xff6873a2,0xff976323,0xff7963bc};
    private static int mix(int a,int b,float t){
        int r=(int)((a>>>16&255)*(1-t)+(b>>>16&255)*t),g=(int)((a>>>8&255)*(1-t)+(b>>>8&255)*t),v=(int)((a&255)*(1-t)+(b&255)*t);
        return 0xff000000|r<<16|g<<8|v;
    }
    private static Color c(int argb){return new Color(argb,true);}
    private static void rounded(Graphics2D g,int col,float x,float y,float w,float h,float r){
        g.setColor(c(col));g.fill(new RoundRectangle2D.Float(x,y,w,h,2*r,2*r));
    }
    private static void edge(Graphics2D g,int col,float x,float y,float w,float h,float r,float sw){
        g.setColor(c(col));g.setStroke(new BasicStroke(sw));g.draw(new RoundRectangle2D.Float(x+sw*.5f,y+sw*.5f,w-sw,h-sw,2*r,2*r));
    }
    private static void text(Graphics2D g,String s,float x,float y,int size,int colour,boolean bold){
        g.setFont(new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,size));g.setColor(c(colour));g.drawString(s,x,y);
    }
    private static void center(Graphics2D g,String s,float x,float y,int size,int col,boolean bold){
        g.setFont(new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,size));g.setColor(c(col));
        g.drawString(s,x-g.getFontMetrics().stringWidth(s)/2f,y);
    }
    private static BufferedImage panel(int width,int columns,boolean dark,int selected,long time,BuddyHabitat[] states,int scale){
        int rows=(6+columns-1)/columns;
        float tileWidth=(width-40-(columns-1)*8)/(float)columns;
        int stageHeight=Math.round(Math.max(88,Math.min(128,tileWidth*.80f))),tileHeight=stageHeight+39,rowPitch=tileHeight+8;
        int height=84+rows*rowPitch+58+68;
        int base=dark?0xff302a35:0xfffffcff,quiet=dark?0xffc9bfd0:0xff6a626c,ink=dark?0xfff6ecfa:0xff322a38,page=dark?0xff211d24:0xfff5eff7;
        int tint=selected<0?base:mix(base,TINTS[selected],dark?.17f:.34f);
        BufferedImage im=new BufferedImage(width*scale,height*scale,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=im.createGraphics();g.scale(scale,scale);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        rounded(g,page,0,0,width,height,0);
        g.setPaint(new GradientPaint(0,10,c(tint),0,height-58,c(mix(tint,base,dark?.28f:.43f))));
        g.fill(new RoundRectangle2D.Float(10,10,width-20,height-68,48,48));
        text(g,"Typing buddies",26,40,20,ink,true);text(g,selected<0?"No typing companion":DESCRIPTIONS[selected],26,60,13,quiet,false);
        if(selected>=0)text(g,"Replay",width-79,43,14,ink,true);

        for(int i=0;i<6;i++){
            int row=i/columns,col=i%columns;float x=20+col*(tileWidth+8),y=77+row*rowPitch;
            boolean on=i==selected;
            int tile=on?mix(base,TINTS[i],dark?.08f:.04f):base;
            rounded(g,tile,x,y,tileWidth,tileHeight,21);edge(g,on?(dark?TINTS[i]:SHADES[i]):mix(base,quiet,.20f),x,y,tileWidth,tileHeight,21,on?2:1);
            Graphics2D card=(Graphics2D)g.create();card.translate(x+1,y+9);
            states[i].draw(new BuddyRender(card),BuddyArt.Kind.values()[i],tileWidth-2,stageHeight,time,on,true,on?0f:1f,0f,tile,quiet,TINTS[i]);card.dispose();
            center(g,NAMES[i],x+tileWidth/2,y+tileHeight-14,14,on?ink:quiet,on);
        }
        float bottom=77+rows*rowPitch;
        rounded(g,base,20,bottom,width-40,47,18);text(g,"Off",36,bottom+29,15,ink,true);
        g.setColor(c(selected<0?0xff7c629e:quiet));g.setStroke(new BasicStroke(1.7f));g.drawOval(width-53,(int)bottom+15,17,17);
        if(selected<0)g.fillOval(width-48,(int)bottom+20,7,7);
        text(g,"A little companion reacts to your taps.",20,height-29,13,quiet,false);
        text(g,"Hidden in protected fields; follows Android motion.",20,height-12,11,quiet,false);
        g.dispose();return im;
    }
    private static BuddyHabitat[] states(){BuddyHabitat[] items=new BuddyHabitat[6];for(int i=0;i<6;i++)items[i]=new BuddyHabitat();return items;}
    public static void main(String[] args)throws Exception{
        File out=new File(args[0]);out.mkdirs();
        int[] widths={390,360,320,570};int[] columns={3,3,2,3};boolean[] darks={false,true,false,true};
        int[] picks={2,4,1,5};long[] time={0,230,800,1020,1600,2950,3450,5750};
        for(int layout=0;layout<widths.length;layout++){
            BuddyHabitat[] state=states();BufferedImage[] images=new BufferedImage[time.length];
            for(int i=0;i<time.length;i++)images[i]=panel(widths[layout],columns[layout],darks[layout],picks[layout],time[i],state,2);
            int w=images[0].getWidth()/2,h=images[0].getHeight()/2;
            BufferedImage sheet=new BufferedImage(w*4,h*2+42,BufferedImage.TYPE_INT_ARGB);Graphics2D g=sheet.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(c(0xfff5f0f3));g.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
            for(int i=0;i<images.length;i++)g.drawImage(images[i],i%4*w,i/4*h+42,w,h,null);
            text(g,"Actual shared companion stage · "+widths[layout]+"dp · "+columns[layout]+" columns · "+NAMES[picks[layout]],13,26,17,0xff322a38,true);
            g.dispose();ImageIO.write(sheet,"png",new File(out,"gallery-"+widths[layout]+".png"));
        }
    }
}
