package testmod;

import com.mojang.authlib.GameProfile;
import descentmines.*;
import java.util.*;
import net.minecraft.server.level.*;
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
    var second = open(car, b);
    require(open(car, a).clickMenuButton(a, target), "floor selection");
    require(
        car.moving() && a.getVehicle() == car && b.getVehicle() == car,
        "two players on deck failed to depart");
    require(!second.clickMenuButton(b, 0), "second menu redirected cage");
    require(
        Math.abs(a.getX() - car.getX() + .55) < .001
            && Math.abs(b.getX() - car.getX() - .55) < .001,
        "stacked at departure");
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

  public static void run(ServerLevel l, MineWorks.Site s, MineLift car) {
    var landing = Vec3.atBottomCenterOf(s.at(0, s.top(), 3));
    var a = player(l, "LiftA", landing);
    var b = player(l, "LiftB", landing);
    try {
      a.moveTo(car.position().add(0, .1875, 0));
      b.moveTo(car.position().add(s.turn(new Vec3(0, .1875, 1.3))));
      open(car, a).clickMenuButton(a, 4);
      require(!car.moving() && !a.isPassenger() && !b.isPassenger(), "threshold not protected");
      b.moveTo(landing);
      open(car, b).clickMenuButton(b, 4);
      require(!car.moving() && !car.isVehicle(), "outside player sent occupied car");
      b.moveTo(car.position().add(.65, .1875, 0));
      b.refuse = true;
      open(car, a).clickMenuButton(a, 4);
      require(
          !car.moving() && !car.isVehicle() && !a.isPassenger() && !b.isPassenger(),
          "partial boarding");
      b.refuse = false;
      board(car, a, b, 1);
      for (int i = 0; i < 12; i++) step(car, a, b);
      var below = car.blockPosition().below();
      require(l.getBlockState(below).isAir(), "shaft precondition");
      l.setBlock(below, Blocks.STONE.defaultBlockState(), 2);
      try {
        car.tick();
        require(
            !car.isVehicle()
                && !a.isPassenger()
                && !b.isPassenger()
                && a.getBlockY() == s.top()
                && b.getBlockY() == s.top(),
            "group brake");
      } finally {
        l.setBlock(below, Blocks.AIR.defaultBlockState(), 2);
      }
      for (int i = 0; car.moving() && i < 15; i++) car.tick();
      require(car.getBlockY() == s.top() && !car.moving(), "brake return");
      board(car, a, b, 4);
      a.setYRot(0);
      b.setYRot(0);
      for (int j = 0; j < s.top() - s.bottom(); j++) {
        a.setPlayerInput(0, 1, false, false);
        b.setPlayerInput(0, -1, false, false);
        step(car, a, b);
        if (j == 7)
          require(a.getZ() > car.getZ() + .7 && b.getZ() < car.getZ() - .7, "shared walk offsets");
      }
      require(
          !a.isPassenger()
              && !b.isPassenger()
              && a.getBlockY() == s.bottom()
              && b.getBlockY() == s.bottom(),
          "paired arrival");
      require(!a.getBoundingBox().intersects(b.getBoundingBox()), "overlapping exits");
      board(car, b, a, 0);
      for (int i = 0; i < 10; i++) step(car, a, b);
      var prior = a.position();
      b.stopRiding();
      require(!b.isPassenger() && b.getBlockY() == s.bottom(), "first rider abort");
      car.positionRider(a);
      require(a.position().distanceTo(prior) < .01, "remaining rider changed position");
      for (int i = 10; i < s.top() - s.bottom(); i++) step(car, a);
      require(
          !a.isPassenger() && a.getBlockY() == s.top() && car.getBlockY() == s.top(),
          "other rider lost destination");
      System.out.println(
          "PROBE group "
              + s.kind()
              + " two players, failed boarding, emergency brake, separate movement, safe exits,"
              + " solo abort and return passed");
    } finally {
      for (var p : List.of(a, b)) l.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
    }
  }
}
