package testmod;

import static testmod.Probe.require;
import static descentmines.SurveyMenu.*;
import static descentmines.TrackPlanner.*;
import static descentmines.PlanPackets.*;
import com.mojang.authlib.GameProfile;
import descentmines.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;

/** Disposable-server integration probe for the mine testing harness. */
public final class PlannerProbe {
  static Object get(Object source, String field) throws Exception {
    var f = source.getClass().getDeclaredField(field);
    f.setAccessible(true);
    return f.get(source);
  }

  static void order(ServerPlayer p, SurveyMenu m, Action a, int token, Draft d) throws Exception {
    var method = SurveyMenu.class.getDeclaredMethod("plan", ServerPlayer.class, Order.class);
    method.setAccessible(true);
    method.invoke(m, p, new Order(m.containerId, m.revision, a, token, d));
    m.broadcastChanges();
    require(get(get(m, "planner"), "pending") == null, "waiting on terrain");
  }

  static void build(ServerPlayer p, SurveyMenu m, Draft d) throws Exception {
    int rev = m.revision;
    order(p, m, Action.PREVIEW, 0, d);
    Object offer = get(get(m, "planner"), "offer");
    require(offer != null && get(offer, "before") != null, "preview denied " + d + m.planReport);
    order(p, m, Action.BUILD, (int)get(offer, "token"), null);
    require(m.revision == rev + 1, "build denied " + d + m.planReport);
  }

  static void undo(ServerPlayer p, SurveyMenu m) throws Exception {
    int rev = m.revision;
    var journal = get(get(m, "planner"), "last");
    require(journal != null, "undo unavailable");
    order(p, m, Action.UNDO, (int)get(journal, "token"), null);
    require(m.revision == rev + 1 && get(get(m, "planner"), "last") == null, "undo failed "+m.planReport);
    require(have(p, 2) == 64 && have(p, 1) == 40 && have(p, 0) == 20, "inexact refund");
  }

