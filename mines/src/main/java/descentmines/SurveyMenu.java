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

  public static final int R = 88, SIZE = R * 2 + 1, MAX_TIPS = 12;
  // Preserve the ten flat routes. A run of n units has n rises and n drops.
  public static final int FLAT = 10, CROSSOVER = FLAT + 2 * (1 + 2 + 3 + 4), 
      SPUR_LEFT = CROSSOVER + 1, SPUR_RIGHT = SPUR_LEFT + 4, OPTIONS = SPUR_RIGHT + 4;
  public static final int BUILD = MAX_TIPS * OPTIONS;
  public static final int SELECT_TRACK = -2;

  public static int straight(int units, int rise) {
    if (units < 1 || units > 4 || Math.abs((long) rise) > units)
      throw new IllegalArgumentException("Invalid grade");
    if (rise == 0) return units - 1;
    return FLAT + units * (units - 1) + 2 * (Math.abs(rise) - 1) + (rise < 0 ? 1 : 0);
  }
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
  private BlockPos selectedTrack;
  private boolean preparing;
  public List<Tip> tips;
  public Map<Integer, Problem> problems;

  public enum Reason {
    UNLOADED("Unsurveyed"),
    WORLD_LIMIT("World limit"),
    BLOCK("Will replace"),
    PROTECTED("Protected area"),
    DENIED("Excavation denied"),
    OCCUPIED("Clear the work site"),
    BENCH("Protected bench"),
    STRAIGHT("Need straight rail"),
    JUNCTION("Junction overlaps");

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

  public record Tip(BlockPos pos, Direction direction, boolean twin, long available, long glass,
                    long bridge, boolean existing) {
    public Tip(BlockPos pos, Direction direction, boolean twin, long available, long glass, long bridge) {
      this(pos, direction, twin, available, glass, bridge, false);
    }

    public Tip(BlockPos pos, Direction direction, boolean twin, long available) {
      this(pos, direction, twin, available, 0, 0);
    }

    static Tip read(FriendlyByteBuf b) {
      return new Tip(
          b.readBlockPos(), b.readEnum(Direction.class), b.readBoolean(), b.readVarLong(),
          b.readVarLong(), b.readVarLong(), b.readBoolean());
    }

    void write(FriendlyByteBuf b) {
      b.writeBlockPos(pos);
      b.writeEnum(direction);
      b.writeBoolean(twin);
      b.writeVarLong(available);
      b.writeVarLong(glass);
      b.writeVarLong(bridge);
      b.writeBoolean(existing);
    }

    public boolean allowed(int option) {
      return option >= 0 && option < OPTIONS && (available & (1L << option)) != 0;
    }

    public Route route(int option) {
      if (option < 0 || option >= OPTIONS) throw new IllegalArgumentException("Invalid route");
      if (existing && option < CROSSOVER) throw new IllegalArgumentException("Not a junction");
      if (option >= SPUR_LEFT) {
        int blocks = 8 * (1 + (option - SPUR_LEFT) % 4);
        return new Route(this, 16, direction, 0, false, option < SPUR_RIGHT ? -blocks : blocks);
      }
      if (option == CROSSOVER) return new Route(this, 16, direction, 0, true, 0);
      if (option >= FLAT) {
        int index = option - FLAT;
        int units = 1;
        while (index >= 2 * units) {
          index -= 2 * units;
          units++;
        }
        int rise = (index / 2 + 1) * (index % 2 == 0 ? 1 : -1);
        return new Route(this, units * 8, direction, rise);
      }
      int length = option < 4 ? (option + 1) * 8 : 16 + 8 * ((option - 4) % 3);
      Direction exit =
          option < 4
              ? direction
              : option < 7 ? direction.getCounterClockWise() : direction.getClockWise();
      return new Route(this, length, exit, 0);
    }
  }

  public record Route(Tip tip, int length, Direction exit, int rise, boolean crossover, int spur) {
    public Route(Tip tip, int length, Direction exit, int rise) {
      this(tip, length, exit, rise, false, 0);
    }

    public Route {
      if (spur != 0 && (crossover || length != 16 || rise != 0 || exit != tip.direction
          || Math.abs((long) spur) > 32 || spur % 8 != 0))
        throw new IllegalArgumentException("Invalid spur");
      if (crossover && (!tip.twin || length != 16 || rise != 0 || exit != tip.direction))
        throw new IllegalArgumentException("Invalid crossover");
      if (length < 8 || length > 32 || length % 8 != 0
          || Math.abs((long) rise) > length / 8 || (rise != 0 && exit != tip.direction))
        throw new IllegalArgumentException("Invalid route geometry");
    }

    // The first block cuts through the original end wall at its old level.
    // Beyond the upper/lower anchor leave three ordinary rails for end detection.
    int rampEnd() {
      return length - 3;
    }

    int height(int i) {
      if (rise == 0 || i <= 1) return 0;
      if (i >= rampEnd()) return rise;
      // Center each vanilla step within its share of the route.
      return Integer.signum(rise) * ((2 * i - 1) * Math.abs(rise) / (2 * length));
    }

    // The Create curve has horizontal tangents at both ends. Step the
    // bed down to the lower edge of each block instead of burying the rails.
    int bedHeight(int i) {
      if (rise == 0 || i <= 1 || i >= rampEnd()) return height(i);
      double t = (double) (rise > 0 ? i - 2 : i - 1) / (rampEnd() - 2);
      return (int) Math.floor(rise * t * t * (3 - 2 * t));
    }

    public boolean turns() {
      return exit != tip.direction;
    }

    // A twin bend pivots around the midpoint. At 16 blocks, going
    // seven ahead and nine out leaves three plain rails past both arcs.
    int pivot() {
      return tip.twin && turns() ? 7 : 8;
    }

    Direction heading(int i) {
      return i <= pivot() ? tip.direction : exit;
    }

    BlockPos center(int i) {
      var mid = tip.pos.relative(tip.direction.getClockWise(), tip.twin ? 2 : 0);
      if (tip.existing) return mid.relative(tip.direction, i - 8);
      if (turns() && i > pivot())
        return mid.relative(tip.direction, pivot()).relative(exit, i - pivot());
      return mid.relative(tip.direction, i).above(height(i));
    }

    public BlockPos at(int i) {
      return center(i).relative(heading(i).getCounterClockWise(), tip.twin ? 2 : 0);
    }

    // The outer lane gains two blocks on each leg, the inner loses two.
    // Their combined material cost stays twice the centerline distance.
    int offset(int lane) {
      if (!tip.twin || !turns()) return 0;
      return (exit == tip.direction.getClockWise() ? 1 : -1) * (2 - lane);
    }

    public int laneLength(int lane) {
      return length + 2 * offset(lane);
    }

    int corner(int lane) {
      return pivot() + offset(lane);
    }

    public BlockPos rail(int i, int lane) {
      var start = tip.pos.relative(tip.direction.getClockWise(), lane);
      if (tip.existing) return start.relative(tip.direction, i - 8);
      if (turns() && i > corner(lane))
        return start.relative(tip.direction, corner(lane)).relative(exit, i - corner(lane));
      return start.relative(tip.direction, i).above(height(i));
    }

    int anchorIn() {
      return turns() ? (tip.twin ? 2 : 5) : 1;
    }

    int anchorOut(int lane) {
      return turns() ? 2 * corner(lane) - anchorIn() : rampEnd();
    }

    public Direction branchDirection() {
      return spur < 0 ? exit.getCounterClockWise() : exit.getClockWise();
    }

    public BlockPos branch(int i) {
      return rail(8, tip.twin && spur > 0 ? 4 : 0).relative(branchDirection(), i);
    }

    public BlockPos destination() {
      if (tip.existing && crossover) return center(8);
      return spur == 0 ? at(length) : branch(Math.abs(spur));
    }

    public int cost(int ingredient) {
      int main = tip.existing ? 0 : (tip.twin ? 2 : 1) * length;
      int units = (main + Math.abs(spur) + (tip.existing && crossover ? 16 : 0)) / 8;
      if (crossover && ingredient == 2) return main + 16;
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

  public BlockPos constrain(int x, int y, int z) {
    int layer = bench.getY();
    int minX = bench.getX(), maxX = minX, minZ = bench.getZ(), maxZ = minZ;
    for (var t : saved) {
      if (t.pos.getY() == y) layer = y;
      minX = Math.min(minX, t.pos.getX());
      maxX = Math.max(maxX, t.pos.getX());
      minZ = Math.min(minZ, t.pos.getZ());
      maxZ = Math.max(maxZ, t.pos.getZ());
    }
    return new BlockPos(bound(x, minX, maxX), layer, bound(z, minZ, maxZ));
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
    var page = scan(p, pos, focus, null);
    p.openMenu(
        new SimpleMenuProvider(
            (id, inv, who) -> new SurveyMenu(id, pos, page), Component.literal("Mine survey")),
        b -> {
          b.writeBlockPos(pos);
          page.write(b);
        });
  }

  private static Snapshot scan(ServerPlayer p, BlockPos bench, BlockPos pos, BlockPos selectedTrack) {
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
        if (!rail || (state != track.east() && state != track.south() && !track.crossing(state))) continue;
        for (var d : Direction.Plane.HORIZONTAL) {
          if (!end(l, at, d)) continue;
          // A twin line has one offer, anchored on the left track facing outward.
          if (end(l, at.relative(d.getCounterClockWise(), 4), d)) continue;
          raw.add(new Tip(at, d, end(l, at.relative(d.getClockWise(), 4), d), 0));
        }
      }
    var history = SurveyLog.get(l).at(bench);
    for (var t : history) {
      if (t.pos.getY() != pos.getY()) continue;
      if (Math.abs(t.pos.getX() - pos.getX()) > R || Math.abs(t.pos.getZ() - pos.getZ()) > R)
        continue;
      if (raw.stream().noneMatch(v -> v.pos.equals(t.pos)) && !known(l, t)) raw.add(t);
    }
    raw.sort(Comparator.comparingDouble(t -> t.pos.distSqr(pos)));
    // Only price the clicked stretch. A long line can have hundreds of possible junctions.
    if (selectedTrack != null && onPage(pos, selectedTrack)) {
      var junction = junctionAt(l, selectedTrack);
      if (junction != null) raw.addFirst(junction);
    }
    var tips = new ArrayList<Tip>();
    var problems = new LinkedHashMap<Integer, Problem>();
    for (var t : raw) {
      long mask = 0, glass = 0, bridge = 0;
      boolean ready = t.existing || known(l, t);
      for (int i = t.existing ? CROSSOVER : 0; i < OPTIONS; i++) {
        if (i == CROSSOVER && (!t.twin || !MineTrack.get().narrow())) continue;
        var route = t.route(i);
        var plan = ready ? new TunnelPlan(l, route) : null;
        var problem = ready ? plan.preview(l) : new Problem(Reason.UNLOADED, t.pos);
        if (ready && plan.structures.glass) glass |= 1L << i;
        if (ready && plan.structures.bridge) bridge |= 1L << i;
        if (problem == null || problem.reason == Reason.BLOCK) mask |= 1L << i;
        if (problem != null) problems.put(tips.size() * OPTIONS + i, problem);
      }
      tips.add(new Tip(t.pos, t.direction, t.twin, mask, glass, bridge, t.existing));
      if (tips.size() == MAX_TIPS) break;
    }
    return new Snapshot(pos, map, tips, problems, history);
  }

  private static boolean onPage(BlockPos center, BlockPos at) {
    return center.getY() == at.getY() && Math.abs((long) center.getX() - at.getX()) <= R
        && Math.abs((long) center.getZ() - at.getZ()) <= R;
  }

  // Use the same left rail for either click on a pair, facing east or south.
  private static Tip junctionAt(ServerLevel l, BlockPos at) {
    if (!loaded(l, at)) return null;
    var track = MineTrack.get();
    var state = l.getBlockState(at);
    if (state != track.east() && state != track.south()) return null;
    var d = state == track.east() ? Direction.EAST : Direction.SOUTH;
    var left = at.relative(d.getCounterClockWise(), 4);
    var right = at.relative(d.getClockWise(), 4);
    boolean onRight = loaded(l, left) && l.getBlockState(left) == state;
    boolean twin = onRight || loaded(l, right) && l.getBlockState(right) == state;
    return new Tip(onRight ? left : at, d, twin, 0, 0, 0, true);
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
    if (t.existing) {
      var current = junctionAt(l, t.pos);
      return current != null && current.pos.equals(t.pos) && current.direction == t.direction
          && current.twin == t.twin;
    }
    if (!end(l, t.pos, t.direction)) return false;
    return t.twin == end(l, t.pos.relative(t.direction.getClockWise(), 4), t.direction)
        && !end(l, t.pos.relative(t.direction.getCounterClockWise(), 4), t.direction);
  }

  void request(ServerPlayer p, SurveyPackets.Request req) {
    if (req.revision() != revision || preparing) return;
    int action = req.action();
    if (action >= BUILD) {
      if (action < 2 * BUILD && queued == null) clickMenuButton(p, action - BUILD);
      return;
    }
    if (action < SELECT_TRACK || action >= tips.size() * OPTIONS) return;
    if (action == SELECT_TRACK) {
      var at = new BlockPos(req.x(), req.y(), req.z());
      if (!onPage(center, at) || map[(req.z() - center.getZ() + R) * SIZE
          + req.x() - center.getX() + R] != TRACK) return;
    }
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
    if (queued.action() == SELECT_TRACK) {
      selectedTrack = new BlockPos(queued.x(), queued.y(), queued.z());
      if (junctionAt(l, selectedTrack) == null)
        reader.displayClientMessage(Component.literal("Choose a straight, level track."), true);
    }
    var next = queued.action() == -1 ? constrain(queued.x(), queued.y(), queued.z()) : center;
    queued = null;
    center = next;
    refresh(l);
  }

  private void refresh(ServerLevel l) {
    lastScan = l.getGameTime();
    if (selectedTrack != null && !onPage(center, selectedTrack)) selectedTrack = null;
    var page = scan(reader, bench, center, selectedTrack);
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
      if (!loaded(l, p)) return false;
      var state = l.getBlockState(p);
      if ((state != rail && !track.crossing(state)) || !l.getBlockState(p.below()).isSolid())
        return false;
    }
    var next = at.relative(d);
    if (!loaded(l, next) || l.getBlockState(next).is(rail.getBlock())) return false;
    // A descending vanilla rail occupies the block below the outgoing end.
    return track.narrow() || !l.getBlockState(next.below()).is(rail.getBlock());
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
    if (error == null) {
      SurveyLog.get(l).built(bench, r);
      selectedTrack = null;
      if (!t.existing) center = r.at(r.length());
      else if (!r.crossover()) center = r.destination();
    }
    // Keep the same screen and zoom. A new revision invalidates duplicate clicks.
    if (valid(p, bench)) {
      reader = p;
      refresh(l);
    } else p.closeContainer();
    p.displayClientMessage(
        Component.literal(
            error == null
                ? t.existing ? (r.crossover ? "Built crossover at " : "Built turn to ")
                    + r.destination().toShortString()
                    : "Built " + (r.length + Math.abs(r.spur)) + " blocks to " + r.at(r.length).toShortString()
                : error),
        true);
    return error == null;
  }
}
