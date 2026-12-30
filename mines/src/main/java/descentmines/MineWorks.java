package descentmines;

import static net.minecraft.commands.Commands.literal;
import static net.minecraft.world.level.block.Blocks.*;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import descent.*;
import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftPieces;

/** One reproducible mine plan per survey square, independent of chunk decoration order. */
public final class MineWorks {
  public enum Kind {
    PINE("pine_hollow", "Pine Hollow", -976, 3, 3),
    COPPER("copper_crown", "Copper Crown", -1000, 5, 4),
    FLOOD("drowned_works", "The Drowned Works", -1016, 4, 4);
    public final String id, name;
    final int depth, rx, rz;

    Kind(String id, String name, int depth, int rx, int rz) {
      this.id = id;
      this.name = name;
      this.depth = depth;
      this.rx = rx;
      this.rz = rz;
    }
  }

  // Every layout is expressed in mine-local coordinates. Rotation is always about the
  // shaft block, never the center of a chunk (the two centers differ by half a block).
  public record Site(
      int x, int z, int top, int bottom, Kind kind, long salt, Rotation rotation, boolean legacy) {
    public BlockPos at(int dx, int y, int dz) {
      return new BlockPos(dx, y, dz).rotate(rotation).offset(x, 0, z);
    }

    public BlockPos local(BlockPos pos) {
      return pos.offset(-x, 0, -z).rotate(Rotation.values()[(-rotation.ordinal()) & 3]);
    }

    public net.minecraft.world.phys.Vec3 turn(net.minecraft.world.phys.Vec3 v) {
      return switch (rotation) {
        case NONE -> v;
        case CLOCKWISE_90 -> new net.minecraft.world.phys.Vec3(-v.z, v.y, v.x);
        case CLOCKWISE_180 -> new net.minecraft.world.phys.Vec3(-v.x, v.y, -v.z);
        case COUNTERCLOCKWISE_90 -> new net.minecraft.world.phys.Vec3(v.z, v.y, -v.x);
      };
    }

    public boolean swapsAxes() {
      return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
    }

    BlockState orient(BlockState state) {
      if (rotation == Rotation.NONE || state.isAir()) return state;
      // Create girders expose independent x/z spans instead of a single facing.
      if (swapsAxes() && state.is(Girder.BLOCK)) {
        var def = state.getBlock().getStateDefinition();
        if (def.getProperty("x") instanceof BooleanProperty a
            && def.getProperty("z") instanceof BooleanProperty b)
          return state.setValue(a, state.getValue(b)).setValue(b, state.getValue(a));
      }
      return state.rotate(rotation);
    }

    private static class Girder {
      static final Block BLOCK =
          net.minecraft.core.registries.BuiltInRegistries.BLOCK
              .getOptional(net.minecraft.resources.ResourceLocation.parse("create:metal_girder"))
              .orElse(AIR);
    }

    // The 1.2.4 survey is still needed for rail ticks in existing chunks, including
    // rotated sites. The 1.3.0 generator only builds the short starter line.
    private int oldExtent(int side) {
      return 2049 + Math.floorMod(hash(salt, side, 87, 0), 513);
    }

    public int west() {
      return legacy ? oldExtent(1) : STARTER + 1;
    }

    public int east() {
      return legacy ? oldExtent(2) : STARTER + 1;
    }

    public int[] levels() {
      if (legacy) return new int[] {top, -250, -500, -750, bottom};
      int drop = top - bottom;
      return new int[] {top, top - drop / 4, top - drop / 2, top - 3 * drop / 4, bottom};
    }

    public int damage() {
      int roll = (int) ((salt >>> 17) % 100);
      return roll < 15 ? 0 : roll < 60 ? 1 : roll < 85 ? 2 : 3;
    }
  }

  static long hash(long seed, int x, int y, int z) {
    long v = seed + x * 0x9E3779B97F4A7C15L + y * 0xD1B54A32D192ED03L + z * 0x94D049BB133111EBL;
    v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
    v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
    return v ^ (v >>> 31);
  }

  static final int TILE = 112;
  static final int STARTER = 48;

  private record Candidate(int x, int z, long key) {}

  private static Candidate candidate(long seed, int tx, int tz) {
    long k = hash(seed, tx, 8037, tz);
    return new Candidate(
        (tx * TILE + 16 + (int) ((k >>> 10) % (TILE - 32))) * 16 + 8,
        (tz * TILE + 16 + (int) ((k >>> 32) % (TILE - 32))) * 16 + 8,
        k);
  }

  private static final Map<ServerLevel, Map<Long, Optional<Site>>> CACHE = new WeakHashMap<>();

  public static Site site(ServerLevel l, int tx, int tz) {
    if (!Gates.active(l)) return null;
    var c = candidate(l.getSeed(), tx, tz);
    Map<Long, Optional<Site>> map;
    synchronized (CACHE) {
      map = CACHE.computeIfAbsent(l, k -> new LinkedHashMap<>());
    }
    long key = ChunkPos.asLong(tx, tz);
    synchronized (map) {
      var v = map.get(key);
      if (v != null) return v.orElse(null);
    }
    Site s = survey(l, c);
    synchronized (map) {
      if (map.size() >= 1024) map.remove(map.keySet().iterator().next());
      map.put(key, Optional.ofNullable(s));
    }
    return s;
  }

  // Match the bottom gallery footprint from 1.2.4. Reject distant candidates
  // before the terrain survey so ordinary tracks rarely need a height lookup.
  static boolean inGallery(ServerLevel level, BlockPos pos) {
    if (!Level.OVERWORLD.equals(level.dimension()) || pos.getY() > 281 - 64) return false;
    int tx = Math.floorDiv(pos.getX(), TILE * 16);
    int tz = Math.floorDiv(pos.getZ(), TILE * 16);
    for (int d = -2; d <= 2; d++) {
      for (int axis = 0; axis < (d == 0 ? 1 : 2); axis++) {
        int i = axis == 0 ? tx + d : tx, j = axis == 0 ? tz : tz + d;
        var c = candidate(level.getSeed(), i, j);
        int dx = Math.abs(pos.getX() - c.x), dz = Math.abs(pos.getZ() - c.z);
        if (Math.min(dx, dz) > 128 || Math.max(dx, dz) > 2561 + 24) continue;
        Site s = site(level, i, j);
        if (s == null || s.bottom() != pos.getY()) continue;
        var local = s.local(pos);
        if (Math.abs(local.getZ()) <= 128
            && local.getX() >= -s.oldExtent(1) - 24
            && local.getX() <= s.oldExtent(2) + 24) return true;
      }
    }
    return false;
  }

  private static Site survey(ServerLevel l, Candidate c) {
    var gen = l.getChunkSource().getGenerator();
    var profile = (Strata) gen.getBiomeSource();
    var random = l.getChunkSource().randomState();
    var sampler = random.sampler();
    var biome = profile.getNoiseBiome(c.x >> 2, 20, c.z >> 2, sampler);
    if (biome.is(BiomeTags.IS_OCEAN)
        || biome.is(BiomeTags.IS_RIVER)
        || biome.is(BiomeTags.IS_BEACH)) return null;
    if (profile.hadal
        && HadalOcean.overlaps(sampler, c.x - 16, c.z - 16, c.x + 16, c.z + 16, 54, profile))
      return null;
    int top = gen.getBaseHeight(c.x, c.z, Heightmap.Types.OCEAN_FLOOR_WG, l, random);
    if (top < 64 || top > 281) return null;
    for (int dx : new int[] {-9, 9})
      for (int dz : new int[] {-8, 8}) {
        int h = gen.getBaseHeight(c.x + dx, c.z + dz, Heightmap.Types.OCEAN_FLOOR_WG, l, random);
        if (h < 63 || Math.abs(h - top) > 10) return null;
      }
    int r = (int) ((c.key >>> 3) % 100);
    Kind k =
        biome.value().getBaseTemperature() < .2f
            ? (r < 75 ? Kind.FLOOD : Kind.COPPER)
            : (biome.is(BiomeTags.IS_MOUNTAIN) || top > 100)
                ? (r < 65 ? Kind.COPPER : Kind.FLOOD)
                : r < 58 ? Kind.PINE : r < 80 ? Kind.COPPER : Kind.FLOOD;
    int floor = l.getMinBuildHeight() + 24;
    if (profile.integrated) floor = Math.max(floor, profile.top() + 24);
    int limit = Math.min(1500, top - floor);
    if (limit < 64) return null;
    int drop = 64 + Math.floorMod(hash(c.key, 59, 724, 211), limit - 63);
    Rotation rotation = Rotation.values()[Math.floorMod(hash(c.key, 73, 515, 91), 4)];
    return new Site(c.x, c.z, top, top - drop, k, c.key, rotation, false);
  }

  static Site oldLayout(ServerLevel l, Site s) {
    if (s == null) return null;
    var profile = (Strata) l.getChunkSource().getGenerator().getBiomeSource();
    int y = profile.integrated ? Math.max(profile.top() + 24, s.kind.depth) : s.kind.depth;
    return new Site(s.x, s.z, s.top, y, s.kind, s.salt, Rotation.NONE, true);
  }

  // Only consult loaded blocks on the server thread, never from a generation worker.
  private static Site existing(ServerLevel l, Site s) {
    if (s == null || !l.getChunkSource().hasChunk(s.x >> 4, s.z >> 4)) return s;
    var old = oldLayout(l, s);
    return MineLift.panel(l, old, -250)
            && MineLift.panel(l, old, -500)
            && MineLift.panel(l, old, old.bottom)
        ? old
        : s;
  }

  public static Site at(ServerLevel l, BlockPos pos) {
    return existing(
        l, site(l, Math.floorDiv(pos.getX(), TILE * 16), Math.floorDiv(pos.getZ(), TILE * 16)));
  }

  public static LiteralArgumentBuilder<CommandSourceStack> commands() {
    var root = literal("mine").executes(c -> locate(c.getSource(), null));
    for (var k : Kind.values()) root.then(literal(k.id).executes(c -> locate(c.getSource(), k)));
    return root;
  }

  private static int locate(CommandSourceStack src, Kind kind) {
    var l = src.getLevel();
    if (!Gates.active(l) || !l.structureManager().shouldGenerateStructures()) {
      src.sendFailure(Component.literal("Use a Long Descent Overworld with structures enabled."));
      return 0;
    }
    var p = BlockPos.containing(src.getPosition());
    int tx = Math.floorDiv(p.getX(), TILE * 16), tz = Math.floorDiv(p.getZ(), TILE * 16);
    Site best = null;
    double dist = Double.MAX_VALUE;
    for (int r = 0; r <= 6 && dist > Math.pow(Math.max(0, r - 1) * TILE * 16, 2); r++)
      for (int i = -r; i <= r; i++)
        for (int j = -r; j <= r; j++) {
          if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
          Site s = existing(l, site(l, tx + i, tz + j));
          if (s == null || kind != null && s.kind != kind) continue;
          double d = s.at(0, p.getY(), 0).distSqr(p);
          if (d >= dist) continue;
          if (l.getChunkSource().hasChunk(s.x >> 4, s.z >> 4) && !MineLift.panel(l, s, s.top))
            continue;
          best = s;
          dist = d;
        }
    if (best == null) {
      src.sendFailure(Component.literal("No matching mine site nearby."));
      return 0;
    }
    String msg =
        best.kind.name
            + " survey site ["
            + best.at(0, best.top, 5).toShortString()
            + "], mine Y "
            + best.bottom
            + " ("
            + (best.top - best.bottom)
            + " blocks down, entrance faces "
            + best.rotation.rotate(Direction.SOUTH).getName()
            + ")"
            + ". Fresh terrain only. Existing structures can exclude a site.";
    src.sendSuccess(() -> Component.literal(msg), false);
    return 1;
  }

