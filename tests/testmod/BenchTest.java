package testmod;

import descentmines.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

public class BenchTest {
  static void require(boolean test, String msg) {
    if (!test) throw new AssertionError(msg);
  }

  static SurveyMenu open(ServerPlayer p, BlockPos at) {
    var l = p.serverLevel();
    l.getBlockState(at)
        .useWithoutItem(l, p, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    require(p.containerMenu instanceof SurveyMenu, "missing survey " + p.containerMenu);
    return (SurveyMenu) p.containerMenu;
  }

  public static void run(ServerLevel l, MineWorks.Site s, ServerPlayer p) throws Exception {
    BlockPos at = s.at(4, s.bottom(), 5);
    require(l.getBlockState(at).is(SurveyBench.BLOCK.get()), "bench " + l.getBlockState(at));
    require(s.east() == 49 && s.west() == 49, "long line");
    int z = s.kind() == MineWorks.Kind.COPPER ? 8 : 10;
    for (int x : new int[] {-48, 48}) {
      require(l.getBlockState(s.at(x, s.bottom(), z)).is(MineTrack.get().east().getBlock()), "end");
      require(
          !l.getBlockState(s.at(x + Integer.signum(x), s.bottom(), z))
              .is(MineTrack.get().east().getBlock()),
          "runaway line");
      for (int v = -3; v <= 3; v++)
        for (int u = 45; u <= 80; u += 5)
          l.getChunkAt(s.at(u * Integer.signum(x), s.bottom(), z + v * 6));
    }
    p.moveTo(Vec3.atBottomCenterOf(s.at(4, s.bottom(), 6)));
    var m = open(p, at);
    System.out.println("BENCH " + s.kind() + " " + m.tips + " rail " + SurveyMenu.railItem());
    require(!m.clickMenuButton(p, -1) && !m.clickMenuButton(p, 120), "bad click");
    int k = 0;
    boolean twin = s.kind() == MineWorks.Kind.COPPER;
    int opt = twin ? 1 : 4;
    while (k < m.tips.size()
        && (!m.tips.get(k).allowed(opt) || Math.abs(s.local(m.tips.get(k).pos()).getX()) != 48))
      k++;
    require(k < m.tips.size(), "no eligible main end");
    int id = k * 10 + opt;
    var r = m.tips.get(k).route(opt);
    require(r.tip().twin() == twin, "width");
    // Reproduce the fungal cave floor and giant mushrooms that blocked every
    // starter main and spur at a Copper Crown site. These must be excavatable
    // on the server as well as visible as terrain on the survey map.
    var cave =
        List.of(
            Blocks.MYCELIUM, Blocks.RED_MUSHROOM, Blocks.MUSHROOM_STEM, Blocks.RED_MUSHROOM_BLOCK,
            Blocks.ROOTED_DIRT, Blocks.MOSS_BLOCK, Blocks.BROWN_MUSHROOM, Blocks.AMETHYST_BLOCK);
    for (int i = 0; i < cave.size(); i++)
      l.setBlock(
          r.at(2 + i / 2).above(i % 2),
          cave.get(i).defaultBlockState(),
          Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    m = open(p, at);
    require(m.tips.get(k).allowed(opt) && !m.problems.containsKey(id), "fungal cave blocked");
    int dx = r.at(2).getX() - at.getX(), dz = r.at(2).getZ() - at.getZ();
    require(
        m.map[(SurveyMenu.R + dz) * SurveyMenu.SIZE + SurveyMenu.R + dx] == SurveyMenu.ROCK,
        "mycelium reported as structure");
    p.getInventory().clearContent();
    p.getInventory().items.set(0, new ItemStack(Items.IRON_INGOT, 10));
    require(
        !m.clickMenuButton(p, id) && p.getInventory().getItem(0).getCount() == 10, "free build");
    p.getInventory().items.set(1, new ItemStack(Items.SPRUCE_PLANKS, 6));
    p.getInventory().items.set(2, new ItemStack(Items.OAK_PLANKS, 18));
    p.getInventory().items.set(3, new ItemStack(SurveyMenu.railItem(), 40));
    m = open(p, at);
    var obstruction = r.at(14).above(2);
    var old = l.getBlockState(obstruction);
    l.setBlock(obstruction, Blocks.BARREL.defaultBlockState(), 2);
    var start = l.getBlockState(r.at(1));
    require(
        !m.clickMenuButton(p, id)
            && l.getBlockState(r.at(1)) == start
            && SurveyMenu.have(p, 0) == 10,
        "blocked");
    for (var block : List.of(Blocks.BARREL, Blocks.WATER, Blocks.BEDROCK, Blocks.IRON_BLOCK)) {
      l.setBlock(obstruction, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
      m = open(p, at);
      var issue = m.problems.get(id);
      require(
          !m.tips.get(k).allowed(opt)
              && issue != null
              && issue.pos().equals(obstruction)
              && issue.block() == block
              && !m.clickMenuButton(p, id)
              && SurveyMenu.have(p, 0) == 10,
          "expected protected obstruction " + block + ", saw " + issue);
    }
    l.setBlock(obstruction, old, 2);
    m = open(p, at);
    var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
    java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent>
        veto =
            event -> {
              if (event.getEntity() == p) event.setCanceled(true);
            };
    bus.addListener(
        net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent.class, veto);
    try {
      require(
          !m.clickMenuButton(p, id)
              && l.getBlockState(r.at(1)) == start
              && SurveyMenu.have(p, 0) == 10,
          "cancelled placement rollback");
    } finally {
      bus.unregister(veto);
    }
    m = open(p, at);
    require(m.clickMenuButton(p, id), "build");
    require(l.getBlockState(r.at(2).above()).isAir(), "mushroom not cleared");
    System.out.println("BENCH PASS fungal cave and protected obstructions " + s.kind());
    require(!m.clickMenuButton(p, id), "replay");
    require(
        SurveyMenu.have(p, 0) == 10 - r.cost(0)
            && SurveyMenu.have(p, 1) == 24 - r.cost(1)
            && SurveyMenu.have(p, 2) == 40 - r.cost(2),
        "wrong price");
    for (int i = 1; i <= r.length(); i++) {
      if (MineTrack.get().narrow() && r.turns() && Math.abs(i - 8) < 3) continue;
      var q = r.at(i);
      require(
          l.getBlockState(q).is(MineTrack.get().east().getBlock()),
          "gap " + q + " " + l.getBlockState(q));
      if (twin)
        require(
            l.getBlockState(q.relative(r.exit().getClockWise(), 4))
                .is(MineTrack.get().east().getBlock()),
            "missing twin");
      require(
          l.getBlockState(q.below()).isSolid() && l.getBlockState(q.above(3)).isAir(), "support");
    }
    if (r.turns()) {
      if (MineTrack.get().narrow()) {
        for (int i : new int[] {5, 11}) {
          var entity = l.getBlockEntity(r.at(i));
          require(
              ((Map<?, ?>) entity.getClass().getMethod("getConnections").invoke(entity))
                  .containsKey(r.at(16 - i)),
              "bad bend");
        }
      } else
        require(l.getBlockState(r.at(8)).getValue(RailBlock.SHAPE).ordinal() >= 6, "vanilla bend");
    }
    m = open(p, at);
    require(m.tips.stream().anyMatch(t -> t.pos().equals(r.at(16))), "cannot extend again");
    if (s.kind() == MineWorks.Kind.FLOOD && !MineTrack.get().narrow()) {
      int next = 0;
      while (!m.tips.get(next).pos().equals(r.at(16))) next++;
      var tip = m.tips.get(next);
      require(
          tip.allowed(0) && m.clickMenuButton(p, next * SurveyMenu.OPTIONS),
          "extend from paid bend");
      require(
          l.getBlockState(tip.route(0).at(8)).is(Blocks.RAIL)
              && SurveyMenu.have(p, 0) == 4
              && SurveyMenu.have(p, 1) == 12
              && SurveyMenu.have(p, 2) == 16,
          "second order");
      System.out.println("BENCH PASS second order from new rail end");
    } else p.closeContainer();
    System.out.println(
        "BENCH PASS "
            + s.kind()
            + " "
            + r
            + " cost "
            + r.cost(0)
            + "/"
            + r.cost(1)
            + "/"
            + r.cost(2));
  }
}
