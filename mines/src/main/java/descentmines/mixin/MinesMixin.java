package descentmines.mixin;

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
        && structures.shouldGenerateStructures()
        && Level.OVERWORLD.equals(region.getLevel().dimension()))
      MineWorks.place(region, chunk, structures);
  }
}