  public static void place(
      WorldGenRegion region, ChunkAccess chunk, StructureManager structures, Strata profile) {
    var cp = chunk.getPos();
    int tx = Math.floorDiv(cp.x, TILE), tz = Math.floorDiv(cp.z, TILE);
    var l = region.getLevel();
    // Starter galleries and their first side workings fit inside the survey tile.
    var c = candidate(l.getSeed(), tx, tz);
    if (Math.max(Math.abs(cp.x - (c.x >> 4)), Math.abs(cp.z - (c.z >> 4))) > 8) return;
    var s = site(l, tx, tz);
    if (s == null) return;
    var lo = s.local(cp.getBlockAt(0, 0, 0));
    var hi = s.local(cp.getBlockAt(15, 0, 15));
    if (Math.max(lo.getX(), hi.getX()) < -STARTER - 24
        || Math.min(lo.getX(), hi.getX()) > STARTER + 24) return;
    placeSite(region, chunk, structures, profile, s);
  }

  private static void placeSite(
      WorldGenRegion region,
      ChunkAccess chunk,
      StructureManager structures,
      Strata profile,
      Site s) {
    var cp = chunk.getPos();
    var l = region.getLevel();
    boolean owner = (s.x >> 4) == cp.x && (s.z >> 4) == cp.z;
    var bounds =
        new BoundingBox(
            cp.getMinBlockX(),
            s.bottom - 9,
            cp.getMinBlockZ(),
            cp.getMaxBlockX(),
            s.bottom + 12,
            cp.getMaxBlockZ());
    if (chunk.hasAnyStructureReferences())
      for (var start : structures.startsForStructure(cp, a -> true))
        for (var piece : start.getPieces()) if (piece.getBoundingBox().intersects(bounds)) return;
    boolean submerged =
        profile.hadal
            && HadalOcean.overlaps(
                l.getChunkSource().randomState().sampler(),
                bounds.minX(),
                bounds.minZ(),
                bounds.maxX(),
                bounds.maxZ(),
                s.bottom + 12,
                profile);
    if (owner && submerged) return;
    var build = new MineWorks(region, s, cp);
    build.sealed = submerged;
    // The bench, station core and lift must share one decision in the owning chunk.
    if (owner && !build.safe(structures)) return;
    build.network();
    if (owner) {
      build.head();
      build.shaft();
    } else if (!owner
        && Math.abs(cp.x - (s.x >> 4)) <= 2
        && Math.abs(cp.z - (s.z >> 4)) <= 2
        && region.getBlockState(s.at(2, s.top + 1, 3)).is(LODESTONE)
        && region.getBlockState(s.at(-2, s.top + 1, 3)).is(CHISELED_DEEPSLATE)) {
      build.clearTimber(false);
    }
  }

  private boolean sealed;
  private final WorldGenRegion world;
  private final Site s;
  private final Kind kind;
  private final int x0, z0, x1, z1, y;
  private final Block wall, post, floor, brick;
  private final MineTrack track;

  private MineWorks(WorldGenRegion w, Site site, ChunkPos cp) {
    world = w;
    s = site;
    y = s.bottom;
    kind = s.kind;
    var a = s.local(cp.getBlockAt(0, 0, 0));
    var b = s.local(cp.getBlockAt(15, 0, 15));
    x0 = Math.min(a.getX(), b.getX());
    z0 = Math.min(a.getZ(), b.getZ());
    x1 = x0 + 15;
    z1 = z0 + 15;
    wall =
        kind == Kind.PINE
            ? COBBLED_DEEPSLATE
            : kind == Kind.COPPER ? DEEPSLATE_BRICKS : MOSSY_STONE_BRICKS;
    post =
        kind == Kind.PINE
            ? SPRUCE_LOG
            : kind == Kind.COPPER ? POLISHED_BLACKSTONE_BRICKS : DARK_OAK_LOG;
    floor =
        kind == Kind.PINE
            ? SPRUCE_PLANKS
            : kind == Kind.COPPER ? POLISHED_DEEPSLATE : DARK_OAK_PLANKS;
    brick = supportBrick(kind);
    track = MineTrack.get();
  }

  static Block supportBrick(Kind kind) {
    return switch (kind) {
      case PINE -> DEEPSLATE_BRICKS;
      case COPPER -> POLISHED_BLACKSTONE_BRICKS;
      case FLOOD -> MOSSY_STONE_BRICKS;
    };
  }

  private boolean safe(StructureManager structures) {
    var box = BoundingBox.fromCorners(s.at(-20, s.top - 14, -16), s.at(20, s.top + 37, 22));
    var shaft = BoundingBox.fromCorners(s.at(-6, y, -6), s.at(6, s.top, 7));
    var cp = world.getCenter();
    for (int i = -1; i <= 1; i++)
      for (int j = -1; j <= 1; j++) {
        var chunk = world.getChunk(cp.x + i, cp.z + j, ChunkStatus.CARVERS, false);
        if (!(chunk instanceof ProtoChunk) || chunk instanceof ImposterProtoChunk) return false;
        if (!chunk.hasAnyStructureReferences()) continue;
        for (var set : chunk.getAllReferences().values()) {
          var it = set.iterator();
          while (it.hasNext())
            if (cp.getChessboardDistance(new ChunkPos(it.nextLong())) > 8) return false;
        }
        for (var start : structures.startsForStructure(chunk.getPos(), a -> true))
          for (var piece : start.getPieces()) {
            var bounds = piece.getBoundingBox();
            if (bounds.intersects(box)) return false;
            if (!bounds.intersects(shaft)) continue;
            // A vanilla corridor can cross a sealed vertical run. The shaft lining
            // closes both ends. Keep other structures and the station protected.
            if (!(piece instanceof MineshaftPieces.MineShaftCorridor)
                || bounds.minY() <= y + 12 || !clearCrossing(bounds)) return false;
          }
      }
    for (int x = -5; x <= 5; x++)
      for (int z = -4; z <= 4; z++) {
        var state = world.getBlockState(s.at(x, s.top, z));
        if (!state.getFluidState().isEmpty() || state.hasBlockEntity()) return false;
      }
    return true;
  }

  private boolean clearCrossing(BoundingBox bounds) {
    for (int h = bounds.minY(); h <= bounds.maxY(); h++)
      for (int x = -kind.rx; x <= kind.rx; x++)
        for (int z = -kind.rz; z <= kind.rz; z++) {
          var at = s.at(x, h, z);
          if (!bounds.isInside(at)) continue;
          var state = world.getBlockState(at);
          // The normal writer preserves these. Reject a blocked shaft before
          // generating the station instead of cutting through a spawner.
          if (state.hasBlockEntity() || state.is(BEDROCK)) return false;
        }
    return true;
  }

  private void set(int x, int h, int z, BlockState b) {
    write(x, h, z, s.orient(b));
  }

  private void write(int x, int h, int z, BlockState b) {
    var p = s.at(x, h, z);
    var old = world.getBlockState(p);
    if (old != b
        && !old.is(BEDROCK)
        && !old.hasBlockEntity()
        && world.setBlock(p, b, 2)
        && b.is(BARREL)
        && world.getBlockEntity(p)
            instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel)
      MineSupplies.fill(barrel, hash(s.salt, x, h, z));
  }

  private void put(int x, int h, int z, Block b) {
    set(x, h, z, b.defaultBlockState());
  }

  private void box(int a, int b, int c, int d, int e, int f, Block block) {
    for (int i = a; i <= d; i++)
      for (int k = c; k <= f; k++) for (int j = b; j <= e; j++) put(i, j, k, block);
  }

  private void clip(int a, int b, int c, int d, int e, int f, Block block) {
    box(Math.max(x0, a), b, Math.max(z0, c), Math.min(x1, d), e, Math.min(z1, f), block);
  }

  private void rail(int x, int h, int z, boolean east) {
    var selected = h == s.top ? MineTrack.surface() : track;
    BlockState state = east != s.swapsAxes() ? selected.east() : selected.south();
    write(x, h, z, state);
    // WorldGenRegion reserves a dummy block entity for every EntityBlock. Straight
    // TrackBlocks have turn=false and Create deliberately returns null for these.
    if (!state.is(RAIL)) world.getChunk(s.at(x, h, z)).removeBlockEntity(s.at(x, h, z));
    // Worldgen does not run TrackBlock.onPlace. Seed graph propagation once per track section.
    if (!state.is(RAIL) && (((east ? x : z) & 15) == 0 || h == s.top && (east ? x : z) == -2))
      world.scheduleTick(s.at(x, h, z), state.getBlock(), 2);
  }

  private void cache(int x, int h, int z) {
    if (x < x0 || x > x1 || z < z0 || z > z1) return;
    var pos = s.at(x, h, z);
    var old = world.getBlockState(pos);
    if (old.is(BEDROCK)
        || old.hasBlockEntity()
        || !world.setBlock(pos, BARREL.defaultBlockState(), 2)) return;
    if (world.getBlockEntity(pos)
        instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity b) {
      b.setLootTable(
          net.minecraft.world.level.storage.loot.BuiltInLootTables.ABANDONED_MINESHAFT,
          hash(s.salt, x, h, z));
    }
  }

