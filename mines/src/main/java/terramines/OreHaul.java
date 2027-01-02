package terramines;

import static terramines.HaulMenu.*;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.*;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.*;
import com.simibubi.create.content.trains.schedule.condition.*;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.BlockState;

/** Native cyclic schedules. Create owns navigation, reservations, cargo and persistence. */
public final class OreHaul {
  private OreHaul() {}
  private static final String DRIVER = "TerraPony", STOP = "TerraStop", FULL = "TerraFull";
  private static final int LIMIT = 64;

  static CompoundTag dispatch(Train t) {
    if (t.runtime == null || !t.runtime.isAutoSchedule) return null;
    var s = t.runtime.getSchedule();
    if (s == null || !s.cyclic || s.entries.size() != 2
        || !(s.entries.getFirst().instruction instanceof DestinationInstruction leg)) return null;
    var data = LegacyData.read(leg.getData(),DRIVER);
    LegacyData.read(data,STOP);
    LegacyData.read(data,FULL);
    return data.hasUUID(DRIVER) && data.getUUID(DRIVER).equals(t.id)
        && data.hasUUID(STOP) && LegacyData.read(s.entries.getLast().instruction.getData(),STOP).hasUUID(STOP) ? data : null;
  }

  public static boolean driving(Train t) {
    return t.runtime != null && !t.runtime.paused && (dispatch(t) != null || PonyDispatch.trip(t));
  }

  static ScheduleEntry leg(Train t, Dock dock, int slots) {
    return leg(t,dock,slots,1);
  }

  static ScheduleEntry leg(Train t,Dock dock,int slots,int minimum) {
    var dest = new DestinationInstruction();
    var tag = dest.getData();
    tag.putString("Text", dock.name());
    tag.putUUID(STOP, dock.point.getId());
    if (dock.load) {
      tag.putUUID(DRIVER, t.id);
      tag.putBoolean(FULL, slots > 0);
    }
    var condition = new ItemThresholdCondition();
    var data = condition.getData();
    // The empty filter matches any cargo. Stack mode counts only completely filled stacks.
    data.putInt("Measure", slots > 0 ? 1 : 0);
    data.putInt("Operator", (dock.load ? CargoThresholdCondition.Ops.GREATER
        : CargoThresholdCondition.Ops.LESS).ordinal());
    data.putString("Threshold", Integer.toString(dock.load ? Math.max(minimum-1, slots - 1) : 1));
    var waits = new ArrayList<ScheduleWaitCondition>();
    waits.add(condition);
    if (dock.load && slots == 0) {
      var idle = new IdleCargoCondition();
      idle.getData().putInt("Value", 3);
      waits.add(idle);
    }
    return new ScheduleEntry(dest, new ArrayList<>(List.of(waits)));
  }

  record Dock(GlobalStation point, StationBlockEntity station, boolean load, boolean reverse, WagonLayout layout) {
    boolean fits(Train train) {
      return train.carriages.getFirst().bogeySpacing == 2 * layout.axle;
    }
    String name() {
      return point.name.equals("Track Station")
          ? (load ? "Load " : "Unload ") + point.getBlockEntityPos().toShortString() : point.name;
    }
    Choice choice() {
      String label = name();
      if (label.equals((load ? "Load " : "Unload ") + point.getBlockEntityPos().toShortString())) {
        String direction = station.getAssemblyDirection().getOpposite().getName();
        label = Character.toUpperCase(direction.charAt(0)) + direction.substring(1)
            + "bound " + (load ? "loader" : "unloader");
      }
      return new Choice(point.getId(), label, point.getBlockEntityPos(), !reverse);
    }
    boolean nameIfDefault() {
      return !point.name.equals("Track Station") || station.updateName(name());
    }
  }

  // Recognize both wheelbases, including older two-interface stops.
  static Dock dock(ServerLevel level, GlobalStation point) {
    var at = point.getBlockEntityPos();
    if (point.assembling || at == null || !level.dimension().equals(point.getBlockEntityDimension())
        || !SurveyMenu.loaded(level, at) || !(level.getBlockEntity(at) instanceof StationBlockEntity station)
        || station.getStation() != point || point.name.length() > 128) return null;
    var rail = station.edgePoint.getGlobalPosition();
    if (!SurveyMenu.loaded(level, rail) || !level.getBlockState(rail).is(MineTrack.get().east().getBlock())) return null;
    var back = station.getAssemblyDirection();
    if (back == null || !at.equals(rail.relative(back.getClockWise(), 3).above())) return null;
    var layout = port(level, at.relative(back, WagonLayout.LONG.stop).above())
        ? WagonLayout.LONG : WagonLayout.ORIGINAL;
    var center = at.relative(back, layout.stop).above();
    if (!port(level, center) || !port(level, center.relative(back, layout.pitch))) return null;
    var vault = MineEquipment.part("item_vault").getBlock();
    boolean load = level.getBlockState(center.above(2)).is(vault);
    if (!load && !level.getBlockState(center.below(2)).is(vault)) return null;
    return new Dock(point, station, load, port(level, center.relative(back, -layout.pitch)), layout);
  }

