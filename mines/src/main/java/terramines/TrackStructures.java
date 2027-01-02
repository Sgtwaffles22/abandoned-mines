package terramines;

import terramines.internal.terracore.LoadedChunks;
import static net.minecraft.world.level.block.Blocks.*;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Shape the roof and foundations before the normal permission and snapshot pass. */
final class TrackStructures {
  private record Slice(BlockPos center, Direction across, int radius, int roof, Block masonry, int index) {
    BlockPos at(int offset) {
      return center.relative(across, offset);
    }
  }

  private final List<Slice> slices = new ArrayList<>();
  private final Map<BlockPos, BlockState> plan;
  private final ServerLevel level;
  boolean glass, bridge;

  TrackStructures(ServerLevel level, Map<BlockPos, BlockState> plan) {
    this.level = level;
    this.plan = plan;
  }

  void add(BlockPos center, Direction across, int radius, int roof, Block brick, int index) {
    slices.add(new Slice(center, across, radius, roof, brick, index));
  }

  // Never request chunk generation from a preview. The standard plan check
  // reports missing chunks and lets the player survey them first.
  private BlockState read(BlockPos p) {
    var chunk = LoadedChunks.at(level, p);
    return chunk == null ? null : chunk.getBlockState(p);
  }

  private boolean water(BlockPos p) {
    var state = read(p);
    return state != null && state.getFluidState().is(FluidTags.WATER);
  }

  private boolean open(BlockPos p) {
    var state = read(p);
    return state != null && !level.isOutsideBuildHeight(p)
        && (state.isAir() || state.liquid());
  }

  void finish() {
    var lights = new HashSet<BlockPos>();
    boolean previousWet = false;
    for (var s : slices) {
      boolean wet = false, gap = false;
      for (int j = -s.radius - 1; j <= s.radius + 1; j++) {
        var at = s.at(j);
        for (int h = -1; h <= s.roof + 1 && !wet; h++) wet = water(at.above(h));
        if (!gap && Math.abs(j) <= s.radius)
          gap = open(at.below(2)) && open(at.below(3)) && open(at.below(4));
      }
      if (gap) span(s);
      if (wet) {
        glass = true;
        for (int j = -s.radius; j <= s.radius; j++)
          plan.put(s.at(j).above(s.roof), GLASS.defaultBlockState());
        var apex = s.center.above(s.roof);
        if (!previousWet || s.index % 5 == 0) lights.add(apex);
        if (plan.get(apex.below()).is(LANTERN)) plan.put(apex.below(), AIR.defaultBlockState());
        for (int side : new int[] {-s.radius - 1, s.radius + 1})
          for (int h = 0; h < s.roof; h++) {
            var wall = s.at(side).above(h);
            if (!plan.containsKey(wall) && open(wall)) plan.put(wall, GLASS.defaultBlockState());
          }
      }
      previousWet = wet;
    }
    for (var at : lights) plan.put(at, GLOWSTONE.defaultBlockState());
    // Include exposed end faces, steps on slopes and the outside of bends.
    // Subsequent extensions cut through their own temporary glass end cap.
    var seal = new HashSet<BlockPos>();
    for (var entry : plan.entrySet()) {
      if (!entry.getValue().isAir()) continue;
      for (var d : Direction.Plane.HORIZONTAL) {
        var neighbor = entry.getKey().relative(d);
        if (!plan.containsKey(neighbor) && water(neighbor)) seal.add(neighbor);
      }
    }
    for (var at : seal) plan.put(at, GLASS.defaultBlockState());
  }

  private void span(Slice s) {
    bridge = true;
    int phase = Math.floorMod(s.index - 4, 8);
    int distance = Math.min(phase, 8 - phase);
    // A continuous pair of stepped masonry arches, tied together under the deck.
    for (int side : new int[] {-s.radius, s.radius}) {
      var foot = s.at(side);
      int depth = 5 - Math.min(3, distance);
      for (int h = 2; h <= depth; h++) {
        if (!open(foot.below(h))) break;
        plan.putIfAbsent(foot.below(h), s.masonry.defaultBlockState());
      }
      if (distance != 0) continue;
      // Only add a pier when we have found a footing. Over deeper abysses
      // the arch spans the opening without a hanging column.
      int bottom = 2;
      while (bottom <= 128 && open(foot.below(bottom))) bottom++;
      var base = foot.below(bottom);
      var state = read(base);
      if (bottom > 128 || state == null || !state.isSolid()) continue;
      for (int h = 2; h < bottom; h++)
        plan.putIfAbsent(foot.below(h), s.masonry.defaultBlockState());
    }
    if (distance == 0 || distance == 4)
      for (int j = -s.radius; j <= s.radius; j++) {
        var beam = s.at(j).below(2);
        if (open(beam)) plan.putIfAbsent(beam, s.masonry.defaultBlockState());
      }
  }
}
