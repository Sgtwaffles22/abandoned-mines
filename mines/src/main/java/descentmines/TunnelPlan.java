package descentmines;

import static net.minecraft.world.level.block.Blocks.*;

import descentmines.SurveyMenu.Problem;
import descentmines.SurveyMenu.Reason;
import descentmines.SurveyMenu.Route;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Draw a complete section before changing the world. Only the server owns this plan. */
final class TunnelPlan {
  private static final TagKey<Block> CREATE_TRACKS =
      TagKey.create(Registries.BLOCK, ResourceLocation.parse("create:tracks"));
  private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
  private static final int FLAGS =
      Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
  private final Route route;
  private final Set<BlockPos> existingAnchors;
  private final Set<BlockPos> curveEnds = new HashSet<>();
  private final Set<BlockPos> crossings = new HashSet<>();
  final TrackStructures structures;

  // The Long Descent uses these as cave floors, seams and vegetation. Keep the
  // list for the terrain colors and replacement warning. It never vetoes a cut.
  private static final Set<Block> CAVE_MATERIALS =
      Set.of(
          GRAVEL, DIRT, CLAY, CALCITE, DRIPSTONE_BLOCK, POINTED_DRIPSTONE, SMOOTH_BASALT,
          BASALT, BLACKSTONE, PACKED_ICE, BLUE_ICE, MYCELIUM, RED_MUSHROOM, BROWN_MUSHROOM,
          MUSHROOM_STEM, RED_MUSHROOM_BLOCK, BROWN_MUSHROOM_BLOCK, ROOTED_DIRT, MOSS_BLOCK,
          MOSS_CARPET, AZALEA, AZALEA_LEAVES, SHORT_GRASS, HANGING_ROOTS, GLOW_LICHEN,
          AMETHYST_BLOCK, AMETHYST_CLUSTER, MAGMA_BLOCK);

  static boolean rock(BlockState s) {
    return s.is(BlockTags.BASE_STONE_OVERWORLD)
        || s.is(Tags.Blocks.ORES)
        || CAVE_MATERIALS.contains(s.getBlock());
  }

  private static boolean cap(BlockState s) {
    return s.is(COBBLED_DEEPSLATE) || s.is(DEEPSLATE_BRICKS) || s.is(MOSSY_STONE_BRICKS);
  }

  // Inherit the last support across grades and bends, including legacy steel spurs.
  private static Block support(ServerLevel l, SurveyMenu.Tip tip) {
    for (int i = 0; i < 8; i++) {
      var p = tip.pos().relative(tip.direction(), -i).above(5);
      if (!SurveyMenu.loaded(l, p)) break;
      for (int dy = -1; dy <= 2; dy++) {
        var state = l.getBlockState(p.above(dy));
        if (state.is(POLISHED_BLACKSTONE_BRICKS) || MineEquipment.isGirder(state))
          return POLISHED_BLACKSTONE_BRICKS;
        if (state.is(DEEPSLATE_BRICKS) || state.is(MOSSY_STONE_BRICKS)) return state.getBlock();
      }
    }
    var site = MineWorks.at(l, tip.pos());
    return site == null ? DEEPSLATE_BRICKS : MineWorks.supportBrick(site.kind());
  }

