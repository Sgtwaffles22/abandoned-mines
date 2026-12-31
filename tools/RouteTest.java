package descentmines;

import io.netty.buffer.Unpooled;
import java.util.*;
import descentmines.TrackPlanner.*;
import net.minecraft.core.*;
import net.minecraft.network.FriendlyByteBuf;

/** Standalone geometry, network and saved data regression checks on the mapped server classpath. */
public final class RouteTest {
  private static void check(boolean ok, String description) {
    if (!ok) throw new AssertionError(description);
  }

  public static void main(String[] args) throws Exception {
    var bench = new BlockPos(10, -1000, -200);
    var log = new SurveyLog();
    for (var d : Direction.Plane.HORIZONTAL) {
      for (boolean twin : new boolean[] {false, true}) {
        var tip = new SurveyMenu.Tip(bench, d, twin, (1L << SurveyMenu.OPTIONS) - 1);
        var dest = bench.relative(d, 256);
        var design = new Finish(Style.COPPER, Light.SOUL, 8);
        var blueprint = new Draft(0, Mode.EXTEND, design, List.of(new Point(dest.getX(), dest.getZ(), -17)));
        var full = TrackPlanner.solve(tip, blueprint);
        check(full.end().equals(dest.below(17)) && full.length() == 256 && full.routes().size() == 8,
            "full graded route");
        check(full.cost(2) == (twin ? 512 : 256), "line price");
        for (var side : List.of(d.getClockWise(), d.getCounterClockWise())) {
          var elbow = bench.relative(d, 40).relative(side, 40);
          var next = elbow.relative(side, 80);
          var plan = TrackPlanner.solve(tip, new Draft(0, Mode.EXTEND, design, List.of(
              new Point(elbow.getX(), elbow.getZ(), 3), new Point(next.getX(), next.getZ(), -4))));
          check(plan.end().distManhattan(next.below()) <= 6 && plan.end().getY() == bench.getY() - 1,
              "snapped end");
          check(plan.routes().stream().filter(SurveyMenu.Route::turns).count() == 1, "one bend");
          var start = bench;
          for (var r : plan.routes()) {
            check(r.tip().pos().equals(start) && r.tip().twin() == twin, "continuous plan");
            start = r.destination();
          }
        }
        for (var point : List.of(new Point(dest.getX(), dest.getZ(), 33),
            new Point(Integer.MIN_VALUE, Integer.MAX_VALUE, 0),
            new Point(bench.getX(), bench.getZ(), 0))) {
          try {
            TrackPlanner.solve(tip, new Draft(0, Mode.EXTEND, design, List.of(point)));
            throw new AssertionError("invalid waypoint");
          } catch (IllegalArgumentException expected) {}
        }
        var grades = new HashSet<String>();
        for (int i = 0; i < SurveyMenu.UPGRADES; i++) {
          if (i == SurveyMenu.CROSSOVER && !twin) continue;
          var r = tip.route(i);
          check(tip.allowed(i), "offer mask");
          var end = r.at(r.length());
          check(end.getY() == bench.getY() + r.rise(), "grade destination");
          for (int lane = 0; lane <= (twin ? 4 : 0); lane += 4) {
            int n = r.laneLength(lane);
            var target = end.relative(r.exit().getClockWise(), lane);
            for (int j = 0; j < 3; j++)
              check(r.rail(n - j, lane).equals(target.relative(r.exit(), -j)), "trailing rail");
          }
          if (i < SurveyMenu.CROSSOVER && !r.turns())
            check(grades.add(r.length() + "/" + r.rise()), "duplicate grade");
          if (r.spur() != 0) {
            check(r.branch(0).equals(r.rail(8, twin && r.spur() > 0 ? 4 : 0)), "inside lane");
            check(r.cost(2) == (twin ? 32 : 16) + Math.abs(r.spur()), "spur price");
            var branch = new SurveyLog();
            branch.built(bench, r);
            var ends = branch.at(bench);
            check(ends.size() == 2 && ends.getFirst().pos().equals(r.branch(Math.abs(r.spur())))
                && ends.getLast().pos().equals(end), "spur bookmarks");
          }
        }
        check(grades.size() == 24, "grade count");
        var mid = new SurveyMenu.Tip(bench, d, twin, 1L << SurveyMenu.SPUR_RIGHT, 0, 0, true);
        for (var job : SurveyMenu.Job.values()) {
          if (job == SurveyMenu.Job.NONE || twin && job == SurveyMenu.Job.LOOP) continue;
          for (boolean right : new boolean[] {false, true}) {
            var route = mid.route(job.option(right));
            var side = right ? d.getClockWise() : d.getCounterClockWise();
            var origin = twin && right ? bench.relative(side, 4) : bench;
            boolean loop = job == SurveyMenu.Job.LOOP;
            check(route.job() == job && route.right() == right && route.side() == side, "upgrade selection");
            check(route.reach() == (loop ? 20 : job.freight() ? 12 : 10) && route.site(0, 0).equals(origin)
                && route.site(-12, 4).equals(origin.relative(d, -12).relative(side, 4)), "upgrade geometry");
            if (job.freight()) {
              check(route.stationOffset() == (right ? -11 : 11), "freight station position");
              var stop = route.site(route.stationOffset(),3);
              int n = 0;
              for (int offset : WagonLayout.LONG.docks()) {
                check(stop.relative(right ? d : d.getOpposite(),offset)
                    .equals(route.site((right ? 1 : -1) * (n++ - 1) * 8,3)), "freight port");
              }
            }
            check(route.cost(0) == (loop ? 12 : job == SurveyMenu.Job.MINE ? 32 : job.freight() ? 16 : 8)
                && route.cost(1) == (job == SurveyMenu.Job.MINE ? 48 : job.freight() ? 32 : 24) && route.cost(2) == (loop ? 48 : 0),
                "facility price");
            var history = new SurveyLog();
            history.built(bench, route);
            check(history.at(bench).isEmpty(), "rail upgrade created a phantom end");
          }
        }
        for (int side : new int[] {SurveyMenu.SPUR_LEFT, SurveyMenu.SPUR_RIGHT}) {
          for (int n = 1; n <= 4; n++) {
            var turn = mid.route(side + n - 1);
            var outward = side == SurveyMenu.SPUR_LEFT ? d.getCounterClockWise() : d.getClockWise();
            var base = twin && side == SurveyMenu.SPUR_RIGHT ? bench.relative(outward, 4) : bench;
            check(turn.branch(0).equals(base) && turn.destination().equals(base.relative(outward, n * 8)),
                "existing turn must start on outside lane");
            check(turn.cost(0) == 2 * n && turn.cost(1) == 4 * n && turn.cost(2) == 8 * n,
                "turn charged for existing track");
            var history = new SurveyLog();
            history.built(bench, turn);
            check(history.at(bench).size() == 1 && history.at(bench).getFirst().pos().equals(turn.destination()),
                "turn created a phantom through end");
          }
        }
        if (twin) {
          var cross = mid.route(SurveyMenu.CROSSOVER);
          check(cross.rail(4, 0).equals(bench.relative(d, -4))
              && cross.rail(12, 4).equals(bench.relative(d, 4).relative(d.getClockWise(), 4)),
              "existing X geometry");
          check(cross.cost(0) == 4 && cross.cost(1) == 8 && cross.cost(2) == 16, "existing X cost");
          var history = new SurveyLog();
          history.built(bench, cross);
          check(history.at(bench).isEmpty(), "X created a fake rail end");
        }
      }
      var pos = bench.relative(d, 48);
      for (int i = 0; i < 300; i++) {
        var route = new SurveyMenu.Tip(pos, d, false, 0).route(d.getAxis() == Direction.Axis.X ? 22 : 23);
        log.built(bench, route);
        pos = route.at(32);
      }
    }
    var loader = SurveyLog.class.getDeclaredMethod("load", net.minecraft.nbt.CompoundTag.class, HolderLookup.Provider.class);
    loader.setAccessible(true);
    var copy = (SurveyLog) loader.invoke(null, log.save(new net.minecraft.nbt.CompoundTag(), null), null);
    check(copy.at(bench).equals(log.at(bench)) && copy.at(bench).size() == 4, "saved heights");
    var buf = new FriendlyByteBuf(Unpooled.buffer());
    try {
      for (var action : PlanPackets.Action.values()) {
        var draft = new Draft(7, Mode.BRANCH, new Finish(Style.TIMBER, Light.FROG, 4),
            List.of(new Point(-130, 22, -2), new Point(-180, 9, 2)));
        var order = new PlanPackets.Order(3, 52, action, 743,
            action == PlanPackets.Action.PREVIEW ? draft : null);
        PlanPackets.Order.CODEC.encode(buf, order);
        check(order.equals(PlanPackets.Order.CODEC.decode(buf)) && !buf.isReadable(), "planner request");
      }
      var quote = new PlanPackets.Report(3, 52, 1, 0, "Ready", false, false, List.of(bench), 1, 2);
      PlanPackets.Report.CODEC.encode(buf, quote);
      check(quote.equals(PlanPackets.Report.CODEC.decode(buf)) && !buf.isReadable(), "planner response");
      var tip = new SurveyMenu.Tip(bench, Direction.EAST, true, 1L << 46, 1L << 45, 1L << 44, true);
      var page = new SurveyMenu.Snapshot(bench, new byte[SurveyMenu.SIZE * SurveyMenu.SIZE],
          List.of(tip), Map.of(), copy.at(bench));
      page.write(buf);
      var received = SurveyMenu.Snapshot.read(buf);
      check(!buf.isReadable() && page.saved().equals(received.saved())
          && page.tips().equals(received.tips()), "packet");
      for (boolean failed : List.of(false, true)) {
        var reply = new SurveyPackets.Page(25, 14, page,
            failed ? "Clear the work site at -2215, -490, 368" : "Built 32 blocks", failed);
        SurveyPackets.Page.CODEC.encode(buf, reply);
        var result = SurveyPackets.Page.CODEC.decode(buf);
        check(!buf.isReadable() && result.menu() == 25 && result.revision() == 14
            && result.survey().tips().equals(page.tips()) && result.failed() == failed
            && result.message().equals(reply.message()), "construction result");
      }
      for (int i = 0; i < RailTraffic.CELLS; i++)
        check(RailTraffic.index(bench, RailTraffic.position(bench, i)) == i, "traffic coordinates");
      check(RailTraffic.index(bench, bench.above()) == -1
          && RailTraffic.index(bench, bench.below()) == -1
          && RailTraffic.index(bench, bench.east(89)) == -1
          && RailTraffic.index(bench, bench.north(89)) == -1, "traffic page bounds");
      var busy = new BitSet();
      int end = RailTraffic.CELLS - 1;
      busy.set(0, 30);
      busy.set(end);
      var signals = new ArrayList<RailTraffic.Head>();
      for (var aspect : RailTraffic.Aspect.values())
        signals.add(new RailTraffic.Head(end, bench.above(), Direction.from2DDataValue(aspect.ordinal()), aspect));
      var train = RailTraffic.marker(UUID.randomUUID(), "Pine Hollow • Pit Pony", -0.25, List.of(0, 6, 12));
      check(train.speed() == 50, "reverse speed");
      for (var live : List.of(
          new RailTraffic.Page(25, 8, List.of(train), signals, busy, BitSet.valueOf(new long[]{128})),
          new RailTraffic.Page(25, 8, List.of(), List.of(), new BitSet(), new BitSet()))) {
        RailTraffic.Page.CODEC.encode(buf, live);
        var data = RailTraffic.Page.CODEC.decode(buf);
        check(live.equals(data) && !buf.isReadable(), "traffic codec");
        check(data.matches(25, 8) && !data.matches(25, 9) && !data.matches(26, 8), "late update");
      }
      var station = new DispatchMenu.Stop(UUID.randomUUID(), "Hollow East", bench.north(32));
      var plan = new LineMenu.Route("Ore circuit", true, List.of(station.id(), UUID.randomUUID()));
      var marker = new LineMenu.Station(station.id(), station.name(), station.rail(), "Loader",
          "At stop · Pony", "Raw Iron", 64, 1, 60, 1);
      var fork = new LineMenu.Switch(bench, 7, -1, true, false, List.of(bench.south()));
      for (var action : LineMenu.Action.values()) {
        var request = new LineMenu.Request(25, 8, action, train.id(), bench, -1, plan);
        LineMenu.Request.CODEC.encode(buf, request);
        check(request.equals(LineMenu.Request.CODEC.decode(buf)) && !buf.isReadable(), "line order");
        var networkPage = new LineMenu.Page(25, 8, action, List.of(marker), List.of(fork), List.of(plan),
            busy, 160, "Route ready.");
        LineMenu.Page.CODEC.encode(buf, networkPage);
        check(networkPage.equals(LineMenu.Page.CODEC.decode(buf)) && !buf.isReadable(), "line networkPage");
      }
      var ledger = new RailLedger();
      ledger.select(bench, 2);
      var owner = UUID.randomUUID();
      ledger.savePlan(owner, plan, false);
      ledger.savePlan(owner, plan, false);
      var mining = new MiningLog();
      var rig = new MiningLog.Rig(bench, owner, Direction.NORTH);
      check(rig.face().equals(rig.pos(0,8,3)), "first cut");
      rig.enabled = rig.auto = true;
      rig.cursor = 17;
      rig.threshold = 32;
      rig.destination = station.id();
      rig.pony = train.id();
      rig.produced(50, 12);
      rig.produced(100, 5);
      check(rig.rate(1249) == 17 && rig.rate(1250) == 5 && rig.rate(1300) == 0, "rolling production");
      mining.rigs.put(bench, rig);
      var reread = MiningLog.load(mining.save(new net.minecraft.nbt.CompoundTag(), null), null).rigs.get(bench);
      check(reread.owner.equals(owner) && reread.enabled && reread.auto && reread.threshold == 32
          && reread.destination.equals(station.id()) && reread.pony.equals(train.id()) && reread.total == 17
          && reread.face().equals(rig.pos(2,9,1)), "mining state");
      var old = mining.save(new net.minecraft.nbt.CompoundTag(), null);
      old.getList("Rigs",10).getCompound(0).remove("LongCars");
      var legacy = MiningLog.load(old,null).rigs.get(bench);
      check(legacy.pos(0,3,1).equals(bench.north(8)) && reread.pos(0,3,1).equals(bench.north(11)),
          "legacy station alignment");
      var choices = List.of(new MiningMenu.Choice(train.id(), train.name()));
      var summary = new MiningMenu.Summary(bench, "Silver Peak", "Drilling", true, 7);
      var screen = new MiningMenu.Page(25, List.of(summary), bench, "Ready", "Raw iron", 48, 3, 2,
          37, 20, 1, 3, 45, true, true, 32, station.id(), train.id(), choices, choices, "Collecting", "Input");
      MiningMenu.Page.CODEC.encode(buf, screen);
      check(screen.equals(MiningMenu.Page.CODEC.decode(buf)) && !buf.isReadable(), "mine page");
      for (var action : MiningMenu.Action.values()) {
        var req = new MiningMenu.Request(25, action, bench, station.id(), 128);
        MiningMenu.Request.CODEC.encode(buf, req);
        check(req.equals(MiningMenu.Request.CODEC.decode(buf)) && !buf.isReadable(), "mine request");
      }
      var recovered = RailLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), null), null);
      check(recovered.exit(bench) == 2 && recovered.plans(owner).equals(List.of(plan)), "saved network");
      recovered.savePlan(UUID.randomUUID(), plan, true);
      check(recovered.plans(owner).equals(List.of(plan)), "private route");
      recovered.savePlan(owner, plan, true);
      recovered.select(bench, -1);
      check(recovered.plans(owner).isEmpty() && recovered.exit(bench) == -1, "reset network");
      for (var action : DispatchMenu.Action.values()) {
        var request = new DispatchMenu.Request(25, 8, train.id(), action, station.id(), "Hollow Express");
        DispatchMenu.Request.CODEC.encode(buf, request);
        check(request.equals(DispatchMenu.Request.CODEC.decode(buf)) && !buf.isReadable(), "dispatch command");
      }
      for (var mode : DispatchMenu.Mode.values()) {
        var info = new DispatchMenu.Report(25, 8, train.id(), mode, true, "Paused", station.name(),
            345, 6, 120, "Raw Iron", List.of(station), "");
        DispatchMenu.Report.CODEC.encode(buf, info);
        var result = DispatchMenu.Report.CODEC.decode(buf);
        check(info.equals(result) && !buf.isReadable(), "dispatch response");
        check(result.managed() == (mode == DispatchMenu.Mode.HAUL || mode == DispatchMenu.Mode.TRIP),
            "reject control of unmanaged routes");
      }
      var pony = new HaulMenu.Choice(UUID.randomUUID(), "Pine Hollow • Pit Pony", bench, false);
      var load = new HaulMenu.Choice(UUID.randomUUID(), "Deep cut", bench.east(24), true);
      var unload = new HaulMenu.Choice(UUID.randomUUID(), "Mill", bench.west(24), false);
      for (var action : HaulMenu.Action.values()) {
        var request = new HaulMenu.Request(25, action, pony.id(), load.id(), unload.id(), true);
        HaulMenu.Request.CODEC.encode(buf, request);
        check(request.equals(HaulMenu.Request.CODEC.decode(buf)) && !buf.isReadable(), "haul request");
      }
      var dispatch = new HaulMenu.Page(25, List.of(pony), List.of(load), List.of(unload),
          pony.id(), load.id(), unload.id(), false, true, "Upgrade stops");
      HaulMenu.Page.CODEC.encode(buf, dispatch);
      check(dispatch.equals(HaulMenu.Page.CODEC.decode(buf)) && !buf.isReadable(), "haul response");
    } finally {
      buf.release();
    }
    System.out.println("PASS waypoint grades, curves, limits and packets, all orientations, route geometry, tip masks, costs, saved heights, dispatch, traffic, network and mining packets, saved routes and cutters");
  }
}
