package descentmines.client;

import static descentmines.SurveyMenu.*;

import descentmines.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;

public final class SurveyScreen extends AbstractContainerScreen<SurveyMenu> {
  private static final int GOLD = 0xffffce83,
      TEXT = 0xfff6f1df,
      MUTED = 0xffaac4bf,
      MINT = 0xff6af4ca,
      BAD = 0xffff9580;
  private static final int[] COLORS = {
    0xff101b21, 0xff34474a, 0xff192628, 0xff4699cd, 0xffea7442, 0xff806950, GOLD
  };
  private static final String[] LABELS = {
    "Unsurveyed", "Terrain", "Open", "Water", "Lava", "Structure", "Track"
  };
  private static final int MAP_X = 9, MAP_Y = 26;
  private final SurveyViewport view = new SurveyViewport(SIZE);
  private final List<Key> keys = new ArrayList<>();
  private int selected = 0, option = 0;
  private boolean sent = false;

  public SurveyScreen(SurveyMenu menu, Inventory inv, Component name) {
    super(menu, inv, name);
    imageWidth = 312;
    imageHeight = 228;
    for (int i = 0; i < menu.tips.size(); i++)
      if (menu.tips.get(i).available() != 0) {
        select(i);
        break;
      }
  }

  private Tip tip() {
    return menu.tips.get(selected);
  }

  private Route route() {
    return tip().route(option);
  }

  private Problem problem() {
    return menu.problems.get(selected * OPTIONS + option);
  }

  private void select(int i) {
    selected = Math.floorMod(i, menu.tips.size());
    option = 0;
    for (int k = 0; k < OPTIONS; k++)
      if (tip().allowed(k)) {
        option = k;
        break;
      }
  }

  private void cycle(int next) {
    select(next);
    var at = tip().pos();
    view.center(R + at.getX() - menu.bench.getX(), R + at.getZ() - menu.bench.getZ());
  }

  private int turn() {
    return option < 4 ? 0 : option < 7 ? 1 : 2;
  }

  private int length() {
    return route().length() / 8;
  }

  private int code(int turn, int n) {
    return turn == 0 ? n - 1 : turn == 1 ? n + 2 : n + 5;
  }

  private void turn(int t) {
    option = code(t, t == 0 ? length() : Math.max(2, length()));
  }

  private boolean allowed() {
    return !sent && tip().allowed(option) && affordable(minecraft.player, route());
  }

  @Override
  protected void init() {
    super.init();
    keys.clear();
    if (menu.tips.isEmpty()) return;
    key(193, 26, 18, "<", () -> cycle(selected - 1), () -> menu.tips.size() > 1, () -> false);
    key(286, 26, 18, ">", () -> cycle(selected + 1), () -> menu.tips.size() > 1, () -> false);
    key(193, 64, 33, "Left", () -> turn(1), () -> !tip().twin(), () -> turn() == 1);
    key(228, 64, 41, "Ahead", () -> turn(0), () -> true, () -> turn() == 0);
    key(271, 64, 33, "Right", () -> turn(2), () -> !tip().twin(), () -> turn() == 2);
    for (int i = 1; i <= 4; i++) {
      int n = i;
      key(
          193 + (n - 1) * 28,
          95,
          26,
          String.valueOf(n * 8),
          () -> option = code(turn(), n),
          () -> turn() == 0 || n > 1,
          () -> length() == n);
    }
    key(
        193,
        185,
        111,
        "Build shaft",
        () -> {
          if (allowed() && minecraft.gameMode != null) {
            sent = true;
            minecraft.gameMode.handleInventoryButtonClick(
                menu.containerId, selected * OPTIONS + option);
          }
        },
        this::allowed,
        this::allowed);
    keys.getLast()
        .setTooltip(
            net.minecraft.client.gui.components.Tooltip.create(
                Component.literal(
                    "Build immediately. Excavated terrain, plants and ore are lost. Costs show held /"
                        + " required.")));
  }

