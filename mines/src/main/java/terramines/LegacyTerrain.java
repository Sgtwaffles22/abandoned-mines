package terramines;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/** Pre-API Terra Profunda only. Never initialized with Terra Core v1 present. */
final class LegacyTerrain {
  private LegacyTerrain() {}

  private static final Class<?> PREVIEW = terrainClass("DistantWork$Region");
  private static final Class<?> STRATA = terrainClass("Strata");
  private static final DeepWorld DEEP = deepWorld();

  private static Class<?> terrainClass(String name) {
    var current = optional("terra." + name);
    return current != null ? current : optional(LegacyData.terrainClass(name));
  }

  private static Class<?> optional(String name) {
    try {
      return Class.forName(name, false, LegacyTerrain.class.getClassLoader());
    } catch (ClassNotFoundException | LinkageError absent) {
      return null;
    }
  }

  static boolean preview(WorldGenRegion region) {
    return PREVIEW != null && PREVIEW.isInstance(region);
  }

  static boolean isDeep(BiomeSource source) {
    return STRATA != null && STRATA.isInstance(source);
  }

  private record DeepWorld(Field integrated, Method top, Field hadal, Method overlaps) {}

  private static DeepWorld deepWorld() {
    if (STRATA == null) return null;
    try {
      var ocean = Class.forName(STRATA.getPackageName() + ".HadalOcean", false, STRATA.getClassLoader());
      return new DeepWorld(
          STRATA.getField("integrated"), STRATA.getMethod("top"), STRATA.getField("hadal"),
          ocean.getMethod("overlaps", Climate.Sampler.class, int.class, int.class, int.class,
              int.class, int.class, STRATA));
    } catch (ReflectiveOperationException | LinkageError error) {
      LogUtils.getLogger().warn("Unknown deep terrain API. Skipping mines in its worlds.", error);
      return null;
    }
  }

  static int floor(BiomeSource source, int minY) {
    if (!isDeep(source)) return minY + 24;
    if (DEEP == null) return Integer.MAX_VALUE;
    try {
      if (DEEP.integrated.getBoolean(source)) minY = Math.max(minY, (int) DEEP.top.invoke(source));
      return minY + 24;
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Cannot determine the integrated Nether boundary", error);
    }
  }


  static boolean submerged(BiomeSource source, Climate.Sampler sampler,
      int x1, int z1, int x2, int z2, int roof) {
    if (!isDeep(source)) return false;
    if (DEEP == null) return true;
    try {
      return DEEP.hadal.getBoolean(source)
          && (boolean) DEEP.overlaps.invoke(null, sampler, x1, z1, x2, z2, roof, source);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Cannot check the deep ocean boundary", error);
    }
  }
}
