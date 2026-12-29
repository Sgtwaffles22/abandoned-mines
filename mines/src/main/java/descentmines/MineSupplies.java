package descentmines;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** Only for barrels newly placed by this feature. Existing loot tables remain intact. */
final class MineSupplies {
  private record Stock(Item item, int max) {}

  private static final List<Stock> VANILLA =
      List.of(
          new Stock(Items.TORCH, 12),
          new Stock(Items.RAIL, 8),
          new Stock(Items.COAL, 6),
          new Stock(Items.REDSTONE, 5),
          new Stock(Items.IRON_NUGGET, 7),
          new Stock(Items.BREAD, 3),
          new Stock(Items.COPPER_INGOT, 3),
          new Stock(Items.IRON_INGOT, 2),
          new Stock(Items.STRING, 4),
          new Stock(Items.LADDER, 5),
          new Stock(Items.OAK_PLANKS, 8),
          new Stock(Items.STONE_PICKAXE, 1));
  private static final List<Stock> PARTS = parts();

  private static List<Stock> parts() {
    var list = new ArrayList<Stock>();
    if (MineEquipment.AVAILABLE)
      for (String id :
          List.of(
              "shaft",
              "cogwheel",
              "large_cogwheel",
              "andesite_alloy",
              "iron_sheet",
              "copper_sheet",
              "belt_connector",
              "metal_girder",
              "fluid_pipe",
              "andesite_casing",
              "electron_tube",
              "precision_mechanism")) {
        BuiltInRegistries.ITEM
            .getOptional(ResourceLocation.fromNamespaceAndPath("create", id))
            .ifPresent(
                item ->
                    list.add(
                        new Stock(
                            item,
                            switch (id) {
                              case "shaft", "cogwheel", "metal_girder", "fluid_pipe" -> 4;
                              case "precision_mechanism",
                                  "andesite_casing",
                                  "belt_connector",
                                  "electron_tube" ->
                                  1;
                              default -> 2;
                            })));
      }
    return List.copyOf(list);
  }

  static void fill(BarrelBlockEntity barrel, long seed) {
    if (barrel.getLootTable() != null || !barrel.isEmpty()) return;
    var rng = new SplittableRandom(seed);
    var stock = new ArrayList<>(PARTS.isEmpty() ? VANILLA : PARTS);
    int n = Math.min(stock.size(), rng.nextInt(3, 7));
    int slot = rng.nextInt(27);
    for (int i = 0; i < n; i++) {
      var type = stock.remove(rng.nextInt(stock.size()));
      barrel.setItem(slot, new ItemStack(type.item(), rng.nextInt(1, type.max() + 1)));
      slot = (slot + 11) % 27;
    }
  }
}
