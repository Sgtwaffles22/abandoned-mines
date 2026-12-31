package descentmines;

import static descentmines.TrackPlanner.*;
import static descentmines.PlanPackets.*;
import static descentmines.SurveyMenu.*;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** One server-side quote and one undo record per open workbench. */
final class PlanSession {
  private record Quote(int token, int revision, Tip origin, Draft draft, Layout line,
                       Map<BlockPos, BlockState> before, Map<BlockPos, BlockState> proposed) {}
  private record Journal(int token, Quote quote, List<ItemStack> receipt, List<Tip> oldEnds,
                         List<Tip> newEnds, Map<BlockPos, BlockState> after,
                         Map<BlockPos, CompoundTag> entities) {}
  private Quote offer;
  private Journal last;
  private SurveyChunks chunks;
  private Order pending;
  private int sequence;
  private long nextPreview;

  boolean busy() { return pending != null; }
  void invalidate() { offer = null; last = null; }

  void close() {
    if (chunks != null) chunks.release();
    chunks = null;
    pending = null;
  }

  void begin(ServerPlayer p, SurveyMenu m, Order order) {
    if (m.revision != order.revision()) {
      fail(p, m, "Map changed. Preview again.");
      return;
    }
    if (order.action() == Action.PREVIEW) {
      if (p.serverLevel().getGameTime() < nextPreview) {
        fail(p, m, "Wait a moment and preview again.");
        return;
      }
      nextPreview = p.serverLevel().getGameTime() + 5;
      var draft = order.draft();
      if (draft.index() < 0 || draft.index() >= m.tips.size()) {
        fail(p, m, "Select a rail first.");
        return;
      }
      var origin = m.tips.get(draft.index());
      try {
        offer = new Quote(++sequence, m.revision, origin, draft, solve(origin, draft), null, null);
      } catch (IllegalArgumentException e) {
        fail(p, m, e.getMessage());
        return;
      }
    } else if (order.action() == Action.BUILD) {
      if (offer == null || offer.token != order.token() || offer.revision != m.revision
          || offer.before == null) {
        fail(p, m, "Preview this plan first.");
        return;
      }
    } else if (last == null || last.token != order.token()) {
      fail(p, m, "Nothing left to undo.");
      return;
    }
    var line = order.action() == Action.UNDO ? last.quote.line : offer.line;
    chunks = new SurveyChunks(p.serverLevel(), line.routes());
    pending = order;
  }

  void tick(ServerPlayer p, SurveyMenu m) {
    if (!chunks.ready()) {
      if (p.serverLevel().getGameTime() - chunks.started < 500) return;
      fail(p, m, "Terrain still loading. Try a shorter plan.");
      return;
    }
    try {
      if (pending.revision() != m.revision) fail(p, m, "Map changed. Preview again.");
      else if (pending.action() == Action.UNDO) undo(p, m);
      else run(p, m, pending.action() == Action.BUILD);
    } finally {
      close();
    }
  }

  private void reply(ServerPlayer p, SurveyMenu m, String message, boolean failed, boolean done,
                     List<BlockPos> diamonds, int glass, int bridges) {
    m.planReport = new Report(m.containerId, m.revision,
        offer == null ? 0 : offer.token, last == null ? 0 : last.token, message,
        failed, done, diamonds, glass, bridges);
    PacketDistributor.sendToPlayer(p, m.planReport);
  }

  private void fail(ServerPlayer p, SurveyMenu m, String error) {
    offer = null;
    close();
    reply(p, m, error, true, false, List.of(), 0, 0);
  }

  private static String checkRails(ServerLevel l, Layout line) {
    var track = MineTrack.get();
    for (var r : line.routes()) {
      var rail = r.exit().getAxis() == Direction.Axis.X ? track.east() : track.south();
      for (int i = 1; i <= r.length(); i++) {
        for (int offset = 0; offset <= (r.tip().twin() ? 4 : 0); offset += 4) {
          var at = r.rail(i, offset);
          if (!loaded(l, at)) return "Unloaded track at " + at.toShortString();
          var state = l.getBlockState(at);
          boolean extra = offset == 0 ? line.mode() == Mode.LEFT : line.mode() == Mode.RIGHT;
          if (!extra && state != rail) return "Need straight rail at " + at.toShortString();
          if (extra && state == rail) return "Already double at " + at.toShortString();
        }
      }
    }
    return null;
  }

