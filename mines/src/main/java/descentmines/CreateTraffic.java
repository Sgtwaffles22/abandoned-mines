package descentmines;

import static descentmines.RailTraffic.*;
import static descentmines.SurveyMenu.R;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.track.ITrackBlock;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;

/** Server only. Never force a chunk load or change a train, signal or reservation. */
final class CreateTraffic implements Source {
  private final List<BlockPos> devices = new ArrayList<>();
  private final Map<UUID, IntArrayList> sections = new HashMap<>();
  private final Set<TrackGraph> indexed = new HashSet<>();

  public void sample(ServerLevel level, SurveyMenu menu, Page page, boolean refresh) {
    if (refresh) {
      indexed.clear();
      sections.clear();
      devices.clear();
      findSignals(level, menu.center);
    }
    for (var pos : devices) {
      if (page.signals().size() >= MAX_HEADS) break;
      if (!SurveyMenu.loaded(level, pos)
          || !(level.getBlockEntity(pos) instanceof SignalBlockEntity signal)) continue;
      var rail = signal.edgePoint.getGlobalPosition();
      int i = visible(menu, rail);
      if (i < 0 || !SurveyMenu.loaded(level, rail)) continue;
      var state = level.getBlockState(rail);
      if (!(state.getBlock() instanceof ITrackBlock track)) continue;
      var axes = track.getTrackAxes(level, rail, state);
      if (axes.isEmpty()) continue;
      var axis = axes.getFirst().scale(signal.edgePoint.getTargetDirection().getStep());
      var side = Direction.getNearest(axis.x, 0, axis.z);
      var aspect = switch (signal.getState()) {
        case RED -> Aspect.RED;
        case YELLOW -> Aspect.YELLOW;
        case GREEN -> Aspect.GREEN;
        default -> Aspect.INVALID;
      };
      page.signals().add(new Head(i, pos, side, aspect));
    }
    var occupied = new HashSet<UUID>();
    var reserved = new HashSet<UUID>();
    for (var train : Create.RAILWAYS.trains.values()) {
      var graph = train.graph;
      if (graph == null || train.derailed || train.invalid) continue;
      if (indexed.add(graph)) indexGraph(graph, level, menu);
      // Create's group.trains also includes reservations. Only count actual occupancy.
      occupied.addAll(train.occupiedSignalBlocks.keySet());
      reserved.addAll(train.reservedSignalBlocks);
      var cars = new ArrayList<Integer>();
      for (var car : train.carriages) {
        var a = wheel(level, graph, car.leadingBogey().leading());
        var b = wheel(level, graph, car.trailingBogey().trailing());
        int cell = -1;
        if (a != null && b != null) cell = visible(menu, BlockPos.containing(a.lerp(b, 0.5)));
        if (cell < 0 && a != null) cell = visible(menu, BlockPos.containing(a));
        if (cell < 0 && b != null) cell = visible(menu, BlockPos.containing(b));
        if (cell < 0) continue;
        page.occupied().set(cell);
        if (cars.size() < MAX_CARS) cars.add(cell);
      }
      if (!cars.isEmpty() && page.trains().size() < MAX_TRAINS) {
        // Keep the marker on the same carriage when the schedule reverses.
        page.trains().add(marker(train.id, train.name.getString(), train.speed, cars));
      }
    }
    reserved.removeAll(occupied);
    for (var group : reserved) {
      var cells = sections.get(group);
      if (cells != null) cells.forEach((int cell) -> page.reserved().set(cell));
    }
    for (var group : occupied) {
      var cells = sections.get(group);
      if (cells != null) cells.forEach((int cell) -> page.occupied().set(cell));
    }
  }

  // Use the track point, not the entity anchor (a block above the rail).
  // A remote Create train may have no entity in a non-ticking survey chunk.
  static boolean trainIn(ServerLevel level, Set<BlockPos> site) {
    for (var train : Create.RAILWAYS.trains.values()) {
      if (train.graph == null || train.invalid) continue;
      for (var car : train.carriages) {
        var a = wheel(level, train.graph, car.leadingBogey().leading());
        var b = wheel(level, train.graph, car.trailingBogey().trailing());
        if (a == null && b == null) continue;
        if (a == null) a = b;
        if (b == null) b = a;
        int steps = Math.clamp((long) Math.ceil(a.distanceTo(b)), 1, 128);
        for (int i = 0; i <= steps; i++)
          if (site.contains(BlockPos.containing(a.lerp(b, (double) i / steps)))) return true;
      }
    }
    return false;
  }

  private static Vec3 wheel(ServerLevel level, TrackGraph graph, TravellingPoint p) {
    if (p == null || p.edge == null || p.edge.isInterDimensional()
        || !level.dimension().equals(p.edge.node1.getLocation().dimension)) return null;
    double length = p.edge.getLength();
    return length > 0 ? p.edge.getPosition(graph, Math.clamp(p.position / length, 0, 1)) : null;
  }

  private void findSignals(ServerLevel level, BlockPos center) {
    // Signal posts may be outside the page even when the protected rail is inside it.
    int radius = R + 16;
    for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++)
      for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
        var chunk = level.getChunkSource().getChunkNow(x, z);
        if (chunk == null) continue;
        for (var be : chunk.getBlockEntities().values())
          if (be instanceof SignalBlockEntity signal
              && Math.abs(be.getBlockPos().getY() - center.getY()) <= 16
              && index(center, signal.edgePoint.getGlobalPosition()) >= 0)
            devices.add(be.getBlockPos());
      }
  }

  private void indexGraph(TrackGraph graph, ServerLevel level, SurveyMenu menu) {
    var box = new AABB(menu.center).inflate(R + 1, 1, R + 1);
    var bounds = graph.getBounds(level).box;
    if (bounds == null || !bounds.intersects(box)) return;
    for (var loc : graph.getNodes()) {
      if (!level.dimension().equals(loc.dimension)) continue;
      var node = graph.locateNode(loc);
      if (node == null) continue;
      for (var edge : graph.getConnectionsFrom(node).values()) {
        if (edge.isInterDimensional() || edge.node1.getNetId() >= edge.node2.getNetId()) continue;
        double length = edge.getLength();
        if (!(length > 0)) continue;
        double lo = 0, hi = 1;
        if (!edge.isTurn()) {
          // Clip before sampling. A straight edge can span thousands of blocks.
          var a = edge.node1.getLocation().getLocation();
          var b = edge.node2.getLocation().getLocation();
          if (!box.contains(a)) {
            var entry = box.clip(a, b);
            if (entry.isEmpty() && !box.contains(b)) continue;
            if (entry.isPresent()) lo = entry.get().distanceTo(a) / length;
          }
          if (!box.contains(b))
            hi = box.clip(b, a).map(v -> 1 - v.distanceTo(b) / length).orElse(1d);
        } else if (!edge.getTurn().getBounds().intersects(box)) continue;
        int steps = Math.clamp((long) Math.ceil((hi - lo) * length * 2), 1, 2048);
        for (int n = 0; n < steps; n++) {
          double t = lo + (hi - lo) * (n + 0.5) / steps;
          int i = visible(menu, BlockPos.containing(edge.getPosition(graph, t)));
          if (i < 0) continue;
          UUID id = edge.getEdgeData().getGroupAtPosition(graph, t * length);
          if (id == null) continue;
          var cells = sections.computeIfAbsent(id, key -> new IntArrayList());
          if (cells.isEmpty() || cells.getInt(cells.size() - 1) != i) cells.add(i);
        }
      }
    }
  }
}
