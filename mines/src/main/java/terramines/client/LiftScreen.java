package terramines.client;

import terramines.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class LiftScreen extends AbstractContainerScreen<LiftMenu> {
  public LiftScreen(LiftMenu menu, Inventory inv, Component name) {
    super(menu, inv, name);
    imageWidth = 274;
    imageHeight = 84 + 28 * menu.stops.length;
  }

  @Override
  protected void init() {
    super.init();
    for (int i = 0; i < menu.stops.length; i++) addRenderableWidget(new FloorButton(i));
  }

  @Override
  protected void renderLabels(GuiGraphics g, int x, int y) {}

  @Override
  protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
    int l = leftPos, t = topPos;
    WorksPanel.frame(g,l,t,imageWidth,imageHeight);
    WorksPanel.header(g,font,l+9,t+8,imageWidth-18,"MINE LIFT",title.getString());
    boolean aboard = menu.aboard(minecraft.player);
    WorksPanel.lamp(g,l+13,t+47,aboard?WorksPanel.LIVE:WorksPanel.PAINT);
    g.drawString(font,aboard?"Select a floor":"Outside • Send empty cage",l+23,t+45,
        aboard?WorksPanel.TEXT:WorksPanel.GOLD,false);
    g.drawCenteredString(font,aboard?"Move with WASD • Esc to cancel":"Esc to cancel and step inside",
        l+imageWidth/2,t+imageHeight-18,WorksPanel.MUTED);
  }

  private String name(int floor) {
    return menu.stops.length == 2 && floor == 1 ? "Mines" : MineLift.NAMES[floor];
  }

  private final class FloorButton extends Button {
    final int floor;

    FloorButton(int i) {
      super(
          leftPos + 9,
          topPos + 59 + 28 * i,
          imageWidth-18,
          24,
          Component.literal(name(i) + "   Y " + menu.stops[i]),
          b -> {
            if (minecraft.gameMode != null)
              minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i);
          },
          DEFAULT_NARRATION);
      floor = i;
      active = i != menu.here;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
      int x = getX(), y = getY();
      boolean hover = active && isHoveredOrFocused();
      WorksPanel.key(g,x,y,getWidth(),getHeight(),active,false,hover,false);
      int light=active?WorksPanel.PAINT:WorksPanel.LIVE;
      WorksPanel.well(g,x+4,y+3,23,18);
      g.drawCenteredString(font,"0"+floor,x+15,y+8,light);
      g.drawString(font,name(floor),x+34,y+8,WorksPanel.TEXT,false);
      if(!active) {
        WorksPanel.lamp(g,x+getWidth()-97,y+10,light);
        g.drawString(font,"Here",x+getWidth()-88,y+8,light,false);
      }
      String h="Y "+menu.stops[floor];
      g.drawString(font,h,x+getWidth()-8-font.width(h),y+8,WorksPanel.TEXT,false);
    }
  }
}
