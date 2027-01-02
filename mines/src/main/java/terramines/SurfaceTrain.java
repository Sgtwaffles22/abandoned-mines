package terramines;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.display.FlapDisplayBlockEntity;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlock;
import com.simibubi.create.content.trains.entity.*;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Loaded only for a Create surface terminal. All dimensions here are in the rotated yard frame. */
public final class SurfaceTrain {
  private SurfaceTrain() {}

  private static final int FIRST_WAGON = 3;
  private static final WagonLayout WAGON = WagonLayout.LONG;
  private static final int[] CENTERS = {
    13, FIRST_WAGON, FIRST_WAGON - WAGON.pitch, FIRST_WAGON - 2 * WAGON.pitch
  };
  private static final String ROUTE = "terra_mines:ore_destination";

  public static UUID id(ServerLevel l, MineWorks.Site s) {
    return UUID.nameUUIDFromBytes(
        ("express/" + MineEngine.id(l, s)).getBytes(StandardCharsets.UTF_8));
  }

  private static BlockState part(String name, String... props) {
    return Objects.requireNonNull(MineEquipment.part(name, props), name);
  }

  // Steam 'n' Rails provides riveted panels and louvers. The standard
  // gauge express can also be assembled with Create alone.
  private static BlockState panel(String name, BlockState fallback) {
    return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("railways",name))
        .map(Block::defaultBlockState).orElse(fallback);
  }

  private static AbstractBogeyBlock<?> bogey(boolean engine) {
    return (AbstractBogeyBlock<?>)
        BuiltInRegistries.BLOCK.get(
            ResourceLocation.parse(engine ? "create:large_bogey" : "create:small_bogey"));
  }

  private static CarriageContraption assemble(
      ServerLevel l, BlockPos center, Direction travel, boolean engine) {
    // Double-ended electric shunter. Both hoods stay below the windscreen.
    // Create uses the leading axle as its assembly anchor.
    var deck = center.above();
    var parts = new LinkedHashMap<BlockPos, BlockState>();
    var side = travel.getClockWise();
    var rail = part("railway_casing");
    var sill = part("metal_girder", travel.getAxis().getName(), "true");
    var glass = part("industrial_iron_window");
    var brass = part("brass_casing");
    var steel = part("industrial_iron_block");
    var teal = panel("cyan_flat_riveted_locometal", Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState());
    var grille = panel("cyan_locometal_vent", steel);
    var belt = panel("cyan_brass_wrapped_locometal", brass);
    int end = engine ? 5 : WAGON.end, offset = engine ? 3 : WAGON.axle;
    var gear =
        bogey(engine).defaultBlockState().setValue(AbstractBogeyBlock.AXIS, travel.getAxis());
    for (int u = -end; u <= end; u++) {
      int a = Math.abs(u);
      var at = deck.relative(travel, u);
      parts.put(at, a == offset ? gear : rail);
      for (var d : List.of(side, side.getOpposite())) {
        var edge = at.relative(d);
        parts.put(edge, a == end ? steel : a == 0 ? rail : sill);
        if (!engine) {
          parts.put(
              edge.above(),
              a == 0
                  ? part("portable_storage_interface", "facing", d.getName())
                  : a == end
                      ? steel
                      : part(
                          "train_trapdoor", "open", "true", "facing", d.getOpposite().getName()));
        } else if (a <= 2) {
          if (a == 0) {
            var step = part("brass_ladder", "facing", d.getName());
            parts.put(edge.relative(d), step);
          } else {
            parts.put(edge.above(), belt);
            parts.put(edge.above(2), glass);
          }
          parts.put(edge.above(3), part("waxed_oxidized_copper_shingle_slab"));
        } else {
          // Roll the edges down along both hoods, with one louver beside the cab.
          parts.put(edge.above(), a == 3 ? grille
              : part("waxed_oxidized_copper_shingle_stairs","facing",d.getOpposite().getName()));
        }
      }
      if (!engine) {
        parts.put(
            at.above(), a < 2 ? part("item_vault", "axis", travel.getAxis().getName()) : brass);
        continue;
      }
      if (a <= 2) parts.put(at.above(3), part("waxed_oxidized_copper_shingles"));
      if (a == 0) parts.put(at.above(), part("red_seat"));
      else if (a == 1)
        parts.put(
            at.above(),
            part("controls", "facing", (u > 0 ? travel.getOpposite() : travel).getName()));
      else if (a == 2) {
        parts.put(at.above(), belt);
        parts.put(at.above(2), part("framed_glass"));
      } else {
        // Three clear blocks in front of every window, including the headlight end.
        if (a == end) {
          parts.put(at, panel("yellow_hazard_stripes_chevron_on_black",rail));
          parts.put(at.above(), Blocks.SEA_LANTERN.defaultBlockState());
        } else parts.put(at.above(), teal);
      }
    }
    return MineEngine.assembleBody(
        l, deck, travel, parts, end, offset, engine ? 1 : 0, 0, engine ? 3 : 1);
  }

  public static BlockPos station(MineWorks.Site s) {
    return s.at(17 * s.freightSide(), s.top() + 1, 11);
  }

  /** Run near an occupied yard only. Never rebind a signal after commissioning. */
  public static void terminal(ServerLevel l, MineWorks.Site site) {
    int f = site.freightSide(), h = site.top();
    var forward = site.rotation().rotate(f > 0 ? Direction.EAST : Direction.WEST);
    for (int end : new int[]{-18, 18}) {
      var rail = site.at(end*f, h, 15);
      if (!l.isPositionEntityTicking(rail)
          || !l.getBlockState(rail).is(MineTrack.surface().east().getBlock())) continue;
      for (int t = 1; t <= 2; t++) {
        var device = site.at(end*f, h+t, 11);
        if (!l.isPositionEntityTicking(device)
            || !(l.getBlockEntity(device) instanceof SignalBlockEntity signal)
            || !LegacyData.read(signal.getPersistentData(),"terra_mines:unbound").getBoolean("terra_mines:unbound")) continue;
        if (!signal.edgePoint.hasValidTrack())
          CreateTargets.bind(l, new RailControls.Target(device, rail,
              t == 1 ? forward : forward.getOpposite(), false));
        signal.getPersistentData().remove("terra_mines:unbound");
        signal.setChanged();
      }
    }

    // Older yards can also have a powered departure board. New signals
    // commission independently of the optional display.
    var panel = site.at(11*f, h+5, 11);
    if (!l.isPositionEntityTicking(panel)
        || !(l.getBlockEntity(panel) instanceof FlapDisplayBlockEntity board)
        || !LegacyData.read(board.getPersistentData(),"terra_mines:express").getBoolean("terra_mines:express")) return;
    var display = board.getController();
    if (display == null || !display.isRunning || display.xSize != 5) return;
    var train = Create.RAILWAYS.trains.get(id(l, site));
    String status = "NO TRAIN";
    int cargo = 0;
    if (train != null) {
      for (var car : train.carriages) {
        if (car.storage == null || car.storage.getMountedItems() == null) continue;
        var inv = car.storage.getMountedItems();
        for (int i = 0; i < inv.getSlots(); i++) cargo += inv.getStackInSlot(i).getCount();
      }
      boolean here = l.hasChunkAt(station(site))
          && l.getBlockEntity(station(site)) instanceof StationBlockEntity station
          && station.getStation() != null && station.getStation() == train.getCurrentStation();
      status = train.derailed ? "DERAILED" : !here ? "AWAY" :
          !OreHaul.driving(train) ? "MANUAL" : cargo == 0 ? "WAITING" : "LOADING";
    }
    line(display, 0, "ORE EXPRESS  " + status);
    line(display, 1, "ON BOARD  " + cargo);
  }

  private static void line(FlapDisplayBlockEntity display, int row, String text) {
    if (display.getLines().size() <= row) return;
    var sections = display.getLines().get(row).getSections();
    if (sections.size() != 1) return;
    var old = sections.getFirst().getText();
    if (old == null || !text.equals(old.getString()))
      display.applyTextManually(row, Component.literal(text));
  }

  public static boolean place(ServerLevel l, MineWorks.Site s, UUID owner) {
    var key = id(l, s);
    if (Create.RAILWAYS.trains.containsKey(key)) return true;
    int side = s.freightSide();
    var point = station(s);
    if (!l.isPositionEntityTicking(point)
        || !(l.getBlockEntity(point) instanceof StationBlockEntity be)
        || be.isAssembling()) return false;
    var track = s.at(17 * side, s.top(), 15);
    var forward = s.rotation().rotate(side > 0 ? Direction.EAST : Direction.WEST);
    var state = s.swapsAxes() ? MineTrack.surface().south() : MineTrack.surface().east();
    for (int u = CENTERS[CENTERS.length - 1] - WAGON.end; u <= 19; u++) {
      var pos = s.at(side * u, s.top(), 15);
      if (!l.isPositionEntityTicking(pos) || l.getBlockState(pos) != state) return false;
    }
    if (!track.equals(be.edgePoint.getGlobalPosition())) {
      if (be.getStation() != null) return false;
      CreateTargets.bind(l, new RailControls.Target(point, track, forward.getOpposite(), true));
      return false;
    }
    var stop = be.getStation();
    if (stop == null || stop.getPresentTrain() != null) return false;
    if (stop.name.equals("Track Station"))
      be.updateName(s.kind().name + " Ore " + s.x() + " " + s.z());
    var dir = Vec3.atLowerCornerOf(forward.getNormal());
    for (var graph : Create.RAILWAYS.trackNetworks.values()) {
      if (graph.getPoint(EdgePointType.STATION, stop.getId()) != stop) continue;
      var cars = new ArrayList<Carriage>();
      for (int u : CENTERS) {
        var p = Vec3.atBottomCenterOf(s.at(side * u, s.top(), 15));
        boolean engine = u == 13;
        int offset = engine ? 3 : WAGON.axle;
        var delta = dir.scale(offset);
        var front = MineEngine.wheels(l, graph, bogey(engine), p.add(delta), dir);
        var rear = MineEngine.wheels(l, graph, bogey(engine), p.subtract(delta), dir);
        if (front == null || rear == null) return false;
        cars.add(new Carriage(front, rear, 2 * offset));
      }
      var bodies = new ArrayList<CarriageContraption>();
      for (int u : CENTERS) {
        var body = assemble(l, s.at(side * u, s.top(), 15), forward, u == 13);
        if (body == null) return false;
        bodies.add(body);
      }
      Train train = new Train(key, owner, graph, cars, List.of(5, 4, 4), true, 0);
      train.name = Component.literal(s.kind().name + " • Ore Express");
      for (int i = 0; i < cars.size(); i++) cars.get(i).setContraption(l, bodies.get(i));
      train.setCurrentStation(stop);
      stop.reserveFor(train);
      train.collectInitiallyOccupiedSignalBlocks();
      Create.RAILWAYS.addTrain(train);
      ProductionLedger.get(l).watch(s.at(0,s.top(),0),train.id,true);
      Create.RAILWAYS.markTracksDirty();
      PacketDistributor.sendToAllPlayers(new AddTrainPacket(train));
      return true;
    }
    return false;
  }

  private static boolean unique(Train t, GlobalStation point) {
    String name = point.name;
    if (name == null
        || name.isBlank()
        || name.equals("Track Station")
        || name.contains("*")
        || name.contains("?")) return false;
    var leg = new DestinationInstruction();
    leg.getData().putString("Text", name);
    var regex = leg.getFilterForRegex();
    return name.matches(regex)
        && t.graph.getPoints(EdgePointType.STATION).stream()
            .noneMatch(other -> point != other && other.name.matches(regex));
  }

  public static String start(Train train, GlobalStation home, GlobalStation destination) {
    return start(train,home,destination,1);
  }

  static String start(Train train, GlobalStation home, GlobalStation destination,int minimum) {
    if (train.runtime.getSchedule() != null) return "Remove the current schedule first.";
    if (train.invalid
        || train.derailed
        || train.manualTick
        || Math.abs(train.speed) > .001
        || train.navigation.destination != null
        || train.getCurrentStation() != home) return "Park the Ore Express at this station first.";
    if (!unique(train, home) || !unique(train, destination))
      return "Give both stops unique names in Create.";
    if (destination == home || train.navigation.findPathTo(destination, Double.MAX_VALUE) == null)
      return "No outbound path. Check station direction.";
    var schedule = new Schedule();
    schedule.cyclic = true;
    schedule.entries.add(OreHaul.leg(train, new OreHaul.Dock(home, null, true, true, WAGON), 0,minimum));
    schedule.entries.add(OreHaul.leg(train, new OreHaul.Dock(destination, null, false, true, WAGON), 0));
    schedule.entries.getFirst().instruction.getData().putInt("TerraMinimum",minimum);
    train.runtime.setSchedule(schedule, true);
    Create.RAILWAYS.markTracksDirty();
    return "Automatic haul to " + destination.name + " • Return when empty";
  }

  static String click(ServerPlayer p, MineWorks.Site site) {
    var l = p.serverLevel();
    var train = Create.RAILWAYS.trains.get(id(l, site));
    if (train == null || train.graph == null) return "Ore Express unavailable • Clear the siding";
    if (!OreHaul.permitted(p, train))
      return "Only the driver or an operator can change the schedule.";
    if (OreHaul.dispatch(train) != null) {
      if (!p.isShiftKeyDown()) return "Automatic haul • Sneak-click to stop";
      train.runtime.discardSchedule();
      Create.RAILWAYS.markTracksDirty();
      return "Automatic haul stopped";
    }
    if (!(l.getBlockEntity(station(site)) instanceof StationBlockEntity be)
        || be.getStation() == null) return "Check the surface station";
    var home = be.getStation();
    var options =
        train.graph.getPoints(EdgePointType.STATION).stream()
            .filter(o -> o != home && !o.assembling && unique(train, o))
            .sorted(Comparator.comparing(o -> o.name))
            .toList();
    if (options.isEmpty()) return "Connect a named unloading station first";
    var data = p.getPersistentData();
    UUID selected = LegacyData.read(data,ROUTE).hasUUID(ROUTE) ? data.getUUID(ROUTE) : null;
    int old = -1;
    for (int i = 0; i < options.size(); i++) if (options.get(i).getId().equals(selected)) old = i;
    if (p.isShiftKeyDown()) {
      if (old < 0) return "Click to select a destination first";
      return start(train, home, options.get(old));
    }
    var dest = options.get((old + 1) % options.size());
    data.putUUID(ROUTE, dest.getId());
    return "Unload at " + dest.name + " • Sneak-click to start";
  }
}
