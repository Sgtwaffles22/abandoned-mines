package descentmines;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.*;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Resolve the common approach to a fork. The rail on its approach is the persistent key. */
public final class Turnouts {
  private Turnouts() {}
  private static final String SWITCH = "com.railwayteam.railways.content.switches.TrackSwitch";

  private static BlockPos approach(TrackNode node, Vec3 direction) {
    return BlockPos.containing(node.getLocation().getLocation().subtract(direction.scale(.5)));
  }

  private static int exit(Vec3 d, TrackEdge edge) {
    if (!edge.isTurn()) return 0;
    var delta = edge.node2.getLocation().getLocation().subtract(edge.node1.getLocation().getLocation());
    double side = d.x * delta.z - d.z * delta.x;
    return Math.abs(side) < .01 ? 0 : side < 0 ? 1 : 2;
  }

  private static TrackEdgePoint hardware(TrackEdge in) {
    for (var point : in.getEdgeData().getPoints())
      if (point.getClass().getName().equals(SWITCH)) return point;
    return null;
  }

  // Create supplies only legal exits. Never change scheduled navigation, player steering,
  // following bogeys or a physical Steam 'n' Rails switch.
  public static TravellingPoint.ITrackSelector selector(Navigation nav, TravellingPoint.ITrackSelector fallback) {
    if (nav.destination != null || nav.train.manualSteer != TravellingPoint.SteerDirection.NONE)
      return fallback;
    return (graph, choices) -> {
      var options = choices.getSecond();
      var server = ServerLifecycleHooks.getCurrentServer();
      if (options.size() < 2 || server == null || !server.isSameThread()
          || Create.RAILWAYS.trains.get(nav.train.id) != nav.train) return fallback.apply(graph, choices);
      var node = options.getFirst().getValue().node1;
      var level = server.getLevel(node.getLocation().dimension);
      if (level == null) return fallback.apply(graph, choices);
      for (var entry : graph.getConnectionsFrom(node).entrySet()) {
        var in = graph.getConnectionsFrom(entry.getKey()).get(node);
        if (in == null || in.isTurn() || in.isInterDimensional() || !in.canTravelTo(options.getFirst().getValue())
            || hardware(in) != null) continue;
        var d = in.getDirection(false);
        var at = approach(node, d);
        int want = RailLedger.get(level).exit(at);
        if (want < 0 || !SurveyMenu.loaded(level, at)
            || !level.getBlockState(at).is(MineTrack.get().east().getBlock())) continue;
        for (var choice : options)
          if (exit(d, choice.getValue()) == want) return choice;
      }
      return fallback.apply(graph, choices);
    };
  }

  record Fork(LineMenu.Switch view, TrackEdgePoint device, Map<Integer, TrackEdge> options) {}

  static List<Fork> scan(ServerLevel level, SurveyMenu m) {
    var result = new ArrayList<Fork>();
    var bounds = new AABB(m.center).inflate(SurveyMenu.R + 1, 1, SurveyMenu.R + 1);
    var blocked = new HashSet<UUID>();
    for (var t : Create.RAILWAYS.trains.values()) {
      blocked.addAll(t.occupiedSignalBlocks.keySet());
      blocked.addAll(t.reservedSignalBlocks);
    }
    for (var graph : Create.RAILWAYS.trackNetworks.values()) {
      var box = graph.getBounds(level).box;
      if (box == null || !box.intersects(bounds)) continue;
      for (var loc : graph.getNodes()) {
        if (!level.dimension().equals(loc.dimension) || !bounds.contains(loc.getLocation())) continue;
        var node = graph.locateNode(loc);
        if (node == null) continue;
        var edges = graph.getConnectionsFrom(node);
        if (edges.size() < 3) continue;
        for (var from : edges.keySet()) {
          var in = graph.getConnectionsFrom(from).get(node);
          if (in == null || in.isTurn() || in.isInterDimensional()) continue;
          var d = in.getDirection(false);
          var at = approach(node, d);
          if (RailTraffic.visible(m, at) < 0 || !SurveyMenu.loaded(level, at)
              || !level.getBlockState(at).is(MineTrack.get().east().getBlock())) continue;
          var options = new HashMap<Integer, TrackEdge>();
          boolean ambiguous = false;
          for (var edge : edges.values()) {
            if (edge.isInterDimensional() || !in.canTravelTo(edge)) continue;
            if (options.put(exit(d, edge), edge) != null) ambiguous = true;
          }
          if (ambiguous || options.size() < 2) continue;
          boolean locked = false;
          for (var edge : edges.values()) {
            var group = edge.getEdgeData().getGroupAtPosition(graph, .01);
            if (group != null && blocked.contains(group)) locked = true;
          }
          for (var t : Create.RAILWAYS.trains.values()) {
            if (t.graph != graph || locked) continue;
            for (var car : t.carriages) {
              var pos = car.leadingBogey().getAnchorPosition();
              var other = car.trailingBogey().getAnchorPosition();
              if (pos != null && pos.distanceToSqr(loc.getLocation()) < 25
                  || other != null && other.distanceToSqr(loc.getLocation()) < 25) locked = true;
            }
          }
          int mask = 0, selected = RailLedger.get(level).exit(at);
          for (int key : options.keySet()) mask |= 1 << key;
          var device = hardware(in);
          if (device != null) {
            selected = -1;
            try {
              var type = device.getClass();
              locked |= (boolean) type.getMethod("isLocked").invoke(device);
              var target = type.getMethod("getSwitchTarget").invoke(device);
              for (var e : options.entrySet())
                if (e.getValue().node2.getLocation().equals(target)) selected = e.getKey();
              if (selected < 0) locked = true;
            } catch (ReflectiveOperationException e) { locked = true; }
          }
          if (!options.containsKey(selected)) selected = -1;
          var line = new ArrayList<BlockPos>();
          var out = options.get(selected < 0 ? 0 : selected);
          if (out != null) for (int k = 0; k < 16; k++) {
            double fraction = (k + .5) / 16 * Math.min(1, 9 / out.getLength());
            var cell = BlockPos.containing(out.getPosition(graph, fraction));
            if (!line.contains(cell)) line.add(cell);
          }
          result.add(new Fork(new LineMenu.Switch(at, mask, selected, locked, device != null, line),
              device, options));
          if (result.size() == 256) return result;
        }
      }
    }
    return result;
  }

  static String change(ServerPlayer p, Fork f, int exit) {
    if (f.view.locked()) return "Switch locked by rail traffic.";
    var level = p.serverLevel();
    if (!level.mayInteract(p, f.view.at())) return "Protected switch.";
    if (!f.options.containsKey(exit) && exit != -1) return "Exit unavailable.";
    if (f.device == null) {
      RailLedger.get(level).select(f.view.at(), exit);
      return exit == -1 ? "Driver control restored." : "Switch set.";
    }
    if (exit < 0) return "Use the physical switch.";
    try {
      var type = f.device.getClass();
      var state = type.getMethod("getTargetState", TrackNodeLocation.class)
          .invoke(f.device, f.options.get(exit).node2.getLocation());
      if (state == null) return "Exit unavailable.";
      if (f.view.selected() != exit && !(boolean) type.getMethod("trySetSwitchState", state.getClass())
          .invoke(f.device, state)) return "Switch locked.";
      Create.RAILWAYS.markTracksDirty();
      return "Switch set.";
    } catch (ReflectiveOperationException e) { return "Unsupported switch."; }
  }
}