  private void lamp(int x, int h, int z) {
    set(x, h, z, LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
  }

  private record Turnout(int x, int z, int dx, int dz) {
    // u runs along the through line, v points out along the branch.
    int px(int u, int v) {
      return x + dz * u + dx * v;
    }

    int pz(int u, int v) {
      return z + dx * u + dz * v;
    }
  }

  private final List<Turnout> points = new ArrayList<>();

  private void prepare(Turnout t) {
    for (int u = -3; u <= 3; u++)
      for (int v = -1; v <= 3; v++) {
        int x = t.px(u, v), z = t.pz(u, v);
        if (!local(x, z)) continue;
        int width = v <= 2 ? 3 : 2;
        if (Math.abs(u) > width) continue;
        put(x, y - 1, z, floor);
        box(x, y, z, x, y + 3, z, AIR);
        if (v == 1 && Math.abs(u) == 2) {
          put(x, y + 5, z, post);
          lamp(x, y + 4, z);
        }
      }
    // The trunk through this room is laid after excavation on either axis.
    for (int u = -3; u <= 3; u++) {
      int x = t.px(u, 0), z = t.pz(u, 0);
      if (local(x, z)) rail(x, y, z, t.dz != 0);
    }
    if (!track.narrow()) {
      for (int v = 1; v <= 3; v++) {
        int x = t.px(0, v), z = t.pz(0, v);
        if (local(x, z)) rail(x, y, z, t.dx != 0);
      }
      detail(
          t.px(0, -1),
          0,
          t.pz(0, -1),
          LEVER
              .defaultBlockState()
              .setValue(LeverBlock.FACE, AttachFace.FLOOR)
              .setValue(LeverBlock.FACING, Direction.fromDelta(t.dx, 0, t.dz)));
      return;
    }
    // Two quarter-turns tangent to the main and the same branch head.
    int x = t.px(0, 3), z = t.pz(0, 3);
    var head = s.at(x, y, z);
    if (local(x, z)) rail(x, y, z, t.dx != 0);
    for (int side : new int[] {-1, 1}) {
      int a = t.px(3 * side, 0), b = t.pz(3 * side, 0);
      var through = s.at(a, y, b);
      var tangent = new net.minecraft.world.phys.Vec3(-side * t.dz, 0, -side * t.dx);
      var back = new net.minecraft.world.phys.Vec3(-t.dx, 0, -t.dz);
      if (local(a, b)) MineCurve.connect(world, through, head, s.turn(tangent), s.turn(back), true);
      if (local(x, z))
        MineCurve.connect(world, head, through, s.turn(back), s.turn(tangent), false);
    }
  }

  record Branch(int x, int dir, int end, boolean wet, int spur, int junction) {}

  // Reuse the seed plan to recognize legacy spurs without generating surrounding chunks.
  static List<Branch> branches(Site s, int x0, int x1) {
    Kind kind = s.kind;
    var r = new SplittableRandom(s.salt);
    int west = 118 + r.nextInt(69), east = 114 + r.nextInt(73);
    var plans = new ArrayList<Branch>();
    for (int sign : new int[] {-1, 1}) {
      int limit = sign < 0 ? west : east;
      for (int i = 28 + r.nextInt(11); i < limit - 13; i += 29 + r.nextInt(20)) {
        int x = (kind == Kind.FLOOD ? Math.max(i, 32) : i) * sign,
            dir = r.nextBoolean() ? 1 : -1,
            length = 34 + r.nextInt(69);
        int end = 10 + dir * length;
        boolean wet = kind == Kind.FLOOD && r.nextBoolean();
        int spur = sign * (13 + r.nextInt(9)), junction = end - dir * 15;
        // Consume the original random sequence so the first branch on each side stays put.
        if (s.legacy || i < STARTER - 8) plans.add(new Branch(x, dir, end, wet, spur, junction));
      }
    }
    if (!s.legacy) return plans;
    // Use independent random streams so longer routes preserve the original junctions.
    west = s.west();
    east = s.east();
    for (int sign : new int[] {-1, 1}) {
      var extra = new SplittableRandom(hash(s.salt, sign, 985, 0));
      for (int n = 242 + extra.nextInt(62);
          n < (sign < 0 ? west : east) - 36;
          n += 136 + extra.nextInt(112)) {
        int x = n * sign,
            dir = extra.nextBoolean() ? 1 : -1,
            end = 10 + dir * (38 + extra.nextInt(64));
        boolean wet = kind == Kind.FLOOD && extra.nextBoolean();
        int spur = sign * (13 + extra.nextInt(9)), junction = end - dir * 15;
        if (x < x0 - 24 || x > x1 + 24) continue;
        plans.add(new Branch(x, dir, end, wet, spur, junction));
      }
    }
    return plans;
  }

  private void network() {
    int west = s.west(), east = s.east();
    int width = kind == Kind.COPPER ? 6 : 4;
    var plans = branches(s, x0, x1);
    for (var b : plans) {
      points.add(new Turnout(b.x, 10 + (kind == Kind.COPPER ? 2 * b.dir : 0), 0, b.dir));
      points.add(new Turnout(b.x, b.junction, Integer.signum(b.spur), 0));
    }
    gallery(-west, east, 10, width, Tunnel.MAIN);
    for (var b : plans) branch(b.x, b.dir, b.end, b.wet, b.spur, b.junction);
    if (kind == Kind.FLOOD) cistern();
    int half = kind == Kind.COPPER ? 14 : 9;
    int roof = kind == Kind.COPPER ? 9 : 7;
    int back = kind == Kind.COPPER ? 16 : 15;
    clip(-half, y - 2, -6, half, y + roof, back, wall);
    clip(-half + 1, y - 1, -5, half - 1, y - 1, back - 1, floor);
    clip(-half + 1, y, -5, half - 1, y + roof - 1, back - 1, AIR);
    clip(-half, y, 11 - width, half, y + 4, 9 + width, AIR);
    clip(-half, y - 1, 11 - width, half, y - 1, 9 + width, floor);
    station(half, roof);
    machineShop(half);
    if (track.narrow()) {
      // Both wagons line up at the initial parking spot and 18 blocks ahead.
      for (int x : new int[] {-12, -6}) {
        freightBay(x, true);
        freightBay(x + 18, false);
      }
    }
    detail(4, 0, 5, SurveyBench.BLOCK.get());
    clip(-half + 2, y, -4, -half + 3, y, -4, CRAFTING_TABLE);
    clip(half - 2, y, -3, half - 2, y, -1, kind == Kind.COPPER ? BLAST_FURNACE : FURNACE);
    cache(half - 2, y, 2);
    for (int x = Math.max(x0, -west + 1); x <= Math.min(x1, east - 1); x++) {
      for (int z : kind == Kind.COPPER ? new int[] {8, 12} : new int[] {10})
        if (z >= z0 && z <= z1) rail(x, y, z, true);
    }
    for (var t : points)
      if (t.x + 3 >= x0 && t.x - 3 <= x1 && t.z + 3 >= z0 && t.z - 3 <= z1) prepare(t);
    if (kind == Kind.COPPER && track.narrow()) {
      // Preserve both straight paths. Each chunk owns only its local curve anchors.
      var axis = s.turn(new net.minecraft.world.phys.Vec3(1, 0, 0));
      for (int start : new int[] {-23, 15})
        for (int lane : new int[] {8, 12}) {
          var a = s.at(start, y, lane);
          var b = s.at(start + 8, y, 20 - lane);
          if (local(start, lane)) MineCurve.connect(world, a, b, axis, axis.reverse(), true);
          if (local(start + 8, 20 - lane)) MineCurve.connect(world, b, a, axis.reverse(), axis, false);
        }
    }
  }

  private boolean clearOfTurnouts(int x) {
    for (Turnout t : points) if (t.dz != 0 && Math.abs(t.x - x) <= 4) return false;
    return true;
  }

  private enum Tunnel {
    MAIN,
    BRANCH,
    SPUR
  }

  private void frame(int x, int z, int radius, Tunnel tunnel) {
    boolean alongX = tunnel == Tunnel.BRANCH;
    boolean spur = tunnel == Tunnel.SPUR;
    var pole = (spur ? POLISHED_BLACKSTONE_BRICKS : brick).defaultBlockState();
    for (int i = -radius; i <= radius; i++) {
      int a = alongX ? x + i : x, b = alongX ? z : z + i;
      if (!local(a, b)) continue;
      boolean end = Math.abs(i) == radius;
      if (end) {
        put(a, y - 1, b, wall);
        for (int h = 0; h < 5; h++) set(a, y + h, b, pole);
      }
      set(a, y + 5, b, pole);
    }
  }

  private void gallery(int a, int b, int z, int width, Tunnel tunnel) {
    boolean main = tunnel == Tunnel.MAIN;
    if (x1 < a || x0 > b || z1 < z - width || z0 > z + width) return;
    // Leave five blocks across each track and four above the rail bed, including under lamps.
    int high = 6;
    clip(a, y - 1, z - width, b, y - 1, z + width, floor);
    clip(a, y, z - width + 1, b, y + high - 1, z + width - 1, AIR);
    for (int x = Math.max(a, x0); x <= Math.min(b, x1); x++) {
      if (x == a || x == b) {
        clip(x, y, z - width, x, y + high, z + width, wall);
        clip(x, y, z - 1, x, y + 1, z + 1, COBBLED_DEEPSLATE);
        continue;
      }
      if (Math.floorMod(x, 6) == 0) {
        frame(x, z, width - 1, tunnel);
        if (Math.floorMod(x, 12) == 0) pendant(x, high - 2, z, 0);
        if (main) {
          for (int f : new int[] {-1, 1}) {
            int k = z + f * (width - 1);
            detail(x, 0, k, kind == Kind.COPPER ? WAXED_EXPOSED_CUT_COPPER : COBBLED_DEEPSLATE);
            detail(x, high - 2, k, kind == Kind.COPPER ? WAXED_CUT_COPPER : STRIPPED_SPRUCE_LOG);
            detail(
                x,
                high - 2,
                k - f,
                steps(
                    kind == Kind.COPPER ? DEEPSLATE_BRICK_STAIRS : SPRUCE_STAIRS,
                    f == 1 ? Direction.SOUTH : Direction.NORTH,
                    true));
            if (x % 18 == 0 && kind == Kind.COPPER) detail(x, 2, k, OCHRE_FROGLIGHT);
            if (x % 24 == 0) detail(x + 1, high - 2, k, COBWEB);
          }
        }
      }
      if (main) {
        for (int f : new int[] {-1, 1}) {
          int k = z + f * (width - 1);
          if (x % 6 != 0)
            detail(x, high - 1, k, kind == Kind.COPPER ? WAXED_WEATHERED_CUT_COPPER : SPRUCE_WOOD);
          if (Math.floorMod(x, 24) == 3
              && clearOfTurnouts(x)
              && Math.abs(x) > (kind == Kind.FLOOD ? 28 : 15)) {
            detail(x, 0, k, BARREL);
            detail(x, 1, k, LANTERN);
          }
          if (Math.floorMod(x, 24) == 4) detail(x, 0, k, COBBLED_DEEPSLATE_SLAB);
          if (x % 4 == 0)
            detail(x, -1, k - f, kind == Kind.COPPER ? DEEPSLATE_TILES : DARK_OAK_PLANKS);
        }
      }
      // Seal liquids and unstable ceilings, but leave windows to natural caverns.
      clip(x, y + high, z - width, x, y + high, z + width, wall);
      for (int k : new int[] {z - width, z + width})
        if (k >= z0 && k <= z1)
          for (int h = y; h < y + high; h++) {
            var old = world.getBlockState(s.at(x, h, k));
            if (sealed || !old.getFluidState().isEmpty() || h == y && old.isAir())
              put(x, h, k, wall);
          }
    }
  }

  private void branch(int x, int dir, int end, boolean wet, int spur, int junction) {
    int start = 10 + dir * (kind == Kind.COPPER ? 4 : 2);

    int lo = Math.min(start, end), hi = Math.max(start, end);
    if (x1 < x - 24 || x0 > x + 24 || z1 < lo - 6 || z0 > hi + 6) return;
    clip(x - 4, y - 1, lo, x + 4, y + 6, hi, wall);
    clip(x - 3, y, lo, x + 3, y + 5, hi, AIR);
    for (int z = Math.max(lo, z0); z <= Math.min(hi, z1); z++) {
      if (z % 7 != 0) {
        for (int f : new int[] {-1, 1}) {
          int n = grain(x, z, f, 17);
          detail(x + f * 4, 1, z, n == 0 ? DEEPSLATE_IRON_ORE : n < 8 ? TUFF : wall);
          if (n == 5) detail(x + f, 4, z, COBWEB);
        }
      }
      if (z % 7 == 0) {
        frame(x, z, 3, Tunnel.BRANCH);
        if (z % 21 == 0 && x - 1 >= x0 && x - 1 <= x1) lamp(x - 1, y + 4, z);
      }
    }
    int entry = 10 + (kind == Kind.COPPER ? 4 : 2) * dir;
    clip(x - 4, y, entry, x + 4, y + 3, entry, AIR);
    clip(x - 4, y - 1, entry, x + 4, y - 1, entry, floor);
    int tip = x + spur;
    gallery(Math.min(x - 3, tip), Math.max(x + 3, tip), junction, 4, Tunnel.SPUR);
    clip(x - 2, y, junction - 4, x + 2, y + 3, junction + 4, AIR);
    clip(x - 2, y - 1, junction - 4, x + 2, y - 1, junction + 4, floor);
    clip(x - 5, y - 2, end - 5, x + 5, y + 6, end + 5, wall);
    clip(x - 4, y, end - 4, x + 4, y + 5, end + 4, AIR);
    clip(x - 2, y, end - dir * 5, x + 2, y + 3, end - dir * 5, AIR);
    if (wet) {
      clip(x - 4, y - 1, end - 4, x + 4, y + 1, end + 4, WATER);
      clip(x - 1, y, end - dir * 4, x + 1, y + 1, end - dir * 4, GLASS);
      clip(x - 1, y + 2, end - dir * 5, x + 1, y + 4, end - dir * 4, AIR);
      clip(x - 1, y, end - dir * 5, x + 1, y, end - dir * 5, STONE_BRICKS);
      clip(x, y + 5, end, x, y + 5, end, SEA_LANTERN);
    } else {
      clip(
          x - 3,
          y,
          end,
          x - 3,
          y + 1,
          end + 2,
          kind == Kind.COPPER ? WAXED_OXIDIZED_COPPER : SPRUCE_PLANKS);
      clip(x + 3, y, end, x + 3, y, end + 1, COBBLED_DEEPSLATE);
      clip(x + 3, y + 1, end, x + 3, y + 1, end, DEEPSLATE_IRON_ORE);
      clip(x - 2, y + 4, end + 2, x - 2, y + 4, end + 2, COBWEB);
    }
    for (int f : new int[] {-1, 1}) {
      int px = x + 3 * f;
      clip(px, y, end + 3, px, y + 5, end + 3, post);
      clip(px, y, end - 3, px, y + 5, end - 3, post);
      crossbeam(px, 5, end - 3, end + 3, STRIPPED_SPRUCE_LOG);
      pendant(px, 4, end, 1);
      if (!wet) {
        detail(x + 4 * f, 0, end + 3, BARREL);
        detail(x + 4 * f, 1, end + 3, COBWEB);
      }
    }
    cache(x + 3, y, end - 2);
    if (MineEquipment.AVAILABLE && !wet) {
      for (int a = -1; a <= 1; a++) {
        equipment(x + a, 0, end + dir * 3, "andesite_casing");
        equipment(
            x + a, 1, end + dir * 3, "mechanical_drill", "facing", dir > 0 ? "north" : "south");
        equipment(x + a, 2, end + dir * 3, "metal_girder", "x", "true");
      }
    }
    if (junction >= z0 && junction <= z1)
      for (int k = 3; k < Math.abs(spur); k++) {
        int a = x + k * Integer.signum(spur);
        if (local(a, junction)) rail(a, y, junction, true);
      }
    if (x >= x0 && x <= x1)
      for (int z = Math.max(lo, z0); z <= Math.min(hi, z1); z++)
        if ((z - start) * dir >= 1 && (end - z) * dir >= (wet ? 6 : 0)) rail(x, y, z, false);
  }

  private static BlockState along(Block block, Direction.Axis axis) {
    return block.defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
  }

  private static BlockState steps(Block block, Direction facing, boolean inverted) {
    return block
        .defaultBlockState()
        .setValue(StairBlock.FACING, facing)
        .setValue(StairBlock.HALF, inverted ? Half.TOP : Half.BOTTOM);
  }

  // Worldgen writes do not run placement shape updates. Explicitly join both sides,
  // even where the next section of a railing belongs to a different chunk.
  private static BlockState run(Block block, boolean eastWest) {
    return block
        .defaultBlockState()
        .setValue(eastWest ? BlockStateProperties.EAST : BlockStateProperties.NORTH, true)
        .setValue(eastWest ? BlockStateProperties.WEST : BlockStateProperties.SOUTH, true);
  }

  private static BlockState verticalFace(Block block, Direction facing) {
    return block
        .defaultBlockState()
        .setValue(TrapDoorBlock.FACING, facing)
        .setValue(TrapDoorBlock.OPEN, true);
  }

  private static BlockState leaf(Block block) {
    return block.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
  }

  // The footprint belongs to the central protochunk. Trim the surrounding canopy
  // before construction, then sweep each later neighbouring feature pass as well.
  private void clearTimber(boolean full) {
    int h = s.top;
    for (int x = full ? -20 : Math.max(-20, x0 - 16); x <= (full ? 20 : Math.min(20, x1 + 16)); x++)
      for (int z = full ? -16 : Math.max(-16, z0 - 16);
          z <= (full ? 22 : Math.min(22, z1 + 16));
          z++) {
        if (z > 11 && Math.abs(x) > 22 - (z - 11) / 2 || z < -10 && Math.abs(x) > 17) continue;
        for (int b = Math.max(52, h - 12); b <= Math.min(319, h + 37); b++) {
          var at = s.at(x, b, z);
          var v = world.getBlockState(at);
          if (v.isAir()) continue;
          boolean trunk =
              v.is(net.minecraft.tags.BlockTags.LOGS)
                  && (full
                      || (Math.abs(x) > 3 || Math.abs(z) > 4 || b > h + 4)
                          && !(v.is(STRIPPED_SPRUCE_LOG)
                              || v.is(STRIPPED_DARK_OAK_LOG)
                              || v.is(SPRUCE_WOOD)
                              || v.is(DARK_OAK_WOOD)
                              || v.is(STRIPPED_OAK_LOG)));
          boolean canopy =
              v.is(net.minecraft.tags.BlockTags.LEAVES)
                  && !v.getOptionalValue(LeavesBlock.PERSISTENT).orElse(false);
          if (trunk
              || canopy
              || v.is(VINE)
              || v.is(COCOA)
              || v.is(BAMBOO)
              || v.is(MANGROVE_ROOTS)
              || v.is(HANGING_ROOTS)
              || v.is(BEE_NEST)) {
            if (v.hasBlockEntity() && !v.is(BEE_NEST)) continue;
            world.setBlock(at, v.getFluidState().createLegacyBlock(), 2);
          }
        }
      }
  }

  private void head() {
    clearTimber(true);
    new Yard().build();
  }

  /** Local Y is height above the loading floor. Front is south. */
  private final class Yard {
    final int h = s.top;
    final Block dark = DARK_OAK_WOOD,
        log = STRIPPED_SPRUCE_LOG,
        rim = WAXED_CUT_COPPER,
        green = WAXED_OXIDIZED_CUT_COPPER,
        iron = POLISHED_DEEPSLATE;

    void b(int x, int t, int z, Block mat) {
      put(x, h + t, z, mat);
    }

    void v(int x, int t, int z, BlockState state) {
      set(x, h + t, z, state);
    }

    void fill(int x, int t, int z, int xx, int tt, int zz, Block mat) {
      box(x, h + t, z, xx, h + tt, zz, mat);
    }

    void cross(int a, int c, int t, int z, Block mat) {
      for (int x = a; x <= c; x++) v(x, t, z, along(mat, Direction.Axis.X));
    }

    void end(int x, int t, int z, Block mat) {
      v(x, t, z, along(mat, Direction.Axis.Z));
    }

    void light(int x, int t, int z, int chain) {
      for (int i = 0; i < chain; i++) b(x, t - i, z, CHAIN);
      lamp(x, h + t - chain, z);
    }

    int rand(int x, int z, int n) {
      return Math.floorMod(hash(s.salt, x, 483, z), n);
    }

    void yard() {
      int west = kind == Kind.FLOOD ? 16 : 14,
          east = kind == Kind.COPPER ? 18 : kind == Kind.PINE ? 17 : 14;
      for (int x = -west; x <= east; x++)
        for (int z = -10; z <= 12; z++) {
          int edge = Math.min(Math.min(x + west, east - x), Math.min(z + 10, 12 - z));
          if (edge < 2 && Math.abs(x) > 8 && Math.abs(z) > 7 && edge < rand(x, z, 3)) continue;
          for (int t = -2; t >= -24; t--) {
            var at = s.at(x, h + t, z);
            if (t < -3 && world.getBlockState(at).isSolidRender(world, at)) break;
            b(x, t, z, t < -4 ? STONE : edge < 2 ? COBBLESTONE : DIRT);
          }
          int n = rand(x, z, 24);
          boolean path =
              Math.abs(x) <= 2 + Math.max(0, z / 5)
                  || z >= 5 && z < 9
                  || Math.abs(x) < 9 && Math.abs(z) < 6;
          Block ground =
              path
                  ? (n < 6 ? GRAVEL : n < 10 ? ROOTED_DIRT : n < 14 ? ANDESITE : COARSE_DIRT)
                  : kind == Kind.COPPER
                      ? (n < 7 ? TUFF : n < 15 ? COARSE_DIRT : GRAVEL)
                      : kind == Kind.FLOOD
                          ? (n < 4 ? MOSS_BLOCK : n < 9 ? ANDESITE : GRASS_BLOCK)
                          : (n < 6 ? PODZOL : n < 13 ? MOSS_BLOCK : GRASS_BLOCK);
          if (Math.abs(x) <= 4 && Math.abs(z) <= 5) ground = floor;
          b(x, -1, z, ground);
          for (int t = 0; t <= Math.min(30, 319 - h); t++) {
            var st = world.getBlockState(s.at(x, h + t, z));
            if (!st.isAir()) b(x, t, z, AIR);
          }
          if (!path && edge <= 3) {
            if (kind == Kind.FLOOD && n > 8) b(x, 0, z, SNOW);
            else if (ground == GRASS_BLOCK || ground == MOSS_BLOCK || ground == PODZOL) {
              if (n < 5) v(x, 0, z, leaf(SPRUCE_LEAVES));
              else if (n % 3 == 1) b(x, 0, z, FERN);
            } else if (n < 4) b(x, 0, z, COBBLESTONE_SLAB);
          }
        }
      // A broken-up perimeter and paired lamp posts mark the way in.
      for (int f : new int[] {-1, 1}) {
        int last = kind == Kind.COPPER && f < 0 ? 8 : 10;
        for (int i = 5; i <= last; i++) {
          int x = i * f;
          if (i == 5 || i == last) {
            b(x, 0, 10, kind == Kind.COPPER ? iron : COBBLESTONE);
            b(x, 1, 10, kind == Kind.COPPER ? rim : log);
            b(x, 2, 10, LANTERN);
          } else v(x, 0, 10, run(kind == Kind.COPPER ? IRON_BARS : SPRUCE_FENCE, true));
        }
        for (int i = 0; i < 4; i++)
          if (rand(f, i, 4) != 0) b(f * (7 + i), 0, 9, i == 0 ? BARREL : COBBLESTONE_SLAB);
      }
    }

    // Abandoned workshops have no rotational source. The Create machines are real
    // blocks that players can reconnect, separate from the independent lift.
    void machine(int x, int t, int z, String id, String... args) {
      var state = MineEquipment.part(id, args);
      if (state != null) v(x, t, z, state);
    }

    void decorateWorks() {
      boolean wet = kind == Kind.FLOOD, mill = kind == Kind.COPPER;
      int c = wet ? -9 : mill ? 13 : 12, front = mill || wet ? 4 : 3;
      int eave = mill ? 6 : 3;
      String casing = wet ? "copper_casing" : mill ? "brass_casing" : "andesite_casing";
      int wheelY = mill ? 20 : wet ? 8 : 16;
      machine(0, wheelY, wet ? 5 : 6, "flywheel", "axis", "z");
      machine(0, wheelY, wet ? 4 : 5, "andesite_encased_shaft", "axis", "z");
      // A visible winding train over the loading door.
      for (int f : new int[] {-1, 1}) {
        for (int t = 0; t <= eave; t++)
          machine(c + 2 * f, t, front + 1, t == 0 || t == 3 || t == eave ? casing : "metal_girder");
        machine(c + f, 4, front + 1, "cogwheel", "axis", "z");
        machine(c + f, 4, front - 1, "shaft", "axis", "z");
        machine(c + f, 4, front, "andesite_encased_shaft", "axis", "z");
        machine(c + f, 4, front - 2, "gearbox", "axis", "y");
      }
      machine(c, 5, front, "brass_encased_shaft", "axis", "z");
      machine(c, 5, front + 1, "large_cogwheel", "axis", "z");
      machine(c, 5, front - 1, "shaft", "axis", "z");
      machine(c, 5, front - 2, "gearbox", "axis", "y");
      for (int j = -1; j <= 1; j++) machine(c + j, 3, front + 1, "metal_girder", "x", "true");
      int side = wet ? -1 : 1;
      int wallX = c + side * (mill || wet ? 4 : 3);
      for (int z = -2; z <= 0; z++)
        for (int t = 1; t <= 2; t++)
          machine(wallX, t, z, wet ? "weathered_iron_window" : "framed_glass");
      for (int z = -3; z <= 1; z++) machine(wallX, 3, z, "metal_girder", "z", "true");
      // Side service bay, different equipment at each mine.
      if (wet) {
        for (int x = 5; x <= 8; x++)
          machine(x, 2, -3, "fluid_pipe", "east", "true", "west", "true");
        machine(9, 2, -3, "fluid_pipe", "west", "true", "down", "true");
        machine(9, 1, -3, "mechanical_pump", "facing", "up");
        machine(9, 0, -3, "fluid_pipe", "up", "true", "down", "true");
        for (int x = -2; x <= 2; x++)
          machine(
              c + x,
              1,
              -4,
              x == 0 ? "mechanical_pump" : "fluid_pipe",
              "facing",
              "east",
              "east",
              "true",
              "west",
              "true");
        for (int i : new int[] {-2, 2}) machine(c + i, 0, -4, "copper_casing");
        machine(c, 1, -3, "red_valve_handle", "facing", "south");
      } else {
        int rear = mill ? -3 : -2;
        for (int x = -2; x <= 2; x++)
          machine(c + x, 3, rear - 1, x == 0 ? "gearbox" : "shaft", "axis", x == 0 ? "y" : "x");
        machine(c, 0, rear, "depot");
        machine(c, 2, rear, "mechanical_press", "facing", "south");
        machine(c, 2, rear - 1, "brass_encased_shaft", "axis", "z");
        for (int t = 0; t <= 2; t++) machine(c + 2, t, rear, t == 1 ? "metal_girder" : casing);
        machine(c + 2, 3, rear, "flywheel", "axis", "z");
        machine(c - 2, 0, rear, casing);
        machine(c - 2, 1, rear, "mechanical_drill", "facing", "south");
      }
      // Gearbox and flywheel flank the lift, clear of the ladder and call buttons.
      int a = wet ? 4 : mill ? 6 : 5;
      for (int f : new int[] {-1, 1}) {
        int x = a * f;
        machine(x, 0, 4, "industrial_iron_block");
        machine(x, 1, 4, casing);
        machine(x, 2, 4, "gearbox", "axis", "y");
        machine(x, 2, 5, f < 0 ? "flywheel" : "large_cogwheel", "axis", "z");
        machine(x, 3, 4, casing);
        machine(x, 2, 3, "shaft", "axis", "z");
      }
    }

    void siding() {
      boolean ns = kind == Kind.COPPER;
      int lo = ns ? -9 : kind == Kind.PINE ? -10 : -13;
      int hi = ns ? 8 : kind == Kind.PINE ? 13 : 12;
      // Leave an extension pad beyond both ends, with three-wide, four-high clearance.
      for (int u = lo - 2; u <= hi + 2; u++) {
        for (int v = -1; v <= 1; v++) {
          int x = ns ? -11 + v : u, z = ns ? u : 7 + v;
          fill(x, 0, z, x, 3, z, AIR);
          if (ns || u < lo || u > hi || v != 0)
            b(x, -1, z, ns ? ANDESITE : kind == Kind.FLOOD ? DARK_OAK_PLANKS : COARSE_DIRT);
          if (v == 0 && u >= lo && u <= hi) rail(x, h, z, !ns);
        }
      }
    }

    void build() {
      yard();
      switch (kind) {
        case PINE -> timber();
        case COPPER -> foundry();
        case FLOOD -> pumps();
      }
      if (MineEquipment.AVAILABLE) decorateWorks();
      siding();
      // The drop and ladder are guarded on three sides. The call panel faces the approach.
      int a = kind.rx, b = kind.rz;
      Block fence = kind == Kind.COPPER ? IRON_BARS : SPRUCE_FENCE;
      for (int x = -a; x <= a; x++)
        for (int z = -b; z <= b; z++) {
          if (Math.abs(x) < a && Math.abs(z) < b) continue;
          if (z == b && Math.abs(x) <= 2) continue;
          if (!world.getBlockState(s.at(x, h, z)).isAir()) continue;
          if (Math.abs(x) == a && Math.abs(z) == b) b(x, 0, z, kind == Kind.COPPER ? iron : log);
          else v(x, 0, z, run(fence, Math.abs(z) == b));
        }
    }

    // Two layer spoked wheel in front of the top beam, with a projecting axle.
    void wheel(int cy, int z, int r, boolean metal) {
      Block tire = metal ? rim : dark, spoke = metal ? WAXED_EXPOSED_CUT_COPPER : log;
      for (int i = -r; i <= r; i++)
        for (int j = -r; j <= r; j++) {
          double d = Math.hypot(i, j);
          if (d > r + .41) continue;
          if (d >= r - .72) {
            b(i, cy + j, z - 1, metal ? iron : SPRUCE_WOOD);
            b(i, cy + j, z, tire);
            if (i == 0 || j == 0 || Math.abs(i) == Math.abs(j))
              b(i, cy + j, z, metal ? WAXED_CHISELED_COPPER : STRIPPED_DARK_OAK_LOG);
          } else if (i == 0 || j == 0 || Math.abs(i) == Math.abs(j)) {
            if (metal) b(i, cy + j, z, spoke);
            else v(i, cy + j, z, along(spoke, j == 0 ? Direction.Axis.X : Direction.Axis.Y));
          }
        }
      fill(0, cy, -3, 0, cy, z, metal ? iron : dark);
      if (r > 3)
        for (int i : new int[] {-1, 1}) {
          b(i, cy, z, metal ? WAXED_CHISELED_COPPER : STRIPPED_DARK_OAK_LOG);
          b(0, cy + i, z, metal ? WAXED_CHISELED_COPPER : STRIPPED_DARK_OAK_LOG);
        }
      if (metal) b(0, cy, z + 1, CHISELED_DEEPSLATE);
      else end(0, cy, z + 1, STRIPPED_OAK_LOG);
      for (int i : new int[] {-2, 2}) fill(i, 0, 0, i, cy - 1, 0, CHAIN);
    }

    void timber() {
      // Three-block deep paired legs taper inwards under the wheel bearings.
      for (int f : new int[] {-1, 1}) {
        for (int side : new int[] {-3, 3}) {
          for (int t = 0; t <= 15; t++) {
            int a = 7 - t / 3;
            for (int j = 0; j <= 1; j++) b(f * (a + j), t, side, t == 0 ? COBBLED_DEEPSLATE : dark);
            b(f * a, t, side + 1, log);
            if (t % 3 == 2 && t < 14)
              v(
                  f * (a + 1),
                  t + 1,
                  side + 1,
                  steps(SPRUCE_STAIRS, f == 1 ? Direction.WEST : Direction.EAST, false));
          }
          for (int j = 0; j < 4; j++) b((3 + j) * f, 5 + j, side, STRIPPED_DARK_OAK_LOG);
        }
        for (int t : new int[] {1, 7, 13}) {
          int x = f * (7 - t / 3);
          for (int z = -4; z <= 4; z++) end(x, t, z, SPRUCE_WOOD);
          end(x, t, 5, STRIPPED_OAK_LOG);
        }
        fill(f * 3, 0, -2, f * 3, 7, -2, log);
        fill(f * 3, 0, 2, f * 3, 7, 2, log);
      }
      for (int z : new int[] {-3, 3})
        for (int t : new int[] {7, 13, 16}) {
          int w = 7 - t / 3 + 1;
          cross(-w, w, t, z, SPRUCE_WOOD);
          cross(-w, w, t, z + 1, log);
          for (int f : new int[] {-1, 1}) end(f * w, t, z + 2, STRIPPED_OAK_LOG);
        }
      for (int f : new int[] {-1, 1}) {
        light(4 * f, 6, 4, 2);
        for (int i = 0; i < 4; i++) b(f * (2 + i), 11 - i, 2, SPRUCE_WOOD);
        b(f * 3, 12, 4, COBWEB);
      }
      wheel(16, 5, 4, false);
      house(12, -1, 3, 4, 4, SPRUCE_PLANKS, false);
      for (int x = -10; x <= 13; x++) {
        b(x, -1, 7, rand(x, 6, 4) == 0 ? SPRUCE_PLANKS : COARSE_DIRT);
      }
      for (int x : new int[] {-9, -8, -7, -6}) {
        b(x, 0, 5, BARREL);
        if (x <= -8) b(x, 1, 5, BARREL);
      }
      b(-7, 1, 5, LANTERN);
      for (int i = 0; i < 5; i++) {
        v(-10, 0, i - 2, along(STRIPPED_DARK_OAK_LOG, Direction.Axis.Z));
        v(-11, 0, i - 2, along(log, Direction.Axis.Z));
        v(-10, 1, i - 2, along(log, Direction.Axis.Z));
      }
      for (int i = 0; i < 7; i++) if (i != 3) v(-8 - i % 2, 0, i - 4, leaf(SPRUCE_LEAVES));
    }

    void foundry() {
      // Twin masonry shear legs with stepped shoulders, copper straps and inspection decks.
      for (int f : new int[] {-1, 1}) {
        for (int t = 0; t <= 23; t++) {
          int w = 8 - Math.min(3, t / 5);
          for (int z : new int[] {-3, 3}) {
            for (int j = 0; j < 3; j++) b(f * (w - j), t, z, j == 1 ? DEEPSLATE_BRICKS : iron);
            fill(f * (w - 1), t, z - 1, f * (w - 1), t, z + 1, DEEPSLATE_TILES);
            b(f * (w - 2), t, z + 1, t % 5 == 1 ? WAXED_CHISELED_COPPER : green);
            if (t % 5 == 0)
              for (int j = -1; j <= 2; j++)
                b(f * (w - j), t, z + 1, j == 1 ? rim : WAXED_EXPOSED_CUT_COPPER);
            if (t % 5 == 4 && t < 15)
              v(
                  f * w,
                  t + 1,
                  z,
                  steps(
                      POLISHED_DEEPSLATE_STAIRS, f == 1 ? Direction.WEST : Direction.EAST, false));
          }
          if (t % 5 == 0 || t == 23)
            for (int z = -4; z <= 4; z++) b(f * w, t, z, t == 23 ? green : iron);
          if (t > 2 && t < 20) b(f * (w - 1), t, Math.floorMod(t, 6) - 3, rim);
        }
        for (int z : new int[] {-3, 3}) {
          b(f * 5, 24, z, CHISELED_DEEPSLATE);
          fill(f * 6, 23, z - 1, f * 6, 24, z + 1, green);
          b(f * 6, 25, z, LANTERN);
        }
      }
      for (int t : new int[] {7, 14}) {
        fill(-6, t, 2, 6, t, 4, iron);
        for (int x = -6; x <= 6; x++) {
          b(x, t, 5, x % 3 == 0 ? WAXED_CHISELED_COPPER : rim);
          if (x % 3 == 0) b(x, t + 1, 5, green);
          else v(x, t + 1, 5, run(IRON_BARS, true));
        }
        for (int f : new int[] {-1, 1}) {
          light(3 * f, t - 1, 5, 1);
          b(f * 4, t - 1, 4, WAXED_EXPOSED_CUT_COPPER);
        }
      }
      for (int f : new int[] {-1, 1}) {
        fill(f * 3, 0, 1, f * 3, 6, 3, DEEPSLATE_BRICKS);
        fill(f * 3, 0, 4, f * 3, 5, 4, iron);
        for (int t : new int[] {0, 4, 6}) b(f * 3, t, 4, rim);
      }
      fill(-5, 19, 1, 5, 19, 3, iron);
      wheel(20, 5, 5, true);
      house(13, -1, 4, 5, 7, BRICKS, false);
      // Square flue, open top, projecting cap and a patched steam main.
      for (int j = 0; j < 17; j++)
        for (int x = 13; x <= 15; x++)
          for (int z = -6; z <= -4; z++)
            b(x, j, z, (x == 14 && z == -5) ? AIR : j == 15 || j == 10 ? MUD_BRICKS : BRICKS);
      for (int x = 12; x <= 16; x++)
        for (int z = -7; z <= -3; z++)
          if (x == 12 || x == 16 || z == -7 || z == -3) b(x, 16, z, BRICK_SLAB);

      for (int x = 6; x <= 14; x++) b(x, 5, -1, x % 3 == 0 ? rim : green);
      for (int z = -2; z <= 3; z++) b(-8, 0, z, z % 2 == 0 ? WAXED_EXPOSED_COPPER : BARREL);
      fill(9, 0, 6, 11, 0, 6, BARREL);
      b(10, 1, 6, LANTERN);
    }

    void pumps() {
      house(-9, -1, 4, 5, 4, MOSSY_STONE_BRICKS, true);
      for (int f : new int[] {-1, 1}) {
        for (int z : new int[] {-4, 3}) {
          fill(f * 4, 0, z, f * 4, 11, z, STONE_BRICKS);
          fill(f * 5, 0, z, f * 5, 8, z, wall);
          fill(f * 3, 0, z, f * 3, 11, z, dark);
          for (int t : new int[] {0, 4, 9}) b(4 * f, t, z, CHISELED_STONE_BRICKS);
        }
        for (int z = -4; z <= 3; z++) {
          b(f * 4, 6, z, log);
          b(f * 4, 10, z, dark);
          if (z < 3)
            for (int t = 1; t < 6; t++) b(f * 4, t, z, z == -1 ? CYAN_STAINED_GLASS : STONE_BRICKS);
        }
        light(3 * f, 4, 4, 1);
        b(3 * f, 5, 4, log);
      }
      for (int t : new int[] {5, 11}) {
        cross(-4, 4, t, 3, log);
        cross(-4, 4, t, 2, dark);
      }
      for (int x = -5; x <= 5; x++)
        for (int z = -5; z <= 5; z++) {
          int t = 14 - (x + 5) / 2;
          b(x, t, z, z == 5 ? SPRUCE_WOOD : DEEPSLATE_TILES);
          b(x, t + 1, z, SNOW);
          if (x % 2 == 0 && x < 5) b(x, t - 1, z, log);
        }
      wheel(8, 4, 3, false);
      for (int x = 6; x <= 13; x++)
        for (int z = -5; z <= 6; z++) {
          int edge = Math.min(Math.min(x - 6, 13 - x), Math.min(z + 5, 6 - z));
          if (edge == 0 && rand(x, z, 3) == 0) continue;
          b(x, -2, z, BLUE_ICE);
          b(x, -1, z, edge == 0 || rand(x, z, 6) < 2 ? PACKED_ICE : WATER);
          if (edge == 0 && rand(x, z, 3) == 2) b(x, 0, z, SNOW);
        }
      for (int z = -7; z <= 3; z++) {
        int ht = 1 + rand(z, 3, 4);
        fill(13, 0, z, 13, ht, z, PACKED_ICE);
        b(13, ht + 1, z, SNOW);
        if (z % 2 == 0) b(12, 0, z, BLUE_ICE);
      }
      fill(5, 2, -3, 9, 2, -3, green);
      fill(9, 0, -3, 9, 2, -3, WAXED_WEATHERED_COPPER);
      b(8, 2, -3, rim);
      b(-5, 0, 5, BARREL);
      for (int x = -13; x <= 12; x++) {
        b(x, -1, 7, x % 4 == 0 ? STRIPPED_DARK_OAK_LOG : DARK_OAK_PLANKS);
      }
    }

    // A working side building with boarded window bays and a gabled roof.
    void house(int cx, int cz, int w, int d, int tall, Block material, boolean snow) {
      boolean mill = material == BRICKS;
      int front = cz + d;
      Block stud = mill ? MUD_BRICKS : dark,
          roof = mill ? DEEPSLATE_TILES : snow ? SPRUCE_WOOD : DARK_OAK_PLANKS;
      fill(cx - w, -1, cz - d, cx + w, -1, front, COBBLED_DEEPSLATE);
      for (int x = -w; x <= w; x++)
        for (int z = -d; z <= d; z++) {
          if (Math.abs(x) < w && Math.abs(z) < d) {
            b(cx + x, -1, cz + z, SPRUCE_PLANKS);
            continue;
          }
          boolean corner = Math.abs(x) == w && Math.abs(z) == d;
          for (int t = 0; t < tall; t++) {
            Block m = corner || t == tall - 1 ? stud : t == 0 ? COBBLESTONE : material;
            if (snow && !corner && rand(x + t, z, 4) == 0) m = STONE_BRICKS;
            if (z == d && Math.abs(x) <= 1 && t < 3) m = AIR;
            else if (!corner
                && t >= 1
                && t <= (mill ? 4 : 2)
                && (Math.abs(z) == d && Math.abs(x) == w - 1
                    || Math.abs(x) == w && Math.abs(z) <= 1)) m = GRAY_STAINED_GLASS;
            b(cx + x, t, cz + z, m);
          }
        }
      for (int x = -w - 1; x <= w + 1; x++) {
        int rise = w + 1 - Math.abs(x);
        for (int z = -d - 1; z <= d + 1; z++) {
          if (Math.abs(z) <= d && rise > 0 && (Math.abs(z) == d || Math.abs(x) == w))
            fill(
                cx + x,
                tall,
                cz + z,
                cx + x,
                tall + rise - 1,
                cz + z,
                Math.abs(x) == w ? stud : material);
          if (x < 0 && z < 0 && z >= -2 && x == -2 && !snow) continue;
          if (x == 0) b(cx + x, tall + rise, cz + z, roof);
          else
            v(
                cx + x,
                tall + rise,
                cz + z,
                steps(
                    mill ? DEEPSLATE_TILE_STAIRS : snow ? SPRUCE_STAIRS : DARK_OAK_STAIRS,
                    x < 0 ? Direction.EAST : Direction.WEST,
                    false));
          if (Math.abs(z) == d + 1 && rise > 0) b(cx + x, tall + rise - 1, cz + z, stud);
          if (snow) {
            b(cx + x, tall + rise, cz + z, roof);
            b(cx + x, tall + rise + 1, cz + z, SNOW);
          }
        }
      }
      cross(cx - w, cx + w, tall - 1, front + 1, mill ? STRIPPED_DARK_OAK_LOG : log);
      for (int f : new int[] {-1, 1}) {
        b(cx + f * (w - 1), 2, front - 1, OCHRE_FROGLIGHT);
        fill(cx + f * 2, 0, front + 1, cx + f * 2, 3, front + 1, stud);
        b(cx + f * 2, 4, front + 1, mill ? BRICK_SLAB : SPRUCE_SLAB);
        b(cx + f * (w - 1), 0, front + 1, STONE_BRICK_SLAB);
      }
      cross(cx - 2, cx + 2, 3, front + 1, log);
      b(cx, tall + 1, front - 1, OCHRE_FROGLIGHT);
      b(cx, tall + 1, front, ORANGE_STAINED_GLASS);
      light(cx, 2, front + 1, 0);
      b(cx - 1, 0, cz - d + 1, CRAFTING_TABLE);
      b(cx + 1, 0, cz - d + 1, FURNACE);
      b(cx, 1, cz - d + 1, COBWEB);
      b(cx - 1, 0, cz + 1, BARREL);
      b(cx - 1, 1, cz + 1, LANTERN);
      b(cx + (snow ? 3 : 2), 0, front + (snow ? 1 : 2), BARREL);
      b(cx + (snow ? 3 : 2), 1, front + (snow ? 1 : 2), LANTERN);
    }
  }

  private boolean local(int x, int z) {
    return x >= x0 && x <= x1 && z >= z0 && z <= z1;
  }

  private void detail(int x, int t, int z, BlockState state) {
    if (local(x, z)) set(x, y + t, z, state);
  }

  private void detail(int x, int t, int z, Block block) {
    if (local(x, z)) put(x, y + t, z, block);
  }

  private int grain(int x, int t, int z, int max) {
    return Math.floorMod(hash(s.salt, x, t, z), max);
  }

  private void pendant(int x, int t, int z, int links) {
    if (!local(x, z)) return;
    for (int i = 0; i < links; i++) put(x, y + t - i, z, CHAIN);
    lamp(x, y + t - links, z);
  }

  private void crossbeam(int x, int t, int a, int b, Block block) {
    for (int z = a; z <= b; z++) detail(x, t, z, along(block, Direction.Axis.Z));
  }

  private void cistern() {
    // Carve two flooded chambers from a solid shell. Keep the approaches open
    // before building piers, braces and handrails so none are cut away later.
    if (z1 < -2 || z0 > 23 || x1 < -28 || x0 > 28) return;
    Block[] stone = {
      DEEPSLATE, TUFF, COBBLED_DEEPSLATE, DEEPSLATE, TUFF, STONE, ANDESITE, DEEPSLATE
    };
    for (int x = Math.max(x0, -28); x <= Math.min(x1, 28); x++)
      for (int z = Math.max(z0, -2); z <= Math.min(z1, 23); z++) {
        int ax = Math.abs(x), az = Math.abs(z - 10);
        if (ax < 8) continue;
        int edge = Math.min(Math.min(ax - 8, 28 - ax), Math.min(z + 2, 23 - z));
        int rough = grain(x >> 1, 13, z >> 1, 3);
        int cut = Math.min(3, Math.max(0, 3 - edge));
        int ceiling = Math.min(11, 11 - (az * az) / 26 - rough - cut);
        int bed = -8 + cut + grain(x >> 1, 23, z >> 1, 2);
        for (int t = -9; t <= 12; t++) {
          int tooth = grain(x >> 1, t >> 2, z >> 1, 3);
          boolean solid = t >= ceiling || t <= bed || edge <= tooth;
          if (az <= 3 && t >= -1 && t <= 5) solid = false;
          Block mat =
              solid ? stone[grain(x >> 1, t >> 1, z >> 1, stone.length)] : t <= -4 ? WATER : AIR;
          if (solid && edge > 0 && t == bed && grain(x, t, z, 8) == 0) mat = SEA_LANTERN;
          if (solid && t >= -5 && t <= -2 && grain(x, t, z, 8) == 1) mat = MOSS_BLOCK;
          if (solid && t < 0 && edge < 4 && rough == 0) mat = BLUE_ICE;
          detail(x, t, z, mat);
        }
        if (edge >= 3 && az >= 4) {
          if (grain(x, 555, z, 8) == 2) {
            int n = 1 + grain(x, 602, z, 3);
            for (int k = 1; k <= n; k++)
              detail(
                  x,
                  ceiling - k,
                  z,
                  POINTED_DRIPSTONE
                      .defaultBlockState()
                      .setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN)
                      .setValue(
                          PointedDripstoneBlock.THICKNESS,
                          k == n
                              ? DripstoneThickness.TIP
                              : k == n - 1 ? DripstoneThickness.FRUSTUM : DripstoneThickness.BASE));
          }
          if (rough == 0 && grain(x >> 1, 123, z >> 1, 5) == 0) {
            int n = grain(x, 710, z, 4);
            for (int t = bed; t <= -3 + n; t++)
              detail(x, t, z, t == -3 + n ? PACKED_ICE : BLUE_ICE);
            detail(x, bed + 1, z, SEA_LANTERN);
          }
        }
        if (az <= 3) {
          detail(
              x,
              -1,
              z,
              az == 3
                  ? along(STRIPPED_DARK_OAK_LOG, Direction.Axis.X)
                  : SPRUCE_PLANKS.defaultBlockState());
          for (int t = 0; t <= 4; t++) detail(x, t, z, AIR);
        }
      }
    for (int f : new int[] {-1, 1}) {
      for (int i = 10; i <= 27; i++) {
        int x = f * i;
        boolean pier = i == 10 || i == 11 || i == 17 || i == 23 || i == 27;
        boolean access = i >= 16 && i <= 18;
        for (int z : new int[] {7, 13}) {
          boolean gap = access && z == 13;
          if (pier) {
            clip(x, y - 9, z, x, y - 2, z, STRIPPED_SPRUCE_LOG);
            detail(x, -6, z, SEA_LANTERN);
            detail(x, -3, z, DARK_OAK_WOOD);
            for (int j : new int[] {-1, 1}) {
              detail(
                  x + j,
                  -2,
                  z,
                  steps(DARK_OAK_STAIRS, j == 1 ? Direction.WEST : Direction.EAST, true));
              detail(
                  x + j,
                  -3,
                  z,
                  steps(SPRUCE_STAIRS, j == 1 ? Direction.WEST : Direction.EAST, true));
            }
          }
          if (gap) continue;
          if (pier || z == 13 && (i == 15 || i == 19)) {
            detail(x, 0, z, STRIPPED_SPRUCE_LOG);
            if (z == 7 || i == 11 || i == 23) detail(x, 1, z, LANTERN);
          } else detail(x, 0, z, run(DARK_OAK_FENCE, true));
        }
        if (pier) crossbeam(x, -2, 7, 13, DARK_OAK_LOG);
      }
      // Dry refuge with a tiny timber gable and a lit loading window.
      int c = f * 17;
      clip(c - 4, y - 1, 15, c + 4, y - 1, 20, SPRUCE_PLANKS);
      clip(c - 3, y - 1, 13, c + 3, y - 1, 14, DARK_OAK_PLANKS);
      clip(c - 4, y, 13, c + 4, y + 5, 19, AIR);
      for (int dx = -4; dx <= 4; dx++) {
        int x = c + dx;
        if (Math.abs(dx) >= 2 && Math.abs(dx) <= 3)
          detail(
              x,
              0,
              13,
              Math.abs(dx) == 2
                  ? STRIPPED_SPRUCE_LOG.defaultBlockState()
                  : run(DARK_OAK_FENCE, true));
        if (Math.abs(dx) == 4) {
          detail(x, 0, 13, DARK_OAK_LOG);
          detail(x, 1, 13, LANTERN);
        }
        int roof = 7 - Math.abs(dx);
        if (Math.abs(dx) <= 3) {
          for (int z = 15; z <= 19; z++)
            for (int t = 0; t < roof; t++) {
              if (z != 15 && z != 19 && Math.abs(dx) != 3) continue;
              Block b = Math.abs(dx) == 3 ? DARK_OAK_LOG : SPRUCE_PLANKS;
              if (z == 15 && dx == 0 && t <= 2) b = AIR;
              if (z == 15 && Math.abs(dx) == 2 && t == 1) b = ORANGE_STAINED_GLASS;
              detail(x, t, z, b);
            }
          if (Math.abs(dx) == 3) {
            for (int z : new int[] {15, 19}) clip(x, y - 8, z, x, y - 2, z, DARK_OAK_LOG);
          }
          detail(x, 3, 14, along(STRIPPED_SPRUCE_LOG, Direction.Axis.X));
          if (Math.abs(dx) == 2) detail(x, 1, 16, OCHRE_FROGLIGHT);
        }
        for (int z = 14; z <= 20; z++) {
          if (dx == 0) detail(x, roof, z, DARK_OAK_SLAB);
          else
            detail(
                x,
                roof,
                z,
                steps(DARK_OAK_STAIRS, dx < 0 ? Direction.EAST : Direction.WEST, false));
          if (Math.abs(dx) < 4) detail(x, roof - 1, z, SPRUCE_WOOD);
        }
      }
      detail(c - 1, 0, 14, BARREL);
      detail(c - 1, 1, 14, LANTERN);
      detail(c + 2, 0, 14, CRAFTING_TABLE);
      detail(c, 0, 18, BARREL);
      // Railings at the sides of the access deck, spanning from the bridge posts.
      for (int dx : new int[] {-3, 3}) {
        detail(c + dx, 0, 13, DARK_OAK_LOG);
        detail(c + dx, 0, 14, DARK_OAK_LOG);
      }
      // The wet wall has a ledge lit through blue glass below the waterline.
      for (int i = 12; i < 25; i++) {
        int x = i * f;
        int sill = grain(x, 12, 3, 3) - 3;
        clip(x, y - 7, 1, x, y + sill, 2, PACKED_ICE);
        detail(x, -4, 2, SEA_LANTERN);
        if (i == 16 || i == 22) {
          clip(x, y - 3, 3, x, y + 5, 3, WATER);
          detail(x, 6, 3, BLUE_ICE);
        }
      }
    }
  }

