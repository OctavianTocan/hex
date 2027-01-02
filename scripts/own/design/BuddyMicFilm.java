import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyMicArt;

/** Actual shared microphone art at normal rail size and enlarged for inspection. No second design. */
public final class BuddyMicFilm {
    private static void text(Graphics2D g,String label,int x,int y,int c,int size){
        g.setColor(new Color(c,true));g.setFont(new Font("SansSerif",Font.PLAIN,size));g.drawString(label,x,y);
    }
    public static void main(String[] args)throws Exception {
        File output=new File(args[0]);
        BufferedImage im=new BufferedImage(1120,688,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=im.createGraphics();BuddyRender surface=new BuddyRender(g);BuddyMicArt mic=new BuddyMicArt();
        g.setColor(new Color(0xfff8f6f7,true));g.fillRect(0,0,1120,688);
        text(g,"H4X / shared mic art · 38 px and 76 px",22,27,0xff26242c,18);
        String[] phase={"REST","TYPING","LISTENING","BLINK"};
        for(int i=0;i<6;i++){
            BuddyArt.Kind kind=BuddyArt.Kind.values()[i];int x=22+(i%3)*362,y=50+(i/3)*310;
            text(g,kind.name(),x+12,y+22,0xff26242c,15);
            for(int t=0;t<2;t++){
                int bg=t==0?0xffefe9e9:0xff302a42,ink=t==0?0xff32273d:0xfff5efff,yy=y+36+t*126;
                g.setComposite(AlphaComposite.SrcOver);g.setColor(new Color(bg,true));g.fillRoundRect(x,yy,342,120,18,18);
                for(int p=0;p<4;p++){
                    int cx=x+45+p*84;float energy=p==1?1f:p==2?.66f:0f;
                    mic.draw(surface,kind,cx,yy+40,76,ink,bg,p==2,energy,p==3?.88f:0f,.30f);
                    mic.draw(surface,kind,cx,yy+93,38,ink,bg,p==2,energy,p==3?.88f:0f,.30f);
                    text(g,phase[p],cx-24,yy+117,ink,9);
                }
            }
        }
        g.dispose();ImageIO.write(im,"png",output);
    }
}
