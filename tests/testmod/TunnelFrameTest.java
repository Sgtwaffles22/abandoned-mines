package testmod;

import static net.minecraft.world.level.block.Blocks.*;

import descentmines.MineWorks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;

/** Inspect generated supports at the first branch on either side of a fresh mine. */
public final class TunnelFrameTest {
  private TunnelFrameTest() {}

  public static void run(
      ServerLevel level, MineWorks.Site s, int x, int dir, int junction, int spur) {
    Block brick =
        switch (s.kind()) {
          case PINE -> DEEPSLATE_BRICKS;
          case COPPER -> POLISHED_BLACKSTONE_BRICKS;
          case FLOOD -> MOSSY_STONE_BRICKS;
        };
    Block fallback =
        switch (s.kind()) {
          case PINE -> SPRUCE_LOG;
          case COPPER -> POLISHED_BLACKSTONE_BRICKS;
          case FLOOD -> DARK_OAK_LOG;
        };
    boolean create = ModList.get().isLoaded("create");
    Block steel =
        create
            ? BuiltInRegistries.BLOCK
                .getOptional(ResourceLocation.parse("create:metal_girder"))
                .orElseThrow()
            : fallback;
    int sign = Integer.signum(spur);
    // Outside the cistern, first turnout and station. Main posts have decorative bases and caps.
    frame(level, s, 48 * sign, 10, s.kind() == MineWorks.Kind.COPPER ? 5 : 3, false, true, brick);
    int z = 10 + 7 * dir;
    while (z % 7 != 0) z += dir;
    frame(level, s, x, z, 3, true, false, brick);
    int n = 0;
    for (int distance = 5; distance < Math.abs(spur); distance++) {
      int u = x + sign * distance;
      if (u % 6 != 0) continue;
      frame(level, s, u, junction, 3, false, false, steel);
      n++;
    }
    if (n == 0) throw new AssertionError("No spur frame tested");
    System.out.println(
        "PROBE supports "
            + s.kind()
            + " "
            + s.rotation()
            + " main/branch "
            + brick
            + " spurs "
            + n
            + " "
            + steel);
  }

  private static void frame(
      ServerLevel level,
      MineWorks.Site s,
      int x,
      int z,
      int radius,
      boolean acrossX,
      boolean main,
      Block expected) {
    for (int i = -radius; i <= radius; i++) {
      int a = acrossX ? x + i : x, b = acrossX ? z : z + i;
      for (int h = Math.abs(i) == radius ? 0 : 5; h <= 5; h++) {
        if (main && (h == 0 || h == 4)) continue;
        var at = s.at(a, s.bottom() + h, b);
        var state = level.getBlockState(at);
        if (!state.is(expected))
          throw new AssertionError("Expected " + expected + " at " + at + ", found " + state);
      }
    }
  }
}