  private void equipment(int x, int offset, int z, String id, String... args) {
    if (!local(x, z)) return;
    var state = MineEquipment.part(id, args);
    if (state != null) detail(x, offset, z, state);
  }

  // One air block between matching interfaces. Create handles the handshake,
  // carriage inventory, backpressure and disconnect, with gravity driving the chutes.
  private void freightBay(int x, boolean unload) {
    int z = kind == Kind.COPPER ? 5 : 7;
    int bin = unload ? 0 : 4;
    equipment(x, 2, z, "portable_storage_interface", "facing", "south");
    equipment(x, unload ? 1 : 3, z, "chute", "facing", "down");
    equipment(x, bin, z, "item_vault", "axis", "x");
    // Recess the output to the side so even the locomotive's outside
    // ladders pass through the full five-block loading gauge.
    equipment(unload ? x + 1 : x, bin, unload ? z : z + 1,
        "andesite_funnel", "facing", unload ? "east" : "south",
        "extracting", Boolean.toString(unload));
    detail(x, 2, z + 1, AIR);
    if (unload) {
      equipment(x + 1, -1, z, "depot");
      detail(x, 3, z, OCHRE_FROGLIGHT);
    } else {
      equipment(x, 0, z, "industrial_iron_block");
      detail(x, 1, z, OCHRE_FROGLIGHT);
    }
    for (int i : new int[] {-1, 1})
      detail(x + i, -1, z + 1, unload ? WAXED_OXIDIZED_CUT_COPPER : WAXED_CUT_COPPER);
  }

