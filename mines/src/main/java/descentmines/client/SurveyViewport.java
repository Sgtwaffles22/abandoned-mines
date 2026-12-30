package descentmines.client;

/**
 * Pixel-aligned view of a fixed square survey. Screen coordinates are relative to the map.
 * Integer cell sizes keep the terrain, route and hit tests on the same pixel boundaries.
 */
final class SurveyViewport {
  private final int size;
  private int zoom = 1, left, top;
  private int pressX, pressY, startLeft, startTop;
  private boolean pressed, dragged;

  SurveyViewport(int size) {
    this.size = size;
  }

  int zoom() {
    return zoom;
  }

  int pixelX(int column) {
    return column * zoom - left;
  }

  int pixelY(int row) {
    return row * zoom - top;
  }

  int column(int x) {
    return Math.floorDiv(x + left, zoom);
  }

  int row(int y) {
    return Math.floorDiv(y + top, zoom);
  }

  boolean inside(int x, int y) {
    return x >= 0 && x < size && y >= 0 && y < size;
  }

  private void scroll(int x, int y) {
    int limit = size * (zoom - 1);
    left = Math.clamp(x, 0, limit);
    top = Math.clamp(y, 0, limit);
  }

  void reset() {
    pressed = false;
    zoom = 1;
    scroll(0, 0);
  }

  void center(int column, int row) {
    scroll(column * zoom + zoom / 2 - size / 2, row * zoom + zoom / 2 - size / 2);
  }

  void zoomAt(int x, int y, int direction) {
    pressed = false;
    int old = zoom;
    zoom = Math.clamp(zoom + direction, 1, 8);
    // Scale about the center of the pointed pixel, preserving the block under the cursor.
    scroll((int) ((left + x + .5) * zoom / old) - x, (int) ((top + y + .5) * zoom / old) - y);
  }

  void press(int x, int y) {
    pressX = x;
    pressY = y;
    startLeft = left;
    startTop = top;
    pressed = true;
    dragged = false;
  }

  boolean pressed() {
    return pressed;
  }

  void drag(int x, int y) {
    int dx = x - pressX, dy = y - pressY;
    if (Math.abs(dx) > 2 || Math.abs(dy) > 2) dragged = true;
    if (dragged) scroll(startLeft - dx, startTop - dy);
  }

  boolean releaseIsClick(int x, int y) {
    if (!pressed) return false;
    drag(x, y);
    pressed = false;
    return !dragged && inside(x, y);
  }
}
