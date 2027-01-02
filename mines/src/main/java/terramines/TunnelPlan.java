package terramines;

import terramines.internal.terracore.LoadedChunks;
import static net.minecraft.world.level.block.Blocks.*;

import terramines.TrackPlanner.*;
import terramines.SurveyMenu.Problem;
import terramines.SurveyMenu.Reason;
import terramines.SurveyMenu.Route;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Draw a complete section before changing the world. Only the server owns this plan. */
final class TunnelPlan {
  private static final TagKey<Block> CREATE_TRACKS =
      TagKey.create(Registries.BLOCK, ResourceLocation.parse("create:tracks"));
  // Distinguish the required clear interior from optional walls, ceiling and bed.
  private final Set<BlockPos> boundary = new HashSet<>();
  final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
  private static final int FLAGS =
      Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
  private final Route route;
  private final Finish finish;
  private final boolean refit;
  private static final MineWorks.GalleryTrim BLACK_TRIM = new MineWorks.GalleryTrim(
      CHISELED_POLISHED_BLACKSTONE, POLISHED_BLACKSTONE, POLISHED_BLACKSTONE_BRICK_STAIRS,
      POLISHED_BLACKSTONE, CRACKED_POLISHED_BLACKSTONE_BRICKS);
  private static final MineWorks.GalleryTrim SLATE_TRIM = new MineWorks.GalleryTrim(
      CHISELED_DEEPSLATE, POLISHED_DEEPSLATE, DEEPSLATE_TILE_STAIRS,
      DEEPSLATE_TILES, DEEPSLATE_BRICKS);
  private final RailFacilities facilities;
  private final RailControls controls;
  private final Set<BlockPos> existingAnchors;
  private final Set<BlockPos> curveEnds = new HashSet<>();
  private final Set<BlockPos> crossings = new HashSet<>();
  final TrackStructures structures;

  // Terra Profunda uses these as cave floors, seams and vegetation. Keep the
  // list for terrain colors and the two drill types.
  private static final Set<Block> CAVE_MATERIALS =
      Set.of(
          GRAVEL, DIRT, CLAY, CALCITE, DRIPSTONE_BLOCK, POINTED_DRIPSTONE, SMOOTH_BASALT,
          BASALT, BLACKSTONE, PACKED_ICE, BLUE_ICE, MYCELIUM, RED_MUSHROOM, BROWN_MUSHROOM,
          MUSHROOM_STEM, RED_MUSHROOM_BLOCK, BROWN_MUSHROOM_BLOCK, ROOTED_DIRT, MOSS_BLOCK,
          MOSS_CARPET, AZALEA, AZALEA_LEAVES, SHORT_GRASS, HANGING_ROOTS, GLOW_LICHEN,
          AMETHYST_BLOCK, AMETHYST_CLUSTER, MAGMA_BLOCK);

  static boolean rock(BlockState s) {
    return s.is(BlockTags.BASE_STONE_OVERWORLD)
        || s.is(Tags.Blocks.ORES)
        || CAVE_MATERIALS.contains(s.getBlock());
  }

  // Only refits may take down old trim within the bore. Natural rock and
  // ores are never trim, including deepslate used by the original ceiling.
  private static boolean trimBlock(BlockState s) {
    return s.is(POLISHED_BLACKSTONE_BRICKS) || s.is(POLISHED_BLACKSTONE)
        || s.is(CHISELED_POLISHED_BLACKSTONE) || s.is(CRACKED_POLISHED_BLACKSTONE_BRICKS)
        || s.is(POLISHED_BLACKSTONE_BRICK_STAIRS) || s.is(DEEPSLATE_TILE_STAIRS)
        || s.is(DEEPSLATE_BRICKS) || s.is(POLISHED_DEEPSLATE) || s.is(DEEPSLATE_TILES)
        || s.is(MOSSY_STONE_BRICKS) || s.is(STRIPPED_SPRUCE_LOG) || s.is(CHISELED_DEEPSLATE)
        || s.is(OCHRE_FROGLIGHT) || s.is(GLOWSTONE) || s.is(LANTERN) || s.is(SOUL_LANTERN);
  }

