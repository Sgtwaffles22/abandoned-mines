package testmod;
import static testmod.Probe.require;
import com.simibubi.create.content.contraptions.elevator.ElevatorContactBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import terramines.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Rotation;
final class BarrierProbe {
  // Drive one stroke without requiring a simulation ticket for every test site.
  static void stroke(ServerLevel l, MineWorks.Site site, int c, boolean raising) {
    int y=site.bottom();
    for(int step=1; step<=4; step++) for(int dx=-2;dx<=2;dx++) {
      var base=site.at(c+dx,y-1,4);
      var pos=base.above();
      l.getBlockState(base).tick(l,base,l.random);
      var panel=l.getBlockState(pos);
      int height=raising ? step : 4-step;
      if(height==0) {
        require(panel.isAir(),"panel failed to retract "+pos);
        continue;
      }
      require(panel.is(LiftBarrier.PANEL.get()) && panel.getValue(LiftBarrier.HEIGHT)==height,
          "stroke "+height+" "+pos+" "+panel);
      var shape=panel.getCollisionShape(l,pos,CollisionContext.empty()).bounds();
      require(shape.maxY==1.5 && (site.swapsAxes() ? shape.getXsize() : shape.getZsize())==.125,
          "panel collision "+shape);
    }
  }

  static void mounting(ServerLevel l) {
    var base = new BlockPos(8, 275, 8);
    for (var face : Direction.values()) for (var look : Direction.Plane.HORIZONTAL) {
      var state = LiftBarrier.BASE.get().placement(face, look);
      var panel = base.relative(face);
      var power = base.relative(face.getOpposite());
      l.setBlock(base,state,3);
      for (int i=0;i<4;i++) {
        l.getBlockState(base).tick(l,base,l.random);
        var blade = l.getBlockState(panel);
        require(blade.is(LiftBarrier.PANEL.get()),"wrong extension "+state+" "+face);
        var bounds = blade.getShape(l,panel).bounds();
        double extent = (i+1)*.25;
        var axis=face.getAxis();
        if (face.getAxisDirection()==Direction.AxisDirection.POSITIVE)
          require(bounds.min(axis)==0 && bounds.max(axis)==extent,"inverted stroke "+state);
        else require(bounds.max(axis)==1 && bounds.min(axis)==1-extent,"inverted stroke "+state);
      }
      l.setBlock(power,Blocks.REDSTONE_BLOCK.defaultBlockState(),3);
      for(int i=0;i<4;i++) l.getBlockState(base).tick(l,base,l.random);
      require(l.getBlockState(panel).isAir(),"redstone failed "+state);
      l.removeBlock(power,false);
      l.getBlockState(base).tick(l,base,l.random);
      require(l.getBlockState(panel).is(LiftBarrier.PANEL.get()),"failed to extend "+state);
      l.removeBlock(base,false);
      require(l.getBlockState(panel).isAir(),"orphan "+state);
    }
    System.out.println("PROBE PASS all six faces, four look directions, collision, redstone and removal");
  }

