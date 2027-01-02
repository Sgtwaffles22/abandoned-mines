package terramines.mixin;

import com.simibubi.create.content.trains.entity.Train;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Supply a driver only for a bench-dispatched Pony. Create still drives the train. */
@Mixin(value = Train.class, remap = false)
public abstract class PonyConductor {
  @Inject(method = {"hasForwardConductor", "hasBackwardConductor"}, at = @At("HEAD"), cancellable = true)
  private void terraMines$driver(CallbackInfoReturnable<Boolean> result) {
    if (terramines.OreHaul.driving((Train) (Object) this)) result.setReturnValue(true);
  }

  @Inject(method = "leaveStation", at = @At("HEAD"))
  private void terraMines$departed(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
    terramines.PonyDispatch.departing((Train) (Object) this);
  }

  @Inject(method = "tick", at = @At("TAIL"))
  private void terraMines$arrived(net.minecraft.world.level.Level level,
      org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
    if (!level.isClientSide) terramines.PonyDispatch.finish((Train) (Object) this);
  }
}
