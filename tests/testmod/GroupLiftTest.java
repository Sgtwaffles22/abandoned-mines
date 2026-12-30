package testmod;

import com.mojang.authlib.GameProfile;
import descentmines.*;
import java.util.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.util.FakePlayer;

/** Run on a disposable, ticking server level at a repaired surface cage. */
public final class GroupLiftTest {
  static void require(boolean ok, String reason) {
    if (!ok) throw new AssertionError(reason);
  }

  static final class Rider extends ServerPlayer {
    boolean refuse;

    Rider(ServerLevel level, GameProfile profile) {
      super(level.getServer(), level, profile, ClientInformation.createDefault());
      connection = new FakePlayer(level, profile).connection;
    }

    @Override
    public boolean startRiding(Entity car, boolean force) {
      return !refuse && super.startRiding(car, force);
    }
  }

  // A FakePlayer connection silently discards teleports. Watch the actual mount and
  // tracker paths instead, without connecting the test players to the network.
  static final class Monitor extends ServerGamePacketListenerImpl {
    Monitor(ServerPlayer rider) {
      super(rider.serverLevel().getServer(), new Connection(PacketFlow.SERVERBOUND), rider,
          CommonListenerCookie.createInitial(rider.getGameProfile(), false));
    }

    @Override
    public void send(Packet<?> packet) {
      require(!(packet instanceof ClientboundPlayerPositionPacket), "player teleport packet");
    }

    @Override
    public void send(Packet<?> packet, PacketSendListener callback) {
      send(packet);
    }

    @Override
    public void teleport(double x, double y, double z, float yaw, float pitch) {
      throw new AssertionError("unexpected rider teleport");
    }
  }

  static Rider player(ServerLevel l, String name, Vec3 start) {
    var profile = new GameProfile(UUID.randomUUID(), name);
    var p = new Rider(l, profile);
    p.moveTo(start);
    l.addNewPlayer(p);
    require(l.getEntity(p.getId()) == p, "unregistered player");
    return p;
  }

  static LiftMenu open(MineLift car, ServerPlayer p) {
    require(
        car.interact(p, InteractionHand.MAIN_HAND).consumesAction()
            && p.containerMenu instanceof LiftMenu,
        "selector");
    return (LiftMenu) p.containerMenu;
  }

  static void board(MineLift car, ServerPlayer a, ServerPlayer b, int target) {
    a.moveTo(car.position().add(-.55, .1875, 0));
    b.moveTo(car.position().add(.55, .1875, 0));
    var pa = a.position();
    var pb = b.position();
    var second = open(car, b);
    require(open(car, a).clickMenuButton(a, target), "floor selection");
    require(
        car.moving() && a.getVehicle() == car && b.getVehicle() == car,
        "two players on deck failed to depart");
    require(!second.clickMenuButton(b, 0), "second menu redirected cage");
    require(a.position().equals(pa) && b.position().equals(pb), "moved on boarding");
  }

  static void step(MineLift car, ServerPlayer... players) {
    car.tick();
    for (var p : players)
      if (car.moving()) {
        require(p.getVehicle() == car, "premature dismount");
        car.positionRider(p);
        require(car.onDeck(p), "outside cabin " + p.position());
      }
  }

  static void dock(MineLift car, ServerPlayer a, ServerPlayer b, int y) {
    require(car.getY() == y && car.isVehicle() && car.moving(), "early release");
    var pa = a.position();
    var pb = b.position();
    for (int i = 0; i < 3; i++) {
      step(car, a, b);
      require(a.position().equals(pa) && b.position().equals(pb), "jump while docking");
    }
    require(!car.moving() && !a.isPassenger() && !b.isPassenger(), "still riding after landing");
    require(car.onDeck(a) && car.onDeck(b), "ejected onto platform");
    require(!a.getBoundingBox().intersects(b.getBoundingBox()), "riders stacked on arrival");
  }

