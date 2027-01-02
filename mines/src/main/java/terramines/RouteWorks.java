package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import terramines.CrawlerRack.Supply;
import static terramines.CrawlerRack.Supply.*;

/** Shared quote and execution. Line before opening the face, install Create track on withdrawal. */
final class RouteWorks {
  private final CrawlerMotor motor;
  private final CrawlerRoute route;
  private final ServerPlayer player;
  private final ServerLevel level;
  private final CrawlerRack rack;
  private final Map<BlockPos,BlockState> edits=new LinkedHashMap<>();
  private final int[] bill=new int[Supply.values().length];
  private final List<Runnable> connections=new ArrayList<>();
  private boolean wet,bridge;

  RouteWorks(CrawlerMotor motor,CrawlerRoute route,ServerPlayer p) {
    this.motor=motor; this.route=route; player=p; level=p.serverLevel(); rack=motor.rack();
  }

  private String check(BlockPos b,boolean change,boolean deck) {
    if(!SurveyMenu.loaded(level,b)) return "Unloaded chunk at "+b.toShortString();
    if(!level.getWorldBorder().isWithinBounds(b) || level.isOutsideBuildHeight(b)) return "World limit at "+b.toShortString();
    var s=level.getBlockState(b);
    if(motor.jobs().protectedAt(b,s)) return "Protected at "+b.toShortString();
    if(deck && CrawlerCrossing.liquid(s)) {
      // A free Creative deck can replace exposed fluid at bed height.
    } else if(s.is(Blocks.WATER) && route.spec.seal()) {
      wet=true;
    } else {
      String hazard=CrawlerCut.hazard(level,player,b,s);
      if(!hazard.isEmpty()) return hazard+" at "+b.toShortString();
    }
    if(change && (!level.mayInteract(player,b) || player.blockActionRestricted(level,b,player.gameMode.getGameModeForPlayer())))
      return "Protected at "+b.toShortString();
    return "";
  }
  static String survey(CrawlerMotor motor,CrawlerRoute route,ServerPlayer p,int[] cost,byte[] flags) {
    if(route.spec.pattern()==CrawlerRoute.Pattern.RAIL && !motor.rack().rails())
      return "Fit the track kit and enable track laying";
    while(true) {
      String fault=surveyLayer(motor,route,p,cost,flags);
      if(!fault.isEmpty() || route.lastLayer()) return fault;
      route=route.nextLayer();
    }
  }
  private static String surveyLayer(CrawlerMotor motor,CrawlerRoute route,ServerPlayer p,int[] cost,byte[] flags) {
    var l=p.serverLevel();
    if (CrawlerDock.busy(l,route.volume,motor)) return "Another crawler in route";
    if (CreateTraffic.trainIn(l,route.bed)) return "Train in route";
    var w=new RouteWorks(motor,route,p);
    var ores=new OreSurvey(route);
    String berth=w.clearance(0);
    if(!berth.isEmpty()) return berth;
    Set<BlockPos> quoted=new HashSet<>();
    cost[RELAY.ordinal()]=motor.wireless()?0:route.relays(motor.rack().range());
    for(int i=1;i<=route.length;i++) {
      String fault=w.line(i,true,quoted);
      if(!fault.isEmpty()) {flags[i]=3; return fault;}
      flags[i]=(byte)Math.max(flags[i],w.wet?2:w.bridge?1:0);
      ores.sample(p,i,w.wet);
      if(route.lastLayer()) w.fit(i);
      for(int j=0;j<cost.length;j++) cost[j]+=w.bill[j];
    }
    route.readings=ores.select(p);
    for(int i=1;i<=route.length;i++) {
      var bore=route.bores[i];
      if(bore==null) continue;
      for(int k=1;k<=route.stroke(bore);k++) {
        var b=bore.at(route,k);
        if(motor.jobs().blocked(l,b)) { flags[i]=3; return "Protected at "+b.toShortString(); }
      }
    }
    if (CrawlerDock.busy(l,route.volume,motor)) return "Another crawler in side cut";
    return "";
  }