  TunnelPlan(ServerLevel l, Route r) {
    structures = new TrackStructures(l, blocks);
    route = r;
    var tip = r.tip();
    Direction forward = tip.direction();
    int radius = tip.twin() ? 4 : 2;
    Block brick = tip.existing() ? POLISHED_BLACKSTONE_BRICKS : support(l, tip);
    var track = MineTrack.get();
    Map<BlockPos, BlockState> rails = new LinkedHashMap<>();
    if (track.narrow()) {
      if (r.spur() != 0) {
        curveEnds.add(r.branch(3));
        for (int sign : new int[] {-1, 1}) curveEnds.add(r.branch(0).relative(forward, sign * 3));
      }
      if (r.crossover() || r.rise() != 0 || r.turns()) {
        for (int lane = 0; lane <= (tip.twin() ? 4 : 0); lane += 4) {
          curveEnds.add(r.rail(r.crossover() ? 4 : r.anchorIn(), lane));
          curveEnds.add(r.rail(r.crossover() ? 12 : r.anchorOut(lane), lane));
        }
      }
    }
    // An existing line keeps its rails, floor, walls and fittings. Capture just the
    // new curve anchors so permissions, occupied checks and rollback cover them too.
    if (tip.existing() && track.narrow()) {
      var anchor = MineCurve.anchor(forward.getAxis() == Direction.Axis.X ? track.east() : track.south());
      if (r.crossover()) {
        for (int lane : new int[] {0, 4}) {
          rails.put(r.rail(4, lane), anchor);
          rails.put(r.rail(12, lane), anchor);
        }
      } else {
        rails.put(r.branch(0).relative(forward, -3), anchor);
        rails.put(r.branch(0).relative(forward, 3), anchor);
      }
    }
    existingAnchors = !tip.existing() ? Set.of() : track.narrow()
        ? Set.copyOf(rails.keySet()) : Set.of(r.branch(0));
    for (int i = 1; !tip.existing() && i <= r.length(); i++) {
      Direction d = r.heading(i);
      var side = d.getClockWise();
      boolean span = track.narrow() && r.rise() != 0 && i > 1 && i < r.rampEnd();
      var bed = span ? tip.pos().relative(forward, i).above(r.bedHeight(i)) : r.at(i);
      var center = bed.relative(side, tip.twin() ? 2 : 0);
      boolean pitched = span || r.rise() != 0 && !track.narrow()
          && (r.height(i + 1) > r.height(i) || r.height(i - 1) > r.height(i));
      int roof = pitched ? 6 : 5;
      structures.add(center, side, radius, roof, brick, i);
      // Keep all uprights outside the swept path of the two concentric arcs.
      boolean frame = r.turns() && tip.twin() ? i == 1 || i % 8 == 6 && i >= 14 : i % 8 == 4;
      for (int j = -radius; j <= radius; j++) {
        var p = center.relative(side, j);
        lane(p, brick, frame, roof);
      }
      if (frame) {
        for (int dx : new int[] {-radius - 1, radius + 1}) {
          var foot = center.relative(side, dx);
          blocks.put(foot.below(), brick.defaultBlockState());
          var post = brick.defaultBlockState();
          for (int h = 0; h <= roof; h++) blocks.put(foot.above(h), post);
        }
        blocks.put(
            center.above(roof - 1), LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
      }
      if (r.turns() && i == r.pivot()) {
        for (int delta = 1; delta <= radius; delta++)
          structures.add(center.relative(forward, delta), side, radius, 5, brick, i + delta);
        for (int a = -radius; a <= radius; a++)
          for (int b = -radius; b <= radius; b++)
            lane(center.offset(a, 0, b), brick, false, 5);
      }
    }
    for (int off = 0; !tip.existing() && off <= (tip.twin() ? 4 : 0); off += 4) {
      for (int i = 1; i <= r.laneLength(off); i++) {
        if (track.narrow() && (r.turns() || r.rise() != 0)
            && i > r.anchorIn() && i < r.anchorOut(off)) continue;
        Direction d = r.turns() && i > r.corner(off) ? r.exit() : forward;
        var state = d.getAxis() == Direction.Axis.X ? track.east() : track.south();
        if (r.turns() && i == r.corner(off))
          state = state.setValue(RailBlock.SHAPE, bend(forward.getOpposite(), r.exit()));
        if (!track.narrow() && r.rise() != 0
            && (r.height(i + 1) > r.height(i) || r.height(i - 1) > r.height(i))) {
          var uphill = r.height(i + 1) > r.height(i) ? d : d.getOpposite();
          state = state.setValue(RailBlock.SHAPE, switch (uphill) {
            case EAST -> RailShape.ASCENDING_EAST;
            case WEST -> RailShape.ASCENDING_WEST;
            case NORTH -> RailShape.ASCENDING_NORTH;
            case SOUTH -> RailShape.ASCENDING_SOUTH;
            default -> throw new IllegalArgumentException("Vertical track");
          });
        }
        rails.put(r.rail(i, off), state);
      }
    }
    if (r.spur() != 0) {
      var side = r.branchDirection();
      var branchRail = side.getAxis() == Direction.Axis.X ? track.east() : track.south();
      for (int i = 1; i <= Math.abs(r.spur()); i++) {
        var center = r.branch(i);
        boolean frame = i % 8 == 4;
        structures.add(center, forward, 2, 5, POLISHED_BLACKSTONE_BRICKS, i);
        for (int j = -2; j <= 2; j++)
          lane(center.relative(forward, j), POLISHED_BLACKSTONE_BRICKS, frame, 5);
        if (frame) {
          for (int j : new int[] {-3, 3})
            for (int h = -1; h <= 5; h++)
              blocks.put(center.relative(forward, j).above(h), POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
          blocks.put(center.above(4), LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
        if (!track.narrow() || i >= 3) rails.put(center, branchRail);
      }
      if (!track.narrow()) {
        var lever = LEVER.defaultBlockState()
            .setValue(LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
            .setValue(LeverBlock.FACING, side);
        blocks.put(r.branch(-1), lever);
        rails.put(r.branch(0), branchRail.setValue(RailBlock.SHAPE, bend(forward.getOpposite(), side)));
      }
    }
    structures.finish();
    blocks.putAll(rails);
  }

  private void lane(BlockPos p, Block brick, boolean frame, int roof) {
    blocks.put(p.below(), POLISHED_DEEPSLATE.defaultBlockState());
    for (int h = 0; h < roof; h++) blocks.put(p.above(h), AIR.defaultBlockState());
    blocks.put(p.above(roof), (frame ? brick : DEEPSLATE).defaultBlockState());
  }

  private static RailShape bend(Direction a, Direction b) {
    boolean east = a == Direction.EAST || b == Direction.EAST;
    boolean south = a == Direction.SOUTH || b == Direction.SOUTH;
    if (east) return south ? RailShape.SOUTH_EAST : RailShape.NORTH_EAST;
    return south ? RailShape.SOUTH_WEST : RailShape.NORTH_WEST;
  }

  Problem preview(ServerLevel l) {
    return check(l, null);
  }

  // Recheck the entire switch, including unchanged rails, immediately before payment.
  private Problem checkJunction(ServerLevel l) {
    var track = MineTrack.get();
    var axis = route.tip().direction().getAxis();
    var straight = axis == Direction.Axis.X ? track.east() : track.south();
    int reach = route.crossover() ? 4 : track.narrow() ? 3 : 1;
    for (int lane = 0; lane <= (route.tip().twin() ? 4 : 0); lane += 4) {
      for (int i = 8 - reach; i <= 8 + reach; i++) {
        var at = route.rail(i, lane);
        if (!SurveyMenu.loaded(l, at)) return new Problem(Reason.UNLOADED, at);
        var state = l.getBlockState(at);
        if (state != straight)
          return new Problem(state.is(straight.getBlock()) ? Reason.JUNCTION : Reason.STRAIGHT, at);
      }
    }
    return null;
  }

  // Merge before checking permissions. The tunnel cut also touches the approach
  // rails and sometimes plans a solid support post in their headroom.
  private Problem mergeTracks(ServerLevel l) {
    var track = MineTrack.get();
    var rail = track.east().getBlock();
    for (var entry : blocks.entrySet()) {
      var at = entry.getKey();
      if (existingAnchors.contains(at)) continue;
      var chunk = l.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
      if (chunk == null) return new Problem(Reason.UNLOADED, at);
      var old = chunk.getBlockState(at);
      if (old.isAir() || !(old.is(rail) || old.is(BlockTags.RAILS) || old.is(CREATE_TRACKS))) continue;
      var next = entry.getValue();
      if (next.is(rail)) {
        if (old == next) continue;
        if (curveEnds.contains(at)) return new Problem(Reason.JUNCTION, at);
        if (track.crossing(old)) {
          entry.setValue(old);
          continue;
        }
        if (!track.narrow() || !(old == track.east() && next == track.south()
            || old == track.south() && next == track.east()))
          return new Problem(Reason.JUNCTION, at);
        var diamond = MineCurve.cross(l, at, old, next);
        if (!track.crossing(diamond)) return new Problem(Reason.JUNCTION, at);
        entry.setValue(diamond);
        crossings.add(at);
      } else {
        // Never bury a line under a grade or cut through a curve's open span.
        if (at.getY() != route.tip().pos().getY() || route.rise() != 0)
          return new Problem(Reason.JUNCTION, at);
        entry.setValue(old);
        for (int h = 1; h <= 4; h++) {
          var above = at.above(h);
          var planned = blocks.get(above);
          if (planned != null && !planned.isAir()) blocks.replace(above, AIR.defaultBlockState());
        }
      }
    }
    return null;
  }

  private Problem check(ServerLevel l, ServerPlayer player) {
    Problem warning = null;
    var tip = route.tip();
    if (tip.existing()) {
      var issue = checkJunction(l);
      if (issue != null) return issue;
    }
    var conflict = mergeTracks(l);
    if (conflict != null) return conflict;
    for (var e : blocks.entrySet()) {
      var at = e.getKey();
      if (l.isOutsideBuildHeight(at) || !l.getWorldBorder().isWithinBounds(at))
        return new Problem(Reason.WORLD_LIMIT, at);
      if (!SurveyMenu.loaded(l, at)) return new Problem(Reason.UNLOADED, at);
      if (player != null && !l.mayInteract(player, at))
        return new Problem(Reason.PROTECTED, at);
      var old = l.getBlockState(at);
      boolean anchor = existingAnchors.contains(at) || crossings.contains(at);
      if (old == e.getValue()) continue;
      if (old.is(SurveyBench.BLOCK.get())) return new Problem(Reason.BENCH, at);
      // Keep the first matching plank floor and ignore ordinary end caps in the warning.
      boolean first =
          at.get(tip.direction().getAxis())
              == tip.pos().relative(tip.direction()).get(tip.direction().getAxis());
      if (first && at.getY() == tip.pos().getY() - 1 && old.is(BlockTags.PLANKS)) {
        e.setValue(old);
        continue;
      }
      if (player == null && !anchor && warning == null && (old.hasBlockEntity()
          || !old.getFluidState().isEmpty()
          || old.getDestroySpeed(l, at) < 0
          || !(old.isAir() || rock(old) || first && cap(old))))
        warning = new Problem(Reason.BLOCK, at, old.getBlock());
      if (player != null) {
        if (!old.isAir()
            && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, at, old, player)).isCanceled())
          return new Problem(Reason.DENIED, at);
        if (!e.getValue().isAir()
            && !l.getEntities(
                    (net.minecraft.world.entity.Entity) null,
                    new AABB(at),
                    entity -> !entity.isSpectator() && entity.isAlive())
                .isEmpty()) return new Problem(Reason.OCCUPIED, at);
      }
    }
    return warning;
  }

  static String build(ServerPlayer p, Route r) {
    var l = p.serverLevel();
    var plan = new TunnelPlan(l, r);
    var error = plan.check(l, p);
    if (error != null) return error.description();
    if (l.captureBlockSnapshots || !l.capturedBlockSnapshots.isEmpty() || l.restoringBlockSnapshots)
      return "Construction busy. Try again.";
    List<BlockSnapshot> edits = new ArrayList<>();
    boolean committed = false;
    try {
      l.captureBlockSnapshots = true;
      try {
        for (var e : plan.blocks.entrySet()) {
          if (l.getBlockState(e.getKey()) != e.getValue()
              && !l.setBlock(e.getKey(), e.getValue(), FLAGS)) return "Could not place the tunnel.";
        }
      } finally {
        l.captureBlockSnapshots = false;
        edits.addAll(l.capturedBlockSnapshots);
        l.capturedBlockSnapshots.clear();
      }
      if (edits.isEmpty()
          || EventHooks.onMultiBlockPlace(p, edits, Direction.UP)
          || !SurveyMenu.affordable(p, r)) return "Construction cancelled. No materials spent.";
      for (var snapshot : edits) {
        BlockPos at = snapshot.getPos();
        var state = snapshot.getCurrentState();
        state.onPlace(l, at, snapshot.getState(), false);
        l.markAndNotifyBlock(at, l.getChunkAt(at), snapshot.getState(), state, FLAGS, 512);
      }
      if (MineTrack.get().narrow()) {
        if (r.spur() != 0) {
          var head = r.branch(3);
          var back = Vec3.atLowerCornerOf(r.branchDirection().getOpposite().getNormal());
          for (int sign : new int[] {-1, 1}) {
            var at = r.branch(0).relative(r.exit(), sign * 3);
            var tangent = Vec3.atLowerCornerOf(r.exit().getNormal()).scale(-sign);
            MineCurve.connect(l, at, head, tangent, back, true);
            MineCurve.connect(l, head, at, back, tangent, false);
          }
        }
        for (int off : new int[] {0, 4}) {
          if (off != 0 && !r.tip().twin()) break;
          var side = r.tip().direction().getClockWise();
          if (r.crossover() || r.rise() != 0 || r.turns()) {
            var a = r.rail(r.crossover() ? 4 : r.anchorIn(), off);
            var b = r.crossover() ? r.rail(12, 4 - off) : r.rail(r.anchorOut(off), off);
            var enter = Vec3.atLowerCornerOf(r.tip().direction().getNormal());
            var exit = Vec3.atLowerCornerOf(r.exit().getOpposite().getNormal());
            MineCurve.connect(l, a, b, enter, exit, true);
            MineCurve.connect(l, b, a, exit, enter, false);
          }
          var start = r.tip().pos().relative(side, off);
          l.scheduleTick(start, MineTrack.get().east().getBlock(), 2);
        }
      }
      SurveyMenu.pay(p, r);
      committed = true;
    } catch (RuntimeException ex) {
      com.mojang.logging.LogUtils.getLogger()
          .error("Mine extension failed at {}", r.tip().pos(), ex);
      return "Construction failed. No materials spent.";
    } finally {
      if (!committed) {
        l.restoringBlockSnapshots = true;
        try {
          for (var change : edits.reversed()) change.restore(FLAGS);
        } finally {
          l.restoringBlockSnapshots = false;
        }
      }
    }
    l.playSound(null, p.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, .5f, 1.1f);
    return null;
  }
}
