package descentmines;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A read-only survey. The client can only confirm a numbered offer from this menu. */
public final class SurveyMenu extends AbstractContainerMenu {
  private static final DeferredRegister<MenuType<?>> TYPES =
      DeferredRegister.create(Registries.MENU, "descent_mines");
  public static final Supplier<MenuType<SurveyMenu>> TYPE =
      TYPES.register(
          "survey",
          () ->
              IMenuTypeExtension.create(
                  (id, inv, buf) -> new SurveyMenu(id, buf.readBlockPos(), buf)));

  static void register(IEventBus bus) {
    TYPES.register(bus);
  }

  public static final int R = 88, SIZE = R * 2 + 1, OPTIONS = 10;
  public static final byte UNKNOWN = 0,
      ROCK = 1,
      OPEN = 2,
      WATER = 3,
      LAVA = 4,
      BUILT = 5,
      TRACK = 6;
  public final BlockPos bench;
  public final byte[] map;
  public final List<Tip> tips;
  public final Map<Integer, Problem> problems;

  public enum Reason {
    RANGE("Beyond map"),
    UNLOADED("Not loaded"),
    WORLD_LIMIT("World limit"),
    BLOCK("Obstruction"),
    PROTECTED("Protected area"),
    DENIED("Excavation denied"),
    OCCUPIED("Clear the work site");

    public final String label;

    Reason(String label) {
      this.label = label;
    }
  }

  public record Problem(Reason reason, BlockPos pos, Block block) {
    Problem(Reason reason, BlockPos pos) {
      this(reason, pos, null);
    }

    public String description() {
      String name = block == null ? reason.label : block.getName().getString();
      return name + " at " + pos.toShortString();
    }

    // Keep the 177x177 survey below the menu packet limit. Even the farthest
    // target is at most 88 + 32 blocks from the bench on either axis.
    void write(FriendlyByteBuf buf, BlockPos bench) {
      buf.writeEnum(reason);
      buf.writeByte(pos.getX() - bench.getX());
      buf.writeByte(pos.getY() - bench.getY());
      buf.writeByte(pos.getZ() - bench.getZ());
      if (reason == Reason.BLOCK) buf.writeVarInt(BuiltInRegistries.BLOCK.getId(block));
    }

    static Problem read(FriendlyByteBuf buf, BlockPos bench) {
      var reason = buf.readEnum(Reason.class);
      var pos = bench.offset(buf.readByte(), buf.readByte(), buf.readByte());
      var block = reason == Reason.BLOCK ? BuiltInRegistries.BLOCK.byId(buf.readVarInt()) : null;
      return new Problem(reason, pos, block);
    }
  }

  public record Tip(BlockPos pos, Direction direction, boolean twin, int available) {
    static Tip read(FriendlyByteBuf b) {
      return new Tip(
          b.readBlockPos(), b.readEnum(Direction.class), b.readBoolean(), b.readVarInt());
    }

    void write(FriendlyByteBuf b) {
      b.writeBlockPos(pos);
      b.writeEnum(direction);
      b.writeBoolean(twin);
      b.writeVarInt(available);
    }

    public boolean allowed(int option) {
      return (available & (1 << option)) != 0;
    }

    public Route route(int option) {
      int length = option < 4 ? (option + 1) * 8 : 16 + 8 * ((option - 4) % 3);
      Direction exit =
          option < 4
              ? direction
              : option < 7 ? direction.getCounterClockWise() : direction.getClockWise();
      return new Route(this, length, exit);
    }
  }

  public record Route(Tip tip, int length, Direction exit) {
    public boolean turns() {
      return exit != tip.direction;
    }

    public BlockPos at(int i) {
      if (turns() && i > 8) return tip.pos.relative(tip.direction, 8).relative(exit, i - 8);
      return tip.pos.relative(tip.direction, i);
    }

    public int cost(int ingredient) {
      int units = (tip.twin ? 2 : 1) * length / 8;
      return units
          * switch (ingredient) {
            case 0 -> 2;
            case 1 -> 4;
            default -> 8;
          };
    }
  }

  private SurveyMenu(int id, BlockPos bench, FriendlyByteBuf buf) {
    this(
        id,
        bench,
        buf.readByteArray(SIZE * SIZE),
        buf.readList(Tip::read),
        buf.isReadable()
            ? buf.readMap(FriendlyByteBuf::readVarInt, b -> Problem.read(b, bench))
            : Map.of());
  }

  private SurveyMenu(
      int id, BlockPos bench, byte[] map, List<Tip> tips, Map<Integer, Problem> problems) {
    super(TYPE.get(), id);
    if (map.length != SIZE * SIZE || tips.size() > 12)
      throw new IllegalArgumentException("Invalid mine survey");
    this.bench = bench;
    this.map = map;
    this.tips = List.copyOf(tips);
    this.problems = Map.copyOf(problems);
  }

  static boolean valid(Player p, BlockPos pos) {
    var l = p.level();
    return !p.isSpectator()
        && p.mayBuild()
        && p.canInteractWithBlock(pos, 1)
        && l.hasChunkAt(pos)
        && l.getBlockState(pos).is(SurveyBench.BLOCK.get())
        && l.mayInteract(p, pos);
  }

  @Override
  public boolean stillValid(Player p) {
    return valid(p, bench);
  }

  @Override
  public ItemStack quickMoveStack(Player p, int slot) {
    return ItemStack.EMPTY;
  }

