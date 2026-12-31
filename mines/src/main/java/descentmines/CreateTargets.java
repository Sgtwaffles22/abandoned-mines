package descentmines;

import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Isolated from the vanilla path. Use the same relative target as Create's placement item. */
final class CreateTargets {
  static void bind(ServerLevel level, RailControls.Target target) {
    var rail = level.getBlockState(target.rail());
    var track = (ITrackBlock) rail.getBlock();
    var axis = track.getTrackAxes(level, target.rail(), rail).getFirst();
    var tag = new CompoundTag();
    tag.put("TargetTrack", NbtUtils.writeBlockPos(target.rail().subtract(target.device())));
    tag.putBoolean("TargetDirection", axis.dot(Vec3.atLowerCornerOf(target.direction().getNormal())) > 0);
    tag.putBoolean("Ortho", true);
    var block = level.getBlockEntity(target.device());
    if (target.station() && block instanceof StationBlockEntity station) {
      station.edgePoint.read(tag, level.registryAccess(), false);
      station.notifyUpdate();
    } else if (!target.station() && block instanceof SignalBlockEntity signal) {
      signal.edgePoint.read(tag, level.registryAccess(), false);
      signal.notifyUpdate();
    } else throw new IllegalStateException("Missing railway device at " + target.device());
  }
}
