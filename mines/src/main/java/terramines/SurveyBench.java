package terramines;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public class SurveyBench extends Block {
  private static final DeferredRegister<Block> BLOCKS =
      DeferredRegister.create(Registries.BLOCK, "terra_mines");
  private static final DeferredRegister<Item> ITEMS =
      DeferredRegister.create(Registries.ITEM, "terra_mines");
  public static final Supplier<SurveyBench> BLOCK =
      BLOCKS.register("survey_bench", SurveyBench::new);

  public static final Supplier<OreStation> STATION = BLOCKS.register("ore_station",
      () -> new OreStation(Properties.ofFullCopy(Blocks.IRON_BLOCK)));

  static void register(IEventBus bus) {
    ITEMS.register("survey_bench", () -> new BlockItem(BLOCK.get(), new Item.Properties()));
    ITEMS.register("ore_station", () -> new BlockItem(STATION.get(), new Item.Properties()));
    LegacyData.register(BLOCKS,bus);
    LegacyData.register(ITEMS,bus);
    SurveyMenu.register(bus);
    RestorationBench.register(bus);
    NeoForge.EVENT_BUS.addListener(SurveyBench::protectBench);
  }

  protected SurveyBench() {
    super(Properties.ofFullCopy(Blocks.CARTOGRAPHY_TABLE)
        .strength(-1.0F, 3600000.0F)
        .pushReaction(PushReaction.BLOCK)
        .noLootTable()
        .noOcclusion());
  }

  private static void protectBench(BlockEvent.BreakEvent event) {
    if (event.getState().getBlock() instanceof SurveyBench) event.setCanceled(true);
  }

  // Creative bypasses hardness and predicts block removal before the server responds.
  @Override
  public boolean onDestroyedByPlayer(
      BlockState state, Level level, BlockPos pos, Player player, boolean harvest, FluidState fluid) {
    return false;
  }

  @Override
  public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
    return false;
  }

  @Override
  public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
    // Keep the bench even if a mod explicitly includes it in the blast.
  }

  @Override
  protected InteractionResult useWithoutItem(
      BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
    if (player instanceof ServerPlayer p && SurveyMenu.valid(p, pos)) {
      if (p.isShiftKeyDown() && p.getMainHandItem().isEmpty() && MineEquipment.AVAILABLE
          && RestorationBench.reopen(p,pos)) return InteractionResult.CONSUME;
      SurveyMenu.open(p,pos);
    }
    return InteractionResult.sidedSuccess(level.isClientSide);
  }
}
