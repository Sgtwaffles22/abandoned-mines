package terramines;

import static terramines.HaulMenu.NONE;
import static terramines.MiningMenu.*;

import com.simibubi.create.Create;
import com.simibubi.create.content.kinetics.belt.*;
import com.simibubi.create.content.kinetics.drill.DrillBlockEntity;
import com.simibubi.create.content.logistics.chute.ChuteBlockEntity;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import terramines.MiningLog.Rig;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.*;

/** The actual gearbox supplies RPM and stress. One swept cutter pass, with back pressure from the belt. */
final class MiningWorks {
  private MiningWorks() {}
  // Register a physical freight loader with the existing train dispatcher. Cargo
  // still travels by player-built belts, chutes and Create storage interfaces.
  static String linkLoader(ServerPlayer p,CrawlerMotor motor,BlockPos at) {
    var l=p.serverLevel();
    if(motor==null || !motor.allowed(p) || !p.isAlive() || !l.mayInteract(p,at)
        || p.blockActionRestricted(l,at,p.gameMode.getGameModeForPlayer())) return "Use your paired remote near the dock.";
    if(!MineTrack.get().narrow()) return "Pit Pony pickup needs narrow gauge.";
    var book=MiningLog.get(l);
    var current=book.rigs.get(at);
    if(current!=null) {
      if(current.pickupStation==null) return "Mining station already listed in Mining.";
      if(!current.owner.equals(p.getUUID()) && !p.hasPermissions(2)) return "Loader belongs to another operator.";
      book.rigs.remove(at);
      book.setDirty();
      return "XL8 pickup removed. Active trains finish their trips.";
    }
    if(!(l.getBlockEntity(at) instanceof StationBlockEntity station) || station.getStation()==null)
      return "Connect a loading station first.";
    var stop=OreHaul.dock(l,station.getStation());
    if(stop==null || !stop.load() || !stop.reverse() || !at.equals(stop.point().getBlockEntityPos()))
      return "Use a narrow-gauge loader with three interfaces.";
    var rig=new Rig(at,p.getUUID(),station.getAssemblyDirection());
    rig.layout=stop.layout();
    rig.pickupStation=stop.point().getId();
    rig.state="XL8 pickup";
    book.rigs.put(rig.at,rig);
    book.setDirty();
    return "XL8 loader registered. Set pickup in Survey Bench > Mining.";
  }

  static void install(ServerPlayer p, SurveyMenu.Route r) {
    var l = p.serverLevel();
    var book = MiningLog.get(l);
    var rig = new Rig(r.site(r.stationOffset(), 3).above(), p.getUUID(),
        r.right() ? r.exit() : r.exit().getOpposite());
    var drill = l.getBlockEntity(rig.pos(1,7,3));
    if (drill instanceof DrillBlockEntity) {
      drill.getPersistentData().putBoolean("TerraStationDrill", true);
      drill.setChanged();
    }
    book.rigs.put(rig.at, rig);
    book.setDirty();
  }

  static void tick(ServerLevel l) {
    var book = MiningLog.get(l);
    if (book.rigs.isEmpty()) return;
    boolean sample = l.getGameTime() % 20 == 0;
    for (var it = book.rigs.values().iterator(); it.hasNext();) {
      var r = it.next();
      if (!SurveyMenu.loaded(l, r.at) || !l.isPositionEntityTicking(r.at)) {
        r.state = "Unloaded";
        r.rpm = 0;
        continue;
      }
      if (!l.getBlockState(r.at).is(MineEquipment.part("track_station").getBlock())) {
        for (var stack : r.buffer) Block.popResource(l, r.at, stack);
        it.remove();
        book.setDirty();
        continue;
      }
      if (sample) inventory(l, r);
      if(r.pickupStation!=null) {
        if(sample) r.state=MineDispatch.stop(l,r)==null?"Check loader":"XL8 pickup";
      } else r.state = cut(l, book, r);
    }
    if (sample) MineDispatch.run(l, book.rigs.values());
  }