  private void machineShop(int half) {
    if (!MineEquipment.AVAILABLE) return;
    boolean wet = kind == Kind.FLOOD, mill = kind == Kind.COPPER;
    String casing = wet ? "copper_casing" : mill ? "brass_casing" : "andesite_casing";
    for (int f : new int[] {-1, 1}) {
      int x = f * (half - 3);
      if (track.narrow()) {
        // Close the old decorative machine alcove behind the working freight gear.
        clip(x - 1, y, 4, x + 1, y + 4, 4, wall);
        for (int j = -1; j <= 1; j++) detail(x + j, 3, 4, mill
            ? WAXED_CUT_COPPER : STRIPPED_SPRUCE_LOG);
        continue;
      }
      equipment(x, 0, 4, casing);
      equipment(x, 1, 4, wet ? "mechanical_pump" : "mechanical_drill", "facing", "south");
      equipment(x, 1, 3, "andesite_encased_shaft", "axis", "z");
      equipment(x, 1, 2, "gearbox", "axis", "y");
      equipment(x, 2, 4, "metal_girder", "x", "true");
      for (int n : new int[] {-1, 1}) {
        equipment(x + n, 2, 4, "metal_girder", "x", "true");
        equipment(x + n, 3, 4, casing);
      }
      equipment(x, 3, 4, "flywheel", "axis", "z");
    }
    // Framed machine bank opposite the boarding gate.
    int bank = mill ? 15 : 14;
    for (int x = -2; x <= 2; x++) {
      equipment(x, 0, bank, x % 2 == 0 ? casing : "industrial_iron_block");
      equipment(x, 1, bank + 1, casing);
      equipment(x, 3, bank, "metal_girder", "x", "true");
    }
    if (wet) {
      for (int x = -2; x <= 2; x++)
        equipment(
            x,
            1,
            14,
            x == 0 ? "mechanical_pump" : "fluid_pipe",
            "facing",
            "east",
            "east",
            "true",
            "west",
            "true");
      equipment(0, 2, bank, "red_valve_handle", "facing", "up");
    } else {
      for (int i : new int[] {-2, 2}) {
        equipment(i, 1, bank, "metal_girder");
        equipment(i, 2, bank, "metal_girder");
        equipment(i, 3, bank, "metal_girder", "x", "true", "bottom", "true");
      }
      equipment(0, 1, bank, "large_cogwheel", "axis", "z");
      equipment(0, 1, bank + 1, "brass_encased_shaft", "axis", "z");
      for (int f : new int[] {-1, 1}) {
        equipment(f, 2, bank, "cogwheel", "axis", "z");
        equipment(f, 2, bank + 1, "andesite_encased_shaft", "axis", "z");
      }
    }
  }

