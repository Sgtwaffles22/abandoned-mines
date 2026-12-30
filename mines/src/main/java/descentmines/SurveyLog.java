package descentmines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Keep only the current ends extended by each bench. Never trust these as live track. */
final class SurveyLog extends SavedData {
  private final Map<BlockPos, LinkedHashMap<BlockPos, SurveyMenu.Tip>> ends = new HashMap<>();

  static SurveyLog get(ServerLevel level) {
    return level
        .getDataStorage()
        .computeIfAbsent(new Factory<>(SurveyLog::new, SurveyLog::load), "descent_mines_surveys");
  }

  List<SurveyMenu.Tip> at(BlockPos bench) {
    var history = ends.get(bench);
    return history == null ? List.of() : List.copyOf(history.values());
  }

  void built(BlockPos bench, SurveyMenu.Route r) {
    if (r.tip().existing() && r.crossover()) return;
    var history = ends.computeIfAbsent(bench, k -> new LinkedHashMap<>());
    if (!r.tip().existing()) history.remove(r.tip().pos());
    if (r.spur() != 0) {
      var branch = r.branch(Math.abs(r.spur()));
      history.putLast(branch, new SurveyMenu.Tip(branch, r.branchDirection(), false, 0));
    }
    if (!r.tip().existing()) {
      var end = r.at(r.length());
      history.putLast(end, new SurveyMenu.Tip(end, r.exit(), r.tip().twin(), 0));
    }
    while (history.size() > 64) history.pollFirstEntry();
    setDirty();
  }

  @Override
  public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
    var list = new ListTag();
    ends.forEach(
        (bench, history) ->
            history
                .values()
                .forEach(
                    t -> {
                      var entry = new CompoundTag();
                      entry.putLong("Bench", bench.asLong());
                      entry.putLong("End", t.pos().asLong());
                      entry.putString("Facing", t.direction().getName());
                      entry.putBoolean("Twin", t.twin());
                      list.add(entry);
                    }));
    tag.put("Ends", list);
    return tag;
  }

  private static SurveyLog load(CompoundTag tag, HolderLookup.Provider registries) {
    var log = new SurveyLog();
    for (var item : tag.getList("Ends", Tag.TAG_COMPOUND)) {
      var entry = (CompoundTag) item;
      var bench = BlockPos.of(entry.getLong("Bench"));
      var end = BlockPos.of(entry.getLong("End"));
      var dir = Direction.byName(entry.getString("Facing"));
      if (dir == null || !dir.getAxis().isHorizontal()) continue;
      log.ends
          .computeIfAbsent(bench, k -> new LinkedHashMap<>())
          .put(end, new SurveyMenu.Tip(end, dir, entry.getBoolean("Twin"), 0));
    }
    return log;
  }
}
