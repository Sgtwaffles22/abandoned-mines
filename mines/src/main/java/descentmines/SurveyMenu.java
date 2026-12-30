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
                  (id, inv, buf) -> new SurveyMenu(id, buf.readBlockPos(), Snapshot.read(buf))));

  static void register(IEventBus bus) {
    TYPES.register(bus);
    bus.addListener(SurveyPackets::register);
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
  public BlockPos center;
  public int revision;
  public List<Tip> saved;
  public byte[] map;
  private ServerPlayer reader;
  private SurveyChunks chunks;
  private long lastScan = -100;
  private SurveyPackets.Request queued;
  private boolean preparing;
  public List<Tip> tips;
  public Map<Integer, Problem> problems;

  public enum Reason {
    UNLOADED("Unsurveyed"),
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

    // All positions fit within 88 + 32 + 7 blocks of this page's center.
    void write(FriendlyByteBuf buf, BlockPos center) {
      buf.writeEnum(reason);
      buf.writeByte(pos.getX() - center.getX());
      buf.writeByte(pos.getY() - center.getY());
      buf.writeByte(pos.getZ() - center.getZ());
      if (reason == Reason.BLOCK) buf.writeVarInt(BuiltInRegistries.BLOCK.getId(block));
    }

    static Problem read(FriendlyByteBuf buf, BlockPos center) {
      var reason = buf.readEnum(Reason.class);
      var pos = center.offset(buf.readByte(), buf.readByte(), buf.readByte());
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

  record Snapshot(
      BlockPos center,
      byte[] map,
      List<Tip> tips,
      Map<Integer, Problem> problems,
      List<Tip> saved) {
    void write(FriendlyByteBuf b) {
      b.writeBlockPos(center);
      // Two cells per byte leave room for offers and bookmarks in the open-menu packet.
      for (int i = 0; i < map.length; i += 2)
        b.writeByte(map[i] | (i + 1 < map.length ? map[i + 1] << 4 : 0));
      b.writeCollection(tips, (out, t) -> t.write(out));
      b.writeMap(problems, FriendlyByteBuf::writeVarInt, (out, issue) -> issue.write(out, center));
      b.writeCollection(saved, (out, t) -> t.write(out));
    }

    static Snapshot read(FriendlyByteBuf b) {
      var center = b.readBlockPos();
      byte[] map = new byte[SIZE * SIZE];
      for (int i = 0; i < map.length; i += 2) {
        int pair = b.readUnsignedByte();
        map[i] = (byte) (pair & 15);
        if (i + 1 < map.length) map[i + 1] = (byte) (pair >> 4);
      }
      return new Snapshot(
          center,
          map,
          b.readList(Tip::read),
          b.readMap(FriendlyByteBuf::readVarInt, in -> Problem.read(in, center)),
          b.readList(Tip::read));
    }
  }

  private SurveyMenu(int id, BlockPos bench, Snapshot page) {
    super(TYPE.get(), id);
    this.bench = bench;
    apply(0, page);
  }

  void apply(int revision, Snapshot page) {
    this.revision = revision;
    center = page.center;
    map = page.map;
    tips = List.copyOf(page.tips);
    problems = Map.copyOf(page.problems);
    saved = List.copyOf(page.saved);
  }

  // Never wait on world generation in a map scan, even if a ticket already exists.
  static boolean loaded(ServerLevel level, BlockPos at) {
    return level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) != null;
  }

  private static int bound(int requested, int min, int max) {
    return Math.clamp(
        (long) requested, Math.max(-29999980, min - 192), Math.min(29999980, max + 192));
  }

  public BlockPos constrain(int x, int z) {
    int minX = bench.getX(), maxX = minX, minZ = bench.getZ(), maxZ = minZ;
    for (var t : saved) {
      minX = Math.min(minX, t.pos.getX());
      maxX = Math.max(maxX, t.pos.getX());
      minZ = Math.min(minZ, t.pos.getZ());
      maxZ = Math.max(maxZ, t.pos.getZ());
    }
    return new BlockPos(bound(x, minX, maxX), bench.getY(), bound(z, minZ, maxZ));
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
    var history = SurveyLog.get(p.serverLevel()).at(pos);
    var focus = history.isEmpty() ? pos : history.getLast().pos;
    var page = scan(p, pos, focus);
    p.openMenu(
        new SimpleMenuProvider(
            (id, inv, who) -> new SurveyMenu(id, pos, page), Component.literal("Mine survey")),
        b -> {
          b.writeBlockPos(pos);
          page.write(b);
        });
  }

  private static Snapshot scan(ServerPlayer p, BlockPos bench, BlockPos pos) {
    var l = p.serverLevel();
    byte[] map = new byte[SIZE * SIZE];
    var raw = new ArrayList<Tip>();
    var track = MineTrack.get();
    net.minecraft.world.level.chunk.LevelChunk chunk = null;
    for (int z = -R; z <= R; z++)
      for (int x = -R; x <= R; x++) {
        var at = pos.offset(x, 0, z);
        if (x == -R || (at.getX() & 15) == 0)
          chunk = l.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
        if (chunk == null) continue;
        var state = chunk.getBlockState(at);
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
    var history = SurveyLog.get(l).at(bench);
    for (var t : history) {
      if (Math.abs(t.pos.getX() - pos.getX()) > R || Math.abs(t.pos.getZ() - pos.getZ()) > R)
        continue;
      if (raw.stream().noneMatch(v -> v.pos.equals(t.pos)) && !known(l, t)) raw.add(t);
    }
    raw.sort(Comparator.comparingDouble(t -> t.pos.distSqr(pos)));
    var tips = new ArrayList<Tip>();
    var problems = new LinkedHashMap<Integer, Problem>();
    for (var t : raw) {
      int mask = 0;
      for (int i = 0; i < (t.twin ? 4 : OPTIONS); i++) {
        var route = t.route(i);
        var problem =
            known(l, t) ? TunnelPlan.preview(l, route) : new Problem(Reason.UNLOADED, t.pos);
        if (problem == null) mask |= 1 << i;
        else problems.put(tips.size() * OPTIONS + i, problem);
      }
      tips.add(new Tip(t.pos, t.direction, t.twin, mask));
      if (tips.size() == 12) break;
    }
    return new Snapshot(pos, map, tips, problems, history);
  }

  private static boolean known(ServerLevel l, Tip tip) {
    for (int i = -2; i <= 1; i++) {
      var pos = tip.pos.relative(tip.direction, i);
      if (!loaded(l, pos) || tip.twin && !loaded(l, pos.relative(tip.direction.getClockWise(), 4)))
        return false;
    }
    return true;
  }

  private static boolean live(ServerLevel l, Tip t) {
    if (!end(l, t.pos, t.direction)) return false;
    return t.twin == end(l, t.pos.relative(t.direction.getClockWise(), 4), t.direction)
        && !end(l, t.pos.relative(t.direction.getCounterClockWise(), 4), t.direction);
  }

  void request(ServerPlayer p, SurveyPackets.Request req) {
    if (req.revision() != revision || preparing) return;
    int action = req.action();
    if (action >= 120) {
      if (action < 240 && queued == null) clickMenuButton(p, action - 120);
      return;
    }
    if (action < -1 || action >= tips.size() * OPTIONS) return;
    reader = p;
    queued = req;
    service();
  }

  private void service() {
    if (queued == null || reader == null || reader.containerMenu != this || !stillValid(reader))
      return;
    var l = reader.serverLevel();
    long now = l.getGameTime();
    if (now - lastScan < 5) return;
    if (preparing) {
      if (!chunks.ready() && now - chunks.started < 400) return;
      preparing = false;
    } else if (queued.action() >= 0) {
      int index = queued.action();
      var issue = problems.get(index);
      var t = tips.get(index / OPTIONS);
      if (issue != null
          && issue.reason == Reason.UNLOADED
          && (live(l, t) || saved.contains(new Tip(t.pos, t.direction, t.twin, 0)))) {
        release();
        chunks = new SurveyChunks(l, t.route(index % OPTIONS));
        preparing = true;
        return;
      }
    }
    var next = queued.action() < 0 ? constrain(queued.x(), queued.z()) : center;
    queued = null;
    center = next;
    refresh(l);
  }

  private void refresh(ServerLevel l) {
    lastScan = l.getGameTime();
    var page = scan(reader, bench, center);
    apply(revision + 1, page);
    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
        reader, new SurveyPackets.Page(containerId, revision, page));
  }

  private void release() {
    if (chunks != null) chunks.release();
    chunks = null;
  }

  @Override
  public void broadcastChanges() {
    super.broadcastChanges();
    service();
    if (chunks != null && reader.serverLevel().getGameTime() - chunks.started >= 580) {
      release();
      if (reader.containerMenu == this && stillValid(reader)) refresh(reader.serverLevel());
    }
  }

  @Override
  public void removed(Player player) {
    release();
    queued = null;
    reader = null;
    super.removed(player);
  }

  private static boolean end(ServerLevel l, BlockPos at, Direction d) {
    var track = MineTrack.get();
    var rail = d.getAxis() == Direction.Axis.X ? track.east() : track.south();
    for (int k = 0; k < 3; k++) {
      var p = at.relative(d, -k);
      if (!loaded(l, p) || l.getBlockState(p) != rail || !l.getBlockState(p.below()).isSolid())
        return false;
    }
    var next = at.relative(d);
    return loaded(l, next) && !l.getBlockState(next).is(rail.getBlock());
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
    if (!live(l, t)) error = "This rail end changed. Survey again.";
    else if (!affordable(p, r)) error = "Missing construction materials.";
    else error = TunnelPlan.build(p, r);
    if (error == null) SurveyLog.get(l).built(bench, r);
    p.closeContainer();
    if (error == null && valid(p, bench)) open(p, bench);
    p.displayClientMessage(
        Component.literal(
            error == null
                ? "Built " + r.length + " blocks to " + r.at(r.length).toShortString()
                : error),
        true);
    return error == null;
  }
}
