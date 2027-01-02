package testmod;

import static testmod.Probe.require;

import terramines.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;

/** Fresh Overworld integration test. Run with Create and again with vanilla rails. */
public final class YardProbe {
  static net.neoforged.neoforge.items.IItemHandler inv(
      ServerLevel l, net.minecraft.core.BlockPos p) {
    var v =
        l.getCapability(
            net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
            p,
            net.minecraft.core.Direction.UP);
    require(v != null, "No inventory " + p + " " + l.getBlockState(p));
    return v;
  }

  static int total(net.neoforged.neoforge.items.IItemHandler v) {
    int count = 0;
    for (int i = 0; i < v.getSlots(); i++) count += v.getStackInSlot(i).getCount();
    return count;
  }

  private static List<net.minecraft.world.entity.Entity> gantries(net.minecraft.world.entity.Entity controller) {
    return controller.level().getEntities(controller, controller.getBoundingBox().inflate(8),
        e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals("create:gantry_contraption"));
  }

  static void tick(net.minecraft.world.entity.Entity controller) {
    for (var gantry : gantries(controller)) {
      gantry.tickCount++;
      gantry.tick();
    }
    controller.tick();
  }

  static void roundTrip(ServerLevel l, MineWorks.Site s, boolean narrow) {
    int f = s.freightSide(), y = s.bottom(), h = s.top(), c = f * 20;
    var start = s.at(c, h + 5, 0);
    int width = narrow ? 2 : 1;
    for (int u = -width; u <= width; u++)
      for (int z = -width; z <= width; z++)
        for (int t = y; t < h + (narrow ? 5 : 10); t++) {
          var pos = s.at(c + u, t, z);
          var state = l.getBlockState(pos);
          require(state.isAir(), "blocked " + pos + state);
        }
    int lip = s.kind() == MineWorks.Kind.COPPER ? 5 : 7;
    for (int a : new int[] {14})
      require(l.getBlockState(s.at(a * f, y + 4, lip + 1)).isAir(), "floating trim");
    for (int a : new int[] {18, 22}) {
      for (int t = 5; t <= 7; t++)
        require(l.getBlockState(s.at(a * f, y + t, 4)).is(Blocks.CHAIN), "lamp hanger");
      require(l.getBlockState(s.at(a * f, y + 8, 4)).isSolid(), "lamp anchor");
    }
    var brake = s.at(15 * f, y + 1, 3);
    var arm = l.getBlockState(brake);
    require(narrow ? arm.toString().contains("create:analog_lever") : arm.is(Blocks.LEVER), "brake " + arm);
    var bin = s.at(16 * f, y + 1, 3);
    if (!narrow) {
      require(l.getBlockState(bin).isAir(), "clear input");
      l.setBlock(bin, Blocks.BARREL.defaultBlockState(), 2);
    }
    var feed = inv(l, bin);
    require(total(feed) == 0, "unwanted ore");
    var ore = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAW_GOLD, 37);
    feed.insertItem(0, ore, false);
    int count = 37;
    if (narrow) {
      for (int x : new int[] {-6, -12}) {
        var bay = inv(l, s.at(x, y, s.kind() == MineWorks.Kind.COPPER ? 5 : 7));
        require(bay.insertItem(0, ore.copy(), false).isEmpty(), "unloader");
        count += 37;
      }
    }
    var car = narrow ? l.getEntitiesOfClass(FreightLift.class,
        new net.minecraft.world.phys.AABB(start).inflate(4)).getFirst() : FreightLift.TYPE.get().create(l);
    if (!narrow) car.park(s);
    if (narrow) {
      require(l.getBlockState(bin).toString().contains("create:item_vault"), "vault intake");
      require(car.guided() && car.parkedBlocks(), "freight drive");
      require(GirderDrive.missing(l, start, s.rotation(), true) == null, "car missing " + GirderDrive.missing(l, start, s.rotation(), true));
      for (int dy = y; dy <= h+9; dy++)
        if (!GirderDrive.supported(l, start, s.rotation(), dy)) {
          for (int x : new int[]{c-3,c+3}) for(int z:new int[]{-2,2})
            System.out.println("PROBE guide " + x + ", " + z + " at " + dy+" "+l.getBlockState(s.at(x,dy,z)));
          throw new AssertionError("ore guide "+dy);
        }
      l.setBlock(brake, Blocks.AIR.defaultBlockState(), 2);
    } else l.setBlock(brake, arm.setValue(LeverBlock.POWERED, true), 2);
    for (int t = 0; t < 70; t++) tick(car);
    require(car.getY() == h + 5 && total(feed) == 37, "brake");
    l.setBlock(brake, arm, 2);
    for (int t = 0; t < 4000 && car.load() == 0; t++) tick(car);
    require(
        car.load() == count && total(feed) == 0 && car.getY() == y,
        "load " + car.load() + " expected " + count + " at " + car.getY());
    if (narrow) {
      require(car.parkedBlocks(), "docked");
      require(total(inv(l,s.at(c,y+1,0))) + total(inv(l,s.at(c-1,y+1,0))) + total(inv(l,s.at(c+1,y+1,0))) >= count, "physical cargo");
      var guide = s.at(c + 3, y+60, -2);
      var old = l.getBlockState(guide);
      l.setBlock(guide, Blocks.AIR.defaultBlockState(), 2);
      for (int t = 0; t < 185; t++) tick(car);
      require(car.getY() < y+56 && car.getY() > y+43 && car.load() == count, "failed guide brake " + car.getY());
      l.setBlock(guide, old, 2);
    }
    // The entire shaft can be shorter than the old fixed 131-block test offset.
    var barrier = s.at(c, y + Math.min(131, (h + 5 - y) / 2), 0);
    l.setBlock(barrier, Blocks.STONE.defaultBlockState(), 2);
    for (int t = 0; t < 200; t++) tick(car);
    require(car.getY() > barrier.getY() - 8 && car.getY() < barrier.getY() - 4 && car.load() == count, "obstructed shaft at " + car.getY() + " cargo " + car.load());
    l.setBlock(barrier, Blocks.AIR.defaultBlockState(), 2);
    var saved = car.saveWithoutId(new net.minecraft.nbt.CompoundTag());
    if (narrow) {
      require(car.gantry() && !saved.contains("Cargo"), "double saved cargo");
      var gantry = gantries(car).getFirst();
      var mounted = gantry.saveWithoutId(new net.minecraft.nbt.CompoundTag());
      gantry.load(mounted);
    }
    var other = narrow ? car : FreightLift.TYPE.get().create(l);
    other.load(saved);
    require(other.load() == count && other.getY() == car.getY() && other.getY() > y, "resume");
    var targets = new ArrayList<net.minecraft.core.BlockPos>();
    for (int lane : new int[] {-8, -2, 4}) {
      var p = s.at(lane * f, h + (narrow ? 5 : 2), 11);
      if (narrow) require(total(inv(l, p)) == 0, "pre-filled platform");
      else require(l.getBlockState(p).isAir(), "clear platform");
      targets.add(p);
      l.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
    }
    for (int t = 0; t < 4000; t++) tick(other);
    require(other.load() == count && other.getY() == h + 5, "back pressure");
    var core = targets.getFirst();

