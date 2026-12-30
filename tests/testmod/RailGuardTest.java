package testmod;

import descentmines.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;

/** Dedicated Create 6.0.10 fixture. Invoke only in a disposable server test world. */
public final class RailGuardTest {
  private RailGuardTest() {}

  private static void require(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  private static Object field(String key) throws Exception {
    var f = Class.forName("descentmines.MineGuard").getDeclaredField(key);
    f.setAccessible(true);
    return f.get(null);
  }

  private static long count(String key) throws Exception {
    return (Long) field(key);
  }

  private static boolean gallery(ServerLevel l, BlockPos at) throws Exception {
    var m = MineWorks.class.getDeclaredMethod("inGallery", ServerLevel.class, BlockPos.class);
    m.setAccessible(true);
    return (boolean) m.invoke(null, l, at);
  }

  static void run(ServerLevel l, MineWorks.Site s, ServerPlayer p) throws Exception {
    var start = s.at(0, s.bottom(), s.kind() == MineWorks.Kind.COPPER ? 8 : 10);
    require(gallery(l, start), "missed starter");
    for (int x : new int[] {-2048, 2048}) {
      var far = s.at(x, s.bottom(), 10);
      boolean loaded = l.hasChunkAt(far);
      require(gallery(l, far), "missed rotated 1.2.4 route " + far);
      require(loaded == l.hasChunkAt(far), "old route lookup loaded terrain");
    }
    var plain = s.at(0, 265, 0);
    require(!gallery(l, plain), "ordinary surface track counted");
    if (!MineTrack.get().narrow()) return;
    // A real tick must pass through TrackTick. No second guarded update in this game tick.
    long first = count("bounded"), later = count("deferred");
    var block = l.getBlockState(start);
    block.tick(l, start, l.random);
    block.tick(l, start, l.random);
    long ran = count("bounded") - first, spread = count("deferred") - later;
    require(
        ran <= 1 && spread >= 1 && ran + spread == 2,
        "unexpected update budget " + ran + "/" + spread);
    require(((ThreadLocal<?>) field("ACTIVE")).get() == null, "leaked scope");
    System.out.println("RAIL GUARD PASS " + s.kind() + " old and starter, no load, tick budget");
    if (s.kind() != MineWorks.Kind.PINE) return;
    // A paid bench turn at another height, outside all generated mine bounds.
    var rail = MineTrack.get();
    var at = plain.south(3);
    // The simulated operator has no view-distance ticket. Load the four chunks
    // spanned by the 8 east, 8 south bend before the menu's loaded-only survey.
    for (int x : new int[] {0, 10})
      for (int z : new int[] {0, 8}) l.getChunkAt(plain.offset(x, 0, z));
    l.setBlock(at, SurveyBench.BLOCK.get().defaultBlockState(), 2);
    for (int x = -3; x <= 0; x++) {
      l.setBlock(plain.east(x).below(), Blocks.STONE.defaultBlockState(), 2);
      l.setBlock(plain.east(x), rail.east(), 2);
    }
    long before = count("deferred");
    rail.east().tick(l, plain, l.random);
    require(count("deferred") == before, "ordinary narrow rail deferred");
    p.moveTo(Vec3.atBottomCenterOf(at.south()));
    p.getInventory().items.set(0, new ItemStack(Items.IRON_INGOT, 16));
    p.getInventory().items.set(1, new ItemStack(Items.OAK_PLANKS, 32));
    p.getInventory().items.set(2, new ItemStack(SurveyMenu.railItem(), 32));
    var m = BenchTest.open(p, at);
    int k = 0;
    while (k < m.tips.size() && !m.tips.get(k).pos().equals(plain)) k++;
    require(k < m.tips.size(), "missing artificial tip");
    var route = m.tips.get(k).route(7);
    int offer = k * SurveyMenu.OPTIONS + 7;
    require(m.clickMenuButton(p, offer), "bench bend at alternate Y " + m.problems.get(offer));
    for (int i : new int[] {0, 1, 4, 5, 11, 12, 16}) {
      var q = route.at(i);
      var state = l.getBlockState(q);
      require(state.is(rail.east().getBlock()), "test track missing");
      state.tick(l, q, l.random);
    }
    require(count("deferred") == before + 7, "bench track outside old bounds missed");
    System.out.println(
        "RAIL GUARD PASS ordinary narrow track unaffected, outside survey bend, posts and"
            + " endpoints");
  }
}