  private void key(
      int x,
      int y,
      int w,
      String label,
      Runnable press,
      BooleanSupplier enabled,
      BooleanSupplier chosen) {
    keys.add(
        addRenderableWidget(new Key(leftPos + x, topPos + y, w, label, press, enabled, chosen)));
  }

  private class Key extends Button {
    private final BooleanSupplier enabled, chosen;

    Key(
        int x,
        int y,
        int w,
        String label,
        Runnable press,
        BooleanSupplier enabled,
        BooleanSupplier chosen) {
      super(x, y, w, 18, Component.literal(label), b -> press.run(), DEFAULT_NARRATION);
      this.enabled = enabled;
      this.chosen = chosen;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
      int x = getX(), y = getY(), w = getWidth();
      boolean on = active && chosen.getAsBoolean(), over = active && isHoveredOrFocused();
      g.fill(x, y, x + w, y + 18, over ? GOLD : on ? MINT : active ? 0xff587073 : 0xff344043);
      g.fill(x + 1, y + 1, x + w - 1, y + 17, over ? 0xff6f472c : on ? 0xff1e5548 : 0xff243338);
      g.drawCenteredString(font, getMessage(), x + w / 2, y + 5, active ? TEXT : 0xff78868a);
    }
  }

  private int x(BlockPos p) {
    return MAP_X + view.pixelX(R + p.getX() - menu.bench.getX()) + view.zoom() / 2;
  }

  private int z(BlockPos p) {
    return MAP_Y + view.pixelY(R + p.getZ() - menu.bench.getZ()) + view.zoom() / 2;
  }

  private int nearby(int x, int y) {
    if (!view.inside(x - MAP_X, y - MAP_Y)) return -1;
    int best = -1, d = 37;
    for (int i = 0; i < menu.tips.size(); i++) {
      var at = menu.tips.get(i).pos();
      if (!view.inside(x(at) - MAP_X, z(at) - MAP_Y)) continue;
      int dx = x(at) - x, dz = z(at) - y;
      if (dx * dx + dz * dz < d) {
        best = i;
        d = dx * dx + dz * dz;
      }
    }
    return best;
  }

  private int mapX(double mx) {
    return (int) Math.floor(mx) - leftPos - MAP_X;
  }

  private int mapY(double my) {
    return (int) Math.floor(my) - topPos - MAP_Y;
  }

