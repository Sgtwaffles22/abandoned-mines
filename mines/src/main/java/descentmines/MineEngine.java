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

  public static UUID id(ServerLevel l, MineWorks.Site s) {
    return UUID.nameUUIDFromBytes(
        ("descent_mines/" + l.dimension().location() + "/" + s.x() + "/" + s.z())
            .getBytes(StandardCharsets.UTF_8));
  }

  // Locate both wheel points on the same network, including positions either side of a graph node.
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

  // One narrow bogey, a low riveted deck and an open seat between two control stands.
  private static Map<BlockPos, BlockState> model(
      BlockPos anchor, Direction forward, AbstractBogeyBlock<?> bogey, MineWorks.Kind kind) {
    var parts = new LinkedHashMap<BlockPos, BlockState>();
    parts.put(
        anchor, bogey.defaultBlockState().setValue(AbstractBogeyBlock.AXIS, forward.getAxis()));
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
      var cab = anchor.relative(end);
      parts.put(cab, part("railway_casing"));
      // Create's controls face the operator, who sits over the central bogey.
      parts.put(cab.above(), part("controls", "facing", end.getOpposite().getName()));
      var nose = cab.relative(end);
      parts.put(nose, part("industrial_iron_block"));
      parts.put(
          nose.above(),
          end == forward ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : part("brass_casing"));
      for (int sign : new int[] {-1, 1}) {
        parts.put(
            cab.relative(side, sign), part("metal_girder", forward.getAxis().getName(), "true"));
        parts.put(nose.relative(side, sign), part("brass_casing"));
        parts.put(
            nose.relative(side, sign).above(), Blocks.WAXED_CUT_COPPER_SLAB.defaultBlockState());
      }
    }
    for (int sign : new int[] {-1, 1})
      parts.put(anchor.relative(side, sign), part("industrial_iron_block"));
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
    var delta = direction.scale(bogey.getWheelPointSpacing() * .5);
    for (var graph : Create.RAILWAYS.trackNetworks.values()) {
      var front = wheel(level, graph, midpoint.add(delta), direction);
      if (front == null) continue;
      var back = wheel(level, graph, midpoint.subtract(delta), direction);
      if (back == null) continue;
      var anchor = center.above();
      var parts = model(anchor, forward, bogey, s.kind());
      var bounds =
          SuperGlueEntity.span(
              anchor.relative(forward, -2).relative(forward.getClockWise(), -1),
              anchor.relative(forward, 2).relative(forward.getClockWise(), 1).above());
      if (!level
          .getEntities((net.minecraft.world.entity.Entity) null, bounds, e -> !e.isSpectator())
          .isEmpty()) return false;
      for (var p :
          BlockPos.betweenClosed(
              BlockPos.containing(bounds.minX + .01, bounds.minY + .01, bounds.minZ + .01),
              BlockPos.containing(bounds.maxX - .01, bounds.maxY - .01, bounds.maxZ - .01))) {
        if (!level.hasChunkAt(p) || !level.getBlockState(p).isAir()) return false;
      }
      var body = new CarriageContraption(forward);
      var glue = new SuperGlueEntity(level, bounds);
      // Assemble only in verified empty space. Never consume neighboring scenery or player blocks.
      var placed = new ArrayList<BlockPos>();
      try {
        for (var e : parts.entrySet()) {
          if (!level.setBlock(e.getKey(), e.getValue(), 2 | 16)) return false;
          placed.add(e.getKey());
        }
        if (!level.addFreshEntity(glue)) return false;
        if (!body.assemble(level, anchor)
            || !body.hasForwardControls()
            || !body.hasBackwardControls()
            || body.getSeats().size() != 1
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
        glue.discard();
        for (var p : placed.reversed())
          if (level.getBlockState(p).is(parts.get(p).getBlock()))
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
      }
      body.expandBoundsAroundAxis(Direction.Axis.Y);
      var car = new Carriage(new CarriageBogey(bogey, false, null, front, back), null, 0);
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
