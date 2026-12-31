package descentmines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Switch preferences belong to the line. Named itineraries belong to each player. */
final class RailLedger extends SavedData {
  private final Map<BlockPos, Integer> exits = new HashMap<>();
  private final Map<UUID, List<LineMenu.Route>> plans = new HashMap<>();

  static RailLedger get(ServerLevel level) {
    return level.getDataStorage().computeIfAbsent(
        new Factory<>(RailLedger::new, RailLedger::load), "descent_mines_routes");
  }

  int exit(BlockPos at) { return exits.getOrDefault(at, -1); }

  void select(BlockPos at, int exit) {
    if (exit == -1) exits.remove(at);
    else exits.put(at, exit);
    setDirty();
  }

  List<LineMenu.Route> plans(UUID owner) {
    return List.copyOf(plans.getOrDefault(owner, List.of()));
  }

  String savePlan(UUID owner, LineMenu.Route route, boolean delete) {
    var list = plans.computeIfAbsent(owner, id -> new ArrayList<>());
    if (delete) {
      if (!list.remove(route)) return "Route changed. Refresh first.";
    } else {
      if (route.stops().size() < 2 || route.stops().size() > LineMenu.MAX_STOPS
          || route.name().isBlank() || route.name().length() > 40) return "Name a route with 2–8 stops.";
      if (list.stream().anyMatch(r -> r.name().equalsIgnoreCase(route.name())))
        return "Name already in use.";
      if (list.size() >= LineMenu.MAX_SAVED) return "Delete a saved route first.";
      list.add(route);
    }
    setDirty();
    return delete ? "Route deleted." : "Route saved.";
  }

  public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
    var switches = new ListTag();
    exits.forEach((pos, exit) -> {
      var entry = new CompoundTag();
      entry.putLong("At", pos.asLong());
      entry.putInt("Exit", exit);
      switches.add(entry);
    });
    tag.put("Switches", switches);
    var routes = new ListTag();
    plans.forEach((owner, list) -> list.forEach(r -> {
      var entry = new CompoundTag();
      entry.putUUID("Owner", owner);
      entry.putString("Name", r.name());
      entry.putBoolean("Loop", r.loop());
      var stops = new ListTag();
      r.stops().forEach(id -> stops.add(NbtUtils.createUUID(id)));
      entry.put("Stops", stops);
      routes.add(entry);
    }));
    tag.put("Routes", routes);
    return tag;
  }

  static RailLedger load(CompoundTag tag, HolderLookup.Provider registries) {
    var book = new RailLedger();
    for (var part : tag.getList("Switches", Tag.TAG_COMPOUND)) {
      var t = (CompoundTag) part;
      int exit = t.getInt("Exit");
      if (exit >= 0 && exit <= 2) book.exits.put(BlockPos.of(t.getLong("At")), exit);
    }
    for (var part : tag.getList("Routes", Tag.TAG_COMPOUND)) {
      var t = (CompoundTag) part;
      var ids = new ArrayList<UUID>();
      for (var id : t.getList("Stops", Tag.TAG_INT_ARRAY))
        if (((IntArrayTag) id).size() == 4) ids.add(NbtUtils.loadUUID(id));
      if (t.hasUUID("Owner")) book.savePlan(t.getUUID("Owner"),
          new LineMenu.Route(t.getString("Name"), t.getBoolean("Loop"), ids), false);
    }
    book.setDirty(false);
    return book;
  }
}