    l.setBlock(core, Blocks.BARREL.defaultBlockState(), 2);
    for (int t = 0; t < 80; t++) tick(other);
    require(other.load() == 0 && total(inv(l, core)) == count, "delivery");
    System.out.println(
        "PROBE PASS freight "
            + s.kind()
            + " "
            + count
            + " items • brake, dispatch, reload, blocked vaults, delivery");
  }

  static void border(ServerLevel level, MineWorks.Site site, int center, int floor, boolean sealed) {
    var stripe = BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse(
        "railways:yellow_hazard_stripes_diagonal_on_black"));
    var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
    for (int x=-4; x<=4; x++) for (int z=-4; z<=4; z++) {
      var at=site.at(center+x,floor-1,z);
      var state=level.getBlockState(at);
      if (Math.max(Math.abs(x),Math.abs(z))==4) {
        if(stripe.isPresent()) {
          require(state.is(stripe.get()),"missing hazard stripe "+at+" "+state);
          require(state.getValue(facing)==site.rotation().rotate(net.minecraft.core.Direction.SOUTH),
              "stripe orientation "+at+" "+state);
        } else require(state.is(LiftBarrier.STRIPES.get()),"missing fallback stripe "+at);
      } else require(stripe.isEmpty() || !state.is(stripe.get()),"stripe inside sill "+at);
    }
    if (!sealed) {
      for(int x=-2;x<=2;x++) for(int h=0;h<=3;h++)
        require(!level.getBlockState(site.at(center+x,floor+h,4)).is(LiftBarrier.BASE.get()),"automatic gate");
      if(center==0 && floor==site.top())for(int x=-2;x<=2;x++)
        require(level.getBlockState(site.at(x,floor-1,5)).is(stripe.orElse(LiftBarrier.STRIPES.get())),"entrance stripe");
      require(level.getBlockState(site.at(center,floor-1,3)).is(MineEquipment.part("elevator_contact").getBlock()),
          "missing floor contact");
      require(level.getBlockState(site.at(center+1,floor,3)).is(Blocks.STONE_BUTTON),"missing call button");
    }
  }

  static void restore(ServerLevel level, MineWorks.Site s) {
    var pos=s.bench();
    var state=level.getBlockState(pos);
    require(level.getBlockEntity(pos) instanceof RestorationBench.Ledger,"no ledger");
    var book=(RestorationBench.Ledger)level.getBlockEntity(pos);
    var menu=new RestorationBench.Menu(1,book,s);
    if (menu.stage()==RestorationBench.stages()) return;
    var notice=s.at(-3,s.top()+1,7);
    var sign=(net.minecraft.world.level.block.entity.SignBlockEntity)level.getBlockEntity(notice);
    require(sign!=null && sign.getFrontText().getMessage(0,false).getString().equals("RESTORATION"),"missing notice");
    boolean edited=s.rotation()==Rotation.CLOCKWISE_90;
    if(edited) sign.setText(sign.getBackText().setMessage(0,net.minecraft.network.chat.Component.literal("Keep me")),false);
    for(int x=-3;x<=3;x++) {
      boolean end=Math.abs(x)==3;
      var beam=level.getBlockState(s.at(x,s.top()+4,6));
      var expected=MineEquipment.stock("metal_girder",Blocks.POLISHED_DEEPSLATE,
          s.swapsAxes()?"z":"x","true","bottom",String.valueOf(end),"top",String.valueOf(end));
      require(beam==expected,"entrance span "+x+" "+beam+" expected "+expected);
      for(int t=0;t<4;t++){
        var block=level.getBlockState(s.at(x,s.top()+t,6));
        if(!end) require(block.isAir(),"entrance obstruction "+block);
        else if(t>=2) require(block==MineEquipment.stock("metal_girder",Blocks.POLISHED_DEEPSLATE),"post "+block);
      }
    }
    var profile=new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Builder");
    var player=new net.minecraft.server.level.ServerPlayer(level.getServer(),level,profile,
        net.minecraft.server.level.ClientInformation.createDefault());
    player.connection=new Probe.TestPlayer(level,profile).connection;
    player.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+2);
    require(!MineLift.panel(level,s,s.top()),"unsealed starter");
    for(int c:new int[]{0,s.freightCenter()})
      for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)
        require(!level.getBlockState(s.at(c+x,s.top()-1,z)).isAir(),"opening in seal");
    if (Math.abs(s.freightCenter())==18)
      for (int c:new int[]{0,s.freightCenter()}) border(level,s,c,s.top(),true);
    var inventory=player.getInventory().items;
    for(int stage=0;stage<RestorationBench.stages();stage++){
      if(stage==5 && s.kind()==MineWorks.Kind.PINE) {
        // Simulate a mine whose bench disappeared at the end of the old train stage.
        level.removeBlock(pos,false);
        var survey=s.surveyBench();
        player.moveTo(survey.south().getCenter());
        player.setShiftKeyDown(true);
        inventory.set(0,net.minecraft.world.item.ItemStack.EMPTY);
        var hit=new net.minecraft.world.phys.BlockHitResult(survey.getCenter(),net.minecraft.core.Direction.UP,survey,false);
        level.setBlock(pos,Blocks.BARREL.defaultBlockState(),2);
        level.getBlockState(survey).useWithoutItem(level,player,hit);
        require(level.getBlockState(pos).is(Blocks.BARREL),"retrofit replaced storage");
        level.removeBlock(pos,false);
        level.getBlockState(survey).useWithoutItem(level,player,hit);
        player.setShiftKeyDown(false);
        player.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+2);
        require(level.getBlockEntity(pos) instanceof RestorationBench.Ledger,"missing retrofit bench");
        book=(RestorationBench.Ledger)level.getBlockEntity(pos);
        menu=new RestorationBench.Menu(1,book,s);
        require(menu.stage()==5,"retrofit repeated older stages");
        System.out.println("PROBE PASS reopen room upgrades");
      }
      require(menu.stillValid(player) && level.getBlockEntity(notice)==sign,"early cleanup");
      require(menu.stage()==stage && !menu.clickMenuButton(player,stage*2+1),"unpaid unlock");
      require(!menu.clickMenuButton(player,(stage+1)*2),"skip stage");
      if(stage<4)require(!level.getBlockState(s.at(0,s.top(),15)).is(MineTrack.surface().east().getBlock()),"early track");
      if(stage<3)require(!level.getBlockState(s.surveyBench()).is(SurveyBench.BLOCK.get()),"early planner");
      var bill=RestorationBench.bill(stage);
      inventory.set(0,new net.minecraft.world.item.ItemStack(bill.getFirst().item(),7));
      require(menu.clickMenuButton(player,stage*2) && menu.paid(0)==7,"batch "+stage);
      var tag=book.saveWithoutMetadata(level.registryAccess());
      book.loadWithComponents(tag,level.registryAccess());
      var second=new RestorationBench.Menu(2,book,s);
      require(second.paid(0)==7,"paid after reload");
      for(int batch=0;batch<4 && menu.status()!=1;batch++){
        int i=0;
        for(var cost:bill) {
          require(cost.item()!=net.minecraft.world.item.Items.AIR,"missing ingredient "+cost);
          inventory.set(i++,new net.minecraft.world.item.ItemStack(cost.item(),64));
        }
        require(menu.clickMenuButton(player,stage*2),"deposit");
      }
      require(menu.clickMenuButton(player,stage*2+1),"build "+stage);
      require(!second.clickMenuButton(player,stage*2+1),"duplicate build");
      var desk=stage==5?s.at(-13*s.freightSide(),s.top()+4,7):s.at(9*s.freightSide(),s.bottom(),0);
      if(stage>=5){
        require(level.getBlockState(desk).isAir(),"reserved footprint "+desk);
        level.setBlock(desk,Blocks.BARREL.defaultBlockState(),2);
        state.tick(level,pos,level.random);
        menu.broadcastChanges();
        require(menu.blocked() && menu.status()==1 && level.getBlockState(desk).is(Blocks.BARREL)
            && menu.obstructionHint().equals(desk.toShortString()),"blocked room "+stage+" "+menu.obstructionHint()+" expected "+desk+" got "+s);
        level.removeBlock(desk,false);
        require(menu.clickMenuButton(player,stage*2+1),"retry room");
      }
      if(stage==3){
        var rail=s.at(0,s.top(),15);
        var before=level.getBlockState(rail);
        level.setBlock(rail,Blocks.BARREL.defaultBlockState(),2);
        state.tick(level,pos,level.random);
        menu.broadcastChanges();
        require(menu.blocked() && menu.status()==1 && level.getBlockState(rail).is(Blocks.BARREL),"keep payment and container");
        level.setBlock(rail,before,2);
        require(menu.clickMenuButton(player,stage*2+1),"retry");
      }
      for(int i=0;i<400 && menu.stage()==stage;i++){
        state.tick(level,pos,level.random);
        if(i==2)book.loadWithComponents(book.saveWithoutMetadata(level.registryAccess()),level.registryAccess());
        menu.broadcastChanges();
      }
      require(menu.stage()==stage+1,"failed stage "+stage+" status "+menu.status()+" "+menu.progress());
      if(stage==5) {
        for(int u=19;u<=20;u++) for(int n=0;n<4;n++) {
          var stair=s.at(-u*s.freightSide(),s.top()+n,11-n);
          var block=level.getBlockState(stair);
          require(block.is(Blocks.DEEPSLATE_BRICK_STAIRS) && block.getValue(StairBlock.FACING)==s.rotation().rotate(net.minecraft.core.Direction.NORTH),"station stairs "+stair);
          require(level.isEmptyBlock(stair.above()) && level.isEmptyBlock(stair.above(2)),"stair headroom");
        }
        require(level.getBlockState(s.at(-18*s.freightSide(),s.top()+1,11)).is(MineEquipment.part("track_signal").getBlock()),"signal overwritten");
      }
      if(stage>=5) {
        var front=s.rotation().rotate(net.minecraft.core.Direction.SOUTH);
        require(level.getBlockEntity(desk) instanceof terramines.MiningStation.Console
            && level.getBlockState(desk).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)==front,
            "control station "+desk);
        var stop=desk.relative(front.getClockWise());
        require(level.getBlockState(stop).is(Blocks.RED_CONCRETE) && level.getBlockState(stop.above()).is(Blocks.STONE_BUTTON),"hard stop");
        for(int u=-2;u<=2;u++)for(int y=1;y<=3;y++)
          require(level.getBlockState(desk.relative(front,-2).relative(front.getClockWise(),u).above(y)).is(Blocks.BLACK_CONCRETE),"missing panel");
        require(level.getBlockEntity(desk.relative(front,5).above(3)) instanceof net.minecraft.world.level.block.entity.SignBlockEntity,"room sign");
      }
      require(!second.clickMenuButton(player,stage*2),"stale menu");
      System.out.println("PROBE restored "+s.kind()+" "+stage);
    }
    require(!menu.stillValid(player) && level.getBlockState(pos).isAir(),"completed bench still active");
    require(edited ? level.getBlockEntity(notice)==sign : level.getBlockState(notice).isAir(),"notice cleanup "+notice);
    if(edited){
      // Simulate loading a completed ledger saved by a previous version.
      level.setBlock(pos,state,2);
      var old=(RestorationBench.Ledger)level.getBlockEntity(pos);
      old.loadWithComponents(book.saveWithoutMetadata(level.registryAccess()),level.registryAccess());
      old.onLoad();
      state.tick(level,pos,level.random);
      require(level.getBlockState(pos).isAir() && level.getBlockEntity(notice)==sign,"old ledger cleanup");
    }
    require(level.getBlockState(s.surveyBench()).is(SurveyBench.BLOCK.get()),"planner");
    require(!level.getBlockState(s.at(4,s.bottom(),5)).is(SurveyBench.BLOCK.get()),"duplicate bench");
    int x=s.ladderX();
    for(int y=s.bottom();y<s.top()-1;y++){
      var rung=s.at(x,y,-10);
      var block=level.getBlockState(rung);
      require((block.is(Blocks.LADDER) || block.toString().contains("brass_ladder"))
          && block.canSurvive(level,rung), "ladder gap "+rung+" "+block);
    }
    var hatch=level.getBlockState(s.at(x,s.top()-1,-10));
    require(hatch.getBlock() instanceof TrapDoorBlock && !hatch.getValue(TrapDoorBlock.OPEN), "ladder hatch "+hatch);
    var access=s.at(x,s.top()-1,-10);
    player.moveTo(s.at(x,s.top(),-9).getCenter());
    for (boolean open : new boolean[]{true,false}) {
      level.getBlockState(access).useWithoutItem(level,player,
          new net.minecraft.world.phys.BlockHitResult(access.getCenter(),net.minecraft.core.Direction.UP,access,false));
      require(level.getBlockState(access).getValue(TrapDoorBlock.OPEN)==open,"service hatch toggle");
    }
    var bench=s.surveyBench();
    player.moveTo(s.at(9*s.freightSide(),s.bottom(),-4).getCenter());
    level.getBlockState(bench).useWithoutItem(level,player,
        new net.minecraft.world.phys.BlockHitResult(bench.getCenter(),net.minecraft.core.Direction.UP,bench,false));
    require(player.containerMenu instanceof SurveyMenu,"relocated survey bench");
    if(RestorationBench.stages()>5){
      player.closeContainer();
      player.setShiftKeyDown(true);
      inventory.set(0,net.minecraft.world.item.ItemStack.EMPTY);
      level.getBlockState(bench).useWithoutItem(level,player,
          new net.minecraft.world.phys.BlockHitResult(bench.getCenter(),net.minecraft.core.Direction.UP,bench,false));
      require(level.getBlockState(pos).isAir(),"duplicate room upgrades");
      player.setShiftKeyDown(false);
    }
    player.closeContainer();
    for (int z=-9;z<=-5;z++) {
      require(level.getBlockState(s.at(x,s.bottom()-1,z)).isSolid(),"passage floor");
      for(int t=0;t<2;t++)
        require(level.getBlockState(s.at(x,s.bottom()+t,z)).isAir(),"ladder exit "+s+" "+z);
    }
    for (int z=-10;z<=-9;z++)
      for (int t=0;t<2;t++) {
        var st=level.getBlockState(s.at(x,s.top()+t,z));
        require(st.isAir() || st.is(Blocks.SNOW),"rear access "+st);
      }

  }

  public static void run(ServerLevel l) {
    var tab =
        BuiltInRegistries.CREATIVE_MODE_TAB
            .getOptional(net.minecraft.resources.ResourceLocation.parse("terra_mines:mines"))
            .orElseThrow();
    tab.buildContents(
        new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(
            l.enabledFeatures(), false, l.registryAccess()));
    var items =
        tab.getDisplayItems().stream()
            .map(s -> BuiltInRegistries.ITEM.getKey(s.getItem()))
            .toList();
    require(
        items.size() == (MineTrack.surface().east().is(Blocks.RAIL) ? 1 : 6)
            && items.stream().allMatch(k -> k.getNamespace().equals("terra_mines"))
            && items.stream().anyMatch(k -> k.getPath().equals("survey_bench")),
        "building kit " + items);
    System.out.println("PROBE creative tab " + items.size() + " custom entries");
    var done = EnumSet.noneOf(MineWorks.Kind.class);
    var rotations = EnumSet.noneOf(Rotation.class);
    for (int r = 0; r <= 8 && (done.size() < 3 || rotations.size() < 4); r++)
      for (int i = -r; i <= r; i++)
        for (int j = -r; j <= r; j++) {
          if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
          var s = MineWorks.site(l, i, j);
          if (s == null || done.contains(s.kind()) && rotations.contains(s.rotation())) continue;
          int h = s.top();
          l.getChunkAt(s.at(0, h, 0));
          if (!l.getBlockState(s.bench()).is(RestorationBench.BLOCK.get())) continue;
          restore(l,s);
          System.out.println("PROBE yard " + i + " " + j + " " + s);
          for (int y : s.levels()) require(MineLift.panel(l, s, y), "passenger panel " + y);
          int c = s.freightCenter();
          for (int dir : new int[]{-1, 1})
            for (int u = 6; u < (dir == s.freightSide() ? 13 : 17); u++)
              for (int z = -7; z <= 2; z++) {
                require(l.getBlockState(s.at(dir*u, h-1, z)).isSolid(), "wing floor");
                for (int t = 0; t <= 6; t++) {
                  var p = s.at(dir*u, h+t, z);
                  require(l.getBlockState(p).isAir(), "wing obstruction " + p + l.getBlockState(p));
                }
              }
          var rail = s.swapsAxes() ? MineTrack.surface().south() : MineTrack.surface().east();
          for (int x = -21; x <= 21; x++)
            for (int z = 12; z <= 18; z++) {
              require(l.getBlockState(s.at(x, h - 1, z)).isSolid(), "track base " + x + "/" + z);
              for (int t = 0; t < 8; t++) {
                var pos = s.at(x, h + t, z);
                var st = l.getBlockState(pos);
                if (z == 15 && t == 0 && Math.abs(x) <= 19)
                  require(st == rail, "track " + pos + st);
                else require(st.isAir() || st.is(Blocks.SNOW), "clearance " + pos + st);
              }
            }
          for (int x : new int[] {0, c})
            for (int z = x == c ? (rail.is(Blocks.RAIL) ? 3 : 4) : 5; z <= 11; z++)
              for (int t = 0; t <= 1; t++) {
                // The platform signal occupies the last block in line
                // with the new tower. Walk around it on the outer side.
                int dx = x == c && Math.abs(c) == 18 && z >= 10 ? s.freightSide() : 0;
                if (dx != 0 && z == 10) {
                  var turn = s.at(x, h+t, z);
                  var st = l.getBlockState(turn);
                  require(st.isAir() || t == 0 && st.is(Blocks.SNOW)
                      && st.getCollisionShape(l, turn).isEmpty(), "turn " + turn + st);
                }
                var pos = s.at(x + dx, h + t, z);
                var block = l.getBlockState(pos);
                require(block.isAir() || t == 0 && block.is(Blocks.SNOW)
                    && block.getCollisionShape(l, pos).isEmpty(), "access " + pos + " " + block);
              }
          int radius = rail.is(Blocks.RAIL) ? 2 : 4;
          for (int x = c - radius; x <= c + radius; x++)
            for (int z = -radius; z <= radius; z++)
              if (Math.abs(x - c) == radius || Math.abs(z) == radius)
                require(!l.getBlockState(s.at(x, h - 1, z)).isAir(), "shaft rim");
          for (int x = c < 0 ? -23 : -21; x <= (c > 0 ? 23 : 21); x++)
            for (int z = -11; z <= 20; z++) {
              if (Math.abs(x) <= 5 && Math.abs(z) <= 5
                  || Math.abs(x - c) < radius && Math.abs(z) < radius
                  || s.kind() == MineWorks.Kind.FLOOD && x >= 6 && x <= 10 && z >= -10 && z <= -6)
                continue;
              var deck = l.getBlockState(s.at(x, h - 1, z));
              require(!deck.isAir() && !deck.is(Blocks.LAVA), "yard hole " + x + "/" + z);
            }
          require(rail.is(Blocks.RAIL) ? l.getBlockState(s.at(c, h+5,3)).is(Blocks.SPRUCE_WALL_SIGN)
                : l.getBlockState(s.at(c,h+5,4)).toString().contains("railway_casing"), "freight lintel");
          for (int u = -20; u <= 20; u++)
            for (int z = -8; z <= 18; z++)
              for (int t = 0; t <= 24; t++) {
                var block = l.getBlockState(s.at(u, h + t, z));
                require(
                    block.is(GirderDrive.BLOCK.get()) || block.is(RestorationBench.BLOCK.get()) || !BuiltInRegistries.BLOCK
                        .getKey(block.getBlock())
                        .getNamespace()
                        .equals("terra_mines"),
                    "retired part " + block);
              }
          if (!rail.is(Blocks.RAIL)) {
            for (int x = -15; x <= 15; x++)
              for (int z = 8; z <= 11; z++)
                for (int t = 0; t < 15; t++) {
                  var pos = s.at(x, h + t, z);
                  var block = l.getBlockState(pos);
                  require(block.isAir() || block.is(Blocks.SNOW), "occupied platform " + pos + block);
                }
            for (int x : new int[]{-12, -6, 6, 12})
              for (int t = 0; t <= 4; t++) {
                var pos = s.at(x, s.bottom()+t, s.kind()==MineWorks.Kind.COPPER ? 5 : 7);
                var name = BuiltInRegistries.BLOCK.getKey(l.getBlockState(pos).getBlock()).getPath();
                require(!name.contains("interface") && !name.contains("vault") && !name.contains("chute"),
                    "underground loader " + pos + name);
              }
            for (int stop : new int[]{h, s.bottom()})
              for (int u = -2; u <= 2; u++)
                for (int t = 0; t <= 3; t++) {
                  var dock = l.getBlockState(s.at(c+u,stop+t,4));
                  require(dock.isAir(),"freight dock");
                }
            int sideOfTower = s.freightSide();
            String brick = switch (s.kind()) {
              case PINE -> "small_ochrum_bricks";
              case COPPER -> "small_crimsite_bricks";
              case FLOOD -> "cut_tuff_bricks";
            };
            String patina = switch (s.kind()) {
              case PINE -> "weathered";
              case COPPER -> "exposed";
              case FLOOD -> "oxidized";
            };
            require(l.getBlockState(s.at(c-4*sideOfTower,h+8,0)).is(MineEquipment.part(brick).getBlock()),
                "freight wall palette");
            require(l.getBlockState(s.at(c,h,-4)).is(MineEquipment.part("cut_deepslate_bricks").getBlock()),
                "freight foundation");
            require(l.getBlockState(s.at(-17*sideOfTower,h+11,-3)).is(MineEquipment.part(
                s.kind() == MineWorks.Kind.PINE ? "spruce_window" : "industrial_iron_window").getBlock()),
                "gable sash");
            for (int z : new int[] {-4,-1})
              for (int u : new int[] {9,-11}) {
                int x = u * sideOfTower;
                require(l.getBlockState(s.at(x,h+9,z)).is(Blocks.LANTERN), "factory lantern");
                for (int y = 10; y <= 12; y++)
                  require(l.getBlockState(s.at(x,h+y,z)).is(Blocks.CHAIN), "factory chain");
                require(l.getBlockState(s.at(x,h+14,z == -4 ? -3 : -2)).is(
                    MineEquipment.part("waxed_"+patina+"_copper_shingle_stairs").getBlock()), "wing ridge");
              }
            for (int x : new int[] {0, c}) {
              var ceilingLight = l.getBlockState(s.at(x,h+2,0));
              require(ceilingLight.is(Blocks.LANTERN) && ceilingLight.getValue(LanternBlock.HANGING),
                  "car light");
              for (int u : new int[] {-2,2})
                for (int z : new int[] {-2,2})
                  for (int t = 0; t < 3; t++)
                    require(GirderDrive.guide(l.getBlockState(s.at(x+u,h+t,z))), "car post");
              for (int dy = s.bottom(); dy <= h + 4; dy++)
                for (int u : new int[] {-3, 3})
                  for (int z : new int[] {-2, 2}) {
                    var pos = s.at(x + u, dy, z);
                    var guide = l.getBlockState(pos);
                    require(GirderDrive.guide(guide), "guide " + s.local(pos) + " " + guide);
                  }
              for (int side : new int[] {-2, 2}) {
                for (int z : new int[] {-2, 2})
                  require(l.getBlockState(s.at(x + side, h + 3, z)).is(GirderDrive.BLOCK.get()),
                      "roof drive " + x + "/" + side + "/" + z);
                require(l.getBlockState(s.at(x,h+4,side)).isAir(),
                    "top girder frame");
              }
              for (int floor : s.levels()) border(l,s,x,floor,false);
              for (int floor : s.levels())
                for (int u = -4; u <= 4; u++)
                  for (int z = -4; z <= 4; z++) {
                    if (Math.max(Math.abs(u), Math.abs(z)) < 3) continue;
                    var p = s.at(x + u, floor - 1, z);
                    require(!l.getBlockState(p).isAir(), "landing gap " + p);
                  }
              for (int dy = s.bottom(); dy < h; dy++) {
                var state = l.getBlockState(s.at(x-1,dy,-4));
                require(!(state.getBlock() instanceof LadderBlock || state.getBlock() instanceof TrapDoorBlock),
                    "old ladder or hatch");
              }
              for (int u : new int[]{-4,4})
                for (int z : new int[]{-4,4})
                  for (int y=s.bottom();y<h-1;y++) {
                    var at=s.at(x+u,y,z);
                    var post=l.getBlockState(at);
                    require(GirderDrive.guide(post),"broken outer post "+at);
                    boolean ring=y==s.bottom()+4 || y>=s.bottom()+9 && (h-y)%10==5;
                    require(GirderDrive.joint(post)==ring,"ring connection "+at+" "+post);
                  }
              for (int u = -4; u <= 4; u++)
                for (int side : new int[]{-4,4}) {
                  int top = h + 4;
                  for(var at : List.of(s.at(x+u,top,side),s.at(x+side,top,u)))
                    require(x==0 ? l.getBlockState(at).isAir()
                        : l.getBlockState(at).toString().contains("polished_cut_limestone"), "header "+at);
                }
              for (int z = 3; z <= 5; z++)
                for (int t = 0; t < 4; t++)
                  if (z != 4 || t != 0)
                    require(l.getBlockState(s.at(x, s.bottom()+t, z)).isAir(), "mine entry");
              for (int u = -2; u <= 2; u++)
                for (int t = 0; t <= 3; t++)
                  if (!(t == 0 && u == 1))
                    require(l.getBlockState(s.at(x + u, h + t, 3)).isAir(), "blocked entrance");
              for (int u = -2; u <= 2; u++)
                for (int z = -2; z <= 2; z++)
                  require(!l.getBlockState(s.at(x + u, h - 1, z)).isAir(), "car deck");
            }
          }
          // The Create test ticks loaded entities in LiftProbe, after both chunks are active.
          if (rail.is(Blocks.RAIL)) roundTrip(l, s, false);
          done.add(s.kind());
          rotations.add(s.rotation());
        }
    require(done.size() == 3 && rotations.size() == 4, "coverage " + done + rotations);
    System.out.println("PROBE PASS surface yards " + done + rotations);
  }
}
