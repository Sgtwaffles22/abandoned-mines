package terramines;

import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlock;
import com.simibubi.create.content.trains.entity.*;
import com.simibubi.create.content.trains.graph.TrackGraph;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/** Only reached on the live server when both optional mods have registered narrow rails. */
public final class MineEngine {
  private MineEngine() {}

  // The seven-block deck overhangs the running gear by one block at each end.
  private static final int END = WagonLayout.LONG.end;
  private static final int BOGEY_OFFSET = WagonLayout.LONG.axle;

  public static UUID id(ServerLevel l, MineWorks.Site s) {
    return UUID.nameUUIDFromBytes(
        (LegacyData.trainSeed() + l.dimension().location() + "/" + s.x() + "/" + s.z())
            .getBytes(StandardCharsets.UTF_8));
  }

  // Locate one wheel point, even when the bogey straddles a graph node.
  private static TravellingPoint wheel(ServerLevel l, TrackGraph graph, Vec3 p, Vec3 dir) {
    for (var loc : graph.getNodes()) {
      if (!loc.dimension.equals(l.dimension())) continue;
      var a = loc.getLocation();
      if (Math.abs(a.y - p.y) > .25) continue;
      var node = graph.locateNode(loc);
      for (var edge : graph.getConnectionsFrom(node).values()) {
        if (edge.isTurn() || !edge.node2.getLocation().dimension.equals(l.dimension())) continue;
        var d = edge.node2.getLocation().getLocation().subtract(a).normalize();
        if (d.dot(dir) < .9999) continue;
        var t = p.subtract(a).dot(d);
        if (t < 0 || t >= edge.getLength() || a.add(d.scale(t)).distanceToSqr(p) > .001) continue;
        return new TravellingPoint(node, edge.node2, edge, t, false);
      }
    }
    return null;
  }

  private static BlockState part(String name, String... props) {
    return Objects.requireNonNull(MineEquipment.part(name, props), name);
  }

  static CarriageBogey wheels(
      ServerLevel level, TrackGraph graph, AbstractBogeyBlock<?> type, Vec3 at, Vec3 direction) {
    var delta = direction.scale(type.getWheelPointSpacing() * .5);
    var first = wheel(level, graph, at.add(delta), direction);
    if (first == null) return null;
    var second = wheel(level, graph, at.subtract(delta), direction);
    return second == null ? null : new CarriageBogey(type, false, null, first, second);
  }

  // Keep an open step on each side of the driver's seat between the two bogeys.
  private static Map<BlockPos, BlockState> model(
      BlockPos anchor, Direction forward, AbstractBogeyBlock<?> bogey, MineWorks.Kind kind) {
    var parts = new LinkedHashMap<BlockPos, BlockState>();
    parts.put(anchor, part("industrial_iron_block"));
    parts.put(
        anchor.above(),
        part(
            switch (kind) {
              case PINE -> "yellow_seat";
              case COPPER -> "red_seat";
              case FLOOD -> "cyan_seat";
            }));
    var side = forward.getClockWise();
    for (var end : List.of(forward, forward.getOpposite())) {
      var cab = anchor.relative(end, BOGEY_OFFSET);
      parts.put(
          cab, bogey.defaultBlockState().setValue(AbstractBogeyBlock.AXIS, forward.getAxis()));
      // The controls must remain adjacent to the driver, even with a longer wheelbase.
      var stand = anchor.relative(end);
      parts.put(stand, part("industrial_iron_block"));
      parts.put(stand.above(), part("controls", "facing", end.getOpposite().getName()));
      parts.put(cab.above(), part("brass_casing"));
      var nose = anchor.relative(end, END);
      parts.put(nose, part("railway_casing"));
      parts.put(
          nose.above(),
          end == forward ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : part("brass_casing"));
      for (var outward : List.of(side, side.getOpposite())) {
        parts.put(stand.relative(outward), part("industrial_iron_block"));
        var flank = cab.relative(outward);
        parts.put(flank, part("railway_casing"));
        if (end != forward) parts.put(flank.above(), part("light_gray_seat"));
        parts.put(nose.relative(outward), part("brass_casing"));
        parts.put(nose.relative(outward).above(), Blocks.WAXED_CUT_COPPER_SLAB.defaultBlockState());
      }
    }
    for (var outward : List.of(side, side.getOpposite())) {
      var step = anchor.relative(outward);
      parts.put(step, part("industrial_iron_block"));
      // One short ladder outside each solid footplate.
      var ladder = part("brass_ladder", "facing", outward.getName());
      parts.put(step.relative(outward), ladder);
    }
    return parts;
  }

  // One block of daylight between seven-block cars. Create measures coupling
  // distance from the rear bogey of one carriage to the next leading bogey.
  private static final int CENTERS = WagonLayout.LONG.pitch;
  private static final int COUPLING = CENTERS - 2 * BOGEY_OFFSET;