  private void run(ServerPlayer p, SurveyMenu m, boolean build) {
    var l = p.serverLevel();
    var q = offer;
    var line = q.line;
    if (!live(l, q.origin)) { fail(p, m, "Rail changed. Select it again."); return; }
    if (line.mode().refit()) {
      String error = checkRails(l, line);
      if (error != null) { fail(p, m, error); return; }
    }
    if (build && !affordable(p, line::cost)) { fail(p, m, "Missing construction materials."); return; }

    var finish = q.draft.finish();
    var brick = TunnelPlan.material(l, q.origin, m.stationStyle, finish);
    int phase = q.origin.existing() ? 0 : TunnelPlan.frameAge(l, q.origin, brick);
    var sections = new ArrayList<TunnelPlan>();
    var blocks = new LinkedHashMap<BlockPos, BlockState>();
    var diamonds = new ArrayList<BlockPos>();
    int glass = 0, bridges = 0;
    var occupied = new HashSet<BlockPos>();
    for (var r : line.routes()) {
      // Adjacent sections share only a possible temporary water seal. Never
      // let a U-turn cut back across another part of the same unbuilt plan.
      var cut = new HashSet<BlockPos>();
      for (int i = 1; i <= (r.tip().existing() ? Math.abs(r.spur()) : r.length()); i++) {
        var at = r.tip().existing() ? r.branch(i) : r.center(i);
        int radius = !r.tip().existing() && r.tip().twin() ? 5 : 3;
        var side = r.tip().existing() ? r.exit() : r.heading(i).getClockWise();
        for (int j = -radius; j <= radius; j++) cut.add(at.relative(side, j).atY(0));
        if (r.turns() && i == r.pivot()) for (int x = 1; x < radius; x++)
          for (int z = 1 - radius; z < radius; z++)
            cut.add(at.relative(side, z).relative(r.tip().direction(), x).atY(0));
      }
      if (!Collections.disjoint(occupied, cut)) { fail(p, m, "Plan overlaps itself."); return; }
      occupied.addAll(cut);
      var section = new TunnelPlan(l, r, m.stationStyle, finish, brick, phase, line.mode().refit());
      var problem = section.check(l, build ? p : null);
      if (problem != null) { fail(p, m, problem.description()); return; }
      for (var entry : section.blocks.entrySet()) {
        var old = blocks.get(entry.getKey());
        if (old != null && old != entry.getValue()) {
          if (entry.getValue().is(net.minecraft.world.level.block.Blocks.GLASS)) continue;
          if (!old.is(net.minecraft.world.level.block.Blocks.GLASS)) {
            fail(p, m, "Conflicting cuts at " + entry.getKey().toShortString()); return;
          }
        }
        blocks.put(entry.getKey(), entry.getValue());
      }
      sections.add(section);
      phase += r.tip().existing() ? Math.abs(r.spur()) : r.length();
      diamonds.addAll(section.crossings());
      if (section.structures.glass) glass++;
      if (section.structures.bridge) bridges++;
    }
    var before = new LinkedHashMap<BlockPos, BlockState>();
    boolean reversible = true;
    for (var entry : blocks.entrySet()) {
      var at = entry.getKey();
      var old = l.getBlockState(at);
      before.put(at, old);
      if (old == entry.getValue()) continue;
      if (old.hasBlockEntity() && l.getBlockEntity(at) != null) reversible = false;
      if (!l.mayInteract(p, at)) { fail(p, m, "Protected at " + at.toShortString()); return; }
    }
    if (MineTrack.get().narrow() && CreateTraffic.trainIn(l, blocks.keySet())) {
      fail(p, m, "Move the train off this section."); return;
    }
    if (!build) {
      offer = new Quote(q.token, q.revision, q.origin, q.draft, line, before, blocks);
      String note = "Ready to build";
      if (!reversible) note = "Rail connection. Undo unavailable.";
      reply(p, m, note, false, false, diamonds, glass, bridges);
      return;
    }
    if (!before.equals(q.before) || !blocks.equals(q.proposed)) {
      fail(p, m, "Terrain changed. Preview again."); return;
    }

    var receipt = new ArrayList<ItemStack>();
    var log = SurveyLog.get(l);
    var history = log.at(m.bench);
    var error = TunnelPlan.commit(p, blocks, line::cost,
        () -> sections.forEach(section -> section.connect(l)), receipt, false);
    if (error != null) { fail(p, m, error); return; }
    invalidate();
    if (!line.mode().refit()) for (var r : line.routes()) log.built(m.bench, r);
    else if (line.mode().widen()) log.widen(l, m.bench, line);
    if (reversible) {
      var after = new HashMap<BlockPos, BlockState>();
      var entities = new HashMap<BlockPos, CompoundTag>();
      for (var at : blocks.keySet()) {
        var state = l.getBlockState(at);
        after.put(at, state);
        var data = equipment(l, at, state);
        if (data != null) entities.put(at, data);
      }
      last = new Journal(++sequence, q, receipt, history, log.at(m.bench), after, entities);
    }
    finish(p, m, line.end(), (line.mode().refit() ? "Updated " : "Built ") + line.length()
        + " blocks to " + line.end().toShortString());
  }

