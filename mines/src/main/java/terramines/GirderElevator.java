package terramines;

import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.elevator.*;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import com.simibubi.create.content.contraptions.actors.contraptionControls.ContraptionControlsBlock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The drive supplies vertical motion. Create owns assembly, floors, selection and actors. */
public final class GirderElevator extends MovingInteractionBehaviour {
  private static final String STARTED = "terra_mines:lift_started";

  static void register() {
    // Create's normal-priority ValueSettingsInputHandler consumes clicks on
    // the top filter slot. Claim only the parked lift gesture before it runs.
    NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, GirderElevator::startFromControls);
    MovingInteractionBehaviour.REGISTRY.register(GirderDrive.BLOCK.get(), new GirderElevator());
  }

  // An unassembled controls block has no moving actor for Create to scroll.
  // Recognize the starter layout, including the older two-drive version.
  public static BlockPos parkedDrive(Level level, BlockPos controls) {
    var state = level.getBlockState(controls);
    if (!(state.getBlock() instanceof ContraptionControlsBlock)) return null;
    var front = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
    var contact = controls.relative(front, 3).below();
    var landing = contact.relative(front);
    if (!level.hasChunkAt(landing) || !level.hasChunkAt(contact)
        || !level.getBlockState(contact).is(MineEquipment.part("redstone_contact").getBlock())
        || ElevatorContactBlock.getColumnCoords(level, landing) == null) return null;
    for (var side : new Direction[]{front.getClockWise(), front.getCounterClockWise()}) {
      var drive = controls.above(3).relative(front.getOpposite()).relative(side, 2);
      if (level.hasChunkAt(drive) && level.getBlockState(drive).is(GirderDrive.BLOCK.get())
          && level.getBlockState(drive).getValue(BlockStateProperties.HORIZONTAL_FACING) == side)
        return drive;
    }
    return null;
  }

  private static void startFromControls(PlayerInteractEvent.RightClickBlock event) {
    var player = event.getEntity();
    if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
        || player.isShiftKeyDown() || !player.mayBuild() || player.isSpectator()) return;
    var drive = parkedDrive(event.getLevel(), event.getPos());
    if (drive == null || !event.getLevel().mayInteract(player, drive)) return;
    if (player instanceof ServerPlayer server) assemble(server, drive, event.getPos(), 0);
    event.setCancellationResult(InteractionResult.SUCCESS);
    event.setCanceled(true);
  }

  @Override
  public boolean handlePlayerInteraction(Player player, InteractionHand hand, BlockPos local,
      AbstractContraptionEntity entity) {
    if (!(entity instanceof GantryContraptionEntity gantry)
        || !(gantry.getContraption() instanceof ElevatorContraption car)
        || !player.getItemInHand(hand).isEmpty() || !player.mayBuild() || player.isSpectator()) return false;
    if (player instanceof ServerPlayer server) {
      if (!car.arrived || gantry.getY() != Math.rint(gantry.getY())) {
        server.displayClientMessage(Component.literal("Wait for the elevator to stop"), true);
        return true;
      }
      for (var offset : car.getBlocks().keySet()) {
        var p = gantry.blockPosition().offset(offset);
        if (!server.level().mayInteract(server, p) || !server.level().getBlockState(p).isAir()) return true;
      }
      // An already assembled Beta 12 car predates the startup marker.
      var coords = car.getGlobalColumn();
      markStarted(server.serverLevel(), new BlockPos(coords.x(),
          gantry.getBlockY() + car.getContactYOffset(), coords.z()));
      gantry.disassemble();
    }
    return true;
  }

  // Only intact generated cars at a surveyed surface landing may self-start.
  // Never auto-glue an area or pick up player additions, adjacent blocks or guides.
  static void startGenerated(ServerPlayer player, MineWorks.Site site, boolean freight) {
    var level = player.serverLevel();
    int x = freight ? site.freightCenter() : 0;
    int y = site.top();
    // Existing Beta 12 towers have their own contact two blocks farther out.
    if (freight && level.isPositionEntityTicking(site.at(x, y - 1, 3))
        && !(level.getBlockEntity(site.at(x, y - 1, 3)) instanceof ElevatorContactBlockEntity))
      x = 20 * site.freightSide();
    var landing = site.at(x, y - 1, 3);
    if (!level.isPositionEntityTicking(landing)
        || !(level.getBlockEntity(landing) instanceof ElevatorContactBlockEntity contact)
        || LegacyData.read(contact.getPersistentData(),STARTED).getBoolean(STARTED)) return;
    var controls = site.at(x, y, -1);
    var center = site.at(x, y, 0);
    if (!level.isPositionEntityTicking(center)
        || !(level.getBlockState(controls).getBlock() instanceof ContraptionControlsBlock)) return;
    var span = SuperGlueEntity.span(center.offset(-2, -1, -2), center.offset(2, 3, 2));
    var glue = level.getEntitiesOfClass(SuperGlueEntity.class, span);
    if (glue.size() != 1 || !span.equals(glue.getFirst().getBoundingBox())) return;
    // Unstarted cars generated through Beta 12.6 have a bare ceiling and a freight port.
    var parts = GirderDrive.starter(freight, level.getBlockState(center.above(2)).isAir());
    for (var part : parts) {
      var pos = center.offset(part.offset().rotate(site.rotation()));
      if (!level.getBlockState(pos).is(part.state().getBlock())) return;
    }
    var anchor = site.at(x - 2, y + 3, -2);
    assemble(player, anchor, controls, parts.size());
  }

  static void assemble(ServerPlayer player, BlockPos anchor) {
    assemble(player, anchor, null, 0);
  }

  private static void assemble(ServerPlayer player, BlockPos anchor, BlockPos controls, int expectedParts) {
    boolean automatic = expectedParts > 0;
    var level = player.serverLevel();
    var car = new ElevatorContraption(0);
    try {
      if (!car.assemble(level, anchor)) {
        if (!automatic) player.displayClientMessage(Component.literal("Glue the elevator to the Girder Drive"), true);
        return;
      }
    } catch (AssemblyException ex) {
      if (!automatic) player.displayClientMessage(ex.component, true);
      return;
    }
    int low = Integer.MIN_VALUE, high = Integer.MAX_VALUE;
    var blocks = car.getBlocks();
    if (automatic && blocks.size() != expectedParts) return;
    if (controls != null && !blocks.containsKey(controls.subtract(anchor))) {
      if (!automatic) player.displayClientMessage(Component.literal("Super Glue the controls to the lift first"), true);
      return;
    }
    for (var entry : blocks.entrySet()) {
      var offset = entry.getKey();
      var pos = anchor.offset(offset);
      if (!level.mayInteract(player, pos)) return;
      low = Math.max(low, level.getMinBuildHeight() - pos.getY());
      high = Math.min(high, level.getMaxBuildHeight() - pos.getY() - 1);
      var state = entry.getValue().state();
      if (!state.is(GirderDrive.BLOCK.get())) continue;
      var rail = pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
      if (blocks.containsKey(rail.subtract(anchor)) || !GirderDrive.guide(level.getBlockState(rail))) {
        if (!automatic) player.displayClientMessage(Component.literal("Keep the vertical girder next to the drive outside the glue"), true);
        return;
      }
      int down = 0, up = 0;
      while (down > low && GirderDrive.guide(level.getBlockState(rail.above(down - 1)))) down--;
      while (up < high && GirderDrive.guide(level.getBlockState(rail.above(up + 1)))) up++;
      low = down;
      high = up;
    }
    int floor = anchor.getY() + car.getContactYOffset();
    car.minContactY = floor + low;
    car.maxContactY = floor + high;
    var coords = car.getGlobalColumn();
    var landing = new BlockPos(coords.x(), floor, coords.z());
    if (blocks.containsKey(landing.subtract(anchor))
        || !coords.equals(ElevatorContactBlock.getColumnCoords(level, landing))) {
      if (!automatic) player.displayClientMessage(Component.literal("Face the car's Redstone Contact toward a matching landing contact at " + landing.toShortString()), true);
      return;
    }
    car.removeBlocksFromWorld(level, BlockPos.ZERO);
    var gantry = GantryContraptionEntity.create(level, car, Direction.UP);
    gantry.setPos(anchor.getX(), anchor.getY(), anchor.getZ());
    if (!level.addFreshEntity(gantry)) {
      gantry.disassemble();
      return;
    }
    var column = ElevatorColumn.getOrCreate(level, coords);
    column.target(floor);
    registerFloors(level, car, column);
    arrive(level, car, column, floor);
    // Record success on the fixed landing, so restarting or deliberately
    // disassembling the car for maintenance cannot trigger a second startup.
    markStarted(level, landing);
    if (!automatic) player.displayClientMessage(Component.literal("Elevator ready · " + car.namesList.size()
        + " floors · Scroll on controls, then right-click"), true);
  }

  private static void markStarted(Level level, BlockPos landing) {
    if (level.getBlockEntity(landing) instanceof ElevatorContactBlockEntity contact) {
      contact.getPersistentData().putBoolean(STARTED, true);
      contact.setChanged();
    }
  }

  // Like the pulley, bind the elevator to Create's column and convert matching
  // Redstone Contacts. Populate the native request packet before the first
  // ten-tick storage update, including when a saved gantry is reattached.
  private static void registerFloors(Level level, ElevatorContraption car, ElevatorColumn column) {
    var coords = car.getGlobalColumn();
    column.gatherAll();
    // A newly converted contact may not have had its first block entity tick yet.
    // Register it immediately so a first-frame request sees the same floor list.
    for (int y = car.minContactY; y <= car.maxContactY; y++) {
      var pos = column.contactAt(y);
      if (coords.equals(ElevatorContactBlock.getColumnCoords(level, pos))
          && level.getBlockEntity(pos) instanceof ElevatorContactBlockEntity) column.add(pos);
    }
    column.setActive(true);
    column.namesChanged();
    car.namesList = column.compileNamesList();
  }

  private static void arrive(Level level, ElevatorContraption car, ElevatorColumn column, int floor) {
    car.arrived = true;
    var pos = column.contactAt(floor);
    if (level.getBlockState(pos).hasProperty(ElevatorContactBlock.POWERING)
        && level.getBlockState(pos).getValue(ElevatorContactBlock.POWERING)) return;
    car.broadcastFloorData(level, pos);
    if (level.getBlockEntity(pos) instanceof ElevatorContactBlockEntity contact
        && level.getBlockState(pos).getBlock() instanceof ElevatorContactBlock block) {
      contact.activateBlock = true;
      block.scheduleActivation(level, pos);
    }
  }

  public static void release(GantryContraptionEntity gantry, ElevatorContraption car) {
    var column = ElevatorColumn.get(gantry.level(), car.getGlobalColumn());
    if (column != null) column.setActive(false);
  }

  public static double speed(GantryContraptionEntity gantry, ElevatorContraption car) {
    var level = gantry.level();
    var column = ElevatorColumn.getOrCreate(level, car.getGlobalColumn());
    if (!column.isActive() || (gantry.tickCount == 1 && car.namesList.isEmpty())) {
      if (!level.hasChunkAt(column.contactAt(car.minContactY))) return 0;
      registerFloors(level, car, column);
      int here = gantry.getBlockY() + car.getContactYOffset();
      if (!column.isTargetAvailable() && gantry.getY() == gantry.getBlockY()
          && column.getContacts().contains(column.contactAt(here))) column.target(here);
    }
    Integer floor = car.getCurrentTargetY(level);
    if (floor == null) return 0;
    double delta = floor - car.getContactYOffset() - gantry.getY();
    if (delta == 0) {
      if (!car.arrived || gantry.tickCount % 20 == 0) arrive(level, car, column, floor);
      if (gantry.tickCount % 5 == 0) MillDispatch.docked(gantry, car, column, floor);
      return 0;
    }
    double speed = Math.copySign(Math.min(Math.abs(delta), Math.abs(delta) < 2 ? .125 : .5), delta);
    var next = BlockPos.containing(gantry.getX(),
        speed > 0 ? Math.ceil(gantry.getY() + speed) : Math.floor(gantry.getY() + speed), gantry.getZ());
    for (var entry : car.getBlocks().entrySet()) {
      var pos = next.offset(entry.getKey());
      if (!level.hasChunkAt(pos)) return 0;
      // A waterlogged girder can spill into an existing shaft. Allow travel
      // through water without replacing it or ignoring waterlogged solids.
      var obstacle = level.getBlockState(pos);
      if (!obstacle.isAir() && !obstacle.is(Blocks.WATER)) return 0;
      var state = entry.getValue().state();
      if (state.is(GirderDrive.BLOCK.get()) && !GirderDrive.guide(
          level.getBlockState(pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING))))) return 0;
    }
    car.arrived = false;
    return speed;
  }
}
