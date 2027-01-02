package terramines.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import terramines.MineLift;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Sneaking in a moving cage requests a return trip. Never detach a rider over the shaft. */
@Mixin(Player.class)
abstract class LiftSneak {
  @ModifyExpressionValue(
      method = "rideTick",
      at = @At(value = "INVOKE",
          target = "Lnet/minecraft/world/entity/player/Player;wantsToStopRiding()Z"))
  private boolean terraMines$holdRiders(boolean dismount) {
    return dismount && !(((Player) (Object) this).getVehicle() instanceof MineLift car && car.moving());
  }
}