  private static Map<BlockPos, BlockState> wagon(
      BlockPos deck, Direction forward, AbstractBogeyBlock<?> bogey) {
    var parts = new LinkedHashMap<BlockPos, BlockState>();
    var side = forward.getClockWise();
    var steel = part("industrial_iron_block");
    var rim = Blocks.WAXED_CUT_COPPER_SLAB.defaultBlockState();
    for (int i = -END; i <= END; i++) {
      var at = deck.relative(forward, i);
      boolean end = Math.abs(i) == END;
      parts.put(
          at,
          Math.abs(i) == BOGEY_OFFSET
              ? bogey.defaultBlockState().setValue(AbstractBogeyBlock.AXIS, forward.getAxis())
              : end ? part("railway_casing") : steel);
      for (int sign : new int[] {-1, 1}) {
        var edge = at.relative(side, sign);
        parts.put(edge, end ? part("brass_casing") : steel);
        parts.put(
            edge.above(),
            end
                ? rim
                : Blocks.IRON_TRAPDOOR
                    .defaultBlockState()
                    .setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true)
                    .setValue(
                        net.minecraft.world.level.block.TrapDoorBlock.FACING,
                        sign > 0 ? side.getOpposite() : side));
      }
      if (end) parts.put(at.above(), rim);
      else if (Math.abs(i) == BOGEY_OFFSET) parts.put(at.above(), part("railway_casing"));
    }
    // Native mounted storage and actors. Either flank can dock after a turn.
    for (int k = -1; k <= 1; k++)
      parts.put(
          deck.above().relative(forward, k),
          part("item_vault", "axis", forward.getAxis().getName()));
    for (var outward : List.of(side, side.getOpposite()))
      parts.put(
          deck.above().relative(outward),
          part("portable_storage_interface", "facing", outward.getName()));
    return parts;
  }

  private static CarriageContraption assemble(
      ServerLevel level,
      BlockPos center,
      Direction forward,
      AbstractBogeyBlock<?> bogey,
      MineWorks.Kind kind,
      boolean engine) {
    var deck = center.above();
    return assembleBody(
        level,
        deck,
        forward,
        // The leading bogey is the local origin, with the cab and wagons behind it.
        engine ? model(deck, forward.getOpposite(), bogey, kind) : wagon(deck, forward, bogey),
        END,
        BOGEY_OFFSET,
        engine ? 3 : 0,
        0,
        1);
  }

  static CarriageContraption assembleBody(
      ServerLevel level,
      BlockPos deck,
      Direction forward,
      Map<BlockPos, BlockState> parts,
      int end,
      int offset,
      int seats,
      int cab,
      int height) {
    boolean engine = seats > 0;
    // Create assembles from the leading bogey toward the trailing one. Its
    // local assembly direction points opposite the leading wheel's travel.
    var anchor = deck.relative(forward, -offset);

    var bounds =
        SuperGlueEntity.span(
            deck.relative(forward, -end).relative(forward.getClockWise(), -1),
            deck.relative(forward, end).relative(forward.getClockWise(), 1).above(height));
    if (!level
        .getEntities(
            (net.minecraft.world.entity.Entity) null,
            bounds.expandTowards(0, -1, 0),
            e -> !e.isSpectator())
        .isEmpty()) return null;
    for (var p :
        BlockPos.betweenClosed(
            BlockPos.containing(bounds.minX + .01, bounds.minY + .01, bounds.minZ + .01),
            BlockPos.containing(bounds.maxX - .01, bounds.maxY - .01, bounds.maxZ - .01))) {
      if (!level.hasChunkAt(p) || !level.getBlockState(p).isAir()) return null;
    }
    var glue = new ArrayList<SuperGlueEntity>();
    glue.add(new SuperGlueEntity(level, bounds));
    // Bond the outside ladders to the footplates separately. Never glue the rails
    // underneath the deck or include a neighboring structure in the assembly.
    if (engine)
      for (var outward : List.of(forward.getClockWise(), forward.getCounterClockWise())) {
        var step = deck.relative(forward, cab).relative(outward);
        var ladder = step.relative(outward);
        if (!level.hasChunkAt(ladder)
            || !level.getBlockState(ladder).isAir()
            || !level.getBlockState(ladder.above()).isAir()
            || !level.getEntities((net.minecraft.world.entity.Entity) null,
                new AABB(ladder), e -> !e.isSpectator()).isEmpty()) return null;
        glue.add(new SuperGlueEntity(level, SuperGlueEntity.span(step, ladder)));
      }
    var body = new CarriageContraption(forward);
    // Assemble only in verified empty space. Never consume neighboring scenery or player blocks.
    var placed = new ArrayList<BlockPos>();
    try {
      for (var e : parts.entrySet()) {
        if (!level.setBlock(e.getKey(), e.getValue(), 2 | 16)) return null;
        placed.add(e.getKey());
      }
      for (var bond : glue) if (!level.addFreshEntity(bond)) return null;
      var driver = deck.relative(forward, cab).above().subtract(anchor);
      if (!body.assemble(level, anchor)
          || !deck.relative(forward, offset).equals(body.getSecondBogeyPos())
          || (engine
              && (!body.hasForwardControls()
                  || !body.hasBackwardControls()
                  || body.getSeats().size() != seats
                  || !body.inControl(driver, forward)
                  || !body.inControl(driver, forward.getOpposite())))
          || body.getBlocks().size() != parts.size())
        throw new IllegalStateException(
            "Incomplete mine engine "
                + body.getBlocks().size()
                + "/"
                + parts.size()
                + " seats="
                + body.getSeats().size()
                + " controls="
                + body.hasForwardControls()
                + "/"
                + body.hasBackwardControls());
      for (var local : body.getBlocks().keySet())
        if (!parts.containsKey(anchor.offset(local)))
          throw new IllegalStateException("Unexpected attachment " + local);
      // This is where Create transfers the glue volumes into the carriage.
      // Without this step the train drives, but comes apart on its first edit.
      body.removeBlocksFromWorld(level, BlockPos.ZERO);
    } catch (com.simibubi.create.content.contraptions.AssemblyException e) {
      throw new IllegalStateException("Mine engine assembly failed", e);
    } finally {
      for (var bond : glue) if (!bond.isRemoved()) bond.discard();
      for (var p : placed.reversed())
        if (level.getBlockState(p).is(parts.get(p).getBlock()))
          level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
    }
    body.expandBoundsAroundAxis(Direction.Axis.Y);
    return body;
  }

  public static boolean place(ServerLevel level, MineWorks.Site s, UUID owner) {
    if (!level.getServer().isSameThread() || !MineTrack.get().narrow()) return false;
    UUID id = id(level, s);
    if (Create.RAILWAYS.trains.containsKey(id)) return true;
    // Keep the complete consist between Copper Crown's crossovers at ±15.
    boolean twin = s.kind() == MineWorks.Kind.COPPER;
    var center = s.at(twin ? CENTERS : 0, s.bottom(), twin ? 8 : 10);
    var forward = s.rotation().rotate(Direction.EAST);
    if (!level.isPositionEntityTicking(center)) return false;
    var track = s.swapsAxes() ? MineTrack.get().south() : MineTrack.get().east();
    for (int k = -2 * CENTERS - END; k <= END; k++) {
      var at = center.relative(forward, k);
      if (!level.isPositionEntityTicking(at) || level.getBlockState(at) != track) return false;
    }
    var type = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("railways:narrow_small_bogey"));
    if (!(type instanceof AbstractBogeyBlock<?> bogey)) return false;
    var direction = Vec3.atLowerCornerOf(forward.getNormal());
    var offset = direction.scale(BOGEY_OFFSET);
    var centers =
        List.of(center, center.relative(forward, -CENTERS), center.relative(forward, -2 * CENTERS));
    for (var graph : Create.RAILWAYS.trackNetworks.values()) {
      var cars = new ArrayList<Carriage>();
      for (var at : centers) {
        var midpoint = Vec3.atBottomCenterOf(at);
        var front = wheels(level, graph, bogey, midpoint.add(offset), direction);
        if (front == null) break;
        var back = wheels(level, graph, bogey, midpoint.subtract(offset), direction);
        if (back == null) break;
        cars.add(new Carriage(front, back, BOGEY_OFFSET * 2));
      }
      if (cars.size() != centers.size()) continue;
      // Publish only a complete train. A blocked car leaves no partial train
      // in the graph, so the existing lift retry can safely try again.
      var bodies = new ArrayList<CarriageContraption>();
      for (var at : centers) {
        var body = assemble(level, at, forward, bogey, s.kind(), at.equals(center));
        if (body == null) return false;
        bodies.add(body);
      }
      Train train = new Train(id, owner, graph, cars, List.of(COUPLING, COUPLING), true, 0);
      train.name = Component.literal(s.kind().name + " • Pit Pony");
      for (int i = 0; i < cars.size(); i++) cars.get(i).setContraption(level, bodies.get(i));
      train.collectInitiallyOccupiedSignalBlocks();
      Create.RAILWAYS.addTrain(train);
      ProductionLedger.get(level).watch(s.at(0,s.top(),0),train.id,false);
      Create.RAILWAYS.markTracksDirty();
      PacketDistributor.sendToAllPlayers(new AddTrainPacket(train));
      return true;
    }
    return false;
  }
}
