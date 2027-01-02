package terramines.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import terramines.client.CrawlerLights;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockLightEngine.class)
abstract class CrawlerEmission {
  @ModifyReturnValue(method="getEmission",at=@At("RETURN"))
  private int xl8$lamps(int original,long pos,BlockState state) {
    return CrawlerLights.emission(this,pos,original);
  }
}
