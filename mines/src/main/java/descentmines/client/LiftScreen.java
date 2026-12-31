package descentmines.client;

import descentmines.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class LiftScreen extends AbstractContainerScreen<LiftMenu> {
  public LiftScreen(LiftMenu menu, Inventory inv, Component name) {
    super(menu, inv, name);
    imageWidth = 226;
    imageHeight = 59 + 27 * menu.stops.length;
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
    g.fill(l - 2, t - 2, l + 228, t + imageHeight + 2, 0xff141211);
    g.fill(l, t, l + 226, t + imageHeight, 0xff835038);
    g.fill(l, t, l + 226, t + 2, 0xffedb77a);
    g.fill(l + 3, t + 3, l + 223, t + imageHeight - 3, 0xff162123);
    for (int x : new int[] {l + 7, l + 216})
      for (int y : new int[] {t + 7, t + imageHeight - 10}) {
        g.fill(x, y, x + 3, y + 3, 0xffa46e44);
        g.fill(x, y, x + 2, y + 1, 0xfff9d094);
      }
    g.drawCenteredString(font, title, l + 113, t + 12, 0xffffdc9a);
    boolean aboard = menu.aboard(minecraft.player);
    g.drawCenteredString(
        font,
        aboard ? "Select a floor" : "Outside • Send empty cage",
        l + 113,
        t + 26,
        aboard ? 0xffc1d7d1 : 0xffffbe6c);
    g.drawCenteredString(
        font,
        aboard ? "Move with WASD • Esc to cancel" : "Esc to cancel and step inside",
        l + 113,
        t + imageHeight - 16,
        0xffa9bebc);
  }

  private String name(int floor) {
    return menu.stops.length == 2 && floor == 1 ? "Mines" : MineLift.NAMES[floor];
  }

  private final class FloorButton extends Button {
    final int floor;

    FloorButton(int i) {
      super(
          leftPos + 12,
          topPos + 42 + 27 * i,
          202,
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
      int edge = hover ? 0xffffcc80 : active ? 0xff526469 : 0xff52b499;
      g.fill(x, y, x + 202, y + 24, edge);
      g.fill(x + 1, y + 1, x + 201, y + 23, hover ? 0xff684632 : active ? 0xff293638 : 0xff193d39);
      g.fill(x + 5, y + 4, x + 23, y + 20, active ? 0xff1a2021 : 0xff216857);
      g.drawCenteredString(
          font,
          floor == 0 ? "S" : Integer.toString(floor),
          x + 14,
          y + 8,
          active ? 0xffffca84 : 0xffb1ffcf);
      g.drawString(font, name(floor), x + 29, y + 8, 0xfff9f2e5);
      if (!active) g.drawString(font, "Here", x + 101, y + 8, 0xff93efc6);
      String h = "Y " + menu.stops[floor];
      g.drawString(font, h, x + 194 - font.width(h), y + 8, 0xffd4dfdb);
    }
  }
}
