package descentmines;

import descent.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.neoforged.fml.ModList;

/** No linkage to either optional mod, even on a dedicated server. */
public record MineTrack(BlockState east, BlockState south, boolean narrow) {
  private static class Holder {
    static final MineTrack TRACK = resolve();
    static final MineTrack SURFACE = standard();
  }

  public static MineTrack get() {
    return Holder.TRACK;
  }

  public static MineTrack surface() {
    return Holder.SURFACE;
  }

  public boolean crossing(BlockState state) {
    return narrow && state.is(east.getBlock())
        && state == shape(east, east.getBlock().getStateDefinition().getProperty("shape"), "cr_o");
  }

  private static MineTrack standard() {
    if (ModList.get().isLoaded("create")) {
      var block =
          BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("create:track")).orElse(null);
      if (block != null) {
        var p = block.getStateDefinition().getProperty("shape");
        if (p != null) {
          var east = shape(block.defaultBlockState(), p, "xo");
          var south = shape(block.defaultBlockState(), p, "zo");
          if (east != null && south != null) return new MineTrack(east, south, false);
        }
      }
    }
    return vanilla();
  }

  private static MineTrack resolve() {
    if (ModList.get().isLoaded("create") && ModList.get().isLoaded("railways")) {
      for (String material : new String[] {"create_andesite", "spruce", "oak"}) {
        var id = ResourceLocation.parse("railways:track_" + material + "_narrow");
        var block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null) continue;
        var property = block.getStateDefinition().getProperty("shape");
        if (property == null) continue;
        var base = block.defaultBlockState();
        var east = shape(base, property, "xo");
        var south = shape(base, property, "zo");
        if (east != null && south != null) return new MineTrack(east, south, true);
      }
      com.mojang.logging.LogUtils.getLogger()
          .warn("No compatible Steam 'n' Rails narrow track registered. Using vanilla rails.");
    }
    return vanilla();
  }

  private static MineTrack vanilla() {
    var rail = Blocks.RAIL.defaultBlockState();
    return new MineTrack(
        rail.setValue(RailBlock.SHAPE, RailShape.EAST_WEST),
        rail.setValue(RailBlock.SHAPE, RailShape.NORTH_SOUTH),
        false);
  }

  private static <T extends Comparable<T>> BlockState shape(
      BlockState base, Property<T> p, String name) {
    return p.getValue(name).map(t -> base.setValue(p, t)).orElse(null);
  }
}
