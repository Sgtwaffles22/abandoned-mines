package descentmines;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.ModList;

/** Use blocks registered by the installed Create version, without embedding its assets. */
final class MineEquipment {
  static final boolean AVAILABLE = ModList.get().isLoaded("create");

  // A pole has neither horizontal axis. The crosspiece joins the pole below at each end.
  private static final class Girders {
    static final BlockState POLE = part("metal_girder");
    static final BlockState X = part("metal_girder", "x", "true");
    static final BlockState Z = part("metal_girder", "z", "true");
    static final BlockState X_END = part("metal_girder", "x", "true", "bottom", "true");
    static final BlockState Z_END = part("metal_girder", "z", "true", "bottom", "true");
  }

  static BlockState column(BlockState fallback) {
    return Girders.POLE == null ? fallback : Girders.POLE;
  }

  static BlockState beam(boolean alongX, boolean end, BlockState fallback) {
    if (Girders.POLE == null) return fallback;
    if (alongX) return end ? Girders.X_END : Girders.X;
    return end ? Girders.Z_END : Girders.Z;
  }

  static BlockState part(String name, String... properties) {
    if (!AVAILABLE) return null;
    var block =
        BuiltInRegistries.BLOCK
            .getOptional(ResourceLocation.fromNamespaceAndPath("create", name))
            .orElse(null);
    if (block == null) return null;
    var state = block.defaultBlockState();
    for (int i = 0; i < properties.length; i += 2) {
      var key = block.getStateDefinition().getProperty(properties[i]);
      if (key != null) state = set(state, key, properties[i + 1]);
    }
    return state;
  }

  private static <V extends Comparable<V>> BlockState set(
      BlockState state, Property<V> key, String value) {
    return key.getValue(value).map(v -> state.setValue(key, v)).orElse(state);
  }
}