  private static boolean port(ServerLevel level, BlockPos at) {
    return SurveyMenu.loaded(level, at)
        && level.getBlockState(at).is(MineEquipment.part("portable_storage_interface").getBlock());
  }

  static boolean pony(Train t) {
    if (!t.doubleEnded || t.carriages.size() != 3 || !t.carriageSpacing.equals(List.of(4, 4))) return false;
    int spacing = t.carriages.getFirst().bogeySpacing;
    if (spacing != 2 * WagonLayout.ORIGINAL.axle && spacing != 2 * WagonLayout.LONG.axle) return false;
    var port = MineEquipment.part("portable_storage_interface").getBlock();
    var vault = MineEquipment.part("item_vault").getBlock();
    for (int i = 0; i < 3; i++) {
      var car = t.carriages.get(i);
      var entity = car.anyAvailableEntity();
      if (!car.isOnTwoBogeys() || car.bogeySpacing != spacing || entity == null
          || !(entity.getContraption() instanceof CarriageContraption body)) return false;
      if (i == 0) {
        if (body.getSeats().size() != 3 || !body.hasForwardControls() || !body.hasBackwardControls()) return false;
      } else if (car.storage == null || car.storage.getMountedItems().getSlots() == 0
          || body.getBlocks().values().stream().filter(b -> b.state().is(port)).count() != 2
          || body.getBlocks().values().stream().filter(b -> b.state().is(vault)).count() != 3) return false;
    }
    return true;
  }

  static boolean permitted(ServerPlayer p, Train t) {
    return p.getUUID().equals(t.owner) || p.hasPermissions(2);
  }

  private static boolean unique(Train t, Dock dock) {
    String name = dock.name();
    if (name.isBlank() || name.contains("*") || name.contains("?")) return false;
    var filter = new DestinationInstruction();
    filter.getData().putString("Text", name);
    String regex = filter.getFilterForRegex();
    return name.matches(regex) && t.graph.getPoints(EdgePointType.STATION).stream()
        .noneMatch(other -> other != dock.point && other.name.matches(regex));
  }

  private static String upgrade(ServerPlayer p, Dock load, Dock unload) {
    if (load == null || unload == null || !load.load || unload.load) return "Refresh both stops first.";
    var blocks = new LinkedHashMap<BlockPos, BlockState>();
    int count = 0;
    for (var dock : List.of(load, unload)) {
      if (dock.reverse) continue;
      var at = dock.point.getBlockEntityPos();
      if (!p.serverLevel().mayInteract(p, at)) return "Protected station.";
      var back = dock.station.getAssemblyDirection();
      RailFacilities.dock(blocks, at.below().relative(back, dock.layout.stop - dock.layout.pitch), back.getClockWise(), dock.load);
      count++;
    }
    if (count == 0) return "Both stops already support reverse arrivals.";
    String error = TunnelPlan.addDocks(p, blocks, count);
    return error == null ? "Docks ready. Choose a departure mode." : error;
  }

  private static String start(ServerPlayer p, Train t, Dock load, Dock unload, boolean full) {
    if (t.runtime.getSchedule() != null) return "Remove the current schedule first.";
    if (load == null || unload == null || !load.load || unload.load) return "Select two connected freight stops.";
    if (t.invalid || t.derailed || t.manualTick || Math.abs(t.speed) > .001 || t.navigation.destination != null)
      return "Park the Pit Pony and release the controls.";
    if (!load.fits(t) || !unload.fits(t)) return "Check wagon spacing at both stops.";
    if (!load.reverse || !unload.reverse) return "Add a third interface to each older stop.";
    for (var stop : List.of(load, unload)) {
      if (!p.serverLevel().mayInteract(p, stop.point.getBlockEntityPos())) return "Protected station.";
      if (!unique(t, stop)) return "Give both stations unique names without wildcards.";
    }
    if (t.getCurrentStation() != load.point && t.navigation.findPathTo(load.point, Double.MAX_VALUE) == null)
      return "No path to loader. Check the station direction.";
    if (t.getCurrentStation() != unload.point && t.navigation.findPathTo(unload.point, Double.MAX_VALUE) == null)
      return "No path to unloader. Check the station direction.";
    if (!load.nameIfDefault() || !unload.nameIfDefault()) return "Refresh the station list.";
    int slots = 0;
    for (var car : t.carriages) slots += car.storage.getAllItems().getSlots();
    var schedule = new Schedule();
    schedule.cyclic = true;
    schedule.entries.add(leg(t, load, full ? slots : 0));
    schedule.entries.add(leg(t, unload, 0));
    t.runtime.setSchedule(schedule, true);
    Create.RAILWAYS.markTracksDirty();
    return "Ore haul started.";
  }

