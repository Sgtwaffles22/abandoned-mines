package descentmines.client;

/**
 * Pixel-aligned view of a scrolling survey. Screen coordinates are relative to the map. Integer
 * cell sizes keep the terrain, route and hit tests on the same pixel boundaries.
 */
final class SurveyViewport {
  private final int size;
  private int zoom = 1, left, top;
  private int minX = -192, maxX = 192, minY = -192, maxY = 192;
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

  void bounds(int minX, int maxX, int minY, int maxY) {
    this.minX = minX;
    this.maxX = maxX;
    this.minY = minY;
    this.maxY = maxY;
    scroll(left, top);
  }

  void pan(int x, int y) {
    scroll(left + x * zoom, top + y * zoom);
  }

  private void scroll(int x, int y) {
    int edge = size * (zoom - 1);
    left = Math.clamp(x, minX * zoom, maxX * zoom + edge);
    top = Math.clamp(y, minY * zoom, maxY * zoom + edge);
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
    scroll(
        (int) Math.floor((left + x + .5) * zoom / old) - x,
        (int) Math.floor((top + y + .5) * zoom / old) - y);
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
