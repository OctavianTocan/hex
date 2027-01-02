import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyMotion;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/** Design-only viewports: normal, one-handed, split fold and short landscape.
 * Actual production artwork, timing and protected-perch clip; schematic key caps. */
public final class BuddyViewportFilm {
    private static final class Cap {
        final String text;final float x,y,w,h;
        Cap(String text,float x,float y,float w,float h){this.text=text;this.x=x;this.y=y;this.w=w;this.h=h;}
    }
    private static final class Layout {
        final String name;final int width,height,left,right,strip;final boolean split,bare,leadingMic;
        final float cellWidth,cellLeft,cellRight,homeX,keysTop;
        final List<Cap> caps=new ArrayList<>();
        Layout(String name,int width,int height,int left,int right,int strip,boolean split,boolean bare,boolean leadingMic,boolean digits){
            this.name=name;this.width=width;this.height=height;this.left=left;this.right=right;this.strip=strip;
            this.split=split;this.bare=bare;this.leadingMic=leadingMic;keysTop=strip;
            cellWidth=strip<=36?36:right-left>=380?48:right-left>=320?44:34;
            float mic=strip<=36?42:48;
            cellRight=right-(leadingMic?4:mic+4);cellLeft=cellRight-cellWidth;homeX=(cellLeft+cellRight)*.5f;
            int rows=digits?5:4;float pitchY=(height-strip-5f)/rows;
            String[] lines=digits?new String[]{"1234567890","qwertyuiop","asdfghjkl","zxcvbnm"}:new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"};
            float gap=3,splitGap=split?(right-left)*.165f:0;
            float pitch=(right-left-10f-splitGap)/10f;
            for(int j=0;j<lines.length;j++){
                String line=lines[j];float offset=(10-line.length())*.5f;
                for(int i=0;i<line.length();i++){
                    float at=offset+i;float x=left+5+at*pitch+(split&&at>=5?splitGap:0);
                    caps.add(new Cap(line.substring(i,i+1),x+gap/2,strip+j*pitchY+gap,pitch-gap,pitchY-gap*1.6f));
                }
            }
            float bottom=strip+lines.length*pitchY;float inner=right-left-10;
            caps.add(new Cap("123",left+5,bottom+gap,pitch*1.3f-gap,pitchY-gap*1.6f));
            caps.add(new Cap("☺",left+5+pitch*1.3f,bottom+gap,pitch-gap,pitchY-gap*1.6f));
            if(split){
                caps.add(new Cap("EN",left+5+pitch*2.3f,bottom+gap,pitch*2.64f-gap,pitchY-gap*1.6f));
                caps.add(new Cap("ES",right-5-pitch*3.94f,bottom+gap,pitch*2.62f-gap,pitchY-gap*1.6f));
            }else caps.add(new Cap("SPACE",left+5+pitch*2.3f,bottom+gap,inner-pitch*3.7f-gap,pitchY-gap*1.6f));
            caps.add(new Cap("⌫",right-5-pitch*1.33f,bottom+gap,pitch*1.33f-gap,pitchY-gap*1.6f));
        }
        Cap target(String s){
            if(s.equals("SPACE")&&split)s="EN";
            for(Cap k:caps)if(k.text.equals(s))return k;
            throw new IllegalArgumentException(s);
        }
    }
    private static final String[] KEYS={"h","e","l","l","o","SPACE","q","p","z","m","⌫","e","r","t","y","u","i","o","p","SPACE","⌫"};
    private static final long[] TIMES={200,390,540,680,820,1035,1215,1330,1430,1520,1630,1730,1810,1890,1970,2050,2130,2210,2290,2410,2540};
    private static int rgba(int color){return 0xff000000|color;}
    private static Color c(int argb){return new Color(argb,true);}
    private static void rounded(Graphics2D g,int col,float x,float y,float w,float h,float r){
        g.setColor(c(col));g.fill(new RoundRectangle2D.Float(x,y,w,h,r*2,r*2));
    }
    private static void center(Graphics2D g,String s,float x,float y,int size,int colour){
        g.setColor(c(colour));g.setFont(new Font("SansSerif",Font.PLAIN,size));FontMetrics m=g.getFontMetrics();
        g.drawString(s,x-m.stringWidth(s)/2f,y-m.getHeight()/2f+m.getAscent());
    }
    private static BufferedImage render(Layout l,BuddyArt.Kind kind,long now,BuddyMotion motion,boolean[] sent,boolean dark,boolean animate,int scale){
        int background=dark?0xff302a37:0xffe6e2eb,caps=dark?0xff544b5c:0xfffcf9fe,quiet=dark?0xfff0e7f7:0xff463d4c,pressed=dark?0xff805f7d:0xffe9b9cf;
        float r=BuddyArt.restRadius(kind,l.cellWidth,l.strip),hy=BuddyArt.restCenterY(kind,0,l.strip,r);
        for(int i=0;i<KEYS.length;i++)if(!sent[i]&&TIMES[i]<=now){
            Cap k=l.target(KEYS[i]);motion.tapKey(kind,k.x+k.w*.5f,k.y+k.h*.5f,BuddyContact.Flat.markY(k.y,k.h,r),BuddyContact.Flat.halfWidth(k.w,k.h,r),l.homeX,hy,r,TIMES[i],l.keysTop);sent[i]=true;
        }
        BufferedImage im=new BufferedImage(l.width*scale,l.height*scale,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=im.createGraphics();g.scale(scale,scale);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        rounded(g,dark?0xff211d24:0xfff5f2f7,0,0,l.width,l.height,0);rounded(g,background,l.left,0,l.right-l.left,l.height,16);
        float start=l.left+(l.leadingMic?53:4);
        float words=l.cellLeft-start;
        for(int i=0;i<3;i++)center(g,new String[]{"Hello","there","you"}[i],start+words*(i+.5f)/3,l.strip*.5f,Math.min(14,(int)(words*.075f)),quiet);
        float mic=l.leadingMic?l.left+4:l.right-48;
        rounded(g,dark?0xff443d4c:0xffd6d0dc,mic,5,43,l.strip-10,15);center(g,"♪",mic+21,l.strip*.5f,16,quiet);
        for(Cap k:l.caps){
            boolean down=false;
            for(int i=0;i<KEYS.length;i++)if(now>=TIMES[i]&&now-TIMES[i]<105&&l.target(KEYS[i])==k)down=true;
            if(!l.bare||down)rounded(g,down?pressed:caps,k.x,k.y,k.w,k.h,Math.min(8,k.h*.24f));
            center(g,k.text.equals("SPACE")?"EN · ES":k.text,k.x+k.w*.5f,k.y+k.h*.5f,Math.max(11,Math.min(18,(int)(k.h*.46f))),quiet);
        }
        if(l.left>0)center(g,"‹",l.left*.5f,l.height*.50f,28,quiet);
        if(l.split)rounded(g,dark?0xff3d3645:0xffddd7e2,l.width*.5f-12,l.height*.50f-1,24,2,1);
        motion.drawKeyboard(new BuddyRender(g),kind,l.left,0,l.right,l.height-3,l.keysTop,l.cellLeft,l.cellRight,l.homeX,hy,r,now,animate);
        g.dispose();return im;
    }
    public static void main(String[] args)throws Exception{
        File out=new File(args[0]);out.mkdirs();
        Layout[] layouts={
            new Layout("Regular · 390dp",390,308,0,390,44,false,false,false,true),
            new Layout("Right-hand · 300dp usable",420,308,120,420,44,false,false,true,true),
            new Layout("Fold · split 720dp",720,305,0,720,44,true,false,false,true),
            new Layout("Landscape · bare keys",760,210,0,760,34,false,true,true,false)
        };
        long[] times={0,230,285,420,715,1110,1840,2120,2590,3050,4600,5500};
        BuddyArt.Kind[] kinds={BuddyArt.Kind.CORAL,BuddyArt.Kind.HOPS,BuddyArt.Kind.POLLEN,BuddyArt.Kind.NIMBUS,BuddyArt.Kind.RIPPLE,BuddyArt.Kind.GLIMMER};
        for(Layout l:layouts){
            for(BuddyArt.Kind kind:kinds){
                if(args.length>1&&!kind.name().equalsIgnoreCase(args[1]))continue;
                int tileW=l.width,tileH=l.height+24;BufferedImage sheet=new BufferedImage(tileW*3,tileH*4+32,BufferedImage.TYPE_INT_ARGB);
                Graphics2D sg=sheet.createGraphics();sg.setColor(c(0xfff5f1ee));sg.fillRect(0,0,sheet.getWidth(),sheet.getHeight());sg.setFont(new Font("SansSerif",Font.BOLD,15));sg.setColor(c(0xff302a38));
                sg.drawString(l.name+" / "+kind.name()+" / shared production stage",12,22);
                BuddyMotion stage=new BuddyMotion();boolean[] sent=new boolean[TIMES.length];
                for(int i=0;i<times.length;i++){
                    int x=i%3*tileW,y=32+i/3*tileH;
                    sg.drawImage(render(l,kind,times[i],stage,sent,i>=6,true,2),x,y+24,l.width,l.height,null);
                    sg.setColor(c(0xff302a38));sg.drawString(times[i]+" ms",x+8,y+18);
                }
                sg.dispose();ImageIO.write(sheet,"png",new File(out,l.name.substring(0,l.name.indexOf(' ')).toLowerCase()+"-"+kind.name().toLowerCase()+".png"));
            }
        }
        // Real reduced-motion rendering is a still portrait, not a lingering footprint.
        Layout l=layouts[0];BuddyMotion stage=new BuddyMotion();
        BufferedImage still=render(l,BuddyArt.Kind.CORAL,2200,stage,new boolean[TIMES.length],false,false,2);
        ImageIO.write(still,"png",new File(out,"reduced-motion-art.png"));
    }
}
