package descentmines.mixin;

import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.TrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value = TrackBlock.class, remap = false)
public abstract class TrackTick {
  @Redirect(
      method = "tick",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lcom/simibubi/create/content/trains/track/TrackPropagator;onRailAdded(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lcom/simibubi/create/content/trains/graph/TrackGraph;"),
      require = 1)
  private TrackGraph descentMines$update(LevelAccessor level, BlockPos pos, BlockState state) {
    return descentmines.MineGuard.update(level, pos, state);
  }
}
