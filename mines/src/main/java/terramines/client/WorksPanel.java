package terramines.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Industrial panel hardware shared by the benches, lift and XL8. */
final class WorksPanel {
  static final int INK=0xff101216, STEEL=0xff33353c, EDGE=0xff64666b, BRASS=0xffba773e,
      PAINT=0xffffbb37, GOLD=0xffffd075, TEXT=0xfffff3dc, MUTED=0xffc3c0b9,
      LIVE=0xff87e8b5, ALERT=0xffff9373, WELL=0xff191c22;
  private static final ResourceLocation SHEET =
      ResourceLocation.fromNamespaceAndPath("terra_mines","textures/gui/works.png");

  private static void art(GuiGraphics g,int x,int y,int u,int v,int w,int h) {
    g.blit(SHEET,x,y,(float)u,(float)v,w,h,512,256);
  }
  static void icon(GuiGraphics g,int x,int y,int stage) {
    art(g,x,y,320+20*stage,32,20,20);
  }
  static void stripes(GuiGraphics g,int x,int y,int w,int h) {
    art(g,x,y,320,54,w,h);
  }
  static void bolt(GuiGraphics g,int x,int y) {
    g.fill(x-2,y-1,x+3,y+2,INK);
    g.fill(x-1,y-2,x+2,y+3,INK);
    g.fill(x-1,y-1,x+2,y+2,0xff97714f);
    g.fill(x-1,y-1,x+2,y,0xffffd58a);
    g.fill(x,y,x+1,y+1,0xff553d30);
  }
  static void frame(GuiGraphics g,int x,int y,int w,int h) {
    int r=x+w,b=y+h;
    g.fill(x+1,y+3,r+1,b+2,0x8a08080a);
    g.fill(x-1,y+2,r+1,b-2,INK);
    g.fill(x+2,y-1,r-2,b+1,INK);
    g.fill(x,y,r,b,0xff534e4b);
    g.fill(x+1,y,r-1,y+1,0xffbc8957);
    g.fill(x+1,y+1,r-1,b-1,0xff774d32);
    g.fill(x+2,y+2,r-2,b-2,INK);
    art(g,x+3,y+3,0,0,w-6,h-6);
    for (int a : new int[]{x+2,r-3}) for (int d : new int[]{y+2,b-3}) bolt(g,a,d);
    stripes(g,x+10,b-4,29,3);
    stripes(g,r-39,b-4,29,3);
  }
  static void header(GuiGraphics g,Font font,int x,int y,int w,String label,String site) {
    int tag=w>260?112:78;
    well(g,x-1,y-1,w+2,32);
    art(g,x,y,320,76,tag,30);
    g.fill(x+tag,y,x+w,y+30,0xff1f232a);
    art(g,x+w-96,y,320,0,96,30);
    g.fill(x+tag,y,x+tag+2,y+30,BRASS);
    g.fill(x+tag+2,y,x+tag+3,y+30,INK);
    g.drawString(font,label,x+16+(tag-16-font.width(label))/2,y+11,INK,false);
    String name=font.plainSubstrByWidth(site,w-tag-74);
    g.drawString(font,name,x+tag+8,y+11,TEXT);
  }
  static void well(GuiGraphics g,int x,int y,int w,int h) {
    g.fill(x,y,x+w,y+h,0xff505158);
    g.fill(x,y,x+w,y+h-1,INK);
    g.fill(x+1,y+2,x+w-1,y+h-1,WELL);
  }
  static void lamp(GuiGraphics g,int x,int y,int color) {
    g.fill(x-1,y-1,x+5,y+5,INK);
    g.fill(x,y,x+4,y+4,color);
    g.fill(x,y,x+3,y+1,0x62ffffff);
  }
  static void meter(GuiGraphics g,int x,int y,int w,int h,float amount,int color) {
    int done=Math.round(w*Math.clamp(amount,0f,1f));
    g.fill(x,y,x+w,y+h,0xff46474c);
    if(done>0) {
      g.fill(x,y,x+done,y+h,color);
      g.fill(x,y,x+done,y+1,0x48ffffff);
    }
    for(int i=7;i<w;i+=8) g.fill(x+i,y,x+i+1,y+h,WELL);
  }
  // Draw raised controls, with solid amber reserved for selected or primary actions.
  static int key(GuiGraphics g,int x,int y,int w,int h,boolean enabled,boolean on,boolean hover,boolean danger) {
    boolean lit=enabled||on;
    int face=danger?0xffad382b:on?PAINT:hover?0xff765234:enabled?0xff44474f:0xff28292e;
    int rim=danger?0xffff8772:on?0xffffea9b:hover?GOLD:enabled?0xff747680:0xff35373b;
    int r=x+w,b=y+h;
    g.fill(x,y,r,b,INK);
    g.fill(x+1,y+1,r-1,b-1,face);
    g.fill(x+1,y+1,r-1,y+2,rim);
    g.fill(x+1,b-3,r-1,b-1,danger?0xff772521:on?0xffac651d:hover?0xff583a26:0xff24262b);
    if (hover) g.renderOutline(x,y,w,h,on?TEXT:PAINT);
    return on && !danger?INK:lit?TEXT:0xff999aa1;
  }
  static void button(GuiGraphics g,Font font,String text,int x,int y,int w,int h,
                     boolean enabled,boolean on,boolean hover) {
    int color=key(g,x,y,w,h,enabled,on,hover,false);
    int margin=(w-font.width(text))/2;
    if(on && margin>=19) {
      stripes(g,x+3,y+3,10,h-7);
      stripes(g,x+w-13,y+3,10,h-7);
    }
    g.drawString(font,text,x+margin,y+(h-8)/2,color,false);
  }
}
