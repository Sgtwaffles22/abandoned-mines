package descentmines;

import descentmines.SurveyMenu.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Plan the posts before the permission pass. Nothing is placed by the survey. */
final class RailControls {
  record Target(BlockPos device, BlockPos rail, Direction direction, boolean station) {}
  private final List<Target> devices = new ArrayList<>();
  private final Set<BlockPos> targets = new HashSet<>();
  private final ServerLevel level;
  private final Map<BlockPos, BlockState> blocks;

  RailControls(ServerLevel level, Map<BlockPos, BlockState> blocks) {
    this.level = level;
    this.blocks = blocks;
  }

  private BlockState state(BlockPos pos) {
    var next = blocks.get(pos);
    if (next != null) return next;
    return SurveyMenu.loaded(level, pos) ? level.getBlockState(pos) : null;
  }

  private boolean room(BlockPos pos) {
    var state = state(pos);
    return state != null && (state.isAir() || state.is(Blocks.WAXED_CUT_COPPER)
        || state.is(Blocks.WAXED_CUT_COPPER_SLAB));
  }

  // Opposite heads on one post share a Create signal boundary. A single head
  // on each passing lane reserves that lane for its own direction.
  private boolean post(BlockPos rail, Direction travel, Direction side, boolean paired) {
    if (targets.contains(rail)) return true;
    var straight = travel.getAxis() == Direction.Axis.X ? MineTrack.get().east() : MineTrack.get().south();
    if (state(rail) != straight) return false;
    // The outside ladders sweep a five-block-wide path. In a tunnel use
    // the ceiling if the wall or a neighbouring track rules out a pedestal.
    for (var out : List.of(side, side.getOpposite())) {
      var foot = rail.relative(out, 3);
      if (!room(foot) || !room(foot.above()) || !room(foot.above(2))) continue;
      var base = state(foot.below());
      if (base == null || !base.isSolidRender(level, foot.below())) continue;
      if (nearRail(foot)) continue;
      blocks.put(foot, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
      return heads(foot.above(), rail, travel, paired);
    }
    for (var out : List.of(side, side.getOpposite())) {
      var head = rail.relative(out).above(3);
      if (!room(head) || !room(head.above())) continue;
      if (!paired) blocks.put(head.above(), Blocks.CHAIN.defaultBlockState());
      if (room(head.above(2))) blocks.put(head.above(2), Blocks.CHAIN.defaultBlockState());
      return heads(head, rail, travel, paired);
    }
    return false;
  }

  private boolean nearRail(BlockPos foot) {
    for (var dir : Direction.Plane.HORIZONTAL)
      for (int i = 1; i <= 2; i++) {
        var nearby = state(foot.relative(dir, i));
        if (nearby != null && nearby.is(MineTrack.get().east().getBlock())) return true;
      }
    return false;
  }

  private boolean heads(BlockPos head, BlockPos rail, Direction travel, boolean paired) {
    var signal = MineEquipment.part("track_signal");
    blocks.put(head, signal);
    devices.add(new Target(head, rail, travel, false));
    if (paired) {
      blocks.put(head.above(), signal);
      devices.add(new Target(head.above(), rail, travel.getOpposite(), false));
    }
    targets.add(rail);
    return true;
  }

  Problem plan(Route r, Set<BlockPos> crossings) {
    Direction d = r.exit();
    if (r.upgrade()) {
      if (r.job() == Job.LOOP) {
        for (int sign : new int[] {-1, 1}) {
          for (int lane : new int[] {0, 4}) {
            var rail = r.site(sign * 10, lane);
            if (!post(rail, lane == 0 ? d : d.getOpposite(),
                lane == 0 ? r.side().getOpposite() : r.side(), false))
              return new Problem(Reason.NO_ROOM, rail);
          }
          post(r.site(sign * 21, 0), d, r.side().getOpposite(), true);
        }
      } else {
        int stop = r.stationOffset();
        // Create measures the assembly direction from the stop back toward
        // the wagons. The leading bogey sits one block along this axis.
        devices.add(new Target(r.site(stop, 3).above(), r.site(stop, 0),
            r.right() ? d : d.getOpposite(), true));
        for (int sign : new int[] {-1, 1}) {
          var rail = r.site(sign * (Math.abs(stop) + 1), 0);
          if (!post(rail, d, r.side(), true)) return new Problem(Reason.NO_ROOM, rail);
        }
      }
    }
    if (r.spur() != 0) {
      for (int sign : new int[] {-1, 1})
        post(r.branch(0).relative(d, sign * 4), d, r.branchDirection(), true);
      post(r.branch(5), r.branchDirection(), d, true);
    }
    if (r.crossover()) {
      for (int lane : new int[] {0, 4})
        for (int index : new int[] {2, 14})
          post(r.rail(index, lane), d, lane == 0 ? d.getCounterClockWise() : d.getClockWise(), true);
    }
    for (var at : crossings) {
      for (var approach : Direction.Plane.HORIZONTAL) {
        if (crossings.contains(at.relative(approach, 4))) continue;
        post(at.relative(approach, 4), approach, approach.getClockWise(), true);
      }
    }
    return null;
  }

  void attach(ServerLevel l) {
    for (var device : devices) CreateTargets.bind(l, device);
  }
}
