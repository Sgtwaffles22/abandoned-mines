package descentmines.mixin;

import com.simibubi.create.content.trains.entity.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Navigation.class, remap = false)
public abstract class PonySwitch {
  @Inject(method = {"control", "controlSignalScout"}, at = @At("RETURN"), cancellable = true)
  private void descentMines$select(CallbackInfoReturnable<TravellingPoint.ITrackSelector> result) {
    result.setReturnValue(descentmines.Turnouts.selector((Navigation) (Object) this, result.getReturnValue()));
  }
}
