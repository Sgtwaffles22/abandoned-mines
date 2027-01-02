package terramines;

import static terramines.DispatchMenu.*;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.*;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.neoforged.neoforge.network.PacketDistributor;

/** Optional Create integration for the selected Pit Pony. */
public final class PonyDispatch {
  private PonyDispatch() {}
  private static final String TRIP_ID = "TerraSingleTrip";

  private record Departure(String train, int tick) {}
  private static final Map<GlobalStation, Departure> departures = new WeakHashMap<>();

  public static void departing(Train train) {
    var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
    if (server == null || !server.isSameThread() || Create.RAILWAYS.trains.get(train.id) != train) return;
    var station = train.getCurrentStation();
    if (station != null) departures.put(station, new Departure(train.name.getString(), server.getTickCount()));
  }

  static String lastDeparture(ServerLevel level, GlobalStation station) {
    var recent = departures.get(station);
    return recent != null && level.getServer().getTickCount() - recent.tick() < 200
        ? "Departed · " + recent.train() : "No train";
  }

  static boolean trip(Train t) {
    var s = t.runtime.getSchedule();
    if (s == null || !t.runtime.isAutoSchedule || s.entries.isEmpty()
        || !(s.entries.getFirst().instruction instanceof DestinationInstruction leg)) return false;
    var tag = leg.getData();
    return LegacyData.read(tag,TRIP_ID).hasUUID(TRIP_ID) && tag.getUUID(TRIP_ID).equals(t.id);
  }

  // Arrival must release the controls even if the player closed the bench during the trip.
  public static void finish(Train t) {
    if (t.runtime != null && t.runtime.completed && trip(t)) {
      t.runtime.discardSchedule();
      Create.RAILWAYS.markTracksDirty();
    }
  }

  private static Mode mode(Train t) {
    if (OreHaul.dispatch(t) != null) return Mode.HAUL;
    if (trip(t)) return Mode.TRIP;
    return t.runtime.getSchedule() == null ? Mode.IDLE : Mode.EXTERNAL;
  }

  static Stop stop(ServerLevel level, GlobalStation point) {
    var pos = point.getBlockEntityPos();
    if (point.assembling || pos == null || !level.dimension().equals(point.getBlockEntityDimension())
        || !SurveyMenu.loaded(level, pos) || !(level.getBlockEntity(pos) instanceof StationBlockEntity be)
        || be.getStation() != point) return null;
    var rail = be.edgePoint.getGlobalPosition();
    if (!SurveyMenu.loaded(level, rail) || !level.getBlockState(rail).is(MineTrack.get().east().getBlock()))
      return null;
    String name = point.name.equals("Track Station") ? "Station " + pos.toShortString() : point.name;
    return name.length() > 128 ? null : new Stop(point.getId(), name, rail);
  }

  static String send(ServerPlayer p, Train t, Stop selected) {
    if (Math.abs(t.speed) > .001 || t.navigation.destination != null) return "Park the train first.";
    var point = t.graph.getPoint(EdgePointType.STATION, selected.id());
    if (point == null || !selected.equals(stop(p.serverLevel(), point))) return "Station changed. Pick again.";
    if (point == t.getCurrentStation()) return "Already at this station.";
    var pos = point.getBlockEntityPos();
    if (!p.serverLevel().mayInteract(p, pos)) return "Protected station.";
    String name = selected.name();
    if (name.isBlank() || name.contains("*") || name.contains("?")) return "Rename this stop in Create.";
    var leg = new DestinationInstruction();
    leg.getData().putString("Text", name);
    leg.getData().putUUID(TRIP_ID, t.id);
    String regex = leg.getFilterForRegex();
    if (!name.matches(regex) || t.graph.getPoints(EdgePointType.STATION).stream()
        .anyMatch(other -> point != other && other.name.matches(regex))) return "Use a unique station name.";
    if (t.navigation.findPathTo(point, Double.MAX_VALUE) == null) return "No path to this station.";
    if (!name.equals(point.name)
        && !((StationBlockEntity) p.serverLevel().getBlockEntity(pos)).updateName(name))
      return "Could not name this stop.";
    var s = new Schedule();
    s.cyclic = false;
    s.entries.add(new ScheduleEntry(leg, new ArrayList<>(List.of(new ArrayList<>()))));
    t.runtime.setSchedule(s, true);
    Create.RAILWAYS.markTracksDirty();
    return "Train dispatched.";
  }

