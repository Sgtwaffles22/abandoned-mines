package testmod;
import com.simibubi.create.content.contraptions.elevator.*;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;

import static testmod.Probe.require;

import com.mojang.authlib.GameProfile;
import descentmines.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Passenger integration fixture for the disposable NeoForge test server. */
final class MineProbe {
  static void clearance(ServerLevel l, BlockPos p, boolean east) {
    for (int lateral = -2; lateral <= 2; lateral++)
      for (int h = 0; h < 4; h++) {
        if (lateral == 0 && h == 0) continue;
        var pos = p.offset(east ? 0 : lateral, h, east ? lateral : 0);
        var st = l.getBlockState(pos);
        // At a vanilla T-junction the side rail and its lever flank the through rail.
        if (h == 0 && !MineTrack.get().narrow() && (st.is(Blocks.RAIL) || st.is(Blocks.LEVER)))
          continue;
        require(st.isAir(), "train clearance " + pos + " " + st + " rail " + p);
      }
  }

  // This probe runs inside GameTestServer initialization, before the
  // normal server loop. Exercise the real block tickers for this yard.
  @SuppressWarnings({"unchecked","rawtypes"})
  static Runnable machine(ServerLevel l, BlockPos pos) {
    var be=l.getBlockEntity(pos);
    if (be==null) return ()->{};
    var block=be.getBlockState();
    net.minecraft.world.level.block.entity.BlockEntityTicker ticker=block.getTicker(l,be.getType());
    return ()->{ if(ticker!=null&&!be.isRemoved())ticker.tick(l,pos,be.getBlockState(),be); };
  }
  static Runnable machines(ServerLevel l, MineWorks.Site s){
    var parts=new ArrayList<Runnable>();
    for(int a=-19;a<=22;a++)for(int t=1;t<=11;t++)for(int z=4;z<=11;z++){
      var pos=s.at(a*s.freightSide(),s.top()+t,z);
      if(l.getBlockState(pos).hasBlockEntity())parts.add(machine(l,pos));
    }
    return ()->parts.forEach(Runnable::run);
  }
  static void spacing(com.simibubi.create.content.trains.entity.Train train, boolean surface) {
    Vec3 previous = null;
    for (int i = 0; i < train.carriages.size(); i++) {
      var car = train.carriages.get(i);
      var front = car.leadingBogey().getAnchorPosition();
      var rear = car.trailingBogey().getAnchorPosition();
      int expected = surface && i == 0 ? 6 : 4;
      require(car.bogeySpacing == expected && Math.abs(front.distanceTo(rear)-expected)<.05,
          "bogey centers " + i + " " + front + " " + rear);
      if (i == 0) {
        var engine = (com.simibubi.create.content.trains.entity.CarriageContraption)
            car.anyAvailableEntity().getContraption();
        var along = engine.getAssemblyDirection();
        var middle = BlockPos.ZERO.relative(along, expected / 2);
        var ladder = MineEquipment.part("brass_ladder").getBlock();
        var steps = new HashSet<BlockPos>();
        engine.getBlocks().forEach((pos, info) -> {
          if (info.state().is(ladder)) steps.add(pos);
        });
        require(steps.equals(Set.of(middle.relative(along.getClockWise(), 2),
            middle.relative(along.getCounterClockWise(), 2))), "wrong exterior ladders " + steps);
      }
      if (previous != null) {
        int coupling = train.carriageSpacing.get(i-1);
        require(coupling >= 3 && Math.abs(previous.distanceTo(front)-coupling)<.05,
            "coupled bogeys " + i + " " + previous + " " + front);
        var body=(com.simibubi.create.content.trains.entity.CarriageContraption)
            car.anyAvailableEntity().getContraption();
        var axis=body.getAssemblyDirection().getAxis();
        var span=body.getBlocks().keySet().stream().mapToInt(pos->pos.get(axis)).summaryStatistics();
        require(span.getMax()-span.getMin()+1==7, "wagon length " + i);
        var ports=body.getBlocks().values().stream()
            .filter(b->b.state().is(MineEquipment.part("portable_storage_interface").getBlock())).toList();
        require(ports.size()==2 && ports.stream().allMatch(b->Math.abs(b.pos().get(axis))==2),
            "wagon interfaces " + i);
      }
      previous = rear;
    }
    System.out.println("PROBE PASS actual bogey distances and wagon lengths " + train.name.getString());
  }
  static void reassemble(ServerLevel level, ServerPlayer player,
      com.simibubi.create.content.trains.entity.Train train, BlockPos at, boolean surface) {
    var station=(com.simibubi.create.content.trains.station.StationBlockEntity)level.getBlockEntity(at);
    var stop=station.getStation();
    var direction=station.getAssemblyDirection();
    require(stop!=null && stop.getPresentTrain()==train, "missing parked train");
    var rail = station.edgePoint.getGlobalPosition();
    require(station.enterAssemblyMode(player), "Create disassembly failed " + train.name);
    // Replace a wagon end cap inside the original glue bounds, leaving storage intact.
    var edit=rail.relative(direction, surface ? 17 : 14).above(2);
    require(!level.getBlockState(edit).isAir(), "expected end cap " + edit);
    level.setBlock(edit, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
    for (int i=0;i<15;i++) level.tick(()->true);
    station.assemble(player.getUUID());
    var rebuilt = stop.getPresentTrain();
    require(rebuilt != null && rebuilt != train && rebuilt.carriages.size() == train.carriages.size(),
        "Create reassembly failed " + train.name + " " + rebuilt);
    station.exitAssemblyMode();
    for (int i=0;i<16;i++){
      com.simibubi.create.Create.RAILWAYS.tick(level);
      level.tick(()->true);
    }
    spacing(rebuilt,surface);
    require(rebuilt.carriages.get(1).anyAvailableEntity().getContraption().getBlocks().values()
        .stream().anyMatch(b -> b.state().is(Blocks.GOLD_BLOCK)), "wagon edit lost");
    System.out.println("PROBE PASS edited and reassembled at native Create station " + train.name.getString());
  }
  static void express(ServerLevel level, MineWorks.Site site, ServerPlayer player, Runnable machines) {
    int f = site.freightSide(), h = site.top();
    var rail = level.getBlockState(site.at(0, h, 15));
    for (int a = -19; a <= 19; a++) rail.tick(level, site.at(a, h, 15), level.random);
    for (int t = 0; t < 240; t++) {
      SurfaceTrain.terminal(level, site);
      if (SurfaceTrain.place(level, site, player.getUUID())) break;
      machines.run();
      level.tick(() -> true);
    }
    var train = com.simibubi.create.Create.RAILWAYS.trains.get(SurfaceTrain.id(level, site));
    require(train != null, "Ore Express");
    for (int t = 0; t < 420; t++) {
      com.simibubi.create.Create.RAILWAYS.tick(level);
      for (var car : train.carriages) car.anyAvailableEntity().tick();
      machines.run();
      level.tick(() -> true);
    }
    SurfaceTrain.terminal(level, site);
    require(train.carriages.size() == 4, "Ore Express length");
    spacing(train, true);
    var engine=(com.simibubi.create.content.trains.entity.CarriageContraption)
        train.carriages.getFirst().anyAvailableEntity().getContraption();
    var along=engine.getAssemblyDirection();
    var middle=BlockPos.ZERO.relative(along,3);
    var blocks=engine.getBlocks();
    require(engine.hasForwardControls() && engine.hasBackwardControls()
        && engine.getSeats().size()==1,"electric cab controls");
    for(var d : List.of(along,along.getOpposite())){
      require(blocks.get(middle.relative(d,5).above()).state().is(Blocks.SEA_LANTERN),"headlamp");
      for(int w=-1;w<=1;w++){
        var at=middle.relative(d.getClockWise(),w).above(2);
        require(blocks.get(at.relative(d,2)).state().is(MineEquipment.part(w==0 ? "framed_glass" : "industrial_iron_window").getBlock()),
            "missing windshield");
        for(int i=3;i<=5;i++)require(!blocks.containsKey(at.relative(d,i)), "blocked windscreen");
      }
    }
    require(blocks.keySet().stream().noneMatch(pos -> pos.getY() > 3), "block above cab roof");
    for (int i = -2; i <= 2; i++) {
      var ridge = middle.relative(along, i).above(3);
      require(blocks.get(ridge).state().is(MineEquipment.part("waxed_oxidized_copper_shingles").getBlock()),
          "missing copper roof");
      for (var side : List.of(along.getClockWise(), along.getCounterClockWise()))
        require(blocks.get(ridge.relative(side)).state().is(
            MineEquipment.part("waxed_oxidized_copper_shingle_slab").getBlock()), "missing roof edge");
    }
    for (int i = 1; i <= 3; i++) {
      var inv = train.carriages.get(i).storage.getMountedItems();
      require(inv.getSlots() > 0 && YardProbe.total(inv) == 0, "empty wagon " + i);
    }
    for (int a : new int[]{-18, 18}) {
      var lamps = new HashSet<String>();
      for (int t : new int[]{1, 2}) {
        var signal = (com.simibubi.create.content.trains.signal.SignalBlockEntity)
            level.getBlockEntity(site.at(a*f, h+t, 11));
        require(signal.getSignal() != null, "signal target");
        lamps.add(signal.getState().name());
      }
      require(lamps.equals(Set.of("RED", "GREEN")), "approach " + a + " " + lamps);
    }
    reassemble(level,player,train,SurfaceTrain.station(site),true);
    System.out.println("PROBE PASS " + site.kind() + " Ore Express, empty wagons, paired signals");
  }

  static void trains(ServerLevel level, MineWorks.Site site, ServerPlayer player) throws Exception {
    int f = site.freightSide(), top = site.top();
    for (int a : new int[]{-19, -10, 0, 14, 19}) {
      var path = new net.minecraft.world.level.ChunkPos(site.at(a*f, top, 15));
      level.setChunkForced(path.x, path.z, true);
    }
    for (int t = 0; t < 300; t++) {
      while (level.getChunkSource().pollTask()) {}
      level.getChunkSource().tick(() -> true, false);
      level.tick(() -> true);
      if (level.isPositionEntityTicking(site.at(19, top, 15))
          && level.isPositionEntityTicking(site.at(-19, top, 15))
          && level.isPositionEntityTicking(site.at(0, top, 15))) break;
      Thread.sleep(10);
    }
    express(level, site, player, machines(level, site));
    if (MineTrack.get().narrow()) {
      int z = site.kind() == MineWorks.Kind.COPPER ? 8 : 10;
      for (int u = -19; u <= 19; u++) {
        var pos = site.at(u, site.bottom(), z);
        level.getBlockState(pos).tick(level, pos, level.random);
      }
      for (int i = 0; i < 160 && !MineEngine.place(level, site, player.getUUID()); i++)
        level.tick(() -> true);
      var pony = com.simibubi.create.Create.RAILWAYS.trains.get(MineEngine.id(level, site));
      require(pony != null && pony.carriages.size()==3, "Pit Pony and two wagons");
      haul(level,site,pony,z);
      // Provide a real Create stop at the end of the isolated test line.
      var rail = site.at(46,site.bottom(),z);
      var back = site.rotation().rotate(Direction.WEST);
      var at = rail.relative(back.getClockWise(),3).above();
      level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 2);
      level.setBlock(at, MineEquipment.part("track_station"), 3);
      var station = (com.simibubi.create.content.trains.station.StationBlockEntity) level.getBlockEntity(at);
      var tag = new net.minecraft.nbt.CompoundTag();
      tag.put("TargetTrack", net.minecraft.nbt.NbtUtils.writeBlockPos(rail.subtract(at)));
      var state = level.getBlockState(rail);
      var axis = ((com.simibubi.create.content.trains.track.ITrackBlock)state.getBlock())
          .getTrackAxes(level,rail,state).getFirst();
      tag.putBoolean("TargetDirection", axis.dot(Vec3.atLowerCornerOf(back.getNormal())) > 0);
      tag.putBoolean("Ortho",true);
      station.edgePoint.read(tag,level.registryAccess(),false);
      station.notifyUpdate();
      for(int i=0;i<120 && station.getStation()==null;i++){
        station.tick();
        level.tick(()->true);
        com.simibubi.create.Create.RAILWAYS.tick(level);
      }
      require(station.getStation()!=null && station.getAssemblyDirection()==back, "test station");
      pony.setCurrentStation(station.getStation());
      station.getStation().reserveFor(pony);
      reassemble(level,player,pony,at,false);

      System.out.println("PROBE PASS " + site.kind() + " Pit Pony and two wagons");
    }
  }
  static void run(ServerLevel l) throws Exception {
    var done = EnumSet.noneOf(MineWorks.Kind.class);
    for (int r = 0; r < 9 && done.size() < 3; r++)
      for (int i = -r; i <= r; i++)
        for (int j = -r; j <= r; j++) {
          if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
          var s = MineWorks.site(l, i, j);
          if (s == null || done.contains(s.kind()) || s.damage() == 0) continue;
          System.out.println("PROBE survey " + s + " damage " + s.damage());
          var center = l.getChunkAt(s.at(0, s.top(), 0));
          if (l.getBlockState(s.bench()).is(RestorationBench.BLOCK.get())) YardProbe.restore(l,s);
          if (!MineLift.panel(l, s, s.top())) {
            System.out.println("PROBE skipped site");
            continue;
          }
          for (int h : s.levels()) {
            require(MineLift.panel(l, s, h), "panel at " + h);
          }
          var cp = center.getPos();
          l.setChunkForced(cp.x, cp.z, true);
          for (int step = 0; step < 210; step++) {
            if (step < 9) l.getChunk(cp.x + (step % 3) - 1, cp.z + step / 3 - 1);
            long end = System.nanoTime() + 50000000L;
            while (System.nanoTime() < end) {
              if (!l.getChunkSource().pollTask() && !l.getServer().pollTask())
                java.util.concurrent.locks.LockSupport.parkNanos(500000L);
            }
            l.getChunkSource().tick(() -> true, false);
            l.tick(() -> true);
            if (step % 40 == 0)
              System.out.println(
                  "PROBE loaded "
                      + step
                      + " "
                      + center.getFullStatus()
                      + " entities "
                      + l.areEntitiesLoaded(cp.toLong())
                      + " ticking "
                      + l.isPositionEntityTicking(s.at(0, s.top(), 0)));
            if (l.isPositionEntityTicking(s.at(0, s.top(), 0))) break;
          }
          require(
              l.isPositionEntityTicking(s.at(0, s.top(), 0)),
              "not loaded " + l.areEntitiesLoaded(cp.toLong()));
          var profile = new GameProfile(UUID.randomUUID(), "Miner");
          var p = new ServerPlayer(l.getServer(), l, profile, ClientInformation.createDefault());
          p.connection = new Probe.TestPlayer(l, profile).connection;
          int c = s.freightCenter();
          var cp2 = l.getChunkAt(s.at(c,s.top(),0)).getPos();
          l.setChunkForced(cp2.x,cp2.z,true);
          for(int n=0;n<100;n++){
            while(l.getChunkSource().pollTask()) {}
            l.getChunkSource().tick(()->true,false);
            l.tick(()->true);
            if(n>5 && l.isPositionEntityTicking(s.at(c,s.top(),0))) break;
            Thread.sleep(20);
          }
          for(int x:new int[]{0,c}){
            int top=s.top();
            var drive=s.at(x-2,top+3,2);
            p.moveTo(Vec3.atBottomCenterOf(s.at(x,top,0)));
            p.tickCount=10;
            var nearby = new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(nearby);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(nearby);
            var entities=l.getEntitiesOfClass(GantryContraptionEntity.class, new AABB(drive).inflate(4));
            require(entities.size()==1,"assembly "+entities.size());
            var g=entities.getFirst();
            var car=(ElevatorContraption)g.getContraption();
            require(car.namesList.size() == 2 && car.namesList.toString().contains("Surface")
                && car.namesList.toString().contains("Mines"), "initial Create floor list " + car.namesList);
            for(int t=0;t<5;t++) l.tick(()->true);
            var col=ElevatorColumn.get(l,car.getGlobalColumn());
            require(col.getContacts().size()==2,"floor count");
            var wet = s.at(x,top-8,0);
            if (x != 0) l.setBlock(wet, Blocks.WATER.defaultBlockState(), 2);
            for(int goal:new int[]{s.bottom(),top}){
              if(goal==s.bottom()) new ElevatorTargetFloorPacket(g,goal-1).handle(p);
              else {
                var button=s.at(x+1,goal,3);
                l.getBlockState(button).useWithoutItem(l,p,MechanicsProbe.hit(button));
              }
              require(Objects.equals(car.getCurrentTargetY(l),goal-1),"wrong floor");
              for(int t=0;t<4000;t++){
                g.tickCount++;g.tick();
                if(car.arrived && g.getY()==goal+3) break;
              }
              require(car.arrived && g.getY()==goal+3,"arrival "+goal+" "+g.position()+" "+car.arrived);
            }
            if (x != 0) {
              require(l.getBlockState(wet).is(Blocks.WATER), "lift replaced water");
            }
            g.disassemble();
            require(!col.isActive() && l.getBlockState(drive).is(GirderDrive.BLOCK.get()),"disassembly");
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(nearby);
            require(l.getBlockState(drive).is(GirderDrive.BLOCK.get()),"restarted during maintenance");
            var controls = s.at(x,top,-1);
            var topHit = controls.getCenter().add(s.turn(new Vec3(0,.25,.05)));
            var click = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
                p, net.minecraft.world.InteractionHand.MAIN_HAND, controls,
                new net.minecraft.world.phys.BlockHitResult(topHit, Direction.UP, controls, false));
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(click);
            require(click.isCanceled(), "lift controls click not handled");
            var restarted=l.getEntitiesOfClass(GantryContraptionEntity.class, new AABB(drive).inflate(4));
            require(restarted.size()==1,"control filter consumed restart");
            restarted.getFirst().disassemble();
            System.out.println("PROBE PASS auto-start, maintenance, top click "+s.kind()+" x="+x+" round trip "+(top-s.bottom()));
          }
          if(done.isEmpty()) standalone(l,p,s.at(0,s.top()+48,0));
          trains(l,s,p);
          done.add(s.kind());
        }
    require(done.size() == 3, "missing site " + done);
  }
  // Assemble a non-template 2 x 4 platform with one drive, a chest and a loose neighbour.
  static void standalone(ServerLevel l, ServerPlayer p, BlockPos base) {
    var drive = GirderDrive.BLOCK.get().defaultBlockState().setValue(
        net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
    var guide = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:metal_girder")).defaultBlockState();
    for (int i=0; i<=10; i++) l.setBlock(base.west().above(i),guide,2);
    l.setBlock(base,drive,2);
    for (int i=1; i<=4; i++)
      for(int z=0;z<2;z++) l.setBlock(base.offset(i,0,z),Blocks.OAK_PLANKS.defaultBlockState(),2);
    l.setBlock(base.south(2),Blocks.IRON_BLOCK.defaultBlockState(),2);
    l.setBlock(base.east(3).above(),Blocks.CHEST.defaultBlockState(),2);
    YardProbe.inv(l,base.east(3).above()).insertItem(0,new ItemStack(Items.AMETHYST_SHARD,19),false);
    l.setBlock(base.east(2).south(),MineEquipment.part("redstone_contact","facing","south"),2);
    l.setBlock(base.east().above(),MineEquipment.part("contraption_controls","facing","north"),2);
    for(int y:new int[]{0,4,10,12})
      l.setBlock(base.offset(2,y,2),MineEquipment.part("redstone_contact","facing","north"),2);
    var glue = new com.simibubi.create.content.contraptions.glue.SuperGlueEntity(l,
        com.simibubi.create.content.contraptions.glue.SuperGlueEntity.span(base,base.offset(4,1,1)));
    l.addFreshEntity(glue);
    for (int start : new int[]{0,10}) {
      var at=base.above(start);
      p.moveTo(Vec3.atBottomCenterOf(at.south(2).above()));
      p.setShiftKeyDown(start>0);
      l.getBlockState(at).useWithoutItem(l,p,MechanicsProbe.hit(at));
      var entities=l.getEntitiesOfClass(com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity.class, new AABB(at).inflate(3));
      require(entities.size()==1,"standalone gantry " + entities.size());
      var g = entities.getFirst();
      require(g.getContraption().getBlocks().size()==11,"wrong glue "+g.getContraption().getBlocks().size());
      var car=(ElevatorContraption)g.getContraption();
      var col=ElevatorColumn.get(l,car.getGlobalColumn());
      for(int i=0;i<6;i++) l.tick(()->true);
      require(col.getContacts().size()>=3,"player floor count "+col.getContacts());
      require(car.isTargetUnreachable(base.getY()+12),"out-of-range floor");
      var dest=base.above(10-start);
      for(int goal:new int[]{base.getY()+4,dest.getY()}){
        new ElevatorTargetFloorPacket(g,goal).handle(p);
        require(Objects.equals(car.getCurrentTargetY(l),goal),"player controls");
        for(int i=0;i<90;i++){g.tickCount++;g.tick();if(g.getY()==goal && car.arrived) break;}
        require(g.getY()==goal && car.arrived,"player arrival "+g.position());
      }
      p.moveTo(Vec3.atBottomCenterOf(dest.south(2).above()));
      var interaction=com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour.REGISTRY.get(GirderDrive.BLOCK.get());
      require(interaction.handlePlayerInteraction(p,net.minecraft.world.InteractionHand.MAIN_HAND,BlockPos.ZERO,g),"release drive");
      require(!g.isAlive() && l.getBlockState(dest).is(GirderDrive.BLOCK.get()), "did not dock "+g.position());
      require(YardProbe.total(YardProbe.inv(l,dest.east(3).above()))==19,"lost chest");
      require(l.getBlockState(base.south(2)).is(Blocks.IRON_BLOCK),"moved loose block");
    }
    p.setShiftKeyDown(false);
    System.out.println("PROBE PASS independent Super Glue platform, chest and loose block");
  }

  static void haul(ServerLevel l, MineWorks.Site site,
      com.simibubi.create.content.trains.entity.Train train, int z) throws Exception {
    var car = train.carriages.getFirst();
    var forward = site.rotation().rotate(Direction.EAST);
    int y = site.bottom();
    boolean twin = site.kind() == MineWorks.Kind.COPPER;
    var tip = site.at(48,y,z);
    for (int x=0;x<=64;x+=8) for (int lateral=-8;lateral<=8;lateral+=8) {
      var cp=l.getChunkAt(site.at(x,y,z+lateral)).getPos();
      l.setChunkForced(cp.x,cp.z,true);
    }
    for (int i=0;i<300;i++) {
      while(l.getChunkSource().pollTask()) {}
      l.getChunkSource().tick(()->true,false);
      l.tick(()->true);
      boolean loaded=true;
      for(int x=0;x<=56;x+=4)for(int k=-2;k<=(twin?6:2);k++)
        loaded &= l.isPositionEntityTicking(site.at(x,y,z+k));
      if(i>15 && loaded)break;
      require(i<299, "train area not ticking");
      Thread.sleep(15);
    }
    for(int n=0;n<10;n++) com.simibubi.create.Create.RAILWAYS.tick(l);
    spacing(train, false);
    var entity=car.anyAvailableEntity();
    require(entity!=null,"no engine after assembly");
    var body=(com.simibubi.create.content.trains.entity.CarriageContraption)entity.getContraption();
    var bit=MineEquipment.part("mechanical_drill").getBlock();
    var parts=body.getBlocks().values();
    require(parts.stream().noneMatch(info->info.state().is(bit)), "generated engine has drills");
    var nose=body.getAssemblyDirection().getOpposite();
    require(body.getBlocks().get(BlockPos.ZERO.relative(nose).above()).state().is(Blocks.OCHRE_FROGLIGHT),
        "missing forward headlamp");
    require(body.getSeats().size()==3, "missing seats");
    require(parts.stream().filter(info->info.state().is(MineEquipment.part("controls").getBlock())).count()==2,
        "missing controls");
    require(parts.stream().filter(info->info.state().getBlock() instanceof
        com.simibubi.create.content.trains.bogey.AbstractBogeyBlock<?>).count()==2, "missing bogeys");
    for(int k=1;k<=2;k++){
      var cargo=train.carriages.get(k).storage.getMountedItems();
      require(cargo.insertItem(0,new ItemStack(Items.RAW_IRON,16+k),false).isEmpty(),"loading wagon "+k);
    }
    var wall=tip.relative(forward);
    var original=l.getBlockState(wall);
    int seat=-1;
    for(int k=0;k<body.getSeats().size();k++)
      if(body.inControl(body.getSeats().get(k),body.getAssemblyDirection())) seat=k;
    require(seat>=0,"no driver");
    System.out.println("PROBE hauling approach "+car.leadingBogey().getAnchorPosition()+" -> "+tip);
    for(int i=0;i<250 && car.leadingBogey().getAnchorPosition().distanceTo(tip.getCenter())>3.1;i++){
      train.speed=train.targetSpeed=.25;
      com.simibubi.create.Create.RAILWAYS.tick(l);
      for (var c: train.carriages) if(c.anyAvailableEntity()!=null)c.anyAvailableEntity().tick();
    }
    train.speed=train.targetSpeed=0;
    System.out.println("PROBE parked at "+car.leadingBogey().getAnchorPosition()+" -> "+tip);
    for(int n=0;n<30;n++) {
      l.tick(()->true);
      com.simibubi.create.Create.RAILWAYS.tick(l);
      if(car.anyAvailableEntity()!=null && n>3)break;
    }
    entity=car.anyAvailableEntity();
    require(entity!=null,"parked engine unloaded "+l.isPositionEntityTicking(tip));
    require(car.leadingBogey().getAnchorPosition().distanceTo(tip.getCenter())<=3.1,"did not reach rail end");
    require(l.getBlockState(wall)==original,"train changed tunnel face");
    for(int k=1;k<=2;k++){
      var cargo=train.carriages.get(k).storage.getMountedItems().extractItem(0,64,false);
      require(cargo.is(Items.RAW_IRON) && cargo.getCount()==16+k,"wagon cargo changed "+k);
    }
    System.out.println("PROBE PASS drill-free ore haul "+site.kind());
  }
}
