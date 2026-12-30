package descentmines;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

/** A chest is the buffer. Only a click or a rising redstone edge searches for wagons. */
public final class OreStation extends HorizontalDirectionalBlock {
  public static final BooleanProperty UNLOAD = BooleanProperty.create("unload");
  private static final BooleanProperty POWERED = BlockStateProperties.POWERED;
  public static final com.mojang.serialization.MapCodec<OreStation> CODEC =
      simpleCodec(OreStation::new);

  public OreStation(Properties properties) {
    super(properties);
    registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
        .setValue(UNLOAD, false).setValue(POWERED, false));
  }

  @Override
  protected com.mojang.serialization.MapCodec<OreStation> codec() {
    return CODEC;
  }

  @Override
  protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
    builder.add(FACING, UNLOAD, POWERED);
  }

  @Override
  public BlockState getStateForPlacement(BlockPlaceContext context) {
    return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
  }

  @Override
  protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
      Player player, BlockHitResult hit) {
    if (level instanceof ServerLevel server && !player.isSpectator() && player.mayBuild()
        && level.mayInteract(player, pos) && level.mayInteract(player, pos.above())) {
      if (player.isShiftKeyDown()) {
        state = state.cycle(UNLOAD);
        level.setBlockAndUpdate(pos, state);
        player.displayClientMessage(Component.translatable(state.getValue(UNLOAD)
            ? "freight.descent_mines.unload" : "freight.descent_mines.load"), true);
      } else {
        player.displayClientMessage(operate(server, pos, state), true);
      }
    }
    return InteractionResult.sidedSuccess(level.isClientSide);
  }

  @Override
  protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
      BlockPos source, boolean moving) {
    if (!(level instanceof ServerLevel server)) return;
    boolean power = level.hasNeighborSignal(pos);
    if (power == state.getValue(POWERED)) return;
    level.setBlock(pos, state.setValue(POWERED, power), 2);
    if (power) operate(server, pos, state);
  }

  private static Component operate(ServerLevel level, BlockPos pos, BlockState state) {
    if (!MineTrack.get().narrow()) return Component.translatable("freight.descent_mines.missing");
    var above = pos.above();
    var chest = level.getBlockState(above);
    var buffer = chest.is(Blocks.CHEST)
        ? ChestBlock.getContainer((ChestBlock) Blocks.CHEST, chest, level, above, false) : null;
    if (buffer == null) return Component.translatable("freight.descent_mines.chest");
    var track = pos.relative(state.getValue(FACING), 3);
    var rail = MineTrack.get();
    if (!level.hasChunkAt(track) || level.getBlockState(track) !=
        (state.getValue(FACING).getAxis() == Direction.Axis.Z ? rail.east() : rail.south()))
      return Component.translatable("freight.descent_mines.rail");
    boolean unload = state.getValue(UNLOAD);
    int count = WagonTransfer.run(level, track, state.getValue(FACING), buffer, unload);
    if (count < 0) return Component.translatable("freight.descent_mines.park");
    if (count == 0) return Component.translatable("freight.descent_mines.empty");
    level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, .65f, unload ? .8f : 1.2f);
    return Component.translatable(unload ? "freight.descent_mines.unloaded"
        : "freight.descent_mines.loaded", count);
  }
}
