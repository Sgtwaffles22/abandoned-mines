package descentmines.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import descentmines.MineLift;
import java.util.stream.Stream;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the normal passenger-list broadcast. Only skip the subsequent dismount teleports. */
@Mixin(ServerEntity.class)
abstract class LiftArrival {
  @Shadow @Final private Entity entity;

  @ModifyExpressionValue(
      method = "sendChanges",
      at = @At(value = "INVOKE",
          target = "Lnet/minecraft/server/level/ServerEntity;removedPassengers(Ljava/util/List;Ljava/util/List;)Ljava/util/stream/Stream;"))
  private Stream<Entity> descentMines$leaveInPlace(Stream<Entity> removed) {
    if (!(entity instanceof MineLift)) return removed;
    removed.forEach(rider -> {
      if (rider instanceof ServerPlayer player) player.connection.resetPosition();
    });
    return Stream.empty();
  }
}
