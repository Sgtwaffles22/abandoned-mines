package terramines;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Compatibility with pre-23.1 saves and the existing Terra Profunda package. */
public final class LegacyData {
  private LegacyData() {}
  static String terrainClass(String name) { return "descent." + name; }
  private static final String OLD = "descent_mines";
  // Part of a deterministic UUID. Changing it would generate a second train for an old site.
  static String trainSeed() { return OLD + "/"; }
  private static final Map<String,String> KEYS = keys();

  private static Map<String,String> keys() {
    Map<String,String> keys = new HashMap<>();
    for (var name : new String[]{"Pony","Stop","Full","SingleTrip","Pickup","StationDrill"})
      keys.put("Terra"+name,"Descent"+name);
    for (var name : new String[]{"train_placed","unbound","express","ore_destination","lift_started",
        "girder_trip","intake","mill","rotation","batch_ticks"})
      keys.put("terra_mines:"+name,OLD+":"+name);
    return Map.copyOf(keys);
  }

  public static CompoundTag read(CompoundTag data,String key) {
    String prior = KEYS.get(key);
    if (prior != null && data.contains(prior)) {
      if (!data.contains(key)) data.put(key,data.get(prior));
      data.remove(prior);
    }
    return data;
  }

  static void register(DeferredRegister<?> registry,IEventBus bus) {
    for (var entry : registry.getEntries()) {
      var id = entry.getId();
      registry.addAlias(ResourceLocation.fromNamespaceAndPath(OLD,id.getPath()),id);
    }
    registry.register(bus);
  }

  static <T extends SavedData> T load(ServerLevel level,SavedData.Factory<T> factory,String suffix) {
    var storage = level.getDataStorage();
    String name = "terra_mines_" + suffix;
    T current = storage.get(factory,name);
    if (current != null) return current;
    T old = storage.get(factory,OLD+"_"+suffix);
    if (old == null) return storage.computeIfAbsent(factory,name);
    var registries = level.registryAccess();
    T migrated = factory.deserializer().apply(old.save(new CompoundTag(),registries),registries);
    migrated.setDirty();
    storage.set(name,migrated);
    return migrated;
  }

  static void resolveRename(net.neoforged.neoforge.event.ModMismatchEvent event) {
    // This mod now owns the previous registry entries. Leave unrelated mismatches alone.
    if (event.getPreviousVersion(OLD) != null && event.getCurrentVersion(OLD) == null)
      event.markResolved(OLD);
  }

  static void copyConfig() {
    var directory = FMLPaths.CONFIGDIR.get();
    var previous = directory.resolve(OLD+"-server.toml");
    var target = directory.resolve("terra_mines-server.toml");
    if (Files.isRegularFile(previous) && Files.notExists(target)) {
      try {
        Files.copy(previous,target);
      } catch (IOException ex) {
        com.mojang.logging.LogUtils.getLogger().warn("Could not migrate XL8 server config to {}",target,ex);
      }
    }
  }
}