  private static IItemHandler handler(ServerLevel l, BlockPos at) {
    return SurveyMenu.loaded(l, at) ? l.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP) : null;
  }

  private static IItemHandler vault(ServerLevel l, BlockPos at) {
    if (!SurveyMenu.loaded(l, at) || !l.getBlockState(at).is(MineEquipment.part("item_vault").getBlock())) return null;
    return handler(l, at);
  }

  static String clip(String value, int size) {
    return value.length() <= size ? value : value.substring(0, size - 1) + "…";
  }

  private static void inventory(ServerLevel l, Rig r) {
    r.stock = r.slots = r.used = r.chute = r.spoil = 0;
    if (l.getBlockEntity(r.at) instanceof StationBlockEntity be && be.getStation() != null)
      r.name = be.getStation().name.equals("Track Station") ? "Mine " + r.at.getX() + ", " + r.at.getZ()
          : clip(be.getStation().name, 128);
    var types = new LinkedHashMap<String, Integer>();
    // The middle interface reaches a wagon from both approaches.
    var bin = vault(l, r.pos(0,3,4));
    if (bin != null) {
      r.slots = bin.getSlots();
      for (int i = 0; i < r.slots; i++) {
        var stack = bin.getStackInSlot(i);
        if (stack.isEmpty()) continue;
        r.used++;
        r.stock += stack.getCount();
        types.merge(stack.getHoverName().getString(), stack.getCount(), Integer::sum);
      }
    }
    var at = r.pos(0,3,3);
    if (SurveyMenu.loaded(l, at) && l.getBlockEntity(at) instanceof ChuteBlockEntity chute) {
      var stack = chute.getItem();
      if (!stack.isEmpty()) {
        r.chute = stack.getCount();
        r.stock += r.chute;
        types.merge(stack.getHoverName().getString(), stack.getCount(), Integer::sum);
      }
    }
    r.cargo = types.isEmpty() ? "Empty" : clip(String.join(" · ", types.entrySet().stream()
        .map(e -> e.getValue() + " " + e.getKey()).toList()), 160);
    if(r.pickupStation!=null) return;
    var spoil = vault(l, r.pos(2,5,1));
    if (spoil != null) for (int i = 0; i < spoil.getSlots(); i++) r.spoil += spoil.getStackInSlot(i).getCount();
  }

  private static boolean output(ServerLevel l, MiningLog book, Rig r) {
    if (r.buffer.isEmpty()) return true;
    var inv = r.ore ? handler(l, r.pos(0,6,3)) : vault(l, r.pos(2,5,1));
    if (inv == null) return false;
    var stack = r.buffer.getFirst();
    var left = ItemHandlerHelper.insertItemStacked(inv, stack.copy(), false);
    if (left.getCount() == stack.getCount()) return false;
    if (left.isEmpty()) r.buffer.removeFirst();
    else r.buffer.set(0, left);
    book.setDirty();
    return r.buffer.isEmpty();
  }

  private static String cut(ServerLevel l, MiningLog book, Rig r) {
    r.rpm = 0;
    if (!(l.getBlockEntity(r.at) instanceof StationBlockEntity)) return "Station missing";
    for (var pos : List.of(r.pos(0,3,4),r.pos(0,6,3),r.pos(1,7,3),r.pos(2,5,1)))
      if (!SurveyMenu.loaded(l, pos) || !l.isPositionEntityTicking(pos)) return "Unloaded";
    if (!(l.getBlockEntity(r.pos(1,7,3)) instanceof DrillBlockEntity drill)
        || drill.getBlockState().getValue(BlockStateProperties.FACING) != r.side) return "Check drill";
    if (!terramines.LegacyData.read(drill.getPersistentData(),"TerraStationDrill").getBoolean("TerraStationDrill")) {
      drill.getPersistentData().putBoolean("TerraStationDrill", true);
      drill.setChanged();
    }
    r.rpm = Math.round(Math.abs(drill.getSpeed()));
    if (!r.enabled) return "Paused";
    if (r.rpm == 0) return "No power";
    if (!(l.getBlockEntity(r.pos(0,6,3)) instanceof BeltBlockEntity belt) || belt.getSpeed() == 0)
      return "Check belt";
    if (belt.getMovementFacing() != r.side.getOpposite()) return "Reverse power";
    if (!l.getBlockState(r.pos(0,4,4)).is(MineEquipment.part("andesite_belt_funnel").getBlock())
        || vault(l, r.pos(0,3,4)) == null || !(l.getBlockEntity(r.pos(0,3,3)) instanceof ChuteBlockEntity))
      return "Check loader";
    if (!output(l, book, r)) return r.ore ? "Belt backed up" : "Rock vault full";
    if (r.cursor >= DEPTH * 9) return "Complete";
    var owner = l.getServer().getPlayerList().getPlayer(r.owner);
    if (owner == null || owner.serverLevel() != l || owner.isSpectator()) return "Owner away";
    var at = r.face();
    if (l.isOutsideBuildHeight(at) || !l.getWorldBorder().isWithinBounds(at)) return "World limit";
    if (!SurveyMenu.loaded(l, at) || !l.isPositionEntityTicking(at)) return "Face unloaded";
    var state = l.getBlockState(at);
    if (state.isAir()) {
      r.cursor++;
      r.progress = 0;
      book.setDirty();
      return "Advancing";
    }
    float hardness = state.getDestroySpeed(l, at);
    if (hardness < 0 || state.hasBlockEntity() || !state.getFluidState().isEmpty()
        || !TunnelPlan.rock(state)) return "Face blocked";
    boolean ore = state.is(Tags.Blocks.ORES);
    var inv = vault(l, ore ? r.pos(0,3,4) : r.pos(2,5,1));
    if (inv == null) return "Check vault";
    boolean space = false;
    for (int i = 0; i < inv.getSlots(); i++) if (inv.getStackInSlot(i).isEmpty()) { space = true; break; }
    if (!space) return ore ? "Ore vault full" : "Rock vault full";
    r.progress += Math.min(256, r.rpm);
    if (r.progress < 128 * Math.max(1, hardness)) return "Drilling";
    r.progress = 0;
    if (!l.mayInteract(owner, at) || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, at, state, owner)).isCanceled()
        || l.getBlockState(at) != state) return "Protected face";
    var drops = Block.getDrops(state, l, at, null, null, new ItemStack(Items.NETHERITE_PICKAXE));
    if (!l.removeBlock(at, false)) return "Face blocked";
    l.levelEvent(2001, at, Block.getId(state));
    r.ore = ore;
    ProductionLedger.get(l).drill(r.at,ore,l.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)
        ? drops.stream().mapToInt(ItemStack::getCount).sum() : 0);
    if (l.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
      for (var stack : drops) if (!stack.isEmpty()) r.buffer.add(stack.copy());
      if (ore) r.produced(l.getGameTime(), drops.stream().mapToInt(ItemStack::getCount).sum());
    }
    r.cursor++;
    book.setDirty();
    output(l, book, r);
    return "Drilling";
  }

  private static String update(ServerPlayer p, Rig r, Request q, List<Choice> unloaders, List<Choice> trains) {
    if (q.action() == Action.LIST) return "";
    var l = p.serverLevel();
    if (!SurveyMenu.loaded(l, r.at) || !l.mayInteract(p, r.at)
        || !(l.getBlockEntity(r.at) instanceof StationBlockEntity)) return "Station unavailable.";
    switch (q.action()) {
      case DRILL -> {
        if(r.pickupStation!=null) return "Pickup only. Use the XL8 remote to excavate.";
        r.enabled = !r.enabled;
      }
      case AUTO -> {
        if (!r.auto && unloaders.stream().noneMatch(c -> c.id().equals(r.destination)))
          return "Select a connected unloader first.";
        r.auto = !r.auto;
      }
      case THRESHOLD -> {
        if (Arrays.stream(LIMITS).noneMatch(i -> i == q.threshold())) return "Invalid threshold.";
        r.threshold = q.threshold();
      }
      case DESTINATION -> {
        if (unloaders.stream().noneMatch(c -> c.id().equals(q.target()))) return "Unloader unavailable.";
        r.destination = q.target();
      }
      case PONY -> {
        if (!q.target().equals(NONE) && trains.stream().noneMatch(c -> c.id().equals(q.target())))
          return "Train unavailable.";
        r.pony = q.target();
      }
      default -> { return ""; }
    }
    MiningLog.get(l).setDirty();
    return "";
  }

  static Page handle(ServerPlayer p, SurveyMenu menu, Request req) {
    var l = p.serverLevel();
    var sites = MiningLog.get(l).rigs.values().stream()
        .filter(r -> r.owner.equals(p.getUUID()) || p.hasPermissions(2))
        .sorted(Comparator.comparingDouble(r -> r.at.distSqr(menu.bench))).limit(128).toList();
    var mines = new ArrayList<Summary>();
    var trains = new ArrayList<Choice>();
    var unloaders = new ArrayList<Choice>();
    if (sites.isEmpty()) return new Page(menu.containerId, mines, BlockPos.ZERO, "", "", 0,0,0,0,0,0,0,0,
        false,false,64,NONE,NONE,unloaders,trains,"","");
    var r = sites.stream().filter(s -> s.at.equals(req.at())).findFirst().orElse(sites.getFirst());
    var stop = MineDispatch.stop(l, r);
    if (stop != null) {
      for (var point : stop.graph().getPoints(EdgePointType.STATION)) {
        var dock = MineDispatch.unloading(l, stop.graph(), point.getId());
        if (dock != null && dock.layout() == stop.dock().layout() && l.mayInteract(p, point.getBlockEntityPos()))
          unloaders.add(new Choice(point.getId(), clip(dock.name(), 128)));
        if (unloaders.size() == 64) break;
      }
      var owner = l.getServer().getPlayerList().getPlayer(r.owner);
      for (var t : Create.RAILWAYS.trains.values()) {
        if (t.graph != stop.graph() || owner == null || !OreHaul.permitted(owner,t) || !OreHaul.pony(t)
            || !stop.dock().fits(t)) continue;
        trains.add(new Choice(t.id, clip(t.name.getString(), 128)));
        if (trains.size() == 64) break;
      }
    }
    trains.sort(Comparator.comparing(Choice::name).thenComparing(Choice::id));
    unloaders.sort(Comparator.comparing(Choice::name).thenComparing(Choice::id));
    String msg = r.at.equals(req.at()) ? update(p,r,req,unloaders,trains) : "";
    for (var s : sites) mines.add(new Summary(s.at, s.name, s.state,
        s.state.equals("Drilling") || s.state.equals("Advancing"), s.stock));
    return new Page(menu.containerId, mines, r.at, msg, r.cargo, r.pickupStation!=null?-1:r.rpm, r.cursor / 9, r.rate(l.getGameTime()),
        r.total, r.slots, r.used, r.chute, r.spoil, r.enabled, r.auto, r.threshold, r.destination, r.pony,
        unloaders, trains, clip(r.collection, 128), r.pickupStation!=null?"Feed the center loading vault at "+r.pos(0,3,4).toShortString():"Power shaft at " + r.pos(2,6,3).toShortString());
  }
}