  public static void run(ServerLevel l, MineWorks.Site s, MineLift car) {
    var landing = Vec3.atBottomCenterOf(s.at(0, s.top(), 3));
    var a = player(l, "LiftA", landing);
    var b = player(l, "LiftB", landing);
    try {
      a.connection = new Monitor(a);
      b.connection = new Monitor(b);
      var counts = new ArrayList<Integer>();
      var tracker = new ServerEntity(l, car, 1, true, packet -> {
        if (packet instanceof ClientboundSetPassengersPacket list)
          counts.add(list.getPassengers().length);
      });
      tracker.sendChanges();
      a.moveTo(car.position().add(0, .1875, 0));
      b.moveTo(car.position().add(s.turn(new Vec3(0, .1875, 1.3))));
      open(car, a).clickMenuButton(a, 4);
      require(!car.moving() && !a.isPassenger() && !b.isPassenger(), "threshold not protected");
      b.moveTo(landing);
      open(car, b).clickMenuButton(b, 4);
      require(!car.moving() && !car.isVehicle(), "outside player sent occupied car");
      b.moveTo(car.position().add(.65, .1875, 0));
      b.refuse = true;
      var here = a.position();
      open(car, a).clickMenuButton(a, 4);
      require(
          !car.moving() && !car.isVehicle() && !a.isPassenger() && !b.isPassenger(),
          "partial boarding");
      require(a.position().equals(here), "partial boarding moved first rider");
      b.refuse = false;
      board(car, a, b, 1);
      tracker.sendChanges();
      for (int i = 0; i < 12; i++) step(car, a, b);
      var below = car.blockPosition().below();
      require(l.getBlockState(below).isAir(), "shaft precondition");
      l.setBlock(below, Blocks.STONE.defaultBlockState(), 2);
      try {
        var stopped = a.position();
        car.tick();
        require(a.getVehicle() == car && b.getVehicle() == car && a.position().equals(stopped),
            "brake ejected riders or skipped to landing");
        var above = car.blockPosition().above(3);
        require(l.getBlockState(above).isAir(), "return path precondition");
        l.setBlock(above, Blocks.STONE.defaultBlockState(), 2);
        try {
          for (int i = 0; i < 5; i++) step(car, a, b);
          require(car.moving() && a.position().equals(stopped), "brake did not hold");
        } finally {
          l.setBlock(above, Blocks.AIR.defaultBlockState(), 2);
        }
      } finally {
        l.setBlock(below, Blocks.AIR.defaultBlockState(), 2);
      }
      for (int i = 0; i < 12; i++) step(car, a, b);
      dock(car, a, b, s.top());
      tracker.sendChanges();
      board(car, a, b, 4);
      tracker.sendChanges();
      a.setYRot(0);
      b.setYRot(0);
      for (int j = 0; j < s.top() - s.bottom(); j++) {
        a.setPlayerInput(0, 1, false, false);
        b.setPlayerInput(0, -1, false, false);
        step(car, a, b);
        if (j == 7)
          require(a.getZ() > car.getZ() + .7 && b.getZ() < car.getZ() - .7, "shared walk offsets");
      }
      dock(car, a, b, s.bottom());
      tracker.sendChanges();
      var start = a.position();
      require(open(car, b).clickMenuButton(b, 0), "select next floor without leaving");
      tracker.sendChanges();
      require(start.equals(a.position()) && car.hasPassenger(a), "reboarding moved rider");
      for (int i = 0; i < s.top() - s.bottom(); i++) {
        b.setPlayerInput(0, 0, false, i < 10);
        step(car, a, b);
        if (i < 10) b.rideTick();
        require(b.getVehicle() == car && b.getBlockY() == s.bottom() + i + 1,
            "one rider left or diverted group");
      }
      dock(car, a, b, s.top());
      tracker.sendChanges();
      require(a.position().equals(start.add(0, s.top() - s.bottom(), 0)), "drift on return");
      board(car, a, b, 4);
      tracker.sendChanges();
      for (int i = 0; i < 10; i++) {
        a.setPlayerInput(0, 0, false, i >= 4);
        b.setPlayerInput(0, 0, false, i >= 4);
        step(car, a, b);
      }
      require(car.getBlockY() == s.top() - 8, "group return did not reverse");
      for (int i = 0; i < 8; i++) step(car, a, b);
      dock(car, a, b, s.top());
      tracker.sendChanges();
      require(counts.equals(List.of(2, 0, 2, 0, 2, 0, 2, 0)), "passenger updates " + counts);
      System.out.println(
          "PROBE group "
              + s.kind()
              + " two players, exact boarding, emergency brake, separate movement, in-place docking,"
              + " solo sneak and group return passed");
    } finally {
      for (var p : List.of(a, b)) l.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
    }
  }
}
