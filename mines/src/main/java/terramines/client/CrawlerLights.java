package terramines.client;

import terramines.CrawlerMotor;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/** Client light sources live for a single tick. No blocks or saved light data on the server. */
public final class CrawlerLights {
  private static Long2IntOpenHashMap live=new Long2IntOpenHashMap(), next=new Long2IntOpenHashMap();
  private static volatile Object engine;
  public static int emission(Object instance,long pos,int original) {
    return instance==engine ? Math.max(original,live.get(pos)) : original;
  }

  static void sample(CrawlerMotor motor) {
    if (motor.driveSpeed()==0) return;
    var base=motor.position();
    var forward=motor.forward();
    if (motor.lights()) {
      var start=base.add(0,2.9,0);
      for (int i=0;i<=10;i++) {
        Vec3 spot=start.add(forward.scale(3+i*.5)).add(0,-.12*i,0);
        var pos=BlockPos.containing(spot);
        if (!motor.getLevel().hasChunkAt(pos) || motor.getLevel().getBlockState(pos).canOcclude()) break;
        if (i%4==0 || i==10) put(pos,15-i/3);
      }
    }
    var tail=BlockPos.containing(base.subtract(forward.scale(3.8)).add(0,1.7,0));
    if (motor.getLevel().hasChunkAt(tail)) put(tail,motor.reversing()?14:6);
  }
  private static void put(BlockPos pos,int strength) {
    long key=pos.asLong();
    if (next.get(key)<strength) next.put(key,strength);
  }

  static void update() {
    var mc=Minecraft.getInstance();
    if (mc.level==null) {
      engine=null;
      live.clear(); next.clear();
      return;
    }
    if (mc.isPaused()) return;
    var light=mc.level.getLightEngine();
    var current=light.getLayerListener(LightLayer.BLOCK);
    if (current!=engine) {
      engine=current;
      live.clear();
    }
    var old=live;
    live=next;
    next=old;
    for (long key:old.keySet()) if (!live.containsKey(key)) light.checkBlock(BlockPos.of(key));
    // Chunk light packets can arrive after a parked machine first starts ticking.
    for (long key:live.keySet()) {
      var pos=BlockPos.of(key);
      if (old.get(key)!=live.get(key) || mc.level.getBrightness(LightLayer.BLOCK,pos)<live.get(key))
        light.checkBlock(pos);
    }
    next.clear();
  }
}