  // Check the swept body, including the berth, on every move and rejoin.
  String clearance(int distance) {
    if(CreateTraffic.trainIn(level,route.bed)) return "Train in route";
    var f=motor.facing();
    for(int i=Math.max(-9,distance-10);i<=distance;i++) {
      if(i<=0) {
        for(int x=-2;x<=2;x++) {
          if(i==-9 && x==2) continue;
          var b=motor.tip().relative(f,i).relative(f.getClockWise(),x);
          String err=lane(b,i>=-7,true);
          if(!err.isEmpty()) return err;
        }
      } else {
        for(var b:route.row(i).bases) {
          String err=lane(b,true,false);
          if(!err.isEmpty()) return err;
        }
      }
    }
    return "";
  }
  private String lane(BlockPos b,boolean floor,boolean berth) {
    if(!SurveyMenu.loaded(level,b)) return "Unloaded at "+b.toShortString();
    if(floor && !CrawlerCut.support(level,b.below())) return "Repair floor at "+b.below().toShortString();
    for(int h=0;h<(floor?4:3);h++) {
      var s=level.getBlockState(b.above(h));
      if(CrawlerCut.clear(s) || berth && h==0 && s.is(CrawlerRack.track().east().getBlock())) continue;
      return CrawlerCut.blocked(b.above(h),s);
    }
    return "";
  }

  private String line(int i,boolean preview,Set<BlockPos> quoted) {
    var row=route.row(i);
    wet=bridge=false;
    Arrays.fill(bill,0);
    edits.clear();
    var shell=new LinkedHashMap<>(row.shell);
    var freeDeck=new HashSet<BlockPos>();
    for(var b:row.cells) {
      String issue=check(b,false,false);
      if(!issue.isEmpty()) return issue;
      if(level.getBlockState(b).is(Blocks.WATER)) edits.put(b,Blocks.AIR.defaultBlockState());
    }
    for(var base:row.bases) {
      var floor=base.below();
      if(!CrawlerCut.support(level,floor)) {
        if(player.isCreative()) {
          if(!CrawlerCrossing.eligible(motor,player,floor)) return "Cannot bridge at "+floor.toShortString();
          bridge=true;
          freeDeck.add(floor);
          shell.put(floor,SLATE);
        } else shell.putIfAbsent(floor,SLATE);
        if(!player.isCreative() && level.isEmptyBlock(floor) && level.isEmptyBlock(floor.below())) {
          bridge=true;
          // Longitudinal stringers under the deck, clear of both rail lanes.
          if(base.distManhattan(route.center[i])==route.radius) shell.put(floor.below(),GIRDER);
        }
      }
      if(route.spec.seal()) {
        var roof=base.above(CrawlerRoute.HEIGHT);
        if(level.getBlockState(roof).is(Blocks.WATER)) { wet=true; shell.put(roof,GLASS); }
        // Plug the far face before draining. The next slice mines these glass plugs.
        for(var d:Direction.Plane.HORIZONTAL) for(int h=0;h<CrawlerRoute.HEIGHT;h++) {
          var near=base.relative(d).above(h);
          if(!SurveyMenu.loaded(level,near)) return "Unloaded at "+near.toShortString();
          if(!level.getBlockState(near).is(Blocks.WATER) || edits.containsKey(near)) continue;
          shell.put(near,GLASS);
          wet=true;
        }
      }
    }
    if(wet) {
      for(var base:row.bases) shell.put(base.above(CrawlerRoute.HEIGHT),GLASS);
      for(var edge:row.edges) if(shell.containsKey(edge) || level.isEmptyBlock(edge)) shell.put(edge,GLASS);
    }
    var bore=route.bores[i];
    if(!preview && bore!=null) {
      if(wet) return "Water at side cut "+bore.at(route,1).toShortString();
      shell.remove(bore.at(route,1));
    }
    for(var e:shell.entrySet()) {
      BlockPos b=e.getKey();
      Supply part=e.getValue();
      String issue=check(b,true,freeDeck.contains(b));
      if(!issue.isEmpty()) return issue;
      var desired=part==GIRDER?MineEquipment.part("metal_girder",route.direction[i].getAxis().getName(),"true")
          :((BlockItem)part.item()).getBlock().defaultBlockState();
      var old=level.getBlockState(b);
      if(old==desired || preview && !quoted.add(b)) continue;
      if(old.hasBlockEntity() || old.getBlock() instanceof com.simibubi.create.content.trains.track.ITrackBlock)
        return "Move equipment at "+b.toShortString();
      edits.put(b,desired);
      if(!freeDeck.contains(b)) bill[part.ordinal()]++;
    }
    if(preview) return "";
    return commit(true);
  }
  String prepare(int i) { return line(i,false,null); }

  // The mouth stays open only until the side tool retracts. Pay for the wall once.
  String closeBore(OreSurvey.Bore bore) {
    var mouth=bore.at(route,1);
    var material=route.row(bore.row()).shell.get(mouth);
    if(material==null) return "";
    if(!SurveyMenu.loaded(level,mouth) || !level.isEmptyBlock(mouth)) return "Check side opening "+mouth.toShortString();
    Arrays.fill(bill,0);
    edits.clear();
    edits.put(mouth,((BlockItem)material.item()).getBlock().defaultBlockState());
    bill[material.ordinal()]=1;
    return commit(false);
  }

