package descentmines;

import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.TrackPropagator;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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

  public static TrackGraph update(LevelAccessor world, BlockPos pos, BlockState state) {
    if (!(world instanceof ServerLevel level)
        || !level.getServer().isSameThread()
        || !MineWorks.inGallery(level, pos)) {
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