  // Inherit the last support across grades and bends, including legacy steel spurs.
  private static Block support(ServerLevel l, SurveyMenu.Tip tip, MineWorks.Kind stationStyle) {
    if (tip.twin() || stationStyle == MineWorks.Kind.COPPER) return POLISHED_BLACKSTONE_BRICKS;
    for (int i = 0; i < 8; i++) {
      var p = tip.pos().relative(tip.direction(), -i).above(5);
      if (!SurveyMenu.loaded(l, p)) break;
      for (int dy = -1; dy <= 2; dy++) {
        var state = l.getBlockState(p.above(dy));
        if (state.is(POLISHED_BLACKSTONE_BRICKS) || MineEquipment.isGirder(state))
          return POLISHED_BLACKSTONE_BRICKS;
        if (state.is(DEEPSLATE_BRICKS) || state.is(MOSSY_STONE_BRICKS))
          return stationStyle == null ? state.getBlock() : MineWorks.supportBrick(stationStyle);
      }
    }
    if (stationStyle != null) return MineWorks.supportBrick(stationStyle);
    var site = MineWorks.at(l, tip.pos());
    return site == null ? DEEPSLATE_BRICKS : MineWorks.supportBrick(site.kind());
  }

  // Keep the six-block rhythm through repeated 8/16/32-block orders. The
  // starter gallery and older bench extensions both have a beam over the rail.
  static int frameAge(ServerLevel l, SurveyMenu.Tip tip, Block brick) {
    for (int i = 0; i < 6; i++) {
      var p = tip.pos().relative(tip.direction(), -i);
      if (!SurveyMenu.loaded(l, p)) break;
      if (l.getBlockState(p.above(5)).is(brick) || l.getBlockState(p.above(6)).is(brick))
        return i;
    }
    return 2;
  }

  TunnelPlan(ServerLevel l, Route r, MineWorks.Kind stationStyle) {
    this(l, r, stationStyle, Finish.DEFAULT, null, 0, false);
  }

  static Block material(ServerLevel l, SurveyMenu.Tip tip, MineWorks.Kind station, Finish f) {
    return switch (f.style()) {
      case INHERIT -> tip.existing() ? POLISHED_BLACKSTONE_BRICKS : support(l, tip, station);
      case BLACKSTONE, COPPER -> POLISHED_BLACKSTONE_BRICKS;
      case DEEPSLATE -> DEEPSLATE_BRICKS;
      case TIMBER -> STRIPPED_SPRUCE_LOG;
    };
  }