  private void station(int half, int roof) {
    boolean industrial = kind == Kind.COPPER;
    int rear = industrial ? 15 : 14;
    Block pier =
        industrial
            ? POLISHED_DEEPSLATE
            : kind == Kind.PINE ? STRIPPED_SPRUCE_LOG : STRIPPED_DARK_OAK_LOG;
    Block band = industrial ? WAXED_CUT_COPPER : kind == Kind.PINE ? DARK_OAK_WOOD : STONE_BRICKS;
    Block stair =
        industrial ? DEEPSLATE_BRICK_STAIRS : kind == Kind.PINE ? SPRUCE_STAIRS : DARK_OAK_STAIRS;
    for (int x = Math.max(-half + 1, x0); x <= Math.min(half - 1, x1); x++) {
      for (int z = -5; z <= rear; z++) {
        int n = grain(x, 13, z, 30);
        boolean onTrack = industrial ? z == 8 || z == 12 : z == 10;
        Block m =
            onTrack
                ? (industrial ? DEEPSLATE_TILES : DARK_OAK_PLANKS)
                : n < 4 ? (industrial ? TUFF_BRICKS : COBBLED_DEEPSLATE) : floor;
        if (industrial && (z == 6 || z == rear || z == 10) && x % 3 == 0)
          m = WAXED_EXPOSED_CUT_COPPER;
        detail(x, -1, z, m);
        if (z >= 5) {
          int u = Math.min(z - 5, rear - z);
          int rise = industrial ? Math.max(0, 3 - u) : Math.max(0, 2 - u);
          for (int dy = 0; dy < rise; dy++)
            detail(x, roof - 1 - dy, z, industrial ? DEEPSLATE_TILES : SPRUCE_PLANKS);
          if (rise > 0)
            detail(
                x,
                roof - rise - 1,
                z,
                steps(stair, z < 10 ? Direction.NORTH : Direction.SOUTH, true));
        }
      }
      for (int t = 0; t < roof; t++) {
        Block mat = grain(x, t, 15, 5) == 0 ? CRACKED_DEEPSLATE_BRICKS : wall;
        if (t == 0 || t == roof - 3) mat = band;
        detail(x, t, rear + 1, mat);
      }
      if (x % 5 == 0) {
        detail(x, 2, rear + 1, OCHRE_FROGLIGHT);
        detail(
            x,
            2,
            rear,
            verticalFace(
                industrial ? WAXED_WEATHERED_COPPER_TRAPDOOR : SPRUCE_TRAPDOOR, Direction.SOUTH));
      }
    }
    for (int x : new int[] {-half + 1, -half + 6, half - 6, half - 1}) {
      for (int z : new int[] {5, rear}) {
        clip(x, y, z, x, y + roof - 1, z, pier);
        for (int t : new int[] {0, roof - 3}) detail(x, t, z, band);
        if (industrial) detail(x, 1, z, CHISELED_DEEPSLATE);
        int dir = z == 5 ? 1 : -1;
        detail(
            x, roof - 3, z + dir, steps(stair, dir > 0 ? Direction.NORTH : Direction.SOUTH, true));
        if (!industrial) detail(x, roof - 2, z + dir, along(pier, Direction.Axis.Z));
      }
      if (industrial) {
        clip(x, y + roof - 1, 5, x, y + roof - 1, rear, POLISHED_DEEPSLATE);
        for (int z : new int[] {7, 13}) {
          detail(x, roof - 2, z, band);
          pendant(x, roof - 3, z, 2);
        }
      } else {
        crossbeam(x, roof - 1, 5, 14, STRIPPED_DARK_OAK_LOG);
        pendant(x, roof - 2, 10, 1);
        detail(x, roof - 2, 6, along(STRIPPED_OAK_LOG, Direction.Axis.X));
        detail(x, roof - 2, 13, along(STRIPPED_OAK_LOG, Direction.Axis.X));
      }
    }
    // Span both Copper Crown lines without a center pier inside the clearance.
    for (int f : new int[] {-1, 1}) {
      int x = f * half;
      for (int z : industrial ? new int[] {5, 15} : new int[] {7, 13}) {
        clip(x, y, z, x, y + 5, z, pier);
        detail(x, 0, z, band);
        detail(x, 4, z, band);
        if (industrial) detail(x, 2, z, CHISELED_DEEPSLATE);
        for (int d : new int[] {-1, 1}) {
          if (z + d < 5 || z + d > 15) continue;
          detail(x, 4, z + d, steps(stair, d == 1 ? Direction.NORTH : Direction.SOUTH, true));
          detail(x, 5, z + d, pier);
        }
        detail(x - f, 2, z, LANTERN);
        detail(x - f, 1, z, band);
      }
      int xx = f * (half - 3);
      int goods = industrial ? 15 : 13;
      for (int j = -1; j <= 1; j++) {
        detail(
            xx + j,
            0,
            goods,
            j == 0 ? BARREL : kind == Kind.COPPER ? WAXED_WEATHERED_COPPER : SPRUCE_PLANKS);
        if (!track.narrow()) detail(xx + j, 0, 4, j == 0 ? CRAFTING_TABLE : BARREL);
      }
      detail(xx, 1, goods, BARREL);
      detail(xx - 1, 1, goods, LANTERN);
      if (!track.narrow()) detail(xx + 1, 1, 4, LANTERN);
      detail(xx, 2, goods, COBWEB);
      for (int z = -3; z <= 2; z++) {
        detail(f * (half - 1), 3, z, industrial ? WAXED_WEATHERED_CUT_COPPER : DARK_OAK_WOOD);
        if (z % 3 == 0) pendant(f * (half - 1), 2, z, 1);
      }
      if (industrial) {
        int px = f * 5;
        clip(px, y + 5, 10, px, y + roof - 1, 10, DEEPSLATE_BRICKS);
        detail(px, 4, 10, OCHRE_FROGLIGHT);
        for (int d : new int[] {-1, 1}) {
          detail(px, 5, 10 + d, steps(stair, d == 1 ? Direction.NORTH : Direction.SOUTH, true));
          detail(px, 6, 10 + d, POLISHED_DEEPSLATE);
          detail(px, 6, 10 + 2 * d, steps(stair, d == 1 ? Direction.NORTH : Direction.SOUTH, true));
        }
      }
    }
    for (int z : new int[] {6, 13})
      for (int x = -half + 1; x < half; x++)
        if (x % 5 != 0) detail(x, roof - 1, z, industrial ? WAXED_EXPOSED_CUT_COPPER : SPRUCE_WOOD);
    clip(-half + 1, y + 3, -5, half - 1, y + 3, -5, band);
  }

