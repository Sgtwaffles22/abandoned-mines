package terramines.mixin;

import terramines.client.CrawlerView;
import net.minecraft.client.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CrawlerCamera {
  @Shadow protected abstract void setPosition(Vec3 position);
  @Shadow protected abstract void setRotation(float yaw, float pitch);

  // Override just this frame's viewpoint. The operator stays at their real position.
  @Inject(method="setup",at=@At("RETURN"))
  private void xl8$view(BlockGetter world, Entity player, boolean detached, boolean mirror, float partial, CallbackInfo ci) {
    if (Minecraft.getInstance().screen instanceof CrawlerView view) {
      setRotation(view.rotation(partial),view.tilt(partial));
      setPosition(view.eye(partial));
    } else if (Minecraft.getInstance().screen instanceof terramines.client.StationScreen station && station.live()!=null) {
      setRotation(station.rotation(partial),station.tilt(partial));
      setPosition(station.eye(partial));
    }
  }
}
