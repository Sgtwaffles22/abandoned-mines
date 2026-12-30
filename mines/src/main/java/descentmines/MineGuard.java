package descentmines;

import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.TrackPropagator;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Called only by the optional Create mixins on a dedicated server. */
public final class MineGuard {
  private static final Logger LOG = LoggerFactory.getLogger("AbandonedMines");
  private static final ThreadLocal<ServerLevel> ACTIVE = new ThreadLocal<>();
  private static final WeakHashMap<ServerLevel, Long> LAST_TICK = new WeakHashMap<>();
  private static long bounded, deferred, skipped;

  private static boolean sample(long count) {
    return (count & (count - 1)) == 0;
  }

  // The bench can leave the old survey square or turn away from its axis. Identify
  // the built cross-section in already loaded chunks, including pre-fix extensions.
  // The previous tip also gets scheduled by TunnelPlan, so check its neighbors.
  private static boolean onExtension(ServerLevel level, BlockPos pos, BlockState state) {
    var tracks = MineTrack.get();
    if (!tracks.narrow() || !state.is(tracks.east().getBlock())) return false;
    if (benchSection(level, pos, state)) return true;
    for (Direction d : Direction.Plane.HORIZONTAL) {
      if (benchSection(level, pos.relative(d), state)) return true;
    }
    return false;
  }

  private static boolean benchSection(ServerLevel level, BlockPos pos, BlockState state) {
    var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    if (chunk == null || !chunk.getBlockState(pos).is(state.getBlock())) return false;
    var floor = chunk.getBlockState(pos.below());
    if (!floor.is(Blocks.POLISHED_DEEPSLATE) && !floor.is(BlockTags.PLANKS)) return false;
    var roof = chunk.getBlockState(pos.above(5));
    if (roof.is(Blocks.DEEPSLATE)) return true;
    if (floor.is(Blocks.POLISHED_DEEPSLATE) && (roof.is(Blocks.GLASS) || roof.is(Blocks.GLOWSTONE)))
      return true;
    if (!floor.is(Blocks.POLISHED_DEEPSLATE)) return false;
    return roof.is(Blocks.DEEPSLATE_BRICKS)
        || roof.is(Blocks.POLISHED_BLACKSTONE_BRICKS)
        || roof.is(Blocks.MOSSY_STONE_BRICKS)
        || MineEquipment.isGirder(roof);
  }

  public static TrackGraph update(LevelAccessor world, BlockPos pos, BlockState state) {
    if (!(world instanceof ServerLevel level)
        || !level.getServer().isSameThread()
        || !(MineWorks.inGallery(level, pos) || onExtension(level, pos, state))) {
      return TrackPropagator.onRailAdded(world, pos, state);
    }
    long now = level.getGameTime();
    if (LAST_TICK.getOrDefault(level, Long.MIN_VALUE) == now) {
      level.scheduleTick(pos, state.getBlock(), 1 + Math.floorMod(pos.hashCode(), 9));
      if (sample(++deferred)) LOG.info("Spread {} mine track updates over later ticks", deferred);
      return null; // TrackBlock.tick discards this result in Create 6.0.10.
    }
    LAST_TICK.put(level, now);
    ServerLevel previous = ACTIVE.get();
    ACTIVE.set(level);
    try {
      if (sample(++bounded)) LOG.info("Processing mine track update {}", bounded);
      return TrackPropagator.onRailAdded(world, pos, state);
    } finally {
      if (previous == null) ACTIVE.remove();
      else ACTIVE.set(previous);
    }
  }

  public static BlockState lookup(BlockGetter world, BlockPos pos) {
    if (world instanceof ServerLevel level && ACTIVE.get() == level) {
      var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
      if (chunk == null) {
        if (sample(++skipped)) LOG.info("Avoided {} unloaded mine track reads", skipped);
        return Blocks.AIR.defaultBlockState();
      }
      return chunk.getBlockState(pos);
    }
    return world.getBlockState(pos);
  }
}
