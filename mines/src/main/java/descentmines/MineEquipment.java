package descentmines;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.ModList;

/** Use blocks registered by the installed Create version, without embedding its assets. */
public final class MineEquipment {
  static final boolean AVAILABLE = ModList.get().isLoaded("create");

  // Recognize legacy girder beams in older chunks.
  static boolean isGirder(BlockState state) {
    var girder = part("metal_girder");
    return girder != null && state.is(girder.getBlock());
  }

  public static BlockState stock(
      String name, net.minecraft.world.level.block.Block fallback, String... properties) {
    var state = part(name, properties);
    return state != null ? state : fallback.defaultBlockState();
  }

  public static BlockState part(String name, String... properties) {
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
