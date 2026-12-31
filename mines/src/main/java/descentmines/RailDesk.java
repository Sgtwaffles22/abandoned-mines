package descentmines;

import static descentmines.LineMenu.*;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.neoforged.neoforge.capabilities.Capabilities;

final class RailDesk {
  private RailDesk() {}

  static boolean idle(ServerPlayer p, Train t) {
    return t != null && t.graph != null && !t.invalid && !t.derailed && !t.manualTick
        && t.runtime.getSchedule() == null && t.navigation.destination == null && Math.abs(t.speed) <= .001
        && OreHaul.permitted(p, t) && OreHaul.pony(t)
        && t.carriages.getFirst().anyAvailableEntity().level() == p.serverLevel();
  }

  private static String call(ServerPlayer p, TrackGraph g, GlobalStation station, DispatchMenu.Stop stop) {
    Train nearest = null;
    double distance = Double.MAX_VALUE;
    if (station.getPresentTrain() != null) return "Station already occupied.";
    if (station.getImminentTrain() != null) return "A train is on the way.";
    for (var t : Create.RAILWAYS.trains.values()) {
      if (t.graph != g || !idle(p, t)) continue;
      var path = t.navigation.findPathTo(station, Double.MAX_VALUE);
      if (path != null && Math.abs(path.distance) < distance) {
        nearest = t;
        distance = Math.abs(path.distance);
      }
    }
    return nearest == null ? "No idle Pony can reach here." : PonyDispatch.send(p, nearest, stop);
  }

  private static String rename(ServerPlayer p, TrackGraph g, GlobalStation point, String name) {
    if (!Itineraries.unique(g, point, name)) return "Choose a unique name.";
    for (var t : Create.RAILWAYS.trains.values()) {
      if (t.graph != g) continue;
      if (t.navigation.destination == point) return "Train approaching this stop.";
      var s = t.runtime.getSchedule();
      if (s == null) continue;
      for (var leg : s.entries) if (leg.instruction instanceof DestinationInstruction dest
          && (point.name.matches(dest.getFilterForRegex()) || name.matches(dest.getFilterForRegex())))
        return "Stop the active route first.";
    }
    var be = (StationBlockEntity) p.serverLevel().getBlockEntity(point.getBlockEntityPos());
    if (!be.updateName(name)) return "Station changed. Try again.";
    Create.RAILWAYS.markTracksDirty();
    return "Station renamed.";
  }

  private static String clip(String s, int max) {
    return s.substring(0, Math.min(s.length(), max));
  }

  private static Station describe(ServerLevel l, GlobalStation station, DispatchMenu.Stop stop) {
    var dock = OreHaul.dock(l, station);
    int items = 0, used = 0, slots = 0;
    double fill = 0;
    String kind = "Platform";
    var kinds = new LinkedHashSet<String>();
    if (dock != null) {
      kind = dock.load() ? "Loader" : "Unloader";
      var back = dock.station().getAssemblyDirection();
      for (int offset : dock.layout().docks()) {
        var bin = station.getBlockEntityPos().relative(back, offset).above(dock.load() ? 3 : -1);
        if (!SurveyMenu.loaded(l, bin) || !l.getBlockState(bin).is(MineEquipment.part("item_vault").getBlock()))
          continue;
        var inv = l.getCapability(Capabilities.ItemHandler.BLOCK, bin, Direction.UP);
        if (inv == null) continue;
        slots += inv.getSlots();
        for (int i = 0; i < inv.getSlots(); i++) {
          var stack = inv.getStackInSlot(i);
          if (stack.isEmpty()) continue;
          used++;
          items += stack.getCount();
          fill += (double) stack.getCount() / Math.max(1, Math.min(stack.getMaxStackSize(), inv.getSlotLimit(i)));
          kinds.add(stack.getHoverName().getString());
        }
      }
    }
    var train = station.getPresentTrain();
    String status = PonyDispatch.lastDeparture(l, station);
    if (train != null) status = "At stop · " + train.name.getString();
    else if ((train = station.getImminentTrain()) != null) status = "Inbound · " + train.name.getString();
    String cargo = kinds.isEmpty() ? "Empty" : kinds.size() == 1 ? kinds.getFirst() : kinds.size() + " types";
    return new Station(stop.id(), stop.name(), stop.rail(), kind, clip(status, 80), clip(cargo, 64),
        items, used, slots, slots == 0 ? 0 : (int) Math.min(100, Math.floor(fill * 100 / slots)));
  }

  static Page handle(ServerPlayer p, SurveyMenu m, Request req) {
    var l = p.serverLevel();
    String message = "";
    var forks = Turnouts.scan(l, m);
    var plan = new Itineraries();
    var stations = new ArrayList<Station>();
    var name = req.route().name().strip();
    boolean valid = !name.isBlank() && name.codePoints().noneMatch(c -> c == 167 || Character.isISOControl(c));
    if (req.action() == Action.TURN) {
      message = "Switch unavailable.";
      for (var f : forks) if (f.view().at().equals(req.at())) {
        message = Turnouts.change(p, f, req.exit());
        break;
      }
      forks = Turnouts.scan(l, m);
    } else if (req.action() == Action.CALL || req.action() == Action.RENAME) {
      message = "Station unavailable.";
      for (var g : Create.RAILWAYS.trackNetworks.values()) {
        var point = g.getPoint(EdgePointType.STATION, req.target());
        var stop = point == null ? null : PonyDispatch.stop(l, point);
        if (stop == null || RailTraffic.visible(m, stop.rail()) < 0
            || !l.mayInteract(p, point.getBlockEntityPos())) continue;
        message = req.action() == Action.CALL ? call(p, g, point, stop)
            : !valid ? "Enter a station name." : rename(p, g, point, name);
        break;
      }
    } else if (req.action() != Action.LIST) {
      message = req.action() == Action.SAVE && !valid ? "Enter a route name." : plan.process(p, m, req);
    }
    for (var g : Create.RAILWAYS.trackNetworks.values()) {
      for (var point : g.getPoints(EdgePointType.STATION)) {
        if (stations.size() >= 128) break;
        var pos = point.getBlockEntityPos();
        if (pos == null || Math.abs(pos.getY() - m.center.getY()) > 16
            || Math.abs(pos.getX() - m.center.getX()) > SurveyMenu.R + 16
            || Math.abs(pos.getZ() - m.center.getZ()) > SurveyMenu.R + 16) continue;
        var stop = PonyDispatch.stop(l, point);
        if (stop != null && RailTraffic.visible(m, stop.rail()) >= 0) stations.add(describe(l, point, stop));
      }
    }
    stations.sort(Comparator.comparing(Station::id));
    return new Page(m.containerId, m.revision, req.action(), stations,
        forks.stream().map(Turnouts.Fork::view).toList(), RailLedger.get(l).plans(p.getUUID()),
        plan.path, plan.length, message);
  }
}
