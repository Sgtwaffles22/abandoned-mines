package descentmines;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.*;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.schedule.*;
import com.simibubi.create.content.trains.schedule.condition.*;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** Bounded, read-only shortest-distance preview. Live movement and reservations stay with Create. */
final class Itineraries {
  final BitSet path = new BitSet();
  int length;
  private int budget = 32768;
  private record Step(TrackEdge edge, double start, double distance, Step prev) {}

  private static TrackEdge reverse(TrackGraph graph, TrackEdge edge) {
    return graph.getConnectionsFrom(edge.node2).get(edge.node1);
  }

  private void draw(SurveyMenu m, TrackGraph graph, Step step, double end) {
    for (; step != null; step = step.prev) {
      var edge = step.edge;
      double size = edge.getLength();
      double start = step.start;
      double stop = Math.min(size, end);
      end = Double.MAX_VALUE;
      if (size <= 0) continue;
      // Clip long straight edges to the current survey, even on thousand-block lines.
      if (!edge.isTurn()) {
        var box = new net.minecraft.world.phys.AABB(m.center).inflate(SurveyMenu.R + 1, 1, SurveyMenu.R + 1);
        var a = edge.node1.getLocation().getLocation();
        var b = edge.node2.getLocation().getLocation();
        if (!box.contains(a)) {
          var entry = box.clip(a, b);
          if (entry.isEmpty() && !box.contains(b)) continue;
          if (entry.isPresent()) start = Math.max(start, entry.get().distanceTo(a));
        }
        if (!box.contains(b)) stop = Math.min(stop, box.clip(b, a).map(v -> size - v.distanceTo(b)).orElse(size));
      }
      for (double d = start; d < stop; d += .5) {
        int i = RailTraffic.visible(m, BlockPos.containing(edge.getPosition(graph, d / size)));
        if (i >= 0) path.set(i);
      }
    }
  }

  private boolean leg(SurveyMenu m, Train t, GlobalStation from, GlobalStation to) {
    if (from == to) return true;
    var g = t.graph;
    var q = new PriorityQueue<Step>(Comparator.comparingDouble(Step::distance));
    if (from == null) {
      var front = t.carriages.getFirst().leadingBogey().leading();
      var back = t.carriages.getLast().trailingBogey().trailing();
      if (front.edge == null || back.edge == null) return false;
      q.add(new Step(front.edge, front.position, 0, null));
      var rev = reverse(g, back.edge);
      if (rev != null) q.add(new Step(rev, rev.getLength() - back.position, 0, null));
    } else {
      var a = g.locateNode(from.edgeLocation.getFirst());
      var b = g.locateNode(from.edgeLocation.getSecond());
      if (a == null || b == null) return false;
      for (var e : List.of(a, b)) {
        var edge = g.getConnectionsFrom(e).get(e == a ? b : a);
        if (edge != null) q.add(new Step(edge, from.getLocationOn(edge), 0, null));
      }
    }
    var visited = new HashSet<TrackEdge>();
    while (!q.isEmpty() && --budget > 0) {
      var step = q.remove();
      var edge = step.edge;
      if (edge.isInterDimensional() || !visited.add(edge)) continue;
      boolean blocked = false;
      for (var point : edge.getEdgeData().getPoints()) {
        double along = point.getLocationOn(edge);
        if (along < step.start - .001 || point == from) continue;
        if (!point.canNavigateVia(edge.node2)) { blocked = true; break; }
        if (point == to && to.canApproachFrom(edge.node2)) {
          draw(m, g, step, along);
          length += Math.round(step.distance + along - step.start);
          return true;
        }
      }
      if (blocked) continue;
      for (var next : g.getConnectionsFrom(edge.node2).values())
        if (!visited.contains(next) && !next.isInterDimensional() && edge.canTravelTo(next))
          q.add(new Step(next, 0, step.distance + edge.getLength() - step.start, step));
    }
    return false;
  }

  static boolean unique(TrackGraph g, GlobalStation point, String name) {
    if (name.isBlank() || name.contains("*") || name.contains("?")) return false;
    var filter = new DestinationInstruction();
    filter.getData().putString("Text", name);
    String regex = filter.getFilterForRegex();
    return name.matches(regex) && g.getPoints(EdgePointType.STATION).stream()
        .noneMatch(other -> other != point && other.name.matches(regex));
  }

  String process(ServerPlayer p, SurveyMenu m, LineMenu.Request req) {
    var route = req.route();
    var level = p.serverLevel();
    if (req.action() == LineMenu.Action.DELETE)
      return RailLedger.get(level).savePlan(p.getUUID(), route, true);
    var t = Create.RAILWAYS.trains.get(req.target());
    if (!RailDesk.idle(p, t) || m.traffic == null
        || m.traffic.trains().stream().noneMatch(marker -> marker.id().equals(t.id)))
      return "Select a parked Pit Pony.";
    if (route.stops().size() < 2) return "Choose at least two stops.";
    var stops = new ArrayList<GlobalStation>();
    var names = new ArrayList<String>();
    for (var id : route.stops()) {
      var point = t.graph.getPoint(EdgePointType.STATION, id);
      var stop = point == null ? null : PonyDispatch.stop(level, point);
      if (stop == null) return "Stop missing or unloaded.";
      if (!level.mayInteract(p, point.getBlockEntityPos())) return "Protected station.";
      if (!unique(t.graph, point, stop.name())) return "Use unique station names.";
      if (!stops.isEmpty() && stops.getLast() == point) return "Duplicate adjacent stops.";
      stops.add(point);
      names.add(stop.name());
    }
    if (route.loop() && stops.getFirst() == stops.getLast()) return "Loop returns automatically.";
    var from = t.getCurrentStation();
    var first = from == stops.getFirst() ? stops.get(1) : stops.getFirst();
    if (t.navigation.findPathTo(first, Double.MAX_VALUE) == null) return "No path to departure stop.";
    for (int i = 0; i < stops.size() + (route.loop() ? 1 : 0); i++) {
      int target = i % stops.size();
      var to = stops.get(target);
      if (!leg(m, t, from, to)) {
        length = 0;
        return budget <= 0 ? "Route too complex." : "No path to stop " + (target + 1) + ".";
      }
      from = to;
    }
    if (req.action() == LineMenu.Action.PREVIEW) return "Route ready.";
    if (req.action() == LineMenu.Action.SAVE) return RailLedger.get(level).savePlan(p.getUUID(), route, false);
    var schedule = new Schedule();
    schedule.cyclic = route.loop();
    for (int i = 0; i < stops.size(); i++) {
      var station = stops.get(i);
      String name = names.get(i);
      if (!name.equals(station.name) && !((StationBlockEntity) level.getBlockEntity(station.getBlockEntityPos()))
          .updateName(name)) return "Could not name a station.";
      var dest = new DestinationInstruction();
      dest.getData().putString("Text", name);
      dest.getData().putUUID("DescentSingleTrip", t.id);
      var wait = new IdleCargoCondition();
      wait.getData().putInt("Value", 3);
      var conditions = new ArrayList<ScheduleWaitCondition>();
      conditions.add(wait);
      schedule.entries.add(new ScheduleEntry(dest, new ArrayList<>(List.of(conditions))));
    }
    t.runtime.setSchedule(schedule, true);
    Create.RAILWAYS.markTracksDirty();
    return "Route started.";
  }
}
