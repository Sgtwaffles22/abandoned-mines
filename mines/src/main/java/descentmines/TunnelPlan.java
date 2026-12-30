package descentmines;

import static net.minecraft.world.level.block.Blocks.*;

import descentmines.SurveyMenu.Problem;
import descentmines.SurveyMenu.Reason;
import descentmines.SurveyMenu.Route;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.BlockTags;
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
  private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
  private static final int FLAGS =
      Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
  private final Route route;

  // The Long Descent uses these as cave floors, seams and vegetation. Keep the
  // list explicit so ordinary building blocks and machinery still stop a cut.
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

  // Carry a spur's steel frames around bends and through later orders.
  private static boolean steelSpur(ServerLevel l, SurveyMenu.Tip tip) {
    if (tip.twin() || !MineEquipment.AVAILABLE) return false;
    var girder = MineEquipment.part("metal_girder");
    if (girder == null) return false;
    for (int i = 0; i < 8; i++) {
      var p = tip.pos().relative(tip.direction(), -i).above(5);
      if (!SurveyMenu.loaded(l, p)) break;
      if (l.getBlockState(p).is(girder.getBlock())) return true;
    }
    return false;
  }

  private TunnelPlan(ServerLevel l, Route r) {
    route = r;
    var tip = r.tip();
    Direction forward = tip.direction();
    int radius = tip.twin() ? 4 : 2;
    var site = MineWorks.at(l, tip.pos());
    Block brick =
        site != null && site.bottom() == tip.pos().getY()
            ? MineWorks.supportBrick(site.kind())
            : DEEPSLATE_BRICKS;
    boolean steel = steelSpur(l, tip);
    var track = MineTrack.get();
    Map<BlockPos, BlockState> rails = new LinkedHashMap<>();
    for (int i = 1; i <= r.length(); i++) {
      Direction d = i <= 8 ? forward : r.exit();
      var side = d.getClockWise();
      var center = r.at(i).relative(side, tip.twin() ? 2 : 0);
      boolean frame = i % 8 == 4;
      for (int j = -radius; j <= radius; j++) {
        var p = center.relative(side, j);
        lane(p, brick, frame);
      }
      if (frame) {
        for (int dx : new int[] {-radius - 1, radius + 1}) {
          var foot = center.relative(side, dx);
          blocks.put(foot.below(), brick.defaultBlockState());
          var post =
              steel ? MineEquipment.column(brick.defaultBlockState()) : brick.defaultBlockState();
          for (int h = 0; h <= 5; h++) blocks.put(foot.above(h), post);
        }
        if (steel) {
          String axis = side.getAxis().getName();
          var beam = MineEquipment.part("metal_girder", axis, "true");
          var end = MineEquipment.part("metal_girder", axis, "true", "bottom", "true");
          for (int j = -radius - 1; j <= radius + 1; j++)
            blocks.put(center.relative(side, j).above(5), Math.abs(j) > radius ? end : beam);
        }
        blocks.put(
            center.above(4), LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
      }
      if (r.turns() && i == 8) {
        // Clear the outer corner and the inside of the Create curve.
        for (int a = -2; a <= 2; a++)
          for (int b = -2; b <= 2; b++) lane(center.offset(a, 0, b), brick, false);
      }
      if (track.narrow() && r.turns() && Math.abs(i - 8) < 3) continue;
      var state = d.getAxis() == Direction.Axis.X ? track.east() : track.south();
      if (r.turns() && i == 8)
        state = state.setValue(RailBlock.SHAPE, bend(forward.getOpposite(), r.exit()));
      rails.put(r.at(i), state);
      if (tip.twin()) rails.put(r.at(i).relative(side, 4), state);
    }
    blocks.putAll(rails);
  }

  private void lane(BlockPos p, Block brick, boolean frame) {
    blocks.put(p.below(), POLISHED_DEEPSLATE.defaultBlockState());
    for (int h = 0; h <= 4; h++) blocks.put(p.above(h), AIR.defaultBlockState());
    blocks.put(p.above(5), (frame ? brick : DEEPSLATE).defaultBlockState());
  }

  private static RailShape bend(Direction a, Direction b) {
    boolean east = a == Direction.EAST || b == Direction.EAST;
    boolean south = a == Direction.SOUTH || b == Direction.SOUTH;
    if (east) return south ? RailShape.SOUTH_EAST : RailShape.NORTH_EAST;
    return south ? RailShape.SOUTH_WEST : RailShape.NORTH_WEST;
  }

  static Problem preview(ServerLevel l, Route route) {
    return new TunnelPlan(l, route).check(l, null);
  }

  private Problem check(ServerLevel l, ServerPlayer player) {
    var tip = route.tip();
    for (var e : blocks.entrySet()) {
      var at = e.getKey();
      if (l.isOutsideBuildHeight(at) || !l.getWorldBorder().isWithinBounds(at))
        return new Problem(Reason.WORLD_LIMIT, at);
      if (!SurveyMenu.loaded(l, at)) return new Problem(Reason.UNLOADED, at);
      if (player != null && !l.mayInteract(player, at))
        return new Problem(Reason.PROTECTED, at);
      var old = l.getBlockState(at);
      if (old == e.getValue()) continue;
      // Only the first cut can remove a generated masonry end wall.
      boolean first =
          at.get(tip.direction().getAxis())
              == tip.pos().relative(tip.direction()).get(tip.direction().getAxis());
      if (first && at.getY() == tip.pos().getY() - 1 && old.is(BlockTags.PLANKS)) {
        e.setValue(old);
        continue;
      }
      if (old.hasBlockEntity()
          || !old.getFluidState().isEmpty()
          || old.getDestroySpeed(l, at) < 0
          || !(old.isAir() || rock(old) || first && cap(old)))
        return new Problem(Reason.BLOCK, at, old.getBlock());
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
    return null;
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
        if (r.turns()) {
          var a = r.at(5);
          var b = r.at(11);
          var enter = Vec3.atLowerCornerOf(r.tip().direction().getNormal());
          var exit = Vec3.atLowerCornerOf(r.exit().getOpposite().getNormal());
          MineCurve.connect(l, a, b, enter, exit, true);
          MineCurve.connect(l, b, a, exit, enter, false);
        }
        for (int off : new int[] {0, 4}) {
          if (off != 0 && !r.tip().twin()) break;
          var start = r.tip().pos().relative(r.tip().direction().getClockWise(), off);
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
