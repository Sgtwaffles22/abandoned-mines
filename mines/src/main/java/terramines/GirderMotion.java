package terramines;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.gantry.*;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;

/** Create integration. Keep references to optional Create types out of the common block class. */
public final class GirderMotion {
  private static final String TRIP = "terra_mines:girder_trip";
  private static final String OWNER = "Dispatch";
  private static final String DEST = "Destination";
  private static final String FROM = "Origin";

  static void glue(net.minecraft.world.level.WorldGenLevel world, BlockPos center) {
    var box = SuperGlueEntity.span(center.offset(-2, -1, -2),
        center.offset(2, 3, 2));
    world.addFreshEntity(new SuperGlueEntity(world.getLevel(), box));
  }

  private static Direction side(ServerLevel level, BlockPos pos) {
    return level.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING);
  }

  private static boolean onCar(Entity owner, BlockPos drive, int roof, int radius) {
    var d = drive.subtract(owner.blockPosition());
    return d.getY() == roof && Math.abs(d.getX()) <= radius && Math.abs(d.getZ()) <= radius;
  }

  /** Only previously generated cars have a legacy controller. */
  static void use(ServerPlayer player, BlockPos drive) {
    ServerLevel level = player.serverLevel();
    var near = new AABB(drive).inflate(2, 5, 2);
    for (var lift : level.getEntitiesOfClass(MineLift.class, near)) {
      if (!lift.guided() || !onCar(lift, drive, 3, lift.radius())) continue;
      lift.operate(player, -1);
      return;
    }
    for (var lift : level.getEntitiesOfClass(FreightLift.class, near)) {
      if (!lift.guided() || !onCar(lift, drive, 4, lift.radius())) continue;
      lift.report(player);
      return;
    }
    GirderElevator.assemble(player, drive);
  }

  static String dispatch(Entity controller, Rotation turn, int floor) {
    int roof = controller instanceof FreightLift ? 4 : 3;
    int r = controller instanceof MineLift lift ? lift.radius() : ((FreightLift) controller).radius();
    BlockPos drive = controller.blockPosition().offset(new BlockPos(-r, roof, r == 1 ? 0 : -r).rotate(turn));
    return assemble((ServerLevel) controller.level(), drive, floor + roof, controller);
  }

  private static String assemble(ServerLevel level, BlockPos drive, int goal, Entity owner) {
    var car = new GantryContraption(side(level, drive).getOpposite());
    try {
      if (!car.searchMovedStructure(level, drive, null)) return "Cannot assemble the elevator";
    } catch (AssemblyException ex) {
      return ex.component.getString();
    }
    var blocks = car.getBlocks();
    if (!blocks.containsKey(BlockPos.ZERO) || blocks.size() < 2)
      return "Use Create Super Glue to attach your platform to the drive";
    boolean freight = owner instanceof FreightLift;
    int r = owner instanceof MineLift m ? m.radius() : owner instanceof FreightLift f ? f.radius() : 0;
    for (var local : blocks.keySet()) {
      var pos = drive.offset(local);
      var delta = pos.subtract(owner.blockPosition());
      if (Math.abs(delta.getX()) > r || Math.abs(delta.getZ()) > r
          || delta.getY() < (freight ? 0 : -1) || delta.getY() > (freight ? 4 : 3))
        return "Remove glue outside the car";
      if (blocks.get(local).state().is(GirderDrive.BLOCK.get())) {
        var guide = pos.relative(side(level, pos));
        if (!GirderDrive.guide(level.getBlockState(guide)) || blocks.containsKey(guide.subtract(drive)))
          return "Keep the vertical girder outside the glue";
      }
    }
    // The mine shaft must contain only this assembly. Never leave a loose floor,
    // drive or vault behind, or pick up adjacent station blocks.
    var o = owner.blockPosition();
    for (var p : BlockPos.betweenClosed(o.offset(-r, freight ? 0 : -1, -r), o.offset(r, freight ? 4 : 3, r)))
      if (!level.getBlockState(p).isAir() && !blocks.containsKey(p.subtract(drive)))
        return "Connect the block at " + p.toShortString() + " with Super Glue";
    car.startMoving(level);
    car.removeBlocksFromWorld(level, BlockPos.ZERO);
    var gantry = GantryContraptionEntity.create(level, car, Direction.UP);
    gantry.setPos(drive.getX(), drive.getY(), drive.getZ());
    var trip = new net.minecraft.nbt.CompoundTag();
    trip.putInt(DEST, goal);
    trip.putInt(FROM, drive.getY());
    trip.putUUID(OWNER, owner.getUUID());
    gantry.getPersistentData().put(TRIP, trip);
    if (!level.addFreshEntity(gantry)) {
      gantry.disassemble();
      return "Could not start the gantry";
    }
    return null;
  }

  public static boolean driven(GantryContraptionEntity gantry) {
    var anchor = gantry.getContraption().getBlocks().get(BlockPos.ZERO);
    return anchor != null && anchor.state().is(GirderDrive.BLOCK.get());
  }

  // Called instead of reading a rotating Gantry Shaft. Create integrates this
  // velocity itself on both sides and syncs the axis position to tracking clients.
  public static double speed(GantryContraptionEntity gantry) {
    ServerLevel level = (ServerLevel) gantry.level();
    var trip = LegacyData.read(gantry.getPersistentData(),TRIP).getCompound(TRIP);
    if (!trip.contains(DEST)) return 0;
    Entity owner = trip.hasUUID(OWNER) ? level.getEntity(trip.getUUID(OWNER)) : null;
    if (trip.hasUUID(OWNER) && owner == null) return 0; // Chunks may load in either order.
    if (owner instanceof MineLift lift && lift.followGantry(gantry.getY() - 3))
      trip.putInt(DEST, trip.getInt(FROM));
    if (owner instanceof FreightLift lift) lift.followGantry(gantry.getY() - 4);
    int goal = trip.getInt(DEST);
    double delta = goal - gantry.getY();
    if (delta == 0) {
      if (!gantry.isStalled()) {
        gantry.setContraptionMotion(Vec3.ZERO);
        gantry.disassemble();
      }
      return 0;
    }
    double speedLimit = .5;
    if (owner instanceof MineLift) {
      double edge = Math.min(Math.abs(delta), Math.abs(gantry.getY() - trip.getInt(FROM)));
      if (edge <= 1) speedLimit = .125;
      else if (edge <= 3) speedLimit = .25;
    }
    double speed = Math.copySign(Math.min(speedLimit, Math.abs(delta)), delta);
    var blocks = gantry.getContraption().getBlocks();
    var next = BlockPos.containing(gantry.getX(),
        speed > 0 ? Math.ceil(gantry.getY() + speed) : Math.floor(gantry.getY() + speed), gantry.getZ());
    for (var entry : blocks.entrySet()) {
      var pos = next.offset(entry.getKey());
      var state = entry.getValue().state();
      boolean missing = state.is(GirderDrive.BLOCK.get()) && !GirderDrive.guide(
          level.getBlockState(pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING))));
      if (missing || !level.hasChunkAt(pos) || !level.getBlockState(pos).isAir()) {
        if (owner instanceof FreightLift lift) lift.blocked(pos.getY());
        else if (goal != trip.getInt(FROM)) trip.putInt(DEST, trip.getInt(FROM));
        return 0;
      }
    }
    return speed;
  }

  public static void docked(GantryContraptionEntity gantry) {
    var trip = LegacyData.read(gantry.getPersistentData(),TRIP).getCompound(TRIP);
    if (!trip.hasUUID(OWNER)) return;
    Entity owner = ((ServerLevel) gantry.level()).getEntity(trip.getUUID(OWNER));
    int roof = (int) Math.round(gantry.getY());
    if (owner instanceof MineLift lift) lift.parkGantry(roof - 3);
    if (owner instanceof FreightLift lift) lift.parkGantry(roof - 4);
  }
}
