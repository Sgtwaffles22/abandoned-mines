package descentmines;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** Loaded only on a server with narrow gauge tracks. */
final class WagonTransfer {
  private WagonTransfer() {}

  // Both targets are standard inventories. Simulate first and leave surplus in its
  // original slot, including when the last matching stack is almost full.
  private static int move(IItemHandler source, IItemHandler target) {
    int moved = 0;
    for (int slot = 0; slot < source.getSlots(); slot++) {
      var offer = source.extractItem(slot, 64, true);
      if (offer.isEmpty()) continue;
      var rest = ItemHandlerHelper.insertItemStacked(target, offer, true);
      int room = offer.getCount() - rest.getCount();
      if (room == 0) continue;
      var taken = source.extractItem(slot, room, false);
      int count = taken.getCount();
      var leftover = ItemHandlerHelper.insertItemStacked(target, taken, false);
      moved += count - leftover.getCount();
      if (!leftover.isEmpty()) source.insertItem(slot, leftover, false);
    }
    return moved;
  }

  // Match the Pit Pony skip, never an arbitrary locomotive or passenger inventory.
  private static boolean wagon(CarriageContraptionEntity entity, Carriage car) {
    if (!car.isOnTwoBogeys() || car.bogeySpacing != 2 || car.storage == null
        || car.storage.getAllItemStorages().size() != 1) return false;
    if (!(entity.getContraption() instanceof CarriageContraption body)
        || body.hasForwardControls() || body.hasBackwardControls()) return false;
    var bin = car.storage.getAllItemStorages().keySet().iterator().next();
    var blocks = body.getBlocks();
    if (!blocks.containsKey(bin) || !blocks.get(bin).state().is(Blocks.BARREL)) return false;
    int walls = 0;
    for (var side : Direction.Plane.HORIZONTAL) {
      var rim = blocks.get(bin.relative(side));
      if (rim != null && rim.state().is(Blocks.IRON_TRAPDOOR)) walls++;
    }
    return walls == 2;
  }

  static int run(ServerLevel level, BlockPos rail, Direction facing, Container chest, boolean unload) {
    var across = Vec3.atLowerCornerOf(facing.getNormal());
    var origin = Vec3.atBottomCenterOf(rail.above());
    var search = new AABB(rail).inflate(6, 2, 6);
    var cars = new LinkedHashSet<Carriage>();
    Train docked = null;
    for (var entity : level.getEntitiesOfClass(CarriageContraptionEntity.class, search)) {
      var car = entity.getCarriage();
      if (car == null || car.train == null || !wagon(entity, car)) continue;
      var train = car.train;
      if (train.invalid || train.derailed || Math.abs(train.speed) > .0001
          || Create.RAILWAYS.trains.get(train.id) != train) continue;
      var a = car.leadingBogey().getAnchorPosition();
      var b = car.trailingBogey().getAnchorPosition();
      var delta = a.lerp(b, .5).subtract(origin);
      if (Math.abs(delta.y) > .25 || Math.abs(delta.dot(across)) > .25
          || Math.abs(a.subtract(b).dot(across)) > .1 || delta.lengthSqr() > 36) continue;
      if (docked != null && train != docked) return -1;
      docked = train;
      cars.add(car);
    }
    if (cars.isEmpty()) return -1;
    int moved = 0;
    var buffer = new InvWrapper(chest);
    for (var car : cars) {
      var cargo = car.storage.getMountedItems();
      moved += unload ? move(cargo, buffer) : move(buffer, cargo);
    }
    if (moved > 0) {
      chest.setChanged();
      Create.RAILWAYS.markTracksDirty();
    }
    return moved;
  }
}