  // Exercise the ledger's obstruction check as well as the shaft writer.
  static void restoreLifts(ServerLevel l, MineWorks.Site site) throws Exception {
    var at=site.bench();
    var ledger=(RestorationBench.Ledger)l.getBlockEntity(at);
    var advance=RestorationBench.Ledger.class.getDeclaredMethod("advance",ServerLevel.class,MineWorks.Site.class);
    advance.setAccessible(true);
    var profile=new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Builder");
    var player=new net.minecraft.server.level.ServerPlayer(l.getServer(),l,profile,
        net.minecraft.server.level.ClientInformation.createDefault());
    player.connection=new Probe.TestPlayer(l,profile).connection;
    player.moveTo(at.getX()+.5,at.getY(),at.getZ()+2);
    for (int lift=0;lift<2;lift++) {
      int c=lift==0 ? 0 : site.freightCenter();
      var sensor=site.at(c-1,site.bottom()+5,-3);
      var obstacle=site.at(c-2,site.bottom()+8,1);
      l.setBlock(sensor,Blocks.SCULK_SENSOR.defaultBlockState(),2);
      l.setBlock(obstacle,Blocks.BARREL.defaultBlockState(),2);
      var tag=ledger.saveWithoutMetadata(l.registryAccess());
      tag.putIntArray("Paid",RestorationBench.bill(lift).stream().mapToInt(cost -> cost.count()).toArray());
      ledger.loadWithComponents(tag,l.registryAccess());
      var menu=new RestorationBench.Menu(1,ledger,site);
      require(menu.clickMenuButton(player,lift*2+1),"start lift");
      advance.invoke(ledger,l,site);
      ledger.loadWithComponents(ledger.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
      menu=new RestorationBench.Menu(2,ledger,site);
      require(menu.blocked() && menu.status()==1 && menu.obstructionHint().equals(obstacle.toShortString()),
          "protected obstruction and payment after reload");
      require(l.getBlockState(obstacle).is(Blocks.BARREL) && l.getBlockState(sensor).is(Blocks.SCULK_SENSOR),
          "blocked slice must remain intact");
      l.setBlock(obstacle,Blocks.SCULK_CATALYST.defaultBlockState(),2);
      require(menu.clickMenuButton(player,lift*2+1),"retry lift");
      for(int i=0;i<2;i++)advance.invoke(ledger,l,site);
      menu.broadcastChanges();
      require(!menu.blocked() && menu.stage()==lift+1 && l.getBlockState(sensor).isAir()
          && l.getBlockState(obstacle).isAir(),"excavate sculk and finish lift");
    }
  }

  static void surface(ServerLevel l, MineWorks.Site site) {
    int h=site.top(), freight=site.freightCenter();
    var gates=new java.util.ArrayList<BlockPos>();
    for(int i=-2;i<=2;i++)gates.add(site.at(i,h-1,5));
    for(int x:new int[]{-5,5}) for(int z=-4;z<=1;z++)gates.add(site.at(x,h-1,z));
    var stripe=l.getBlockState(site.at(0,h-1,4)).getBlock();
    for(var gate:gates) require(l.getBlockState(gate).is(stripe),"unpainted entrance "+gate);
    for(int x=-2;x<=2;x++) require(!l.getBlockState(site.at(freight+x,h+3,4)).is(LiftBarrier.BASE.get()),"ceiling gate");
  }

  static void run(ServerLevel l) throws Exception {
    mounting(l);
    var ctor=MineWorks.class.getDeclaredConstructor(WorldGenLevel.class,MineWorks.Site.class,ChunkPos.class);
    ctor.setAccessible(true);
    var head=MineWorks.class.getDeclaredMethod("head");
    head.setAccessible(true);
    var restore=MineWorks.class.getDeclaredMethod("restore",ServerLevel.class,MineWorks.Site.class,int.class,int.class,List.class);
    restore.setAccessible(true);
    int n=0;
    for (var kind:MineWorks.Kind.values()) for (var rot:Rotation.values()) {
      var site=new MineWorks.Site(8+64*(n%4),8+64*(n/4),230,206,kind,1342L,rot,false);
      var build=ctor.newInstance(l,site,new ChunkPos(site.bench()));
      head.invoke(build);
      int[] centers={0,site.freightCenter()};
      for(int c:centers)YardProbe.border(l,site,c,site.top(),true);
      restoreLifts(l,site);
      restore.invoke(null,l,site,2,0,List.of());
      for(int c:centers)for(int floor:site.levels()) YardProbe.border(l,site,c,floor,false);
      surface(l,site);
      for(int c:centers) {
        // The optional player-built cassette must remain functional on the new sill.
        for(int x=-2;x<=2;x++) l.setBlock(site.at(c+x,site.bottom()-1,4),
            LiftBarrier.BASE.get().placement(Direction.UP,rot.rotate(Direction.NORTH)),2);
        var at=site.at(c,site.bottom()-1,3);
        var contact=l.getBlockState(at);
        var signal=contact.setValue(ElevatorContactBlock.POWERED,true);
        l.setBlock(at,signal,2);
        stroke(l,site,c,true);
        l.setBlock(at,contact.setValue(ElevatorContactBlock.POWERING,true),2);
        stroke(l,site,c,false);
        l.setBlock(at,contact,2);
        stroke(l,site,c,true);
        var gate=site.at(c,site.bottom(),4);
        l.removeBlock(gate.below(),false);
        require(l.getBlockState(gate).isAir(),"orphan panel");
        l.setBlock(gate,Blocks.BARREL.defaultBlockState(),3);
        l.setBlock(gate.below(),l.getBlockState(site.at(c+1,site.bottom()-1,4)),3);
        l.getBlockState(gate.below()).tick(l,gate.below(),l.random);
        require(l.getBlockState(gate).is(Blocks.BARREL),"overwrote player block");
      }
      n++;
      System.out.println("PROBE PASS "+kind+" "+rot+" both seals and four lift landings");
    }
  }
}
