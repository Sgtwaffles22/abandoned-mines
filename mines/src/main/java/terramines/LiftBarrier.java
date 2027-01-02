package terramines;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.EXTENDED;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import net.minecraft.world.level.block.state.properties.AttachFace;

import com.simibubi.create.content.contraptions.elevator.ElevatorContactBlock;
import com.simibubi.create.content.redstone.contact.RedstoneContactBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A flush cassette facing the shaft. Only the center strip projects above the landing. */
public final class LiftBarrier extends Block {
  private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "terra_mines");
  public static final Supplier<LiftBarrier> BASE = BLOCKS.register("elevator_barrier", LiftBarrier::new);
  public static final Supplier<Block> STRIPES = BLOCKS.register("hazard_stripes",
      () -> new Block(Properties.ofFullCopy(Blocks.IRON_BLOCK)));
  public static final Supplier<Block> PANEL = BLOCKS.register("barrier_panel", Panel::new);
  public static final IntegerProperty HEIGHT = IntegerProperty.create("height", 1, 4);
  private static final int REACH = 2;

  static void register(IEventBus bus) {
    var items = DeferredRegister.<Item>create(Registries.ITEM, "terra_mines");
    items.register("hazard_stripes", () -> new BlockItem(STRIPES.get(),new Item.Properties()));
    items.register("elevator_barrier", () -> new BlockItem(BASE.get(), new Item.Properties()));
    LegacyData.register(BLOCKS,bus);
    LegacyData.register(items,bus);
    NeoForge.EVENT_BUS.addListener(LiftBarrier::contactChanged);
    NeoForge.EVENT_BUS.addListener(LiftBarrier::chunkLoaded);
  }

  private LiftBarrier() {
    super(Properties.ofFullCopy(Blocks.IRON_BLOCK).pushReaction(PushReaction.BLOCK).noOcclusion());
    registerDefaultState(defaultBlockState().setValue(ATTACH_FACE, AttachFace.FLOOR)
        .setValue(EXTENDED, false));
  }

  @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
    b.add(HORIZONTAL_FACING, ATTACH_FACE, EXTENDED);
  }

  @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
    return placement(ctx.getClickedFace(), ctx.getHorizontalDirection());
  }

  public BlockState placement(Direction clickedFace, Direction looking) {
    var mounting = switch (clickedFace) {
      case UP -> AttachFace.FLOOR;
      case DOWN -> AttachFace.CEILING;
      default -> AttachFace.WALL;
    };
    return defaultBlockState().setValue(ATTACH_FACE, mounting)
        .setValue(HORIZONTAL_FACING, mounting == AttachFace.WALL ? clickedFace : looking);
  }

  private static Direction extension(BlockState state) {
    return switch (state.getValue(ATTACH_FACE)) {
      case FLOOR -> Direction.UP;
      case CEILING -> Direction.DOWN;
      case WALL -> state.getValue(HORIZONTAL_FACING);
    };
  }

  private static boolean aligned(BlockState a, BlockState b) {
    return a.getValue(ATTACH_FACE) == b.getValue(ATTACH_FACE)
        && a.getValue(HORIZONTAL_FACING) == b.getValue(HORIZONTAL_FACING);
  }

  // Local coordinates of the three passenger doorways, relative to the car.
  // The fixed contact is three blocks out from the car and faces inward.
  record Entrance(int x, int z, Direction facing) {}
  static final List<Entrance> ENTRANCES = entrances();

  private static List<Entrance> entrances() {
    var rows = new ArrayList<Entrance>();
    for (int x=-2; x<=2; x++) rows.add(new Entrance(x,5,Direction.SOUTH));
    for (int z=-4; z<=1; z++) {
      rows.add(new Entrance(-5,z,Direction.EAST));
      rows.add(new Entrance(5,z,Direction.WEST));
    }
    return List.copyOf(rows);
  }

  // A matching ceiling row can share the floor's contact across the doorway.
  private static final int MAX_SPAN = 6;

  private static BlockPos linkedContact(Level level, BlockPos pos, BlockState state) {
    if (state.getValue(ATTACH_FACE) == AttachFace.WALL) return null;
    var front = state.getValue(HORIZONTAL_FACING);
    var direct = contact(level, pos, state);
    if (direct != null || state.getValue(ATTACH_FACE) != AttachFace.CEILING) return direct;
    for (int dy = 2; dy <= MAX_SPAN; dy++) {
      var p = pos.below(dy);
      var floor = level.getBlockState(p);
      if (floor.is(BASE.get()) && floor.getValue(ATTACH_FACE) == AttachFace.FLOOR
          && floor.getValue(HORIZONTAL_FACING) == front) return contact(level, p, floor);
    }
    return null;
  }

  @Override public BlockState rotate(BlockState state, Rotation rot) {
    return state.setValue(HORIZONTAL_FACING, rot.rotate(state.getValue(HORIZONTAL_FACING)));
  }

  @Override public BlockState mirror(BlockState state, Mirror mirror) {
    return rotate(state, mirror.getRotation(state.getValue(HORIZONTAL_FACING)));
  }

  // Follow only contiguous cassettes at this landing. Never sample the call button
  // or incoming redstone power as evidence that a car is present.
  private static BlockPos contact(Level level, BlockPos pos, BlockState state) {
    var direct = adjacentRow(level, pos, state);
    if (direct != null || state.getValue(ATTACH_FACE) != AttachFace.FLOOR) return direct;
    // Match the exact offset and axis of a doorway, never a nearest contact
    // search. The stripe can face either way. Ambiguous landings stay shut.
    var axis = state.getValue(HORIZONTAL_FACING).getAxis();
    BlockPos match = null;
    for (var forward : Direction.Plane.HORIZONTAL) {
      var right = forward.getClockWise();
      for (var slot : ENTRANCES) {
        var normal = slot.z == 5 ? forward : right;
        if (axis != normal.getAxis()) continue;
        var at = pos.relative(forward, slot.z - 3).relative(right, -slot.x);
        if (!level.hasChunkAt(at)) continue;
        var candidate = level.getBlockState(at);
        if (candidate.getBlock() instanceof ElevatorContactBlock
            && candidate.getValue(ElevatorContactBlock.FACING) == forward) {
          if (match != null) return null;
          match = at;
        }
      }
    }
    return match;
  }

  private static BlockPos adjacentRow(Level level, BlockPos pos, BlockState state) {
    var front = state.getValue(HORIZONTAL_FACING);
    for (Direction side : new Direction[]{front.getClockWise(), front.getCounterClockWise()}) {
      for (int i = 0; i <= REACH; i++) {
        var next = pos.relative(side, i);
        if (!level.hasChunkAt(next)) break;
        var base = level.getBlockState(next);
        if (!base.is(BASE.get()) || !aligned(base, state)) break;
        var at = next.relative(front);
        if (!level.hasChunkAt(at)) continue;
        var wall = level.getBlockState(at);
        if (wall.getBlock() instanceof ElevatorContactBlock && wall.getValue(ElevatorContactBlock.FACING) == front)
          return at;
      }
    }
    return null;
  }

  private static boolean docked(Level level, BlockPos contact) {
    if (contact == null) return false;
    if (level.getBlockState(contact).getValue(ElevatorContactBlock.POWERING)) return true;
    // Before assembly and during maintenance the car's contact is a real block.
    var deck = contact.relative(level.getBlockState(contact).getValue(ElevatorContactBlock.FACING));
    if (!level.hasChunkAt(deck)) return false;
    var other = level.getBlockState(deck);
    return other.getBlock() instanceof RedstoneContactBlock
        && other.getValue(RedstoneContactBlock.FACING) == level.getBlockState(contact).getValue(ElevatorContactBlock.FACING).getOpposite();
  }

  // Create notifies immediate neighbours only. Wake the offset doors on the
  // same event, including any matching ceiling cassettes. No idle polling.
  private static void contactChanged(BlockEvent.NeighborNotifyEvent event) {
    if (event.getState().getBlock() instanceof ElevatorContactBlock
        && event.getLevel() instanceof ServerLevel level)
      wakeLanding(level,event.getPos(),event.getState());
  }

  private static void wakeLanding(ServerLevel level, BlockPos contact, BlockState state) {
    var front = state.getValue(ElevatorContactBlock.FACING);
    if (!front.getAxis().isHorizontal()) return;
    var right = front.getClockWise();
    for (var slot : ENTRANCES) {
      var at = contact.relative(front,3-slot.z).relative(right,slot.x);
      if (level.hasChunkAt(at) && level.getBlockState(at).is(BASE.get())) wake(level,at,true);
    }
  }

  // Old builds saved outlying panels in the raised position. Re-evaluate
  // them once on load, even if the car remains parked throughout the upgrade.
  private static void chunkLoaded(ChunkEvent.Load event) {
    if (!(event.getLevel() instanceof ServerLevel level)
        || !(event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)) return;
    var sections = chunk.getSections();
    for (int i=0; i<sections.length; i++) {
      var section = sections[i];
      if (section.hasOnlyAir() || !section.maybeHas(s -> s.is(BASE.get())
          || s.getBlock() instanceof ElevatorContactBlock)) continue;
      int y0 = chunk.getSectionYFromSectionIndex(i)*16;
      var cp = chunk.getPos();
      // Chunk loads can run before the chunk is available for scheduled ticks.
      var server = level.getServer();
      server.tell(new net.minecraft.server.TickTask(server.getTickCount(), () -> {
        if (level.getChunkSource().getChunkNow(cp.x,cp.z) != chunk) return;
        for (int y=0;y<16;y++) for (int x=0;x<16;x++) for (int z=0;z<16;z++) {
          var state = section.getBlockState(x,y,z);
          if (state.is(BASE.get())) level.scheduleTick(cp.getBlockAt(x,y0+y,z),BASE.get(),1);
          else if (state.getBlock() instanceof ElevatorContactBlock)
            wakeLanding(level,cp.getBlockAt(x,y0+y,z),state);
        }
      }));
    }
  }

  private static void wake(Level level, BlockPos at, boolean includeCeiling) {
    if (level.getBlockState(at).is(BASE.get())) level.scheduleTick(at, BASE.get(), 1);
    if (includeCeiling)
      for (int dy = 2; dy <= MAX_SPAN; dy++) {
        var high = at.above(dy);
        var ceiling = level.getBlockState(high);
        if (ceiling.is(BASE.get()) && ceiling.getValue(ATTACH_FACE) == AttachFace.CEILING)
          level.scheduleTick(high, BASE.get(), 1);
      }
  }

  // Create notifies the center cassette on contact changes. Wake the whole row,
  // then let scheduled ticks stop entirely at either end of the stroke.
  private void refresh(Level level, BlockPos pos, BlockState state) {
    if (level.isClientSide) return;
    var side = state.getValue(HORIZONTAL_FACING).getClockWise();
    for (int i = -REACH; i <= REACH; i++) {
      var at = pos.relative(side, i);
      if (!level.hasChunkAt(at)) continue;
      wake(level,at,state.getValue(ATTACH_FACE) == AttachFace.FLOOR);
    }
  }

  @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
    refresh(level, pos, state);
  }

  @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
      BlockPos from, boolean moving) {
    refresh(level, pos, state);
  }

  @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
    if (!level.isClientSide && (!next.is(this) || !aligned(state, next))) {
      var out = pos.relative(extension(state));
      var panel = level.getBlockState(out);
      if (panel.is(PANEL.get()) && aligned(state, panel)) level.removeBlock(out, false);
      refresh(level, pos, state);
    }
    super.onRemove(state, level, pos, next, moved);
  }

  @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
    var front = state.getValue(HORIZONTAL_FACING);
    var out = pos.relative(extension(state));
    if (!level.hasChunkAt(out) || level.isOutsideBuildHeight(out)) return;
    var panel = level.getBlockState(out);
    boolean mine = panel.is(PANEL.get()) && aligned(state, panel);
    int height = mine ? panel.getValue(HEIGHT) : 0;
    var at = linkedContact(level, pos, state);
    boolean retract = at == null ? level.hasNeighborSignal(pos) : docked(level, at);
    int goal = retract ? 0 : 4;
    int next = height;
    if (height != goal && (mine || panel.isAir())) {
      next += Integer.signum(goal - height);
      var replacement = next == 0 ? Blocks.AIR.defaultBlockState() : PANEL.get().defaultBlockState()
          .setValue(HORIZONTAL_FACING, front).setValue(ATTACH_FACE, state.getValue(ATTACH_FACE))
          .setValue(HEIGHT, next);
      if (!level.setBlock(out, replacement, UPDATE_CLIENTS)) return;
      if (next != goal) level.scheduleTick(pos, this, 1);
    }
    if (state.getValue(EXTENDED) != (next > 0))
      level.setBlock(pos, state.setValue(EXTENDED, next > 0), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
  }

  private static final class Panel extends Block {
    Panel() {
      super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion().noLootTable()
          .pushReaction(PushReaction.BLOCK));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
      b.add(HORIZONTAL_FACING, ATTACH_FACE, HEIGHT);
    }

    @Override public BlockState rotate(BlockState state, Rotation rot) {
      return state.setValue(HORIZONTAL_FACING, rot.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    @Override protected BlockState updateShape(BlockState state, Direction side, BlockState other,
        LevelAccessor level, BlockPos pos, BlockPos neighbor) {
      if (side == extension(state).getOpposite() && (!other.is(BASE.get()) || !aligned(state, other)))
        return Blocks.AIR.defaultBlockState();
      return state;
    }

    private static VoxelShape strip(BlockState state, int height) {
      var face = extension(state);
      boolean alongX = state.getValue(HORIZONTAL_FACING).getAxis() == Direction.Axis.Z;
      return switch (face) {
        case UP -> alongX ? box(0, 0, 7, 16, height, 9) : box(7, 0, 0, 9, height, 16);
        case DOWN -> alongX ? box(0, 16-height, 7, 16, 16, 9) : box(7, 16-height, 0, 9, 16, 16);
        case EAST -> box(0, 0, 7, height, 16, 9);
        case WEST -> box(16-height, 0, 7, 16, 16, 9);
        case SOUTH -> box(7, 0, 0, 9, 16, height);
        case NORTH -> box(7, 0, 16-height, 9, 16, 16);
      };
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
      return strip(state, state.getValue(HEIGHT) * 4);
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
      // Only the floor plate needs fence-height collision to prevent jumping.
      return strip(state, extension(state) == Direction.UP ? 24 : state.getValue(HEIGHT) * 4);
    }

    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
      return new ItemStack(BASE.get());
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
        Player player, BlockHitResult hit) {
      if (player.isSpectator() || !level.mayInteract(player, pos)) return InteractionResult.PASS;
      var base = pos.relative(extension(state).getOpposite());
      var at = linkedContact(level, base, state);
      if (at == null) return InteractionResult.PASS;
      // The generated floor button is behind the raised panel. Operate that
      // same button so Create still handles requests, sounds and cooldowns.
      var facing = level.getBlockState(at).getValue(ElevatorContactBlock.FACING);
      var button = at.above().relative(facing.getClockWise());
      if (!level.hasChunkAt(button) || !level.mayInteract(player, button)) return InteractionResult.PASS;
      var target = level.getBlockState(button);
      if (!target.is(Blocks.STONE_BUTTON)) return InteractionResult.PASS;
      return target.useWithoutItem(level, player, new BlockHitResult(button.getCenter(), Direction.UP, button, false));
    }
  }
}
