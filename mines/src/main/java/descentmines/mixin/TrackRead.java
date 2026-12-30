package descentmines.mixin;

import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value = ITrackBlock.class, remap = false)
public interface TrackRead {
  @Redirect(
      method = {
        "walkConnectedTracks",
        "getMaterialSimple(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;Lcom/simibubi/create/content/trains/track/TrackMaterial;)Lcom/simibubi/create/content/trains/track/TrackMaterial;"
      },
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/world/level/BlockGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
      require = 2)
  private static BlockState descentMines$read(BlockGetter world, BlockPos pos) {
    return descentmines.MineGuard.lookup(world, pos);
  }
}
