package terramines;

import java.lang.reflect.*;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.Vec3;

/** Optional Create bridge. Only loaded when the installed narrow track has been resolved. */
final class MineCurve {
  private static final String API = "com.simibubi.create.content.trains.track.";
  private static final Method pair, connections, material;
  private static final Constructor<?> curve;

  static {
    try {
      Class<?> c = Class.forName("net.createmod.catnip.data.Couple");
      pair = c.getMethod("create", Object.class, Object.class);
      connections = Class.forName(API + "TrackBlockEntity").getMethod("getConnections");
      material = Class.forName(API + "ITrackBlock").getMethod("getMaterial");
      curve =
          Class.forName(API + "BezierConnection")
              .getConstructor(
                  c, c, c, c, boolean.class, boolean.class, Class.forName(API + "TrackMaterial"));
    } catch (ReflectiveOperationException ex) {
      throw new IllegalStateException("Incompatible Create curve API", ex);
    }
  }

  private static Object both(Object a, Object b) throws ReflectiveOperationException {
    return pair.invoke(null, a, b);
  }

  private static Vec3 start(BlockPos p, Vec3 tangent) {
    return Vec3.atBottomCenterOf(p).add(tangent.scale(.5));
  }

  static BlockState straight(BlockState state) {
    var turn = (BooleanProperty) state.getBlock().getStateDefinition().getProperty("turn");
    return state.setValue(turn, false);
  }

  static BlockState anchor(BlockState state) {
    var turn = (BooleanProperty) state.getBlock().getStateDefinition().getProperty("turn");
    return state.setValue(turn, true);
  }

  static BlockState cross(ServerLevel level, BlockPos pos, BlockState existing, BlockState added) {
    var track = (com.simibubi.create.content.trains.track.ITrackBlock) existing.getBlock();
    return track.overlay(level, pos, existing, added);
  }

  // Do not load another chunk or call live train graph code in a worldgen worker.
  // Each endpoint knows the full curve, with one primary for rendering and drops.
  @SuppressWarnings("unchecked")
  static void connect(
      LevelAccessor world, BlockPos here, BlockPos there, Vec3 axis, Vec3 other, boolean primary) {
    var state = world.getBlockState(here);
    if (state.getBlock() != MineTrack.get().east().getBlock() && state.getBlock() != MineTrack.surface().east().getBlock()) return;
    var anchor = anchor(state);
    if (state != anchor) world.setBlock(here, anchor, 2);
    BlockEntity tile = world.getBlockEntity(here);
    if (tile == null) throw new IllegalStateException("Missing curve anchor at " + here);
    try {
      Vec3 up = new Vec3(0, 1, 0);
      var connection =
          curve.newInstance(
              both(here, there),
              both(start(here, axis), start(there, other)),
              both(axis, other),
              both(up, up),
              primary,
              false,
              material.invoke(state.getBlock()));
      if (world instanceof ServerLevel) {
        tile.getClass()
            .getMethod("addConnection", curve.getDeclaringClass())
            .invoke(tile, connection);
        tile.setChanged();
      } else ((Map<BlockPos, Object>) connections.invoke(tile)).put(there, connection);
      world.scheduleTick(here, state.getBlock(), 2);
    } catch (ReflectiveOperationException ex) {
      throw new IllegalStateException("Cannot attach mine turnout", ex);
    }
  }
}
