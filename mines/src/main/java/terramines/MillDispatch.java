package terramines;

import com.simibubi.create.content.contraptions.elevator.*;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.redstone.analogLever.AnalogLeverBlockEntity;
import com.simibubi.create.content.redstone.thresholdSwitch.ThresholdSwitchBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;

/** Automatic floor requests only. Create moves every stack through the two docks. */
final class MillDispatch {
  // Only original Beta 12 contacts carry the mill tag.
  private static final int MILL_HEIGHT = 13;
  private static final String WAIT = "terra_mines:batch_ticks";

  static void docked(GantryContraptionEntity lift, ElevatorContraption car,
      ElevatorColumn column, int floor) {
    var level = lift.level();
    var landing = column.contactAt(floor);
    if (!level.hasChunkAt(landing) ||
        !(level.getBlockEntity(landing) instanceof ElevatorContactBlockEntity contact)) return;
    var tag = contact.getPersistentData();
    for (String k : new String[]{"terra_mines:mill","terra_mines:intake","terra_mines:rotation"})
      LegacyData.read(tag,k);
    if (!tag.contains("terra_mines:mill")) return;
    int mine = tag.getInt("terra_mines:intake"), mill = tag.getInt("terra_mines:mill");
    var rotation = Rotation.values()[tag.getInt("terra_mines:rotation") & 3];
    var dial = column.contactAt(mill - MILL_HEIGHT).offset(new BlockPos(2, 2, 1).rotate(rotation));
    var sensor = column.contactAt(mine).offset(new BlockPos(-1, 4, 1).rotate(rotation));
    var state = LegacyData.read(lift.getPersistentData(),WAIT);
    if (!level.hasChunkAt(dial) || !level.hasChunkAt(sensor)
        || !(level.getBlockEntity(dial) instanceof AnalogLeverBlockEntity lever)
        || lever.getState() == 0
        || !(level.getBlockEntity(sensor) instanceof ThresholdSwitchBlockEntity threshold)
        || !column.getContacts().contains(column.contactAt(mine))
        || !column.getContacts().contains(column.contactAt(mill))) {
      state.remove(WAIT);
      return;
    }
    var items = car.getStorage().getAllItems();
    if (items == null || items.getSlots() == 0) return;
    boolean empty = true, full = true;
    for (int i = 0; i < items.getSlots(); i++) {
      var stack = items.getStackInSlot(i);
      if (!stack.isEmpty()) empty = false;
      if (stack.isEmpty() || stack.getCount() < Math.min(items.getSlotLimit(i), stack.getMaxStackSize()))
        full = false;
      if (!empty && !full) break;
    }
    int elapsed = state.getInt(WAIT) + 5;
    if (floor == mine && !empty && !full && elapsed < lever.getState() * 20) {
      state.putInt(WAIT, elapsed);
      return;
    }
    state.remove(WAIT);
    if (floor == mill && !empty || floor == mine && empty) return;
    if (!empty) column.target(mill);
    else {
      // A chute can hold the entire first batch before the switch samples the vault.
      var inlet = sensor.offset(new BlockPos(-1, -1, 0).rotate(rotation));
      if (floor == mill || threshold.shouldBePowered() || level.hasChunkAt(inlet)
          && level.getBlockEntity(inlet) instanceof com.simibubi.create.content.logistics.chute.ChuteBlockEntity chute
          && !chute.getItem().isEmpty() && threshold.onWhenAbove <= chute.getItem().getCount())
        column.target(mine);
    }
  }
}
