package terramines.client;

import static terramines.client.WorksPanel.*;

import terramines.RestorationBench;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

final class RestorationScreen extends AbstractContainerScreen<RestorationBench.Menu> {
  private Button action;
  private Component materialTooltip;

  @Override public void render(GuiGraphics g,int mx,int my,float partial) {
    materialTooltip=null;
    super.render(g,mx,my,partial);
    if(materialTooltip!=null) g.renderTooltip(font,materialTooltip,mx,my);
  }

  RestorationScreen(RestorationBench.Menu menu, Inventory inv, Component title) {
    super(menu,inv,title);
    imageWidth=310;
    imageHeight=216;
  }

  private boolean build() { return minecraft.player.isCreative() || menu.status()==1; }

  @Override protected void init() {
    super.init();
    action=addRenderableWidget(new Button(leftPos+136,topPos+182,165,24,Component.empty(), b -> {
      if (minecraft.gameMode!=null && menu.status()!=2)
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,2*menu.stage()+(build()?1:0));
    },message -> message.get()) {
      @Override public void renderWidget(GuiGraphics g,int mx,int my,float partial) {
        WorksPanel.button(g,font,getMessage().getString(),getX(),getY(),getWidth(),getHeight(),
            active,active,active && isHoveredOrFocused());
      }
    });
  }

  @Override protected void renderLabels(GuiGraphics g,int x,int y) {}

  private void stages(GuiGraphics g,int l,int t,int stage,int total) {
    g.drawString(font,"STAGES",l+12,t+47,GOLD,false);
    String completed=stage+" / "+total;
    g.drawString(font,completed,l+125-font.width(completed),t+47,MUTED,false);
    int pitch=145/total;
    for(int i=0;i<total;i++) {
      int y=t+61+i*pitch, mid=y+(pitch-2)/2;
      boolean selected=i==stage, done=i<stage;
      well(g,l+9,y,120,pitch-1);
      if(selected){
        g.fill(l+10,y+1,l+128,y+pitch-3,0xff64452a);
        g.fill(l+10,y+1,l+13,y+pitch-3,PAINT);
      }
      if(i<5) icon(g,l+15,mid-10,i);
      else g.renderItem((i==5?RestorationBench.bill(i).getLast().item():net.minecraft.world.item.Items.IRON_PICKAXE)
          .getDefaultInstance(),l+17,mid-8);
      g.drawString(font,RestorationBench.NAMES[i],l+39,mid-4,selected?GOLD:done?LIVE:MUTED,false);
      lamp(g,l+119,mid-2,selected?PAINT:done?LIVE:0xff4c4d53);
    }
  }

  @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my) {
    int l=leftPos,t=topPos,stage=menu.stage(),total=RestorationBench.stages();
    frame(g,l,t,imageWidth,imageHeight);
    header(g,font,l+9,t+8,292,"RESTORATION",title.getString());
    stages(g,l,t,stage,total);
    g.fill(l+132,t+45,l+133,t+205,INK);
    action.visible=stage<total;
    if(!action.visible){
      well(g,l+136,t+61,165,145);
      icon(g,l+208,t+78,4);
      g.drawCenteredString(font,"Facility restored",l+218,t+106,LIVE);
      g.drawCenteredString(font,"Use the survey bench",l+218,t+128,TEXT);
      g.drawCenteredString(font,"at the Mines landing",l+218,t+140,TEXT);
      g.drawCenteredString(font,"to extend the railway.",l+218,t+152,TEXT);
      return;
    }
    boolean busy=menu.status()==2;
    g.drawString(font,"MATERIALS",l+139,t+47,GOLD,false);
    String state=menu.blocked()?"BLOCKED":busy?menu.progress()+"%":minecraft.player.isCreative()?"CREATIVE":build()?"READY":"";
    g.drawString(font,state,l+298-font.width(state),t+47,menu.blocked()?ALERT:LIVE,false);
    well(g,l+136,t+61,165,97);
    var costs=RestorationBench.bill(stage);
    int pitch=94/costs.size(), i=0;
    for(var cost : costs){
      int y=t+63+(pitch-18)/2+i*pitch,count=menu.paid(i++);
      int color=count>=cost.count()?LIVE:PAINT;
      g.fill(l+141,y-1,l+161,y+19,0xff393b42);
      g.renderItem(cost.item().getDefaultInstance(),l+143,y+1);
      String value=count+"/"+cost.count();
      String label=cost.name();
      if(font.width(label)>129) {
        if(mx>=l+137 && mx<l+300 && my>=y-1 && my<y+19) materialTooltip=Component.literal(label);
        label=font.plainSubstrByWidth(label,129-font.width("…"))+"…";
      }
      g.drawString(font,label,l+166,y,TEXT,false);
      meter(g,l+166,y+12,80,5,(float)count/cost.count(),color);
      g.drawString(font,value,l+295-font.width(value),y+10,count>=cost.count()?LIVE:MUTED,false);
    }
    String hint=menu.blocked()?menu.obstructionHint():busy?"Progress saves automatically"
        :stage==5?"Yard opposite freight":stage==6?"Between the lift bays":build()?"Keep the build area clear":"Deposit up to 64 of each";
    g.drawString(font,hint,l+218-font.width(hint)/2,t+165,menu.blocked()?ALERT:MUTED,false);
    if(busy)meter(g,l+138,t+176,161,3,menu.progress()/100f,LIVE);
    action.active=!busy;
    action.setMessage(Component.literal(busy?"Building  "+menu.progress()+"%":build()
        ?(menu.blocked()?"Retry ":minecraft.player.isCreative()?"Build free • ":"Build ")+RestorationBench.NAMES[stage]
        :"Deposit materials"));
  }
}
