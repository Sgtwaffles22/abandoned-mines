package terramines;

import static terramines.HaulMenu.NONE;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.schedule.*;
import com.simibubi.create.content.trains.schedule.condition.*;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import terramines.MiningLog.Rig;
import java.util.*;
import net.minecraft.server.level.*;

/** Match the largest waiting shipment first. A live Create order is also the durable pickup lock. */
final class MineDispatch {
  private MineDispatch() {}
  record Stop(TrackGraph graph, OreHaul.Dock dock) {}

  static Stop stop(ServerLevel level, Rig rig) {
    if (!SurveyMenu.loaded(level, rig.at)
        || !(level.getBlockEntity(rig.at) instanceof com.simibubi.create.content.trains.station.StationBlockEntity be)
        || be.getStation() == null) return null;
    var station = be.getStation();
    if(rig.pickupStation!=null && (!rig.pickupStation.equals(station.getId())
        || be.getAssemblyDirection()!=rig.back)) return null;
    for (var g : Create.RAILWAYS.trackNetworks.values()) {
      if (g.getPoint(EdgePointType.STATION, station.getId()) != station) continue;
      var dock = OreHaul.dock(level, station);
      if (dock != null && dock.load() && dock.reverse() && dock.layout()==rig.layout) return new Stop(g, dock);
    }
    return null;
  }

  static OreHaul.Dock unloading(ServerLevel l, TrackGraph graph, UUID id) {
    var point = graph.getPoint(EdgePointType.STATION, id);
    var dock = point == null ? null : OreHaul.dock(l, point);
    return dock != null && !dock.load() && dock.reverse() ? dock : null;
  }

  static boolean empty(Train t) {
    for (var car : t.carriages.subList(1, t.carriages.size())) {
      var inv = car.storage.getMountedItems();
      for (int i = 0; i < inv.getSlots(); i++) if (!inv.getStackInSlot(i).isEmpty()) return false;
    }
    return true;
  }

  static Train assigned(Stop stop) {
    var point = stop.dock.point();
    for (var t : Create.RAILWAYS.trains.values()) {
      if (t.graph != stop.graph) continue;
      var s = t.runtime.getSchedule();
      if (s == null) continue;
      for (var leg : s.entries) {
        if (!(leg.instruction instanceof DestinationInstruction dest)) continue;
        var tag = dest.getData();
        if (LegacyData.read(tag,"TerraPickup").hasUUID("TerraPickup") && tag.getUUID("TerraPickup").equals(point.getId())) return t;
        if (point.name.matches(dest.getFilterForRegex())) return t;
      }
    }
    return point.getPresentTrain() != null ? null : point.getImminentTrain();
  }

  static void run(ServerLevel level, Collection<Rig> rigs) {
    var pending = new ArrayList<Rig>();
    for (var r : rigs) {
      if (!SurveyMenu.loaded(level, r.at)) continue;
      r.collection = r.auto ? "Waiting for ore" : "Manual pickup";
      if (r.auto || !r.destination.equals(NONE)) pending.add(r);
    }
    pending.sort(Comparator.comparingInt((Rig r) -> r.stock).reversed());
    for (var r : pending) r.collection = dispatch(level, r);
  }

  private static String dispatch(ServerLevel level, Rig r) {
    var stop = stop(level, r);
    if (stop == null) return "Loader unavailable";
    var assigned = assigned(stop);
    if (assigned != null) {
      String stage = assigned.runtime.paused ? "Paused" :
          assigned.runtime.currentEntry == 0 ? "Collecting" : "Delivering";
      return stage + " · " + assigned.name.getString();
    }
    if (!r.auto) return "Manual pickup";
    if (r.stock < r.threshold) return "Waiting for ore";
    var owner = level.getServer().getPlayerList().getPlayer(r.owner);
    if (owner == null || owner.serverLevel() != level || !owner.isAlive() || !owner.mayBuild() || owner.isSpectator()) return "Owner away";
    var load = stop.dock;
    var unload = unloading(level, stop.graph, r.destination);
    if (unload == null || unload.layout() != load.layout()) return "Unloader unavailable";
    if (!level.mayInteract(owner, r.at) || !level.mayInteract(owner, unload.point().getBlockEntityPos()))
      return "Station protected";
    if (!Itineraries.unique(stop.graph, load.point(), load.name())
        || !Itineraries.unique(stop.graph, unload.point(), unload.name()) || load.name().equals(unload.name()))
      return "Rename duplicate stops";
    Train best = null;
    double distance = Double.MAX_VALUE;
    for (var t : Create.RAILWAYS.trains.values()) {
      if (t.graph != stop.graph || !r.pony.equals(NONE) && !r.pony.equals(t.id)
          || !RailDesk.idle(owner, t) || !load.fits(t) || !empty(t)) continue;
      if (load.point().getPresentTrain() != null && load.point().getPresentTrain() != t) continue;
      if (t.carriages.stream().anyMatch(c -> !c.anyAvailableEntity().getPassengers().isEmpty())) continue;
      double d = 0;
      if (t.getCurrentStation() != load.point()) {
        var path = t.navigation.findPathTo(load.point(), Double.MAX_VALUE);
        if (path == null) continue;
        d = Math.abs(path.distance);
      }
      if (d >= distance || t.getCurrentStation() != unload.point()
          && t.navigation.findPathTo(unload.point(), Double.MAX_VALUE) == null) continue;
      best = t;
      distance = d;
    }
    if (best == null) return "No idle reachable Pony";
    if (!load.nameIfDefault() || !unload.nameIfDefault()) return "Check station names";
    var schedule = new Schedule();
    schedule.cyclic = false;
    var pick = new DestinationInstruction();
    pick.getData().putString("Text", load.name());
    pick.getData().putUUID("TerraSingleTrip", best.id);
    pick.getData().putUUID("TerraPickup", load.point().getId());
    var idle = new IdleCargoCondition();
    idle.getData().putInt("Value", 3);
    var waits = new ArrayList<ScheduleWaitCondition>();
    waits.add(idle);
    schedule.entries.add(new ScheduleEntry(pick, new ArrayList<>(List.of(waits))));
    schedule.entries.add(OreHaul.leg(best, unload, 0));
    best.runtime.setSchedule(schedule, true);
    Create.RAILWAYS.markTracksDirty();
    return "Collecting · " + best.name.getString();
  }
}
