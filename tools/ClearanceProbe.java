package testmod;

import static testmod.Probe.require;
import descentmines.*;
import descentmines.TrackPlanner.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;

final class ClearanceProbe {
  static void run(ServerLevel l) throws Exception {
    var pos = new BlockPos(904,230,904);
    var bench = pos.south(5);
    for (int x=-32;x<=48;x+=8)
      for (int z=-16;z<=16;z+=8) l.getChunkAt(pos.offset(x,0,z));
    var profile = new GameProfile(UUID.randomUUID(),"Surveyor");
    var p = new ServerPlayer(l.getServer(),l,profile,ClientInformation.createDefault());
    p.connection = new Probe.TestPlayer(l,profile).connection;
    p.moveTo(bench.south().getCenter());
    p.getInventory().items.set(0,new ItemStack(Items.IRON_INGOT,16));
    p.getInventory().items.set(1,new ItemStack(Items.ACACIA_PLANKS,16));
    p.getInventory().items.set(2,new ItemStack(SurveyMenu.railItem(),16));
    l.setBlock(bench,SurveyBench.BLOCK.get().defaultBlockState(),18);
    for (int n=-12;n<=0;n++) {
      l.setBlock(pos.east(n).below(),Blocks.STONE.defaultBlockState(),18);
      l.setBlock(pos.east(n),MineTrack.get().east(),18);
    }
    var ore=pos.east(7).north(2).above(4);
    l.setBlock(ore,Blocks.DIAMOND_ORE.defaultBlockState(),18);
    var open=SurveyMenu.class.getDeclaredMethod("open",ServerPlayer.class,BlockPos.class);
    open.setAccessible(true);
    open.invoke(null,p,bench);
    var m=(SurveyMenu)p.containerMenu;
    int i=0;
    while(!m.tips.get(i).pos().equals(pos))i++;
    var problem=m.problems.get(i*SurveyMenu.OPTIONS);
    require(!m.tips.get(i).allowed(0) && problem.pos().equals(ore),"blocked preview "+problem);
    require(!m.clickMenuButton(p,i*SurveyMenu.OPTIONS),"quick bypass");
    var d=new Draft(i, Mode.EXTEND,Finish.DEFAULT,List.of(new Point(912,904,0)));
    var plan=SurveyMenu.class.getDeclaredMethod("plan",ServerPlayer.class,PlanPackets.Order.class);
    plan.setAccessible(true);
    plan.invoke(m,p,new PlanPackets.Order(m.containerId,m.revision,PlanPackets.Action.PREVIEW,0,d));
    m.broadcastChanges();
    require(m.planReport.failed() && m.planReport.token()==0
        && m.planReport.message().contains(ore.toShortString()),"planner bypass "+m.planReport);
    require(l.getBlockState(ore).is(Blocks.DIAMOND_ORE) && SurveyMenu.have(p,2)==16,"lost ore or payment");
    p.closeContainer();
    l.setBlock(ore,Blocks.AIR.defaultBlockState(),18);
    open.invoke(null,p,bench);
    m=(SurveyMenu)p.containerMenu;
    require(m.tips.get(i).allowed(0),"cleared route refused");
    l.setBlock(ore,Blocks.STONE.defaultBlockState(),18);
    m.clickMenuButton(p,i*SurveyMenu.OPTIONS);
    require(l.getBlockState(ore).is(Blocks.STONE) && SurveyMenu.have(p,2)==16
        && l.getBlockState(pos.east()).isAir(),"stale preview bypass");
    p.closeContainer();
    System.out.println("PROBE PASS quick build and advanced planner refused ore, stale quote spent nothing");
    // Simulate a player finishing the excavation without a special locomotive.
    l.setBlock(ore,Blocks.AIR.defaultBlockState(),18);
    open.invoke(null,p,bench);
    m=(SurveyMenu)p.containerMenu;
    require(m.tips.get(i).pos().equals(pos) && m.clickMenuButton(p,i*SurveyMenu.OPTIONS),
        "paid extension after excavation failed");
    for (int n=1;n<=8;n++)
      require(l.getBlockState(pos.east(n)).is(MineTrack.get().east().getBlock()),"rail missing at "+n);
    require(SurveyMenu.have(p,2)==8,"incorrect rail payment after excavation");
    p.closeContainer();
    System.out.println("PROBE PASS paid eight-block extension after manual excavation");
  }
}