  @Override
  public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
    int x = mapX(mx), y = mapY(my);
    if (!view.inside(x, y) || vertical == 0)
      return super.mouseScrolled(mx, my, horizontal, vertical);
    view.zoomAt(x, y, vertical > 0 ? 1 : -1);
    return true;
  }

  @Override
  public boolean mouseClicked(double mx, double my, int button) {
    int x = mapX(mx), y = mapY(my);
    if (view.inside(x, y)) {
      if (button == 0) {
        view.press(x, y);
        return true;
      }
      if (button == 1) {
        view.reset();
        return true;
      }
    }
    return super.mouseClicked(mx, my, button);
  }

  @Override
  public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
    if (button == 0 && view.pressed()) {
      view.drag(mapX(mx), mapY(my));
      return true;
    }
    return super.mouseDragged(mx, my, button, dx, dy);
  }

  @Override
  public boolean mouseReleased(double mx, double my, int button) {
    if (button != 0 || !view.pressed()) return super.mouseReleased(mx, my, button);
    int x = mapX(mx), y = mapY(my);
    if (!view.releaseIsClick(x, y) || menu.tips.isEmpty()) return true;
    x += MAP_X;
    y += MAP_Y;
    int i = nearby(x, y);
    if (i >= 0) {
      select(i);
      return true;
    }
    int best = 30;
    for (int k = 0; k < (tip().twin() ? 4 : OPTIONS); k++) {
      var r = tip().route(k);
      var p = r.at(r.length());
      if (!view.inside(x(p) - MAP_X, z(p) - MAP_Y)) continue;
      int dx = x(p) - x, dz = z(p) - y;
      if (dx * dx + dz * dz < best) {
        best = dx * dx + dz * dz;
        option = k;
      }
    }
    return true;
  }

  private void dot(GuiGraphics g, BlockPos p, int n, int color) {
    int x = x(p), z = z(p);
    if (x < 9 || x >= 186 || z < 26 || z >= 203) return;
    g.fill(
        Math.max(9, x - n),
        Math.max(26, z - n),
        Math.min(186, x + n + 1),
        Math.min(203, z + n + 1),
        color);
  }

  private void map(GuiGraphics g, int mx, int my) {
    g.fill(8, 25, 187, 204, 0xffa47954);
    int lastX = view.column(SIZE - 1), lastY = view.row(SIZE - 1);
    for (int row = view.row(0); row <= lastY; row++) {
      int from = view.column(0);
      while (from <= lastX) {
        byte b = menu.map[row * SIZE + from];
        int to = from + 1;
        while (to <= lastX && menu.map[row * SIZE + to] == b) to++;
        g.fill(
            MAP_X + Math.max(0, view.pixelX(from)), MAP_Y + Math.max(0, view.pixelY(row)),
            MAP_X + Math.min(SIZE, view.pixelX(to)), MAP_Y + Math.min(SIZE, view.pixelY(row + 1)),
            COLORS[b]);
        from = to;
      }
    }
    for (int k = 8; k < SIZE; k += 16) {
      int x = MAP_X + view.pixelX(k), y = MAP_Y + view.pixelY(k);
      if (x >= MAP_X && x < MAP_X + SIZE) g.fill(x, 26, x + 1, 203, 0x1ed3f5eb);
      if (y >= MAP_Y && y < MAP_Y + SIZE) g.fill(9, y, 186, y + 1, 0x1ed3f5eb);
    }
    if (!menu.tips.isEmpty()) {
      var r = route();
      int ink = tip().allowed(option) ? MINT : BAD;
      for (int i = 1; i <= r.length(); i++) {
        dot(g, r.at(i), Math.max(1, view.zoom() / 2), ink);
        if (tip().twin()) dot(g, r.at(i).relative(r.exit().getClockWise(), 4), Math.max(1, view.zoom() / 2), ink);
      }
      for (int i = 0; i < (tip().twin() ? 4 : OPTIONS); i++) {
        var choice = tip().route(i);
        var dest = choice.at(choice.length());
        dot(g, dest, i == option ? 3 : 1, tip().allowed(i) ? MINT : BAD);
        if (i == option) dot(g, dest, 1, 0xff152325);
      }
    }
    int over = nearby(mx, my);
    for (int i = 0; i < menu.tips.size(); i++) {
      var p = menu.tips.get(i).pos();
      dot(g, p, 4, 0xff101818);
      dot(g, p, 3, i == selected || over == i ? TEXT : GOLD);
      dot(g, p, 1, i == selected ? 0xffb9531d : 0xff242a27);
    }
    dot(g, menu.bench, 3, 0xff17252a);
    dot(g, menu.bench, 2, 0xff77cfff);
    var problem = problem();
    if (problem != null) {
      dot(g, problem.pos(), 3, BAD);
      dot(g, problem.pos(), 2, 0xff371f21);
      dot(g, problem.pos(), 1, TEXT);
    }
    center(g, "N", 97, 30, TEXT);
    int x = view.column(mx - MAP_X), z = view.row(my - MAP_Y);
    if (problem != null) {
      String details =
          switch (problem.reason()) {
            case RANGE -> "Move bench closer to rail end";
            case UNLOADED -> "Load area and reopen bench";
            default -> "Check " + problem.pos().toShortString();
          };
      text(g, details, 10, 210, BAD);
    } else if (view.inside(mx - MAP_X, my - MAP_Y)) {
      String type = over >= 0 ? "Rail end" : LABELS[menu.map[z * SIZE + x]];
      if (over >= 0) {
        x = R + menu.tips.get(over).pos().getX() - menu.bench.getX();
        z = R + menu.tips.get(over).pos().getZ() - menu.bench.getZ();
      }
      text(
          g,
          type + "   X " + (menu.bench.getX() + x - R) + "   Z " + (menu.bench.getZ() + z - R),
          10,
          210,
          TEXT);
    } else {
      center(g, "Scroll zoom · Drag · RMB reset", 97, 210, MUTED);
    }
  }

  private void text(GuiGraphics g, String s, int x, int y, int color) {
    g.drawString(font, s, x, y, color, false);
  }

  private void center(GuiGraphics g, String s, int x, int y, int color) {
    text(g, s, x - font.width(s) / 2, y, color);
  }

  @Override
  protected void renderLabels(GuiGraphics g, int x, int y) {}

  @Override
  protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
    for (var key : keys) key.active = key.enabled.getAsBoolean();
    g.pose().pushPose();
    g.pose().translate(leftPos, topPos, 0);
    g.fill(-1, -1, 313, 229, 0xff100f10);
    g.fill(0, 0, 312, 228, 0xff925735);
    g.fill(0, 0, 312, 2, 0xffe4ac6b);
    g.fill(3, 3, 309, 225, 0xff162123);
    text(g, "MINE SURVEY", 10, 10, GOLD);
    center(g, view.zoom() + "×", 101, 10, MINT);
    String depth = "Y " + menu.bench.getY();
    text(g, depth, 185 - font.width(depth), 10, MUTED);
    center(g, "RAIL EXTENSION", 248, 10, GOLD);
    map(g, mx - leftPos, my - topPos);
    if (menu.tips.isEmpty()) {
      center(g, "No rail ends", 248, 61, GOLD);
      g.drawWordWrap(
          font,
          Component.literal(
              "Place the bench near the end of a straight railway at the same height. Only loaded"
                  + " terrain is shown."),
          196,
          82,
          104,
          MUTED);
    } else {
      var r = route();
      var dest = r.at(r.length());
      String dir = tip().direction().getName().toUpperCase(Locale.ROOT);
      center(g, dir + " " + (selected + 1) + "/" + menu.tips.size(), 248, 31, TEXT);
      center(
          g,
          tip().twin() ? "Twin track" : MineTrack.get().narrow() ? "Narrow gauge" : "Standard rail",
          248,
          50,
          MUTED);
      text(g, "Distance", 193, 85, MUTED);
      String[] labels = {"Iron", "Planks", MineTrack.get().narrow() ? "Track" : "Rails"};
      for (int i = 0; i < 3; i++) {
        int y = 117 + i * 17;
        var icon =
            new ItemStack(i == 0 ? Items.IRON_INGOT : i == 1 ? Items.OAK_PLANKS : railItem());
        g.renderItem(icon, 193, y);
        text(g, labels[i], 212, y + 4, TEXT);
        int owned = have(minecraft.player, i);
        String tally =
            minecraft.player.isCreative() ? "Free" : Math.min(999, owned) + "/" + r.cost(i);
        text(
            g,
            tally,
            303 - font.width(tally),
            y + 4,
            minecraft.player.isCreative() || owned >= r.cost(i) ? MINT : BAD);
      }
      boolean ok = tip().allowed(option);
      var problem = problem();
      String status = affordable(minecraft.player, r) ? "Ready to build" : "Need materials";
      if (!ok) {
        status = problem == null ? "Route blocked" : problem.reason().label;
        if (problem != null && problem.block() != null) {
          status = problem.block().getName().getString();
          if (font.width(status) > 110) status = font.plainSubstrByWidth(status, 101) + "…";
        }
      }
      center(
          g,
          status,
          248,
          172,
          ok ? allowed() ? MINT : GOLD : BAD);
      center(g, "X " + dest.getX() + "  Z " + dest.getZ(), 248, 210, MUTED);
    }
    g.pose().popPose();
  }
}