  private void finish(ServerPlayer p, SurveyMenu m, BlockPos focus, String message) {
    m.completed(focus, message);
    reply(p, m, message, false, true, List.of(), 0, 0);
  }

  private static CompoundTag equipment(ServerLevel l, BlockPos at, BlockState state) {
    var be = state.hasBlockEntity() ? l.getBlockEntity(at) : null;
    if (be == null) return null;
    var data = be.saveWithFullMetadata(l.registryAccess());
    // Chunk reloads and mod callbacks can attach an empty data compound.
    // Keep the actual curve data (including material, endpoints and girders).
    if (data.getCompound("NeoForgeData").isEmpty()) data.remove("NeoForgeData");
    if (MineTrack.get().narrow() && state.is(MineTrack.get().east().getBlock())) {
      if (!data.getBoolean("AlternateModel")) data.remove("AlternateModel");
      data.remove("keepPacked");
    }
    return data;
  }

  private static boolean unchanged(BlockState expected, BlockState actual) {
    if (expected == actual) return true;
    if (!MineTrack.get().narrow()) return false;
    // Create adds temporary collision cells in the air along a curve on tick.
    var fake = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(
        net.minecraft.resources.ResourceLocation.parse("create:fake_track")).orElse(null);
    if (fake == null) return false;
    return expected.isAir() && actual.is(fake) || actual.isAir() && expected.is(fake);
  }

  private void undo(ServerPlayer p, SurveyMenu m) {
    var l = p.serverLevel();
    var j = last;
    var log = SurveyLog.get(l);
    if (!log.at(m.bench).equals(j.newEnds)) { fail(p, m, "Rail ends changed."); return; }
    if (MineTrack.get().narrow() && CreateTraffic.trainIn(l, j.after.keySet())) {
      fail(p, m, "Move the train first."); return;
    }
    var restore = new LinkedHashMap<BlockPos, BlockState>();
    for (var at : j.after.keySet()) {
      if (!loaded(l, at) || !unchanged(j.after.get(at), l.getBlockState(at))
          || !l.getWorldBorder().isWithinBounds(at) || !l.mayInteract(p, at)) {
        fail(p, m, "Site changed at " + at.toShortString()); return;
      }
      var old = j.quote.before.get(at);
      var now = j.after.get(at);
      if (old == now) continue;
      // Straight Create tracks implement EntityBlock but only curve anchors
      // actually hold a block entity. Compare both presence and contents.
      if (!Objects.equals(equipment(l, at, now), j.entities.get(at))) {
        fail(p, m, "Equipment changed at " + at.toShortString()); return;
      }
      if (!now.isAir() && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, at, now, p)).isCanceled()) {
        fail(p, m, "Undo denied at " + at.toShortString()); return;
      }
      if (!l.getEntities((net.minecraft.world.entity.Entity) null, new AABB(at),
          e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
        fail(p, m, "Clear the work site first."); return;
      }
      restore.put(at, old);
    }
    var error = TunnelPlan.commit(p, restore, i -> 0, () -> {}, null, true);
    if (error != null) { fail(p, m, error); return; }
    invalidate();
    log.restore(m.bench, j.oldEnds);
    for (var stack : j.receipt) p.getInventory().placeItemBackInInventory(stack);
    finish(p, m, j.quote.origin.pos(), "Construction undone");
  }
}
