package descentmines.client;

import descentmines.RestorationBench;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

final class RestorationScreen extends AbstractContainerScreen<RestorationBench.Menu> {
  private static final int GOLD=0xffffcd89, TEXT=0xfff5f0df, MUTED=0xffa8bebc, GREEN=0xff71f1c8;
  private Button action;

  RestorationScreen(RestorationBench.Menu menu, Inventory inv, Component title) {
    super(menu,inv,title);
    imageWidth=302;
    imageHeight=198;
  }

  private boolean build() { return minecraft.player.isCreative() || menu.status()==1; }

  @Override protected void init() {
    super.init();
    action=addRenderableWidget(Button.builder(Component.empty(), b -> {
      if (minecraft.gameMode!=null && menu.status()!=2)
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,2*menu.stage()+(build()?1:0));
    }).bounds(leftPos+119,topPos+162,172,23).build());
  }

  @Override protected void renderLabels(GuiGraphics g,int x,int y) {}

  @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my) {
    int l=leftPos,t=topPos, stage=menu.stage(), total=RestorationBench.stages();
    g.fill(l-2,t-2,l+304,t+200,0xff0b1011);
    g.fill(l,t,l+302,t+198,0xff955b39);
    g.fill(l,t,l+302,t+2,GOLD);
    g.fill(l+3,t+3,l+299,t+195,0xff142024);
    g.drawString(font,"RESTORATION",l+12,t+13,GOLD);
    g.drawString(font,title,l+290-font.width(title),t+13,TEXT);
    g.fill(l+10,t+28,l+292,t+29,0xff4a6162);
    g.drawString(font,"STAGES  "+stage+" / "+total,l+12,t+37,MUTED);
    for(int i=0;i<total;i++) {
      int y=t+53+i*26;
      g.fill(l+10,y,l+111,y+23,i==stage?0xff25574f:0xff203034);
      g.fill(l+10,y,l+12,y+23,i<=stage?GREEN:0xff486162);
      g.drawString(font,i<stage?"✓":""+(i+1),l+17,y+8,i<=stage?GREEN:MUTED);
      g.drawString(font,RestorationBench.NAMES[i],l+30,y+8,i==stage?TEXT:MUTED);
    }
    action.visible=stage<total;
    if(!action.visible){
      g.drawCenteredString(font,"Facility restored",l+205,t+72,GREEN);
      g.drawCenteredString(font,"Use the survey bench",l+205,t+94,TEXT);
      g.drawCenteredString(font,"at the Mines landing",l+205,t+106,TEXT);
      g.drawCenteredString(font,"to extend the railway.",l+205,t+118,TEXT);
      return;
    }
    boolean busy=menu.status()==2;
    g.drawString(font,busy?"CONSTRUCTION":"MATERIALS",l+120,t+37,GOLD);
    int i=0;
    for(var cost : RestorationBench.bill(stage)){
      int y=t+52+i*23, count=menu.paid(i++);
      g.renderItem(cost.item().getDefaultInstance(),l+120,y);
      String value=count+"/"+cost.count();
      int right=l+290-font.width(value);
      g.drawString(font,font.plainSubstrByWidth(cost.name(),right-l-143),l+140,y+3,TEXT);
      g.drawString(font,value,right,y+3,count>=cost.count()?GREEN:MUTED);
      g.fill(l+140,y+15,l+290,y+17,0xff3e5152);
      g.fill(l+140,y+15,l+140+150*count/cost.count(),y+17,GREEN);
    }
    String hint=menu.blocked()?(stage<2?"Clear the lift bay and retry":stage==3?"Clear the rail route":"Clear the siding and retry")
        :busy?"Saved as construction runs":build()?"Keep the build area clear":"Up to 64 of each per deposit";
    g.drawCenteredString(font,hint,l+205,t+148,menu.blocked()?GOLD:MUTED);
    action.active=!busy;
    action.setMessage(Component.literal(busy?"Building  "+menu.progress()+"%":build()
        ?(minecraft.player.isCreative()?"Build free":"Build")+" • "+RestorationBench.NAMES[stage]
        :"Deposit materials"));
  }
}
