import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyMotion;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Design-only material contrast sheet. The key caps and abstract background are
 * schematic; every mascot/key effect is the production vector and timeline. */
public final class BuddyMaterialFilm {
    private static final int W=390,H=304,SCALE=2;
    private static final float STRIP=43,HOME=321,PERCH=43,ROW=49,KEY=34;
    private static final String[] ROWS={"1234567890","qwertyuiop","asdfghjkl","zxcvbnm"};
    private static final long[] TIMES={160,295,430,530,640,760,875,980,1100,1220,1360,1480};
    private static final String[] TAPS={"h","e","l","l","o"," ","q","p","z","m"," ","⌫"};
    private static final int[] MATCH={0xff55afe4,0xff65c66f,0xffed7489,0xffccd7f3,0xffffca42,0xffb29ae6};
    private static final class State {final BuddyMotion motion=new BuddyMotion();int step=0;}
    private static Color c(int argb){return new Color(argb,true);}
    private static int mix(int a,int b,float t){
        int r=(int)((a>>>16&255)*(1-t)+(b>>>16&255)*t),g=(int)((a>>>8&255)*(1-t)+(b>>>8&255)*t),v=(int)((a&255)*(1-t)+(b&255)*t);
        return 0xff000000|r<<16|g<<8|v;
    }
    private static int alpha(int c,int a){return (a<<24)|(c&0xffffff);}
    private static void rounded(Graphics2D g,int col,float x,float y,float w,float h,float r){
        g.setColor(c(col));g.fill(new RoundRectangle2D.Float(x,y,w,h,2*r,2*r));
    }
    private static void label(Graphics2D g,String s,float x,float y,int size,int colour,boolean bold){
        g.setColor(c(colour));g.setFont(new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,size));FontMetrics m=g.getFontMetrics();
        g.drawString(s,x-m.stringWidth(s)/2f,y-m.getHeight()/2f+m.getAscent());
    }
    private static float[] key(String s){
        if(s.equals(" "))return new float[]{121,STRIP+4*ROW+3,164,45};
        if(s.equals("⌫"))return new float[]{W-46,STRIP+3*ROW+3,42,45};
        for(int row=0;row<ROWS.length;row++){
            int i=ROWS[row].indexOf(s);if(i>=0)return new float[]{(W-ROWS[row].length()*38.5f)/2+i*38.5f+2,STRIP+row*ROW+3,KEY,45};
        }
        throw new IllegalArgumentException(s);
    }
    private static boolean down(String s,long time){
        for(int i=0;i<TAPS.length;i++)if(TAPS[i].equals(s)&&time>=TIMES[i]&&time-TIMES[i]<=100)return true;return false;
    }
    private static void cap(Graphics2D g,float[] p,String s,int fill,int ink,int active,boolean pressed,boolean bare,boolean glass){
        if(!bare||pressed){
            if(!glass)rounded(g,0x29302a3d,p[0],p[1]+1.6f,p[2],p[3],7);
            rounded(g,pressed?active:fill,p[0],p[1],p[2],p[3],7);
            if(glass){g.setColor(c(0x49ffffff));g.setStroke(new BasicStroke(.9f));g.draw(new RoundRectangle2D.Float(p[0]+.5f,p[1]+.5f,p[2]-1,p[3]-1,13,13));}
        }
        label(g,s.equals(" ")?"EN · ES":s,p[0]+p[2]/2,p[1]+p[3]/2,s.length()>1?12:17,ink,false);
    }
    private static BufferedImage panel(BuddyArt.Kind kind,int material,State state,long time){
        int hue=MATCH[kind.ordinal()];boolean dark=material==1||material==3,glass=material>=2,bare=material==3;
        int base=material==0?0xffe6e2eb:dark?mix(0xff211d2b,hue,.16f):mix(hue,0xffe3e3ed,.53f);
        int ink=dark?0xfff9f4fc:0xff312c3c,fill=material==0?0xfffcf9fe:material==1?mix(base,0xff665878,.55f):alpha(dark?0xff766587:hue,glass?88:255);
        int active=dark?0xff86667d:mix(hue,0xfff2d6e8,.65f);
        float r=BuddyArt.restRadius(kind,PERCH,STRIP),hy=BuddyArt.restCenterY(kind,0,STRIP,r);
        while(state.step<TAPS.length&&TIMES[state.step]<=time){
            int i=state.step++;float[] p=key(TAPS[i]);state.motion.tapKey(kind,p[0]+p[2]/2,p[1]+p[3]/2,BuddyContact.Flat.markY(p[1],p[3],r),BuddyContact.Flat.halfWidth(p[2],p[3],r),HOME,hy,r,TIMES[i],STRIP);
        }
        BufferedImage im=new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_INT_ARGB);Graphics2D g=im.createGraphics();g.scale(SCALE,SCALE);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        if(material<2){rounded(g,base,0,0,W,H,0);}
        else{
            g.setPaint(new GradientPaint(0,0,c(mix(base,hue,dark?.22f:.30f)),W,H,c(mix(base,dark?0xff170f23:0xfff7f2eb,.67f))));g.fillRect(0,0,W,H);
            // Deliberately busy same-hue substitute, not a real keyboard theme or screenshot.
            for(int i=0;i<6;i++){
                float cx=(i*.215f*W+time*.009f)%W,cy=H*(.18f+(i%3)*.28f),rad=54+i%3*19;
                g.setPaint(new RadialGradientPaint(cx,cy,rad,new float[]{0,.58f,1},new Color[]{c(alpha(hue,dark?105:140)),c(alpha(hue,32)),c(alpha(hue,0))}));
                g.fill(new Ellipse2D.Float(cx-rad,cy-rad,2*rad,2*rad));
            }
        }
        label(g,"⋮",19,STRIP/2,18,ink,false);label(g,"Hello",82,STRIP/2,13,ink,false);label(g,"there",166,STRIP/2,13,ink,false);label(g,"you",246,STRIP/2,13,ink,false);
        rounded(g,alpha(dark?0xffa099b0:0xffc7bed0,96),W-43,5,39,33,15);label(g,"♪",W-23,STRIP/2,16,ink,true);
        for(String row:ROWS)for(int j=0;j<row.length();j++){
            String s=row.substring(j,j+1);cap(g,key(s),s,fill,ink,active,down(s,time),bare,glass);
        }
        cap(g,new float[]{4,STRIP+3*ROW+3,42,45},"⇧",fill,ink,active,false,bare,glass);
        cap(g,key("⌫"),"⌫",fill,ink,active,down("⌫",time),bare,glass);
        cap(g,new float[]{4,STRIP+4*ROW+3,44,45},"123",fill,ink,active,false,bare,glass);
        cap(g,new float[]{51,STRIP+4*ROW+3,34,45},"☺",fill,ink,active,false,bare,glass);
        cap(g,new float[]{88,STRIP+4*ROW+3,30,45},",",fill,ink,active,false,bare,glass);
        cap(g,key(" ")," ",fill,ink,active,down(" ",time),bare,glass);
        cap(g,new float[]{288,STRIP+4*ROW+3,36,45},".",fill,ink,active,false,bare,glass);
        cap(g,new float[]{327,STRIP+4*ROW+3,59,45},"↵",fill,ink,active,false,bare,glass);
        state.motion.drawKeyboard(new BuddyRender(g),kind,0,0,W,H,STRIP,HOME-PERCH/2,HOME+PERCH/2,HOME,hy,r,time,true);
        g.dispose();return im;
    }
    public static void main(String[] args)throws Exception{
        File output=new File(args[0]);output.mkdirs();String[] materials={"Light · clear caps","Dark · clear caps","Matched hue · glass","Matched hue · bare dark"};
        long[] times={0,230,485,1015,1550,2200};
        for(BuddyArt.Kind kind:BuddyArt.Kind.values()){
            BufferedImage sheet=new BufferedImage(W*3,(H+20)*materials.length*2+32,BufferedImage.TYPE_INT_RGB);
            Graphics2D g=sheet.createGraphics();g.setColor(c(0xfff6f1ee));g.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
            g.setColor(c(0xff302a3d));g.setFont(new Font("SansSerif",Font.BOLD,15));g.drawString(kind.name()+" · matching material contrast / shared art",8,22);
            for(int material=0;material<materials.length;material++){
                State state=new State();for(int i=0;i<times.length;i++){
                    int x=(i%3)*W,y=32+(material*2+i/3)*(H+20);
                    g.drawImage(panel(kind,material,state,times[i]),x,y+20,W,H,null);
                    g.setColor(c(0xff302a3d));g.setFont(new Font("SansSerif",Font.BOLD,12));g.drawString(materials[material]+" · "+times[i]+" ms",x+8,y+15);
                }
            }
            g.dispose();ImageIO.write(sheet,"png",new File(output,kind.name().toLowerCase()+"-materials.png"));
        }
    }
}
