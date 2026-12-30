package testmod;

import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;

/** Run on a freshly assembled Pit Pony in a disposable server world with Create and Railways. */
public final class LocoTest {
  private LocoTest() {}

  static void require(boolean ok, String reason) {
    if (!ok) throw new AssertionError(reason);
  }

  static BlockPos driver(Direction forward) {
    return BlockPos.ZERO.relative(forward).above();
  }

  public static void run(CarriageContraptionEntity engine, Direction forward) {
    var body = (CarriageContraption) engine.getContraption();
    var blocks = body.getBlocks();
    var side = forward.getClockWise();
    var driver = driver(forward);
    var center = driver.below();
    var car = engine.getCarriage();
    require(car.isOnTwoBogeys() && car.bogeySpacing == 2, "expected two bogeys on one carriage");
    var trailing = center.relative(forward);
    for (var bogey : List.of(BlockPos.ZERO, trailing)) {
      var block = blocks.get(bogey).state().getBlock();
      var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
      require(id.toString().equals("railways:narrow_small_bogey"), "wrong bogey " + id);
      require(net.minecraft.core.registries.BuiltInRegistries.BLOCK
              .getKey(blocks.get(bogey.above()).state().getBlock()).toString().equals("create:controls"),
          "bogey missing its stand");
      var gear = bogey.equals(BlockPos.ZERO) ? car.leadingBogey() : car.trailingBogey();
      var local = engine.toGlobalVector(Vec3.atBottomCenterOf(bogey), 1);
      require(local.distanceTo(gear.getAnchorPosition()) < .01, "misaligned bogey " + bogey);
    }
    require(body.getSeats().size() == 3, "expected three seats");
    require(
        body.inControl(driver, forward) && body.inControl(driver, forward.getOpposite()),
        "center seat must face both stands");
    for (var pos : blocks.keySet()) {
      require(
          Math.abs(pos.subtract(center).get(forward.getAxis())) <= 2
              && Math.abs(pos.get(side.getAxis())) <= 2
              && pos.getY() <= 1
              && pos.getY() >= -1,
          "body exceeds tunnel clearance " + pos);
      if (pos.getY() == -1 || Math.abs(pos.get(side.getAxis())) == 2)
        require(blocks.get(pos).state().is(BlockTags.CLIMBABLE), "outside the body " + pos);
    }
    var seats = new ArrayList<BlockPos>();
    seats.add(driver);
    for (var out : List.of(side, side.getOpposite())) {
      var top = center.relative(out, 2);
      for (var rung : List.of(top, top.below())) {
        var state = blocks.get(rung).state();
        require(
            state.is(BlockTags.CLIMBABLE) && state.getValue(LadderBlock.FACING) == out,
            "missing or inward ladder " + rung);
      }
      require(
          !blocks.containsKey(top.above()) && !blocks.containsKey(driver.relative(out))
              && blocks.containsKey(driver.relative(out).below()),
          "ladder exit obstructed");
      seats.add(driver.relative(forward.getOpposite()).relative(out));
    }

    var level = (ServerLevel) engine.level();
    var riders = new ArrayList<ServerPlayer>();
    try {
      for (var seat : seats) {
        require(body.getSeats().contains(seat), "missing seat " + seat);
        var rider = GroupLiftTest.player(level, "Miner" + riders.size(), engine.position());
        riders.add(rider);
        require(
            engine.handlePlayerInteraction(rider, seat, Direction.UP, InteractionHand.MAIN_HAND),
            "seat interaction failed " + seat);
        engine.positionRider(rider);
      }
      for (int i = 0; i < riders.size(); i++) {
        var rider = riders.get(i);
        require(
            rider.getVehicle() == engine && seats.get(i).equals(body.getSeatOf(rider.getUUID())),
            "rider displaced from " + seats.get(i));
        for (int j = 0; j < i; j++)
          require(
              !rider.getBoundingBox().intersects(riders.get(j).getBoundingBox()), "rider overlap");
      }
      System.out.println(
          "LOCO PASS " + forward + " two bogeys, three riders, controls and ladder clearance");
    } finally {
      for (var rider : riders) {
        rider.stopRiding();
        level.removePlayerImmediately(rider, Entity.RemovalReason.DISCARDED);
      }
    }
  }
}
