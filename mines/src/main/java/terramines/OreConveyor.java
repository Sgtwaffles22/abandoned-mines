package terramines;

import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Save compatibility for the retired Beta 11.1 belts, including stacks in transit. */
public final class OreConveyor extends Block implements EntityBlock {
  private static final DeferredRegister<Block> BLOCKS =
      DeferredRegister.create(Registries.BLOCK, "terra_mines");
  private static final DeferredRegister<BlockEntityType<?>> TYPES =
      DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "terra_mines");
  private static final String NAME = "ore_conveyor";
  private static final Supplier<Block> BLOCK = BLOCKS.register(NAME, OreConveyor::new);
  public static final Supplier<BlockEntityType<Tray>> TYPE =
      TYPES.register(NAME, () -> BlockEntityType.Builder.of(Tray::new, BLOCK.get()).build(null));

  static void register(IEventBus bus) {
    LegacyData.register(BLOCKS,bus);
    LegacyData.register(TYPES,bus);
    var items = DeferredRegister.<Item>create(Registries.ITEM, "terra_mines");
    items.register(NAME, () -> new BlockItem(BLOCK.get(), new Item.Properties()));
    LegacyData.register(items,bus);
    bus.addListener(
        (RegisterCapabilitiesEvent e) ->
            e.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK, TYPE.get(), (tray, face) -> tray.slot));
  }

  private OreConveyor() {
    super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion());
  }

  static BlockState state(Direction dir) {
    return BLOCK.get().defaultBlockState().setValue(BlockStateProperties.FACING, dir);
  }

  @Override
  protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
    b.add(BlockStateProperties.FACING);
  }

  @Override
  public BlockState getStateForPlacement(BlockPlaceContext c) {
    return state(c.getNearestLookingDirection());
  }

  @Override
  protected BlockState rotate(BlockState s, Rotation rotation) {
    return state(rotation.rotate(s.getValue(BlockStateProperties.FACING)));
  }

  @Override
  protected BlockState mirror(BlockState s, Mirror mirror) {
    return state(mirror.mirror(s.getValue(BlockStateProperties.FACING)));
  }

  @Override
  protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
    return s.getValue(BlockStateProperties.FACING).getAxis().isVertical()
        ? Shapes.block()
        : Block.box(0, 0, 0, 16, 9, 16);
  }

  @Override
  public BlockEntity newBlockEntity(BlockPos p, BlockState s) {
    return new Tray(p, s);
  }

  @Override
  protected void onRemove(BlockState s, Level l, BlockPos p, BlockState next, boolean moved) {
    if (!s.is(next.getBlock()) && !l.isClientSide && l.getBlockEntity(p) instanceof Tray tray) {
      var stack = tray.slot.extractItem(0, Integer.MAX_VALUE, false);
      if (!stack.isEmpty())
        Containers.dropItemStack(l, p.getX() + .5, p.getY() + .5, p.getZ() + .5, stack);
    }
    super.onRemove(s, l, p, next, moved);
  }

  @Override
  protected void tick(BlockState s, ServerLevel l, BlockPos pos, RandomSource random) {
    if (!(l.getBlockEntity(pos) instanceof Tray tray) || tray.item().isEmpty()) return;
    Direction dir = s.getValue(BlockStateProperties.FACING);
    BlockPos to = pos.relative(dir);
    if (l.hasChunkAt(to)) {
      var out = l.getCapability(Capabilities.ItemHandler.BLOCK, to, dir.getOpposite());
      if (out != null && out != tray.slot) {
        var stack = tray.item();
        var rest = ItemHandlerHelper.insertItemStacked(out, stack.copy(), false);
        if (rest.getCount() != stack.getCount()) tray.slot.setStackInSlot(0, rest);
      }
    }
    if (!tray.item().isEmpty()) l.scheduleTick(pos, this, 10);
  }

  public static final class Tray extends BlockEntity {
    public long arrived;
    private final ItemStackHandler slot =
        new ItemStackHandler(1) {
          @Override
          protected void onContentsChanged(int i) {
            setChanged();
            if (level instanceof ServerLevel l) {
              if (!item().isEmpty()) l.scheduleTick(worldPosition, getBlockState().getBlock(), 4);
              if (!getBlockState().getValue(BlockStateProperties.FACING).getAxis().isVertical()
                  && l.getBlockState(worldPosition.above()).isAir())
                l.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
            }
          }
        };

    Tray(BlockPos p, BlockState s) {
      super(TYPE.get(), p, s);
    }

    public ItemStack item() {
      return slot.getStackInSlot(0);
    }

    @Override
    public void onLoad() {
      super.onLoad();
      if (level instanceof ServerLevel l && !item().isEmpty())
        l.scheduleTick(worldPosition, getBlockState().getBlock(), 4);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
      super.saveAdditional(tag, regs);
      tag.put("Tray", slot.serializeNBT(regs));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
      super.loadAdditional(tag, regs);
      if (tag.contains("Tray")) slot.deserializeNBT(regs, tag.getCompound("Tray"));
      if (level != null) arrived = level.getGameTime();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider regs) {
      return saveCustomOnly(regs);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
      return ClientboundBlockEntityDataPacket.create(this);
    }
  }
}
