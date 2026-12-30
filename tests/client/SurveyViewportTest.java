package descentmines.client;

import java.util.Random;

/** No Minecraft runtime needed. Checks the same integer transform used for drawing and clicking. */
public final class SurveyViewportTest {
  private static void check(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  public static void main(String[] args) {
    var view = new SurveyViewport(177);
    var random = new Random(177);
    for (int i = 0; i < 10000; i++) {
      int x = random.nextInt(177), y = random.nextInt(177);
      int column = view.column(x), row = view.row(y);
      view.zoomAt(x, y, 1);
      check(view.column(x) == column && view.row(y) == row);
      check(view.pixelX(column) <= x && x < view.pixelX(column + 1));
      check(view.pixelY(row) <= y && y < view.pixelY(row + 1));
      check(view.zoom() >= 1 && view.zoom() <= 8);
      view.press(x, y);
      view.drag(x + 230, y - 300);
      check(!view.releaseIsClick(x, y));
      view.press(x, y);
      check(view.releaseIsClick(x, y));
      view.press(x, y);
      int dx = random.nextInt(501) - 250, dy = random.nextInt(501) - 250;
      view.drag(x + dx, y + dy);
      view.releaseIsClick(x + dx, y + dy);
      if (random.nextBoolean()) view.zoomAt(x, y, -1);
      check(view.column(0) >= 0 && view.row(0) >= 0);
      check(view.column(176) <= 176 && view.row(176) <= 176);
      if (i % 20 == 0) view.reset();
    }
    view.reset();
    check(view.zoom() == 1 && view.column(0) == 0 && view.row(176) == 176);
    view.zoomAt(22, 33, 1);
    view.center(120, 128);
    check(view.column(88) == 120 && view.row(88) == 128);
    view.press(88, 88);
    view.drag(110, 100);
    check(view.column(110) == 120 && view.row(100) == 128);
    check(!view.releaseIsClick(110, 100));
    System.out.println("Survey viewport passed 10,000 zoom, pan and click checks");
  }
}
