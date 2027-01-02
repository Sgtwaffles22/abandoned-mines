package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import static terramines.CrawlerRack.Supply.*;

/** Work from the far end inward so a completed row is never in the return path. */
public final class CrawlerBuild {
  private CrawlerBuild() {}

  // An inclined span is a single Create connection with two anchors. Charge the whole
  // span once, at its near end, when both anchors are behind the retreating head.
  private static int railLength(CrawlerPlan plan,int row) {
    int start=row>32?33:1, end=Math.min(start+31,plan.length())-3;
    if (row>end || plan.slice(start).floor()==plan.slice(end).floor()) return 1;
    return row==start?end-start+1:0;
  }
  private static void add(int[] bill,CrawlerPlan plan,CrawlerRack rack,int row) {
    if (rack.rails()) bill[RAIL.ordinal()]+=railLength(plan,row)*(plan.twin()?2:1);
    if (rack.spacing()>0 && (row-1)%rack.spacing()==0) {
      bill[GIRDER.ordinal()]+=2*(plan.slice(row).height()-1)+plan.width()-1;
      bill[LIGHT.ordinal()]++;
    }
  }
  public static int[] estimate(CrawlerPlan plan,CrawlerRack rack,int rows) {
    int[] bill=new int[3];
    for (int i=1;i<=rows;i++) add(bill,plan,rack,i);
    return bill;
  }

  static String fit(ServerPlayer p,CrawlerMotor motor,CrawlerCut path,int row) {
    var l=p.serverLevel();
    var rack=motor.rack();
    var plan=path.plan;
    int[] bill=new int[3];
    add(bill,plan,rack,row);
    var blocks=new LinkedHashMap<BlockPos,BlockState>();
    var spans=new LinkedHashMap<BlockPos,BlockPos>();
    int shift=plan.shift(),r=plan.radius(),y=path.floor[row];
    if (bill[LIGHT.ordinal()]>0) {
      int top=plan.slice(row).height()-1;
      String axis=path.forward.getClockWise().getAxis().getName();
      var post=MineEquipment.part("metal_girder","top","true","bottom","true");
      var beam=MineEquipment.part("metal_girder",axis,"true");
      var joint=MineEquipment.part("metal_girder",axis,"true","bottom","true");
      for(int x=-r;x<=r;x++) {
        var base=path.at(row,shift+x,y);
        if (Math.abs(x)==r) {
          if (!SurveyMenu.loaded(l,base) || !CrawlerCut.support(l,base.below())) return "Check frame footing at "+base.toShortString();
          for(int h=0;h<top;h++) blocks.put(base.above(h),post);
        }
        blocks.put(base.above(top),x==0?net.minecraft.world.level.block.Blocks.GLOWSTONE.defaultBlockState():Math.abs(x)==r?joint:beam);
      }
    }
    if (bill[RAIL.ordinal()]>0) {
      var track=CrawlerRack.track();
      var straight=path.forward.getAxis()==Direction.Axis.X?track.east():track.south();
      int last=row+railLength(plan,row)-1;
      for (int lane=plan.twin()?-2:0;lane<=2;lane+=4) {
        for(int z=row;z<=last;z++) {
          var base=path.at(z,shift+lane,path.floor[z]);
          if (!SurveyMenu.loaded(l,base) || !CrawlerCut.support(l,base.below())) return "Check rail bed at "+base.toShortString();
          for(int h=0;h<plan.slice(z).height()-1;h++) {
            var at=base.above(h);
            if (!l.isEmptyBlock(at) || motor.jobs().blocked(l,at) || !l.mayInteract(p,at) || p.blockActionRestricted(l,at,p.gameMode.getGameModeForPlayer()))
              return "Clear rail path at "+at.toShortString();
          }
        }
        var near=path.at(row,shift+lane,y);
        blocks.put(near,straight);
        if (last!=row) {
          var far=path.at(last,shift+lane,path.floor[last]);
          blocks.put(far,straight);
          spans.put(near,far);
        }
      }
    }
    if (blocks.isEmpty()) return null;
    for(var b:blocks.keySet()) {
      if (!SurveyMenu.loaded(l,b) || !l.getWorldBorder().isWithinBounds(b) || l.isOutsideBuildHeight(b)
          || !l.isEmptyBlock(b) || motor.jobs().blocked(l,b) || !l.mayInteract(p,b) || p.blockActionRestricted(l,b,p.gameMode.getGameModeForPlayer()))
        return "Cannot build at "+b.toShortString();
      // Loose drops from clearing vegetation can land in the rail bed. They don't obstruct placement.
      for (var e:l.getEntities((net.minecraft.world.entity.Entity)null,new AABB(b),e->e.isAlive() && !e.isSpectator()))
        if (!(e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.ExperienceOrb))
          return "Move "+e.getName().getString()+" at "+b.toShortString();
    }
    for(var s:CrawlerRack.Supply.BASIC) {
      int n=bill[s.ordinal()];
      if (!rack.gather(p,motor,s,n)) return "Supply "+(n-rack.count(s))+" "+s.item().getDescription().getString()+" at dock";
    }
    var tangent=Vec3.atLowerCornerOf(path.forward.getNormal());
    return TunnelPlan.place(p,blocks,motor,()->{
      if (motor.isRemoved() || motor.paused() || !motor.building()) return false;
      for (var s:CrawlerRack.Supply.BASIC) if (rack.count(s)<bill[s.ordinal()]) return false;
      for (var e:blocks.entrySet()) if (l.getBlockState(e.getKey())!=e.getValue()) return false;
      return true;
    },()->{
      spans.forEach((near,far)->{
        MineCurve.connect(l,near,far,tangent,tangent.reverse(),true);
        MineCurve.connect(l,far,near,tangent.reverse(),tangent,false);
      });
    },()->rack.pay(bill),false);
  }
}
