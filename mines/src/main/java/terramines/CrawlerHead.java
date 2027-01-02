package terramines;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server collision for the disc and projecting pilot cone, in chassis coordinates. */
final class CrawlerHead {
  static boolean touches(Vec3 base, Vec3 forward, AABB box) {
    Vec3 delta=box.getCenter().subtract(base);
    double rx=box.getXsize()/2, rz=box.getZsize()/2;
    double reach=Math.abs(forward.x)*rx+Math.abs(forward.z)*rz;
    double along=delta.dot(forward);
    if (along+reach<2.52 || along-reach>4.02) return false;
    double across=Math.max(0,Math.abs(delta.x*forward.z-delta.z*forward.x)
        -Math.abs(forward.z)*rx-Math.abs(forward.x)*rz);
    double dy=Math.max(0,Math.abs(delta.y-2.02)-box.getYsize()/2);
    double radius=along-reach<=3.45 ? 1.94 : .52;
    return across*across+dy*dy <= radius*radius;
  }

  private static void hurt(ServerLevel level, ServerPlayer driver, LivingEntity target, float damage) {
    if (target instanceof ServerPlayer player && (player.isCreative()
        || player!=driver && (!level.getServer().isPvpAllowed() || !driver.canHarmPlayer(player)))) return;
    if (level.mayInteract(driver,target.blockPosition()))
      target.hurt(level.damageSources().playerAttack(driver),damage);
  }

  // Test the two lower runs individually, including all four separating axes.
  // Call only after a successful move. Cutting in place must never crush anything.
  static void runOver(CrawlerMotor motor,ServerLevel level,ServerPlayer driver) {
    Vec3 base=motor.position(), f=motor.forward();
    double c=Math.abs(f.z),s=Math.abs(f.x);
    for (var target : level.getEntitiesOfClass(LivingEntity.class,new AABB(base,base).inflate(5,2.5,5))) {
      if (!target.isAlive() || target.isSpectator()) continue;
      AABB box=target.getBoundingBox();
      double rx=box.getXsize()/2,rz=box.getZsize()/2;
      Vec3 d=box.getCenter().subtract(base);
      double z=d.dot(f);
      if (z < -3.91-s*rx-c*rz || z > 2.33+s*rx+c*rz) continue;
      boolean left=d.x*f.z-d.z*f.x>0;
      double ground=base.y+motor.treadLift(left)+Math.clamp(z,-3.46,1.88)
          *Math.tan(Math.toRadians(motor.pitchDegrees()+motor.treadSlope(left)));
      if (box.maxY<=ground-.1 || box.minY>=ground+1.12) continue;
      double x=d.x*f.z-d.z*f.x;
      double side=Math.copySign(1.5,x);
      if (Math.abs(x-side)>.46+c*rx+s*rz
          || Math.abs(d.x-side*f.z+.79*f.x)>rx+c*.46+s*3.12
          || Math.abs(d.z+side*f.x+.79*f.z)>rz+s*.46+c*3.12) continue;
      hurt(level,driver,target,24);
    }
  }

  static boolean engaged(CrawlerMotor motor, ServerLevel level, ServerPlayer driver, float rpm) {
    Vec3 base=motor.position(), forward=motor.forward();
    base=base.add(forward.scale(motor.extension())).add(0,motor.headLift(),0);
    Vec3 hub=base.add(forward.scale(3.25)).add(0,2,0);
    boolean occupied=false;
    for (var target:level.getEntitiesOfClass(LivingEntity.class,new AABB(hub,hub).inflate(2.4))) {
      if (!target.isAlive() || target.isSpectator() || !touches(base,forward,target.getBoundingBox())) continue;
      occupied=true;
      hurt(level,driver,target,Math.clamp(rpm/8,4,20));
    }
    return occupied;
  }
}
