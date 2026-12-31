package descentmines;

import static descentmines.SurveyMenu.*;

import java.util.*;
import net.minecraft.core.*;

/** Deterministic snapping shared by the workbench overlay and server.
 * Waypoints are cursor positions. Only the server chooses the actual starting rail. */
public final class TrackPlanner {
  public static final int LIMIT = 256, POINTS = 16;
  public enum Mode {
    EXTEND("Extend"), BRANCH("Branch"), REFIT("Renovate"), LEFT("Double left"), RIGHT("Double right");
    public final String label;
    Mode(String label) { this.label = label; }
    public boolean refit() { return this == REFIT || widen(); }
    public boolean widen() { return this == LEFT || this == RIGHT; }
  }
  public enum Style { INHERIT, TIMBER, BLACKSTONE, DEEPSLATE, COPPER }
  public enum Light { DEFAULT, LANTERN, SOUL, FROG, GLOWSTONE }
  public record Finish(Style style, Light light, int spacing) {
    public static final Finish DEFAULT = new Finish(Style.INHERIT, Light.DEFAULT, 6);
  }
  public record Point(int x, int z, int rise) {}
  public record Draft(int index, Mode mode, Finish finish, List<Point> points) {
    public Draft { points = List.copyOf(points); }
  }
  public record Layout(List<Route> routes, List<BlockPos> stops, int length, Mode mode) {
    public int cost(int ingredient) {
      if (!mode.refit()) return routes.stream().mapToInt(r -> r.cost(ingredient)).sum();
      if (ingredient == 2) return mode.widen() ? length : 0;
      // Renovation reuses the original rails. Widening pays for one extra track.
      return length / 8 * (ingredient == 0 ? 2 : 4)
          * (mode == Mode.REFIT && routes.getFirst().tip().twin() ? 2 : 1);
    }
    public BlockPos end() { return stops.getLast(); }
  }

  private final List<Route> routes = new ArrayList<>();
  private final List<BlockPos> stops = new ArrayList<>();
  private Tip head;
  private int length;
  private TrackPlanner(Tip origin) { head = origin; }

  public static Layout solve(Tip start, Draft draft) {
    var p = new TrackPlanner(start);
    var mode = draft.mode;
    int spacing = draft.finish.spacing;
    if (spacing != 4 && spacing != 6 && spacing != 8) throw new IllegalArgumentException("Invalid spacing");
    if (start.existing() != (mode != Mode.EXTEND) || mode.widen() && start.twin())
      throw new IllegalArgumentException("Choose a compatible rail");
    if (draft.points.isEmpty() || draft.points.size() > (mode.refit() ? 1 : POINTS))
      throw new IllegalArgumentException(mode.refit() ? "Pick one end of the stretch" : "Use 1 to 16 waypoints");
    for (var point : draft.points) {
      p.leg(point, mode);
      p.stops.add(p.head.pos());
    }
    return new Layout(List.copyOf(p.routes), List.copyOf(p.stops), p.length, mode);
  }

  private void add(Route r) {
    length += r.tip().existing() ? Math.abs(r.spur()) : r.length();
    if (length > LIMIT) throw new IllegalArgumentException("Maximum 256 blocks per plan");
    routes.add(r);
    head = new Tip(r.destination(), r.spur() != 0 ? r.branchDirection() : r.exit(),
        r.spur() == 0 && r.tip().twin(), 0);
  }

  private static int units(int distance) { return Math.max(0, (distance + 4) / 8); }

  private static int project(Vec3i v, Direction d) {
    return v.get(d.getAxis()) * d.getAxisDirection().getStep();
  }

  private void leg(Point point, Mode mode) {
    var d = head.direction();
    var right = d.getClockWise();
    if (Math.abs((long) point.x - head.pos().getX()) > LIMIT + 8
        || Math.abs((long) point.z - head.pos().getZ()) > LIMIT + 8
        || Math.abs((long) point.rise) > LIMIT / 8)
      throw new IllegalArgumentException("Waypoint too far");
    var delta = new Vec3i(point.x - head.pos().getX(), 0, point.z - head.pos().getZ());
    int ahead = project(delta, d), side = project(delta, right);
    int rise = point.rise;
    if (mode.refit()) {
      if (rise != 0) throw new IllegalArgumentException("Choose level track");
      var origin = head.pos();
      if (ahead < 0) {
        if (head.twin()) origin = origin.relative(right, 4);
        d = d.getOpposite();
      }
      if (mode == Mode.LEFT) origin = origin.relative(d.getCounterClockWise(), 4);
      head = new Tip(origin.relative(d.getOpposite()), d, head.twin() || mode.widen(), 0);
      straight(Math.max(1, units(Math.abs(ahead) + 1)), 0);
      return;
    }
    if (head.existing()) {
      if (Math.abs(side) < 4) throw new IllegalArgumentException("Click beside the line to branch");
      int distance = Math.abs(side) - (head.twin() && side > 0 ? 4 : 0);
      add(head.route(side < 0 ? SPUR_LEFT : SPUR_RIGHT));
      straight(units(distance - 8), rise);
      return;
    }
    if (ahead < -4) throw new IllegalArgumentException("Turn sideways before going back");
    if (Math.abs(side) < 5) {
      if (ahead < 4) throw new IllegalArgumentException("Click farther ahead");
      straight(units(ahead), rise);
      return;
    }
    // A twin arc pivots around the midpoint of the two lanes. Measure both
    // approach and departure from the actual left rail after the turn.
    var exit = side < 0 ? d.getCounterClockWise() : right;
    var bend = new Route(head, 16, exit, 0);
    var offset = bend.destination().subtract(head.pos());
    int before = units(ahead - project(offset, d));
    int after = units(Math.abs(side) - project(offset, exit));
    int first = before + after == 0 ? 0 : Math.round((float) rise * before / (before + after));
    straight(before, first);
    add(new Route(head, 16, exit, 0));
    straight(after, rise - first);
  }

  private void straight(int count, int rise) {
    if (Math.abs(rise) > count) throw new IllegalArgumentException("Grade needs 8 straight blocks per Y");
    for (int done = 0; done < count; ) {
      int n = Math.min(count - done, 4);
      int dy = Math.round((float) rise * (done + n) / count) - Math.round((float) rise * done / count);
      add(new Route(head, n * 8, head.direction(), dy));
      done += n;
    }
  }
}
