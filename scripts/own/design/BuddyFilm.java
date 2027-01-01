import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyMotion;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;
import java.io.BufferedOutputStream;

/** A synthetic local typing sequence for visual design. Only BuddyArt/BuddyMotion draw the production companions;
 * the neutral key backdrop is schematic, not a physical Android screenshot or an input test. */
public final class BuddyFilm {
    private static final int W=416,H=310, SCALE=2;
    private static final float HX=350;
    private record Sequence(long[] times,char[] keys){}
    private static final Sequence NORMAL=new Sequence(new long[]{210,390,535,675,820,1035,1200,1385,1580,1760,1970,2235},
        new char[]{'h','e','l','l','o',' ','d','o',' ','y','u','⌫'});
    // Deliberately fast, alternating far/near and repeated physical caps: an
    // expressive challenge for the actual companion stage, never real editor input.
    private static final Sequence BURST=new Sequence(new long[]{180,245,310,385,460,525,590,655,720,785,850,915,980,1045,1110},
        new char[]{'q','p','z','m','e','l','l','l','l','a','o','⌫','i','q',' '});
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
    private static void background(Graphics2D g,boolean dark,long now,boolean holdingDelete,Sequence sequence){
        int base=dark?0xff302d37:0xffe6e3e8,card=dark?0xff534d5b:0xfff9f8fb,ink=dark?0xfff5effa:0xff3d3748,mod=dark?0xff443e4b:0xffd5d0da;
        rounded(g,base,0,0,W,H,0);g.setFont(new Font("SansSerif",Font.PLAIN,14));g.setColor(color(ink));
        center(g,"⋮",22,22);center(g,"Hello",94,22);center(g,"there",172,22);center(g,"you",250,22);
        rounded(g,mod,375,5,35,34,14);g.setFont(new Font("SansSerif",Font.BOLD,13));center(g,"♪",392,22);
        for(int i=0;i<keys.size();i++){
            Key k=keys.get(i);boolean action=k.label.equals("↵"),special=k.label.length()>1||"⌫⇧☺,.".contains(k.label);
            boolean pressed=holdingDelete&&k.label.equals("⌫");for(int j=0;j<sequence.times().length;j++)if(now>=sequence.times()[j]&&now-sequence.times()[j]<90&&k.label.equals(String.valueOf(sequence.keys()[j])))pressed=true;
            rounded(g,dark?0xff24212a:0xffcbc7d0,k.x,k.y+2,k.w,k.h,6);
            rounded(g,pressed?(dark?0xff8e6677:0xffefb7c8):action?(dark?0xff8d697d:0xffcaacc8):special?mod:card,k.x,k.y,k.w,k.h,6);
            g.setColor(color(ink));g.setFont(new Font("SansSerif",Font.PLAIN,k.label.length()>1?13:18));center(g,k.label.equals(" ")?"EN · ES":k.label,k.x+k.w/2,k.y+k.h/2);
        }
        rounded(g,dark?0xff827a85:0xffb8b2bc,W/2-34,H-6,68,3,2);
    }
    private static BufferedImage frame(BuddyMotion motion,BuddyArt.Kind kind,long time,boolean dark,boolean[] sent,Sequence sequence,int scale){
        float r=BuddyArt.restRadius(kind,48,44),hy=BuddyArt.restCenterY(kind,0,44,r);
        for(int i=0;i<sequence.times().length;i++)if(!sent[i]&&sequence.times()[i]<=time){Key k=key(sequence.keys()[i]);motion.tapKey(kind,k.x+k.w/2,k.y+k.h*.5f,BuddyContact.Flat.markY(k.y,k.h,r),BuddyContact.Flat.halfWidth(k.w,k.h,r),HX,hy,r,sequence.times()[i],43);sent[i]=true;}
        BufferedImage image=new BufferedImage(W*scale,H*scale,BufferedImage.TYPE_INT_ARGB);Graphics2D g=image.createGraphics();g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);background(g,dark,time,false,sequence);
        BuddyRender surface=new BuddyRender(g);motion.drawKeyboard(surface,kind,0,0,W,H-10,43,HX-24,HX+24,HX,hy,r,time,true);g.dispose();return image;
    }
    private static final class HeldDesign {
        final BuddyMotion motion=new BuddyMotion();boolean began,released;long nextRepeat=460;
    }
    private static BufferedImage heldFrame(HeldDesign state,BuddyArt.Kind kind,long time,boolean dark,int scale){
        float r=BuddyArt.restRadius(kind,48,44),hy=BuddyArt.restCenterY(kind,0,44,r);
        Key k=key('⌫');float x=k.x+k.w*.5f,y=k.y+k.h*.5f,my=BuddyContact.Flat.markY(k.y,k.h,r),half=BuddyContact.Flat.halfWidth(k.w,k.h,r);
        if(!state.began&&time>=200){state.motion.beginDelete(kind,x,y,my,half,HX,hy,r,200,43);state.began=true;}
        while(state.nextRepeat<=time&&state.nextRepeat<1840){
            state.motion.repeatDelete(kind,x,y,my,half,HX,hy,r,state.nextRepeat,43);state.nextRepeat+=85;
        }
        if(!state.released&&time>=1840){state.motion.releaseDelete(1840);state.released=true;}
        BufferedImage im=new BufferedImage(W*scale,H*scale,BufferedImage.TYPE_INT_ARGB);Graphics2D g=im.createGraphics();g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        background(g,dark,0,time>=200&&time<1840,NORMAL);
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
                g.drawImage(heldFrame(state,kind,times[i],i>=8,SCALE),x,y+20,W,H,null);g.setColor(color(0xff302a3d));g.drawString(times[i]+" ms",x+8,y+15);
            }
            g.dispose();ImageIO.write(sheet,"png",new File(output,kind.name().toLowerCase()+"-held-delete.png"));
        }
    }

    private static void writeRgb(BufferedOutputStream stream,BufferedImage im,int[] pixels,byte[] line)throws Exception{
        for(int y=0;y<im.getHeight();y++){
            im.getRGB(0,y,im.getWidth(),1,pixels,0,im.getWidth());
            for(int x=0;x<pixels.length;x++){int value=pixels[x];line[x*3]=(byte)(value>>>16);line[x*3+1]=(byte)(value>>>8);line[x*3+2]=(byte)value;}
            stream.write(line);
        }
    }
    private static final int GRID_W=W*3, GRID_H=(H+26)*2+38;
    private static final String[] NAMES={"Ripple","Hops","Coral","Nimbus","Pollen","Glimmer"};
    private static final String[] PHASES={"A natural phrase · every reaction follows a physical cap", "A rapid burst · alternating and repeated keys", "Held Delete · one attached Coral arm, no editing changes"};
    private static final long[] PHASE_MS={5100,3600,2400};
    private static void movie()throws Exception{
        BufferedOutputStream stream=new BufferedOutputStream(System.out,256*1024);int[] pixels=new int[GRID_W];byte[] line=new byte[GRID_W*3];
        BuddyArt.Kind[] kinds=BuddyArt.Kind.values();
        for(int phase=0;phase<PHASE_MS.length;phase++){
            BuddyMotion[] motions=new BuddyMotion[6];HeldDesign[] held=new HeldDesign[6];boolean[][] sent=new boolean[6][];
            Sequence seq=phase==1?BURST:NORMAL;
            for(int i=0;i<6;i++){motions[i]=new BuddyMotion();held[i]=new HeldDesign();sent[i]=new boolean[seq.times().length];}
            for(int f=0;f<PHASE_MS[phase]*30/1000;f++){
                long now=f*1000L/30;boolean dark=phase==1;
                BufferedImage grid=new BufferedImage(GRID_W,GRID_H,BufferedImage.TYPE_INT_RGB);Graphics2D g=grid.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(color(dark?0xff211d26:0xfff7f3f5));g.fillRect(0,0,GRID_W,GRID_H);
                g.setFont(new Font("SansSerif",Font.BOLD,19));g.setColor(color(dark?0xffeee6f6:0xff372f3e));g.drawString(PHASES[phase],13,27);
                for(int i=0;i<6;i++){
                    int x=(i%3)*W,y=38+(i/3)*(H+26);
                    g.setFont(new Font("SansSerif",Font.BOLD,15));g.setColor(color(dark?0xffeee6f6:0xff372f3e));g.drawString(NAMES[i],x+10,y+19);
                    BufferedImage pic=phase==2?heldFrame(held[i],kinds[i],now,dark,1):frame(motions[i],kinds[i],now,dark,sent[i],seq,1);
                    g.drawImage(pic,x,y+26,null);
                }
                g.dispose();writeRgb(stream,grid,pixels,line);
            }
        }
        stream.flush();
    }
    private static void burstSheet(File output)throws Exception{
        long[] times={220,245,260,276,293,310,326,343,360,376,392,410,426,443,460,476};
        for(BuddyArt.Kind kind:new BuddyArt.Kind[]{BuddyArt.Kind.HOPS,BuddyArt.Kind.CORAL,BuddyArt.Kind.RIPPLE}){
            BuddyMotion motion=new BuddyMotion();boolean[] sent=new boolean[BURST.times().length];
            BufferedImage sheet=new BufferedImage(4*W,4*(H+24),BufferedImage.TYPE_INT_RGB);Graphics2D g=sheet.createGraphics();g.setColor(color(0xfff7f3f5));g.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
            g.setFont(new Font("SansSerif",Font.BOLD,14));g.setColor(color(0xff372f3e));
            for(int i=0;i<times.length;i++){int x=i%4*W,y=i/4*(H+24);g.drawString(kind.name()+" · "+times[i]+" ms",x+8,y+18);g.drawImage(frame(motion,kind,times[i],false,sent,BURST,1),x,y+24,null);}
            g.dispose();ImageIO.write(sheet,"png",new File(output,kind.name().toLowerCase()+"-rapid-motion.png"));
        }
    }
    public static void main(String[] args)throws Exception {
        if(args[0].equals("stream")){movie();return;}
        File output=new File(args[0]);output.mkdirs();if(args.length>1&&args[1].equals("delete")){heldDesign(output);return;}if(args.length>1&&args[1].equals("burst")){burstSheet(output);return;}boolean all=args.length>1&&args[1].equals("frames");
        long[] samples={0,230,285,340,425,570,730,860,1115,1450,1810,2290,2470,2750,3460,4750};
        for(BuddyArt.Kind kind:BuddyArt.Kind.values()){
            BuddyMotion motion=new BuddyMotion();boolean[] sent=new boolean[NORMAL.times().length];
            BufferedImage sheet=new BufferedImage(4*(W+4),4*(H+24),BufferedImage.TYPE_INT_ARGB);Graphics2D sg=sheet.createGraphics();sg.setColor(color(0xfff6f1ee));sg.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
            sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);sg.setFont(new Font("SansSerif",Font.BOLD,14));
            for(int i=0;i<samples.length;i++){BufferedImage f=frame(motion,kind,samples[i],i>=12,sent,NORMAL,SCALE);int x=(i%4)*(W+4),y=(i/4)*(H+24);sg.drawImage(f,x,y+20,W,H,null);sg.setColor(color(0xff302a3d));sg.drawString(kind.name()+" · "+samples[i]+"ms",x+8,y+15);}
            sg.dispose();ImageIO.write(sheet,"png",new File(output,kind.name().toLowerCase()+"-motion.png"));
            if(all){File dir=new File(output,kind.name().toLowerCase()+"-frames");dir.mkdirs();motion.clear();sent=new boolean[NORMAL.times().length];
                for(int i=0;i<155;i++)ImageIO.write(frame(motion,kind,i*1000L/30,false,sent,NORMAL,SCALE),"png",new File(dir,String.format("%04d.png",i)));}
        }
    }
}