  // Build recessed guide rails and bolted rings outside the lift's swept 3x3 volume.
  private void guides(int h, int a, int b) {
    int k = Math.floorMod(s.top - h, 12);
    int tier = Math.floorDiv(s.top - h, 12);
    boolean pine = kind == Kind.PINE, wet = kind == Kind.FLOOD, metal = kind == Kind.COPPER;
    Block strut = pine ? STRIPPED_SPRUCE_LOG : wet ? STRIPPED_DARK_OAK_LOG : POLISHED_DEEPSLATE;
    Block plate = pine ? STRIPPED_OAK_LOG : wet ? CHISELED_STONE_BRICKS : WAXED_CUT_COPPER;
    Block frame = pine ? SPRUCE_WOOD : wet ? MOSSY_STONE_BRICKS : DEEPSLATE_TILES;
    Block stair = pine ? SPRUCE_STAIRS : wet ? STONE_BRICK_STAIRS : POLISHED_DEEPSLATE_STAIRS;
    for (int f : new int[] {-1, 1}) {
      for (int x = -a + 1; x < a; x++) {
        if (k != 0 && grain(x, h / 3, b * f, 8) < 3)
          put(x, h, b * f, pine ? TUFF : wet ? PACKED_ICE : CRACKED_DEEPSLATE_BRICKS);
        if (k == 0)
          set(
              x,
              h,
              b * f,
              pine ? along(STRIPPED_DARK_OAK_LOG, Direction.Axis.X) : frame.defaultBlockState());
      }
      for (int g : new int[] {-1, 1}) {
        int x = (a - 1) * f, z = (b - 1) * g;
        if (wet && f > 0 && g < 0) continue;
        put(x, h, z, k == 0 || metal && k == 6 ? plate : strut);
        if (k == 0 || k == 1) {
          for (int i = -a + 2; i <= a - 2; i++) {
            if (i == -2 && z < 0) continue;
            put(i, h, z, k == 0 ? frame : strut);
          }
          if (k == 0)
            for (int i = -b + 2; i <= b - 2; i++) {
              if (i == 0 || f < 0 && i == -1 || wet && f > 0 && i < 0) continue;
              put(x, h, i, frame);
            }
        }
        if (k == 2 && x > 0 && z > 0) set(x - 1, h, z, steps(stair, Direction.EAST, true));
      }
      if (metal) {
        put(2 * f, h, -3, k % 6 == 0 ? WAXED_CHISELED_COPPER : WAXED_WEATHERED_CUT_COPPER);
        put(f * 4, h, 0, k % 6 == 0 ? WAXED_CUT_COPPER : POLISHED_BASALT);
        if (k == 0) for (int z = -2; z <= 2; z++) put(4 * f, h, z, WAXED_EXPOSED_CUT_COPPER);
        if (k == 6) put(4 * f, h, -2, OCHRE_FROGLIGHT);
      }
    }
    // A light over each crosshead and intermittent work platforms open to the shaft.
    int mount = 1 - b;
    put(0, h, -b, k == 4 ? (wet ? SEA_LANTERN : OCHRE_FROGLIGHT) : k == 0 ? plate : wall);
    if (k == 2) put(0, h, mount, CHAIN);
    if (k == 3) lamp(0, h, mount);
    if (k == 9) put(0, h, b, wet ? SEA_LANTERN : OCHRE_FROGLIGHT);
    if (!pine && k == 0 && tier % 3 == 1)
      for (int x = -a + 1; x < a; x++)
        put(x, h, b - 1, metal ? WAXED_OXIDIZED_COPPER_GRATE : DARK_OAK_PLANKS);
    if (!pine && k == 11 && Math.floorMod(tier, 3) == 0)
      for (int x = -a + 2; x <= a - 2; x++)
        set(x, h, b - 1, run(metal ? IRON_BARS : SPRUCE_FENCE, true));
    if (wet) {
      if (k == 5) put(-4, h, 1, SEA_LANTERN);
      if (k == 1 || k == 7) put(3, h, -3, BLUE_ICE);
      if (k == 0) put(2, h, -2, WAXED_WEATHERED_CUT_COPPER);
      if (k == 5 || k == 6) put(1, h, -4, PACKED_ICE);
    }
    if (MineEquipment.AVAILABLE && k == 0) {
      var iron = MineEquipment.part("industrial_iron_block");
      if (iron != null) for (int x : new int[] {-1, 1}) set(x, h, -b, iron);
    }
    // Keep the ladder against a continuous backing and the chains free through every ring.
    put(-2, h, -2, strut);
    for (int x : new int[] {-2, 2}) put(x, h, 0, CHAIN);
  }

