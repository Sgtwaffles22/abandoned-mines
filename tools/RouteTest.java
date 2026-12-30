package descentmines;

import io.netty.buffer.Unpooled;
import java.util.*;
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
        var grades = new HashSet<String>();
        for (int i = 0; i < SurveyMenu.OPTIONS; i++) {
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
      var tip = new SurveyMenu.Tip(bench, Direction.EAST, true, 1L << 38, 1L << 37, 1L << 36, true);
      var page = new SurveyMenu.Snapshot(bench, new byte[SurveyMenu.SIZE * SurveyMenu.SIZE],
          List.of(tip), Map.of(), copy.at(bench));
      page.write(buf);
      var received = SurveyMenu.Snapshot.read(buf);
      check(!buf.isReadable() && page.saved().equals(received.saved())
          && page.tips().equals(received.tips()), "packet");
    } finally {
      buf.release();
    }
    System.out.println("PASS all orientations, route geometry, tip masks, costs and saved heights");
  }
}
