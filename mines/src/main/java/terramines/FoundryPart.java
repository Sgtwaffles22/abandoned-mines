package terramines;

import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Retired IDs and collision bounds for Beta 11 saves. Never placed by the new generator. */
public enum FoundryPart {
  HOIST_COLUMN(2, 0, 2, 14, 16, 14),
  COLUMN_SHOE(1, 0, 1, 15, 16, 15),
  HOIST_BRACE(0, 0, 6, 16, 16, 10),
  CROSS_PLATE(0, 0, 5, 16, 16, 11),
  WINDING_CABLE(5, 0, 5, 11, 16, 11),
  GUIDE_RAIL(4, 0, 3, 12, 16, 13),
  SERVICE_DECK(0, 11, 0, 16, 16, 16),
  BRASS_RAILING(0, 0, 12, 16, 16, 16),
  CAGE_GRILLE(0, 0, 12, 16, 16, 16),
  CAGE_BEAM(0, 0, 0, 16, 16, 16),
  BIN_WALL(0, 0, 0, 16, 16, 14),
  BIN_CORNER(0, 0, 0, 14, 16, 14),
  BIN_RIM(0, 0, 0, 16, 12, 15),
  BIN_CAP(0, 0, 0, 15, 12, 15),
  BIN_SLOPE(0, 0, 0, 16, 16, 14),
  BIN_HIP(0, 0, 0, 14, 16, 14),
  BIN_HANGER(0, 0, 0, 16, 16, 16),
  BIN_GATE(0, 0, 0, 16, 16, 15),
  DISCHARGE_SPOUT(1, 0, 1, 15, 16, 15),
  ORE_LOAD(0, 0, 0, 16, 13, 16),
  BOILER_SKIRT(0, 0, 0, 16, 16, 12),
  BOILER_SIDE(0, 0, 0, 16, 16, 16),
  BOILER_SHOULDER(0, 0, 0, 16, 13, 12),
  BOILER_CROWN(0, 0, 0, 16, 15, 16),
  HEADLAMP(0, 0, 0, 16, 16, 16),
  STACK(2, 0, 2, 14, 16, 14),
  STEAM_DOME(1, 0, 1, 15, 11, 15),
  CAB_PANEL(0, 0, 9, 16, 16, 16),
  CAB_WINDOW(0, 0, 10, 16, 16, 16),
  CAB_ROOF(0, 0, 0, 16, 6, 16),
  PILOT(0, 0, 0, 16, 16, 16),
  ORE_BOARD(0, 0, 10, 16, 16, 16),
  UNDERFRAME(0, 6, 0, 16, 16, 16);

  private Supplier<Block> block;
  private final VoxelShape[] shapes = new VoxelShape[4];

  FoundryPart(int x, int y, int z, int xx, int yy, int zz) {
    for (int i = 0; i < 4; i++) {
      VoxelShape shape = Block.box(x, y, z, xx, yy, zz);
      if (name().equals("BIN_SLOPE") || name().equals("BIN_HIP")) {
        shape = Shapes.empty();
        for (int step = 0; step < 4; step++) {
          int width = 2 + 4 * step;
          boolean hip = name().equals("BIN_HIP");
          int a = hip || (i & 1) == 1 ? width : 16;
          int b = hip || (i & 1) == 0 ? width : 16;
          int x0 = i == 1 || i == 2 ? 16 - a : 0;
          int z0 = i >= 2 ? 16 - b : 0;
          shape = Shapes.or(shape, Block.box(x0, step * 4, z0, x0 + a, step * 4 + 4, z0 + b));
        }
      }
      shapes[i] = shape;
      int nx = 16 - zz, nxx = 16 - z;
      z = x;
      zz = xx;
      x = nx;
      xx = nxx;
    }
  }

  public BlockState state(Direction face) {
    return block.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, face);
  }

  static void register(IEventBus bus) {
    var blocks = DeferredRegister.<Block>create(Registries.BLOCK, "terra_mines");
    var items = DeferredRegister.<Item>create(Registries.ITEM, "terra_mines");
    for (var part : values()) {
      String key = part.name().toLowerCase(Locale.ROOT);
      part.block = blocks.register(key, () -> new Piece(part));
      items.register(key, () -> new BlockItem(part.block.get(), new Item.Properties()));
    }
    LegacyData.register(blocks,bus);
    LegacyData.register(items,bus);
  }

  private static final class Piece extends Block {
    private final FoundryPart part;

    Piece(FoundryPart part) {
      super(
          Properties.ofFullCopy(Blocks.IRON_BLOCK)
              .strength(3.5f, 6)
              .noOcclusion()
              .lightLevel(
                  s -> part == HEADLAMP ? 15 : part == BIN_RIM || part == CAGE_BEAM ? 6 : 0));
      this.part = part;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
      b.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
      return part.state(ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
      return state.setValue(
          BlockStateProperties.HORIZONTAL_FACING,
          rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
      var d = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
      var next = mirror.mirror(d);
      if (mirror != Mirror.NONE && (part == BIN_CORNER || part == BIN_CAP || part == BIN_HIP))
        next = next.getClockWise();
      return part.state(next);
    }

    @Override
    protected VoxelShape getShape(
        BlockState s, BlockGetter level, BlockPos pos, CollisionContext context) {
      return part.shapes[s.getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue()];
    }
  }
}
