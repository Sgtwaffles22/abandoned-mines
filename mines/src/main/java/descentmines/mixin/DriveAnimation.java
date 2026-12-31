package descentmines.mixin;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import descentmines.GirderDrive;
import descentmines.GirderMotion;
import descentmines.client.DriveRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Create calls this pass with or without Flywheel. Also works for existing assembled
 * cars, whose saved actor lists predate the drive model. */
@Mixin(value = ContraptionEntityRenderer.class, remap = false)
public abstract class DriveAnimation {
  @Inject(method = "renderActors", at = @At("HEAD"))
  private static void descentMines$drawDrives(Level level, VirtualRenderWorld virtual,
      Contraption contraption, ContraptionMatrices matrices, MultiBufferSource buffers, CallbackInfo ci) {
    if (!(contraption.entity instanceof GantryContraptionEntity car) || !GirderMotion.driven(car)) return;
    for (var entry : contraption.getBlocks().entrySet()) {
      var state = entry.getValue().state();
      if (state.is(GirderDrive.BLOCK.get()))
        DriveRenderer.render(level, car.blockPosition(), entry.getKey(), state,
            matrices.getWorld().m31(), matrices.getModelViewProjection(), buffers);
    }
  }
}