  static void open(ServerPlayer p, BlockPos pos) {
    var l = p.serverLevel();
    byte[] map = new byte[SIZE * SIZE];
    var raw = new ArrayList<Tip>();
    var track = MineTrack.get();
    for (int z = -R; z <= R; z++)
      for (int x = -R; x <= R; x++) {
        var at = pos.offset(x, 0, z);
        if (!l.hasChunkAt(at)) continue;
        var state = l.getBlockState(at);
        boolean rail = state.is(track.east().getBlock());
        map[(z + R) * SIZE + x + R] =
            rail
                ? TRACK
                : state.isAir()
                    ? OPEN
                    : state.liquid() || !state.getFluidState().isEmpty()
                        ? (state.is(net.minecraft.world.level.block.Blocks.LAVA) ? LAVA : WATER)
                        : TunnelPlan.rock(state) ? ROCK : BUILT;
        if (!rail || (state != track.east() && state != track.south())) continue;
        Direction positive = state == track.east() ? Direction.EAST : Direction.SOUTH;
        for (var d : new Direction[] {positive, positive.getOpposite()}) {
          if (!end(l, at, d)) continue;
          // A twin line has one offer, anchored on the left track facing outward.
          if (end(l, at.relative(d.getCounterClockWise(), 4), d)) continue;
          raw.add(new Tip(at, d, end(l, at.relative(d.getClockWise(), 4), d), 0));
        }
      }
    raw.sort(Comparator.comparingDouble(t -> t.pos.distSqr(pos)));
    var tips = new ArrayList<Tip>();
    var problems = new LinkedHashMap<Integer, Problem>();
    for (var t : raw) {
      int mask = 0;
      for (int i = 0; i < (t.twin ? 4 : OPTIONS); i++) {
        var route = t.route(i);
        var target = route.at(route.length);
        boolean outside =
            Math.abs(target.getX() - pos.getX()) > R - 2
                || Math.abs(target.getZ() - pos.getZ()) > R - 2;
        var problem = outside ? new Problem(Reason.RANGE, target) : TunnelPlan.preview(l, route);
        if (problem == null) mask |= 1 << i;
        else problems.put(tips.size() * OPTIONS + i, problem);
      }
      tips.add(new Tip(t.pos, t.direction, t.twin, mask));
      if (tips.size() == 12) break;
    }
    p.openMenu(
        new SimpleMenuProvider(
            (id, inv, who) -> new SurveyMenu(id, pos, map, tips, problems),
            Component.literal("Mine survey")),
        b -> {
          b.writeBlockPos(pos);
          b.writeByteArray(map);
          b.writeCollection(tips, (out, t) -> t.write(out));
          b.writeMap(problems, FriendlyByteBuf::writeVarInt, (out, issue) -> issue.write(out, pos));
        });
  }

  private static boolean end(ServerLevel l, BlockPos at, Direction d) {
    var track = MineTrack.get();
    var rail = d.getAxis() == Direction.Axis.X ? track.east() : track.south();
    for (int k = 0; k < 3; k++) {
      var p = at.relative(d, -k);
      if (!l.hasChunkAt(p) || l.getBlockState(p) != rail || !l.getBlockState(p.below()).isSolid())
        return false;
    }
    var next = at.relative(d);
    return l.hasChunkAt(next) && !l.getBlockState(next).is(rail.getBlock());
  }

  public static Item railItem() {
    return MineTrack.get().east().getBlock().asItem();
  }

  private static boolean matches(ItemStack stack, int ingredient) {
    return switch (ingredient) {
      case 0 -> stack.is(Items.IRON_INGOT);
      case 1 -> stack.is(ItemTags.PLANKS);
      default -> stack.is(railItem());
    };
  }

  public static int have(Player p, int ingredient) {
    int count = 0;
    for (var stack : p.getInventory().items)
      if (!stack.isEmpty() && matches(stack, ingredient)) count += stack.getCount();
    return count;
  }

  public static boolean affordable(Player p, Route route) {
    if (p.isCreative()) return true;
    for (int i = 0; i < 3; i++) if (have(p, i) < route.cost(i)) return false;
    return true;
  }

  static void pay(ServerPlayer p, Route route) {
    if (p.isCreative()) return;
    for (int i = 0; i < 3; i++) {
      int left = route.cost(i);
      for (var stack : p.getInventory().items)
        if (!stack.isEmpty() && matches(stack, i)) {
          int used = Math.min(left, stack.getCount());
          stack.shrink(used);
          left -= used;
          if (left == 0) break;
        }
    }
    p.getInventory().setChanged();
    p.inventoryMenu.broadcastChanges();
  }

  @Override
  public boolean clickMenuButton(Player player, int index) {
    if (!(player instanceof ServerPlayer p)
        || p.containerMenu != this
        || !stillValid(p)
        || index < 0
        || index >= OPTIONS * tips.size()) return false;
    Tip t = tips.get(index / OPTIONS);
    int option = index % OPTIONS;
    if (!t.allowed(option)) return false;
    Route r = t.route(option);
    var l = p.serverLevel();
    String error;
    if (!end(l, t.pos, t.direction)
        || (t.twin && !end(l, t.pos.relative(t.direction.getClockWise(), 4), t.direction)))
      error = "This rail end changed. Survey again.";
    else if (!affordable(p, r)) error = "Missing construction materials.";
    else error = TunnelPlan.build(p, r);
    p.closeContainer();
    p.displayClientMessage(
        Component.literal(
            error == null
                ? "Built " + r.length + " blocks to " + r.at(r.length).toShortString()
                : error),
        true);
    return error == null;
  }
}
