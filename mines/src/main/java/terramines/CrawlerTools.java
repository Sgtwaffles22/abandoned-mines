package terramines;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.crusher.CrushingRecipe;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.Tags;
import static terramines.CrawlerRack.Module.*;

/** Extra cuts are derived from live ore contacts only. Never accept a target from a client. */
final class CrawlerTools {
  private final Deque<BlockPos> frontier=new ArrayDeque<>();
  private final Set<BlockPos> seen=new HashSet<>();
  private Block ore;
  private BlockPos origin;
  private Direction lateral;
  private int remaining;

  void clear() {
    frontier.clear();
    seen.clear();
    ore=null;
  }

  void start(BlockPos at,BlockState state,Direction heading) {
    clear();
    if (!state.is(Tags.Blocks.ORES) || state.hasBlockEntity()) return;
    origin=at;
    lateral=heading.getClockWise();
    ore=state.getBlock();
    remaining=12;
    seen.add(at);
    extend(at);
  }

  // Stay in the current slice. Never mine below the original hit or under the treads.
  private void extend(BlockPos at) {
    for (var d:List.of(lateral,lateral.getOpposite(),Direction.UP,Direction.DOWN)) {
      var b=at.relative(d);
      if(b.getY()>=origin.getY() && origin.distManhattan(b)<=3 && seen.add(b)) frontier.add(b);
    }
  }

  BlockPos target(ServerLevel level,ServerPlayer p,OreSurvey.Policy policy) {
    while(!frontier.isEmpty() && remaining>0) {
      var b=frontier.peek();
      if (SurveyMenu.loaded(level,b) && level.getBlockState(b).is(ore)
          && OreSurvey.safe(level,p,b,policy)
          && level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new AABB(b),
              e->e.isAlive() && !e.isSpectator()).isEmpty()) return b;
      frontier.remove();
    }
    clear();
    return null;
  }

  void taken(BlockPos at) {
    remaining--;
    frontier.remove();
    extend(at);
  }

  static ItemStack pick(ServerLevel level,CrawlerRack rack) {
    var pick=new ItemStack(Items.NETHERITE_PICKAXE);
    if (rack.has(SILK) || rack.has(FORTUNE)) {
      var enchants=level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
      pick.enchant(enchants.getHolderOrThrow(rack.has(SILK)?Enchantments.SILK_TOUCH:Enchantments.FORTUNE),
          rack.has(SILK)?1:3);
    }
    return pick;
  }

  // Process a raw drop exactly once. Leave custom stacks and unmatched materials intact.
  static List<ItemStack> crush(ServerLevel level,List<ItemStack> drops) {
    var result=new ArrayList<ItemStack>();
    for(var stack:drops) {
      if(stack.isEmpty()) continue;
      if(stack.isComponentsPatchEmpty() && (stack.is(Tags.Items.RAW_MATERIALS) || stack.is(Tags.Items.ORES))) {
        var recipe=AllRecipeTypes.CRUSHING.find((net.minecraft.world.item.crafting.RecipeInput)new SingleRecipeInput(stack.copyWithCount(1)),level);
        if(recipe.isPresent() && recipe.get().value() instanceof CrushingRecipe crusher) {
          for(int n=0;n<stack.getCount();n++) result.addAll(crusher.rollResults(level.random));
          continue;
        }
      }
      result.add(stack);
    }
    return result;
  }
}
