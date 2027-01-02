import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;

/** Run java -Djava.awt.headless=true tools/PanelArt.java at the project root to regenerate the GUI atlas. */
class PanelArt {
  static final BufferedImage sheet = new BufferedImage(512,256,BufferedImage.TYPE_INT_ARGB);
  static final Graphics2D g = sheet.createGraphics();
  static final Random noise = new Random(1445);
  static final int BLACK=0x14171c, INK=0x23252a, IRON=0x454652, EDGE=0x76777b,
      LIGHT=0xc9c5ad, BRASS=0xcb8134, GOLD=0xffc149, HOT=0xffed9f, COPPER=0x865432;
  static void rect(int x,int y,int w,int h,int rgb) {
    g.setColor(new Color(rgb));
    g.fillRect(x,y,w,h);
  }
  static void line(int x,int y,int a,int b,int rgb) {
    g.setColor(new Color(rgb));
    g.drawLine(x,y,a,b);
  }
  static void steel() {
    for(int i=0;i<228;i++){
      int v=43-i/22+noise.nextInt(3);
      for(int j=0;j<312;j+=2){
        int c=v+noise.nextInt(3);
        rect(j,i,2,1,c*0x10101+0x0207);
      }
    }
    for(int i=0;i<110;i++)rect(noise.nextInt(298),noise.nextInt(228),noise.nextInt(10)+2,1,0x36373b);
  }
  static void skyline() {
    // The right end of the enamel nameplate, seen through the ironworks at dusk.
    for(int y=0;y<30;y++)for(int x=0;x<96;x++) {
      int u=Math.max(0,x-22);
      rect(x,y,1,1,(31+u*(y+14)/19)*65536+(35+u*(y+8)/32)*256+44+u*y/95);
    }
    g.setColor(new Color(GOLD));
    g.fillOval(61,6,13,13);
    rect(60,11,7,1,0xffda76);
    for(int x=0;x<96;x++){
      int y=(int)(20+4*Math.cos(x*.24)+2*Math.sin(x*.55)+noise.nextDouble()*2);
      rect(x,y,1,30-y,0x563e39);
      y=(int)(24+3*Math.sin(x*.16)+noise.nextDouble()*2);
      rect(x,y,1,30-y,0x342c2c);
    }
    for(int i=0;i<3;i++){
      int x=38+i*5, y=13+i%2*3;
      rect(x,y,3,14,INK);rect(x-1,y,5,2,BLACK);rect(x,y+3,3,1,COPPER);
      rect(x+1,y-3,3,2,0x946341);rect(x+4,y-5,4,2,0x946341);
    }
    for(int x:new int[]{20,32,45,80,91}){
      rect(x-6,23,13,7,BLACK);
      for(int i=0;i<6;i++)rect(x-6+i,23-i,13-i*2,1,BLACK);
      for(int i=-4;i<=3;i+=3)rect(x+i,24,2,2,i==2?BRASS:GOLD);
    }
    for(int x:new int[]{50,68}){
      line(59,6,x,30,BLACK);line(60,6,x+1,30,BLACK);
    }
    rect(55,5,10,4,BLACK);rect(53,9,14,2,BLACK);rect(57,6,5,1,GOLD);
    line(54,4,65,4,BLACK);line(57,3,63,3,BLACK);
    for(int y=12;y<28;y+=6){
      int r=(y-6)/3;
      line(59-r,y,60+r,y+6,BLACK);line(60+r,y,59-r,y+6,BLACK);
      rect(58-r,y,4+r*2,1,BLACK);
    }
    line(64,7,83,22,BLACK);line(64,9,82,23,BLACK);
    rect(0,28,96,2,BLACK);
    for(int x=0;x<25;x++)rect(x,0,1,30,0x1f232a);
  }
  static void stage(int n) {
    if(n==0) { // passenger cage
      for(int x:new int[]{2,15}){rect(x,2,3,16,BLACK);rect(x+1,3,1,13,LIGHT);}
      for(int y:new int[]{2,15}){rect(1,y,18,4,BLACK);rect(2,y+1,16,2,BRASS);rect(3,y+1,14,1,GOLD);}
      rect(6,6,8,9,0x42362c);rect(7,7,6,7,COPPER);
      rect(8,8,4,5,GOLD);rect(9,8,2,4,HOT);
      for(int x:new int[]{5,9,13})rect(x,6,2,9,IRON);
    } else if(n==1) { // vault
      rect(1,4,18,13,BLACK);rect(2,5,16,10,IRON);rect(2,5,16,2,EDGE);
      for(int x:new int[]{3,15}){rect(x,5,2,11,LIGHT);rect(x,6,2,9,EDGE);}
      rect(6,8,8,5,BLACK);rect(7,9,6,3,BRASS);rect(8,9,4,2,GOLD);
      rect(2,16,16,1,COPPER);
    } else if(n==2) { // station
      rect(3,8,14,9,BLACK);rect(4,9,12,7,COPPER);
      for(int x:new int[]{5,13})rect(x,10,2,3,HOT);
      rect(8,10,4,7,BLACK);rect(2,16,16,2,EDGE);
      rect(14,4,2,4,LIGHT);
      for(int i=0;i<6;i++){rect(i+1,8-i,18-2*i,2,INK);rect(i+1,8-i,18-2*i,1,GOLD);}
    } else if(n==3) { // rails
      for(int y:new int[]{4,7,11,16}) {
        int r=3+y/3;rect(10-r,y,r*2,2,COPPER);rect(10-r,y,r*2,1,BRASS);
      }
      for(int i=0;i<3;i++)for(int x:new int[]{3,14}){
        line(x+i,18,x+i+(x==3?3:-3),2,i==1?LIGHT:i==0?BLACK:EDGE);
      }
    } else { // locomotive
      rect(1,12,18,4,BLACK);rect(3,8,14,5,COPPER);
      rect(3,9,14,3,GOLD);rect(9,4,8,6,BRASS);rect(10,5,6,4,INK);
      rect(11,5,2,3,LIGHT);rect(14,5,1,3,LIGHT);rect(8,3,10,2,EDGE);
      rect(4,5,2,3,EDGE);rect(3,4,4,2,IRON);rect(1,9,2,2,HOT);
      for(int x:new int[]{4,13}){rect(x,14,4,4,BLACK);rect(x+1,15,2,2,LIGHT);}
    }
  }
  public static void main(String[] args)throws Exception{
    steel();
    g.translate(320,0);skyline();
    for(int i=0;i<5;i++){g.translate(20*i,32);stage(i);g.translate(-20*i,-32);}
    for(int y=0;y<20;y++)for(int x=0;x<160;x++)
      rect(x,54+y,1,1,((x+y)/5)%2==0?INK:y%4==0?0xf1ab32:GOLD);
    for(int y=0;y<30;y++)for(int x=0;x<132;x++){
      int base=y<2?HOT:y>26?BRASS:y<14?0xffc34b:0xf4ae34;
      if(x<16 && ((x+y)/5)%2==1)base=INK;
      if(x>=16 && noise.nextInt(75)==0)base=0xdb9237;
      rect(x,76+y,1,1,base);
    }
    g.dispose();
    var file=Path.of("mines/src/main/resources/assets/terra_mines/textures/gui/works.png");
    Files.createDirectories(file.getParent());
    ImageIO.write(sheet,"png",file.toFile());
  }
}