  private static String execute(ServerPlayer p, SurveyMenu m, Request req, Train t) {
    if (req.action() == Action.INSPECT) return "";
    var last = m.report;
    var mode = mode(t);
    if (last == null || !last.train().equals(t.id) || last.mode() != mode
        || m.inspectedSchedule != t.runtime.getSchedule()) return "Train changed. Try again.";
    if (req.action() == Action.RENAME) {
      String name = req.name().strip();
      if (name.isBlank() || name.codePoints().anyMatch(c -> c == 167 || Character.isISOControl(c)))
        return "Enter a valid train name.";
      t.name = Component.literal(name);
      PacketDistributor.sendToAllPlayers(new TrainEditPacket.TrainEditReturnPacket(
          t.id, name, t.icon.getId(), t.mapColorIndex));
      Create.RAILWAYS.markTracksDirty();
      return "Train renamed.";
    }
    if (t.manualTick) return "Release manual controls.";
    if (req.action() == Action.SEND && mode == Mode.IDLE) {
      for (var selected : last.stops())
        if (selected.id().equals(req.station())) return send(p, t, selected);
      return "Choose a listed station.";
    }
    if (!last.managed()) return "No bench route to control.";
    switch (req.action()) {
      case PAUSE -> {
        t.runtime.paused = true;
        t.navigation.cancelNavigation();
        t.targetSpeed = 0;
      }
      case RESUME -> {
        if (!t.runtime.paused || t.navigation.destination != null || Math.abs(t.speed) > .001)
          return "Wait for the train to stop.";
        t.runtime.paused = false;
      }
      case STOP -> {
        t.runtime.discardSchedule();
        t.targetSpeed = 0;
      }
      default -> { return "Choose a valid action."; }
    }
    Create.RAILWAYS.markTracksDirty();
    return switch (req.action()) {
      case PAUSE -> "Route paused.";
      case RESUME -> "Route resumed.";
      default -> "Route removed.";
    };
  }

  private static String status(Train t, Mode mode) {
    if (mode == Mode.EXTERNAL) return "Create schedule";
    if (mode == Mode.IDLE) return Math.abs(t.speed) > .001 ? "Manual" : "Parked";
    if (t.runtime.paused) return Math.abs(t.speed) > .001 ? "Braking" : "Paused";
    if (t.navigation.waitingForSignal != null) return "Awaiting signal";
    if (t.navigation.destination != null) return mode == Mode.HAUL ? "Hauling" : "In transit";
    if (t.runtime.state == ScheduleRuntime.State.POST_TRANSIT)
      return mode == Mode.TRIP ? "Arriving" : t.runtime.currentEntry == 0 ? "Loading" : "Unloading";
    return "Finding route";
  }

  private static String destination(Train t, Mode mode) {
    if (t.navigation.destination != null) return t.navigation.destination.name;
    if (mode == Mode.HAUL || mode == Mode.TRIP) {
      var list = t.runtime.getSchedule().entries;
      return list.get(t.runtime.currentEntry % list.size()).instruction.getData().getString("Text");
    }
    return t.getCurrentStation() == null ? "" : t.getCurrentStation().name;
  }

  static Report handle(ServerPlayer p, SurveyMenu m, Request req) {
    var t = Create.RAILWAYS.trains.get(req.train());
    var level = p.serverLevel();
    if (t == null || t.graph == null || t.invalid || t.derailed || !OreHaul.permitted(p, t)
        || !OreHaul.pony(t) || t.carriages.getFirst().anyAvailableEntity().level() != level) {
      m.inspectedSchedule = null;
      return new Report(m.containerId, m.revision, req.train(), Mode.VIEW, false,
          "View only", "", 0, 0, 0, "", List.of(), "Requires your loaded Pit Pony.");
    }
    String message = execute(p, m, req, t);
    var mode = mode(t);
    var stops = new ArrayList<Stop>();
    if (mode == Mode.IDLE) {
      for (var station : t.graph.getPoints(EdgePointType.STATION)) {
        if (station == t.getCurrentStation()) continue;
        var offer = stop(level, station);
        if (offer != null) stops.add(offer);
      }
      stops.sort(Comparator.comparingDouble(s -> s.rail().distSqr(m.center)));
      if (stops.size() > 64) stops.subList(64, stops.size()).clear();
    }
    int items = 0, used = 0, slots = 0;
    var kinds = new LinkedHashSet<String>();
    for (var car : t.carriages.subList(1, t.carriages.size())) {
      var inv = car.storage.getMountedItems();
      slots += inv.getSlots();
      for (int i = 0; i < inv.getSlots(); i++) {
        var stack = inv.getStackInSlot(i);
        if (stack.isEmpty()) continue;
        used++;
        items += stack.getCount();
        kinds.add(stack.getHoverName().getString());
      }
    }
    String cargo = kinds.isEmpty() ? "Empty" : kinds.size() == 1 ? kinds.getFirst() : kinds.size() + " types";
    String dest = destination(t, mode);
    m.inspectedSchedule = t.runtime.getSchedule();
    return new Report(m.containerId, m.revision, t.id, mode, t.runtime.paused, status(t, mode),
        dest.substring(0, Math.min(dest.length(), 128)), items, used, slots,
        cargo.substring(0, Math.min(64, cargo.length())), stops, message);
  }
}
