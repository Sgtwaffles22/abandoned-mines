package testmod;

import static testmod.Probe.require;
import com.mojang.authlib.GameProfile;
import terramines.*;
import terramines.CrawlerPackets.Action;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;

final class CrawlerProbe {
  @SuppressWarnings("unchecked")
  static void run(ServerLevel l) throws Exception {
    for (var sound : CrawlerSound.values()) {
      var id = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getKey(sound.event());
      require(id != null && id.toString().equals("terra_mines:xl8."+sound.name().toLowerCase(Locale.ROOT)),
          "XL8 sound registration "+sound);
    }
    var profile = new GameProfile(UUID.randomUUID(),"CrawlerOp");
    var p = new ServerPlayer(l.getServer(),l,profile,ClientInformation.createDefault());
    p.connection = new Probe.TestPlayer(l,profile).connection;
    var f = PlayerList.class.getDeclaredField("playersByUUID");
    f.setAccessible(true);
    var players = (Map<UUID,ServerPlayer>)f.get(l.getServer().getPlayerList());
    players.put(p.getUUID(),p);
    try {
      station(l,p);
      int x = 936;
      for (var d : Direction.Plane.HORIZONTAL) {
        x += 32;
        BlockPos tip = new BlockPos(x,230,904);
        var right = d.getClockWise();
        var at = tip.relative(d,-9).relative(right,2);
        var bench = tip.relative(right,6);
        p.moveTo(bench.relative(right).getCenter());
        for(int a=-16;a<=16;a+=8) for(int b=-16;b<=16;b+=8) l.getChunkAt(tip.offset(a,0,b));
        for(int a=-11;a<=8;a++) {
          var pt = tip.relative(d,a);
          for(int b=-2;b<=2;b++) {
            var floor = pt.relative(right,b);
            l.setBlock(floor.below(),Blocks.STONE.defaultBlockState(),18);
            if (a>0) for(int y=0;y<5;y++) l.setBlock(floor.above(y),Blocks.STONE.defaultBlockState(),18);
          }
          if(a<=0) l.setBlock(pt,d.getAxis()==Direction.Axis.X ? MineTrack.get().east() : MineTrack.get().south(),18);
        }
        var ore = tip.relative(d,8).relative(right,2).above(4);
        l.setBlock(ore,Blocks.BEDROCK.defaultBlockState(),18);
        l.setBlock(at,CrawlerDock.BLOCK.get().defaultBlockState().setValue(CrawlerDock.HORIZONTAL_FACING,d),3);
        var be = (CrawlerMotor)l.getBlockEntity(at);
        var drops=net.minecraft.world.level.block.Block.getDrops(l.getBlockState(at),l,at,be,p,new ItemStack(Items.IRON_PICKAXE));
        require(drops.size()==1 && drops.getFirst().is(CrawlerDock.BLOCK.get().asItem()),"power dock loot");
        var kit = new ItemStack(CrawlerDock.KIT.get());
        var install = CrawlerMotor.class.getDeclaredMethod("install",ServerPlayer.class,ItemStack.class);
        install.setAccessible(true);
        var grass = at.relative(d,2);
        l.setBlock(grass.below(),Blocks.GRASS_BLOCK.defaultBlockState(),18);
        l.setBlock(grass,Blocks.SHORT_GRASS.defaultBlockState(),18);
        var message = install.invoke(be,p,kit);
        require(kit.isEmpty() && be.parked(),"install "+message);
        require(be.control(p,Action.START).contains(ore.toShortString()),"bedrock safety");
        l.setBlock(ore,Blocks.DIAMOND_ORE.defaultBlockState(),18);

        var remote = new ItemStack(CrawlerDock.REMOTE.get());
        var bind = CrawlerRemote.class.getDeclaredMethod("bind",ServerPlayer.class,ItemStack.class,CrawlerMotor.class);
        bind.setAccessible(true);
        bind.invoke(null,p,remote,be);
        require(CrawlerRemote.find(p,remote)==be,"remote bind");
        p.moveTo(bench.above(55).getCenter());
        require(CrawlerRemote.find(p,remote)==null,"remote range");
        p.moveTo(bench.relative(right).getCenter());
        be.control(p,Action.START);
        require(be.parked(),"power bypass");
        var ticker = MineProbe.machine(l,at);
        ticker.run();
        var input = at.relative(right);
        var motorBlock = MineEquipment.part("creative_motor","facing",right.getOpposite().getName());
        l.setBlock(input,motorBlock,3);
        var motor = (com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)l.getBlockEntity(input);
        var shaftTick = MineProbe.machine(l,input);
        shaftTick.run();
        motor.generatedSpeed.setValue(64);
        motor.updateGeneratedRotation();
        for(int k=0;k<4;k++) { shaftTick.run(); ticker.run(); }
        require(Math.abs(be.getSpeed())==64,"shaft RPM "+be.getSpeed()+" motor "+motor.getSpeed()+" state "+motorBlock);
        String first = be.control(p,Action.START);
        require(!be.parked(),"start "+first);
        ticker.run();
        require(be.getUpdateTag(l.registryAccess()).getBoolean("Contact"),"drill contact on first stone tick");
        motor.generatedSpeed.setValue(0); motor.updateGeneratedRotation();
        ticker.run();
        require(be.paused(),"power loss");
        require(!be.getUpdateTag(l.registryAccess()).getBoolean("Contact"),"drill sound after power loss");
        motor.generatedSpeed.setValue(64); motor.updateGeneratedRotation();
        be.control(p,Action.RESUME);
        var out = l.getCapability(Capabilities.ItemHandler.BLOCK,at,Direction.DOWN);
        require(out!=null,"missing dock inventory");
        for (int i=0;i<2500 && !be.parked();i++) {
          shaftTick.run(); ticker.run();
          if(i==50) {
            require(be.occupied()>0 && out.extractItem(0,64,false).isEmpty(),"early output");
            int before=be.items();
            p.moveTo(at.getCenter());
            be.control(p,Action.COLLECT);
            require(be.items()==before,"collect while moving");
            p.moveTo(bench.relative(right).getCenter());
            be.control(p,Action.PAUSE);
            require(be.paused(),"estop");
            be.control(p,Action.RESUME);
            be.control(p,Action.RECALL);
          }
          if(i==51 && be.parked()) break;
        }
        require(be.parked(),"recall "+be.reason());
        var obstruction=tip.relative(d,1).above(3);
        l.setBlock(obstruction,Blocks.WATER.defaultBlockState(),18);
        require(be.control(p,Action.START).contains("Fluid") && be.parked(),"fluid protection");
        l.setBlock(obstruction,Blocks.STONE.defaultBlockState(),18);
        var stranger=new Probe.TestPlayer(l,new GameProfile(UUID.randomUUID(),"Other"));
        require(be.control(stranger,Action.START).contains("Owner") && be.parked(),"owner guard");
        be.control(p,Action.STEP);
        for(int i=0;i<400 && !be.paused();i++) { shaftTick.run(); ticker.run(); }
        require(be.paused() && be.offset()==1,"one-block step "+be.offset()+" "+be.reason());
        be.control(p,Action.RESUME);
        players.remove(p.getUUID());
        ticker.run();
        require(be.paused(),"logout");
        players.put(p.getUUID(),p);
        be.control(p,Action.RESUME);
        for (int i=0;i<2500 && !be.parked();i++) {
          shaftTick.run(); ticker.run();
          require(!be.paused(),"stop tick "+i+" "+be.reason()+" motor "+motor.getSpeed()+" dock "+be.getSpeed());
          if(i==320) {
            var save=be.saveWithoutMetadata(l.registryAccess());
            be.loadWithComponents(save,l.registryAccess());
            require(be.paused() && CrawlerRemote.find(p,remote)==be,"reload");
            shaftTick.run(); ticker.run();
            require(Math.abs(be.getSpeed())==64,"power reconnect "+be.getSpeed()+" saved "+save.getFloat("Speed"));

            be.control(p,Action.RESUME);
          }
        }
        require(be.parked() && be.offset()==0 && l.getBlockState(ore).isAir(),"return "+be.reason());
        int stones=0, diamonds=0;
        for(int i=0;i<out.getSlots();i++) {
          var stack=out.extractItem(i,64,false);
          if(stack.is(Items.COBBLESTONE)) stones+=stack.getCount();
          if(stack.is(Items.DIAMOND)) diamonds+=stack.getCount();
        }
        require(stones==199 && diamonds==1 && be.occupied()==0,"cargo "+stones+" / "+diamonds);
        require(l.getBlockState(tip.relative(d)).isAir(),"unexpected auto track");
        if(d==Direction.NORTH) {
          var inv=CrawlerMotor.class.getDeclaredField("cargo");
          inv.setAccessible(true);
          var vault=(net.neoforged.neoforge.items.ItemStackHandler)inv.get(be);
          for(int n=0;n<be.slots();n++) vault.setStackInSlot(n,new ItemStack(Items.COBBLESTONE,n==0 ? 63 : 64));
          l.setBlock(ore,Blocks.DIAMOND_ORE.defaultBlockState(),18);
          var last=tip.relative(d,2);
          l.setBlock(last,Blocks.STONE.defaultBlockState(),18);
          be.control(p,Action.START);
          for (int i=0;i<500 && !be.parked();i++) { shaftTick.run(); ticker.run(); }
          require(be.parked() && l.getBlockState(last).isAir() && out.getStackInSlot(0).getCount()==64 &&
              l.getBlockState(ore).is(Blocks.DIAMOND_ORE),"last slot return");
          for(int n=0;n<be.slots();n++) out.extractItem(n,64,false);
          be.control(p,Action.START);
          for (int i=0;i<650 && !be.parked();i++) { shaftTick.run(); ticker.run(); }
          require(be.parked() && be.items()==1,"resume after full");
          be.control(p,Action.COLLECT);
          require(be.items()==1,"remote collection beyond reach");
          stranger.moveTo(at.getCenter());
          be.control(stranger,Action.COLLECT);
          require(be.items()==1,"foreign collect");
          p.moveTo(at.getCenter());
          var inventory=p.getInventory();
          for(int slot=0;slot<36;slot++) inventory.items.set(slot,new ItemStack(Items.STONE,64));
          be.control(p,Action.COLLECT);
          require(be.items()==1,"full inventory retains cargo");
          inventory.items.set(8,ItemStack.EMPTY);
          be.control(p,Action.COLLECT);
          be.control(p,Action.COLLECT);
          require(inventory.countItem(Items.DIAMOND)==1 && be.occupied()==0,"collect once");
          inventory.clearContent();
          p.moveTo(bench.relative(right).getCenter());
          System.out.println("PROBE PASS XL8 Collect checks reach, owner, remaining space, parked and no duplicates");
          System.out.println("PROBE PASS XL8 full vault returned, unloaded, finished partial cut");
        }
        p.getInventory().items.set(0,new ItemStack(Items.IRON_INGOT,16));
        p.getInventory().items.set(1,new ItemStack(Items.ACACIA_PLANKS,16));
        p.getInventory().items.set(2,new ItemStack(SurveyMenu.railItem(),16));
        l.setBlock(bench,SurveyBench.BLOCK.get().defaultBlockState(),18);
        var open=SurveyMenu.class.getDeclaredMethod("open",ServerPlayer.class,BlockPos.class);
        open.setAccessible(true);
        open.invoke(null,p,bench);
        var m=(SurveyMenu)p.containerMenu;
        int i=0;
        while(!m.tips.get(i).pos().equals(tip))i++;
        require(m.tips.get(i).allowed(0) && m.clickMenuButton(p,i*SurveyMenu.OPTIONS)
            && SurveyMenu.have(p,2)==8, "paid railway after XL8 "+d+" "+m.problems.get(i*SurveyMenu.OPTIONS));
        p.closeContainer();
        System.out.println("PROBE PASS XL8 "+d+" remote, hazards, power, recall, reload, 199 stone + 1 diamond, paid extension");
      }
      freeDrive(l,p);
      cycles(l,p);
    } finally { players.remove(p.getUUID()); }
  }
  private static void freeDrive(ServerLevel l,ServerPlayer p) throws Exception {
    var tip = new BlockPos(1128,230,904);
    var dock = tip.north(9).west(2);
    for(int x=-16;x<=16;x+=8) for(int z=-16;z<=16;z+=8) l.getChunkAt(tip.offset(x,0,z));
    for(var b:BlockPos.betweenClosed(tip.offset(-13,-1,-12),tip.offset(13,-1,12)))
      l.setBlock(b,Blocks.STONE.defaultBlockState(),18);
    p.moveTo(tip.east(12).getCenter());
    l.setBlock(dock,CrawlerDock.BLOCK.get().defaultBlockState().setValue(CrawlerDock.HORIZONTAL_FACING,Direction.SOUTH),3);
    var be=(CrawlerMotor)l.getBlockEntity(dock);
    var kit=new ItemStack(CrawlerDock.KIT.get());
    var install=CrawlerMotor.class.getDeclaredMethod("install",ServerPlayer.class,ItemStack.class);
    install.setAccessible(true);
    // The near, right corner is the first cell checked for a south-facing dock.
    var corner=dock.south(2);
    l.setBlock(corner,Blocks.GRASS_BLOCK.defaultBlockState(),18);
    String denied=(String)install.invoke(be,p,kit);
    require(!kit.isEmpty() && !be.parked() && denied.contains(corner.toShortString())
        && denied.toLowerCase(Locale.ROOT).contains("grass"),"solid terrain "+denied);
    l.setBlock(corner,Blocks.WATER.defaultBlockState(),18);
    require(((String)install.invoke(be,p,kit)).contains(corner.toShortString()) && !kit.isEmpty(),"wet berth");
    l.setBlock(corner.below(),Blocks.GRASS_BLOCK.defaultBlockState(),18);
    l.setBlock(corner,Blocks.SHORT_GRASS.defaultBlockState(),18);
    var bush=tip.west().north(2);
    l.setBlock(bush.below(),Blocks.SAND.defaultBlockState(),18);
    l.setBlock(bush,Blocks.DEAD_BUSH.defaultBlockState(),18);
    var tall=tip.east().north(3);
    var pathGrass=tip.south().east();
    for(var plant:List.of(tall,pathGrass)) {
      l.setBlock(plant.below(),Blocks.GRASS_BLOCK.defaultBlockState(),18);
      net.minecraft.world.level.block.DoublePlantBlock.placeAt(l,Blocks.TALL_GRASS.defaultBlockState(),plant,18);
    }
    var obstruction=tip.south();
    l.setBlock(obstruction,Blocks.CHEST.defaultBlockState(),18);
    Object msg=install.invoke(be,p,kit);
    require(be.parked() && kit.isEmpty(),"rail-free setup "+msg);
    l.setBlock(dock.west(),MineEquipment.part("creative_motor","facing","east"),3);
    var motor=(com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)l.getBlockEntity(dock.west());
    var shaft=MineProbe.machine(l,dock.west());
    var tick=MineProbe.machine(l,dock);
    shaft.run(); motor.generatedSpeed.setValue(64); motor.updateGeneratedRotation();
    for(int i=0;i<6;i++) { shaft.run(); tick.run(); }
    var remote=new ItemStack(CrawlerDock.REMOTE.get());
    var bind=CrawlerRemote.class.getDeclaredMethod("bind",ServerPlayer.class,ItemStack.class,CrawlerMotor.class);
    bind.setAccessible(true);
    bind.invoke(null,p,remote,be);
    var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
    p.setItemInHand(hand,remote);
    var steer=CrawlerMotor.class.getDeclaredMethod("steer",ServerPlayer.class,net.minecraft.world.InteractionHand.class,int.class,int.class,boolean.class);
    steer.setAccessible(true);
    class Driver {
      void send(int f,int r,boolean drill,int n) throws Exception {
        for(int i=0;i<n;i++) {
          if(i%4==0) steer.invoke(be,p,hand,f,r,drill);
          shaft.run(); tick.run();
        }
      }
    }
    var driver=new Driver();
    var chest=(net.minecraft.world.Container)l.getBlockEntity(obstruction);
    chest.setItem(0,new ItemStack(Items.EMERALD,7));
    boolean[] protect={true};
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
        (net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) -> {
          if(protect[0] && event.getPos().equals(obstruction)) event.setCanceled(true);
        });
    driver.send(1,0,true,12);
    require(be.paused() && be.reason().contains("Protected") && be.position().equals(be.home())
        && l.getBlockState(obstruction).is(Blocks.CHEST) && chest.getItem(0).getCount()==7
        && be.occupied()==0,"cancelled container break "+be.reason());
    protect[0]=false;
    be.control(p,Action.RESUME);
    driver.send(1,0,false,10);
    require(l.getBlockState(obstruction).is(Blocks.CHEST) && be.position().equals(be.home()),"travel mined");
    l.setBlock(obstruction.below(),Blocks.AIR.defaultBlockState(),18);
    driver.send(1,0,true,12);
    require(be.reason().contains("Unsupported") && be.position().equals(be.home()),"gap safety");
    var timer=CrawlerMotor.class.getDeclaredField("sirenCooldown");
    timer.setAccessible(true);
    require(timer.getInt(be)>120 && timer.getInt(be)<160 && CrawlerSound.WARNING.event().getRange(12)==192
        && l.isEmptyBlock(obstruction.below()),"survival gap warning and cooldown "+timer.getInt(be));
    l.setBlock(obstruction.below(),Blocks.STONE.defaultBlockState(),18);
    driver.send(1,0,true,40);
    int loose=l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
        new net.minecraft.world.phys.AABB(obstruction).inflate(1)).stream()
        .filter(e -> e.getItem().is(Items.EMERALD)).mapToInt(e -> e.getItem().getCount()).sum();
    require(loose==7,"container spill "+loose);
    require(be.occupied()==1 && l.getBlockState(obstruction).isAir() && be.position().z>be.home().z+2.8,"manual dig "+be.reason()+" "+be.position());
    driver.send(0,1,false,36);
    require(Math.abs(be.yaw()-90)<.01,"right pivot "+be.yaw()+" "+be.reason());
    driver.send(1,0,false,25);
    var pos=be.position();
    require(pos.x<be.home().x-2,"lateral free drive "+pos);
    driver.send(-1,0,false,18);
    require(be.position().x>pos.x+1,"reverse");
    driver.send(1,-1,false,12);
    require(Math.abs(be.yaw()-60)<.01,"moving left turn");
    for(int i=0;i<12;i++) tick.run();
    pos=be.position();
    for(int i=0;i<12;i++) tick.run();
    require(pos.equals(be.position()),"lost input heartbeat");
    driver.send(1,0,false,2);
    p.setItemInHand(hand,ItemStack.EMPTY);
    pos=be.position();
    for(int i=0;i<16;i++) tick.run();
    require(pos.equals(be.position()),"lost handset");
    p.setItemInHand(hand,remote);
    var nbt=be.saveWithoutMetadata(l.registryAccess());
    // An old trail sample may have been recorded before a cut changed the ground.
    int[] history=nbt.getIntArray("TreadHeights");
    history[history.length-1]=Float.floatToIntBits(.02173913f);
    nbt.putIntArray("TreadHeights",history);
    be.loadWithComponents(nbt,l.registryAccess());
    shaft.run(); tick.run();
    require(be.paused() && pos.equals(be.position()),"free drive reload");
    be.control(p,Action.RECALL);
    l.setBlock(BlockPos.containing(pos),Blocks.CHEST.defaultBlockState(),18);
    tick.run();
    require(be.paused() && pos.equals(be.position()),"return obstruction");
    l.setBlock(BlockPos.containing(pos),Blocks.AIR.defaultBlockState(),18);
    be.control(p,Action.RESUME);
    for(int i=0;i<200 && !be.parked();i++) {shaft.run();tick.run();}
    require(be.parked() && be.position().equals(be.home()),"curved recall "+be.reason());
    var out=l.getCapability(Capabilities.ItemHandler.BLOCK,dock,Direction.DOWN);
    require(out.extractItem(0,64,false).is(Items.CHEST),"manual chest cargo");
    var pack=new ItemStack(CrawlerDock.BATTERY.get());
    var lowRoof=tip.above(5);
    l.setBlock(lowRoof,Blocks.STONE.defaultBlockState(),18);
    for(int k=0;k<12;k++) tick.run();
    require(!be.gantry(),"fold gantry under ceiling");
    be.insertBattery(p,pack);
    require(pack.isEmpty() && be.hasBattery() && !be.wireless(),"fit one battery");
    be.control(p,Action.POWER_MODE);
    require(!be.wireless(),"empty pack selected");
    for(int k=0;k<12;k++) tick.run();
    require(be.saveWithoutMetadata(l.registryAccess()).getInt("BatteryEnergy")==0,"no charging through solid roof");
    l.removeBlock(lowRoof,false);
    for(int k=0;k<12 && !be.gantry();k++)tick.run();
    require(be.gantry() && be.charging(),"deploy and charge");
    for(int k=0;k<75;k++) {shaft.run();tick.run();}
    require(be.batteryPercent()>0 && be.batteryPercent()<100,"charge from rotation");
    motor.generatedSpeed.setValue(0);motor.updateGeneratedRotation();
    shaft.run();tick.run();
    be.control(p,Action.POWER_MODE);
    require(be.wireless() && be.driveSpeed()==96 && be.getSpeed()==0 && be.capacity()==128,"isolated battery output");
    driver.send(1,0,false,10);
    require(be.position().z>be.home().z+.5,"wireless movement "+be.reason());
    be.control(p,Action.POWER_MODE);
    be.control(p,Action.EJECT_BATTERY);
    require(be.wireless() && be.hasBattery(),"detach during travel");
    var discharged=be.saveWithoutMetadata(l.registryAccess());
    require(discharged.getInt("BatteryEnergy")<304,"travel consumes charge");
    discharged.putInt("BatteryEnergy",3);
    be.loadWithComponents(discharged,l.registryAccess());
    require(be.wireless() && be.batteryPercent()==1,"battery save");
    be.control(p,Action.RESUME);
    driver.send(1,0,false,6);
    require(be.paused() && be.batteryPercent()==0 && be.reason().contains("Winch"),"flat pack "+be.reason());
    be.control(p,Action.WINCH);
    for(int k=0;k<150 && !be.ready();k++) tick.run();
    require(be.ready() && be.batteryPercent()==0,"recover on empty");
    motor.generatedSpeed.setValue(64);motor.updateGeneratedRotation();
    for(int k=0;k<60;k++) {shaft.run();tick.run();}
    require(be.batteryPercent()>0,"recharge on return");
    for(int k=0;k<3000;k++)tick.run();
    require(be.batteryPercent()==100,"fully charged");
    motor.generatedSpeed.setValue(0);motor.updateGeneratedRotation();
    shaft.run();tick.run();
    for(int z=1;z<=57;z++)for(int x=-3;x<=3;x++) {
      var bed=tip.south(z).east(x);
      l.getChunkAt(bed);
      l.setBlock(bed.below(),Blocks.STONE.defaultBlockState(),18);
    }
    p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
    require(p.isCreative(),"creative test mode");
    var free=tip.south().below();
    l.setBlock(free,Blocks.AIR.defaultBlockState(),18);
    l.setBlock(free.west(),Blocks.LAVA.defaultBlockState(),18);
    l.setBlock(free.east(),Blocks.WATER.defaultBlockState(),18);
    timer.setInt(be,0);
    driver.send(1,0,false,12);
    require(timer.getInt(be)==0 && be.position().z>be.home().z+.5,"creative crossing "+be.reason());
    for(int dx=-1;dx<=1;dx++) require(l.getBlockState(free.east(dx)).is(Blocks.DEEPSLATE_BRICKS),"free deck "+dx);
    be.control(p,Action.RECALL);
    for(int k=0;k<140 && !be.ready();k++)tick.run();
    var straight=tip.south(4).below();
    l.setBlock(straight,Blocks.LAVA.defaultBlockState(),18);
    be.control(p,Action.START);
    require(!be.ready() && l.getBlockState(straight).is(Blocks.LAVA),"read-only start "+be.reason());
    for(int k=0;k<700 && !be.ready();k++) tick.run();
    require(be.ready() && l.getBlockState(straight).is(Blocks.DEEPSLATE_BRICKS),"straight deck "+be.reason());
    var routed=tip.south(16).below();
    l.removeBlock(routed,false);
    var route56=new CrawlerRoute(tip,be.facing(),false,new CrawlerRoute.Spec(false,false,false,0,0,0,
        List.of(new CrawlerRoute.Leg(0,32,0),new CrawlerRoute.Leg(0,24,0))));
    require(be.dispatch(p,route56).isEmpty(),"wireless route "+be.reason());
    boolean beyondReel=false;
    for(int k=0;k<2400 && !be.ready();k++){
      tick.run();
      if(be.offset()>50) beyondReel=true;
      if(k%10==0) for(int z=8;z<50;z+=8) {
        var anchor=tip.south(z);
        require(!(l.getBlockState(anchor).getBlock() instanceof CableGuide)
            && !(l.getBlockState(anchor.above(5)).getBlock() instanceof CableGuide),"wireless cable hardware");
      }
      if(be.paused()) break;
    }
    require(beyondReel && be.ready() && be.getSpeed()==0 && be.batteryPercent()<100,"wireless auto "+be.offset()+" "+be.reason());
    require(l.getBlockState(routed).is(Blocks.DEEPSLATE_BRICKS) && timer.getInt(be)==0,"creative route bridge");
    p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
    System.out.println("PROBE PASS gantry clearance, Survival 192 m siren, Creative manual, automatic and routed decks");
    System.out.println("PROBE PASS 56 m automatic battery run and return, no shaft, guides or relays");
    motor.generatedSpeed.setValue(64);motor.updateGeneratedRotation();
    shaft.run();tick.run();
    be.control(p,Action.POWER_MODE);
    require(!be.wireless() && be.capacity()==48 && Math.abs(be.driveSpeed())==64,"switch back to tether");
    p.moveTo(dock.west(2).getCenter());
    be.control(p,Action.EJECT_BATTERY);
    require(!be.hasBattery(),"pack ejected");
    var removed=p.getInventory().items.stream().filter(stack->stack.is(CrawlerDock.BATTERY.get())).findFirst().orElseThrow();
    be.insertBattery(p,removed);
    require(be.batteryPercent()>0 && removed.isEmpty(),"portable charge");
    be.control(p,Action.EJECT_BATTERY);
    p.moveTo(tip.east(12).getCenter());
    System.out.println("PROBE PASS XL8 battery, shaft charge, wireless drive, depletion, recovery, tether and portable charge");
    var machine=tip.south(2);
    var packed=tip.south(3);
    l.setBlock(obstruction,Blocks.OAK_PLANKS.defaultBlockState(),18);
    l.setBlock(machine,MineEquipment.part("mechanical_press"),18);
    require(l.getBlockEntity(machine)!=null,"missing Create machine");
    l.setBlock(packed,Blocks.SHULKER_BOX.defaultBlockState(),18);
    ((net.minecraft.world.Container)l.getBlockEntity(packed)).setItem(0,new ItemStack(Items.GOLD_INGOT,5));
    String step=be.control(p,Action.STEP);
    for(int i=0;i<100 && !be.paused();i++) {shaft.run();tick.run();}
    require(be.paused() && l.getBlockState(obstruction).isAir() && l.getBlockEntity(machine)!=null,"step "+step+" "+be.reason());
    be.control(p,Action.RECALL);
    for(int i=0;i<100 && !be.parked();i++) {shaft.run();tick.run();}
    require(be.parked() && out.extractItem(0,64,false).is(Items.OAK_PLANKS),"step cargo");
    String start=be.control(p,Action.START);
    require(!be.parked(),"rail-free auto "+start);
    for(int i=0;i<450 && !be.parked();i++) {shaft.run();tick.run();}
    require(be.parked() && be.reason().equals("Cut complete"),"rail-free return "+be.reason());
    require(l.getBlockState(machine).isAir() && l.getBlockState(packed).isAir(),"auto obstructions");
    var press=out.extractItem(0,64,false);
    require(press.is(MineEquipment.part("mechanical_press").getBlock().asItem()),"machine drop "+press);
    var box=out.extractItem(1,64,false);
    var contents=box.get(net.minecraft.core.component.DataComponents.CONTAINER);
    require(box.is(Items.SHULKER_BOX) && contents!=null && contents.stream()
        .filter(i -> i.is(Items.GOLD_INGOT)).mapToInt(ItemStack::getCount).sum()==5,"shulker contents "+box);
    System.out.println("PROBE PASS cancelled break, filled chest, plank step, Create press and packed shulker");
    require(be.occupied()==0 && l.getBlockState(tall).isAir() && l.getBlockState(pathGrass).isAir()
        && l.getBlockState(bush).isAir(),"vegetation should be flattened on movement");
    class Targets {
      net.minecraft.world.entity.animal.Cow add(double side,double along) {
        var cow=net.minecraft.world.entity.EntityType.COW.create(l);
        cow.moveTo(be.home().add(side,0,along));
        cow.setNoAi(true);
        cow.setHealth(4);
        l.addFreshEntity(cow);
        return cow;
      }
    }
    var targets=new Targets();
    var face=targets.add(0,3);
    var center=targets.add(0,0);
    var tread=targets.add(-1.5,0);
    tread.setHealth(tread.getMaxHealth());
    tick.run();
    require(tread.isAlive() && face.isAlive(),"parked damage");
    driver.send(1,0,false,2);
    require(!tread.isAlive() && center.isAlive() && face.isAlive(),"tread separation / cutter off");
    driver.send(1,0,true,1);
    require(!face.isAlive() && center.isAlive(),"spinning cutter");
    face.discard(); center.discard(); tread.discard();
    be.control(p,Action.RECALL);
    for(int i=0;i<8 && !be.parked();i++) tick.run();
    require(be.parked(),"contact recall");
    var pivot=targets.add(1.5,0);
    driver.send(0,1,false,1);
    require(!pivot.isAlive(),"pivot crushing");
    pivot.discard();
    be.control(p,Action.RECALL);
    for(int i=0;i<8 && !be.parked();i++) tick.run();
    var geared=CrawlerMotor.class.getDeclaredMethod("steer",ServerPlayer.class,net.minecraft.world.InteractionHand.class,
        int.class,int.class,boolean.class,int.class);
    geared.setAccessible(true);
    double previous=0;
    for(int g=0;g<3;g++) {
      for(int i=0;i<10;i++) {
        if(i%4==0) geared.invoke(be,p,hand,1,0,false,g);
        shaft.run(); tick.run();
        if(i==0) require(be.position().z-be.home().z<.03,"instant throttle");
      }
      double moved=be.position().z-be.home().z;
      require(moved>previous+.1,"gears "+g+" "+moved);
      previous=moved;
      geared.invoke(be,p,hand,0,0,false,g);
      for(int i=0;i<5;i++) tick.run();
      require(be.position().z-be.home().z>moved,"no braking travel");
      var settled=be.position();
      for(int i=0;i<3;i++) tick.run();
      require(settled.equals(be.position()),"failed to brake");
      var returnTarget=targets.add(1.5,-3);
      be.control(p,Action.RECALL);
      for(int i=0;i<22 && !be.parked();i++) tick.run();
      require(be.parked() && !returnTarget.isAlive(),"reverse treads");
      returnTarget.discard();
    }
    System.out.println("PROBE PASS all three gears, acceleration, braking and reverse tread damage");
    System.out.println("PROBE PASS dead bush, cutter, parked and moving treads, pivot, center clearance");
    for(var b:BlockPos.betweenClosed(tip.offset(-4,0,1),tip.offset(4,0,12)))
      l.setBlock(b,Blocks.STONE.defaultBlockState(),18);
    driver.send(1,0,false,94);
    require(be.position().y==be.home().y+1,"step up "+be.position()+" "+be.reason());
    be.control(p,Action.LIGHTS);
    require(!be.lightsEnabled(),"light toggle");
    be.loadWithComponents(be.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
    require(!be.lightsEnabled() && be.position().y==be.home().y+1,"reload lights and elevation");
    be.control(p,Action.RECALL);
    for(int i=0;i<110 && !be.parked();i++){shaft.run();tick.run();}
    require(be.parked() && be.position().equals(be.home()),"step down "+be.position()+" "+be.reason());
    for (var b:BlockPos.betweenClosed(tip.offset(-4,0,1),tip.offset(4,0,12)))
      l.setBlock(b,Blocks.AIR.defaultBlockState(),18);
    var strokeFace=tip.south();
    var high=strokeFace.above(5);
    l.setBlock(high,Blocks.COPPER_ORE.defaultBlockState(),18);
    l.setBlock(strokeFace,Blocks.DIRT.defaultBlockState(),18);
    be.control(p,Action.RAM_HIGH);
    driver.send(1,0,false,50);
    require(be.hydraulic() && be.extension()==1 && be.headLift()==1 && be.position().equals(be.home())
        && l.isEmptyBlock(high) && l.getBlockState(strokeFace).is(Blocks.DIRT),"high stroke "+be.reason());
    be.control(p,Action.RETRACT);
    be.control(p,Action.RAM_LOW);
    for(int i=0;i<90;i++)tick.run();
    require(be.extension()==1 && be.headLift()==-1 && l.isEmptyBlock(strokeFace) && l.isEmptyBlock(strokeFace.below())
        && !l.isEmptyBlock(tip.below()),"low stroke "+be.reason());
    be.control(p,Action.RETRACT);
    for(int i=-2;i<=2;i++)l.setBlock(strokeFace.east(i).below(),Blocks.STONE.defaultBlockState(),18);
    l.setBlock(strokeFace,Blocks.BEDROCK.defaultBlockState(),18);
    be.control(p,Action.RAM_LEVEL);
    require(!be.hydraulic() && be.reason().contains("Unbreakable"),"unsafe stroke");
    l.setBlock(strokeFace,Blocks.OAK_FENCE.defaultBlockState(),18);
    for(int i=1;i<=10;i++) l.setBlock(tip.south(i).east(2),Blocks.STONE.defaultBlockState(),18);
    driver.send(1,0,false,45);
    require(be.treadLift(true)>be.treadLift(false) && l.isEmptyBlock(strokeFace) && be.position().z>be.home().z+3,
        "articulation "+be.position()+be.reason());
    motor.generatedSpeed.setValue(0);motor.updateGeneratedRotation();
    shaft.run();tick.run();
    require(be.paused() && be.getSpeed()==0,"power loss");
    be.control(p,Action.WINCH);
    for(int i=0;i<200 && !be.parked();i++)tick.run();
    require(be.parked() && be.position().equals(be.home()) && !be.winching(),"hand winch "+be.reason());
    System.out.println("PROBE PASS stationary high/low, bedrock, independent treads, fence and unpowered winch");
    var socket=dock.north().east(2).above(2);
    var psi=MineEquipment.part("portable_storage_interface","facing","south");
    l.setBlock(socket,psi,3);
    var sleeve=MineProbe.machine(l,socket);
    l.setBlock(socket.south(),Blocks.STONE.defaultBlockState(),18);
    for(int k=0;k<20;k++){sleeve.run();tick.run();}
    require(!be.linked() && be.items()>0,"obstructed coupling");
    l.setBlock(socket.south(),Blocks.AIR.defaultBlockState(),18);
    for(int k=0;k<30;k++){sleeve.run();tick.run();}
    var pull=l.getCapability(Capabilities.ItemHandler.BLOCK,socket,Direction.DOWN);
    int before=be.items();
    require(be.linked() && pull!=null && !pull.extractItem(0,1,true).isEmpty() && be.items()==before,
        "Create PSI handshake "+be.linked()+" "+pull+" "+be.items());
    require(pull.insertItem(0,new ItemStack(Items.COAL),false).is(Items.COAL),"input rejected");
    require(!pull.extractItem(0,1,false).isEmpty() && be.items()==before-1,"single PSI pull");
    l.setBlock(socket.south(),Blocks.GLASS.defaultBlockState(),18);
    require(pull.extractItem(0,64,false).isEmpty(),"blocked cached handle");
    for(int k=0;k<22;k++){sleeve.run();tick.run();}
    l.setBlock(socket.south(),Blocks.AIR.defaultBlockState(),18);
    for(int k=0;k<30;k++){sleeve.run();tick.run();}
    require(be.linked() && pull.extractItem(0,64,false).isEmpty(),"expired cached handle");
    var dischargeChest=socket.below(2);
    l.setBlock(dischargeChest,Blocks.CHEST.defaultBlockState(),3);
    l.setBlock(socket.below(),MineEquipment.part("chute","facing","down"),3);
    var chute=MineProbe.machine(l,socket.below());
    var chestOut=(net.minecraft.world.Container)l.getBlockEntity(dischargeChest);
    for(int k=0;k<350;k++){sleeve.run();tick.run();chute.run();}
    int unloaded=1;
    for(int n=0;n<chestOut.getContainerSize();n++) unloaded+=chestOut.getItem(n).getCount();
    require(unloaded==before && !be.linked() && be.items()==0,"physical discharge "+before+" / "+unloaded+" vault "+be.items());
    System.out.println("PROBE PASS Create PSI, obstruction, reconnect and chute to chest without duplicates");
    var cargoField=CrawlerMotor.class.getDeclaredField("cargo");
    cargoField.setAccessible(true);
    var cargoSlots=(net.neoforged.neoforge.items.ItemStackHandler)cargoField.get(be);
    cargoSlots.setStackInSlot(0,new ItemStack(Items.IRON_INGOT,32));
    l.setBlock(socket,CrawlerDock.UNLOADER.get().defaultBlockState().setValue(CrawlerDock.HORIZONTAL_FACING,Direction.SOUTH),3);
    l.setBlock(socket.below(),Blocks.CHEST.defaultBlockState(),3);
    var bin=(net.minecraft.world.Container)l.getBlockEntity(socket.below());
    for(int n=0;n<bin.getContainerSize();n++)bin.setItem(n,new ItemStack(Items.DIRT,64));
    l.setBlock(socket.south(),Blocks.GLASS.defaultBlockState(),3);
    for(int i=0;i<12;i++) tick.run();
    require(!be.linked() && be.items()==32,"blocked receiver");
    l.removeBlock(socket.south(),false);
    for(int i=0;i<12;i++)tick.run();
    require(be.linked() && be.items()==32,"full receiver");
    bin.setItem(0,new ItemStack(Items.IRON_INGOT,60));
    for(int i=0;i<7;i++)tick.run();
    require(be.items()==28 && bin.getItem(0).getCount()==64,"partial receiver");
    l.setBlock(socket.above(),Blocks.REDSTONE_BLOCK.defaultBlockState(),3);
    bin.setItem(1,ItemStack.EMPTY);
    for(int i=0;i<20;i++) tick.run();
    require(!be.linked() && be.items()==28,"redstone disconnect");
    l.removeBlock(socket.above(),false);
    for(int i=0;i<20;i++)tick.run();
    require(!be.linked() && be.items()==0 && bin.getItem(1).getCount()==28,"dock transfer");
    System.out.println("PROBE PASS unloading dock, sleeve obstruction, backpressure, partial transfer, redstone and disconnect");
    motor.generatedSpeed.setValue(128);motor.updateGeneratedRotation();
    for(int i=0;i<10;i++){shaft.run();tick.run();}
    for(int i=1;i<=10;i++) {
      l.setBlock(tip.south(i).east(2),Blocks.AIR.defaultBlockState(),18);
      for(int x=-2;x<=2;x++) {
        var drift=tip.south(i).east(x);
        l.setBlock(drift,x==-2?Blocks.POWDER_SNOW.defaultBlockState():x==2?Blocks.SNOW_BLOCK.defaultBlockState():
            Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS,1+(i-1)%8),18);
      }
    }
    driver.send(1,0,false,53);
    require(be.position().z>be.home().z+6 && !be.paused() && l.isEmptyBlock(tip.south(3).east(2))
        && l.isEmptyBlock(tip.south(3).west(2)),"snow drive "+be.position()+" "+be.reason());
    driver.send(0,1,false,12);
    require(be.yaw()>35,"snow turn "+be.reason());
    l.setBlock(tip.north(2),Blocks.SNOW.defaultBlockState(),18);
    be.control(p,Action.RECALL);
    for(int i=0;i<95 && !be.parked();i++){shaft.run();tick.run();}
    require(be.ready() && l.isEmptyBlock(tip.north(2)),"fresh snow on return "+be.reason());
    System.out.println("PROBE PASS snow layers 1 to 8, powder snow, solid snow drifts, pivot and fresh snow on recall");
    System.out.println("PROBE PASS climb, reload, downhill travel and light switch");
    System.out.println("PROBE PASS short and tall grass in berth, manual cut, recall and Auto 8. Solid ground and water still block installation.");
    System.out.println("PROBE PASS rail-free XL8 protected face, cutting, both turns, reverse, handset loss, reload, retrace, unload, auto");
  }
  private static void cycles(ServerLevel l,ServerPlayer p) throws Exception {
    var tip=new BlockPos(1240,230,950);
    var at=tip.north(9).west(2);
    var d=Direction.SOUTH;
    for(int z=-14;z<=53;z+=4)for(int x=-8;x<=8;x+=4)l.getChunkAt(tip.offset(x,0,z));
    p.moveTo(tip.east(7).getCenter());
    for(int z=-11;z<=48;z++) for(int x=-4;x<=4;x++) {
      var pos=tip.south(z).east(x);
      l.setBlock(pos.below(),Blocks.STONE.defaultBlockState(),18);
      if(z>0)for(int y=0;y<5;y++)l.setBlock(pos.above(y),Blocks.DIRT.defaultBlockState(),18);
    }
    l.setBlock(at,CrawlerDock.BLOCK.get().defaultBlockState().setValue(CrawlerDock.HORIZONTAL_FACING,d),3);
    var be=(CrawlerMotor)l.getBlockEntity(at);
    var install=CrawlerMotor.class.getDeclaredMethod("install",ServerPlayer.class,ItemStack.class);
    install.setAccessible(true);
    var wild=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("farmersdelight:wild_carrots"));
    var plant=wild==Blocks.AIR?Blocks.DANDELION:wild;
    var carrot=tip.north(2).east();
    l.setBlock(carrot.below(),Blocks.GRASS_BLOCK.defaultBlockState(),18);
    l.setBlock(carrot,plant.defaultBlockState(),18);
    String msg=(String)install.invoke(be,p,new ItemStack(CrawlerDock.KIT.get()));
    require(be.ready() && l.getBlockState(carrot).is(plant),"wild crop placement "+msg);
    l.setBlock(at.west(),MineEquipment.part("creative_motor","facing","east"),3);
    var motor=(com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)l.getBlockEntity(at.west());
    var shaft=MineProbe.machine(l,at.west());
    var tick=MineProbe.machine(l,at);
    shaft.run();motor.generatedSpeed.setValue(256);motor.updateGeneratedRotation();
    for(int i=0;i<6;i++){shaft.run();tick.run();}
    var out=l.getCapability(Capabilities.ItemHandler.BLOCK,at,Direction.DOWN);
    // Force a real mid-slice unload without changing server config.
    var inv=CrawlerMotor.class.getDeclaredField("cargo");
    inv.setAccessible(true);
    var vault=(net.neoforged.neoforge.items.ItemStackHandler)inv.get(be);
    for(int n=0;n<be.slots();n++)vault.setStackInSlot(n,new ItemStack(Items.DIRT,n==0?4:64));
    var plan=new CrawlerPlan(48,0,true,true);
    int total=be.items(), delivered=0, trips=0;
    msg=be.control(p,Action.START,plan);
    require(!be.ready(),"48 m start "+msg);
    for(int i=0;i<9000 && !be.ready();i++){
      shaft.run();tick.run();
      require(!be.paused(),"unexpected stop "+be.reason());
      if(!be.waitingForUnload())continue;
      ++trips;
      require(be.position().equals(be.home()) && be.frontier()>0,"unload position");
      if(trips==1){
        require(l.getBlockState(carrot).isAir(),"not flattened "+plant);
        System.out.println("PROBE PASS steamrolled "+plant);
        be.loadWithComponents(be.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
        require(be.paused() && be.plan().equals(plan) && be.waitingForUnload(),"persist unload");
        shaft.run();tick.run();be.control(p,Action.RESUME);
        delivered+=out.extractItem(0,1,false).getCount();
        for(int k=0;k<10;k++)tick.run();
        require(be.waitingForUnload(),"partial unload departure");
      }
      if(trips==2) {
        var rear=at.north().east(2).above(2);
        l.setBlock(rear,MineEquipment.part("portable_storage_interface","facing","south"),3);
        var sleeve=MineProbe.machine(l,rear);
        for(int k=0;k<20;k++){sleeve.run();tick.run();}
        var transfer=l.getCapability(Capabilities.ItemHandler.BLOCK,rear,Direction.DOWN);
        require(be.linked() && transfer!=null,"cycle coupling");
        for(int n=0;n<transfer.getSlots();n++)delivered+=transfer.extractItem(n,64,false).getCount();
        for(int k=0;k<5;k++){sleeve.run();tick.run();}
        require(be.waitingForUnload() && be.items()==0,"departed before retraction");
        for(int k=0;k<6 && be.waitingForUnload();k++){sleeve.run();tick.run();}
        require(transfer.extractItem(0,1,false).isEmpty(),"access during travel");
      } else {
        for(int n=0;n<out.getSlots();n++)delivered+=out.extractItem(n,64,false).getCount();
        tick.run();
      }
      require(be.phase()==CrawlerMotor.Phase.REJOIN && !be.spinning(),"rejoin");
      if(trips==1){
        var obstruction=tip.south();
        l.setBlock(obstruction,Blocks.COBBLESTONE.defaultBlockState(),18);
        tick.run();
        require(be.paused() && l.getBlockState(obstruction).is(Blocks.COBBLESTONE),"rejoin mined obstruction");
        l.setBlock(obstruction,Blocks.AIR.defaultBlockState(),18);
        be.control(p,Action.RESUME);
      }
    }
    require(be.ready() && trips>=1 && be.items()+delivered-total==48*45,"cycle loss "+trips+" "+be.reason()+" "+(be.items()+delivered-total));
    require(l.getBlockState(tip.south(48).west(4).above(4)).isAir(),"far corner");
    System.out.println("PROBE PASS 48 m twin 2160 drops, "+trips+" unload trips, pause/reload, blocked rejoin");
    for(var job:List.of(new CrawlerPlan(16,2,false,false),new CrawlerPlan(32,-4,true,false))){
      for(int n=0;n<out.getSlots();n++)out.extractItem(n,64,false);
      for(int i=1;i<=job.length();i++){
        var section=job.slice(i);
        for(int x=-job.radius();x<=job.radius();x++){
          var b=tip.south(i).east(x).above(section.floor());
          l.setBlock(b.below(),Blocks.STONE.defaultBlockState(),18);
          for(int h=0;h<section.height();h++)l.setBlock(b.above(h),Blocks.AIR.defaultBlockState(),18);
          l.setBlock(b.above(section.height()-1),Blocks.DIRT.defaultBlockState(),18);
        }
      }
      msg=be.control(p,Action.START,job);
      require(!be.ready(),"slope "+msg);
      boolean pitched=false;
      for(int i=0;i<3000 && !be.ready();i++){
        tick.run();
        if((be.position().y-be.home().y)*job.rise()>0)pitched=true;
        require(!be.paused(),"slope stop "+be.reason());
      }
      require(be.ready() && pitched && be.items()==job.length()*job.width(),"slope movement "+be.items());
      System.out.println("PROBE PASS "+job+" slope clearance + graded return");
    }
    // A dock on the left lane of existing twin track must clear -2..+6.
    for(int n=0;n<out.getSlots();n++)out.extractItem(n,64,false);
    var rail=MineTrack.get().south();
    for(int i=-10;i<=0;i++)for(int lane:new int[]{0,4})l.setBlock(tip.south(i).west(lane),rail,18);
    for(int i=1;i<=8;i++)for(int x=-3;x<=7;x++){
      var b=tip.south(i).west(x);
      l.setBlock(b.below(),Blocks.STONE.defaultBlockState(),18);
      for(int h=0;h<5;h++)l.setBlock(b.above(h),Blocks.DIRT.defaultBlockState(),18);
    }
    require(be.pairedRails(),"existing pair");
    msg=be.control(p,Action.START,new CrawlerPlan(8,0,true,false,true));
    require(!be.ready(),"paired start "+msg);
    for(int i=0;i<800 && !be.ready();i++)tick.run();
    require(be.ready() && be.items()==360 && l.getBlockState(tip.south(8).west(6)).isAir()
        && l.getBlockState(tip.south(8).west(7)).is(Blocks.DIRT)
        && l.getBlockState(tip.south(8).east(3)).is(Blocks.DIRT) && be.pairedRails(),"paired bounds "+be.reason());
    System.out.println("PROBE PASS paired 9x5 bore on rail midpoint, preserved both lanes");
    for(int n=0;n<out.getSlots();n++)out.extractItem(n,64,false);
    for(int i=-10;i<=0;i++)l.setBlock(tip.south(i).west(4),Blocks.AIR.defaultBlockState(),18);
    area(l,p,be,tick,vault);
  }

  private static void area(ServerLevel l,ServerPlayer p,CrawlerMotor be,Runnable tick,
      net.neoforged.neoforge.items.ItemStackHandler vault) throws Exception {
    var tip=be.tip();
    var air=Blocks.AIR.defaultBlockState();
    var stone=Blocks.STONE.defaultBlockState();
    var job=new CrawlerPlan(8,0,true,true,false,6,-1,true);
    var survey=CrawlerTerrain.class.getDeclaredMethod("survey",ServerPlayer.class,CrawlerMotor.class,CrawlerPlan.class,int[].class);
    survey.setAccessible(true);
    for(int z=1;z<=8;z++)for(int x=-7;x<=3;x++){
      var b=tip.south(z).west(x);
      for(int y=-3;y<=6;y++)l.setBlock(b.above(y),y<0?stone:y==6?air:Blocks.DIRT.defaultBlockState(),18);
    }
    var hole=tip.south(2).below();
    var edge=tip.south(8).east(6);
    var ore=tip.south(4).above(5);
    l.setBlock(ore,Blocks.IRON_ORE.defaultBlockState(),18);
    for (var danger:List.of(Blocks.WATER,Blocks.LAVA,Blocks.BEDROCK)) {
      l.setBlock(edge.above(5),danger.defaultBlockState(),18);
      int[] minerals=new int[72];
      var cells=(byte[])survey.invoke(null,p,be,job,minerals);
      require(net.minecraft.world.level.block.Block.stateById(minerals[33]).is(Blocks.IRON_ORE),"ore identity");
      var kind=CrawlerTerrain.Cell.decode(cells[63]);
      require(cells.length==72 && kind.unsafe(true) && CrawlerTerrain.Cell.decode(cells[33])==CrawlerTerrain.Cell.ORE
          && CrawlerTerrain.Cell.offset(cells[33])==5 && CrawlerTerrain.Cell.offset(cells[63])==5,
          "scanner "+kind);
      require(be.control(p,Action.START,job).contains(kind.label) && be.ready() && be.items()==0,"survey refusal "+be.reason());
    }
    l.setBlock(edge.above(5),Blocks.DIRT.defaultBlockState(),18);
    l.setBlock(ore,Blocks.DIRT.defaultBlockState(),18);
    for(int i=0;i<3;i++)l.setBlock(hole.below(i),air,18);
    require(be.control(p,Action.START,job).contains("Cavern") && be.ready(),"cavern");
    l.setBlock(hole.below(2),stone,18);
    require(be.control(p,Action.START,new CrawlerPlan(8,0,true,true,false,6,-1,false)).contains("Prep") && be.ready(),"prep opt-in");
    require(l.isEmptyBlock(hole) && l.isEmptyBlock(hole.below()),"preview mutated floor");
    boolean[] deny={true};
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
        (net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e)->{
          if(deny[0] && e.getPos().equals(hole.below()))e.setCanceled(true);
        });
    be.control(p,Action.START,job);
    for(int i=0;i<200 && !be.paused();i++)tick.run();
    require(be.paused() && be.reason().contains("cobblestone") && be.offset()==1,"supply brake "+be.reason());
    var supply=CrawlerMotor.class.getDeclaredMethod("supply",ServerPlayer.class,ItemStack.class);
    supply.setAccessible(true);
    var stack=new ItemStack(Items.COBBLESTONE,2);
    supply.invoke(be,p,stack);
    require(stack.isEmpty(),"supply not consumed");
    int amount=be.items();
    be.control(p,Action.RESUME);
    tick.run();
    require(be.paused() && be.reason().contains("denied") && be.items()==amount && l.isEmptyBlock(hole.below()),"placement protection "+be.reason());
    deny[0]=false;
    be.control(p,Action.RESUME);
    tick.run();tick.run();
    require(be.items()==amount-2 && l.getBlockState(hole).is(Blocks.COBBLESTONE)
        && l.getBlockState(hole.below()).is(Blocks.COBBLESTONE),"two-deep floor");
    var live=tip.south(3);
    l.setBlock(live,Blocks.WATER.defaultBlockState(),18);
    for(int i=0;i<20 && !be.paused();i++)tick.run();
    require(be.paused() && be.reason().contains("Water") && be.offset()==2,"dynamic water "+be.reason());
    l.setBlock(live,Blocks.DIRT.defaultBlockState(),18);
    be.control(p,Action.RESUME);
    for(int i=0;i<500 && be.pass()==0;i++)tick.run();
    require(be.pass()==1 && be.items()==200 && be.position().equals(be.home()) && l.getBlockState(edge).is(Blocks.DIRT),"pilot "+be.reason());
    for(int i=0;i<be.slots();i++)vault.setStackInSlot(i,new ItemStack(Items.DIRT,i==0?38:64));
    for(int i=0;i<300 && !be.waitingForUnload();i++)tick.run();
    require(be.waitingForUnload() && be.frontier()==1 && be.pass()==1,"mid widen unload "+be.reason());
    be.loadWithComponents(be.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
    require(be.paused() && be.plan().equals(job) && be.pass()==1,"persisted pass");
    for(int i=0;i<be.slots();i++)vault.extractItem(i,64,false);
    be.control(p,Action.RESUME);
    for(int i=0;i<500 && be.pass()==1;i++)tick.run();
    require(be.pass()==2 && be.items()==134 && l.isEmptyBlock(edge) && l.getBlockState(edge.above(5)).is(Blocks.DIRT),"widen "+be.reason());
    for(int i=0;i<500 && !be.ready();i++)tick.run();
    require(be.ready() && be.items()==206 && be.position().equals(be.home()) && l.isEmptyBlock(edge.above(5))
        && l.getBlockState(edge.east()).is(Blocks.DIRT) && l.getBlockState(tip.south().west(3)).is(Blocks.DIRT),"roof "+be.reason());
    System.out.println("PROBE PASS terrain hazards, ore, prep opt-in, supply, protected fill, 9x6 left pilot/widen/roof, unload and reload");

    // The map can trim a long job to a 32+8 rail grade. Pay for the ramp from the pilot cut.
    for(int i=0;i<be.slots();i++)vault.extractItem(i,64,false);
    var ramp=new CrawlerPlan(40,5,false,true,false,6,0,true);
    for(int z=1;z<=40;z++)for(int x=-2;x<=2;x++){
      var section=ramp.slice(z);
      var base=tip.south(z).west(x).above(section.floor());
      l.setBlock(base.below(2),stone,18);
      l.setBlock(base.below(),x==0?air:stone,18);
      for(int y=0;y<section.height();y++)l.setBlock(base.above(y),air,18);
      if(x==0)l.setBlock(base,stone,18);
      l.setBlock(base.above(section.height()-1),stone,18);
    }
    be.control(p,Action.STEP,ramp);
    for(int i=0;i<60 && !be.paused();i++)tick.run();
    require(be.paused() && be.offset()==1 && be.items()==0 && be.remaining()==79,"graded step "+be.reason());
    be.control(p,Action.RESUME);
    for(int i=0;i<1300 && be.phase()!=CrawlerMotor.Phase.RETURN;i++)tick.run();
    require(be.offset()==40 && be.pass()==0 && !be.paused() && be.items()==0,"graded pilot "+be.reason());
    for(int z=1;z<=40;z++)require(l.getBlockState(tip.south(z).above(ramp.slice(z).floor()).below()).is(Blocks.COBBLESTONE),"ramp fill "+z);
    be.control(p,Action.RECALL);
    for(int i=0;i<700 && !be.ready();i++)tick.run();
    require(be.ready() && be.items()==0 && be.position().equals(be.home()),"recall failed to cancel roof "+be.reason());
    System.out.println("PROBE PASS graded 40 m rail bed, 40 mined cobble spent, step, resume, cancel between passes");
    construct(l,p,be,tick,vault);
  }

  private static void construct(ServerLevel l,ServerPlayer p,CrawlerMotor be,Runnable tick,
      net.neoforged.neoforge.items.ItemStackHandler vault) throws Exception {
    var tip=be.tip();
    var at=be.getBlockPos();
    var rack=be.rack();
    int slots=be.slots();
    var load=CrawlerMotor.class.getDeclaredMethod("loadPart",ServerPlayer.class,ItemStack.class);
    load.setAccessible(true);
    for (var module:List.of(CrawlerRack.Module.TRACK,CrawlerRack.Module.FRAME,CrawlerRack.Module.CARGO,CrawlerRack.Module.BIT,CrawlerRack.Module.REEL)) {
      var part=new ItemStack(module.item());
      load.invoke(be,p,part);
      require(rack.has(module) && part.isEmpty(),"module "+module);
    }
    require(be.slots()==slots+18 && rack.range()==64 && rack.spacing()==8 && rack.rails(),"installed modules");
    be.control(p,Action.FRAMES);be.control(p,Action.FRAMES);be.control(p,Action.FRAMES);
    var job=new CrawlerPlan(8,1,true,true,false,5,0,true);
    var cost=CrawlerBuild.estimate(job,rack,8);
    require(rack.spacing()==4 && Arrays.equals(cost,new int[]{16,32,2}),"materials "+Arrays.toString(cost));
    for(int z=1;z<=8;z++)for(int x=-4;x<=4;x++){
      var pos=tip.south(z).west(x).above(job.slice(z).floor());
      l.setBlock(pos.below(),Blocks.STONE.defaultBlockState(),18);
      for(int y=0;y<8;y++)l.setBlock(pos.above(y),Blocks.AIR.defaultBlockState(),18);
    }
    var track=MineTrack.get().south().getBlock();
    var girder=MineEquipment.part("metal_girder").getBlock();
    var rail=new ItemStack(track,16);
    load.invoke(be,p,rail);
    require(rail.isEmpty(),"load rail");
    var first=tip.south(8).west(2).above();
    boolean[] deny={true};
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
        (net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent e)->{
          if(deny[0] && e.getReplacedBlockSnapshots().stream().anyMatch(s->s.getPos().equals(first)))e.setCanceled(true);
        });
    String start=be.control(p,Action.START,job);
    for(int i=0;i<800 && !be.paused();i++)tick.run();
    require(be.building() && be.paused() && be.reason().contains("cancelled") && l.isEmptyBlock(first)
        && rack.count(CrawlerRack.Supply.RAIL)==16,"cancelled row "+be.reason()+" "+start);
    deny[0]=false;
    be.control(p,Action.RESUME);
    for(int i=0;i<100 && !be.reason().startsWith("Supply");i++)tick.run();
    require(be.buildRow()==5 && be.reason().startsWith("Supply") && rack.count(CrawlerRack.Supply.RAIL)==10,
        "shortage "+be.reason()+" row "+be.buildRow());
    be.loadWithComponents(be.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
    require(be.paused() && be.buildRow()==5 && rack.count(CrawlerRack.Supply.RAIL)==10 && be.slots()==slots+18,"restore fitting");
    var top=at.above();
    l.setBlock(top,Blocks.CHEST.defaultBlockState(),3);
    var chest=(net.minecraft.world.Container)l.getBlockEntity(top);
    chest.setItem(0,new ItemStack(girder,40));
    chest.setItem(1,new ItemStack(Items.GLOWSTONE,3));
    be.control(p,Action.RESUME);
    for(int i=0;i<200 && !be.ready();i++)tick.run();
    require(be.ready() && be.items()==0 && chest.getItem(0).getCount()==8 && chest.getItem(1).getCount()==1
        && rack.count(CrawlerRack.Supply.RAIL)==0,"completion "+be.reason()+" row "+be.buildRow());
    for(int lane:new int[]{-2,2}) {
      var low=tip.south().west(lane);
      var high=tip.south(5).west(lane).above();
      var tile=l.getBlockEntity(low);
      require(tile!=null && ((Map<?,?>)tile.getClass().getMethod("getConnections").invoke(tile)).containsKey(high),"missing grade "+lane);
      require(l.getBlockState(tip.south(8).west(lane).above()).is(track),"missing lane");
    }
    require(l.getBlockState(tip.south().above(4)).is(Blocks.GLOWSTONE)
        && l.getBlockState(tip.south(5).west(4).above()).is(girder),"frames and lights");
    System.out.println("PROBE PASS mounted kits, estimated cost, protected row rollback, shortage, reload, chest feed, lit frames and paired Create slopes");
    var safe=at.below();var spoil=at.north();
    for(var pos:List.of(safe,spoil)) {
      l.setBlock(pos,MineEquipment.part("item_vault"),3);
      var run=MineProbe.machine(l,pos);
      for(int i=0;i<12;i++)run.run();
    }
    be.control(p,Action.OUTPUT);be.control(p,Action.OUTPUT);
    vault.setStackInSlot(0,new ItemStack(Items.DIAMOND,7));
    vault.setStackInSlot(1,new ItemStack(Items.COBBLED_DEEPSLATE,45));
    be.control(p,Action.REMOVE_CARGO);
    require(be.slots()==slots+18 && be.items()==52,"unsafe removal");
    for(int i=0;i<20;i++)tick.run();
    var a=l.getCapability(Capabilities.ItemHandler.BLOCK,safe,Direction.UP);
    var b=l.getCapability(Capabilities.ItemHandler.BLOCK,spoil,Direction.SOUTH);
    require(be.items()==0 && a.getStackInSlot(0).is(Items.DIAMOND) && a.getStackInSlot(0).getCount()==7
        && b.getStackInSlot(0).is(Items.COBBLED_DEEPSLATE) && b.getStackInSlot(0).getCount()==45,"vault sorting "+be.items());
    be.control(p,Action.REMOVE_CARGO);be.control(p,Action.REMOVE_REEL);
    require(be.slots()==slots && rack.range()==48,"detach");
    System.out.println("PROBE PASS split output to two Create vaults, removal interlock and detach");
    route(l,p,be,tick,load);
    veins(l,p,be,tick,vault);
    patterns(l,p,be,tick,load);
    if(MineTrack.get().narrow()) pickups(l,p,be);
  }
  private static void route(ServerLevel l,ServerPlayer p,CrawlerMotor be,Runnable tick,java.lang.reflect.Method load) throws Exception {
    var tip=be.tip();
    var job=new CrawlerRoute.Spec(true,true,true,1,2,2,List.of(
        new CrawlerRoute.Leg(0,16,0),new CrawlerRoute.Leg(1,16,0),new CrawlerRoute.Leg(-1,24,1)));
    require(job.equals(CrawlerRoute.Spec.decode(job.encode())),"route codec");
    var path=new CrawlerRoute(tip,be.facing(),false,job);
    require(path.relays(48)==1 && path.center[56].equals(tip.south(40).west(16).above()),"route geometry");
    for(int x=-25;x<=8;x+=4)for(int z=0;z<=46;z+=4)l.getChunkAt(tip.south(z).east(x));
    for(var b:path.volume) if(b.getZ()>tip.getZ()) l.setBlock(b,Blocks.AIR.defaultBlockState(),18);
    for(int i=1;i<=path.length;i++)for(var b:path.row(i).bases)
      if(i!=4)l.setBlock(b.below(),Blocks.STONE.defaultBlockState(),18); else l.setBlock(b.below(2),Blocks.AIR.defaultBlockState(),18);
    var water=tip.south(6);
    l.setBlock(water,Blocks.WATER.defaultBlockState(),18);
    l.setBlock(water.west(5),Blocks.WATER.defaultBlockState(),18);
    var bad=tip.south(40).west(16).above();
    l.setBlock(bad,Blocks.BEDROCK.defaultBlockState(),18);
    require(be.dispatch(p,path).contains("Unbreakable") && be.ready(),"unsafe route");
    l.setBlock(bad,Blocks.DIAMOND_ORE.defaultBlockState(),18);
    require(be.dispatch(p,path).contains("relay") && be.ready(),"range guard "+be.reason());
    var chest=(net.minecraft.world.level.block.entity.ChestBlockEntity)l.getBlockEntity(be.getBlockPos().above());
    chest.clearContent();
    int slot=0;
    for(var pair:new int[][]{{0,2},{1,5},{2,1},{3,14},{4,19},{5,3},{6,4},{7,1}}) {
      var mat=CrawlerRack.Supply.values()[pair[0]];
      for(int i=0;i<pair[1];i++) {
        if(slot<27) chest.setItem(slot++,new ItemStack(mat.item(),64));
        else load.invoke(be,p,new ItemStack(mat.item(),64));
      }
    }
    // Denied lining must not spend a slab or expose an opening on a reload.
    boolean[] protect={true};
    var slab=tip.south().below();
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
        (net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent e)->{
          if(protect[0] && e.getReplacedBlockSnapshots().stream().anyMatch(t->t.getPos().equals(slab)))e.setCanceled(true);
        });
    int before=be.rack().count(CrawlerRack.Supply.SLATE);
    require(be.dispatch(p,path).isEmpty(),"dispatch "+be.reason());
    tick.run();
    require(be.paused() && be.offset()==0 && l.getBlockState(slab).is(Blocks.STONE)
        && be.rack().count(CrawlerRack.Supply.SLATE)==before,"denied lining "+be.reason());
    protect[0]=false;
    be.control(p,Action.RESUME);
    boolean saved=false,turned=false,loaded=false,rejoined=false;
    var field=CrawlerMotor.class.getDeclaredField("cargo");
    field.setAccessible(true);
    var cargo=(net.neoforged.neoforge.items.ItemStackHandler)field.get(be);
    for(int i=0;i<4000 && !be.ready();i++) {
      tick.run();
      if(be.offset()>22 && be.offset()<28 && be.forward().x<-.99) turned=true;
      if(!loaded && be.offset()>=23) {
        loaded=true;
        for(int n=0;n<be.slots();n++) cargo.setStackInSlot(n,new ItemStack(Items.DIRT,64));
      }
      if(be.waitingForUnload()) {
        var drain=l.getCapability(Capabilities.ItemHandler.BLOCK,be.getBlockPos(),Direction.DOWN);
        for(int n=0;n<be.slots();n++) drain.extractItem(n,64,false);
      }
      if(be.phase()==CrawlerMotor.Phase.REJOIN) rejoined=true;
      if(!saved && be.offset()>27) {
        var where=be.position();
        be.loadWithComponents(be.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
        require(be.paused() && be.position().equals(where) && be.route().spec.equals(job),"route reload");
        be.control(p,Action.RESUME);
        saved=true;
      }
      if(be.paused() || be.reason().startsWith("Supply")) break;
    }
    require(be.ready() && turned && saved && rejoined,"routed run "+be.reason()+" "+be.offset()+" "+be.buildRow());
    require(l.getBlockState(water.west(5)).is(Blocks.GLASS) && l.getBlockState(water.above(6)).is(Blocks.GLASS)
        && l.getBlockState(tip.south(2).below()).is(Blocks.DEEPSLATE_BRICKS)
        && l.getBlockState(tip.south(3).east(4).below()).is(Blocks.POLISHED_ANDESITE)
        && l.getBlockState(tip.south(4).west(4).below(2)).is(MineEquipment.part("metal_girder").getBlock()),"shell "+l.getBlockState(water.west(5))+" "+l.getBlockState(water.above(6))+" "+l.getBlockState(tip.south(2).below())+" "+l.getBlockState(tip.south(3).east(4).below())+" "+l.getBlockState(tip.south(4).west(4).below(2)));
    for(int i:new int[]{10,26,40}) for(int x:new int[]{-2,2}) {
      var a=path.center[i].relative(path.direction[i].getClockWise(),x);
      int j=i==40?56:i+12;
      var b=path.center[j].relative(path.direction[j].getClockWise(),x);
      var tile=l.getBlockEntity(a);
      require(tile!=null && ((Map<?,?>)tile.getClass().getMethod("getConnections").invoke(tile)).containsKey(b),"missing span "+a+" -> "+b);
    }
    System.out.println("PROBE PASS 56 m twin, right/left, relay, protected lining, unload, rejoin, reload, lining, bridge, glass, two curves and grade per lane");
  }

  private static void veins(ServerLevel l,ServerPlayer p,CrawlerMotor be,Runnable tick,
      net.neoforged.neoforge.items.ItemStackHandler cargo) throws Exception {
    var tip=be.tip();
    var at=be.getBlockPos();
    var rack=be.rack();
    be.control(p,Action.REFUND);
    be.control(p,Action.TRACK);
    while(rack.spacing()!=0) be.control(p,Action.FRAMES);
    be.control(p,Action.OUTPUT);
    require(rack.output()==3 && !rack.rails(),"sort mode");
    var top=at.above();
    l.setBlock(top,MineEquipment.part("item_vault"),3);
    var pump=MineProbe.machine(l,top);
    for(int i=0;i<12;i++)pump.run();
    var supplies=l.getCapability(Capabilities.ItemHandler.BLOCK,top,Direction.DOWN);
    var product=l.getCapability(Capabilities.ItemHandler.BLOCK,at.below(),Direction.UP);
    var waste=l.getCapability(Capabilities.ItemHandler.BLOCK,at.north(),Direction.SOUTH);
    for(int i=0;i<100;i++) tick.run();
    for(var inv:List.of(product,waste,supplies)) for(int i=0;i<inv.getSlots();i++) inv.extractItem(i,64,false);
    cargo.setStackInSlot(0,new ItemStack(Items.STONE_BRICKS,64));
    cargo.setStackInSlot(1,new ItemStack(Items.STONE_BRICKS,64));
    cargo.setStackInSlot(2,new ItemStack(Items.COBBLESTONE,5));
    cargo.setStackInSlot(3,new ItemStack(Items.RAW_IRON,3));
    for(int i=0;i<40;i++)tick.run();
    require(be.items()==0 && supplies.getStackInSlot(1).getCount()==64
        && waste.getStackInSlot(0).is(Items.COBBLESTONE) && product.getStackInSlot(0).is(Items.RAW_IRON),"three vaults");
    for(int i=1;i<=8;i++)for(int x=-9;x<=9;x++)for(int y=-1;y<=6;y++){
      var pos=tip.south(i).east(x).above(y);
      l.setBlock(pos,(y<0 || Math.abs(x)>2?Blocks.STONE:Blocks.AIR).defaultBlockState(),18);
    }
    var iron=tip.south(3).west(4).above(2);
    var diamond=tip.south(3).east(6).above(2);
    var wet=tip.south(5).east(5).above(2);
    var machine=tip.south(7).east(5).above(2);
    for(var pos:List.of(diamond,diamond.west(),wet,machine))
      l.setBlock(pos,Blocks.DIAMOND_ORE.defaultBlockState(),18);
    l.setBlock(iron,Blocks.IRON_ORE.defaultBlockState(),18);
    l.setBlock(wet.above(),Blocks.WATER.defaultBlockState(),18);
    l.setBlock(machine.west(),Blocks.CHEST.defaultBlockState(),18);
    var legacy=CrawlerRoute.Spec.decode(new byte[]{0,0,0,0,0,8,0});
    require(legacy.ore().depth()==0,"legacy side cuts");
    var job=new CrawlerRoute.Spec(false,false,false,1,0,0,legacy.legs(),new OreSurvey.Policy(4,16,1,false,true));
    require(CrawlerRoute.Spec.decode(job.encode()).equals(job),"ore policy codec");
    var deny=new boolean[]{true};
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
      (net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e)->{
        if(deny[0] && e.getPos().equals(diamond.west())) e.setCanceled(true);
      });
    // Seven possible four-block branches. Only four fit, and a closer iron
    // deposit must never outrank the requested diamond.
    var only=new CrawlerRoute.Spec(false,false,false,0,0,0,legacy.legs(),new OreSurvey.Policy(4,16,1,true));
    for(int i=1;i<=8;i++) if(i!=3)
      l.setBlock(tip.south(i).west(6).above(4),(i==1?Blocks.IRON_ORE:Blocks.DIAMOND_ORE).defaultBlockState(),18);
    require(be.dispatch(p,new CrawlerRoute(tip,be.facing(),false,only)).isEmpty(),"filtered launch");
    var planned=be.saveWithoutMetadata(l.registryAccess()).getIntArray("SideBores");
    require(planned.length==4 && Arrays.stream(planned).noneMatch(v->(v>>>8)==1)
        && Arrays.stream(planned).map(v->v&15).sum()==16,"only and cut limit "+Arrays.toString(planned));
    be.control(p,Action.RECALL);
    for(int i=0;i<20 && !be.ready();i++) tick.run();
    for(int i=1;i<=8;i++) l.setBlock(tip.south(i).west(6).above(4),Blocks.STONE.defaultBlockState(),18);
    for(int x=1;x<=4;x++) l.setBlock(diamond.east(x),Blocks.DIAMOND_ORE.defaultBlockState(),18);
    l.setBlock(diamond.east(4).above(),Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(),18);
    l.setBlock(diamond.east(4).north(),Blocks.IRON_ORE.defaultBlockState(),18);
    require(be.dispatch(p,new CrawlerRoute(tip,be.facing(),false,job)).isEmpty(),"ore launch "+be.reason());
    for(int i=0;i<500 && !be.paused();i++) tick.run();
    require(be.paused() && be.reason().startsWith("Protected") && l.isEmptyBlock(diamond.west(2))
        && l.getBlockState(diamond.west()).is(Blocks.DIAMOND_ORE),"protected vein "+be.reason()+" "+be.offset());
    deny[0]=false;
    be.loadWithComponents(be.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
    // Fill the cargo halfway through a branch. A backed-up waste vault must
    // block departure until the downstream equipment actually removes stock.
    for(int i=0;i<be.slots();i++) cargo.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));
    be.control(p,Action.RESUME);
    for(int i=0;i<800 && !be.waitingForUnload();i++) tick.run();
    for(int i=0;i<200;i++) tick.run();
    require(be.waitingForUnload() && be.items()==5,"back pressure "+be.items()+" "+be.reason());
    waste.extractItem(0,64,false);
    boolean rejoined=false;
    for(int i=0;i<1000 && !be.ready() && !be.paused();i++) {
      tick.run();
      if(be.phase()==CrawlerMotor.Phase.REJOIN) rejoined=true;
    }
    require(rejoined,"side cut rejoin");
    for(int i=0;i<40;i++) tick.run();
    int gems=0;
    for(int i=0;i<product.getSlots();i++) if(product.getStackInSlot(i).is(Items.DIAMOND)) gems+=product.getStackInSlot(i).getCount();
    require(be.ready() && be.sideOres()==7 && gems==7 && l.isEmptyBlock(diamond.east(4).above()) && l.getBlockState(diamond.east(4).north()).is(Blocks.IRON_ORE) && l.isEmptyBlock(diamond)
        && l.getBlockState(iron).is(Blocks.IRON_ORE) && l.getBlockState(wet).is(Blocks.DIAMOND_ORE)
        && l.getBlockState(machine.west()).is(Blocks.CHEST) && l.getBlockState(diamond.west(3)).is(Blocks.STONE_BRICKS)
        && rack.count(CrawlerRack.Supply.BRICK)==32,"vein job "+be.reason()+" gems "+gems+" stock "+rack.count(CrawlerRack.Supply.BRICK));
    System.out.println("PROBE PASS ore ID, diamond preference, only, cut budget, guarded lateral drilling, reload, wall repair, full vault wait and auto rejoin, three vault sort and refill");
  }

  private static void patterns(ServerLevel l,ServerPlayer p,CrawlerMotor be,Runnable tick,java.lang.reflect.Method load) throws Exception {
    var tip=be.tip();
    var base=CrawlerRoute.Spec.decode(new byte[]{0,0,0,0,0,8,0});
    var fleet=CrawlerDock.class.getDeclaredMethod("fleet",ServerPlayer.class);
    fleet.setAccessible(true);
    var guest=new ServerPlayer(l.getServer(),l,new GameProfile(UUID.randomUUID(),"Visitor"),ClientInformation.createDefault());
    require(((List<?>)fleet.invoke(null,p)).contains(be) && !((List<?>)fleet.invoke(null,guest)).contains(be),"fleet owner access");
    for(var d:Direction.Plane.HORIZONTAL) for(boolean left:new boolean[]{true,false}) {
      for(var kind:CrawlerRoute.Pattern.values()) if(kind.advanced()) {
        var spec=base.pattern(kind,24,3,left);
        require(spec.equals(CrawlerRoute.Spec.decode(spec.encode())),"extended pattern codec "+kind);
        var route=new CrawlerRoute(tip,d,false,spec);
        if(kind==CrawlerRoute.Pattern.SPIRAL) require(route.finalY()==tip.getY()-8 && route.bends.size()==4,"spiral shape");
        if(kind==CrawlerRoute.Pattern.BRANCH) require(route.row(4).bases.size()==11 && route.row(7).bases.size()==5,"branch shape");
        if(kind==CrawlerRoute.Pattern.RAIL) require(spec.walks() && spec.twin(),"rail preset");
        if(kind==CrawlerRoute.Pattern.VEIN) require(spec.ore().follow() && spec.ore().depth()==6,"vein preset");
      }
      var wide=new CrawlerRoute(tip,d,false,base.pattern(CrawlerRoute.Pattern.STRIP,32,3,left));
      require(wide.length==128 && wide.center[128].equals(tip.relative(d,32)
          .relative(left?d.getCounterClockWise():d.getClockWise(),32)),"strip orientation");
      var deep=new CrawlerRoute(tip,d,false,base.pattern(CrawlerRoute.Pattern.QUARRY,24,4,left));
      require(deep.finalY()==tip.getY()-3 && deep.cells()==(6*24+23+15+7)*13,"quarry footprint");
    }
    boolean rejected=false;
    try { base.pattern(CrawlerRoute.Pattern.QUARRY,16,4,false); }
    catch(IllegalArgumentException expected) { rejected=true; }
    require(rejected,"short ramp");
    System.out.println("PROBE PASS fleet owner filtering, mirrored orientations, full quarry footprint, short ramp rejected");
    load.invoke(be,p,new ItemStack(CrawlerDock.RELAY.get(),4));
    for(var pattern:List.of(CrawlerRoute.Pattern.STRIP,CrawlerRoute.Pattern.ROOM,CrawlerRoute.Pattern.QUARRY,
        CrawlerRoute.Pattern.PIT,CrawlerRoute.Pattern.BRANCH,CrawlerRoute.Pattern.VEIN,CrawlerRoute.Pattern.STAIRS,CrawlerRoute.Pattern.SPIRAL)) {
      var spec=base.pattern(pattern,16,3,false);
      require(spec.equals(CrawlerRoute.Spec.decode(spec.encode())),"pattern codec");
      var layout=new CrawlerRoute(tip,be.facing(),false,spec);
      boolean quarry=spec.layers()>1;
      for(var b:layout.volume) l.getChunkAt(b);
      for(int i=1;i<=layout.length;i++) for(var b:layout.row(i).bases) {
        for(int h=-3;h<=6;h++)
          l.setBlock(b.above(h),(h<0 || h==6 && i==8?Blocks.STONE:Blocks.AIR).defaultBlockState(),18);
      }
      var pillar=tip.south(5).east(4);
      if(pattern==CrawlerRoute.Pattern.ROOM) {
        l.setBlock(pillar,Blocks.STONE.defaultBlockState(),18);
        l.setBlock(pillar.east(2),Blocks.STONE.defaultBlockState(),18);
      }
      if(quarry) {
        var buried=tip.south(14).below(2);
        l.setBlock(buried,Blocks.BEDROCK.defaultBlockState(),18);
        require(be.dispatch(p,layout).contains("Unbreakable"),"check deepest layer");
        l.setBlock(buried,Blocks.STONE.defaultBlockState(),18);
      }
      if(pattern==CrawlerRoute.Pattern.STRIP) {
        var hanger=layout.center[8].above(5);
        boolean[] locked={true};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e)->{
              if(locked[0] && e.getPos().equals(hanger)) e.setCanceled(true);
            });
        require(be.dispatch(p,layout).isEmpty(),"cable test launch");
        for(int t=0;t<700 && !be.paused();t++) tick.run();
        require(be.paused() && be.reason().contains("Cable denied") && l.isEmptyBlock(hanger),"cable rollback "+be.reason());
        locked[0]=false;
        be.control(p,Action.RESUME);
        for(int t=0;t<500 && be.offset()<31 && !be.paused();t++) tick.run();
        require(l.getBlockState(hanger).is(CrawlerDock.HANGER.get()),"hanger after resume");
        l.setBlock(hanger,Blocks.STONE.defaultBlockState(),18);
        be.control(p,Action.RECALL);
        for(int t=0;t<800 && !be.ready() && !be.paused();t++) tick.run();
        require(be.ready() && l.getBlockState(hanger).is(Blocks.STONE) && l.isEmptyBlock(layout.center[16]),"protected replacement and recall "+be.reason());
        l.setBlock(hanger,Blocks.AIR.defaultBlockState(),18);
        System.out.println("PROBE PASS cable denial rollback, resume, replacement preserved and recall");
      }
      String error=be.dispatch(p,layout);
      require(error.isEmpty(),"pattern "+pattern+" "+error);
      boolean corner=false,relay=false,hanger=false,post=false,saved=false;
      for(int t=0;t<6000 && !be.ready() && !be.paused();t++) {
        tick.run();
        if(pattern==CrawlerRoute.Pattern.STRIP) {
          hanger|=l.getBlockState(layout.center[8].above(5)).is(CrawlerDock.HANGER.get());
          corner|=l.getBlockState(layout.center[16]).is(CrawlerDock.CORNER.get());
          post|=l.getBlockState(layout.center[24]).is(CrawlerDock.POST.get());
          relay|=l.getBlockState(layout.center[be.rack().range()-8]).is(CrawlerDock.STATION.get());
        }
        if(!saved && be.route()!=null && (quarry?be.route().layer==1 && be.offset()>7:be.offset()>32)) {
          be.loadWithComponents(be.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
          require(be.paused() && be.route().layer==(quarry?1:0),"pattern reload");
          be.control(p,Action.RESUME);
          saved=true;
        }
      }
      require(be.ready() && be.reason().equals("Route complete"),"pattern "+pattern+" "+be.reason()+" "+be.offset());
      var stats=be.saveWithoutMetadata(l.registryAccess());
      require(stats.getInt("JobMetres")==layout.length*spec.layers() && stats.getLong("JobTicks")>0
          && (!quarry || stats.getInt("JobMined")==layout.cells()-layout.length*(2*layout.radius+1)*6),"production counters "+stats.getInt("JobMetres")+" "+stats.getInt("JobMined"));
      if(pattern==CrawlerRoute.Pattern.STRIP) {
        require(hanger && corner && post && relay && saved,"hardware "+hanger+" "+corner+" "+post+" "+relay);
        for(var b:layout.volume) require(!(l.getBlockState(b).getBlock() instanceof CableGuide),"stranded cable "+b);
      } else if(quarry) {
        require(saved && l.isEmptyBlock(tip.south(14).below(2)) && l.getBlockState(tip.south(14).below(3)).is(Blocks.STONE),"quarry depth");
      } else if(pattern==CrawlerRoute.Pattern.ROOM) require(l.getBlockState(pillar).is(Blocks.STONE) && l.isEmptyBlock(pillar.east(2)),"pillar clearance");
      for(int t=0;t<80;t++) tick.run();
      System.out.println("PROBE PASS "+pattern+" excavation, return and recovery");
    }
  }

  private static BlockPos freight(ServerLevel l,BlockPos rail,Direction back,boolean load) {
    var at=rail.relative(back.getClockWise(),3).above();
    l.setBlock(at.below(),Blocks.STONE.defaultBlockState(),2);
    l.setBlock(at,MineEquipment.part("track_station"),3);
    var station=(com.simibubi.create.content.trains.station.StationBlockEntity)l.getBlockEntity(at);
    var tag=new net.minecraft.nbt.CompoundTag();
    tag.put("TargetTrack",net.minecraft.nbt.NbtUtils.writeBlockPos(rail.subtract(at)));
    var axis=((com.simibubi.create.content.trains.track.ITrackBlock)l.getBlockState(rail).getBlock())
        .getTrackAxes(l,rail,l.getBlockState(rail)).getFirst();
    tag.putBoolean("TargetDirection",axis.dot(net.minecraft.world.phys.Vec3.atLowerCornerOf(back.getNormal()))>0);
    tag.putBoolean("Ortho",true);
    station.edgePoint.read(tag,l.registryAccess(),false);
    station.notifyUpdate();
    for(int i=0;i<120 && station.getStation()==null;i++){
      station.tick();
      l.tick(()->true);
      com.simibubi.create.Create.RAILWAYS.tick(l);
    }
    require(station.getStation()!=null && station.getAssemblyDirection()==back,"freight station");
    for(int offset:WagonLayout.LONG.docks()) {
      var port=at.relative(back,offset).above();
      l.setBlock(port,MineEquipment.part("portable_storage_interface","facing",back.getCounterClockWise().getName()),3);
      l.setBlock(port.above(load?2:-2),MineEquipment.part("item_vault"),3);
    }
    return at;
  }
  private static void pickups(ServerLevel l,ServerPlayer p,CrawlerMotor be) throws Exception {
    var center=be.getBlockPos().north(18).above(15);
    var site=new MineWorks.Site(center.getX(),center.getZ()-10,300,center.getY(),MineWorks.Kind.PINE,808,
        net.minecraft.world.level.block.Rotation.NONE,false);
    for(int x=-48;x<=48;x+=8) for(int z:new int[]{-4,4}) {
      var pos=center.offset(x,0,z);
      l.setChunkForced(pos.getX()>>4,pos.getZ()>>4,true);
      l.getChunkAt(pos);
    }
    for(int i=0;i<300 && !(l.isPositionEntityTicking(center.east(42)) && l.isPositionEntityTicking(center.west(42)));i++) {
      while(l.getChunkSource().pollTask()) {}
      l.getChunkSource().tick(()->true,false);
      l.tick(()->true);
      Thread.sleep(5);
    }
    for(int x=-46;x<=46;x++) {
      var pos=center.east(x);
      l.setBlock(pos.below(),Blocks.STONE.defaultBlockState(),18);
      l.setBlock(pos,MineTrack.get().east(),18);
    }
    for(int x=-46;x<=46;x++) l.getBlockState(center.east(x)).tick(l,center.east(x),l.random);
    var at=freight(l,center.east(36),Direction.WEST,true);
    freight(l,center.west(36),Direction.EAST,false);
    for(int i=0;i<120 && !MineEngine.place(l,site,p.getUUID());i++) l.tick(()->true);
    var pony=com.simibubi.create.Create.RAILWAYS.trains.get(MineEngine.id(l,site));
    require(pony!=null,"pickup Pony missing");
    for(int i=0;i<8;i++){pony.earlyTick(l);pony.tick(l);}
    var api=Class.forName("terramines.MiningWorks");
    var link=api.getDeclaredMethod("linkLoader",ServerPlayer.class,CrawlerMotor.class,BlockPos.class);
    link.setAccessible(true);
    p.moveTo(at.south().getCenter());
    var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
    var remote=new ItemStack(CrawlerDock.REMOTE.get());
    var bind=CrawlerRemote.class.getDeclaredMethod("bind",ServerPlayer.class,ItemStack.class,CrawlerMotor.class);
    bind.setAccessible(true);
    bind.invoke(null,p,remote,be);
    p.setItemInHand(hand,remote);
    p.setShiftKeyDown(true);
    var use=new net.minecraft.world.item.context.UseOnContext(p,hand,MechanicsProbe.hit(at));
    require(remote.getItem().useOn(use).consumesAction(),"remote loader link");
    p.setShiftKeyDown(false);
    var bench=at.south(4);
    l.setBlock(bench,SurveyBench.BLOCK.get().defaultBlockState(),2);
    p.moveTo(bench.south().getCenter());
    var open=SurveyMenu.class.getDeclaredMethod("open",ServerPlayer.class,BlockPos.class);
    open.setAccessible(true);open.invoke(null,p,bench);
    var menu=(SurveyMenu)p.containerMenu;
    var handler=api.getDeclaredMethod("handle",ServerPlayer.class,SurveyMenu.class,MiningMenu.Request.class);
    handler.setAccessible(true);
    var read=new MiningMenu.Request(menu.containerId,MiningMenu.Action.LIST,at,HaulMenu.NONE,0);
    var page=(MiningMenu.Page)handler.invoke(null,p,menu,read);
    require(page.pickupOnly() && !page.unloaders().isEmpty() && !page.trains().isEmpty(),"pickup choices "+page);
    for(var action:List.of(MiningMenu.Action.DESTINATION,MiningMenu.Action.THRESHOLD,MiningMenu.Action.AUTO))
      handler.invoke(null,p,menu,new MiningMenu.Request(menu.containerId,action,at,page.unloaders().getFirst().id(),16));
    var box=at.west(WagonLayout.LONG.stop).above(3);
    var inv=l.getCapability(Capabilities.ItemHandler.BLOCK,box,Direction.UP);
    var sample=api.getDeclaredMethod("tick",ServerLevel.class);
    sample.setAccessible(true);
    for(int i=0;i<20 && l.getGameTime()%20!=0;i++) l.tick(()->true);
    inv.insertItem(0,new ItemStack(Items.RAW_IRON,15),false);
    sample.invoke(null,l);
    require(pony.runtime.getSchedule()==null,"premature pickup");
    inv.insertItem(0,new ItemStack(Items.RAW_IRON),false);
    sample.invoke(null,l);
    var order=pony.runtime.getSchedule();
    require(order!=null && order.entries.size()==2 && !order.cyclic,"pickup order "+handler.invoke(null,p,menu,read));
    sample.invoke(null,l);
    require(pony.runtime.getSchedule()==order,"duplicate order");
    require(link.invoke(null,p,be,at).toString().contains("removed") && pony.runtime.getSchedule()==order,"unlink");
    p.closeContainer();
    System.out.println("PROBE PASS XL8 loader, threshold 15/16, Pit Pony pickup and delivery schedule, duplicate prevention, unlink");
  }
  private static void station(ServerLevel l,ServerPlayer p) throws Exception {
    var tip=new BlockPos(1728,230,976);
    var dock=tip.north(9).west(2);
    var console=tip.north(4).west(6);
    var rear=console.south();
    for(int z=-15;z<=16;z+=4)for(int x=-12;x<=12;x+=4)l.getChunkAt(tip.offset(x,0,z));
    for(int z=-12;z<=9;z++)for(int x=-7;x<=7;x++)
      l.setBlock(tip.offset(x,-1,z),Blocks.STONE.defaultBlockState(),18);
    p.moveTo(console.west(2).getCenter());
    l.setBlock(dock,CrawlerDock.BLOCK.get().defaultBlockState().setValue(CrawlerDock.HORIZONTAL_FACING,Direction.SOUTH),3);
    var m=(CrawlerMotor)l.getBlockEntity(dock);
    var install=CrawlerMotor.class.getDeclaredMethod("install",ServerPlayer.class,ItemStack.class);
    install.setAccessible(true);
    install.invoke(m,p,new ItemStack(CrawlerDock.KIT.get()));
    require(m.ready(),"install");
    l.setBlock(dock.west(),MineEquipment.part("creative_motor","facing","east"),3);
    var drive=(com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)l.getBlockEntity(dock.west());
    var shaft=MineProbe.machine(l,dock.west());
    var tick=MineProbe.machine(l,dock);
    shaft.run();drive.generatedSpeed.setValue(256);drive.updateGeneratedRotation();
    for(int i=0;i<6;i++){shaft.run();tick.run();}
    l.setBlock(console,CrawlerDock.CONTROL.get().defaultBlockState(),3);
    var station=MineProbe.machine(l,console);
    var sources=com.simibubi.create.api.behaviour.display.DisplaySource.getAll(l,dock);
    require(sources.stream().filter(source->source.getClass().getName().endsWith("CrawlerDisplay")).count()==5,"Display Link sources "+sources);
    var action=StationPackets.class.getDeclaredMethod("handle",ServerPlayer.class,StationPackets.Request.class);
    action.setAccessible(true);
    class Control {
      StationPackets.Report send(StationPackets.Action a) throws Exception {
        // The probe drives block tickers without advancing the server clock.
        for(String field:List.of("nextRead","nextAction")) {
          var limit=StationPackets.class.getDeclaredField(field);
          limit.setAccessible(true);
          ((Map<?,?>)limit.get(null)).remove(p);
        }
        return (StationPackets.Report)action.invoke(null,p,new StationPackets.Request(console,m.machine(),a));
      }
      net.minecraft.nbt.CompoundTag fleet(CrawlerMotor target,FleetDispatch.Op op) throws Exception {
        var data=send(StationPackets.Action.READ).service();
        var request=new StationPackets.Request(console,target.machine(),StationPackets.Action.DISPATCH,op,0,
            data.getInt("DispatchVersion"),target.jobs().revision());
        return ((StationPackets.Report)action.invoke(null,p,request)).service();
      }
      void power(boolean high) {
        l.setBlock(rear,(high?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState(),3);
        station.run();
      }
      void pulse() { power(false); power(true); }
      void kit(CrawlerRack.Module part,boolean fit) throws Exception {
        var method=CrawlerMotor.class.getDeclaredMethod("loadPart",ServerPlayer.class,ItemStack.class);
        method.setAccessible(true);
        var stack=new ItemStack(part.item());
        method.invoke(m,p,stack);
        require(stack.isEmpty()==fit && m.rack().has(part)==fit,"attachment "+part);
      }
      void finish() {
        for(int i=0;i<600 && !m.ready() && !m.paused();i++) {tick.run();station.run();}
        require(m.completed(),"job "+m.phase()+" "+m.reason());
      }
    }
    var c=new Control();
    {
    var ops=c.send(StationPackets.Action.MINE).service().getCompound("Ops");
    require(ops.getCompound("Totals").getLongArray("Trend").length==12 && ops.getLongArray("Known").length>0,"operations map and history");
    require(!ops.getBoolean("Auto") && !ops.getBoolean("Train") && !ops.getBoolean("Edit"),"standalone station");
    require(com.simibubi.create.api.behaviour.display.DisplaySource.getAll(l,console).stream()
        .filter(source->source.getClass().getName().endsWith("CrawlerDisplay")).count()==6,"freight display");
    require(action.invoke(null,p,new StationPackets.Request(console,m.machine(),StationPackets.Action.MINE,
        FleetDispatch.Op.HOLD,127,0,0))==null,"forged command");
    var log=Class.forName("terramines.ProductionLedger");
    var create=log.getDeclaredConstructor();create.setAccessible(true);
    Object ledger=create.newInstance();
    var cut=log.getDeclaredMethod("cut",long.class,BlockPos.class,boolean.class,int.class);cut.setAccessible(true);
    var read=log.getDeclaredMethod("summary",long.class,BlockPos.class);read.setAccessible(true);
    var watch=log.getDeclaredMethod("watch",BlockPos.class,UUID.class,boolean.class);watch.setAccessible(true);
    var sample=log.getDeclaredMethod("sample",UUID.class,UUID.class,long.class);sample.setAccessible(true);
    var key=UUID.randomUUID();var stop=UUID.randomUUID();
    watch.invoke(ledger,console,key,true);
    sample.invoke(ledger,key,stop,500L);sample.invoke(ledger,key,stop,325L);sample.invoke(ledger,key,UUID.randomUUID(),0L);
    cut.invoke(ledger,1200L,console,true,3);cut.invoke(ledger,1201L,console,false,1);
    var load=log.getDeclaredMethod("load",net.minecraft.nbt.CompoundTag.class,net.minecraft.core.HolderLookup.Provider.class);load.setAccessible(true);
    var saved=((net.minecraft.world.level.saveddata.SavedData)ledger).save(new net.minecraft.nbt.CompoundTag(),l.registryAccess());
    ledger=load.invoke(null,saved,l.registryAccess());
    sample.invoke(ledger,key,stop,0L);
    var history=(net.minecraft.nbt.CompoundTag)read.invoke(ledger,1201L,console);
    require(history.getLong("Blocks")==2 && history.getLong("Items")==4 && history.getLong("Express")==175
        && history.getLongArray("Trend")[11]==1 && history.getLongArray("Yield")[11]==4,"history "+history);
    require(Arrays.stream(((net.minecraft.nbt.CompoundTag)read.invoke(ledger,73200L,console)).getLongArray("Trend")).sum()==0,"expired ore");
    System.out.println("PROBE PASS terminal, loaded map, display, forged action, district save, idle hour and train unload accounting");
    }
    var ore=tip.south(1).east(2).above(2);
    for(int x=0;x<5;x++)l.setBlock(ore.east(x),Blocks.IRON_ORE.defaultBlockState(),18);
    l.setBlock(ore.below(2),Blocks.DIAMOND_ORE.defaultBlockState(),18);
    var report=c.send(StationPackets.Action.MAP);
    require(report!=null,"station report "+l.getBlockEntity(console)+" player "+p.position());
    require(report.cells().length==289 && Arrays.stream(report.cells()).anyMatch(code->CrawlerTerrain.Cell.decode(code)==CrawlerTerrain.Cell.ORE),"station ore map");
    p.moveTo(console.east(20).getCenter());
    require(c.send(StationPackets.Action.BIND)==null,"remote station request");
    p.moveTo(console.west(2).getCenter());
    require(c.send(StationPackets.Action.BIND).linked().equals(m.machine()),"link");
    c.kit(CrawlerRack.Module.VEIN,true);
    c.kit(CrawlerRack.Module.SILK,true);
    c.kit(CrawlerRack.Module.FORTUNE,false);
    c.kit(CrawlerRack.Module.CRUSHER,false);
    c.power(true);
    require(c.send(StationPackets.Action.INPUT).input()==MiningStation.Input.START,"start mode");
    c.send(StationPackets.Action.OUTPUT);
    station.run();
    require(m.ready(),"already high");
    c.pulse();
    require(!m.ready(),"rising edge "+m.reason());
    c.send(StationPackets.Action.INPUT);
    c.pulse();
    require(m.paused() && l.getSignal(console,Direction.SOUTH)==15 && l.getSignal(console,Direction.NORTH)==0,"stop/fault output");
    c.send(StationPackets.Action.INPUT);
    c.send(StationPackets.Action.INPUT);
    c.pulse();
    require(!m.paused(),"resume");
    c.send(StationPackets.Action.OUTPUT);
    c.send(StationPackets.Action.METER);
    c.finish();
    require(l.getSignal(console,Direction.SOUTH)==15 && l.getBlockState(console).getAnalogOutputSignal(l,console)==15,"completion and comparator");
    for(var sourcePos:List.of(dock,console)) {
      var pos=sourcePos.above();
      l.setBlock(pos,MineEquipment.part("display_link","facing","up"),3);
      var be=(com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity)l.getBlockEntity(pos);
      var context=new com.simibubi.create.content.redstone.displayLink.DisplayLinkContext(l,be);
      var stats=new com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats(1,64,null);
      Set<String> lines=new HashSet<>();
      for(var source:com.simibubi.create.api.behaviour.display.DisplaySource.getAll(l,sourcePos)) {
        if(!source.getClass().getName().endsWith("CrawlerDisplay")) continue;
        lines.add(source.provideText(context,stats).getFirst().getString());
      }
      require(lines.size()==(sourcePos.equals(console)?6:5) && lines.contains("Freight offline")==sourcePos.equals(console) && lines.contains("Wear off") && lines.contains("Complete") && lines.contains("8/8 m")
          && lines.stream().anyMatch(text->text.startsWith("5 items / "))
          && lines.stream().anyMatch(text->text.endsWith("items/min")),"Display Link text "+lines);
      l.removeBlock(pos,false);
    }
    var measured=c.send(StationPackets.Action.MINE).service().getCompound("Ops").getCompound("Totals");
    require(measured.getLong("Ore")>=5 && measured.getLong("Items")>=5,"XL8 actual yield "+measured);
    require(m.items()==5 && l.getBlockState(ore.east(4)).is(Blocks.IRON_ORE) && l.isEmptyBlock(ore.east(3)),"bounded vein "+m.items());
    var cargo=l.getCapability(Capabilities.ItemHandler.BLOCK,dock,Direction.DOWN);
    var first=cargo.extractItem(0,64,false);
    var second=cargo.extractItem(1,64,false);
    require(first.is(Items.DIAMOND_ORE) && second.is(Items.IRON_ORE),"silk "+first+" "+second);
    m.control(p,Action.REMOVE_SILK);
    c.kit(CrawlerRack.Module.FORTUNE,true);
    c.kit(CrawlerRack.Module.CRUSHER,true);
    c.kit(CrawlerRack.Module.SILK,false);
    for(int z=1;z<=8;z++) l.setBlock(tip.south(z).above(),Blocks.IRON_ORE.defaultBlockState(),18);
    for(int i=0;i<2;i++)c.send(StationPackets.Action.INPUT);
    c.pulse();
    require(!m.ready(),"second start");
    c.finish();
    for(int i=0;i<4;i++)station.run();
    require(m.ready() && m.completed(),"held start retriggered");
    int crushed=0;
    for(int i=0;i<cargo.getSlots();i++) {
      var stack=cargo.getStackInSlot(i);
      require(!stack.is(Items.RAW_IRON),"unprocessed ore "+stack);
      if(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("crushed_raw_iron"))
        crushed+=stack.getCount();
    }
    require(crushed>=8,"Create crushing "+crushed);
    c.pulse();
    tick.run();
    c.send(StationPackets.Action.INPUT); c.send(StationPackets.Action.INPUT);
    c.pulse();
    require(m.phase()==CrawlerMotor.Phase.RETURN,"recall");
    for(int i=0;i<16;i++) {tick.run();station.run();}
    require(m.ready() && !m.completed() && l.getSignal(console,Direction.SOUTH)==0,"recall must not report completion");
    var tags=l.getBlockEntity(console).saveWithoutMetadata(l.registryAccess());
    require(tags.getString("Input").equals("RECALL") && tags.getUUID("Machine").equals(m.machine()),"saved binding");
    var care=m.service();
    require(!care.enabled() && care.minimum()==100,"disabled wear must preserve condition");
    var port=l.getCapability(Capabilities.ItemHandler.BLOCK,dock,Direction.UP);
    var teeth=new ItemStack(CrawlerService.Part.TEETH.item(),2);
    require(!port.insertItem(1,teeth,true).isEmpty() && port.insertItem(0,teeth,true).isEmpty()
        && care.count(0)==0,"simulated parts input");
    require(port.insertItem(0,teeth,false).isEmpty() && care.count(0)==2 &&
        port.extractItem(0,1,false).isEmpty(),"dedicated top bins");
    var field=CrawlerService.class.getDeclaredField("RATE");
    field.setAccessible(true);
    var rate=(net.neoforged.neoforge.common.ModConfigSpec.IntValue)field.get(null);
    int before=rate.get();
    try {
      rate.set(10);
      tick.run();
      var cut=CrawlerService.class.getDeclaredMethod("cut");
      cut.setAccessible(true);
      for(int i=0;i<310;i++)cut.invoke(care);
      require(care.health(0)==23 && care.health(2)==49,"tooth and fluid usage "+care.minimum());
      tick.run();
      require(care.busy(),"auto service");
      require(m.control(p,Action.START).contains("Servicing"),"repair start interlock");
      for(int i=0;i<12;i++)tick.run();
      require(m.ready() && care.busy() && care.count(0)==2,"service lock");
      var saved=m.saveWithoutMetadata(l.registryAccess());
      var copy=new CrawlerMotor(dock,m.getBlockState());
      copy.loadWithComponents(saved,l.registryAccess());
      require(copy.service().busy() && copy.service().count(0)==2 && copy.service().minimum()==23,"saved service");
      rate.set(0);tick.run();
      require(!care.busy() && care.count(0)==2 && care.minimum()==23,"cancel without charge");
      rate.set(10);tick.run();
      for(int i=0;i<CrawlerService.DURATION;i++) tick.run();
      require(!care.busy() && care.count(0)==1 && care.health(0)==100,"single part consumed");
      c.send(StationPackets.Action.AUTO);
      for(int i=0;i<10;i++)cut.invoke(care);
      var serviceReport=c.send(StationPackets.Action.SERVICE);
      require(care.busy() && !care.automatic() && serviceReport.service().getInt("Repair")==1,"manual service");
      for(int i=0;i<CrawlerService.DURATION;i++)tick.run();
      require(care.count(0)==0 && care.health(0)==100,"manual charge");
      c.send(StationPackets.Action.STRIPES);
      require(care.stripes()==1,"stripe cycle");
      var legacy=m.saveWithoutMetadata(l.registryAccess());
      legacy.remove("XL8Service");
      var old=new CrawlerMotor(dock,m.getBlockState());
      old.loadWithComponents(legacy,l.registryAccess());
      require(old.service().minimum()==100 && old.service().color()==-1 && !old.service().busy(),"legacy XL8 defaults");
      var use=CrawlerService.class.getDeclaredMethod("use",ServerPlayer.class,ItemStack.class);
      use.setAccessible(true);
      use.invoke(care,p,new ItemStack(Items.BLUE_DYE));
      var name=new ItemStack(Items.NAME_TAG);
      name.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("Copper Crown"));
      use.invoke(care,p,name);
      copy.loadWithComponents(m.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
      require(copy.service().company().equals("Copper Crown") && copy.service().color()!=-1
          && copy.service().stripes()==1 && copy.service().number().equals(care.number()),"livery reload");
      use.invoke(care,p,new ItemStack(Items.YELLOW_DYE));
      require(care.color()==-1,"factory reset");
      l.setBlock(tip.south(3).above(),Blocks.STONE.defaultBlockState(),18);
      m.control(p,Action.START);
      require(!m.ready(),"start after service "+m.reason());
      c.finish();
      require(care.health(0)<100 && care.health(1)<100 && care.health(3)<100,"actual job wear");
      int contents=m.items();
      for(int i=4;i<port.getSlots();i++) port.extractItem(i,64,false);
      require(contents>0 && m.items()==0,"top port extraction");
      System.out.println("PROBE PASS legacy XL8, livery reload, reset, real job wear, top cargo extraction");
      System.out.println("PROBE PASS XL8 wear, parts port, service lock, interruption, persistence, auto and manual repairs, stripes");
    } finally { rate.set(before); tick.run(); }
    var orders=CrawlerJobs.class.getDeclaredMethod("order",ServerPlayer.class,CrawlerJobs.Action.class,
        int.class,int.class,byte[].class,BlockPos.class,BlockPos.class);
    orders.setAccessible(true);
    var jobs=m.jobs();
    var spec=new CrawlerRoute.Spec(false,false,false,0,0,0,List.of(new CrawlerRoute.Leg(0,8,0)));
    var block=tip.south(3).above();
    class Planner {
      String send(CrawlerJobs.Action op,int rev,byte[] data,BlockPos pos) throws Exception {
        return (String)orders.invoke(jobs,p,op,0,rev,data,pos,pos);
      }
      void ok(CrawlerJobs.Action op) throws Exception {
        String error=send(op,jobs.revision(),spec.encode(),block);
        require(error.isEmpty(),op+" "+error);
      }
      void drain() {
        for(int i=4;i<port.getSlots();i++) port.extractItem(i,64,false);
      }
    }
    var planner=new Planner();
    require(!planner.send(CrawlerJobs.Action.ADD,0,new byte[2],block).isEmpty(),"short packet");
    require(!planner.send(CrawlerJobs.Action.PROTECT,0,spec.encode(),tip.east(161)).isEmpty(),"zone reach");
    planner.ok(CrawlerJobs.Action.SAVE);
    planner.ok(CrawlerJobs.Action.PROTECT);
    require(!planner.send(CrawlerJobs.Action.UNDO,0,spec.encode(),block).isEmpty(),"stale undo");
    l.setBlock(block,Blocks.STONE.defaultBlockState(),18);
    var r=new CrawlerRoute(tip,m.facing(),false,spec);
    require(m.dispatch(p,r).contains("Protected") && m.ready(),"protected route");
    require(m.control(p,Action.START).contains("Protected") && m.ready() && l.getBlockState(block).is(Blocks.STONE),"protected straight");
    var copy=new CrawlerMotor(dock,m.getBlockState());
    copy.loadWithComponents(m.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
    require(copy.jobs().templates().getFirst().equals(spec) && copy.jobs().zones().getFirst().contains(block.below(80)),"zone persistence");
    planner.ok(CrawlerJobs.Action.UNDO);
    planner.ok(CrawlerJobs.Action.GUARD);
    planner.ok(CrawlerJobs.Action.ADD);
    planner.ok(CrawlerJobs.Action.ADD);
    require(jobs.queue().size()==2 && jobs.queue().getFirst().seconds()>0,"queue estimate");
    l.setBlock(block,Blocks.BARREL.defaultBlockState(),18);
    planner.ok(CrawlerJobs.Action.RUN);
    copy.loadWithComponents(m.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
    require(!copy.jobs().armed() && copy.jobs().guard() && copy.jobs().queue().size()==2,"safe queue reload");
    tick.run();
    require(!jobs.armed() && m.ready() && jobs.queue().size()==2 && l.getBlockState(block).is(Blocks.BARREL),
        "revalidate before launch "+jobs.status());
    l.setBlock(block,Blocks.STONE.defaultBlockState(),18);
    planner.ok(CrawlerJobs.Action.RUN);
    tick.run();
    require(!m.ready() && jobs.queue().size()==1,"first launch "+jobs.status());
    c.finish();
    for(int i=0;i<5;i++) tick.run();
    require(m.items()>0 && m.ready() && jobs.armed() && jobs.queue().size()==1,"wait for cargo "+jobs.status());
    planner.drain();
    tick.run();
    require(!m.ready() && jobs.queue().isEmpty(),"second launch "+jobs.status());
    c.finish();
    tick.run();
    require(!jobs.armed() && jobs.status().equals("Queue complete"),"queue completion "+jobs.status());
    planner.ok(CrawlerJobs.Action.ADD);
    planner.ok(CrawlerJobs.Action.RUN);
    planner.ok(CrawlerJobs.Action.HOLD);
    tick.run();
    require(!jobs.armed() && m.ready() && jobs.queue().size()==1,"queue hold");
    planner.ok(CrawlerJobs.Action.REMOVE);
    planner.ok(CrawlerJobs.Action.DELETE);
    require(jobs.queue().isEmpty() && jobs.templates().isEmpty(),"planner delete");
    // A corner sweeps beyond the normal lane. A side stroke and a lined wall also leave the lane.
    var corner=tip.south(14).east(5);
    var turn=new CrawlerRoute.Spec(false,false,false,0,0,0,List.of(new CrawlerRoute.Leg(0,16,0),new CrawlerRoute.Leg(-1,16,0)));
    var side=tip.south(3).east(3).above(2);
    var shell=new CrawlerRoute.Spec(false,false,false,1,0,0,spec.legs());
    var bore=new CrawlerRoute.Spec(false,false,false,0,0,0,spec.legs(),new OreSurvey.Policy(4,16,0,false));
    for(int x=-6;x<=20;x++) for(int z=9;z<=22;z++)
      l.setBlock(tip.offset(x,-1,z),Blocks.STONE.defaultBlockState(),18);
    require(planner.send(CrawlerJobs.Action.PROTECT,jobs.revision(),spec.encode(),corner).isEmpty(),"mark corner");
    require(m.dispatch(p,new CrawlerRoute(tip,m.facing(),false,turn)).contains("Protected"),"corner sweep guard "+m.reason());
    planner.ok(CrawlerJobs.Action.UNDO);
    require(planner.send(CrawlerJobs.Action.PROTECT,jobs.revision(),spec.encode(),side).isEmpty(),"mark side");
    require(m.dispatch(p,new CrawlerRoute(tip,m.facing(),false,shell)).contains("Protected"),"wall guard "+m.reason());
    l.setBlock(side,Blocks.DIAMOND_ORE.defaultBlockState(),18);
    require(m.dispatch(p,new CrawlerRoute(tip,m.facing(),false,bore)).contains("Protected"),"side bore guard "+m.reason());
    planner.ok(CrawlerJobs.Action.UNDO);
    l.removeBlock(side,false);
    require(m.dispatch(p,r).isEmpty(),"dynamic obstacle start");
    l.setBlock(block,Blocks.BARREL.defaultBlockState(),18);
    for(int i=0;i<160 && !m.paused();i++) tick.run();
    require(m.paused() && m.reason().contains("Protected") && l.getBlockState(block).is(Blocks.BARREL),"late equipment guard "+m.reason());
    m.control(p,Action.RECALL);
    for(int i=0;i<100 && !m.ready();i++) tick.run();
    require(m.ready(),"return after late equipment");
    System.out.println("PROBE PASS corner sweep, wall, side bore and equipment inserted after launch");
    System.out.println("PROBE PASS XL8 zones, templates, auto guard, replay rejection, reload, FIFO, cargo wait, hold");
    var geo=console.west(2).north(3);
    l.setBlock(geo,CrawlerDock.GEO.get().defaultBlockState().setValue(CrawlerDock.HORIZONTAL_FACING,Direction.SOUTH),3);
    var sensor=(GeologicalStation.Scanner)l.getBlockEntity(geo);
    var start=GeologicalStation.Scanner.class.getDeclaredMethod("start",ServerPlayer.class,CrawlerMotor.class);
    start.setAccessible(true);
    require(start.invoke(sensor,p,m).toString().contains("rotation"),"survey needs power");
    l.setBlock(geo.north(),MineEquipment.part("creative_motor","facing","south"),3);
    var power=(com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)l.getBlockEntity(geo.north());
    var crank=MineProbe.machine(l,geo.north());
    var probe=MineProbe.machine(l,geo);
    crank.run();power.generatedSpeed.setValue(256);power.updateGeneratedRotation();
    for(int i=0;i<8;i++){crank.run();probe.run();}
    var sample=geo.below(5);
    l.setBlock(sample,Blocks.DIAMOND_ORE.defaultBlockState(),18);
    l.setBlock(sample.west(),Blocks.LAVA.defaultBlockState(),18);
    l.setBlock(sample.east(),Blocks.WATER.defaultBlockState(),18);
    var result=start.invoke(sensor,p,m).toString();
    require(result.contains("started") && sensor.scanning(),"survey start "+result);
    var live=sensor.getUpdateTag(l.registryAccess());
    require(live.getBoolean("Scanning") && !live.contains("SurveyCells"),"survey activity packet");
    var chartField=CrawlerMotor.class.getDeclaredField("chart");chartField.setAccessible(true);
    for(int i=0;i<24;i++) probe.run();
    require(sensor.scanning() && chartField.get(m)==null,"partial chart exposed");
    probe.run();
    copy.loadWithComponents(m.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
    var chart=(GeologicalStation.Chart)chartField.get(copy);
    require(!sensor.scanning() && !sensor.getUpdateTag(l.registryAccess()).getBoolean("Scanning"),"scanner idle after completion");
    require(chart!=null && chart.at(sample)==GeologicalStation.ORE+1 && chart.at(sample.west())==GeologicalStation.LAVA
        && chart.at(sample.east())==GeologicalStation.WATER && chart.at(geo.above(3))==GeologicalStation.AIR
        && chart.at(geo.above(9))==GeologicalStation.UNKNOWN,"survey chart");
    System.out.println("PROBE PASS powered geological scan, layers, water, lava, diamond, atomic chart and reload");
    planner.drain();
    planner.ok(CrawlerJobs.Action.SAVE);
    var other=dock.east(24);
    for(int x=16;x<=39;x++) for(int z=-12;z<=30;z++) {
      var pos=tip.offset(x,-1,z);
      l.getChunkAt(pos);
      l.setBlock(pos,Blocks.STONE.defaultBlockState(),18);
    }
    l.setBlock(other,l.getBlockState(dock),3);
    var peer=(CrawlerMotor)l.getBlockEntity(other);
    install.invoke(peer,p,new ItemStack(CrawlerDock.KIT.get()));
    l.setBlock(other.west(),MineEquipment.part("creative_motor","facing","east"),3);
    var motor2=(com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)l.getBlockEntity(other.west());
    var drive2=MineProbe.machine(l,other.west());
    var tick2=MineProbe.machine(l,other);
    drive2.run(); motor2.generatedSpeed.setValue(256);motor2.updateGeneratedRotation();
    for(int i=0;i<6;i++){drive2.run(); tick2.run();}
    var initialBoard=c.send(StationPackets.Action.READ).service().getInt("DispatchVersion");
    require(c.fleet(m,FleetDispatch.Op.JOIN).getBoolean("Joined"),"join primary");
    c.send(StationPackets.Action.READ);
    var replay=new StationPackets.Request(console,m.machine(),StationPackets.Action.DISPATCH,FleetDispatch.Op.JOIN,0,initialBoard,jobs.revision());
    require(((StationPackets.Report)action.invoke(null,p,replay)).service().getBoolean("Joined"),"replayed join");
    System.out.println("PROBE PASS stale fleet command ignored");
    require(c.fleet(peer,FleetDispatch.Op.JOIN).getInt("Members")==2,"join peer");
    c.fleet(m,FleetDispatch.Op.POOL);
    c.fleet(m,FleetDispatch.Op.POOL);
    c.fleet(m,FleetDispatch.Op.RUN);
    var savedBoard=l.getBlockEntity(console).saveWithoutMetadata(l.registryAccess());
    l.getBlockEntity(console).loadWithComponents(savedBoard,l.registryAccess());
    var board=c.send(StationPackets.Action.READ).service();
    require(!board.getBoolean("Batch") && board.getInt("Pending")==2 && board.getInt("Members")==2,"board reload");
    l.setBlock(block,Blocks.STONE.defaultBlockState(),18);
    c.fleet(m,FleetDispatch.Op.RUN);
    station.run();
    require(!m.ready() && peer.ready(),"fleet start "+c.send(StationPackets.Action.READ).service());
    c.finish();
    for(int i=0;i<15;i++) station.run();
    require(m.items()>0 && peer.ready(),"wait for cargo");
    planner.drain();
    for(int i=0;i<15;i++) station.run();
    require(!peer.ready(),"round robin "+c.send(StationPackets.Action.READ).service());
    for(int i=0;i<600 && !peer.ready();i++)tick2.run();
    require(peer.completed(),"peer finish "+peer.reason());
    for(int i=0;i<15;i++) station.run();
    require(!c.fleet(m,FleetDispatch.Op.MODE).getBoolean("Shared"),"parallel");
    c.fleet(m,FleetDispatch.Op.ASSIGN);
    c.fleet(m,FleetDispatch.Op.POOL);
    c.fleet(m,FleetDispatch.Op.RUN);
    for(int i=0;i<15;i++) station.run();
    require(!peer.ready() && !m.ready(),"parallel launch "+c.send(StationPackets.Action.READ).service());
    var thirdDock=dock.west(24);
    for(int x=-32;x<=-16;x++) for(int z=-12;z<=10;z++) {
      var pos=tip.offset(x,-1,z);
      l.getChunkAt(pos);
      l.setBlock(pos,Blocks.STONE.defaultBlockState(),18);
    }
    l.setBlock(thirdDock,l.getBlockState(dock),3);
    var third=(CrawlerMotor)l.getBlockEntity(thirdDock);
    install.invoke(third,p,new ItemStack(CrawlerDock.KIT.get()));
    l.setBlock(thirdDock.west(),MineEquipment.part("creative_motor","facing","east"),3);
    var power3=(com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)l.getBlockEntity(thirdDock.west());
    var drive3=MineProbe.machine(l,thirdDock.west());
    var tick3=MineProbe.machine(l,thirdDock);
    drive3.run();power3.generatedSpeed.setValue(256);power3.updateGeneratedRotation();
    for(int i=0;i<6;i++){drive3.run();tick3.run();}
    require(third.dispatch(p,new CrawlerRoute(third.tip(),third.facing(),false,spec)).isEmpty(),"independent run");
    var panelBase=console.south(2);
    for(int x=-2;x<=2;x++) for(int y=1;y<=3;y++)
      l.setBlock(panelBase.offset(x,y,0),Blocks.BLACK_CONCRETE.defaultBlockState(),18);
    var stopButton=console.east().above();
    l.setBlock(stopButton.below(),Blocks.RED_CONCRETE.defaultBlockState(),18);
    for(int i=0;i<12;i++) station.run();
    var desk=(MiningStation.Console)l.getBlockEntity(console);
    var publicData=desk.getUpdateTag(l.registryAccess());
    require(desk.wall().getInt("Size")==2 && desk.wall().getBoolean("Run") && !publicData.contains("Dispatch")
        && !publicData.contains("Operator") && !publicData.toString().contains(RoomPanel.id(third.machine())),"room data "+publicData);
    var control=Blocks.STONE_BUTTON.defaultBlockState()
        .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE,
            net.minecraft.world.level.block.state.properties.AttachFace.FLOOR);
    l.setBlock(stopButton,control.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED,true),18);
    station.run();
    require(m.paused() && peer.paused() && !third.paused() && !desk.wall().getBoolean("Run"),"desk stop");
    l.setBlock(stopButton,control,18);
    for(int i=0;i<12;i++) station.run();
    require(m.paused() && peer.paused() && !third.paused(),"button release");
    m.control(p,Action.RESUME);peer.control(p,Action.RESUME);
    var stopping=c.fleet(m,FleetDispatch.Op.STOP);
    require(m.paused() && peer.paused() && !third.paused() && stopping.getString("DispatchStatus").contains("2/2"),"screen stop");
    m.control(p,Action.RESUME);peer.control(p,Action.RESUME);
    l.removeBlock(panelBase.above(),false);
    for(int i=0;i<12;i++) station.run();
    require(desk.wall().isEmpty(),"panel remains after wall removal");
    for(int x=-2;x<=2;x++) for(int y=1;y<=3;y++)l.removeBlock(panelBase.offset(x,y,0),false);
    l.removeBlock(stopButton,false);l.removeBlock(stopButton.below(),false);
    for(int i=0;i<600 && !third.ready();i++)tick3.run();
    require(third.completed(),"unrelated trip");
    l.removeBlock(thirdDock,false);
    System.out.println("PROBE PASS public wall, button, persistent stop on release, screen stop and third dock isolation");
    c.fleet(m,FleetDispatch.Op.HOLD);
    c.finish();
    for(int i=0;i<600 && !peer.ready();i++)tick2.run();
    require(peer.completed(),"peer parallel");
    c.fleet(m,FleetDispatch.Op.RESET);
    var cross=new CrawlerRoute.Spec(false,false,false,0,0,0,List.of(new CrawlerRoute.Leg(0,16,0),new CrawlerRoute.Leg(-1,24,0)));
    var straight=new CrawlerRoute.Spec(false,false,false,0,0,0,List.of(new CrawlerRoute.Leg(0,24,0)));
    var crossStart=m.dispatch(p,new CrawlerRoute(tip,m.facing(),false,cross));
    require(crossStart.isEmpty(),"crossing "+crossStart);
    var denied=peer.dispatch(p,new CrawlerRoute(peer.tip(),peer.facing(),false,straight));
    require(denied.contains("Another crawler"),"reserved crossing "+denied);
    m.control(p,Action.RECALL);
    for(int i=0;i<100 && !m.ready();i++)tick.run();
    var railSpec=spec.pattern(CrawlerRoute.Pattern.RAIL,16,2,false);
    var corridor=new CrawlerRoute(peer.tip(),peer.facing(),false,railSpec);
    require(peer.dispatch(p,corridor).contains("track kit"),"missing rail kit");
    var fit=CrawlerMotor.class.getDeclaredMethod("loadPart",ServerPlayer.class,ItemStack.class);
    fit.setAccessible(true);
    fit.invoke(peer,p,new ItemStack(CrawlerRack.Module.TRACK.item()));
    for(var stock:List.of(CrawlerRack.Supply.RAIL,CrawlerRack.Supply.WALK))
      fit.invoke(peer,p,new ItemStack(stock.item(),32));
    var railStart=peer.dispatch(p,corridor);
    require(railStart.isEmpty(),"rail start "+railStart);
    for(int i=0;i<1200 && !peer.ready() && !peer.paused();i++) tick2.run();
    require(peer.completed(),"rail job "+peer.phase()+" "+peer.reason());
    for(int step=1;step<=16;step++) for(int sign:new int[]{-1,1}) {
      var center=peer.tip().south(step);
      require(l.getBlockState(center.east(2*sign)).getBlock() instanceof com.simibubi.create.content.trains.track.ITrackBlock,"rail "+step);
      require(l.getBlockState(center.east(4*sign).below()).is(Blocks.POLISHED_ANDESITE),"walk "+step);
    }
    System.out.println("PROBE PASS rail kit required, 32 Create track blocks and 32 walkway blocks installed");
    l.removeBlock(other,false);
    System.out.println("PROBE PASS two XL8s, hold on reload, shared unloading wait, round robin, parallel dispatch and crossing reservation");
    try(var stream=CrawlerDock.class.getResourceAsStream("/assets/terra_mines/ponder/control_room.nbt")) {
      var template=l.getStructureManager().readStructure(net.minecraft.nbt.NbtIo.readCompressed(stream,net.minecraft.nbt.NbtAccounter.unlimitedHeap()));
      require(template.getSize().equals(new Vec3i(11,7,9)),"room size");
      for(var rot:net.minecraft.world.level.block.Rotation.values()) {
        var origin=tip.west(60).south(rot.ordinal()*32);
        for(int x=-12;x<=12;x+=4)for(int z=-12;z<=12;z+=4)l.getChunkAt(origin.offset(x,0,z));
        require(template.placeInWorld(l,origin,origin,new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings()
            .setRotation(rot),l.random,2),"room template");
        var deskPos=origin.offset(new BlockPos(5,1,2).rotate(rot));
        var placed=(MiningStation.Console)l.getBlockEntity(deskPos);
        var checkDesk=MineProbe.machine(l,deskPos);
        checkDesk.run();
        require(placed!=null && placed.wall().contains("Size"),"rotated display "+rot);
        require(l.getBlockState(deskPos.relative(rot.rotate(Direction.WEST)).above()).is(Blocks.STONE_BUTTON),"rotated stop "+rot);
      }
    }
    System.out.println("PROBE PASS packaged room, console, wall and button placed in four rotations");
    l.removeBlock(console,false);
    l.removeBlock(dock,false);
    System.out.println("PROBE PASS station access, map, Display Link, 4 commands, held signal, fault, done, progress, recall, Silk, bounded vein, Fortune and Create crushing x"+crushed);
  }
}
