package descentmines;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SurveyBench extends Block {
  private static final DeferredRegister<Block> BLOCKS =
      DeferredRegister.create(Registries.BLOCK, "descent_mines");
  private static final DeferredRegister<Item> ITEMS =
      DeferredRegister.create(Registries.ITEM, "descent_mines");
  public static final Supplier<SurveyBench> BLOCK =
      BLOCKS.register("survey_bench", SurveyBench::new);

  public static final Supplier<OreStation> STATION = BLOCKS.register("ore_station",
      () -> new OreStation(Properties.ofFullCopy(Blocks.IRON_BLOCK)));

  static void register(IEventBus bus) {
    ITEMS.register("survey_bench", () -> new BlockItem(BLOCK.get(), new Item.Properties()));
    ITEMS.register("ore_station", () -> new BlockItem(STATION.get(), new Item.Properties()));
    BLOCKS.register(bus);
    ITEMS.register(bus);
    SurveyMenu.register(bus);
  }

  private SurveyBench() {
    super(Properties.ofFullCopy(Blocks.CARTOGRAPHY_TABLE).noOcclusion());
  }

  @Override
  protected InteractionResult useWithoutItem(
      BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
    if (player instanceof ServerPlayer p && SurveyMenu.valid(p, pos)) SurveyMenu.open(p, pos);
    return InteractionResult.sidedSuccess(level.isClientSide);
  }
}