  TunnelPlan(ServerLevel l, Route r, MineWorks.Kind stationStyle, Finish finish,
      Block material, int phase, boolean refit) {
    this.finish = finish;
    this.refit = refit;
    structures = new TrackStructures(l, blocks);
    route = r;
    controls = MineTrack.get().narrow() ? new RailControls(l, blocks) : null;
    facilities = r.upgrade() ? new RailFacilities(r, blocks) : null;
    if (facilities != null) {
      existingAnchors = facilities.layout(structures);
      for (int i = -r.reach(); i <= r.reach(); i++)
        for (int k = 1; k <= 7; k++) {
          boundary.add(r.site(i, k).below());
          boundary.add(r.site(i, k).above(6));
        }
      return;
    }
    var tip = r.tip();
    Direction forward = tip.direction();
    int radius = tip.twin() ? 4 : 2;
    // A distant end may have crossed into a different mine's survey square.
    // Old untrimmed extensions can also have the wrong beam material.
    Block brick = material == null ? material(l, tip, stationStyle, finish) : material;
    int age = material != null ? phase : tip.existing() ? 0 : frameAge(l, tip, brick);
    var track = MineTrack.get();
    Map<BlockPos, BlockState> rails = new LinkedHashMap<>();
    if (track.narrow()) {
      if (r.spur() != 0) {
        curveEnds.add(r.branch(3));
        for (int sign : new int[] {-1, 1}) curveEnds.add(r.branch(0).relative(forward, sign * 3));
      }
      if (r.crossover() || r.rise() != 0 || r.turns()) {
        for (int lane = 0; lane <= (tip.twin() ? 4 : 0); lane += 4) {
          curveEnds.add(r.rail(r.crossover() ? 4 : r.anchorIn(), lane));
          curveEnds.add(r.rail(r.crossover() ? 12 : r.anchorOut(lane), lane));
        }
      }
    }
    // An existing line keeps its rails, floor, walls and fittings. Capture just the
    // new curve anchors so permissions, occupied checks and rollback cover them too.
    if (tip.existing() && track.narrow()) {
      var anchor = MineCurve.anchor(forward.getAxis() == Direction.Axis.X ? track.east() : track.south());
      if (r.crossover()) {
        for (int lane : new int[] {0, 4}) {
          rails.put(r.rail(4, lane), anchor);
          rails.put(r.rail(12, lane), anchor);
        }
      } else {
        rails.put(r.branch(0).relative(forward, -3), anchor);
        rails.put(r.branch(0).relative(forward, 3), anchor);
      }
    }
    existingAnchors = !tip.existing() ? Set.of() : track.narrow()
        ? Set.copyOf(rails.keySet()) : Set.of(r.branch(0));
    for (int i = 1; !tip.existing() && i <= r.length(); i++) {
      Direction d = r.heading(i);
      var side = d.getClockWise();
      boolean span = track.narrow() && r.rise() != 0 && i > 1 && i < r.rampEnd();
      var bed = span ? tip.pos().relative(forward, i).above(r.bedHeight(i)) : r.at(i);
      var center = bed.relative(side, tip.twin() ? 2 : 0);
      boolean pitched = span || r.rise() != 0 && !track.narrow()
          && (r.height(i + 1) > r.height(i) || r.height(i - 1) > r.height(i));
      int roof = pitched ? 6 : 5;
      structures.add(center, side, radius, roof, brick, i);
      // Keep all uprights outside the swept path of the two concentric arcs.
      boolean corner = r.turns() && Math.abs(i - r.pivot()) <= radius + 1;
      boolean frame = !corner && (i + age) % finish.spacing() == 0;
      for (int j = -radius; j <= radius; j++) {
        var p = center.relative(side, j);
        lane(p, brick, frame, roof);
      }
      if (!corner) trim(center, side, radius, roof, brick, frame);
      if (r.turns() && i == r.pivot()) {
        for (int delta = 1; delta <= radius; delta++)
          structures.add(center.relative(forward, delta), side, radius, 5, brick, i + delta);
        for (int a = -radius; a <= radius; a++)
          for (int b = -radius; b <= radius; b++)
            lane(center.offset(a, 0, b), brick, false, 5);
      }
    }
    for (int off = 0; !tip.existing() && off <= (tip.twin() ? 4 : 0); off += 4) {
      for (int i = 1; i <= r.laneLength(off); i++) {
        if (track.narrow() && (r.turns() || r.rise() != 0)
            && i > r.anchorIn() && i < r.anchorOut(off)) continue;
        Direction d = r.turns() && i > r.corner(off) ? r.exit() : forward;
        var state = d.getAxis() == Direction.Axis.X ? track.east() : track.south();
        if (r.turns() && i == r.corner(off))
          state = state.setValue(RailBlock.SHAPE, bend(forward.getOpposite(), r.exit()));
        if (!track.narrow() && r.rise() != 0
            && (r.height(i + 1) > r.height(i) || r.height(i - 1) > r.height(i))) {
          var uphill = r.height(i + 1) > r.height(i) ? d : d.getOpposite();
          state = state.setValue(RailBlock.SHAPE, switch (uphill) {
            case EAST -> RailShape.ASCENDING_EAST;
            case WEST -> RailShape.ASCENDING_WEST;
            case NORTH -> RailShape.ASCENDING_NORTH;
            case SOUTH -> RailShape.ASCENDING_SOUTH;
            default -> throw new IllegalArgumentException("Vertical track");
          });
        }
        rails.put(r.rail(i, off), state);
      }
    }
    if (r.spur() != 0) {
      var side = r.branchDirection();
      var branchRail = side.getAxis() == Direction.Axis.X ? track.east() : track.south();
      for (int i = 1; i <= Math.abs(r.spur()); i++) {
        var center = r.branch(i);
        boolean frame = i % finish.spacing() == 0;
        Block branchBrick = tip.existing() ? brick : POLISHED_BLACKSTONE_BRICKS;
        structures.add(center, forward, 2, 5, branchBrick, i);
        for (int j = -2; j <= 2; j++)
          lane(center.relative(forward, j), branchBrick, frame, 5);
        if (i >= 4) trim(center, forward, 2, 5, branchBrick, frame);
        if (!track.narrow() || i >= 3) rails.put(center, branchRail);
      }
      if (!track.narrow()) {
        var lever = LEVER.defaultBlockState()
            .setValue(LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
            .setValue(LeverBlock.FACING, side);
        blocks.put(r.branch(-1), lever);
        rails.put(r.branch(0), branchRail.setValue(RailBlock.SHAPE, bend(forward.getOpposite(), side)));
      }
    }
    structures.finish();
    blocks.putAll(rails);
  }

  private void lane(BlockPos p, Block brick, boolean frame, int roof) {
    var floor = brick == MOSSY_STONE_BRICKS ? DARK_OAK_PLANKS
        : (brick == DEEPSLATE_BRICKS && finish.style() == Style.INHERIT || brick == STRIPPED_SPRUCE_LOG) ? SPRUCE_PLANKS : POLISHED_DEEPSLATE;
    boundary.add(p.below());
    boundary.add(p.above(roof));
    blocks.put(p.below(), floor.defaultBlockState());
    for (int h = 0; h < roof; h++) blocks.put(p.above(h), AIR.defaultBlockState());
    blocks.put(p.above(roof), (frame ? brick : DEEPSLATE).defaultBlockState());
  }

  private void trim(BlockPos center, Direction side, int radius, int roof, Block brick, boolean frame) {
    boolean copper = brick == POLISHED_BLACKSTONE_BRICKS && finish.style() != Style.BLACKSTONE;
    var style = switch (finish.style()) {
      case BLACKSTONE -> BLACK_TRIM;
      case DEEPSLATE -> SLATE_TRIM;
      default -> copper ? MineWorks.COPPER_TRIM : MineWorks.TIMBER_TRIM;
    };
    int along = center.get(side.getClockWise().getAxis());
    for (var out : List.of(side, side.getOpposite())) {
      var edge = center.relative(out, radius);
      var foot = edge.relative(out);
      for (int h = -1; h <= roof; h++) boundary.add(foot.above(h));
      if (along % 4 == 0) blocks.put(edge.below(), style.edging().defaultBlockState());
      if (!frame) {
        // Replace old uprights when the player changes the frame interval.
        if (refit) for (int h = 0; h <= roof; h++)
          blocks.put(foot.above(h), DEEPSLATE.defaultBlockState());
        blocks.put(edge.above(roof), style.cornice().defaultBlockState());
        continue;
      }
      blocks.put(foot.below(), brick.defaultBlockState());
      blocks.put(foot, style.base().defaultBlockState());
      for (int h = 1; h <= roof; h++) blocks.put(foot.above(h), brick.defaultBlockState());
      if (finish.light() == Light.DEFAULT && copper && Math.floorMod(along, 18) < 6)
        blocks.put(foot.above(2), OCHRE_FROGLIGHT.defaultBlockState());
      blocks.put(foot.above(roof - 1), style.cap().defaultBlockState());
      blocks.put(edge.above(roof - 1), style.bracket(out));
    }
    if (frame) {
      var lamp = switch (finish.light()) {
        case GLOWSTONE -> GLOWSTONE.defaultBlockState();
        case FROG -> OCHRE_FROGLIGHT.defaultBlockState();
        case SOUL -> SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        default -> LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
      };
      blocks.put(center.above(roof - 1), lamp);
    }
  }

  static RailShape bend(Direction a, Direction b) {
    boolean east = a == Direction.EAST || b == Direction.EAST;
    boolean south = a == Direction.SOUTH || b == Direction.SOUTH;
    if (east) return south ? RailShape.SOUTH_EAST : RailShape.NORTH_EAST;
    return south ? RailShape.SOUTH_WEST : RailShape.NORTH_WEST;
  }

  Set<BlockPos> crossings() { return crossings; }

  Problem preview(ServerLevel l) {
    return check(l, null);
  }

  // Recheck the entire switch, including unchanged rails, immediately before payment.
  private Problem checkJunction(ServerLevel l) {
    var track = MineTrack.get();
    var axis = route.tip().direction().getAxis();
    var straight = axis == Direction.Axis.X ? track.east() : track.south();
    int reach = route.crossover() ? 4 : track.narrow() ? 3 : 1;
    for (int lane = 0; lane <= (route.tip().twin() ? 4 : 0); lane += 4) {
      for (int i = 8 - reach; i <= 8 + reach; i++) {
        var at = route.rail(i, lane);
        if (!SurveyMenu.loaded(l, at)) return new Problem(Reason.UNLOADED, at);
        var state = l.getBlockState(at);
        if (state != straight)
          return new Problem(state.is(straight.getBlock()) ? Reason.JUNCTION : Reason.STRAIGHT, at);
      }
    }
    return null;
  }

  // Merge before checking permissions. The tunnel cut also touches the approach
  // rails and sometimes plans a solid support post in their headroom.
  private Problem mergeTracks(ServerLevel l) {
    var track = MineTrack.get();
    var rail = track.east().getBlock();
    for (var entry : blocks.entrySet()) {
      var at = entry.getKey();
      if (existingAnchors.contains(at)) continue;
      var chunk = LoadedChunks.at(l, at);
      if (chunk == null) return new Problem(Reason.UNLOADED, at);
      var old = chunk.getBlockState(at);
      if (controls != null && old.hasBlockEntity() && old.is(MineEquipment.part("track_signal").getBlock())) {
        // A wider cut can graze a post on an adjacent route. Keep it and its
        // base if it is outside the new train's three-block clearance.
        var foot = at.atY(route.tip().pos().getY());
        if (facilities != null || route.rise() != 0) return new Problem(Reason.EQUIPMENT, at);
        if (at.getY() >= foot.getY() + 3) {
          entry.setValue(old);
          continue;
        }
        for (int dx = -1; dx <= 1; dx++)
          for (int dz = -1; dz <= 1; dz++) {
            var planned = blocks.get(foot.offset(dx, 0, dz));
            if (planned != null && planned.is(rail)) return new Problem(Reason.EQUIPMENT, at);
          }
        blocks.replace(foot, chunk.getBlockState(foot));
        entry.setValue(old);
        continue;
      }
      if (old.isAir() || !(old.is(rail) || old.is(BlockTags.RAILS) || old.is(CREATE_TRACKS))) continue;
      if (facilities != null) return new Problem(Reason.JUNCTION, at);
      var next = entry.getValue();
      if (next.is(rail)) {
        if (old == next) continue;
        if (curveEnds.contains(at)) return new Problem(Reason.JUNCTION, at);
        if (track.crossing(old)) {
          entry.setValue(old);
          continue;
        }
        if (!track.narrow() || !(old == track.east() && next == track.south()
            || old == track.south() && next == track.east()))
          return new Problem(Reason.JUNCTION, at);
        var diamond = MineCurve.cross(l, at, old, next);
        if (!track.crossing(diamond)) return new Problem(Reason.JUNCTION, at);
        entry.setValue(diamond);
        crossings.add(at);
      } else {
        // Never bury a line under a grade or cut through a curve's open span.
        if (at.getY() != route.tip().pos().getY() || route.rise() != 0)
          return new Problem(Reason.JUNCTION, at);
        entry.setValue(old);
        for (int h = 1; h <= 4; h++) {
          var above = at.above(h);
          var planned = blocks.get(above);
          if (planned != null && !planned.isAir()) blocks.replace(above, AIR.defaultBlockState());
        }
      }
    }
    return null;
  }

  Problem check(ServerLevel l, ServerPlayer player) {
    var tip = route.tip();
    if (tip.existing()) {
      var issue = facilities == null ? checkJunction(l) : facilities.check(l);
      if (issue != null) return issue;
    }
    var conflict = mergeTracks(l);
    if (conflict != null) return conflict;
    if (controls != null) {
      var problem = controls.plan(route, crossings);
      if (problem != null) return problem;
    }
    for (var e : blocks.entrySet()) {
      var at = e.getKey();
      if (l.isOutsideBuildHeight(at) || !l.getWorldBorder().isWithinBounds(at))
        return new Problem(Reason.WORLD_LIMIT, at);
      if (!SurveyMenu.loaded(l, at)) return new Problem(Reason.UNLOADED, at);
      if (player != null && !l.mayInteract(player, at))
        return new Problem(Reason.PROTECTED, at);
      var old = l.getBlockState(at);
      if (controls != null && old.hasBlockEntity() && old.is(MineEquipment.part("track_station").getBlock()))
        return new Problem(Reason.EQUIPMENT, at);
      if (old == e.getValue()) continue;
      if (old.is(SurveyBench.BLOCK.get())) return new Problem(Reason.BENCH, at);
      boolean railChange = old.is(MineTrack.get().east().getBlock())
          && e.getValue().is(old.getBlock());
      if (!old.isAir() && !railChange) {
        boolean refitting = refit && !old.hasBlockEntity() && old.getFluidState().isEmpty()
            && !old.is(Tags.Blocks.ORES) && trimBlock(old);
        if (!refitting) {
          // Keep solid boundaries in place. Never omit an interior clearance
          // check or quietly skip a signal, station, track or other device.
          var next = e.getValue();
          if (boundary.contains(at) && !next.isAir() && !next.hasBlockEntity()
              && !next.is(MineTrack.get().east().getBlock()) && !old.hasBlockEntity()
              && old.getFluidState().isEmpty() && old.isSolidRender(l, at)) {
            e.setValue(old);
            continue;
          }
          return new Problem(Reason.BLOCK, at, old.getBlock());
        }
      }
      if (player != null) {
        if (!old.isAir()
            && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, at, old, player)).isCanceled())
          return new Problem(Reason.DENIED, at);
        if (!e.getValue().isAir()
            && !l.getEntities(
                    (net.minecraft.world.entity.Entity) null,
                    new AABB(at),
                    entity -> !entity.isSpectator() && entity.isAlive())
                .isEmpty()) return new Problem(Reason.OCCUPIED, at);
      }
    }
    return null;
  }

  static String build(ServerPlayer p, Route r, MineWorks.Kind stationStyle) {
    var l = p.serverLevel();
    var plan = new TunnelPlan(l, r, stationStyle);
    var error = plan.check(l, p);
    if (error != null) return error.description();
    String result = commit(p, plan.blocks, r::cost, () -> plan.connect(l));
    if (result == null && r.job() == SurveyMenu.Job.MINE) MiningWorks.install(p, r);
    return result;
  }

  // Only the bare platform of a two-port freight station can be retrofitted.
  // Use the same placement events and snapshot rollback as new construction.
  static String addDocks(ServerPlayer p, Map<BlockPos, BlockState> blocks, int count) {
    var l = p.serverLevel();
    for (var at : blocks.keySet()) {
      if (!SurveyMenu.loaded(l, at) || !l.getWorldBorder().isWithinBounds(at) || l.isOutsideBuildHeight(at)
          || !l.mayInteract(p, at)) return "Dock area unavailable.";
      var old = l.getBlockState(at);
      if (!old.isAir() && !old.is(POLISHED_DEEPSLATE) && !old.is(WAXED_CUT_COPPER))
        return "Clear the third dock position first.";
      if (!old.isAir() && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, at, old, p)).isCanceled())
        return "Protected dock area.";
      if (!l.getEntities((net.minecraft.world.entity.Entity) null, new AABB(at),
          entity -> !entity.isSpectator() && entity.isAlive()).isEmpty()) return "Dock area occupied.";
    }
    java.util.function.IntUnaryOperator cost = i -> count * (i == 0 ? 4 : i == 1 ? 8 : 0);
    if (!SurveyMenu.affordable(p, cost)) return "Missing dock materials.";
    return commit(p, blocks, cost, () -> {});
  }

  static String commit(ServerPlayer p, Map<BlockPos, BlockState> blocks,
      java.util.function.IntUnaryOperator cost, Runnable connect) {
    return commit(p, blocks, cost, connect, null, false);
  }

  static String commit(ServerPlayer p, Map<BlockPos, BlockState> blocks,
      java.util.function.IntUnaryOperator cost, Runnable connect,
      List<net.minecraft.world.item.ItemStack> receipt, boolean undo) {
    return place(p,blocks,null,()->SurveyMenu.affordable(p,cost),connect,()->SurveyMenu.pay(p,cost,receipt),undo);
  }

  // Bench and XL8 builds share the same permission event, snapshot rollback and payment boundary.
  static String place(ServerPlayer p,Map<BlockPos,BlockState> blocks,CrawlerMotor builder,
      java.util.function.BooleanSupplier affordable,Runnable connect,Runnable pay,boolean undo) {
    var l=p.serverLevel();
    if (MineEquipment.AVAILABLE && CrawlerDock.busy(l, blocks.keySet(),builder)) return "XL8 working here. Recall crawler first.";
    if (l.captureBlockSnapshots || !l.capturedBlockSnapshots.isEmpty() || l.restoringBlockSnapshots)
      return "Construction busy. Try again.";
    List<BlockSnapshot> edits = new ArrayList<>();
    boolean committed = false;
    try {
      l.captureBlockSnapshots = true;
      try {
        // Disconnect new Create anchors as track-to-track changes first. Create
        // suppresses curve item drops in this case, so refunds cannot duplicate them.
        if (undo && MineTrack.get().narrow()) for (var at : blocks.keySet()) {
          var current = l.getBlockState(at);
          if (current.is(MineTrack.get().east().getBlock()) && current != MineCurve.straight(current)
              && !l.setBlock(at, MineCurve.straight(current), FLAGS))
            return "Could not disconnect the curve.";
        }
        for (var e : blocks.entrySet()) {
          if (l.getBlockState(e.getKey()) != e.getValue()
              && !l.setBlock(e.getKey(), e.getValue(), FLAGS)) return "Could not place the tunnel.";
        }
      } finally {
        l.captureBlockSnapshots = false;
        edits.addAll(l.capturedBlockSnapshots);
        l.capturedBlockSnapshots.clear();
      }
      if (edits.isEmpty()
          || EventHooks.onMultiBlockPlace(p, edits, Direction.UP)
          || !affordable.getAsBoolean()) return "Construction cancelled. No materials spent.";
      for (var snapshot : edits) {
        BlockPos at = snapshot.getPos();
        var state = snapshot.getCurrentState();
        state.onPlace(l, at, snapshot.getState(), false);
        l.markAndNotifyBlock(at, l.getChunkAt(at), snapshot.getState(), state, FLAGS, 512);
      }
      connect.run();
      pay.run();
      committed = true;
    } catch (RuntimeException ex) {
      com.mojang.logging.LogUtils.getLogger()
          .error("Mine extension failed at {}", p.blockPosition(), ex);
      return "Construction failed. No materials spent.";
    } finally {
      if (!committed) {
        l.restoringBlockSnapshots = true;
        try {
          for (var change : edits.reversed()) change.restore(FLAGS);
        } finally {
          l.restoringBlockSnapshots = false;
        }
      }
    }
    if (builder==null) l.playSound(null, p.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, .5f, 1.1f);
    return null;
  }

  void connect(ServerLevel l) {
    var r = route;
    if (MineTrack.get().narrow()) {
      if (facilities != null) facilities.connect(l);
      controls.attach(l);
      if (r.spur() != 0) {
        var head = r.branch(3);
        var back = Vec3.atLowerCornerOf(r.branchDirection().getOpposite().getNormal());
        for (int sign : new int[] {-1, 1}) {
          var at = r.branch(0).relative(r.exit(), sign * 3);
          var tangent = Vec3.atLowerCornerOf(r.exit().getNormal()).scale(-sign);
          MineCurve.connect(l, at, head, tangent, back, true);
          MineCurve.connect(l, head, at, back, tangent, false);
        }
      }
      for (int off : new int[] {0, 4}) {
        if (off != 0 && !r.tip().twin()) break;
        var side = r.tip().direction().getClockWise();
        if (r.crossover() || r.rise() != 0 || r.turns()) {
          var a = r.rail(r.crossover() ? 4 : r.anchorIn(), off);
          var b = r.crossover() ? r.rail(12, 4 - off) : r.rail(r.anchorOut(off), off);
          var enter = Vec3.atLowerCornerOf(r.tip().direction().getNormal());
          var exit = Vec3.atLowerCornerOf(r.exit().getOpposite().getNormal());
          MineCurve.connect(l, a, b, enter, exit, true);
          MineCurve.connect(l, b, a, exit, enter, false);
        }
        var start = r.tip().pos().relative(side, off);
        l.scheduleTick(start, MineTrack.get().east().getBlock(), 2);
      }
    }
  }
}
