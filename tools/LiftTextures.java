import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/** Original pixel tiles for a 16 texel per block mine cage. Run from the source root. */
class LiftTextures {
  static Random r = new Random(741290);

  static int tint(int c, int d) {
    int a = 0;
    for (int i = 0; i < 24; i += 8) a |= Math.clamp(((c >> i) & 255) + d, 0, 255) << i;
    return a;
  }

  static void make(int style, String name) throws Exception {
    int[] base = {
      new int[] {0xad7140, 0xc87b52, 0x488b80}[style],
      new int[] {0x68402a, 0x443e41, 0x334a50}[style],
      new int[] {0xc4914d, 0xe8864e, 0x72bba6}[style],
      0x827973,
      0xedaa38,
      0xffdc78,
      0x2c2420,
      0x96efbc
    };
    var art = new BufferedImage(256, 128, BufferedImage.TYPE_INT_RGB);
    for (int k = 0; k < 8; k++)
      for (int y = 0; y < 64; y++)
        for (int x = 0; x < 64; x++) {
          int i = x % 16, j = y % 16, c = base[k], d = r.nextInt(17) - 8;
          if (style == 0 && k < 2) {
            int a = (k == 0 ? y : x) % 6, b = (k == 0 ? x : y);
            d += a == 0 ? -40 : a == 1 ? 23 : a == 5 ? -16 : 0;
            d += ((b / 5 + a * 9 + y / 6 + x / 6) % 4 - 2) * 6;
            if (k == 0 && (x + 12 * (y / 6)) % 24 == 0) d = -53;
            if (k == 0 && (x + 12 * (y / 6)) % 24 == 2 && a == 3) c = 0x4b3024;
          } else if (k < 4) {
            int n = k == 2 ? 6 : 16;
            int u = x % n, v = y % n;
            if (u == 0 || v == 0) d -= 46;
            else if (u == 1 || v == 1) d += 31;
            else if (u == n - 1 || v == n - 1) d -= 21;
            if (k == 2 && (u == 2 || u == 3) && (v == 2 || v == 3))
              c = v == 2 ? 0xffdf99 : 0x634631;
            if (k == 0) {
              int a = Math.min(i, 15 - i), b = Math.min(j, 15 - j);
              if (a == 2 && b == 2) c = 0x462d22;
              if (a > 3 && b > 3 && ((i + j) % 6 == 0)) d += 15;
            }
            if (style > 0 && k != 3 && r.nextInt(28) == 0) d -= 26;
          } else if (k == 4) {
            if (((x + y) / 4) % 2 == 0) c = 0x322b27;
            if (j == 0 || j == 3) d -= 37;
          } else if (k == 5) {
            c = new int[] {0xffdc7a, 0xffbd5e, 0x92e7ec}[style];
            if (x % 8 > 0 && x % 8 < 7 && y % 6 > 0 && y % 6 < 5)
              c = style == 2 ? 0xddffff : 0xfff7c7;
          } else if (k == 6) {
            if (i % 4 == 0) d += 10;
          }
          art.setRGB(x + 64 * (k % 4), y + 64 * (k / 4), tint(c, d));
        }
    var file =
        new File("mines/src/main/resources/assets/descent_mines/textures/entity/" + name + ".png");
    file.getParentFile().mkdirs();
    ImageIO.write(art, "png", file);
  }

  public static void main(String[] args) throws Exception {
    make(0, "timber");
    make(1, "copper");
    make(2, "verdigris");
  }
}