  private static String status(Train t, boolean active) {
    if (!active) return t.runtime.getSchedule() == null ? "Ready to dispatch." : "Another schedule is installed.";
    if (t.runtime.paused) return "Paused in Create.";
    if (t.derailed) return "Derailed. Recover the train in Create.";
    boolean first = t.runtime.currentEntry == 0;
    if (t.navigation.destination != null) return first ? "Heading to load." : "Heading to unload.";
    if (t.runtime.state == ScheduleRuntime.State.POST_TRANSIT) return first ? "Waiting for cargo." : "Unloading cargo.";
    return "Finding a path. Check signals and stop directions.";
  }

  public static Page handle(ServerPlayer p, SurveyMenu menu, Request request) {
    var level = p.serverLevel();
    var trains = new ArrayList<Choice>();
    var loads = new ArrayList<Choice>();
    var unloads = new ArrayList<Choice>();
    for (var train : Create.RAILWAYS.trains.values()) {
      if (!permitted(p, train) || train.carriages.isEmpty()) continue;
      var car = train.carriages.getFirst();
      var entity = car.anyAvailableEntity();
      boolean active = dispatch(train) != null;
      if (!active && (entity == null || entity.level() != level || !pony(train))) continue;
      var anchor = entity == null ? car.leadingBogey().getAnchorPosition() : entity.position();
      if (anchor == null) continue;
      var pos = BlockPos.containing(anchor);
      String name = train.name.getString();
      trains.add(new Choice(train.id, name.substring(0, Math.min(128, name.length())), pos, false));
    }
    trains.sort(Comparator.comparingDouble(c -> c.pos().distSqr(menu.bench)));
    if (trains.size() > LIMIT) trains.subList(LIMIT, trains.size()).clear();
    UUID id = request.train();
    if (request.action() == Action.LIST && !trains.isEmpty()
        && trains.stream().noneMatch(c -> c.id().equals(request.train()))) id = trains.getFirst().id();
    Train t = Create.RAILWAYS.trains.get(id);
    if (t == null || trains.stream().noneMatch(c -> c.id().equals(t.id)))
      return new Page(menu.containerId, trains, loads, unloads, NONE, NONE, NONE, false, false,
          "No available Pit Pony. Load your parked train.");
    var docks = new HashMap<UUID, Dock>();
    if (t.graph != null) for (var point : t.graph.getPoints(EdgePointType.STATION)) {
      var dock = dock(level, point);
      if (dock == null || !dock.fits(t)) continue;
      docks.put(point.getId(), dock);
      var choices = dock.load ? loads : unloads;
      choices.add(dock.choice());
    }
    for (var choices : List.of(loads, unloads)) {
      choices.sort(Comparator.comparingDouble(c -> c.pos().distSqr(menu.bench)));
      if (choices.size() > LIMIT) choices.subList(LIMIT, choices.size()).clear();
    }
    String message = null;
    if (request.action() != Action.LIST) {
      if (menu.haul == null || !menu.haul.train().equals(id)) message = "Refresh before dispatching.";
      else if (request.action() == Action.STOP) {
        if (dispatch(t) == null) message = "No bench schedule to stop.";
        else {
          t.runtime.discardSchedule();
          t.targetSpeed = 0;
          Create.RAILWAYS.markTracksDirty();
          message = "Schedule removed. Manual controls available.";
        }
      } else if (menu.haul.loads().stream().noneMatch(c -> c.id().equals(request.load()))
          || menu.haul.unloads().stream().noneMatch(c -> c.id().equals(request.unload()))) {
        message = "Refresh both stops first.";
      } else if (request.action() == Action.UPGRADE) {
        message = upgrade(p, docks.get(request.load()), docks.get(request.unload()));
        for (var choices : List.of(loads, unloads)) {
          choices.replaceAll(c -> {
            var current = dock(level, docks.get(c.id()).point);
            return current == null ? c : current.choice();
          });
        }
      } else message = start(p, t, docks.get(request.load()), docks.get(request.unload()), request.full());
    }
    var tag = dispatch(t);
    if (message == null) {
      if (tag == null && (loads.isEmpty() || unloads.isEmpty()))
        message = "Build or load both freight stops on this railway.";
      else message = status(t, tag != null);
    }
    return new Page(menu.containerId, trains, loads, unloads, id,
        tag == null ? request.load() : tag.getUUID(STOP),
        tag == null ? request.unload() : t.runtime.schedule.entries.getLast().instruction.getData().getUUID(STOP),
        tag != null, tag == null ? request.full() : tag.getBoolean(FULL), message);
  }
}
