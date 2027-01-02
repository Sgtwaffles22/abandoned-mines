package terramines;

import terramines.internal.terracore.OptionalTypes;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import terra.api.v1.TerrainApi;

/** The mine's safety margins belong here, independent of the terrain provider. */
final class TerrainCompat {
  private TerrainCompat() {}
  static final int COAST_CHECK_Y = 54;
  private static final boolean V1 = hasApi();

  private static boolean hasApi() {
    return OptionalTypes.present("terra.api.v1.TerrainApi", TerrainCompat.class);
  }

  static boolean preview(WorldGenRegion region) {
    return V1 ? TerrainApi.isPreview(region) : LegacyTerrain.preview(region);
  }

  static boolean isDeep(BiomeSource source) {
    return V1 ? TerrainApi.isTerra(source) : LegacyTerrain.isDeep(source);
  }

  static int floor(BiomeSource source, int minY) {
    if (!V1) return LegacyTerrain.floor(source, minY);
    return Math.max(minY, TerrainApi.integratedNetherTop(source).orElse(minY)) + 24;
  }

  static boolean submerged(BiomeSource source, Climate.Sampler sampler,
      int x1, int z1, int x2, int z2, int roof) {
    int survey = Math.min(roof, COAST_CHECK_Y);
    return V1 ? TerrainApi.overlapsHadalOcean(source, sampler, x1, z1, x2, z2, survey)
              : LegacyTerrain.submerged(source, sampler, x1, z1, x2, z2, survey);
  }
}
