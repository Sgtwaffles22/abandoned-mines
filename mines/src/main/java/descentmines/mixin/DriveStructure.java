package descentmines.mixin;

import com.google.common.collect.Iterables;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.contraptions.render.ClientContraption;
import com.simibubi.create.content.contraptions.render.ClientContraption.RenderedBlocks;
import descentmines.GirderDrive;
import descentmines.GirderMotion;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Exclude the dynamic parts from both Flywheel and Create's cached structure mesh.
 * The virtual world, collisions, glue, and saved block list remain unchanged. */
@Mixin(value = ClientContraption.class, remap = false)
public abstract class DriveStructure {
  @Shadow @Final private Contraption contraption;

  @Inject(method = "getRenderedBlocks", at = @At("RETURN"), cancellable = true)
  private void descentMines$omitDrives(CallbackInfoReturnable<RenderedBlocks> result) {
    if (!(contraption.entity instanceof GantryContraptionEntity car) || !GirderMotion.driven(car)) return;
    var blocks = result.getReturnValue();
    result.setReturnValue(new RenderedBlocks(blocks.lookup(), Iterables.filter(blocks.positions(),
        p -> !blocks.lookup().apply(p).is(GirderDrive.BLOCK.get()))));
  }
}
