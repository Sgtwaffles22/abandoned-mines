package descentmines.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import descentmines.MineLift;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Boarding the cage already uses the rider's exact position on the floor. */
@Mixin(ServerPlayer.class)
abstract class LiftBoarding {
  @WrapWithCondition(
      method = "startRiding(Lnet/minecraft/world/entity/Entity;Z)Z",
      at = @At(value = "INVOKE",
          target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V"))
  private boolean descentMines$boardInPlace(
      ServerGamePacketListenerImpl connection, double x, double y, double z, float yaw, float pitch) {
    if (!(((ServerPlayer) (Object) this).getVehicle() instanceof MineLift)) return true;
    connection.resetPosition();
    return false;
  }
}
