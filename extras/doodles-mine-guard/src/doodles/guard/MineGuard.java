package doodles.guard;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.TrackPropagator;
import descentmines.MineWorks;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import org.slf4j.LoggerFactory;

@Mod("doodles_mine_guard")
public final class MineGuard {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("DoodlesMineGuard");
    private static final ThreadLocal<ServerLevel> ACTIVE = new ThreadLocal<>();
    private static final WeakHashMap<ServerLevel,Long> touched = new WeakHashMap<>();
    private static long bounded, deferred, skipped;
    public MineGuard() { LOG.info("Mine track guard ready (1.0.0)"); }
    // Match the survey grid and bottom gallery elevations of Descent Mines 1.2.2.
    private static boolean inGallery(ServerLevel level, BlockPos pos) {
        if (!level.dimension().equals(Level.OVERWORLD) || pos.getY() > 217) return false;
        int gx = Math.floorDiv(pos.getX(),1792), gz = Math.floorDiv(pos.getZ(),1792);
        for (int i = -2; i <= 2; i++) {
            for (int dir = 0; dir < (i == 0 ? 1 : 2); dir++) {
                MineWorks.Site site = MineWorks.site(level,gx+(dir==0?i:0),gz+(dir==1?i:0));
                if (site==null || site.bottom()!=pos.getY()) continue;
                BlockPos local = site.local(pos);
                if (Math.abs(local.getZ())<=128 && local.getX()>=-site.west()-24 && local.getX()<=site.east()+24) return true;
            }
        }
        return false;
    }
    private static boolean sample(long n){return (n & (n-1))==0;}
    public static TrackGraph update(LevelAccessor world, BlockPos pos, BlockState state) {
        if (!(world instanceof ServerLevel level) || !level.getServer().isSameThread() || !inGallery(level,pos))
            return TrackPropagator.onRailAdded(world,pos,state);
        long now=level.getGameTime();
        if (touched.getOrDefault(level,Long.MIN_VALUE)==now) {
            level.scheduleTick(pos,state.getBlock(),1+Math.floorMod(pos.hashCode(),9));
            if (sample(++deferred)) LOG.info("Spread {} mine track updates over later ticks",deferred);
            return null; // TrackBlock.tick discards this result.
        }
        touched.put(level,now);
        ServerLevel previous=ACTIVE.get();
        ACTIVE.set(level);
        try {
            if(sample(++bounded)) LOG.info("Processing mine track update {} at {}",bounded,pos);
            return TrackPropagator.onRailAdded(world,pos,state);
        } finally {
            if(previous==null) ACTIVE.remove(); else ACTIVE.set(previous);
        }
    }
    public static BlockState lookup(BlockGetter world,BlockPos pos) {
        if (world instanceof ServerLevel level && ACTIVE.get()==level) {
            var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if(chunk==null) {
                if(sample(++skipped)) LOG.info("Avoided {} unloaded mine track reads",skipped);
                return Blocks.AIR.defaultBlockState();
            }
            return chunk.getBlockState(pos);
        }
        return world.getBlockState(pos);
    }
}
