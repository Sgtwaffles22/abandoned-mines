package terramines;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A drive grips the vertical girder beside it. The generated cars use four. */
public final class GirderDrive extends Block {
  private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "terra_mines");
  private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "terra_mines");
  public static final Supplier<GirderDrive> BLOCK = BLOCKS.register("girder_drive", GirderDrive::new);
  private static final net.minecraft.world.level.block.state.properties.DirectionProperty FACE =
      BlockStateProperties.HORIZONTAL_FACING;

  static void register(IEventBus bus) {
    ITEMS.register("girder_drive", () -> new BlockItem(BLOCK.get(), new Item.Properties()));
    bus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) -> {
      if (MineEquipment.AVAILABLE) event.enqueueWork(() -> GirderElevator.register());
    });
    LegacyData.register(BLOCKS,bus);
    LegacyData.register(ITEMS,bus);
  }

  private GirderDrive() {
    super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion());
  }

  @Override
  protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
    b.add(FACE);
  }

  @Override
  protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
      Player player, BlockHitResult hit) {
    if (!MineEquipment.AVAILABLE || !player.mayBuild() || player.isSpectator()
        || !level.mayInteract(player, pos)) return InteractionResult.PASS;
    if (player instanceof net.minecraft.server.level.ServerPlayer server)
      GirderMotion.use(server, pos);
    return InteractionResult.sidedSuccess(level.isClientSide);
  }

  private static boolean horizontal(BlockState state, String key) {
    return state.getBlock().getStateDefinition().getProperty(key) instanceof net.minecraft.world.level.block.state.properties.BooleanProperty p && state.getValue(p);
  }

  private static final class Guide {
    static final BlockState GIRDER = MineEquipment.part("metal_girder");
  }

  public static boolean guide(BlockState state) {
    return Guide.GIRDER != null && state.is(Guide.GIRDER.getBlock())
        && (!horizontal(state, "x") && !horizontal(state, "z")
            || horizontal(state, "top") && horizontal(state, "bottom"));
  }

  @Override
  public BlockState getStateForPlacement(BlockPlaceContext ctx) {
    for (Direction d : ctx.getNearestLookingDirections())
      if (d.getAxis().isHorizontal() && guide(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d))))
        return defaultBlockState().setValue(FACE, d);
    return null;
  }

  @Override
  public BlockState rotate(BlockState state, Rotation rotation) {
    return state.setValue(FACE, rotation.rotate(state.getValue(FACE)));
  }

  public static boolean joint(BlockState state) {
    return Guide.GIRDER != null && state.is(Guide.GIRDER.getBlock())
        && (horizontal(state, "x") || horizontal(state, "z"));
  }

  public record Part(BlockPos offset, BlockState state) {}

  private static final class Cars {
    static final List<Part> PASSENGER = design(false, 1);
    static final List<Part> WIDE = openCar(false, false);
    static final List<Part> WIDE_FREIGHT = openCar(true, false);
    static final List<Part> OLD_WIDE = openCar(false, true);
    static final List<Part> OLD_WIDE_FREIGHT = openCar(true, true);
    static final List<Part> FREIGHT = design(true, 1);

    // Open starter car. No geometry here is required by the drive.
    private static List<Part> openCar(boolean freight, boolean legacy) {
      var parts = new ArrayList<Part>();
      var rim = MineEquipment.part("industrial_iron_block");
      var wood = MineEquipment.part("andesite_casing");
      var post = MineEquipment.part("metal_girder", "top", "true", "bottom", "true");
      for (int x = -2; x <= 2; x++)
        for (int z = -2; z <= 2; z++) {
          boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
          var panel = Math.abs(x) == 2 || Math.abs(z) == 2 ? rim : wood;
          var deck = x == 0 && z == 2 ? MineEquipment.part("redstone_contact", "facing", "south") : panel;
          var roof = corner ? BLOCK.get().defaultBlockState()
              .setValue(FACE, x < 0 ? Direction.WEST : Direction.EAST) : panel;
          parts.add(new Part(new BlockPos(x, -1, z), deck));
          parts.add(new Part(new BlockPos(x, 3, z), roof));
          if (corner) for (int h = 0; h < 3; h++) {
            if (legacy && freight && x == -2 && z == 2 && h == 1) continue; // flush cargo port
            parts.add(new Part(new BlockPos(x, h, z), post));
          }
        }
      parts.add(new Part(new BlockPos(0, 0, -1), MineEquipment.part("contraption_controls", "facing", "south")));
      if (!legacy) parts.add(new Part(new BlockPos(0, 2, 0),
          Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true)));
      if (freight) {
        for (int x = -1; x <= 1; x++)
          parts.add(new Part(new BlockPos(x, 0, -2), MineEquipment.part("item_vault", "axis", "x")));
        if (legacy) parts.add(new Part(new BlockPos(-2, 1, 2), MineEquipment.part("portable_storage_interface", "facing", "south")));
      }
      return List.copyOf(parts);
    }

    private static List<Part> design(boolean freight, int r) {
      var result = new ArrayList<Part>();
      var frame = MineEquipment.part("railway_casing");
      var metal = MineEquipment.part("industrial_iron_block");
      var lamp = MineEquipment.part("rose_quartz_lamp", "powering", "true");
      int roof = freight ? 4 : 3;
      for (int x = -r; x <= r; x++)
        for (int z = -r; z <= r; z++) {
          boolean edge = Math.abs(x) == r;
          boolean corner = edge && Math.abs(z) == r;
          boolean drive = r == 1 ? edge && z == 0 : corner;
          result.add(new Part(new BlockPos(x, freight ? 0 : -1, z), x == 0 ? metal : frame));
          var top = drive ? BLOCK.get().defaultBlockState().setValue(FACE, x < 0 ? Direction.WEST : Direction.EAST)
              : x == 0 && z == 0 ? lamp : frame;
          result.add(new Part(new BlockPos(x, roof, z), top));
          if (freight) {
            if (z == 0 && Math.abs(x) <= 1)
              result.add(new Part(new BlockPos(x, 1, z), MineEquipment.part("item_vault", "axis", "x")));
            if (corner)
              for (int t = 1; t <= 3; t++)
                result.add(new Part(new BlockPos(x, t, z), MineEquipment.part("metal_girder")));
          } else if (edge || z == -r) {
            var inward = !edge ? Direction.SOUTH : x < 0 ? Direction.EAST : Direction.WEST;
            for (int t = 0; t <= 2; t++) {
              var panel = MineEquipment.part(t == 0 ? "train_trapdoor" : "framed_glass_trapdoor",
                  "open", "true", "facing", inward.getName());
              result.add(new Part(new BlockPos(x, t, z), panel));
            }
          }
        }
      return List.copyOf(result);
    }
  }

  static List<Part> starter(boolean freight) {
    return starter(freight, false);
  }

  static List<Part> starter(boolean freight, boolean legacy) {
    if (legacy) return freight ? Cars.OLD_WIDE_FREIGHT : Cars.OLD_WIDE;
    return freight ? Cars.WIDE_FREIGHT : Cars.WIDE;
  }

  public static List<Part> car(boolean freight) {
    return freight ? Cars.FREIGHT : Cars.PASSENGER;
  }

  public static boolean supported(BlockGetter level, BlockPos center, Rotation turn, int y) {
    return supported(level, center, turn, y, 2);
  }

  static boolean supported(BlockGetter level, BlockPos center, Rotation turn, int y, int r) {
    var pos = center.atY(y);
    for (int x : new int[]{-r, r})
      for (int z : r == 1 ? new int[]{0} : new int[]{-r, r})
        if (!guide(level.getBlockState(pos.offset(new BlockPos(x + Integer.signum(x), 0, z).rotate(turn)))))
          return false;
    return true;
  }

  public static BlockPos missing(Level level, BlockPos origin, Rotation turn, boolean freight) {
    return missing(level, origin, turn, freight, 2);
  }

  static BlockPos missing(Level level, BlockPos origin, Rotation turn, boolean freight, int r) {
    for (int x : new int[]{-r, r})
      for (int z : r == 1 ? new int[]{0} : new int[]{-r, r}) {
        Direction side = turn.rotate(x < 0 ? Direction.WEST : Direction.EAST);
        BlockPos drive = origin.offset(new BlockPos(x, freight ? 4 : 3, z).rotate(turn));
        BlockState state = level.getBlockState(drive);
        if (!state.is(BLOCK.get()) || state.getValue(FACE) != side) return drive;
      }
    for (int x = -r; x <= r; x++) {
      if (freight) {
        if (Math.abs(x) > 1) continue;
        var port = origin.offset(new BlockPos(x, 1, 0).rotate(turn));
        if (!level.getBlockState(port).is(MineEquipment.part("item_vault").getBlock())) return port;
      } else for (int z = -r; z <= r; z++) {
        var foot = origin.offset(x, -1, z);
        if (!level.getBlockState(foot).isFaceSturdy(level, foot, Direction.UP)) return foot;
      }
    }
    return null;
  }

  // Recovery only for an old Beta 11.3 car saved in transit.
  static boolean empty(Level level, BlockPos origin, Rotation turn, boolean freight) {
    for (Part part : car(freight))
      if (!level.getBlockState(origin.offset(part.offset.rotate(turn))).isAir()) return false;
    return true;
  }

  static void blocks(Level level, BlockPos origin, Rotation turn, boolean freight, boolean place) {
    for (Part part : car(freight)) {
      var pos = origin.offset(part.offset.rotate(turn));
      level.setBlock(pos, place ? part.state.rotate(turn) : Blocks.AIR.defaultBlockState(),
          Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
    }
  }
}
