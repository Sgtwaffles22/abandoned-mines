package descentmines;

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

  // The five-block deck overhangs the running gear by one block at each end.
  private static final int END = 2;
  private static final int BOGEY_OFFSET = 1;

  public static UUID id(ServerLevel l, MineWorks.Site s) {
    return UUID.nameUUIDFromBytes(
        ("descent_mines/" + l.dimension().location() + "/" + s.x() + "/" + s.z())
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

  private static CarriageBogey wheels(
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
      parts.put(cab, bogey.defaultBlockState().setValue(AbstractBogeyBlock.AXIS, forward.getAxis()));
      // Each stand sits over its bogey and faces the driver between the two.
      parts.put(cab.above(), part("controls", "facing", end.getOpposite().getName()));
      var nose = anchor.relative(end, END);
      parts.put(nose, part("railway_casing"));
      parts.put(
          nose.above(),
          end == forward ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : part("brass_casing"));
      for (var outward : List.of(side, side.getOpposite())) {
        var flank = cab.relative(outward);
        parts.put(flank, part("railway_casing"));
        if (end != forward) parts.put(flank.above(), part("light_gray_seat"));
        parts.put(nose.relative(outward), part("brass_casing"));
        parts.put(
            nose.relative(outward).above(), Blocks.WAXED_CUT_COPPER_SLAB.defaultBlockState());
      }
    }
    for (var outward : List.of(side, side.getOpposite())) {
      var step = anchor.relative(outward);
      parts.put(step, part("industrial_iron_block"));
      // Hang the ladders outside the solid footplates. Their bottom rungs reach rail height.
      var ladder = part("brass_ladder", "facing", outward.getName());
      parts.put(step.relative(outward), ladder);
      parts.put(step.relative(outward).below(), ladder);
    }
    return parts;
  }

  public static boolean place(ServerLevel level, MineWorks.Site s, UUID owner) {
    if (!level.getServer().isSameThread() || !MineTrack.get().narrow()) return false;
    UUID id = id(level, s);
    if (Create.RAILWAYS.trains.containsKey(id)) return true;
    var center = s.at(0, s.bottom(), s.kind() == MineWorks.Kind.COPPER ? 8 : 10);
    var forward = s.rotation().rotate(Direction.EAST);
    if (!level.isPositionEntityTicking(center)) return false;
    var track = s.swapsAxes() ? MineTrack.get().south() : MineTrack.get().east();
    for (int k = -3; k <= 3; k++) {
      var at = center.relative(forward, k);
      if (!level.hasChunkAt(at) || level.getBlockState(at) != track) return false;
    }
    var type = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("railways:narrow_small_bogey"));
    if (!(type instanceof AbstractBogeyBlock<?> bogey)) return false;
    var direction = Vec3.atLowerCornerOf(forward.getNormal());
    var midpoint = Vec3.atBottomCenterOf(center);
    var offset = direction.scale(BOGEY_OFFSET);
    for (var graph : Create.RAILWAYS.trackNetworks.values()) {
      var front = wheels(level, graph, bogey, midpoint.add(offset), direction);
      if (front == null) continue;
      var back = wheels(level, graph, bogey, midpoint.subtract(offset), direction);
      if (back == null) continue;
      var deck = center.above();
      // Create assembles from the leading bogey toward the trailing one. Its
      // local assembly direction points opposite the leading wheel's travel.
      var anchor = deck.relative(forward, -BOGEY_OFFSET);
      var parts = model(deck, forward, bogey, s.kind());
      var bounds =
          SuperGlueEntity.span(
              deck.relative(forward, -END).relative(forward.getClockWise(), -1),
              deck.relative(forward, END).relative(forward.getClockWise(), 1).above());
      if (!level
          .getEntities(
              (net.minecraft.world.entity.Entity) null,
              bounds.expandTowards(0, -1, 0),
              e -> !e.isSpectator())
          .isEmpty()) return false;
      for (var p :
          BlockPos.betweenClosed(
              BlockPos.containing(bounds.minX + .01, bounds.minY + .01, bounds.minZ + .01),
              BlockPos.containing(bounds.maxX - .01, bounds.maxY - .01, bounds.maxZ - .01))) {
        if (!level.hasChunkAt(p) || !level.getBlockState(p).isAir()) return false;
      }
      var glue = new ArrayList<SuperGlueEntity>();
      glue.add(new SuperGlueEntity(level, bounds));
      // Bond the outside ladders to the footplates separately. Never glue the rails
      // underneath the deck or include a neighboring structure in the assembly.
      for (var outward : List.of(forward.getClockWise(), forward.getCounterClockWise())) {
        var step = deck.relative(outward);
        var top = step.relative(outward);
        var ladder = SuperGlueEntity.span(top, top.below());
        if (!level.hasChunkAt(top)
            || !level.getBlockState(top).isAir()
            || !level.getBlockState(top.below()).isAir()
            || !level.getBlockState(top.above()).isAir()
            || !level.getEntities((net.minecraft.world.entity.Entity) null, ladder,
                e -> !e.isSpectator()).isEmpty()) return false;
        glue.add(new SuperGlueEntity(level, SuperGlueEntity.span(step, top)));
        glue.add(new SuperGlueEntity(level, ladder));
      }
      var body = new CarriageContraption(forward);
      // Assemble only in verified empty space. Never consume neighboring scenery or player blocks.
      var placed = new ArrayList<BlockPos>();
      try {
        for (var e : parts.entrySet()) {
          if (!level.setBlock(e.getKey(), e.getValue(), 2 | 16)) return false;
          placed.add(e.getKey());
        }
        for (var bond : glue) if (!level.addFreshEntity(bond)) return false;
        var driver = deck.above().subtract(anchor);
        if (!body.assemble(level, anchor)
            || !deck.relative(forward, BOGEY_OFFSET).equals(body.getSecondBogeyPos())
            || !body.hasForwardControls()
            || !body.hasBackwardControls()
            || body.getSeats().size() != 3
            || !body.inControl(driver, forward)
            || !body.inControl(driver, forward.getOpposite())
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
      } catch (com.simibubi.create.content.contraptions.AssemblyException e) {
        throw new IllegalStateException("Mine engine assembly failed", e);
      } finally {
        for (var bond : glue) bond.discard();
        for (var p : placed.reversed())
          if (level.getBlockState(p).is(parts.get(p).getBlock()))
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
      }
      body.expandBoundsAroundAxis(Direction.Axis.Y);
      var car = new Carriage(front, back, BOGEY_OFFSET * 2);
      Train train = new Train(id, owner, graph, List.of(car), List.of(), true, 0);
      train.name = Component.literal(s.kind().name + " • Pit Pony");
      car.setContraption(level, body);
      train.collectInitiallyOccupiedSignalBlocks();
      Create.RAILWAYS.addTrain(train);
      Create.RAILWAYS.markTracksDirty();
      PacketDistributor.sendToAllPlayers(new AddTrainPacket(train));
      return true;
    }
    return false;
  }
}
