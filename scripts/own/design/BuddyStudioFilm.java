import ly.anoma.hex.own.BuddyArt;
import ly.anoma.hex.own.BuddyContact;
import ly.anoma.hex.own.BuddyHabitat;
import ly.anoma.hex.own.BuddyMotion;
import ly.anoma.hex.own.BuddyGalleryAwakenings;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.File;
import javax.imageio.ImageIO;

/** Local silent film of coordinated gallery selection and full keyboard preview. The UI
 * shell is a schematic settings layout; every companion pose/effect uses production code. */
public final class BuddyStudioFilm {
    private static final int W=390,H=824,SCALE=2;
    private static final long SCENE=BuddyHabitat.DURATION,REST=1650;
    private static final String[] NAMES={"Ripple","Hops","Coral","Nimbus","Pollen","Glimmer"};
    private static final String[] DESC={"A glossy water bead and little ripples","A quick tongue flick and lily pads","Curling arms and little ink blooms","Lightning and blue raindrops","Flies to keys and leaves honey grains","A spectral trail, then a tiny star"};
    private static final int[] TINT={0xff70d4ee,0xff88d6a5,0xfff4a19c,0xffc7d4ee,0xffffce64,0xffc7b3ff};
    private static final int[] SHADE={0xff347caf,0xff398754,0xffaa4d56,0xff6873a2,0xff976323,0xff7963bc};
    private static final long[] TIME={940,1145,1350,1555,1760,1965,2170};
    private static final char[] KEY={'h','e','l','l','o',' ','⌫'};
    private static final float KEY_W=33.9f,KEY_H=40f,PITCH=37f,ROW=45f;
    private static final float KX=10,KY=85,KW=370,KH=279,STRIP=40f,PERCH_W=44f,MIC_W=42f,PERCH_X=KW-MIC_W-PERCH_W*.5f-3f;
    private static final String[] ROWS={"1234567890","qwertyuiop","asdfghjkl","zxcvbnm"};
    private static final BuddyArt.Kind[] KINDS=BuddyArt.Kind.values();
    private static final class State {
        final BuddyHabitat[] gallery=new BuddyHabitat[6];
        final BuddyMotion keyboard=new BuddyMotion();
        final boolean[] tapped=new boolean[TIME.length];
        boolean deleteReleased;long nextRepeat;
        int selected=-1;
        final BuddyGalleryAwakenings awakenings=new BuddyGalleryAwakenings();
        State(){for(int i=0;i<6;i++)gallery[i]=new BuddyHabitat();}
        void choose(int i,long now){if(i==selected)return;selected=i;awakenings.choose(i<0?null:KINDS[i],now);keyboard.clear();java.util.Arrays.fill(tapped,false);deleteReleased=false;nextRepeat=TIME[TIME.length-1]+260L;}
    }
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
    private static void center(Graphics2D g,String s,float x,float y,int size,int colour,boolean bold){
        g.setFont(new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,size));g.setColor(c(colour));FontMetrics m=g.getFontMetrics();
        g.drawString(s,x-m.stringWidth(s)/2f,y-m.getHeight()/2f+m.getAscent());
    }
    private static float[] key(char key){
        if(key==' ')return new float[]{116,STRIP+4*ROW+4,176,KEY_H};
        if(key=='⌫')return new float[]{KW-49,STRIP+3*ROW+4,43,KEY_H};
        for(int r=0;r<ROWS.length;r++){
            int i=ROWS[r].indexOf(key);if(i>=0)return new float[]{(KW-ROWS[r].length()*PITCH)/2+i*PITCH+1.6f,STRIP+r*ROW+4,KEY_W,KEY_H};
        }
        throw new IllegalArgumentException();
    }
    private static boolean down(char key,long time){for(int i=0;i<TIME.length;i++)if(KEY[i]==key&&time>=TIME[i]&&time-TIME[i]<(key=='⌫'?BuddyHabitat.PREVIEW_DELETE_HOLD_MS:145))return true;return false;}
    private static void cap(Graphics2D g,float[] p,String label,boolean down,int key,int pressed,int ink){
        rounded(g,down?pressed:key,p[0],p[1],p[2],p[3],7);
        center(g,label,p[0]+p[2]/2,p[1]+p[3]/2,label.length()>1?12:17,ink,false);
    }
    private static void keyboard(Graphics2D outer,State state,long time,boolean dark){
        Graphics2D g=(Graphics2D)outer.create();g.translate(KX,KY);
        int base=dark?0xff322e39:0xffe6e2eb,key=dark?0xff514b58:0xfffefbff,ink=dark?0xfff7f1fa:0xff3d3748,pressed=dark?0xff8e6677:0xffefb7c8;
        rounded(g,base,0,0,KW,KH,17);
        center(g,"⋮",22,STRIP/2,16,ink,false);
        boolean quiet=state.selected<0;
        center(g,"Hello",quiet?84:75,STRIP/2,13,ink,false);center(g,"there",quiet?180:155,STRIP/2,13,ink,false);center(g,"you",quiet?276:235,STRIP/2,13,ink,false);
        rounded(g,dark?0xff47404e:0xffd5d0da,KW-MIC_W-3,5,MIC_W-2,30,15);
        center(g,"♪",KW-MIC_W*.5f-3,STRIP/2,16,ink,true);
        for(String row:ROWS)for(char letter:row.toCharArray())cap(g,key(letter),String.valueOf(letter),!quiet&&down(letter,time),key,pressed,ink);
        cap(g,new float[]{5,STRIP+3*ROW+4,43,KEY_H},"⇧",false,key,pressed,ink);
        cap(g,key('⌫'),"⌫",!quiet&&down('⌫',time),key,pressed,ink);
        cap(g,new float[]{5,STRIP+4*ROW+4,46,KEY_H},"123",false,key,pressed,ink);
        cap(g,new float[]{55,STRIP+4*ROW+4,27,KEY_H},"☺",false,key,pressed,ink);
        cap(g,new float[]{86,STRIP+4*ROW+4,26,KEY_H},",",false,key,pressed,ink);
        cap(g,key(' '),"EN · ES",!quiet&&down(' ',time),key,pressed,ink);
        cap(g,new float[]{296,STRIP+4*ROW+4,28,KEY_H},".",false,key,pressed,ink);
        cap(g,new float[]{328,STRIP+4*ROW+4,37,KEY_H},"↵",false,key,pressed,ink);
        if(quiet){g.dispose();return;}
        BuddyArt.Kind kind=KINDS[state.selected];float r=BuddyArt.restRadius(kind,PERCH_W,STRIP),hy=BuddyArt.restCenterY(kind,0,STRIP,r);
        for(int i=0;i<TIME.length;i++)if(!state.tapped[i]&&TIME[i]<=time){
            float[] p=key(KEY[i]);float x=p[0]+p[2]/2,y=p[1]+p[3]/2,my=BuddyContact.Flat.markY(p[1],p[3],r),room=BuddyContact.Flat.halfWidth(p[2],p[3],r);
            if(KEY[i]=='⌫')state.keyboard.beginDelete(kind,x,y,my,room,PERCH_X,hy,r,TIME[i],STRIP);
            else state.keyboard.tapKey(kind,x,y,my,room,PERCH_X,hy,r,TIME[i],STRIP);
            state.tapped[i]=true;
        }
        long release=TIME[TIME.length-1]+BuddyHabitat.PREVIEW_DELETE_HOLD_MS;
        if(state.tapped[TIME.length-1]&&!state.deleteReleased){
            float[] p=key('⌫');float x=p[0]+p[2]/2,y=p[1]+p[3]/2,my=BuddyContact.Flat.markY(p[1],p[3],r),room=BuddyContact.Flat.halfWidth(p[2],p[3],r);
            while(state.nextRepeat<=time&&state.nextRepeat<release){state.keyboard.repeatDelete(kind,x,y,my,room,PERCH_X,hy,r,state.nextRepeat,STRIP);state.nextRepeat+=BuddyMotion.HELD_DELETE_VISUAL_REPEAT_MS;}
            if(time>=release){state.keyboard.releaseDelete(release);state.deleteReleased=true;}
        }
        BuddyRender surface=new BuddyRender(g);
        if(time<BuddyHabitat.GREETING_MS)state.keyboard.wakeKeyboard(surface,kind,PERCH_X,hy,r,Math.min(1,time/(float)BuddyHabitat.GREETING_MS),0,STRIP,PERCH_X-PERCH_W/2,PERCH_X+PERCH_W/2);
        else state.keyboard.drawKeyboard(surface,kind,0,0,KW,KH,STRIP,PERCH_X-PERCH_W/2,PERCH_X+PERCH_W/2,PERCH_X,hy,r,time,true);
        g.dispose();
    }
    private static void gallery(Graphics2D g,State state,long time,long realTime,boolean dark){
        int base=dark?0xff312c38:0xfffffcff,quiet=dark?0xffcbbfd1:0xff6a626c,ink=dark?0xfff5ecfa:0xff322a38;
        int selected=state.selected;int tint=selected<0?mix(base,quiet,.14f):mix(base,TINT[selected],dark?.17f:.34f);
        g.setPaint(new GradientPaint(0,406,c(tint),0,802,c(mix(tint,base,dark?.28f:.43f))));
        g.fill(new RoundRectangle2D.Float(10,406,370,396,48,48));
        text(g,"Typing buddies",26,435,20,ink,true);text(g,selected<0?"No companion on the keyboard":DESC[selected],26,455,13,quiet,false);
        float tileWidth=(W-40-16)/3f,tileHeight=133;
        for(int i=0;i<6;i++){
            int row=i/3,col=i%3;float x=20+col*(tileWidth+8),y=469+row*141;
            boolean on=i==selected;
            int tile=on?mix(base,TINT[i],dark?.08f:.04f):base;
            rounded(g,tile,x,y,tileWidth,tileHeight,on?24:21);
            if(on||dark)edge(g,on?(dark?TINT[i]:SHADE[i]):mix(base,quiet,.20f),x,y,tileWidth,tileHeight,on?24:21,on?2:1);
            Graphics2D card=(Graphics2D)g.create();card.translate(x+1,y+9);
            state.gallery[i].draw(new BuddyRender(card),KINDS[i],tileWidth-2,94,time,on,true,state.awakenings.sleep(KINDS[i],realTime),state.awakenings.blink(KINDS[i],realTime),tile,quiet,TINT[i]);
            card.dispose();center(g,NAMES[i],x+tileWidth/2,y+117,14,on?ink:quiet,on);
        }
        rounded(g,base,20,751,W-40,41,17);text(g,"Off",36,778,15,ink,true);
        g.setColor(c(quiet));g.setStroke(new BasicStroke(1.7f));g.drawOval(W-53,762,17,17);if(selected<0){g.setColor(c(ink));g.fillOval(W-49,766,9,9);}
        text(g,"Hidden in protected fields · follows Android motion",16,816,12,quiet,false);
    }
    private static BufferedImage frame(State state,long time,int scale){
        int selected=time>=6*SCENE?-1:(int)(time/SCENE),local=(int)(time%SCENE);
        state.choose(selected,time);
        boolean dark=selected>=3||selected<0;
        int background=dark?0xff201c25:0xfff5f0f7,ink=dark?0xfff5eff9:0xff322a38,quiet=dark?0xffb6a9c1:0xff786d7e;
        BufferedImage im=new BufferedImage(W*scale,H*scale,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=im.createGraphics();g.scale(scale,scale);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        rounded(g,background,0,0,W,H,0);text(g,"Appearance",20,39,23,ink,true);text(g,"Typing Buddies",20,62,13,quiet,false);
        keyboard(g,state,local,dark);center(g,"Replay",100,384,15,ink,true);center(g,"Hold to compare",263,384,15,ink,false);
        gallery(g,state,local,time,dark);g.dispose();return im;
    }
    public static void main(String[] args)throws Exception{
        State state=new State();
        if(args.length>0&&args[0].equals("contact")){
            File out=new File(args[1]);out.mkdirs();long[] times={0,350,995,1610,2980,5750};
            for(int i=0;i<6;i++){
                BufferedImage sheet=new BufferedImage(W*3,H*2,BufferedImage.TYPE_INT_RGB);Graphics2D g=sheet.createGraphics();
                for(int j=0;j<times.length;j++)g.drawImage(frame(state,i*SCENE+times[j],SCALE),j%3*W,j/3*H,W,H,null);
                g.dispose();ImageIO.write(sheet,"png",new File(out,NAMES[i].toLowerCase()+"-studio.png"));
            }
            return;
        }
        // Stream raw RGB to ffmpeg so a 30-second design iteration requires no pile of images.
        BufferedOutputStream output=new BufferedOutputStream(System.out,1024*1024);
        byte[] line=new byte[W*3];int[] pixels=new int[W];
        for(int i=0;i<(int)((6*SCENE+REST)*30/1000);i++){
            BufferedImage im=frame(state,i*1000L/30,1);
            for(int y=0;y<im.getHeight();y++){
                im.getRGB(0,y,im.getWidth(),1,pixels,0,im.getWidth());
                for(int x=0;x<pixels.length;x++){int value=pixels[x];line[x*3]=(byte)(value>>>16);line[x*3+1]=(byte)(value>>>8);line[x*3+2]=(byte)value;}
                output.write(line);
            }
        }
        output.flush();
    }
}
