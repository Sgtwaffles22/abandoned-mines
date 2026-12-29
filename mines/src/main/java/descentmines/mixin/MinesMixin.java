package descentmines.mixin;

import descent.*;
import descentmines.MineWorks;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkGenerator.class, priority = 900)
abstract class MinesMixin {
  @Inject(method = "applyBiomeDecoration", at = @At("TAIL"))
  private void descentMines$decorate(
      WorldGenLevel world, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
    if (world instanceof WorldGenRegion region
        && !(region instanceof DistantWork.Region)
        && structures.shouldGenerateStructures()
        && Depth.supported(chunk.getMinBuildHeight())
        && ((ChunkGenerator) (Object) this).getBiomeSource() instanceof Strata source)
      MineWorks.place(region, chunk, structures, source);
  }
}
