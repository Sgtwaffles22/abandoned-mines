package testmod;

import static testmod.Probe.require;
import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler.GroupedItems;
import java.util.List;
import net.createmod.catnip.math.Pointing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;

/** Run in the server probe after data packs load, with Create installed. */
final class RecipeProbe {
  private static final List<String> ITEMS = List.of("survey_bench", "girder_drive", "elevator_barrier",
      "crawler_drive", "power_dock", "crawler_remote", "xl8", "xl8_relay", "xl8_reel", "xl8_battery", "xl8_unloader", "hazard_stripes", "xl8_track",
      "xl8_bit", "xl8_frame", "xl8_cargo", "geological_station", "mining_station", "xl8_vein", "xl8_silk", "xl8_fortune", "xl8_crusher", "xl8_teeth", "xl8_shoes", "xl8_fluid", "xl8_grease");

  private static ResourceLocation id(String path) {
    return ResourceLocation.fromNamespaceAndPath("terra_mines", path);
  }

  private static List<ItemStack> grid(ShapedRecipe recipe) {
    require(recipe.getWidth()==3 && recipe.getHeight()==3, "Expected a 3x3 recipe");
    return recipe.getIngredients().stream()
        .map(i -> i.isEmpty() ? ItemStack.EMPTY : i.getItems()[0].copy()).toList();
  }

  // Merge each row toward its leftmost crafter, then feed the rows downward.
  private static GroupedItems group(List<ItemStack> slots) {
    GroupedItems grid = new GroupedItems();
    for (int y=0;y<3;y++) {
      GroupedItems row = new GroupedItems();
      for (int x=2;x>=0;x--) {
        var cell = new GroupedItems(slots.get(3*y+x));
        row.mergeOnto(cell,Pointing.LEFT);
        row = cell;
      }
      grid.mergeOnto(row,Pointing.DOWN);
      grid = row;
    }
    grid.calcStats();
    return grid;
  }

  static void run(ServerLevel level) {
    var recipes = level.getRecipeManager();
    for (String item : ITEMS) {
      var normal = (ShapedRecipe) recipes.byKey(id(item)).orElseThrow().value();
      var mechanical = (MechanicalCraftingRecipe) recipes.byKey(id("mechanical_crafting/"+item)).orElseThrow().value();
      var input = CraftingInput.of(3,3,grid(normal));
      var match = recipes.getRecipeFor(RecipeType.CRAFTING,input,level).orElseThrow();
      require(match.id().equals(id(item)), "Conflicting crafting recipe for "+item);
      var hand = match.value().assemble(input,level.registryAccess());
      var slots = grid(mechanical);
      require(recipes.getRecipeFor(RecipeType.CRAFTING,CraftingInput.of(3,3,slots),level).isEmpty(),
          "Vanilla would intercept the mechanical recipe for "+item);
      var result = RecipeGridHandler.tryToApplyRecipe(level,group(slots));
      require(result!=null && !result.isEmpty() && BuiltInRegistries.ITEM.getKey(result.getItem()).equals(id(item))
          && result.getCount()==(item.equals("elevator_barrier")?5:1) && ItemStack.matches(result,hand),
          "Incorrect Mechanical Crafter result for "+item+": "+result);
      System.out.println("PROBE PASS crafting table and Mechanical Crafter "+item+" x"+result.getCount());
    }
  }
}