  private void landing(int h) {
    boolean pine = kind == Kind.PINE, metal = kind == Kind.COPPER;
    Block band = metal ? WAXED_CUT_COPPER : pine ? STRIPPED_SPRUCE_LOG : CHISELED_STONE_BRICKS;
    Block lintel = metal ? WAXED_WEATHERED_CUT_COPPER : pine ? SPRUCE_WOOD : DARK_OAK_WOOD;
    if (h != s.top && h != y) {
      for (int x = -4; x <= 4; x++) {
        put(x, h + 3, 7, lintel);
        if (x % 2 == 0) put(x, h - 1, 5, band);
      }
      for (int x : new int[] {-4, 4}) {
        box(x, h, 4, x, h + 3, 4, post);
        put(x, h + 3, 4, band);
        put(x, h + 2, 6, COBWEB);
      }
      box(-4, h + 4, 5, 4, h + 4, 5, lintel);
      for (int x : new int[] {-3, 3}) {
        put(
            x,
            h,
            6,
            h == s.levels()[2]
                ? BARREL
                : kind == Kind.COPPER ? WAXED_OXIDIZED_COPPER : SPRUCE_PLANKS);
        put(x, h + 1, 6, LANTERN);
      }
      if (h == s.levels()[2]) {
        put(3, h, 5, BARREL);
        put(-3, h, 5, BARREL);
      }
    }
    for (int x : new int[] {-2, 2}) {
      put(x, h + 3, 3, band);
      put(x, h + 3, 4, band);
      box(x, h, 2, x, h + 2, 2, lintel);
      put(x, h - 1, 4, band);
      set(
          x,
          h + 2,
          2,
          steps(
              pine ? SPRUCE_STAIRS : DEEPSLATE_BRICK_STAIRS,
              x < 0 ? Direction.WEST : Direction.EAST,
              true));
    }
    for (int x = -1; x <= 1; x++) {
      set(
          x,
          h + 3,
          4,
          metal
              ? WAXED_CUT_COPPER_SLAB.defaultBlockState()
              : along(STRIPPED_SPRUCE_LOG, Direction.Axis.X));
      put(x, h - 1, 2, metal ? WAXED_WEATHERED_COPPER_GRATE : SPRUCE_PLANKS);
    }
    lamp(1, h + 2, 3);
    for (int k = 0; k < 3; k++) for (int col = -1; col <= 1; col++) put(col, h + k, 2, AIR);
    for (int k = 0; k < 2; k++) put(-2, h + k, 1, AIR);
  }

  private void sign(int x, int h, String... lines) {
    set(x, h, 4, SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH));
    signText(x, h, 4, lines);
  }

  private void signText(int x, int h, int z, String... lines) {
    if (world.getBlockEntity(s.at(x, h, z))
        instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
      var text =
          new net.minecraft.world.level.block.entity.SignText()
              .setColor(net.minecraft.world.item.DyeColor.YELLOW)
              .setHasGlowingText(true);
      for (int i = 0; i < lines.length; i++) text = text.setMessage(i, Component.literal(lines[i]));
      // A protochunk sign has no Level yet. Initialize its saved text without live notifications.
      var tag = new net.minecraft.nbt.CompoundTag();
      tag.put(
          "front_text",
          net.minecraft.world.level.block.entity.SignText.DIRECT_CODEC
              .encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, text)
              .getOrThrow());
      tag.putBoolean("is_waxed", true);
      sign.loadCustomOnly(tag, world.registryAccess());
    }
  }

  private void shaft() {
    int a = kind.rx, b = kind.rz;
    box(-a, y - 2, -b, a, y - 1, b, wall);
    for (int h = y; h < s.top; h++) {
      boolean brace = Math.floorMod(h - s.top, 12) == 0;
      for (int x = -a; x <= a; x++)
        for (int z = -b; z <= b; z++) {
          boolean edge = Math.abs(x) == a || Math.abs(z) == b;
          Block block = edge ? (brace || Math.abs(x) == a && Math.abs(z) == b ? post : wall) : AIR;
          if (Math.abs(x) == 2 && z == 0) block = CHAIN;
          if (x == -2 && z == -2) block = post;
          if (x == 0 && z == -b && brace && Math.floorMod(h - s.top, 36) == 0)
            block = OCHRE_FROGLIGHT;
          if (kind == Kind.COPPER && x == 3 && z == 0)
            block = h > y + 25 && h < y + 31 ? POLISHED_BASALT : CHAIN;
          if (kind == Kind.FLOOD && x == 3 && z == -2) block = WATER;
          if (kind == Kind.FLOOD
              && ((x == 2 || x == 4) && z == -2 || x == 3 && Math.abs(z + 2) == 1)) block = GLASS;
          put(x, h, z, block);
        }
      guides(h, a, b);
      set(-2, h, -1, LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
    }
    for (int h : s.levels()) {
      if (h != s.top && h != y) {
        box(-5, h - 1, 2, 5, h + 5, 7, wall);
        box(-4, h, 2, 4, h + 4, 6, AIR);
        box(-4, h - 1, 2, 4, h - 1, 6, floor);
        put(-4, h, 6, h == s.levels()[2] ? BARREL : CRAFTING_TABLE);
        put(4, h, 6, h == s.levels()[3] ? COBBLED_DEEPSLATE : FURNACE);
        if (h == s.levels()[3]) box(-4, h, 5, -3, h + 1, 6, GRAVEL);
        lamp(0, h + 4, 5);
      }
      box(-2, h - 1, 2, 2, h - 1, 4, floor);
      box(-2, h, 2, 2, h + 3, 4, AIR);
      for (int sign : new int[] {-1, 1}) box(2 * sign, h, 3, 2 * sign, h + 3, 3, post);
      box(-2, h + 3, 3, 2, h + 3, 3, post);
      lamp(-1, h + 2, 3);
      put(2, h + 1, 3, LODESTONE);
      put(2, h, 3, MineLift.indicator(s.damage()));
      put(-2, h + 1, 3, CHISELED_DEEPSLATE);
      set(
          2,
          h + 1,
          4,
          BAMBOO_BUTTON
              .defaultBlockState()
              .setValue(ButtonBlock.FACE, AttachFace.WALL)
              .setValue(ButtonBlock.FACING, Direction.SOUTH));
      sign(2, h + 2, "CALL LIFT", "Button below", "Click cage", "to ride/repair");
      sign(
          -2,
          h + 1,
          kind == Kind.FLOOD ? "Drowned Works" : kind.name,
          "Y " + h,
          "Mine  " + s.bottom,
          "Iron to repair");
      landing(h);
      // Leave a level exit at the foot of the service ladder.
      box(-2, h - 1, 1, -2, h - 1, 2, floor);
      if (h == s.top) {
        // Cap the shaft against drifting snow, keep the winding chains visible.
        box(-2, h + 5, -2, 2, h + 5, 2, kind == Kind.PINE ? SPRUCE_PLANKS : DEEPSLATE_TILES);
        for (int sign : new int[] {-1, 1}) box(sign * 2, h + 3, -2, sign * 2, h + 4, 2, post);
        box(-2, h, -1, -2, h + 1, -1, AIR);
        box(-2, h, 1, -2, h + 1, 1, AIR);
      }
    }
    // A real, saved vehicle at the abandoned landing, accessible for repairs.
    var car = MineLift.TYPE.get().create(world.getLevel());
    if (car != null) {
      car.park(s, s.top);
      world.addFreshEntity(car);
    }
  }
}
