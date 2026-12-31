package descentmines;

import static net.minecraft.world.level.block.Blocks.*;

import descentmines.SurveyMenu.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.Vec3;

/** Existing-line work uses the same snapshot, permission and payment pass as a tunnel. */
final class RailFacilities {
  private final Route route;
  private final Map<BlockPos, BlockState> blocks;
  private final MineTrack track = MineTrack.get();
  private final Direction forward, side;
  private final BlockState straight;

  RailFacilities(Route route, Map<BlockPos, BlockState> blocks) {
    this.route = route;
    this.blocks = blocks;
    forward = route.exit();
    side = route.side();
    straight = forward.getAxis() == Direction.Axis.X ? track.east() : track.south();
  }

  private BlockPos at(int along, int across) {
    return route.site(along, across);
  }

  // Put a complete gallery on the selected side, without rewriting the original line.
  Set<BlockPos> layout(TrackStructures structures) {
    boolean loop = route.job() == Job.LOOP;
    int reach = route.reach();
    for (int i = -reach; i <= reach; i++) {
      boolean frame = Math.floorMod(i, 6) == 3;
      structures.add(at(i, 4), side, 3, 6, DEEPSLATE_BRICKS, i + reach);
      for (int j = 1; j <= 7; j++) {
        BlockPos p = at(i, j);
        blocks.put(p.below(), POLISHED_DEEPSLATE.defaultBlockState());
        for (int y = 0; y < 6; y++) blocks.put(p.above(y), AIR.defaultBlockState());
        blocks.put(p.above(6), (frame ? DEEPSLATE_BRICKS : DEEPSLATE).defaultBlockState());
        if (loop && j == 7 || !loop && (j == 7 || Math.abs(i) == reach && j >= 3)) {
          for (int y = 0; y < 6; y++)
            blocks.put(p.above(y), (y == 2 ? WAXED_CUT_COPPER : DEEPSLATE_BRICKS).defaultBlockState());
        }
      }
      if (frame) {
        for (int y = 0; y < 6; y++) blocks.put(at(i, loop ? 7 : 6).above(y), POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        blocks.put(at(i, 5).above(5), OCHRE_FROGLIGHT.defaultBlockState());
      }
    }
    structures.finish();
    // A wet gallery must leave the connection to the dry main tunnel open.
    for (int i = -reach; i <= reach; i++)
      for (int y = 0; y < 6; y++) blocks.remove(at(i, 0).above(y));
    if (loop) return passingLoop();
    platform();
    return Set.of();
  }

  private void platform() {
    for (int i = 1 - route.reach(); i < route.reach(); i++) {
      for (int j = 3; j <= 6; j++) {
        var p = at(i, j);
        if (blocks.get(p).isAir())
          blocks.put(p, (j == 3 ? WAXED_CUT_COPPER : POLISHED_DEEPSLATE).defaultBlockState());
      }
      if (Math.abs(i) == 2)
        blocks.put(at(i, 3), WAXED_CUT_COPPER_SLAB.defaultBlockState());
    }
    for (int i : new int[] {-5, 5}) {
      blocks.put(at(i, 5).above(4), CHAIN.defaultBlockState());
      blocks.put(at(i, 5).above(5), CHAIN.defaultBlockState());
      blocks.put(at(i, 5).above(3), LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }
    if (track.narrow()) {
      blocks.put(at(route.stationOffset(), 3).above(), MineEquipment.part("track_station"));
    } else {
      blocks.put(at(route.stationOffset(), 3).above(), CARTOGRAPHY_TABLE.defaultBlockState());
    }
    if (route.job().freight()) {
      int pitch = WagonLayout.LONG.pitch;
      for (int i : new int[] {-pitch, 0, pitch}) dock(blocks, at(i, 3), side, route.job() != Job.UNLOAD);
      if (route.job() == Job.MINE) miningRig();
    } else {
      for (int i : new int[] {-6, -5, -4, 4, 5, 6})
        blocks.put(at(i, 4).above(), track.narrow() ? MineEquipment.part("light_gray_seat")
            : SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, side));
      blocks.put(at(0, 5).above(), CRAFTING_TABLE.defaultBlockState());
    }
  }

  // The gearbox drives the outward drill and the return belt from one input shaft.
  private void miningRig() {
    int k = route.right() ? 1 : -1;
    String axis = forward.getAxis().getName();
    String face = side.getName();
    blocks.put(at(k, 7).above(3), MineEquipment.part("mechanical_drill", "facing", face));
    blocks.put(at(k, 6).above(3), MineEquipment.part("gearbox", "axis", "y"));
    blocks.put(at(2*k, 6).above(3), MineEquipment.part("shaft", "axis", axis));
    blocks.put(at(3*k, 6).above(3), AIR.defaultBlockState());
    blocks.put(at(2*k, 5).above(), MineEquipment.part("item_vault", "axis", axis));
    blocks.put(at(2*k, 5), WAXED_CUT_COPPER.defaultBlockState());
    for (int j = 6; j >= 4; --j) {
      blocks.put(at(0, j).above(3), MineEquipment.part("belt", "facing", side.getOpposite().getName(),
          "part", j == 6 ? "start" : j == 4 ? "end" : "middle", "slope", "horizontal"));
      blocks.put(at(0, j).above(2), MineEquipment.part("metal_girder", "axis", side.getAxis().getName()));
    }
    blocks.put(at(0, 4).above(4), MineEquipment.part("andesite_belt_funnel", "facing", face, "shape", "pulling"));
  }

  static void dock(Map<BlockPos, BlockState> blocks, BlockPos p, Direction side, boolean load) {
    int bin = load ? 4 : 0;
    blocks.put(p.above(2), MineEquipment.part("portable_storage_interface", "facing", side.getOpposite().getName()));
    blocks.put(p.above(load ? 3 : 1), MineEquipment.part("chute", "facing", "down"));
    blocks.put(p.above(bin), MineEquipment.part("item_vault", "axis", side.getClockWise().getAxis().getName()));
    blocks.put(p.relative(side).above(bin), MineEquipment.part("andesite_funnel", "facing", side.getName(),
        "extracting", Boolean.toString(!load)));
    if (!load) {
      blocks.put(p.relative(side).below(), MineEquipment.part("depot"));
      blocks.put(p.relative(side, 2), WAXED_CUT_COPPER_SLAB.defaultBlockState());
    }
  }

  private Set<BlockPos> passingLoop() {
    for (int i = -12; i <= 12; i++) blocks.put(at(i, 4), straight);
    for (int sign : new int[] {-1, 1}) {
      if (track.narrow()) {
        blocks.put(at(sign * 20, 0), MineCurve.anchor(straight));
        blocks.put(at(sign * 12, 4), MineCurve.anchor(straight));
      } else {
        // A lever at either end switches the vanilla T between the two routes.
        int end = sign * 12;
        blocks.put(at(end, -1).below(), POLISHED_DEEPSLATE.defaultBlockState());
        Direction inward = sign < 0 ? forward : forward.getOpposite();
        for (int j = 1; j <= 3; j++)
          blocks.put(at(end, j), side.getAxis() == Direction.Axis.X ? track.east() : track.south());
        blocks.put(at(end, 4), straight.setValue(RailBlock.SHAPE, TunnelPlan.bend(inward, side.getOpposite())));
        blocks.put(at(end, 0), straight.setValue(RailBlock.SHAPE, TunnelPlan.bend(inward.getOpposite(), side)));
        blocks.put(at(end, -1), LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR)
            .setValue(LeverBlock.FACING, side));
      }
    }
    int anchor = track.narrow() ? 20 : 12;
    return Set.of(at(-anchor, 0), at(anchor, 0));
  }

  Problem check(ServerLevel level) {
    for (int i = -route.reach(); i <= route.reach(); i++) {
      var p = at(i, 0);
      if (!SurveyMenu.loaded(level, p)) return new Problem(Reason.UNLOADED, p);
      if (level.getBlockState(p) != straight) return new Problem(Reason.STRAIGHT, p);
    }
    return null;
  }

  void connect(ServerLevel level) {
    if (route.job() != Job.LOOP) return;
    for (int sign : new int[] {-1, 1}) {
      var main = at(sign * 20, 0);
      var branch = at(sign * 12, 4);
      var tangent = Vec3.atLowerCornerOf(forward.getNormal()).scale(-sign);
      MineCurve.connect(level, main, branch, tangent, tangent.reverse(), true);
      MineCurve.connect(level, branch, main, tangent.reverse(), tangent, false);
    }
  }
}
