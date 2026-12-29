package descentmines.mixin;

import descentmines.MineLift;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lithium 0.15 finds collidable entities through section storage, which omits
 * NeoForge multipart children. Only add solid volumes of adjacent mine lifts.
 * Leave the fast path and the contents of Lithium's own lists untouched.
 */
@Pseudo
@Mixin(targets="net.caffeinemc.mods.lithium.common.world.WorldHelper", remap=false)
abstract class LithiumLiftMixin {
  @Inject(method="getEntitiesForCollision(Lnet/minecraft/world/level/EntityGetter;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/entity/Entity;)Ljava/util/List;", at=@At("RETURN"), cancellable=true, require=0)
  private static void descentMines$includeLift(EntityGetter getter,AABB box,Entity mover,
      CallbackInfoReturnable<List<Entity>> result) {
    if (!(getter instanceof Level level) || mover instanceof MineLift
        || !nearShaft(box.minX, box.maxX) || !nearShaft(box.minZ, box.maxZ)) return;
    var parts=level.getPartEntities();
    if(parts.isEmpty()) return;
    var original=result.getReturnValue();
    List<Entity> withParts=null;
    for(var part:parts) {
      if (!(part.getParent() instanceof MineLift car) || car==mover || part==mover
          || !part.getBoundingBox().intersects(box) || !part.canBeCollidedWith()
          || original.contains(part)) continue;
      if(withParts==null) withParts=new java.util.ArrayList<>(original);
      withParts.add(part);
    }
    if(withParts!=null) result.setReturnValue(withParts);
  }
  // All three shaft plans are centered at local (8.5, 8.5), deck edges 7 and 10.
  private static boolean nearShaft(double min, double max) {
    return Math.floor((min-10)/16) < Math.floor((max-7)/16);
  }
}
