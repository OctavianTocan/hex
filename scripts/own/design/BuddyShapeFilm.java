import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyMotion;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** A short visual study of lower-key marks on tapered/rounded/short caps. The
 * backdrop is schematic; the actual shared contact policy and art do the work. */
public final class BuddyShapeFilm {
    private static final int W=310,H=176,SCALE=2;
    private static final float STRIP=39,HOME=264,PERCH=38;
    private static final long[] TIMES={150,275,400,530,650,760,880,1000};
    private static final int[] KEYS={2,0,0,0,1,1,2,2};
    private static Color c(int argb){return new Color(argb,true);}
    private static void label(Graphics2D g,String s,float x,float y,int size,int colour){
        g.setColor(c(colour));g.setFont(new Font("SansSerif",Font.PLAIN,size));FontMetrics m=g.getFontMetrics();
        g.drawString(s,x-m.stringWidth(s)/2f,y-m.getHeight()/2f+m.getAscent());
    }
    private static Shape shape(BuddyContact form,float x,float y,float w,float h){
        if(form==BuddyContact.Round||form==BuddyContact.Space)return new RoundRectangle2D.Float(x,y,w,h,Math.min(w,h),Math.min(w,h));
        if(form==BuddyContact.Flat)return new RoundRectangle2D.Float(x,y,w,h,9,9);
        Path2D.Float p=new Path2D.Float();float point=h*(form==BuddyContact.Honey?.25f:.37f);
        p.moveTo(x+w/2,y);p.lineTo(x+w,y+point);p.lineTo(x+w,y+h-point);p.lineTo(x+w/2,y+h);p.lineTo(x,y+h-point);p.lineTo(x,y+point);p.closePath();return p;
    }
    private static BufferedImage panel(BuddyArt.Kind kind,BuddyContact form,float height,long time,BuddyMotion stage,int[] step,boolean dark){
        int base=dark?0xff2e2933:0xffe6e2eb,caps=dark?0xff51495a:0xfffdfaff,ink=dark?0xfff1e8f4:0xff3f3647,down=dark?0xff8e647b:0xffecb9ca;
        float[] x={31,125,219},w={38,61,44},y={61,90,54};
        float radius=BuddyArt.restRadius(kind,PERCH,STRIP),hy=BuddyArt.restCenterY(kind,0,STRIP,radius);
        while(step[0]<TIMES.length&&TIMES[step[0]]<=time){int i=step[0]++,k=KEYS[i];
            stage.tapKey(kind,x[k]+w[k]/2,y[k]+height/2,form.markY(y[k],height,radius),form.halfWidth(w[k],height,radius),HOME,hy,radius,TIMES[i],STRIP);}
        BufferedImage im=new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=im.createGraphics();g.scale(SCALE,SCALE);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(c(base));g.fillRect(0,0,W,H);label(g,"Hello",67,STRIP/2,13,ink);label(g,"there",150,STRIP/2,13,ink);label(g,"♪",300,STRIP/2,16,ink);
        for(int k=0;k<3;k++){
            boolean pressed=false;for(int i=0;i<TIMES.length;i++)if(KEYS[i]==k&&time>=TIMES[i]&&time-TIMES[i]<105)pressed=true;
            g.setColor(c(pressed?down:caps));g.fill(shape(form,x[k],y[k],w[k],height));label(g,""+(char)('a'+k),x[k]+w[k]/2,y[k]+height/2,17,ink);
        }
        stage.drawKeyboard(new BuddyRender(g),kind,0,0,W,H,STRIP,HOME-PERCH/2,HOME+PERCH/2,HOME,hy,radius,time,true);
        g.dispose();return im;
    }
    public static void main(String[] args)throws Exception{
        File output=new File(args[0]);output.mkdirs();BuddyContact[] forms={BuddyContact.Flat,BuddyContact.Round,BuddyContact.Facet,BuddyContact.Honey};
        long[] times={0,220,710,1120,1850};
        for(BuddyArt.Kind kind:BuddyArt.Kind.values()){
            int tw=W,th=H+20;BufferedImage sheet=new BufferedImage(tw*times.length,th*forms.length+32,BufferedImage.TYPE_INT_RGB);
            Graphics2D g=sheet.createGraphics();g.setColor(c(0xfff6f1ee));g.fillRect(0,0,sheet.getWidth(),sheet.getHeight());g.setFont(new Font("SansSerif",Font.BOLD,15));g.setColor(c(0xff302a3d));
            g.drawString(kind.name()+" · cap-shape contact / same production timeline",8,22);
            for(int j=0;j<forms.length;j++){
                BuddyMotion stage=new BuddyMotion();int[] step={0};float height=j%2==0?44:30;
                for(int i=0;i<times.length;i++){
                    int x=i*tw,y=32+j*th;g.drawImage(panel(kind,forms[j],height,times[i],stage,step,j%2==1),x,y+20,W,H,null);
                    g.setColor(c(0xff302a3d));g.setFont(new Font("SansSerif",Font.BOLD,12));g.drawString(forms[j]+" · "+(int)height+"dp · "+times[i]+"ms",x+8,y+15);
                }
            }
            g.dispose();ImageIO.write(sheet,"png",new File(output,kind.name().toLowerCase()+"-shapes.png"));
        }
    }
}
