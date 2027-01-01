import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyMotion;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;

/** A synthetic local typing sequence for visual design. Only BuddyArt/BuddyMotion draw the production companions;
 * the neutral key backdrop is schematic, not a physical Android screenshot or an input test. */
public final class BuddyFilm {
    private static final int W=416,H=310, SCALE=2;
    private static final float HX=350;
    private static final long[] TIME={210,390,535,675,820,1035,1200,1385,1580,1760,1970,2235};
    private static final char[] KEY={'h','e','l','l','o',' ','d','o',' ','y','u','⌫'};
    private static final class Key {float x,y,w,h;String label;Key(float x,float y,float w,float h,String label){this.x=x;this.y=y;this.w=w;this.h=h;this.label=label;}}
    private static final java.util.List<Key> keys=new java.util.ArrayList<>();
    static {
        String[] rows={"1234567890","qwertyuiop","asdfghjkl","zxcvbnm"};
        for(int row=0;row<rows.length;row++){
            float w=38;String line=rows[row];float left=(W-line.length()*(w+3)+3)/2;
            for(int i=0;i<line.length();i++)keys.add(new Key(left+i*(w+3),43+row*49,w,43,line.substring(i,i+1)));
        }
        keys.add(new Key(6,43+3*49,47,43,"⇧"));keys.add(new Key(W-53,43+3*49,47,43,"⌫"));
        keys.add(new Key(6,43+4*49,54,43,"123"));keys.add(new Key(63,43+4*49,42,43,"☺"));keys.add(new Key(108,43+4*49,40,43,","));
        keys.add(new Key(151,43+4*49,168,43," "));keys.add(new Key(322,43+4*49,36,43,"."));keys.add(new Key(361,43+4*49,49,43,"↵"));
    }
    private static Key key(char c){for(Key k:keys)if(k.label.equals(String.valueOf(c)))return k;throw new IllegalArgumentException();}
    private static Color color(int argb){return new Color(argb,true);}
    private static void rounded(Graphics2D g,int col,float x,float y,float w,float h,float r){g.setColor(color(col));g.fill(new RoundRectangle2D.Float(x,y,w,h,r*2,r*2));}
    private static void center(Graphics2D g,String s,float x,float y){FontMetrics m=g.getFontMetrics();g.drawString(s,x-m.stringWidth(s)/2f,y-m.getHeight()/2f+m.getAscent());}
    private static void background(Graphics2D g,boolean dark,long now,boolean holdingDelete){
        int base=dark?0xff302d37:0xffe6e3e8,card=dark?0xff534d5b:0xfff9f8fb,ink=dark?0xfff5effa:0xff3d3748,mod=dark?0xff443e4b:0xffd5d0da;
        rounded(g,base,0,0,W,H,0);g.setFont(new Font("SansSerif",Font.PLAIN,14));g.setColor(color(ink));
        center(g,"⋮",22,22);center(g,"Hello",94,22);center(g,"there",172,22);center(g,"you",250,22);
        rounded(g,mod,375,5,35,34,14);g.setFont(new Font("SansSerif",Font.BOLD,13));center(g,"♪",392,22);
        for(int i=0;i<keys.size();i++){
            Key k=keys.get(i);boolean action=k.label.equals("↵"),special=k.label.length()>1||"⌫⇧☺,.".contains(k.label);
            boolean pressed=holdingDelete&&k.label.equals("⌫");for(int j=0;j<TIME.length;j++)if(now>=TIME[j]&&now-TIME[j]<90&&k.label.equals(String.valueOf(KEY[j])))pressed=true;
            rounded(g,dark?0xff24212a:0xffcbc7d0,k.x,k.y+2,k.w,k.h,6);
            rounded(g,pressed?(dark?0xff8e6677:0xffefb7c8):action?(dark?0xff8d697d:0xffcaacc8):special?mod:card,k.x,k.y,k.w,k.h,6);
            g.setColor(color(ink));g.setFont(new Font("SansSerif",Font.PLAIN,k.label.length()>1?13:18));center(g,k.label.equals(" ")?"EN · ES":k.label,k.x+k.w/2,k.y+k.h/2);
        }
        rounded(g,dark?0xff827a85:0xffb8b2bc,W/2-34,H-6,68,3,2);
    }
    private static BufferedImage frame(BuddyMotion motion,BuddyArt.Kind kind,long time,boolean dark,boolean[] sent){
        float r=BuddyArt.restRadius(kind,48,44),hy=BuddyArt.restCenterY(kind,0,44,r);
        for(int i=0;i<TIME.length;i++)if(!sent[i]&&TIME[i]<=time){Key k=key(KEY[i]);motion.tapKey(kind,k.x+k.w/2,k.y+k.h*.5f,BuddyContact.Flat.markY(k.y,k.h,r),BuddyContact.Flat.halfWidth(k.w,k.h,r),HX,hy,r,TIME[i],43);sent[i]=true;}
        BufferedImage image=new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_INT_ARGB);Graphics2D g=image.createGraphics();g.scale(SCALE,SCALE);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);background(g,dark,time,false);
        BuddyRender surface=new BuddyRender(g);motion.drawKeyboard(surface,kind,0,0,W,H-10,43,HX-24,HX+24,HX,hy,r,time,true);g.dispose();return image;
    }
    private static final class HeldDesign {
        final BuddyMotion motion=new BuddyMotion();boolean began,released;long nextRepeat=460;
    }
    private static BufferedImage heldFrame(HeldDesign state,BuddyArt.Kind kind,long time,boolean dark){
        float r=BuddyArt.restRadius(kind,48,44),hy=BuddyArt.restCenterY(kind,0,44,r);
        Key k=key('⌫');float x=k.x+k.w*.5f,y=k.y+k.h*.5f,my=BuddyContact.Flat.markY(k.y,k.h,r),half=BuddyContact.Flat.halfWidth(k.w,k.h,r);
        if(!state.began&&time>=200){state.motion.beginDelete(kind,x,y,my,half,HX,hy,r,200,43);state.began=true;}
        while(state.nextRepeat<=time&&state.nextRepeat<1840){
            state.motion.repeatDelete(kind,x,y,my,half,HX,hy,r,state.nextRepeat,43);state.nextRepeat+=85;
        }
        if(!state.released&&time>=1840){state.motion.releaseDelete(1840);state.released=true;}
        BufferedImage im=new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_INT_ARGB);Graphics2D g=im.createGraphics();g.scale(SCALE,SCALE);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        background(g,dark,0,time>=200&&time<1840);
        state.motion.drawKeyboard(new BuddyRender(g),kind,0,0,W,H-10,43,HX-24,HX+24,HX,hy,r,time,true);
        g.dispose();return im;
    }
    private static void heldDesign(File output)throws Exception{
        long[] times={0,230,285,430,660,970,1240,1540,1760,1860,1930,2010};
        for(BuddyArt.Kind kind:BuddyArt.Kind.values()){
            BufferedImage sheet=new BufferedImage(4*(W+4),3*(H+24)+28,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=sheet.createGraphics();g.setColor(color(0xfff6f1ee));g.fillRect(0,0,sheet.getWidth(),sheet.getHeight());g.setFont(new Font("SansSerif",Font.BOLD,14));g.setColor(color(0xff302a3d));
            g.drawString(kind.name()+" / held Delete / decorative animation only, no text state or deletion count",8,19);
            HeldDesign state=new HeldDesign();
            for(int i=0;i<times.length;i++){
                int x=i%4*(W+4),y=28+i/4*(H+24);
                g.drawImage(heldFrame(state,kind,times[i],i>=8),x,y+20,W,H,null);g.setColor(color(0xff302a3d));g.drawString(times[i]+" ms",x+8,y+15);
            }
            g.dispose();ImageIO.write(sheet,"png",new File(output,kind.name().toLowerCase()+"-held-delete.png"));
        }
    }

    public static void main(String[] args)throws Exception {
        File output=new File(args[0]);output.mkdirs();if(args.length>1&&args[1].equals("delete")){heldDesign(output);return;}boolean all=args.length>1&&args[1].equals("frames");
        long[] samples={0,230,285,340,425,570,730,860,1115,1450,1810,2290,2470,2750,3460,4750};
        for(BuddyArt.Kind kind:BuddyArt.Kind.values()){
            BuddyMotion motion=new BuddyMotion();boolean[] sent=new boolean[TIME.length];
            BufferedImage sheet=new BufferedImage(4*(W+4),4*(H+24),BufferedImage.TYPE_INT_ARGB);Graphics2D sg=sheet.createGraphics();sg.setColor(color(0xfff6f1ee));sg.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
            sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);sg.setFont(new Font("SansSerif",Font.BOLD,14));
            for(int i=0;i<samples.length;i++){BufferedImage f=frame(motion,kind,samples[i],i>=12,sent);int x=(i%4)*(W+4),y=(i/4)*(H+24);sg.drawImage(f,x,y+20,W,H,null);sg.setColor(color(0xff302a3d));sg.drawString(kind.name()+" · "+samples[i]+"ms",x+8,y+15);}
            sg.dispose();ImageIO.write(sheet,"png",new File(output,kind.name().toLowerCase()+"-motion.png"));
            if(all){File dir=new File(output,kind.name().toLowerCase()+"-frames");dir.mkdirs();motion.clear();sent=new boolean[TIME.length];
                for(int i=0;i<155;i++)ImageIO.write(frame(motion,kind,i*1000L/30,false,sent),"png",new File(dir,String.format("%04d.png",i)));}
        }
    }
}
