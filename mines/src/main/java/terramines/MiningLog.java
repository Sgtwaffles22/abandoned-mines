package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/** Persistent cutter cursor, undelivered drops and pickup policy. Live measurements are resampled. */
final class MiningLog extends SavedData {
  final Map<BlockPos, Rig> rigs = new LinkedHashMap<>();

  static MiningLog get(ServerLevel l) {
    return LegacyData.load(l, new Factory<>(MiningLog::new, MiningLog::load), "drills");
  }

  static final class Rig {
    final BlockPos at;
    final UUID owner;
    final Direction back, side;
    WagonLayout layout = WagonLayout.LONG;
    UUID destination = HaulMenu.NONE, pony = HaulMenu.NONE;
    boolean enabled, auto, ore;
    UUID pickupStation; // A linked loader has no station drill.
    int threshold = 64, cursor, total, rpm, progress, stock, slots, used, chute, spoil;
    String state = "Paused", collection = "Manual pickup", name = "Mining station", cargo = "Empty";
    final List<ItemStack> buffer = new ArrayList<>();
    final Deque<Batch> output = new ArrayDeque<>();
    record Batch(long time, int items) {}

    Rig(BlockPos at, UUID owner, Direction back) {
      this.at = at.immutable();
      this.owner = owner;
      this.back = back;
      this.side = back.getClockWise();
    }
    // Coordinates relative to the center of the rail, irrespective of track orientation.
    BlockPos pos(int along, int across, int y) {
      return at.relative(back, layout.stop + along).relative(side, across - 3).above(y - 1);
    }
    BlockPos face() {
      return pos(cursor % 3, 8 + cursor / 9, 3 - cursor / 3 % 3);
    }
    int rate(long now) {
      while (!output.isEmpty() && output.peekFirst().time() <= now - 1200) output.removeFirst();
      return output.stream().mapToInt(Batch::items).sum();
    }
    void produced(long now, int items) {
      total += items;
      output.addLast(new Batch(now, items));
      rate(now);
    }
  }

  @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
    ListTag sites = new ListTag();
    for (var rig : rigs.values()) {
      var data = new CompoundTag();
      data.putLong("At", rig.at.asLong());
      data.putBoolean("LongCars", rig.layout == WagonLayout.LONG);
      data.putUUID("Owner", rig.owner);
      if(rig.pickupStation!=null) data.putUUID("PickupStation",rig.pickupStation);
      data.putString("Back", rig.back.getName());
      data.putBoolean("Enabled", rig.enabled);
      data.putBoolean("Automatic", rig.auto);
      data.putUUID("Destination", rig.destination);
      data.putUUID("Pony", rig.pony);
      data.putInt("Threshold", rig.threshold);
      data.putInt("Cursor", rig.cursor);
      data.putInt("Total", rig.total);
      data.putBoolean("Ore", rig.ore);
      var buffer = new ListTag();
      for (var stack : rig.buffer) if (!stack.isEmpty()) buffer.add(stack.save(registries));
      data.put("Buffer", buffer);
      sites.add(data);
    }
    tag.put("Rigs", sites);
    return tag;
  }

  static MiningLog load(CompoundTag tag, HolderLookup.Provider registries) {
    var book = new MiningLog();
    for (var item : tag.getList("Rigs", Tag.TAG_COMPOUND)) {
      var data = (CompoundTag) item;
      var back = Direction.byName(data.getString("Back"));
      if (back == null || !back.getAxis().isHorizontal() || !data.hasUUID("Owner")) continue;
      var rig = new Rig(BlockPos.of(data.getLong("At")), data.getUUID("Owner"), back);
      rig.layout = data.getBoolean("LongCars") ? WagonLayout.LONG : WagonLayout.ORIGINAL;
      if(data.hasUUID("PickupStation")) rig.pickupStation=data.getUUID("PickupStation");
      rig.enabled = data.getBoolean("Enabled") && rig.pickupStation==null;
      rig.auto = data.getBoolean("Automatic");
      rig.destination = data.getUUID("Destination");
      rig.pony = data.getUUID("Pony");
      rig.threshold = Math.clamp(data.getInt("Threshold"), 1, 1024);
      rig.cursor = Math.clamp(data.getInt("Cursor"), 0, MiningMenu.DEPTH * 9);
      rig.total = data.getInt("Total");
      rig.ore = data.getBoolean("Ore");
      for (var drop : data.getList("Buffer", Tag.TAG_COMPOUND))
        ItemStack.parse(registries, drop).ifPresent(rig.buffer::add);
      book.rigs.put(rig.at, rig);
    }
    return book;
  }
}
