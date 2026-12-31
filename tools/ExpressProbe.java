package testmod;

import static testmod.Probe.require;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.*;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.station.*;
import descentmines.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

public class ExpressProbe {
  static int units(Train train) {
    return train.carriages.stream()
        .mapToInt(c -> YardProbe.total(c.storage.getMountedItems()))
        .sum();
  }

  static void tick(ServerLevel l) {
    l.resetEmptyTime();
    l.getChunkSource().tick(() -> true, false);
    l.tick(() -> true);
  }

  public static void run(ServerLevel l) throws Exception {
    var s = MineWorks.site(l, -1, -2);
    int h = s.top(), f = s.freightSide();
    var origin = s.at(0, h, 0);
    l.getChunkAt(origin);
    var path = new HashSet<ChunkPos>();
    for (int k = -4; k <= 2; k++)
      for (int j = 0; j < 2; j++) path.add(new ChunkPos(s.at(k * f * 16, h, j * 15)));
    for (var cp : path) l.setChunkForced(cp.x, cp.z, true);
    for (int t = 0; t < 400; t++) {
      long end = System.nanoTime() + 15000000L;
      while (System.nanoTime() < end) if (!l.getChunkSource().pollTask()) Thread.yield();
      tick(l);
      if (t > 15 && path.stream().allMatch(cp -> l.isPositionEntityTicking(cp.getWorldPosition())))
        break;
    }
    require(
        path.stream().allMatch(cp -> l.isPositionEntityTicking(cp.getWorldPosition())),
        "active chunks");
    // Extend the wagon end into a straight, reversible branch with an unloading stop.
    var railState = l.getBlockState(s.at(0, h, 15));
    for (int i = -20; i >= -56; i--) {
      var rail = s.at(f * i, h, 15);
      for (int z = -3; z <= 3; z++)
        for (int y = 0; y <= 6; y++)
          l.setBlock(rail.offset(0, y, z), Blocks.AIR.defaultBlockState(), 2);
      l.setBlock(rail.below(), Blocks.STONE.defaultBlockState(), 2);
      l.setBlock(rail, railState, 3);
    }
    var unloadingPorts = new ArrayList<BlockPos>();
    for (int n : new int[] {-46, -40, -34}) {
      var device = s.at(n * f, h + 2, 11);
      l.setBlock(device, l.getBlockState(s.at(4 * f, h + 2, 11)), 3);
      unloadingPorts.add(device);
    }
    var dest = s.at(-48 * f, h + 1, 11);
    l.setBlock(dest.below(), Blocks.STONE.defaultBlockState(), 2);
    l.setBlock(dest, l.getBlockState(SurfaceTrain.station(s)), 3);
    var receiver = (StationBlockEntity) l.getBlockEntity(dest);
    var tag = new net.minecraft.nbt.CompoundTag();
    tag.put(
        "TargetTrack",
        net.minecraft.nbt.NbtUtils.writeBlockPos(s.at(-48 * f, h, 15).subtract(dest)));
    tag.putBoolean("TargetDirection", f > 0);
    tag.putBoolean("Ortho", true);
    receiver.edgePoint.read(tag, l.registryAccess(), false);
    receiver.notifyUpdate();
    for (int i = -56; i <= 19; i++) {
      var q = s.at(i * f, h, 15);
      var rail = l.getBlockState(q);
      if (l.getBlockTicks().hasScheduledTick(q, rail.getBlock())) rail.tick(l, q, l.random);
    }
    System.out.println("EXPRESS active " + s);
    var p = GroupLiftTest.player(l, "Driver", Vec3.atBottomCenterOf(s.at(0, h, 7)));
    var id = SurfaceTrain.id(l, s);
    for (int t = 0; t < 260 && !Create.RAILWAYS.trains.containsKey(id); t++) {
      tick(l);
      if (t % 50 == 49) {
        var be = (StationBlockEntity) l.getBlockEntity(SurfaceTrain.station(s));
        if (be.edgePoint.hasValidTrack()) {
          be.tick();
          System.out.println(
              "EXPRESS test "
                  + l.getGameTime()
                  + " valid "
                  + be.edgePoint.hasValidTrack()
                  + " loc "
                  + be.edgePoint.determineGraphLocation());
        }
        System.out.println(
            "EXPRESS station "
                + be
                + " target "
                + be.edgePoint.getGlobalPosition()
                + " stop "
                + be.getStation()
                + " graphs "
                + Create.RAILWAYS.trackNetworks.size());
      }
    }
    var train = Create.RAILWAYS.trains.get(id);
    require(train != null, "no train from lift");
    var home = train.getCurrentStation();
    require(home != null && train.carriages.size() == 4 && train.doubleEnded, "incomplete consist");
    for (int t = 0; t < 12; t++) {
      train.earlyTick(l);
      train.tick(l);
      for (var c : train.carriages) c.anyAvailableEntity().tick();
      tick(l);
    }
    for (var c : train.carriages)
      System.out.println(
          "EXPRESS car "
              + c.anyAvailableEntity().position()
              + " slots "
              + c.storage.getMountedItems().getSlots());
    require(units(train) == 0, "empty initially");
    for (int x : new int[] {-8, -2, 4}) {
      var bin = YardProbe.inv(l, s.at(x * f, h + 5, 11));
      require(bin.insertItem(0, new ItemStack(Items.RAW_COPPER, 64), false).isEmpty(), "feed");
    }
    for (int t = 0; t < 440 && units(train) < 192; t++) {
      train.earlyTick(l);
      train.tick(l);
      for (var c : train.carriages) c.anyAvailableEntity().tick();
      tick(l);
      // GameTestServer init has no normal server loop to tick the block entities.
      for (int i = 0; i < 3; i++) {
        var port = s.at(f * (-8 + 6 * i), h + 2, 11);
        var be = l.getBlockEntity(port);
        be.getClass().getMethod("tick").invoke(be);
        for (int dy = 1; dy <= 2; dy++) {
          var chute = l.getBlockEntity(port.above(dy));
          require(
              chute != null && chute.getClass().getSimpleName().equals("ChuteBlockEntity"),
              "not a Create chute");
          chute.getClass().getMethod("tick").invoke(chute);
        }
      }
      if (t % 100 == 99) System.out.println("EXPRESS transfer " + t + " units " + units(train));
    }
    for (int k = 1; k < 4; k++)
      require(
          YardProbe.total(train.carriages.get(k).storage.getMountedItems()) == 64,
          "wagon " + k + " total " + units(train));
    require(
        SurfaceTrain.place(l, s, p.getUUID()) && train == Create.RAILWAYS.trains.get(id),
        "duplicate");
    System.out.println("PROBE PASS Express 3x64 items via three native PSI, no duplicate");
    receiver.tick();
    var unload = receiver.getStation();
    require(unload != null, "second stop");
    receiver.updateName("Smelter");
    var plate = s.at(16 * f, h + 1, 11);
    var hit = new BlockHitResult(Vec3.atCenterOf(plate), Direction.SOUTH, plate, false);
    var event =
        new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
            p, net.minecraft.world.InteractionHand.MAIN_HAND, plate, hit);
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
    require(
        event.isCanceled()
            && p.getPersistentData()
                .getUUID("descent_mines:ore_destination")
                .equals(unload.getId()),
        "destination via plate");
    p.setShiftKeyDown(true);
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
        new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
            p, net.minecraft.world.InteractionHand.MAIN_HAND, plate, hit));
    require(train.runtime.getSchedule() != null, "dispatch via plate");
    System.out.println("PROBE PASS plate chose destination and started automatic haul");
    for (var stop : List.of(unload, home)) {
      for (int t = 0; t < 800 && train.getCurrentStation() != stop; t++) {
        train.earlyTick(l);
        train.tick(l);
        for (var c : train.carriages) c.anyAvailableEntity().tick();
        tick(l);
        if (t % 100 == 99)
          System.out.println(
              "EXPRESS route "
                  + t
                  + " "
                  + train.speed
                  + " "
                  + train.runtime.state
                  + " "
                  + train.runtime.currentEntry
                  + " "
                  + train.carriages.getFirst().anyAvailableEntity().position());
      }
      require(train.getCurrentStation() == stop, "failed to arrive at " + stop.name);
      System.out.println(
          "EXPRESS arrived "
              + stop.name
              + " "
              + train.carriages.getLast().anyAvailableEntity().position());
      if (stop == unload) {
        require(units(train) == 192, "cargo on arrival");
        int delivered = 0;
        for (int t = 0; t < 100 && units(train) > 0; t++) {
          train.earlyTick(l);
          train.tick(l);
          for (var c : train.carriages) c.anyAvailableEntity().tick();
          tick(l);
          for (var point : unloadingPorts) {
            var be = l.getBlockEntity(point);
            be.getClass().getMethod("tick").invoke(be);
            var inv =
                l.getCapability(
                    net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                    point,
                    Direction.DOWN);
            if (inv == null) continue;
            for (int k = 0; k < inv.getSlots(); k++)
              delivered += inv.extractItem(k, 64, false).getCount();
          }
        }
        require(delivered == 192, "unload via Create " + delivered);
        require(units(train) == 0, "empty after extraction");
      }
    }
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
        new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
            p, net.minecraft.world.InteractionHand.MAIN_HAND, plate, hit));
    require(train.runtime.getSchedule() == null, "stop via plate");
    System.out.println("PROBE PASS automatic departure, delivery and return");
    l.removePlayerImmediately(p, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
  }
}
