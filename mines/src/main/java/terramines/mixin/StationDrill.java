package terramines.mixin;

import com.simibubi.create.content.kinetics.base.BlockBreakingKineticBlockEntity;
import com.simibubi.create.content.kinetics.drill.DrillBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The station controls its cutter's 3x3 pass. Prevent a second, unmetered cut at the center. */
@Mixin(value = BlockBreakingKineticBlockEntity.class, remap = false)
public abstract class StationDrill {
  @Inject(method = "shouldRun", at = @At("HEAD"), cancellable = true)
  private void terraMines$station(CallbackInfoReturnable<Boolean> result) {
    if ((Object) this instanceof DrillBlockEntity drill
        && terramines.LegacyData.read(drill.getPersistentData(),"TerraStationDrill").getBoolean("TerraStationDrill")) result.setReturnValue(false);
  }
}