  private void fit(int i) {
    edits.clear();
    var pos=route.center[i];
    var d=route.direction[i];
    var side=d.getClockWise();
    if(route.spec.pattern()!=CrawlerRoute.Pattern.ROOM && route.spec.pattern()!=CrawlerRoute.Pattern.BRANCH && rack.spacing()>0 && (i-1)%rack.spacing()==0 && !route.chamber[i] && !route.bends.contains(i+6) && !route.bends.contains(i-6)) {
      int r=route.radius,top=CrawlerRoute.HEIGHT-1;
      String axis=side.getAxis().getName();
      var post=MineEquipment.part("metal_girder","top","true","bottom","true");
      var joint=MineEquipment.part("metal_girder",axis,"true","bottom","true");
      var beam=MineEquipment.part("metal_girder",axis,"true");
      for(int x=-r;x<=r;x++) {
        var b=pos.relative(side,x);
        if(Math.abs(x)==r) for(int h=0;h<top;h++) edits.put(b.above(h),post);
        edits.put(b.above(top),x==0?Blocks.GLOWSTONE.defaultBlockState():Math.abs(x)==r?joint:beam);
      }
      bill[GIRDER.ordinal()]+=2*(r+top);
      bill[LIGHT.ordinal()]++;
    }
    if(!rack.rails() || route.spans[i]==0) return;
    int last=i+route.spans[i]-1;
    var exit=route.direction[last];
    var track=CrawlerRack.track();
    for(int x=route.spec.twin()?-2:0;x<=2;x+=4) {
      var a=pos.relative(side,x);
      edits.put(a,d.getAxis()==Direction.Axis.X?track.east():track.south());
      bill[RAIL.ordinal()]+=route.spans[i];
      if(i==last) continue;
      var b=route.center[last].relative(exit.getClockWise(),x);
      edits.put(b,exit.getAxis()==Direction.Axis.X?track.east():track.south());
      var in=Vec3.atLowerCornerOf(d.getNormal());
      var out=Vec3.atLowerCornerOf(exit.getOpposite().getNormal());
      connections.add(()->{
        MineCurve.connect(level,a,b,in,out,true);
        MineCurve.connect(level,b,a,out,in,false);
      });
    }
  }
  String finish(int i) {
    if(route.spans[i]>1 && rack.rails()) {
      for(int j=i;j<i+route.spans[i];j++) for(var b:route.row(j).bases) {
        if(!route.chamber[j] && b.distManhattan(route.center[j])==route.radius) continue; // Posts sit outside both lanes.
        String problem=lane(b,true,false);
        if(!problem.isEmpty()) return problem;
      }
    }
    fit(i);
    return commit(false);
  }
  private String commit(boolean lining) {
    if(edits.isEmpty()) return "";
    List<ItemStack> drops=new ArrayList<>();
    for(var b:edits.keySet()) {
      String err=check(b,true,false);
      if(!err.isEmpty()) return err;
      var s=level.getBlockState(b);
      if(!lining && !s.isAir()) return "Clear track and frame at "+b.toShortString();
      for(var e:level.getEntities((Entity)null,new AABB(b),e->e.isAlive() && !e.isSpectator()))
        if(!(e instanceof ItemEntity || e instanceof ExperienceOrb)) return "Move "+e.getName().getString()+" at "+b.toShortString();
    }
    for(var part:Supply.values()) if(!rack.gather(player,motor,part,bill[part.ordinal()]))
      return "Supply "+part.item().getDescription().getString()+" at dock";
    if(lining) for(var b:edits.keySet()) {
      var old=level.getBlockState(b);
      if(old.isAir()) continue;
      if(old.hasBlockEntity() || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,b,old,player)).isCanceled()
          || level.getBlockState(b)!=old || motor.isRemoved() || motor.paused()) return "Protected at "+b.toShortString();
      if(level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS))
        drops.addAll(Block.getDrops(old,level,b,null,player,new ItemStack(Items.NETHERITE_PICKAXE)));
    }
    var result=TunnelPlan.place(player,edits,motor,()->{
      if(motor.isRemoved() || motor.paused() || motor.route()!=route) return false;
      for(var part:Supply.values()) if(rack.count(part)<bill[part.ordinal()]) return false;
      for(var e:edits.entrySet()) if(level.getBlockState(e.getKey())!=e.getValue()) return false;
      return true;
    },()->connections.forEach(Runnable::run),()->rack.pay(bill),false);
    if(result!=null) return result;
    if(!drops.isEmpty()) motor.acceptLiningDrops(drops);
    motor.sync();
    return "";
  }
}