  public static void run(ServerLevel l) throws Exception {
    var profile = new GameProfile(UUID.randomUUID(), "Planner");
    var p = new ServerPlayer(l.getServer(), l, profile, ClientInformation.createDefault());
    p.connection = new Probe.TestPlayer(l, profile).connection;
    var track = MineTrack.get();
    var end = new BlockPos(1200, 230, 1100);
    var bench = end.south(12);
    for (int x = -56; x <= 72; x += 8)
      for (int z = -32; z <= 64; z += 8) l.getChunkAt(end.offset(x,0,z));
    l.setBlock(bench, SurveyBench.BLOCK.get().defaultBlockState(), 2);
    p.moveTo(Vec3.atBottomCenterOf(bench.south()));
    for (int x = -40; x <= 0; x++) {
      l.setBlock(end.east(x).below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 2);
      l.setBlock(end.east(x), track.east(), 18);
    }
    JunctionTest.supplies(p);
    var m = BenchTest.open(p, bench);
    int i = 0;
    while (!m.tips.get(i).pos().equals(end)) i++;
    var design = new Finish(Style.TIMBER, Light.SOUL, 4);
    var d = new Draft(i, Mode.EXTEND, design,
        List.of(new Point(1216,1100,1), new Point(1224,1124,0)));
    build(p,m,d);
    require(have(p,2)==16 && have(p,0)==8 && have(p,1)==16, "48 block price");
    require(l.getBlockState(new BlockPos(1224,231,1124)) == track.south(), "wrong destination");
    require(l.getBlockState(new BlockPos(1224,235,1122)).is(Blocks.SOUL_LANTERN), "soul light");
    if (track.narrow()) JunctionTest.connected(l, end.east(21).above(), end.east(24).south(3).above());
    var site = end.east(10).above(3);
    var prev = l.getBlockState(site);
    int rev = m.revision;
    int token = (int)get(get(get(m,"planner"),"last"),"token");
    l.setBlock(site, Blocks.GOLD_BLOCK.defaultBlockState(), 18);
    order(p, m, Action.UNDO, token, null);
    require(m.revision == rev && have(p,2)==16 && l.getBlockState(site).is(Blocks.GOLD_BLOCK),
        "undo overwrote later construction");
    l.setBlock(site, prev, 18);
    undo(p,m);
    order(p, m, Action.UNDO, token, null);
    require(m.revision == rev+1 && have(p,2)==64, "duplicate refund");
    System.out.println("PROBE changed site and undo replay rejected PASS");
    require(!l.getBlockState(end.east()).is(track.east().getBlock()), "undo missed rail");
    System.out.println("PROBE planner bend, grade, price, refund PASS");
    for (Mode mode : List.of(Mode.REFIT, Mode.LEFT, Mode.RIGHT)) {
      m = JunctionTest.select(p, bench, end.west(23));
      d = new Draft(0, mode, new Finish(Style.BLACKSTONE, Light.FROG, 8), List.of(new Point(1200,1100,0)));
      build(p,m,d);
      require(have(p,2)==(mode.widen()?40:64), "should reuse original rails");
      for (int x=-23; x<=0; x++) {
        require(l.getBlockState(end.east(x))==track.east(),"original rail");
        if (mode.widen()) require(l.getBlockState(end.east(x).south(mode==Mode.RIGHT?4:-4))==track.east(),"double");
      }
      if (mode.widen()) require(m.saved.getLast().twin(), "bookmark");
      undo(p,m);
    }
    System.out.println("PROBE retrofit and both sides of double PASS");
    m = BenchTest.open(p,bench);
    i = 0;
    while (!m.tips.get(i).pos().equals(end)) i++;
    d = new Draft(i, Mode.EXTEND, design, List.of(new Point(1232,1100,0)));
    order(p,m,Action.PREVIEW,0,d);
    var offer = get(get(m,"planner"),"offer");
    l.setBlock(end.east(29),Blocks.GOLD_BLOCK.defaultBlockState(),2);
    order(p,m,Action.BUILD,(int)get(offer,"token"),null);
    require(!l.getBlockState(end.east()).is(track.east().getBlock()) && have(p,2)==64,"partial stale build");
    System.out.println("PROBE changed terrain rejected PASS");
    m = JunctionTest.select(p, bench, end.west(15));
    var branch = new Draft(0, Mode.BRANCH, new Finish(Style.DEEPSLATE, Light.GLOWSTONE, 6),
        List.of(new Point(1185,1076,0)));
    build(p,m,branch);
    require(l.getBlockState(end.west(15).north(24)) == track.south(),"branch target");
    require(have(p,2)==40 && m.saved.getLast().pos().equals(end.west(15).north(24)), "branch bookmark");
    if (track.narrow()) JunctionTest.connected(l,end.west(18),end.west(15).north(3));
    System.out.println("PROBE planner branch PASS");
    for (int x=0; x<=272; x+=8)
      for (int z=-8; z<=16; z+=8) l.getChunkAt(end.offset(x,0,z));
    if (track.narrow()) {
      for (int z=-10; z<=10; z++) {
        var crossing = end.east(51).south(z);
        l.setBlock(crossing.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 2);
        l.setBlock(crossing, track.south(), 18);
      }
    }
    p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
    m=BenchTest.open(p,bench);
    i=0;
    while (!m.tips.get(i).pos().equals(end)) i++;
    long start=System.nanoTime();
    build(p,m,new Draft(i,Mode.EXTEND,new Finish(Style.COPPER,Light.LANTERN,6),
        List.of(new Point(1328,1100,0),new Point(1456,1100,0))));
    require(m.saved.getLast().pos().equals(end.east(256)), "256 bookmark");
    for(int x=1;x<=256;x++)
      require(l.getBlockState(end.east(x)).is(track.east().getBlock()),"gap at "+x);
    if(track.narrow()) require(track.crossing(l.getBlockState(end.east(51))),"planner diamond");
    System.out.println("PROBE full length PASS in "+((System.nanoTime()-start)/1000000)+"ms");
    p.closeContainer();
  }
}
