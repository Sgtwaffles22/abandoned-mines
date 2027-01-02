package terramines;

import terramines.internal.terracore.WorldHash;
import static terramines.MineEquipment.stock;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.world.level.block.Blocks.*;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.*;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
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

    public int[] levels() { return new int[]{top,bottom}; }

    int[] previousLevels() {
      if (legacy) return new int[] {top, -250, -500, -750, bottom};
      int drop = top - bottom;
      return new int[] {top, top - drop / 4, top - drop / 2, top - 3 * drop / 4, bottom};
    }

    public BlockPos bench() { return at(-2, top, 7); }

    int surveyX() { return 9 * freightSide(); }
    public BlockPos surveyBench() { return at(surveyX(), bottom, -5); }

    // One service climb for both lifts. The back of the building is local -Z.
    public int ladderX() { return 7 * freightSide(); }
    int ladderSteps() { return Math.ceilDiv(top - bottom, SERVICE_SLICE); }

    public int freightSide() { return kind == Kind.FLOOD ? 1 : -1; }

    // Keep the five-block outer lining inside the 23-block decoration limit
    // even when the freight wing is rotated onto the positive chunk edge.
    public int freightCenter() { return (MineEquipment.AVAILABLE ? 18 : 20) * freightSide(); }

    public int damage() {
      int roll = (int) ((salt >>> 17) % 100);
      return roll < 15 ? 0 : roll < 60 ? 1 : roll < 85 ? 2 : 3;
    }
  }

  static long hash(long seed, int x, int y, int z) {
    return WorldHash.at(seed, x, y, z);
  }

  static final int TILE = 112;
  static final int STARTER = 48;
  private static final int MIN_DROP = 64;
  private static final int CLEARANCE = 37;

  // The roof and tree pass need one spare block below the dimension's exclusive ceiling.
  private static int highestEntrance(LevelHeightAccessor level) {
    return level.getMaxBuildHeight() - CLEARANCE - 2;
  }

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
    if (!Level.OVERWORLD.equals(l.dimension())) return null;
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
    if (!Level.OVERWORLD.equals(level.dimension()) || pos.getY() > highestEntrance(level) - MIN_DROP) return false;
    int tx = Math.floorDiv(pos.getX(), TILE * 16);
    int tz = Math.floorDiv(pos.getZ(), TILE * 16);
    // Only the original deep worlds can contain the old multi-tile galleries.
    boolean historical = TerrainCompat.isDeep(level.getChunkSource().getGenerator().getBiomeSource());
    int radius = historical ? 2 : 0;
    for (int d = -radius; d <= radius; d++) {
      for (int axis = 0; axis < (d == 0 ? 1 : 2); axis++) {
        int i = axis == 0 ? tx + d : tx, j = axis == 0 ? tz : tz + d;
        var c = candidate(level.getSeed(), i, j);
        int dx = Math.abs(pos.getX() - c.x), dz = Math.abs(pos.getZ() - c.z);
        if (Math.min(dx, dz) > 128 || Math.max(dx, dz) > (historical ? 2561 + 24 : 128)) continue;
        Site s = site(level, i, j);
        if (s == null || s.bottom() != pos.getY()) continue;
        var local = s.local(pos);
        if (Math.abs(local.getZ()) <= 128
            && local.getX() >= -(historical ? s.oldExtent(1) : s.west()) - 24
            && local.getX() <= (historical ? s.oldExtent(2) : s.east()) + 24) return true;
      }
    }
    return false;
  }

  private static Site survey(ServerLevel l, Candidate c) {
    var gen = l.getChunkSource().getGenerator();
    var profile = gen.getBiomeSource();
    var random = l.getChunkSource().randomState();
    var sampler = random.sampler();
    var biome = profile.getNoiseBiome(c.x >> 2, 20, c.z >> 2, sampler);
    if (biome.is(BiomeTags.IS_OCEAN)
        || biome.is(BiomeTags.IS_RIVER)
        || biome.is(BiomeTags.IS_BEACH)) return null;
    if (TerrainCompat.submerged(profile, sampler, c.x - 16, c.z - 16, c.x + 16, c.z + 16,
        TerrainCompat.COAST_CHECK_Y))
      return null;
    int top = gen.getBaseHeight(c.x, c.z, Heightmap.Types.OCEAN_FLOOR_WG, l, random);
    if (top < 64 || top > highestEntrance(l)) return null;
    // Ascension can put lakes high above sea level. Skip their submerged beds
    // at survey time, before /locate advertises a site that safe() would veto.
    if (TerrainCompat.isDeep(profile)
        && gen.getBaseHeight(c.x, c.z, Heightmap.Types.WORLD_SURFACE_WG, l, random) > top)
      return null;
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
    int floor = TerrainCompat.floor(profile, l.getMinBuildHeight());
    int limit = Math.min(1500, top - floor);
    if (limit < MIN_DROP) return null;
    int drop = MIN_DROP + Math.floorMod(hash(c.key, 59, 724, 211), limit - MIN_DROP + 1);
    Rotation rotation = Rotation.values()[Math.floorMod(hash(c.key, 73, 515, 91), 4)];
    return new Site(c.x, c.z, top, top - drop, k, c.key, rotation, false);
  }

  static Site oldLayout(ServerLevel l, Site s) {
    if (s == null) return null;
    var profile = l.getChunkSource().getGenerator().getBiomeSource();
    if (!TerrainCompat.isDeep(profile)) return null;
    int y = Math.max(TerrainCompat.floor(profile, l.getMinBuildHeight()), s.kind.depth);
    return new Site(s.x, s.z, s.top, y, s.kind, s.salt, Rotation.NONE, true);
  }

  // Only consult loaded blocks on the server thread, never from a generation worker.
  private static Site existing(ServerLevel l, Site s) {
    if (s == null || !l.getChunkSource().hasChunk(s.x >> 4, s.z >> 4)) return s;
    var old = oldLayout(l, s);
    if (old == null) return s;
    return MineLift.panel(l, old, -250)
            && MineLift.panel(l, old, -500)
            && MineLift.panel(l, old, old.bottom)
        ? old
        : s;
  }

  // New Create cars have no mine controller entity to bootstrap the two trains.
  // Keep the completion flag at the stationary landing when a player arrives.
  static void checkSite(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
    if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
        || player.tickCount % 10 != 0 || !MineEquipment.AVAILABLE) return;
    var l = player.serverLevel();
    if (!Level.OVERWORLD.equals(l.dimension())) return;
    var p = player.blockPosition();
    int tx = Math.floorDiv(p.getX(), TILE * 16), tz = Math.floorDiv(p.getZ(), TILE * 16);
    var c = candidate(l.getSeed(), tx, tz);
    if (Math.abs(c.x - p.getX()) > 64 || Math.abs(c.z - p.getZ()) > 64
        || !l.getChunkSource().hasChunk(c.x >> 4, c.z >> 4)) return;
    var s = site(l, tx, tz);
    if (s == null) return;
    // Entity data (including Create Super Glue) can arrive after the blocks.
    // Start each lift independently, without changing the train tick interval.
    GirderElevator.startGenerated(player, s, false);
    GirderElevator.startGenerated(player, s, true);
    if (player.tickCount % 80 != 0 || !RestorationBench.trainsReady(l, s)) return;
    for (boolean surface : new boolean[]{true, false}) {
      int h = surface ? s.top : s.bottom;
      var pos = s.at(0, h - 1, 3);
      if (!pos.closerThan(p, surface ? 64 : 48) || !l.isPositionEntityTicking(pos)
          || !l.getBlockState(pos).is(MineEquipment.part("elevator_contact").getBlock())) continue;
      if (surface) SurfaceTrain.terminal(l, s);
      var contact = l.getBlockEntity(pos);
      String placed = "terra_mines:train_placed";
      if (contact == null || LegacyData.read(contact.getPersistentData(),placed).getBoolean(placed)) continue;
      try {
        boolean ready = surface ? SurfaceTrain.place(l, s, player.getUUID())
            : MineTrack.get().narrow() && MineEngine.place(l, s, player.getUUID());
        if (ready) {
          contact.getPersistentData().putBoolean(placed, true);
          contact.setChanged();
        }
      } catch (LinkageError | RuntimeException error) {
        com.mojang.logging.LogUtils.getLogger().warn("Train assembly at {}", pos, error);
      }
    }
  }

  static Site nearConsole(ServerLevel level,BlockPos pos) {
    if(level.dimension()!=Level.OVERWORLD) return null;
    var c=candidate(level.getSeed(),Math.floorDiv(pos.getX(),TILE*16),Math.floorDiv(pos.getZ(),TILE*16));
    if(Math.abs(pos.getX()-c.x)>96 || Math.abs(pos.getZ()-c.z)>96) return null;
    return at(level,pos);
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
    if (!Level.OVERWORLD.equals(l.dimension()) || !l.structureManager().shouldGenerateStructures()) {
      src.sendFailure(Component.literal("Use the Overworld with structures enabled."));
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
          if (l.getChunkSource().hasChunk(s.x >> 4, s.z >> 4) && !MineLift.panel(l, s, s.top)
              && !l.getBlockState(s.bench()).is(RestorationBench.BLOCK.get()))
            continue;
          best = s;
          dist = d;
        }
    if (best == null) {
      src.sendFailure(Component.literal("No matching mine site nearby."));
      return 0;
    }
    Site site = best;
    src.sendSuccess(() -> Component.literal(site.kind.name + " survey site ")
        .append(entranceLink(site.at(0, site.top, 5)))
        .append(", mine Y " + site.bottom + " (" + (site.top - site.bottom)
            + " blocks down, entrance faces " + site.rotation.rotate(Direction.SOUTH).getName()
            + "). Fresh terrain only. Existing structures can exclude a site."), false);
    return 1;
  }

  private static Component entranceLink(BlockPos pos) {
    int x = pos.getX(), y = pos.getY(), z = pos.getZ();
    return ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates", x, y, z))
        .withStyle(style -> style.withColor(ChatFormatting.GREEN)
            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + x + " " + y + " " + z))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                Component.translatable("chat.coordinates.tooltip"))));
  }

  public static void place(
      WorldGenRegion region, ChunkAccess chunk, StructureManager structures) {
    if (TerrainCompat.preview(region)) return;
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
    placeSite(region, chunk, structures, s);
  }

  private static void placeSite(
      WorldGenRegion region,
      ChunkAccess chunk,
      StructureManager structures,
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
        TerrainCompat.submerged(
            l.getChunkSource().getGenerator().getBiomeSource(),
            l.getChunkSource().randomState().sampler(),
            bounds.minX(), bounds.minZ(), bounds.maxX(), bounds.maxZ(), s.bottom + 12);
    if (owner && submerged) return;
    var build = new MineWorks(region, s, cp);
    // The bench, station core and lift must share one decision in the owning chunk.
    if (owner && !build.safe(structures)) return;
    if (owner) build.head();
    else if (Math.abs(cp.x - (s.x >> 4)) <= 2
        && Math.abs(cp.z - (s.z >> 4)) <= 2
        && region.getBlockState(s.bench()).is(RestorationBench.BLOCK.get())) {
      build.clearTimber(false);
      build.new Yard().sealLateCuts();
    }
  }

  // A step runs on the server thread. Limit work to a slice of a shaft or
  // a single decorating chunk. Reopening the bench resumes the same cursor.
  static List<ChunkPos> worksites(Site site) {
    var chunks = new LinkedHashSet<ChunkPos>();
    addArea(chunks, site, -51, -8, 51, 25);
    for (var b : branches(site, -64, 64))
      addArea(chunks, site, Math.min(b.x, b.x+b.spur)-6, Math.min(10,b.end)-6,
          Math.max(b.x, b.x+b.spur)+6, Math.max(10,b.end)+6);
    return List.copyOf(chunks);
  }

  private static void addArea(Set<ChunkPos> result, Site site, int x0, int z0, int x1, int z1) {
    var a = new ChunkPos(site.at(x0,site.bottom,z0));
    var b = new ChunkPos(site.at(x1,site.bottom,z1));
    for (int x=Math.min(a.x,b.x); x<=Math.max(a.x,b.x); x++)
      for (int z=Math.min(a.z,b.z); z<=Math.max(a.z,b.z); z++)
        result.add(new ChunkPos(x,z));
  }

  // Never open a shaft under a player or replace a placed inventory in a lift bay.
  record Obstruction(BlockPos pos, boolean occupied) {
    static final Obstruction OCCUPIED = new Obstruction(null,true);
    static final Obstruction OTHER = new Obstruction(null,false);
  }

  // Natural sculk also has block entities. Allow only these below the landing
  // during shaft excavation, never inventories, calibrated sensors or machines.
  private static boolean protectedEntity(BlockState state, int height, int top) {
    if (!state.hasBlockEntity()) return false;
    return height >= top - 1 || !(state.is(SCULK_SENSOR) || state.is(SCULK_CATALYST)
        || state.is(SCULK_SHRIEKER) && state.getValue(net.minecraft.world.level.block.SculkShriekerBlock.CAN_SUMMON));
  }

  static Obstruction obstruction(ServerLevel level, Site site, int stage, int step, List<ChunkPos> chunks) {
    if (stage >= OperationsRoom.SURFACE && MineEquipment.AVAILABLE)
      return new OperationsRoom(site,stage).obstruction(level);
    // A blocked siding can be cleared and retried without another deposit.
    if (stage == 4) {
      for (int a : new int[]{-18,16,17,18}) {
        for (int t=0;t<=2;t++) {
          var state = level.getBlockState(site.at(a*site.freightSide(),site.top+t,11));
          if (!state.isAir() && !state.is(SNOW)) return Obstruction.OTHER;
        }
      }
    }
    if (stage == 3 && step < chunks.size()) {
      // Inspect the same positions the next slice will use, including switch
      // anchors. Players may have built here since the station was restored.
      var slice = new MineWorks(level, site, chunks.get(step));
      slice.decorating = slice.layingTrack = slice.checkTrack = true;
      slice.network();
      if (slice.blocked) return Obstruction.OTHER;
    }
    if (stage == 3 && (step == 0 || step == chunks.size())) {
      for (int x=-Yard.END;x<=Yard.END;x++) {
        var state=level.getBlockState(site.at(x,site.top,Yard.TRACK_Z));
        if (!state.isAir() && !state.is(SNOW)) return Obstruction.OTHER;
      }
    }
    if (stage == 2 && step >= chunks.size()) {
      int x = site.ladderX();
      int from = site.bottom + (step - chunks.size()) * SERVICE_SLICE;
      int to = Math.min(site.top, from + SERVICE_SLICE);
      if (to == site.top) {
        var hatch = new net.minecraft.world.phys.AABB(site.at(x,site.top-1,-10)).expandTowards(0,2,0);
        if (!level.getEntitiesOfClass(ServerPlayer.class,hatch,p -> !p.isSpectator()).isEmpty()) return Obstruction.OCCUPIED;
        for (int dx=-1;dx<=1;dx++)
          for (int h=site.top;h<=site.top+1;h++) {
            var st = level.getBlockState(site.at(x+dx,h,-10));
            if (!st.isAir() && !st.is(SNOW)) return Obstruction.OTHER;
          }
      }
      for (var pos : BlockPos.betweenClosed(site.at(x-1,from,-11),site.at(x+1,to-1,-9))) {
        var block = level.getBlockState(pos);
        if (protectedEntity(block,pos.getY(),site.top) || block.getDestroySpeed(level,pos)<0) return new Obstruction(pos.immutable(),false);
      }
      if (from == site.bottom)
        for (var pos : BlockPos.betweenClosed(site.at(x-1,from-1,-10),site.at(x+1,from+3,-6))) {
          var block = level.getBlockState(pos);
          if (protectedEntity(block,pos.getY(),site.top) || block.getDestroySpeed(level,pos)<0) return new Obstruction(pos.immutable(),false);
        }
    }
    if (stage == 3 && step == chunks.size()) {
      var pos = site.surveyBench();
      var bench = level.getBlockState(pos);
      if (!bench.isAir() && !bench.is(SurveyBench.BLOCK.get())) return Obstruction.OTHER;
    }
    if (stage >= 2) return null;
    int c = stage == 0 ? 0 : site.freightCenter();
    int from = site.bottom + 12*step;
    int to = MineEquipment.AVAILABLE ? Math.min(from+12,site.top) : site.top;
    if (to == site.top) {
      var box = net.minecraft.world.phys.AABB.encapsulatingFullBlocks(
          site.at(c-4,site.top-1,-4),site.at(c+4,site.top+4,4));
      if (!level.getEntitiesOfClass(ServerPlayer.class,box, p -> !p.isSpectator()).isEmpty()) return Obstruction.OCCUPIED;
    }
    if (!MineEquipment.AVAILABLE) return null;
    for (var pos : BlockPos.betweenClosed(site.at(c-5,step==0 ? from-2 : from,-5),
        site.at(c+5,to-1,5))) {
      var state = level.getBlockState(pos);
      if (protectedEntity(state,pos.getY(),site.top) || state.getDestroySpeed(level,pos)<0) return new Obstruction(pos.immutable(),false);
    }
    if (to == site.top)
      for (var pos : BlockPos.betweenClosed(site.at(c-4,to,-4),site.at(c+4,to+4,4))) {
        var state = level.getBlockState(pos);
        if (protectedEntity(state,pos.getY(),site.top) || state.getDestroySpeed(level,pos)<0) return new Obstruction(pos.immutable(),false);
      }
    return null;
  }

  static void restore(ServerLevel level, Site site, int stage, int step, List<ChunkPos> chunks) {
    var center = new ChunkPos(site.bench());
    var m = new MineWorks(level, site, center);
    int c = site.freightCenter();
    if (stage < 2) {
      if (MineEquipment.AVAILABLE) {
        int from = site.bottom + step * 12, to = Math.min(from + 12, site.top);
        var hoist = m.new CreateHoist();
        m.excavating = true;
        hoist.bore(stage == 0 ? 0 : c,
            site.levels(), from, to);
        m.excavating = false;
        if (to < site.top) return;
      }
      if (stage == 0) m.shaft();
      else m.oreShaft();
      return;
    }
    if (stage >= OperationsRoom.SURFACE && MineEquipment.AVAILABLE) {
      var room=new OperationsRoom(site,stage);
      room.install(level);
      var sign=site.local(room.sign);
      boolean surface=stage==OperationsRoom.SURFACE;
      m.signText(sign.getX(),sign.getY(),sign.getZ(),site.kind().name,
          surface?"OPERATIONS":"EXCAVATION",surface?"Surface":"Mines","Control room");
      var entity=level.getBlockEntity(room.sign);
      if (entity!=null) entity.setChanged();
      return;
    }
    if (stage == 4) {
      m.new Yard().platform();
      return;
    }
    if (step < chunks.size()) {
      var cp = chunks.get(step);
      level.getChunk(cp.x,cp.z);
      var part = new MineWorks(level,site,cp);
      part.decorating = true;
      part.layingTrack = stage == 3;
      if (!part.layingTrack)
        part.sealed = TerrainCompat.submerged(level.getChunkSource().getGenerator().getBiomeSource(),
            level.getChunkSource().randomState().sampler(), cp.getMinBlockX(), cp.getMinBlockZ(),
            cp.getMaxBlockX(), cp.getMaxBlockZ(), site.bottom+12);
      part.network();
      return;
    }
    if (stage == 2) {
      int slice = step - chunks.size();
      m.excavating = true;
      m.serviceAccess(slice);
      m.excavating = false;
      if (slice == site.ladderSteps() - 1 && MineEquipment.AVAILABLE) {
        var hoist = m.new CreateHoist();
        hoist.openLanding(0);
        hoist.openLanding(c);
      }
    }
    if (stage == 3) {
      for(int x=-Yard.END;x<=Yard.END;x++) m.rail(x,site.top,Yard.TRACK_Z,true);
      m.put(site.surveyX(),site.bottom,-5,SurveyBench.BLOCK.get());
    }
  }

  // Cut a lined shaft in bounded slices during the station stage. The hatch
  // stays sealed until the bottom passage and the entire climb are in place.
  private static final int SERVICE_SLICE = 24;

  private void serviceAccess(int slice) {
    int x = s.ladderX(), from = y + slice * SERVICE_SLICE;
    int to = Math.min(s.top, from + SERVICE_SLICE);
    var ladder = stock("brass_ladder", LADDER)
        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
    var steel = stock("industrial_iron_block", POLISHED_DEEPSLATE).getBlock();
    if (slice == 0) {
      box(x-1,y-1,-10,x+1,y-1,-6,floor);
      box(x-1,y,-9,x+1,y+3,-6,wall);
      box(x,y,-9,x,y+2,-6,AIR);
      put(x,y+3,-7,OCHRE_FROGLIGHT);
    }
    for (int h=from;h<to;h++) {
      put(x,h,-11,steel);
      for (int side : new int[]{-1,1})
        put(x+side,h,-10, side == 1 && (h-y)%10 == 3 ? OCHRE_FROGLIGHT : wall);
      if (h>=y+3) put(x,h,-9,wall);
      if (h<s.top-1) set(x,h,-10,ladder);
    }
    if (to == s.top) {
      var hatch = MineEquipment.part("train_trapdoor","half","top","facing","south");
      set(x,s.top-1,-10,hatch != null ? hatch : SPRUCE_TRAPDOOR.defaultBlockState()
          .setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING,Direction.SOUTH));
      for (int dx : new int[]{-1,1}) {
        put(x+dx,s.top,-10,steel);
        put(x+dx,s.top+1,-10,LANTERN);
      }
    }
  }

  private boolean sealed, excavating, decorating, layingTrack, checkTrack, blocked;
  private final WorldGenLevel world;
  private final Site s;
  private final Kind kind;
  private final int x0, z0, x1, z1, y;
  private final Block wall, post, floor, brick;
  private final MineTrack track;

  private MineWorks(WorldGenLevel w, Site site, ChunkPos cp) {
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

  // Shared by the starter gallery and the bench. Brackets face out into the posts.
  record GalleryTrim(Block base, Block cap, Block stair, Block cornice, Block edging) {
    BlockState bracket(Direction outward) {
      return steps(stair, outward, true);
    }
  }

  static final GalleryTrim COPPER_TRIM = new GalleryTrim(WAXED_EXPOSED_CUT_COPPER,
      WAXED_CUT_COPPER, DEEPSLATE_BRICK_STAIRS, WAXED_WEATHERED_CUT_COPPER, DEEPSLATE_TILES);
  static final GalleryTrim TIMBER_TRIM = new GalleryTrim(COBBLED_DEEPSLATE,
      STRIPPED_SPRUCE_LOG, SPRUCE_STAIRS, SPRUCE_WOOD, DARK_OAK_PLANKS);

  private boolean safe(StructureManager structures) {
    var box = BoundingBox.fromCorners(s.at(-23, s.top - 24, -16), s.at(23, s.top + CLEARANCE, 22));
    int c = s.freightCenter();
    int extent = MineEquipment.AVAILABLE ? 5 : 2;
    var freight = BoundingBox.fromCorners(s.at(c-extent,y,-extent),s.at(c+extent,s.top,extent));
    var shaft = BoundingBox.fromCorners(s.at(-6, y, -6), s.at(6, s.top, 7));
    var cp = ((WorldGenRegion) world).getCenter();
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
            if (bounds.intersects(freight)
                && (!(piece instanceof MineshaftPieces.MineShaftCorridor)
                    || bounds.minY() <= y + 12
                    || !clearCrossing(bounds, c, extent, extent))) return false;
            if (!bounds.intersects(shaft)) continue;
            // A vanilla corridor can cross a sealed vertical run. The shaft lining
            // closes both ends. Keep other structures and the station protected.
            if (!(piece instanceof MineshaftPieces.MineShaftCorridor)
                || bounds.minY() <= y + 12
                || !clearCrossing(bounds, 0, MineEquipment.AVAILABLE ? 5 : kind.rx, MineEquipment.AVAILABLE ? 5 : kind.rz)) return false;
          }
      }
    for (int x = -5; x <= 5; x++)
      for (int z = -4; z <= 4; z++) {
        var state = world.getBlockState(s.at(x, s.top, z));
        if (!state.getFluidState().isEmpty() || state.hasBlockEntity()) return false;
      }
    return true;
  }

  private boolean clearCrossing(BoundingBox bounds, int center, int rx, int rz) {
    for (int h = bounds.minY(); h <= bounds.maxY(); h++)
      for (int x = center - rx; x <= center + rx; x++)
        for (int z = -rz; z <= rz; z++) {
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
    // A neighbour may carve the gallery after the shaft, or put a flywheel
    // in its path before it. Reserve only the footprint of the new hoist.
    if (decorating && (insideOreShaft(x, z) || Math.abs(x) <= 5 && Math.abs(z) <= 5)) return;
    var p = s.at(x, h, z);
    var old = world.getBlockState(p);
    if (old != b
        && !old.is(BEDROCK)
        && !(excavating ? protectedEntity(old,h,s.top) : old.hasBlockEntity())
        && world.setBlock(p, b, world instanceof ServerLevel ? 18 : 2)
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
    if (checkTrack) {
      var p = s.at(x, h, z);
      // A turn in the preceding chunk can already reserve an air cell here.
      var fake = MineEquipment.part("fake_track");
      for (int dy = 0; dy <= 2; dy++) {
        var old = world.getBlockState(p.above(dy));
        if (!old.isAir() && (fake == null || !old.is(fake.getBlock()))) blocked = true;
      }
      return;
    }
    write(x, h, z, state);
    // WorldGenRegion reserves a dummy block entity for every EntityBlock. Straight
    // TrackBlocks have turn=false and Create deliberately returns null for these.
    if (!(world instanceof ServerLevel) && !state.is(RAIL)) world.getChunk(s.at(x, h, z)).removeBlockEntity(s.at(x, h, z));
    // Worldgen does not run TrackBlock.onPlace. Seed graph propagation once per track section.
    if (!state.is(RAIL) && (((east ? x : z) & 15) == 0 || h == s.top && (east ? x : z) == -2))
      world.scheduleTick(s.at(x, h, z), state.getBlock(), 2);
  }

  private void cache(int x, int h, int z) {
    if (!local(x,z) || decorating && insideOreShaft(x,z)) return;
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
    if (!layingTrack) {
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
      return;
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
      if (checkTrack) {
        if (local(t.px(0, -1), t.pz(0, -1))
            && !world.getBlockState(s.at(t.px(0, -1), y, t.pz(0, -1))).isAir()) blocked = true;
        return;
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
    if (checkTrack) return;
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
    if (!layingTrack) {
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
      int z=back-1;
      if(local(1,z) && world.getBlockState(s.at(1,y+2,z)).isAir()) {
        detail(1,2,z,SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING,Direction.NORTH));
        signText(1,y+2,z,kind.name,"MINE STATION","Level 01","Y "+y);
      }
      machineShop(half);
      if (!MineEquipment.AVAILABLE) transferHall();
      transferArch();
      if (MineEquipment.AVAILABLE) concourse(half);
      else {
        clip(-half + 2, y, -4, -half + 3, y, -4, CRAFTING_TABLE);
        clip(half - 2, y, -3, half - 2, y, -1, kind == Kind.COPPER ? BLAST_FURNACE : FURNACE);
        cache(half - 2, y, 2);
        // The smaller vanilla stations need a recess for the shared bench.
        int x = s.surveyX();
        clip(x-1,y-1,-5,x+1,y-1,-5,floor);
        clip(x-1,y,-5,x+1,y+2,-5,AIR);
        clip(x-1,y,-6,x+1,y+2,-6,wall);
      }
    } else {
      for (var b : plans) branchRails(b.x, b.dir, b.end, b.wet, b.spur, b.junction);
    }
    if (layingTrack)
      for (int x = Math.max(x0, -west + 1); x <= Math.min(x1, east - 1); x++)
        for (int z : kind == Kind.COPPER ? new int[] {8, 12} : new int[] {10})
          if (z >= z0 && z <= z1) rail(x, y, z, true);
    for (var t : points)
      if (t.x + 3 >= x0 && t.x - 3 <= x1 && t.z + 3 >= z0 && t.z - 3 <= z1) prepare(t);
    if (layingTrack && !checkTrack && kind == Kind.COPPER && track.narrow()) {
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
    var trim = kind == Kind.COPPER ? COPPER_TRIM : TIMBER_TRIM;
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
            detail(x, 0, k, trim.base());
            detail(x, high - 2, k, trim.cap());
            detail(x, high - 2, k - f, trim.bracket(f == 1 ? Direction.SOUTH : Direction.NORTH));
            if (x % 18 == 0 && kind == Kind.COPPER) detail(x, 2, k, OCHRE_FROGLIGHT);
            if (x % 24 == 0) detail(x + 1, high - 2, k, COBWEB);
          }
        }
      }
      if (main) {
        for (int f : new int[] {-1, 1}) {
          int k = z + f * (width - 1);
          if (x % 6 != 0)
            detail(x, high - 1, k, trim.cornice());
          if (!(f == -1 && x * s.freightSide() == 21)
              && Math.floorMod(x, 24) == 3
              && clearOfTurnouts(x)
              && Math.abs(x) > (kind == Kind.FLOOD ? 28 : 15)) {
            detail(x, 0, k, BARREL);
            detail(x, 1, k, LANTERN);
          }
          if (Math.floorMod(x, 24) == 4) detail(x, 0, k, COBBLED_DEEPSLATE_SLAB);
          if (x % 4 == 0)
            detail(x, -1, k - f, trim.edging());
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
  }

  private void branchRails(int x, int dir, int end, boolean wet, int spur, int junction) {
    int start = 10 + dir * (kind == Kind.COPPER ? 4 : 2);
    int lo = Math.min(start, end), hi = Math.max(start, end);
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
    for (int x = full ? -23 : Math.max(-23, x0 - 16); x <= (full ? 23 : Math.min(23, x1 + 16)); x++)
      for (int z = full ? -16 : Math.max(-16, z0 - 16);
          z <= (full ? 22 : Math.min(22, z1 + 16));
          z++) {
        for (int b = Math.max(52, h - 12); b <= h + CLEARANCE; b++) {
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
              || v.is(MOSS_CARPET) && b >= h
              || v.is(MANGROVE_PROPAGULE)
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
    final Block iron = stock("polished_cut_deepslate", POLISHED_DEEPSLATE).getBlock();
    final Block retaining = stock("cut_deepslate_bricks", DEEPSLATE_BRICKS).getBlock();
    final Block railings = stock("andesite_bars", IRON_BARS).getBlock();

    void b(int x, int t, int z, Block mat) {
      put(x, h + t, z, mat);
    }

    void v(int x, int t, int z, BlockState state) {
      set(x, h + t, z, state);
    }

    void fill(int x, int t, int z, int xx, int tt, int zz, Block mat) {
      box(x, h + t, z, xx, h + tt, zz, mat);
    }

    // Keep the whole formation inside the owner's writable 3x3 chunks in every rotation.
    static final int TRACK_Z = 15, END = 19, PAD = END + 2;
    final int freightSide = s.freightSide();
    // Local +Z faces the siding in every rotation.
    final int freightX = s.freightCenter();
    final int west = freightSide < 0 ? -23 : -PAD;
    final int east = freightSide > 0 ? 23 : PAD;
    final Block paving = stock("polished_cut_andesite", POLISHED_ANDESITE).getBlock();
    final Block trim = stock("cut_scoria", POLISHED_DEEPSLATE).getBlock();
    final String casing =
        kind == Kind.PINE
            ? "andesite_casing"
            : kind == Kind.FLOOD ? "copper_casing" : "brass_casing";

    void part(int x, int t, int z, Block fallback, String id, String... args) {
      var state = MineEquipment.part(id, args);
      if (state == null) b(x, t, z, fallback);
      else v(x, t, z, state);
    }

    // A neighbouring decoration pass can still carve a lake after the central
    // chunk places the yard. Restrict repairs to this layout and protochunks,
    // outside the passenger and freight shafts.
    void sealLateCuts() {
      if (!world.getBlockState(s.at(freightX, h + 5, MineEquipment.AVAILABLE ? 4 : 3)).is(
          stock(FRAME, SPRUCE_WALL_SIGN).getBlock())) return;
      for (int x = Math.max(west, x0 - 16); x <= Math.min(east, x1 + 16); x++)
        for (int z = Math.max(-11, z0 - 16); z <= Math.min(TRACK_Z + 5, z1 + 16); z++) {
          // A lake in the adjacent chunk can also cut the sealed freight sill.
          // Only repair the starter deck in protochunks, never an active car or shaft.
          int radius=Math.max(Math.abs(x-freightX),Math.abs(z));
          if(radius<=4) {
            var seal=s.at(x,h-1,z);
            var old=world.getBlockState(seal);
            if((old.is(CAVE_AIR) || old.is(LAVA) || old.is(STONE)) && world.getChunk(seal) instanceof ProtoChunk chunk
                && !(chunk instanceof ImposterProtoChunk)) {
              if(radius==4) v(x,-1,z,borderState(freightX,h,iron.defaultBlockState()));
              else if(radius<=2) place(x,-1,z,radius==2?FRAME:METAL);
              else b(x,-1,z,iron);
            }
            continue;
          }
          if (Math.abs(x) <= 5 && Math.abs(z) <= 5 || insideOreShaft(x, z)) continue;
          var pos = s.at(x, h - 1, z);
          var deck = world.getBlockState(pos);
          // Late mushroom patches can reach both the entrance paving and the track bed.
          if (z >= 7 && z <= TRACK_Z + 3 && Math.abs(x) <= PAD) {
            var plant = world.getBlockState(pos.above());
            if ((plant.is(BROWN_MUSHROOM) || plant.is(RED_MUSHROOM))
                && world.getChunk(pos) instanceof ProtoChunk chunk
                && !(chunk instanceof ImposterProtoChunk)) b(x, 0, z, AIR);
          }
          if (!deck.is(CAVE_AIR) && !deck.is(LAVA)) continue;
          var chunk = world.getChunk(pos);
          if (!(chunk instanceof ProtoChunk) || chunk instanceof ImposterProtoChunk) continue;
          for (int t = -4; t <= -1; t++) {
            var state = world.getBlockState(s.at(x, h + t, z));
            if (state.is(CAVE_AIR) || state.is(LAVA)) b(x, t, z, t == -1 ? iron : DEEPSLATE_BRICKS);
          }
        }
    }

    // Face steep cuts in stone. Protect exposed edges in five-block bays,
    // leaving both rail approaches clear right through the retaining wall.
    void edge(int x, int z, int dx, int dz) {
      if (dx != 0 && Math.abs(z - TRACK_Z) <= 3) return;
      int u = dx == 0 ? x : z;
      int rise = 0;
      while (rise < 15 && world.getBlockState(s.at(x + dx, h + rise, z + dz)).isSolid()) rise++;
      boolean pier = u % 5 == 0 || (x == west || x == east) && (z == -11 || z == TRACK_Z + 5);
      if (rise >= 2) {
        fill(x, 0, z, x, rise - 2, z, pier ? iron : retaining);
        part(x, rise - 1, z, iron, pier ? casing : "industrial_iron_block");
        if (pier) b(x, rise, z, LANTERN);
        return;
      }
      if (world.getBlockState(s.at(x + dx, h - 2, z + dz)).isSolid()) return;
      if (pier) {
        part(x, 0, z, iron, casing);
        b(x, 1, z, LANTERN);
      } else {
        var rail = railings.defaultBlockState();
        for (int dir : new int[] {-1, 1}) {
          int ax = x + dir * Math.abs(dz), az = z + dir * Math.abs(dx);
          if (dx != 0 && Math.abs(az - TRACK_Z) <= 3) continue;
          if (!world.getBlockState(s.at(ax + dx, h - 2, az + dz)).isSolid()
              || world.getBlockState(s.at(ax + dx, h + 1, az + dz)).isSolid()) {
            rail =
                rail.setValue(
                    dx == 0
                        ? dir < 0 ? BlockStateProperties.WEST : BlockStateProperties.EAST
                        : dir < 0 ? BlockStateProperties.NORTH : BlockStateProperties.SOUTH,
                    true);
          }
        }
        v(x, 0, z, rail);
      }
    }

    void yard() {
      for (int x = west; x <= east; x++)
        for (int z = -11; z <= TRACK_Z + 5; z++) {
          int edge = Math.min(Math.min(x - west, east - x), Math.min(z + 11, TRACK_Z + 5 - z));
          boolean pier =
              edge == 0
                  && (z == -11 || z == TRACK_Z + 5
                      ? x % 5 == 0 || (x == west || x == east)
                      : z % 5 == 0);
          for (int t = -2; t >= -24; t--) {
            var at = s.at(x, h + t, z);
            if (t < -3 && world.getBlockState(at).isSolidRender(world, at)) break;
            b(x, t, z, pier ? iron : edge == 0 ? retaining : t < -4 ? STONE : COBBLESTONE);
          }
          Block ground = edge == 0 ? iron : paving;
          if (z == 6
              || z == 10
              || z >= 4 && z <= 10 && (Math.abs(x) == 3 || Math.abs(x - freightX) == 3))
            ground = iron;
          if (z >= 6 && z <= 10 && (Math.abs(x) == 3 || Math.abs(x - freightX) == 3) && z % 2 == 0)
            ground = trim;
          b(x, -1, z, ground);
          for (int t = 0; t <= 30; t++) {
            var st = world.getBlockState(s.at(x, h + t, z));
            if (!st.isAir()) b(x, t, z, AIR);
          }
        }
      for (int f : new int[] {-1, 1}) {
        for (int x = west; x <= east; x++) edge(x, f < 0 ? -11 : TRACK_Z + 5, 0, f);
        for (int z = -10; z < TRACK_Z + 5; z++) edge(f < 0 ? west : east, z, f, 0);
      }
    }

    // A single works built on a four-block bay. The ridge runs parallel to
    // the tracks, interrupted by a taller, recessed winding room.
    final String masonry =
        switch (kind) {
          case COPPER -> "small_crimsite_bricks";
          case PINE -> "small_ochrum_bricks";
          case FLOOD -> "cut_tuff_bricks";
        };
    final String roof =
        kind == Kind.COPPER
            ? "waxed_exposed_copper_shingle"
            : kind == Kind.FLOOD
                ? "waxed_oxidized_copper_shingle"
                : "waxed_weathered_copper_shingle";
    final String sash = kind == Kind.PINE ? "spruce_window" : "industrial_iron_window";
    static final String PLINTH = "cut_deepslate_bricks",
        LIMESTONE = "polished_cut_limestone",
        METAL = "industrial_iron_block",
        FRAME = "railway_casing";

    void place(int x, int t, int z, String name) {
      Block fallback =
          name.equals(sash)
              ? GLASS
              : name.equals(LIMESTONE) ? CALCITE : name.equals(masonry) ? BRICKS : iron;
      part(x, t, z, fallback, name);
    }

    void lintel(int x, int t, int z, boolean across) {
      part(x, t, z, iron, "metal_girder", across ? "x" : "z", "true");
    }

    void lampBlock(int x, int t, int z) {
      part(x, t, z, OCHRE_FROGLIGHT, "rose_quartz_lamp", "powering", "true");
    }

    void slope(int x, int t, int z, Direction up) {
      var stair = MineEquipment.part(roof + "_stairs", "facing", up.getName());
      v(x, t, z, stair == null ? steps(DEEPSLATE_TILE_STAIRS, up, false) : stair);
    }

    void hangingLight(int x, int t, int z, int links) {
      for (int i = links; i > 0; i--) b(x, t + i, z, CHAIN);
      lamp(x, h + t, z);
    }

    void wing(int dir, int length) {
      boolean shortWing = dir == freightSide;
      // Tall factory windows between brick pilasters. A continuous limestone
      // sill, cornice and dark foundation join the hall to both lift houses.
      for (int u = 5; u <= length; u++) {
        int x = u * dir, bay = (u - 5) % 4;
        boolean door = bay != 0 && u <= 8;
        for (int z = -8; z <= 3; z++) {
          place(x, -1, z, "polished_cut_andesite");
          int rise = Math.min(z + 8, 3 - z);
          if (z == 3 || z == -8 || u == length) {
            boolean pier = rise == 0 ? bay == 0 : (z + 8) % 4 == 0;
            for (int t = 0; t < 8; t++) {
              if (z == 3 && door && t < 4) continue;
              boolean window = !pier && t >= 2 && t <= 5 && !(door && z == 3);
              place(
                  x,
                  t,
                  z,
                  t == 0
                      ? PLINTH
                      : t == 7 || t == 1 && !pier ? LIMESTONE : window ? sash : masonry);
            }
            if (u == length)
              for (int t = 8; t <= 8 + rise; t++)
                place(x, t, z, !shortWing && t >= 9 && t <= 11 && rise >= t - 6 ? sash : masonry);
          }
          if (z == 3 && bay == 0) {
            for (int t = 0; t <= 7; t++)
              place(x, t, 4, t == 0 ? PLINTH : t == 7 ? LIMESTONE : masonry);
            place(x, 5, 4, "andesite_casing");
            if (dir == freightSide && u == length) place(x,5,4,masonry);
            else if (u > 5) lampBlock(x, 5, 3);
          }
          if (bay == 0 && u < length && z > -8 && z < 3)
            lintel(x, 7, z, false);
        }
        if (door) {
          lintel(x, 4, 4, true);
          part(x, 5, 4, DEEPSLATE_TILE_SLAB, roof + "_slab");
          part(x, 5, 5, DEEPSLATE_TILE_SLAB, roof + "_slab");
        }
      }
      for (int u = 5; u <= length + 1; u++)
        for (int z = -9; z <= 4; z++) {
          int rise = Math.min(z + 9, 4 - z);
          int x = dir * u;
          // The freight roof takes over the last bay at the valley.
          if (MineEquipment.AVAILABLE && shortWing && u == length + 1 && rise >= 5) continue;
          if (rise == 6 && u <= length) place(x, 13, z, roof + "s");
          slope(x, 8 + rise, z, z < -2 ? Direction.SOUTH : Direction.NORTH);
          if ((z == -8 || z == 3) && u <= length) place(x, 8, z, masonry);
        }
      for (int z : new int[] {-4, -1}) hangingLight(dir * (shortWing ? 9 : 11), 9, z, 3);
      // Leave both wings open for player machinery. The flue shares
      // the back wall so its foundation stays outside the work floor.
      for (int u = 7; u <= length - 2; u += 4) lampBlock(dir * u, 6, -8);
      if (length > 14) {
        int centre = (length - 3) * dir;
        for (int t = 0; t <= 19; t++)
          for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
              if (dx == 0 && dz == 0) {
                b(centre, t, -9, AIR);
                continue;
              }
              place(
                  centre + dx,
                  t,
                  -9 + dz,
                  t == 19 || t == 16 || t == 11 ? PLINTH
                      : t == 18 || dz == 1 && t == 7 ? LIMESTONE
                      : dz == 1 && t == 9 ? roof + "s" : masonry);
            }
      }
    }

    void windingHouse() {
      for (int x = -5; x <= 5; x++)
        for (int z = -8; z <= 5; z++) {
          boolean face = z == 5 || z == -8;
          boolean edge = Math.abs(x) == 5;
          if (!face && !edge) continue;
          int dist = face ? Math.abs(x) : Math.abs(z + 2);
          boolean pier = edge && face || dist == 3 || dist == 5;
          for (int t = 0; t <= 17; t++) {
            if (face && z == 5 && dist <= 2 && t <= 3) continue;
            if (edge && z <= 1 && z >= -4 && t <= 4) continue;
            String material =
                t == 0
                    ? PLINTH
                    : t == 6 || t == 16
                        ? LIMESTONE
                        : t == 7 || t == 17
                            ? FRAME
                            : !pier && ((t >= 2 && t <= 4) || (t >= 9 && t <= 14)) ? sash : masonry;
            if (face && z == 5 && dist <= 2 && t <= 5) material = t == 4 ? FRAME : masonry;
            if (edge && !face && t >= 9 && t <= 14
                && (z == 0 || dist == 4 && t <= 11 || dist <= 2 && t >= 13)) material = masonry;
            if (edge && (z == 2 || z == 4) && t >= 2 && t <= 4) material = masonry;
            place(x, t, z, material);
          }
        }
      for (int a : new int[] {-1, 1}) {
        for (int x : new int[] {3, 5})
          for (int t = 0; t <= 17; t++) {
            if (x == 3 && (t == 2 || t == 3)) {
              part(x * a, t, 6, iron, "metal_girder");
              if (t == 3) lampBlock(x * a, t, 5);
            } else if (t == 15 && x == 5) {
              place(x * a, t, 6, "brass_casing");
              lampBlock(x * a, t, 5);
            } else {
              place(x * a, t, 6,
                  t == 0 || t == 17 ? PLINTH : t == 6 || t == 16 ? LIMESTONE : masonry);
            }
          }
        for (int z = -7; z <= 4; z++) for (int t : new int[] {7, 15}) lintel(a * 4, t, z, false);
        if (!MineEquipment.AVAILABLE) {
          for (int t = 6; t < 15; t++) part(a * 2, t, 0, CHAIN, "metal_girder");
          place(a * 2, 15, 0, FRAME);
        }
        for (int z = -3; z <= 2; z++) {
          place(a * 3, 0, z, FRAME);
          place(a * 3, 1, z, sash);
        }
      }
      for (int x = -6; x <= 6; x++) {
        int rise = 6 - Math.abs(x);
        for (int z = -9; z <= 7; z++) {
          if (Math.abs(x) < 6 && (z == -8 || z == 5))
            for (int t = 0; t < rise; t++)
              place(
                  x, 18 + t, z, t == 0 ? LIMESTONE : Math.abs(x) <= 1 && t <= 3 ? FRAME : masonry);
          if (x == 0) place(x, 18 + rise, z, roof + "s");
          else slope(x, 18 + rise, z, x < 0 ? Direction.EAST : Direction.WEST);
        }
        if (Math.abs(x) <= 3) {
          for (int z = 6; z <= 7; z++) part(x, 5, z, DEEPSLATE_TILE_SLAB, roof + "_slab");
          if (Math.abs(x) == 3)
            part(x, 4, 6, iron, "metal_girder", "x", "true", "bottom", "true", "top", "true");
          else lintel(x, 4, 6, true);
        }
        if (Math.abs(x) <= 5) for (int z = -7; z <= 4; z++) place(x, 17, z, METAL);
      }
      for (int x : new int[] {-2, 2})
        for (int z : new int[] {-5, 2}) hangingLight(x, 12, z, 4);
      part(0, 20, 5, trim, "brass_encased_shaft", "axis", "z");
      part(0, 20, 6, trim, "flywheel", "axis", "z");
      for (int x = -3; x <= 3; x++) {
        place(x, 0, -3, FRAME);
        place(x, 1, -3, sash);
      }
    }

    void oreHouse() {
      int c = freightX;
      int crown = 11;
      int r = MineEquipment.AVAILABLE ? 4 : 2;
      for (int x = -r; x <= r; x++)
        for (int z = -r; z <= r; z++) {
          if (Math.abs(x) < r && Math.abs(z) < r) {
            fill(c + x, 0, z, c + x, crown, z, AIR);
            continue;
          }
          boolean corner = Math.abs(x) == r && Math.abs(z) == r;
          for (int t = -1; t <= crown; t++) {
            if (z == r && Math.abs(x) <= 1 && t >= 2 && t <= 4) continue;
            boolean sharedWall = MineEquipment.AVAILABLE && x == -r * freightSide && t > 5;
            String face =
                t == 0 ? PLINTH : t < 0 || t == 5 || t == crown ? FRAME
                    : t == crown - 1 ? LIMESTONE : corner || sharedWall ? masonry : sash;
            place(c + x, t, z, face);
          }
        }
      int roofRadius = Math.max(3, r);
      int eave = r + 1;
      for (int x = -roofRadius; x <= roofRadius; x++)
        for (int z = -eave; z <= eave; z++) {
          if (MineEquipment.AVAILABLE && x == -r * freightSide && z == -eave) continue;
          int rise = roofRadius - Math.abs(x);
          if (Math.abs(z) == r) for (int n = 0; n < rise; n++) place(c + x, crown + 1 + n, z, masonry);
          if (x == 0) place(c, crown + 1 + rise, z, roof + "s");
          else slope(c + x, crown + 1 + rise, z, x < 0 ? Direction.EAST : Direction.WEST);
        }
      hangingLight(c, crown, 0, roofRadius);
      if (MineEquipment.AVAILABLE) {
        // Mirror the inside corner when the freight wing is on the right.
        int valley = c - r * freightSide;
        for (int z = -4; z < 0; z++) place(valley, crown + 1, z, roof + "s");
        part(valley, crown + 1, 0, DEEPSLATE_TILE_STAIRS, roof + "_stairs",
            "facing", freightSide < 0 ? "west" : "east",
            "shape", freightSide < 0 ? "inner_right" : "inner_left");
        // Match the continuous light stone belt and unlettered freight lintel.
        for (int i=-r;i<=r;i++)
          for (int edge : new int[]{-r,r}) {
            place(c+i,4,edge,LIMESTONE);
            place(c+edge,4,i,LIMESTONE);
          }
      } else {
        for (int x : new int[]{-1,1}) {
          for (int z : new int[]{-1,1}) place(c+x,11,z,FRAME);
          place(c+2*x,4,r,"brass_casing");
          lampBlock(c+2*x,4,r-1);
        }
        for (int x=-1;x<=1;x++) place(c+x,1,r,sash);
        v(c, 5, 3, SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH));
        signText(c, h + 5, 3, "ORE HOIST", "Automatic", "Freight", "only");
        place(18 * freightSide, 0, 4, FRAME);
        place(18 * freightSide, 1, 4, "brass_casing");
        v(18 * freightSide, 2, 4, SPRUCE_SIGN.defaultBlockState());
        signText(18 * freightSide, h + 2, 4, "STATUS", "Right-click", "block below", "");
      }
    }

    // The siding stays open for player-built transfer equipment.
    void platform() {
      int f = freightSide;
      for (int a : new int[]{-18, 18}) {
        place(a*f, 0, 11, FRAME);
        for (int t : new int[]{1,2}) {
          place(a*f, t, 11, "track_signal");
          var signal = world.getBlockEntity(s.at(a*f, h+t, 11));
          if (signal != null) signal.getPersistentData().putBoolean("terra_mines:unbound", true);
        }
      }
      for (int a = 16; a <= 17; a++) {
        place(a * freightSide, 0, 11, FRAME);
        place(a * freightSide, 1, 11, a == 17 ? "track_station" : "brass_casing");
      }
      v(16 * freightSide, 2, 11, SPRUCE_SIGN.defaultBlockState());
      signText(16 * freightSide, h + 2, 11, "ORE EXPRESS", "Click: route", "Sneak: run", "or stop");
    }

    void build() {
      yard();
      wing(-freightSide, 17);
      wing(freightSide, 13);
      windingHouse();
      oreHouse();
      for (int c : new int[]{0, freightX})
        for (int x = -2; x <= 2; x++)
          for (int z = -2; z <= 2; z++)
            place(c+x, -1, z, Math.max(Math.abs(x),Math.abs(z)) == 2 ? FRAME : METAL);
      // The surface seal marks the two future openings before either car is unlocked.
      landingBorder(0, h, null);
      landingBorder(freightX, h, null);
      b(-2, 0, 7, RestorationBench.BLOCK.get());
      v(-3, 1, 7, SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH));
      signText(-3, h + 1, 7, RestorationBench.INSTRUCTIONS);
      for(int x=-PAD;x<=PAD;x++){
        for(int dz=-3;dz<=3;dz++)
          place(x,-1,TRACK_Z+dz,Math.abs(dz)<=1?"cut_scoria":"polished_cut_andesite");

      }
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

  // The shaft owner places the full frame. Adjacent chunks can decorate later.
  private boolean insideOreShaft(int x, int z) {
    int radius = MineEquipment.AVAILABLE ? 5 : 2;
    return Math.abs(x - s.freightCenter()) <= radius && Math.abs(z) <= radius;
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
        // The ore shaft continues straight through the roof of the cistern.
        if (insideOreShaft(x, z)) continue;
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

  private void machineShop(int half) {
    if (!MineEquipment.AVAILABLE) return;
    boolean wet = kind == Kind.FLOOD, mill = kind == Kind.COPPER;
    String casing = wet ? "copper_casing" : mill ? "brass_casing" : "andesite_casing";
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
                industrial ? WAXED_WEATHERED_COPPER_TRAPDOOR : SPRUCE_TRAPDOOR, Direction.NORTH));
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
        if (!MineEquipment.AVAILABLE) detail(xx + j, 0, 4, j == 0 ? CRAFTING_TABLE : BARREL);
      }
      detail(xx, 1, goods, BARREL);
      detail(xx - 1, 1, goods, LANTERN);
      if (!MineEquipment.AVAILABLE) detail(xx + 1, 1, 4, LANTERN);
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
    // Keep the chains free through every ring.
    put(-2, h, -2, strut);
    for (int x : new int[] {-2, 2}) put(x, h, 0, CHAIN);
  }

  private void landing(int h) {
    boolean pine = kind == Kind.PINE, metal = kind == Kind.COPPER;
    Block band = metal ? WAXED_CUT_COPPER : pine ? STRIPPED_SPRUCE_LOG : CHISELED_STONE_BRICKS;
    Block lintel = metal ? WAXED_WEATHERED_CUT_COPPER : pine ? SPRUCE_WOOD : DARK_OAK_WOOD;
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
      // Worldgen keeps a pending placeholder even after materializing the sign.
      // Keep only the real sign so removing it cannot leave a stale block entity.
      var pos = sign.getBlockPos();
      if (world instanceof WorldGenRegion && world.getChunk(pos) instanceof ProtoChunk chunk
          && !(chunk instanceof ImposterProtoChunk)) {
        chunk.removeBlockEntity(pos);
        chunk.setBlockEntity(sign);
      }
    }
  }

  // Finish the freight car after the shaft has been cleared.
  private void oreShaft() {
    int c = s.freightCenter();
    if (MineEquipment.AVAILABLE) {
      new CreateHoist().freight(c);
      buildCar(c, s.top, true);
      return;
    } else {
      box(c-1, s.top-1, -1, c+1, s.top-1, 1, AIR);
      vanillaOreShaft(c);
    }
    spawnFreight();
  }

  private void vanillaOreShaft(int c) {
    for (int u = -2; u <= 2; u++)
      for (int z = -2; z <= 2; z++) {
        boolean edge = Math.max(Math.abs(u), Math.abs(z)) == 2;
        put(c + u, y - 2, z, brick);
        put(c + u, y - 1, z, DEEPSLATE_TILES);
        for (int h = y; h < s.top; h++) {
          int t = h - y;
          if (!edge) {
            put(c + u, h, z, AIR);
            continue;
          }
          if (z == 2 && Math.abs(u) == 2 && t <= 7) {
            put(
                c + u,
                h,
                z,
                t == 0 || t == 5 || t == 6 ? WAXED_CUT_COPPER : t == 3 ? OCHRE_FROGLIGHT : brick);
            continue;
          }
          if (z == 2 && Math.abs(u) < 2 && t == 6) {
            set(c + u, h, z, stock("railway_casing",POLISHED_DEEPSLATE));
            continue;
          }
          if (z == 2 && Math.abs(u) < 2 && t < 6) {
            if (t == 0 || t == 1)
              set(
                  c + u,
                  h,
                  z,
                  t == 0
                      ? stock("railway_casing", POLISHED_DEEPSLATE)
                      : stock("industrial_iron_window", GLASS));
            else put(c + u, h, z, AIR);
            continue;
          }
          if (Math.abs(u) == 2 && z == 0) {
            set(c + u, h, z, stock("metal_girder",POLISHED_DEEPSLATE));
            put(c + u + Integer.signum(u), h, z, brick);
          } else if (z == -2 && u == 0 && t % 12 == 3) put(c + u, h, z, OCHRE_FROGLIGHT);
          else
            put(
                c + u,
                h,
                z,
                t % 12 == 6
                    ? WAXED_CUT_COPPER
                    : Math.abs(u) == 2 && Math.abs(z) == 2 ? POLISHED_DEEPSLATE : brick);
        }
      }
  }

  private void spawnFreight() {
    var lift = FreightLift.TYPE.get().create(world.getLevel());
    if (lift != null) {
      lift.park(s);
      world.addFreshEntity(lift);
    }
  }

  private void transferHall() {
    int side = s.freightSide();
    int lip = kind == Kind.COPPER ? 5 : 7;
    if (x1 < Math.min(side * 9, side * 23)
        || x0 > Math.max(side * 9, side * 23)
        || z0 > lip
        || z1 < -4) return;
    Block trim = kind == Kind.FLOOD ? WAXED_WEATHERED_CUT_COPPER : WAXED_CUT_COPPER;
    // High gallery, inset copper ribs and a continuous protected inspection walk.
    for (int a = 9; a <= 23; a++) {
      int x = a * side;
      for (int z = -4; z <= lip; z++) {
        if (insideOreShaft(x, z)) continue;
        boolean outer = z == -4 || a == 23 || a == 9 && z < 0;
        if (z == lip && a <= 13) continue;
        detail(x, -2, z, brick);
        detail(x, -1, z, (z == 4 && a % 2 == 0 || z == 3 && a >= 18) ? trim : floor);
        for (int t = 0; t <= 9; t++) {
          boolean rib = a == 10 || a == 14 || a == 18 || a == 22;
          Block mat =
              t == 9
                  ? wall
                  : outer ? ((t == 1 || t == 6) ? trim : brick) : t == 8 && rib ? brick : AIR;
          if (z >= lip - 1 && t >= 6) mat = t == 6 ? brick : wall;
          if (z == -3 && rib) mat = t == 0 || t == 6 ? trim : brick;
          if (z == -3 && rib && t == 3) mat = OCHRE_FROGLIGHT;
          detail(x, t, z, mat);
        }
        if (a <= 17 && z == -2) {
          detail(x, 5, z, stock("industrial_iron_block",POLISHED_DEEPSLATE));
          detail(x, 6, z, stock("industrial_iron_window",GLASS));
        }
      }
    }
    for (int a : new int[] {10, 14, 18, 22}) {
      int x = a * side;
      for (int t = 0; t <= 7; t++)
        detail(x, t, 2, t == 0 || t == 5 ? trim : t == 3 ? OCHRE_FROGLIGHT : brick);
      for (int t = 6; t <= 7; t++)
        for (int f : new int[] {-1, 1})
          if (a + f < 23) detail((a + f) * side, t, 2, t == 6 ? trim : brick);
      detail(x, 5, 3, CHAIN);
      detail(x, 4, 3, LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }
    for (int a = 10; a <= 22; a++) {
      detail(a * side, 7, 2, brick);
      detail(a * side, 8, 2, wall);
      if (a >= 18) detail(a * side, 6, 2, stock("railway_casing",POLISHED_DEEPSLATE));
    }
    for (int a = 15; a <= 17; a++) {
      detail(a * side, 0, 3, POLISHED_DEEPSLATE);
      detail(a * side, 1, 2, brick);
      detail(a * side, 2, 2, trim);
    }
    detail(side * 16, 1, 3, AIR);
    detail(side * 15, 1, 3, LEVER.defaultBlockState().setValue(LeverBlock.FACING, Direction.SOUTH));
    detail(side * 17, 1, 3, stock("brass_casing",WAXED_CHISELED_COPPER));
    for (int a = 15; a <= 17; a++) {
      int x = a * side;
      detail(
          x,
          2,
          3,
          SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH));
      if (local(x, 3)) {
        if (a == 15) signText(x, y + 2, 3, "BRAKE", "On = hold", "Off = auto", "");
        if (a == 16) signText(x, y + 2, 3, "ORE HOIST", "Place barrel", "below", "↓");
        if (a == 17) signText(x, y + 2, 3, "STATUS", "Empty hand", "Click plate", "↓");
      }
    }
  }

  // Clear the former six-block roof over the track while leaving rail, curve
  // anchors, train clearance and the two platform interfaces untouched.
  private void transferArch() {
    int side = s.freightSide();
    int far = kind == Kind.COPPER ? 15 : 13;
    // Both the station portal and the old tunnel had corbels one block
    // inside the track opening. Their piers are now part of the taller arch.
    int lip = kind == Kind.COPPER ? 5 : 7;
    for (int a : new int[] {14, 18}) detail(a * side, 4, lip + 1, AIR);
    for (int a = 14; a <= 24; a++) {
      int x = a * side;
      boolean rib = a == 14 || a == 18 || a == 22 || a == 24;
      for (int z = 4; z <= far; z++) {
        if (!local(x, z)) continue;
        int edge = Math.min(z - 2, far - z);
        int arch = 9 - Math.max(0, 3 - edge);
        for (int t = 5; t <= 10; t++) {
          Block b =
              a == 24 || a == 14 && z > 4 && t >= 6 || z == far || t > arch
                  ? wall
                  : t == arch ? (rib ? brick : DEEPSLATE_TILES) : AIR;
          if (t == 5 && a == 24 && z != far) b = brick;
          if (t == arch && edge == 1 && rib) b = WAXED_CUT_COPPER;
          detail(x, t, z, b);
        }
        if (rib && a != 24 && a != 14 && z == 9) {
          detail(x, 8, z, CHAIN);
          detail(x, 7, z, LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
      }
    }
    if (MineEquipment.AVAILABLE) return;
    for (int a = 10; a <= 22; a++) {
      int x = a * side;
      if (a < 18) {
        detail(x, 5, 2, brick);
        detail(x, 5, 3, stock("industrial_iron_block",POLISHED_DEEPSLATE));
        detail(x, 6, 3, stock("industrial_iron_window",GLASS));
      }
      if (a == 18 || a == 22) {
        for (int t = 0; t <= 5; t++)
          detail(x, t, 3, stock(t==0||t==5?"railway_casing":"metal_girder",POLISHED_DEEPSLATE));
        for (int t = 5; t < 8; t++) detail(x, t, 4, CHAIN);
        detail(x, 4, 4, LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
      }
      if (a >= 18) detail(x, 6, 3, WAXED_CUT_COPPER);
    }
    for (int a : new int[]{12, 16}) {
      detail(a * side, 4, 2, WAXED_CHISELED_COPPER);
      detail(a * side, 4, 3, stock("brass_casing",WAXED_CHISELED_COPPER));
    }
  }

  // Copper Crown's open landing, measured from the passenger guide centre.
  // Mirror with the freight wing. The shaft interiors remain reserved until
  // both the concourse and the service exit are ready.
  private void concourse(int half) {
    int f = s.freightSide();
    boolean copper = kind == Kind.COPPER;
    int lo = f < 0 ? -23 : -half, hi = f < 0 ? half : 23;
    if (x1 < lo || x0 > hi || z1 < -6 || z0 > 14) return;
    clip(lo,y,-6,hi,y+9,-6,wall);
    clip(lo,y,-5,lo,y+8,5,wall);
    clip(hi,y,-5,hi,y+8,5,wall);
    clip(lo+1,y,-5,hi-1,y+8,5,AIR);
    clip(lo,y+9,-5,hi,y+9,5,wall);
    for (int x=lo+1; x<hi; x++) {
      if (Math.abs(x) >= half) {
        clip(x,y-2,-5,x,y-2,5,wall);
        clip(x,y-1,-5,x,y-1,5,floor);
      }
      detail(x,5,5,steps(DEEPSLATE_BRICK_STAIRS,Direction.NORTH,true));
      boolean pier = copper && (x == -8*f || x == -13*f);
      clip(x,y+6,5,x,y+8,5,pier ? POLISHED_DEEPSLATE : DEEPSLATE_TILES);
      if (pier) detail(x,6,5,WAXED_CUT_COPPER);
    }
    if (copper) {
      clip(-half*f,y,5,-half*f,y+5,5,POLISHED_DEEPSLATE);
      detail(-half*f,0,5,WAXED_CUT_COPPER);
      detail(-half*f,2,5,CHISELED_DEEPSLATE);
      detail(-half*f,4,5,WAXED_CUT_COPPER);
      freightVault(f);
    }
    for (int a : new int[]{7,11})
      for (int z : new int[]{-3,2}) pendant(a*f,8,z,2);
    bracketLamp(9*f,-5,Direction.NORTH);
    bracketLamp(-(half-4)*f,-5,Direction.NORTH);
    bracketLamp(-(half-1)*f,0,f < 0 ? Direction.EAST : Direction.WEST);
  }

  private void bracketLamp(int x,int z,Direction facing) {
    detail(x,5,z,steps(DEEPSLATE_BRICK_STAIRS,facing,false));
    if (local(x,z)) lamp(x,y+4,z);
  }

  // Extend the stepped ceiling across both tracks on the freight side.
  private void freightVault(int f) {
    detail(14*f,4,14,AIR);
    for (int a=15; a<=23; a++) {
      int x=a*f;
      for (int z=6; z<=14; z++) {
        int rise = Math.min(z-6,14-z);
        boolean pendant = (a==18 || a==22) && rise==1;
        int arch = Math.min(9,6+rise);
        clip(x,y+4,z,x,y+arch-1,z,AIR);
        detail(x,arch,z,arch==9 ? DEEPSLATE_BRICKS.defaultBlockState() :
            steps(DEEPSLATE_BRICK_STAIRS,z<10 ? Direction.NORTH : Direction.SOUTH,true));
        if (arch<9) clip(x,y+arch+1,z,x,y+8,z,z==14 ? wall : DEEPSLATE_TILES);
        if (rise==2) detail(x,9,z,DEEPSLATE_BRICKS);
        if (pendant) {
          detail(x,7,z,WAXED_CUT_COPPER);
          pendant(x,6,z,2);
        }
      }
    }
  }

  // Only the outer row of the fixed 9x9 sill is painted. Keep the same diagonal
  // across corners and rotate the whole pattern with the local building axes.
  private BlockState borderState(int c,int h,BlockState fallback) {
    return net.minecraft.core.registries.BuiltInRegistries.BLOCK
        .getOptional(net.minecraft.resources.ResourceLocation.parse("railways:yellow_hazard_stripes_diagonal_on_black"))
        .map(block -> block.defaultBlockState()
            .trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH))
        .orElseGet(()->MineEquipment.AVAILABLE ? LiftBarrier.STRIPES.get().defaultBlockState() : fallback);
  }

  private void landingBorder(int c, int h, BlockState fallback) {
    var border=borderState(c,h,fallback);
    if (border == null) return; // Preserve the original sealed floor without Steam 'n' Rails.
    for (int x = -4; x <= 4; x++)
      for (int z = -4; z <= 4; z++)
        if (Math.max(Math.abs(x), Math.abs(z)) == 4) set(c + x, h - 1, z, border);
  }

  // Use the same geometry for every stop, including the two end landings.
  // All vertical members lie outside the five-by-five moving envelope.
  private final class CreateHoist {
    final BlockState frame = MineEquipment.part("railway_casing");
    final BlockState steel = MineEquipment.part("industrial_iron_block");
    final BlockState light = MineEquipment.part("rose_quartz_lamp", "powering", "true");
    final BlockState lining = MineEquipment.part(switch (kind) {
      case PINE -> "small_ochrum_bricks";
      case COPPER -> "small_crimsite_bricks";
      case FLOOD -> "cut_tuff_bricks";
    });

    final BlockState cross = MineEquipment.part("metal_girder", "x", "true");
    final BlockState base = MineEquipment.part("polished_cut_deepslate");

    final BlockState along = MineEquipment.part("metal_girder", "z", "true");
    final BlockState joint = MineEquipment.part("metal_girder", "x", "true", "z", "true");
    final BlockState uprightJoint = MineEquipment.part("metal_girder", "x", "true",
        "top", "true", "bottom", "true");

    final BlockState cornerPost = MineEquipment.part("metal_girder", "top", "true", "bottom", "true");
    final BlockState cornerJoint = MineEquipment.part("metal_girder", "x", "true", "z", "true",
        "top", "true", "bottom", "true");

    // The outer columns join every horizontal ring below the solid sill.
    // Only the four inner guides continue through the floor into the building.
    void perimeter(int c, int h, boolean ring) {
      for (int side : new int[]{-1, 1}) {
        int edge = 4 * side;
        if (ring) {
          for (int i = -3; i <= 3; i++) {
            set(c + i, h, edge, cross);
            set(c + edge, h, i, Math.abs(i) == 2 ? joint : along);
          }
        }
        for (int z : new int[]{-4, 4}) {
          if (h < s.top - 1) set(c + edge, h, z, ring ? cornerJoint : cornerPost);
          else if (ring) set(c + edge, h, z, joint);
        }
        for (int z : new int[]{-2, 2})
          set(c + 3 * side, h, z, ring ? uprightJoint : cornerPost);
      }
    }

    // Both landings now have a continuous sill around the guides and contact.
    void sill(int c, int h) {
      landingBorder(c, h, steel);
      for (int x = -3; x <= 3; x++)
        for (int z = -3; z <= 3; z++) {
          if (Math.max(Math.abs(x), Math.abs(z)) <= 2
              || Math.abs(x) == 3 && Math.abs(z) == 2 || x == 0 && z == 3) continue;
          set(c + x, h - 1, z, steel);
        }
    }

    void bore(int c, int[] stops, int from, int to) {
      if (from == y) {
        box(c - 5, y - 2, -5, c + 5, y - 1, 5, base.getBlock());
        box(c - 2, y - 1, -2, c + 2, y - 1, 2, AIR);
      }
      for (int h = from; h < to; h++) {
        int phase = Math.floorMod(s.top - h, 10);
        for (int x = -5; x <= 5; x++)
          for (int z = -5; z <= 5; z++) {
            boolean wall = Math.abs(x) == 5 || Math.abs(z) == 5;
            BlockState state = wall ? phase == 0 ? frame : lining : AIR.defaultBlockState();
            if (Math.abs(x) == 5 && z == 0 && (phase == 3 || h == y + 2)) state = light;
            set(c + x, h, z, state);
          }
        boolean ring = phase == 5 && h >= y + 9;
        for (int stop : stops)
          if (h >= stop - 1 && h <= stop + 4) ring = h == stop + 4;
        perimeter(c, h, ring);
      }
      if (to == s.top) for (int h : stops) sill(c, h);
    }

    void passenger() {
      int h = s.top;
      box(-4, h, -4, 4, h + 3, 4, AIR);
      for (int t = 0; t <= 4; t++) perimeter(0, h + t, false);
      contact(0, y);
      contact(0, h);
    }

    // Open the four walls from the sill up to the steel collar. Never
    // write through a parked car, the controls, or the moving guide lines.
    void openLanding(int c) {
      for (int x=-5; x<=5; x++)
        for (int z=-5; z<=5; z++) {
          if (Math.max(Math.abs(x),Math.abs(z)) != 5) continue;
          for (int t=0; t<=8; t++) {
            BlockState state = AIR.defaultBlockState();
            if (c != 0 && x == 5*s.freightSide()) state = wall.defaultBlockState();
            else if (z==5 && t>=5) state = t==5
                ? steps(DEEPSLATE_BRICK_STAIRS,Direction.NORTH,true)
                : DEEPSLATE_TILES.defaultBlockState();
            set(c+x,y+t,z,state);
          }
          set(c+x,y+9,z,steel);
        }
      lamp(c,y+8,-5);
      set(c,y+7,4,steps(DEEPSLATE_BRICK_STAIRS,Direction.SOUTH,false));
      lamp(c,y+6,4);
      if (c==0) lamp(-5*s.freightSide(),y+8,0);
      else put(c+4*s.freightSide(),y+5,0,LANTERN);
    }

    void contact(int c, int h) {
      // Carry the warning floor through the passenger doorways beyond the sill.
      if (h == s.top && c == 0)
        for (var slot : LiftBarrier.ENTRANCES)
          set(slot.x(),h-1,slot.z(),borderState(c,h,steel));
      set(c, h - 1, 3, MineEquipment.part("elevator_contact", "facing", "north"));
      var be = world.getBlockEntity(s.at(c, h - 1, 3));
      if (be != null) {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("ShortName", h == s.top ? "00" : "01");
        tag.putString("LongName", h == s.top ? "Surface" : "Mines");
        be.loadCustomOnly(tag, world.registryAccess());
      }
      set(c + 1, h - 1, 3, steel);
      set(c + 1, h, 3, STONE_BUTTON.defaultBlockState()
          .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
    }

    void freight(int c) {
      for (int h = s.top; h <= s.top + 4; h++) perimeter(c, h, false);
      // The freight tower uses its limestone belt as the header.
      // Leave room for a player-built dock.
      box(c - 2, s.top, 4, c + 2, s.top + 3, 4, AIR);
      contact(c, y);
      contact(c, s.top);
    }
  }

  private void buildCar(int x, int h, boolean freight) {
    GirderMotion.glue(world, s.at(x, h, 0));
    for (var part : GirderDrive.starter(freight)) {
      var p = part.offset();
      set(x + p.getX(), h + p.getY(), p.getZ(), part.state());
    }
  }

  private void shaft() {
    if (MineEquipment.AVAILABLE) {
      new CreateHoist().passenger();
      buildCar(0, s.top, false);
      return;
    } else vanillaShaft();
    // A real, saved vehicle at the abandoned landing, accessible for repairs.
    var car = MineLift.TYPE.get().create(world.getLevel());
    if (car != null) {
      car.park(s, s.top);
      world.addFreshEntity(car);
    }
  }
  private void vanillaShaft() {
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
    }
    for (int h : s.levels()) {
      box(-2, h - 1, 2, 2, h - 1, 4, floor);
      box(-2, h, 2, 2, h + 3, 4, AIR);
      for (int sign : new int[] {-1, 1}) box(2 * sign, h, 3, 2 * sign, h + 3, 3, post);
      box(-2, h + 3, 3, 2, h + 3, 3, post);
      lamp(-1, h + 2, 3);
      put(2, h + 1, 3, LODESTONE);
      put(2, h, 3, MineLift.indicator(0));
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
          "Click to ride");
      landing(h);
      // Keep the platform edge level with the landing.
      box(-2, h - 1, 1, -2, h - 1, 2, floor);
      if (h == s.top) {
        if (MineEquipment.AVAILABLE) {
          var column = stock("railway_casing", post).getBlock();
          for (int x : new int[] {-2, 2}) {
            box(x, h, 2, x, h + 2, 2, column);
            put(x, h + 3, 3, column);
            put(x, h + 3, 4, column);
          }
          for (int x = -1; x <= 1; x++) {
            set(x, h + 3, 4, stock("metal_girder", post, "x", "true"));
            put(x, h + 3, 3, column);
          }
        }
        // Cap the shaft against drifting snow, keep the winding chains visible.
        box(
            -2,
            h + 5,
            -2,
            2,
            h + 5,
            2,
            stock("industrial_iron_block", kind == Kind.PINE ? SPRUCE_PLANKS : DEEPSLATE_TILES)
                .getBlock());
        for (int sign : new int[] {-1, 1}) box(sign * 2, h + 3, -2, sign * 2, h + 4, 2, post);
        box(-2, h, -1, -2, h + 1, -1, AIR);
        box(-2, h, 1, -2, h + 1, 1, AIR);
      }
    }
  }
}
