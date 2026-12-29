package descentmines;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Explicit, local upgrade for the old one-block openings. Never edit a save on chunk load. */
public final class SpurRepair {
  private SpurRepair() {}

  public static int run(CommandSourceStack src) {
    var l = src.getLevel();
    var here = BlockPos.containing(src.getPosition());
    var count = repair(l, here);
    if (count == 0) {
      src.sendFailure(
          Component.literal(
              "Stand on an old mine spur near the paired posts. No matching supports found."));
    } else {
      src.sendSuccess(
          () -> Component.literal("Widened " + count + " old support frames. Track left intact."),
          true);
    }
    return count;
  }

  static int repair(ServerLevel level, BlockPos here) {
    int tx = Math.floorDiv(here.getX(), MineWorks.TILE * 16);
    int tz = Math.floorDiv(here.getZ(), MineWorks.TILE * 16);
    for (int i = tx - 2; i <= tx + 2; i++) {
      var s = MineWorks.oldLayout(level, MineWorks.site(level, i, tz));
      if (s == null || Math.abs(here.getY() - s.bottom()) > 1) continue;
      int x = here.getX() - s.x();
      for (var b : MineWorks.branches(s, x, x)) {
        int sign = Integer.signum(b.spur());
        int distance = (x - b.x()) * sign;
        if (Math.abs(here.getZ() - s.z() - b.junction()) > 2
            || distance < 0
            || distance >= Math.abs(b.spur())) continue;
        int changed = 0;
        for (int n = 4; n < Math.abs(b.spur()); n++) {
          int u = b.x() + n * sign;
          if (Math.floorMod(u, 6) != 0) continue;
          var p = s.at(u, s.bottom(), b.junction());
          if (widenFrame(level, p, s.kind())) changed++;
        }
        // Only excavate a surveyed spur after proving its legacy origin.
        if (changed > 0) {
          for (int n = 3; n < Math.abs(b.spur()); n++) {
            var p = s.at(b.x() + n * sign, s.bottom(), b.junction());
            openShoulders(level, p, s.kind());
          }
        }
        return changed;
      }
    }
    return 0;
  }

  private static Block wall(MineWorks.Kind kind) {
    return switch (kind) {
      case PINE -> COBBLED_DEEPSLATE;
      case COPPER -> DEEPSLATE_BRICKS;
      case FLOOD -> MOSSY_STONE_BRICKS;
    };
  }

  private static boolean rock(BlockState state, Block wall) {
    if (state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
    return state.isAir()
        || state.is(wall)
        || state.is(DEEPSLATE)
        || state.is(TUFF)
        || state.is(STONE)
        || state.is(GRANITE)
        || state.is(ANDESITE)
        || state.is(DIORITE)
        || state.is(CALCITE)
        || state.is(DRIPSTONE_BLOCK)
        || state.is(BASALT)
        || state.is(ROOTED_DIRT)
        || state.is(CLAY)
        || state.is(MOSS_BLOCK)
        || state.is(DIRT)
        || state.is(PACKED_ICE)
        || state.is(BLUE_ICE)
        || state.is(SMOOTH_BASALT)
        || state.is(BLACKSTONE);
  }

  private static boolean hasRail(ServerLevel l, BlockPos p) {
    if (!l.hasChunkAt(p.north(3)) || !l.hasChunkAt(p.south(3))) return false;
    var rail = l.getBlockState(p);
    return rail.is(MineTrack.get().east().getBlock()) || rail.is(RAIL);
  }

  private static void openShoulders(ServerLevel l, BlockPos p, MineWorks.Kind kind) {
    if (!hasRail(l, p)) return;
    Block floor =
        switch (kind) {
          case PINE -> SPRUCE_PLANKS;
          case COPPER -> POLISHED_DEEPSLATE;
          case FLOOD -> DARK_OAK_PLANKS;
        };
    for (int side : new int[] {-2, 2}) {
      var edge = p.offset(0, 0, side);
      if (!l.getBlockState(edge.below()).is(floor)) continue;
      for (int h = 0; h < 4; h++) {
        var pos = edge.above(h);
        var state = l.getBlockState(pos);
        if (state.isAir() || !rock(state, wall(kind))) continue;
        // Avoid opening an old sealed wall into liquid.
        var outer = pos.offset(0, 0, side / 2);
        if (!l.getBlockState(outer).getFluidState().isEmpty()) continue;
        l.setBlock(pos, AIR.defaultBlockState(), 2);
      }
    }
  }

  private static boolean widenFrame(ServerLevel l, BlockPos p, MineWorks.Kind kind) {
    if (!hasRail(l, p)) return false;
    Block post =
        switch (kind) {
          case PINE -> SPRUCE_LOG;
          case COPPER -> POLISHED_BLACKSTONE_BRICKS;
          case FLOOD -> DARK_OAK_LOG;
        };
    Block wall = wall(kind);
    // Match both original legs, footings and the complete five-block header.
    for (int z = -2; z <= 2; z++) if (!l.getBlockState(p.offset(0, 4, z)).is(post)) return false;
    for (int side : new int[] {-1, 1}) {
      if (!l.getBlockState(p.offset(0, -1, side)).is(wall)) return false;
      for (int dy = 0; dy < 4; dy++)
        if (l.getBlockState(p.offset(0, dy, side)) != post.defaultBlockState()) return false;
    }
    var light = l.getBlockState(p.above(3));
    if (!light.isAir()
        && !(light.is(LANTERN)
            && light.getValue(LanternBlock.HANGING)
            && light.getFluidState().isEmpty()
            && l.getBlockState(p.above(5)).is(wall))) return false;
    if (!l.getBlockState(p.above()).isAir() || !l.getBlockState(p.above(2)).isAir()) return false;
    var pole = MineEquipment.column(post.defaultBlockState());
    // Check the entire replacement span before touching either leg. Preserve ores, machines,
    // containers and fluids. Explicitly refuse to place a new upright through an entity.
    for (int z = -3; z <= 3; z++) {
      boolean end = Math.abs(z) == 3;
      var cap = p.offset(0, 5, z);
      var top = l.getBlockState(cap);
      var beam = MineEquipment.beam(false, end, post.defaultBlockState());
      if (top != beam && !rock(top, wall)) return false;
      if (Math.abs(z) < 2) continue;
      for (int h = 0; h < (end ? 5 : 4); h++) {
        var q = p.offset(0, h, z);
        var state = l.getBlockState(q);
        if (end && state == pole) continue;
        if (!rock(state, wall)) return false;
        if (end && state.isAir() && !l.isUnobstructed(pole, q, CollisionContext.empty()))
          return false;
      }
    }
    for (int z = -3; z <= 3; z++) {
      boolean end = Math.abs(z) == 3;
      l.setBlock(p.offset(0, 5, z), MineEquipment.beam(false, end, post.defaultBlockState()), 2);
      if (z == 0) continue;
      if (end && l.getBlockState(p.offset(0, -1, z)).isAir())
        l.setBlock(p.offset(0, -1, z), wall.defaultBlockState(), 2);
      for (int h = 0; h <= 4; h++)
        l.setBlock(p.offset(0, h, z), end ? pole : AIR.defaultBlockState(), 2);
    }
    l.setBlock(p.above(4), light, 2);
    if (!light.isAir()) l.setBlock(p.above(3), AIR.defaultBlockState(), 2);
    return true;
  }
}
