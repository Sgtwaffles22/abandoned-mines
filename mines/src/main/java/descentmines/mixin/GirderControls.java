package descentmines.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorControlsHandler;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import descentmines.GirderMotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ElevatorControlsHandler.class, remap = false)
abstract class GirderControls {
  // Create already ray-traced the visible Contraption Controls on an elevator.
  // Accept the whole control shape on driven cars, including the lower face.
  @ModifyExpressionValue(method = "onScroll", at = @At(value = "INVOKE",
      target = "Lcom/simibubi/create/content/contraptions/actors/contraptionControls/ContraptionControlsBlockEntity$ControlsSlot;testHit(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)Z"))
  private static boolean descentMines$controlHit(boolean slotHit,
      @Local AbstractContraptionEntity entity) {
    return slotHit || entity instanceof GantryContraptionEntity gantry && GirderMotion.driven(gantry);
  }
}
