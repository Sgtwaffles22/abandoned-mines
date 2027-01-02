package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.world.level.block.state.BlockState;


/** Precomputed, ordered slices for one dock orientation. Never loads terrain. */
final class CrawlerCut {
  final BlockPos origin;
  final BlockPos dock;
  final Direction forward;
  final CrawlerPlan plan;
  final Set<BlockPos> volume = new HashSet<>(), track = new HashSet<>();
  final List<BlockPos> cells = new ArrayList<>();
  final int[] start, floor;

  CrawlerCut(BlockPos tip, Direction facing) { this(tip,facing,CrawlerPlan.DEFAULT); }

  CrawlerCut(BlockPos tip, Direction facing,CrawlerPlan plan) {
    forward = facing;
    origin = tip;
    this.plan=plan;
    dock = at(-9, 2, 0);
    start=new int[plan.length()+1];
    floor=new int[start.length];
    for (int i = -10; i <= plan.length(); i++) {
      var slice=plan.slice(i);
      int r=i<=0?2:plan.radius(), shift=i<=0?0:plan.shift();
      for (int j=-r;j<=r;j++) track.add(at(i,j+shift,slice.floor()));
      for (int y=0;y<slice.height();y++)
        for (int j=-r;j<=r;j++) {
          var b=at(i,j+shift,slice.floor()+y);
          volume.add(b);
          if (i>0) cells.add(b);
        }
      if (i>0) {
        floor[i]=slice.floor();
        start[i]=cells.size();
      }
    }
  }

  private float surface(float z) {
    float at=Math.clamp(z,0f,(float)plan.length());
    int i=(int)at;
    return i==plan.length()?floor[i]:floor[i]+(floor[i+1]-floor[i])*(at-i);
  }
  // Fit the tread runs to the stepped bed on both outbound and return journeys.
  float pitch(float offset) {
    return (float)Math.toDegrees(Math.atan2(surface(offset-1.5f)-surface(offset-7),5.5));
  }
  float elevation(float offset) {
    return (surface(offset-1.5f)*3.5f+surface(offset-7)*2)/5.5f;
  }

  BlockPos at(int along, int side, int y) {
    return origin.relative(forward,along).relative(forward.getClockWise(), side).above(y);
  }

  // Wild crops from Farmer's Delight are flowers. Use plant families and tags
  // instead of enumerating mod IDs, and keep redstone, rails and fluids distinct.
  static boolean clear(BlockState state) {
    if (state.isAir()) return true;
    if (state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
    var b=state.getBlock();
    return b instanceof BushBlock || b instanceof GrowingPlantBlock || b instanceof SugarCaneBlock
        || b instanceof BambooStalkBlock || b instanceof CactusBlock || b instanceof VineBlock
        || state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS)
        || state.is(BlockTags.LEAVES) || b instanceof SnowLayerBlock || b instanceof PowderSnowBlock
        || state.is(BlockTags.SNOW) && !state.is(Blocks.SNOW_BLOCK);
  }

  static boolean support(ServerLevel l, BlockPos b) {
    var s=l.getBlockState(b);
    // A packed bank can carry the tracks. Never treat a floating layer as a bridge.
    if (s.getBlock() instanceof SnowLayerBlock || s.getBlock() instanceof PowderSnowBlock) {
      if (l.isOutsideBuildHeight(b.below())) return false;
      s=l.getBlockState(b.below());
      b=b.below();
    }
    return s.getFluidState().isEmpty() && !clear(s)
        && (s.isFaceSturdy(l,b,Direction.UP) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH));
  }

  // Called only for actual movement, never during placement, preview or a failed steering check.
  static void flatten(CrawlerMotor motor,ServerLevel l,ServerPlayer p,BlockPos b) {
    var s=l.getBlockState(b);
    if (s.isAir() || motor.jobs().protectedAt(b,s) || !clear(s) || !hazard(l,p,b,s).isEmpty()) return;
    if (!NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l,b,s,p)).isCanceled() && l.getBlockState(b)==s)
      l.destroyBlock(b,true,p);
  }

  void flattenLane(CrawlerMotor motor,ServerLevel l,ServerPlayer p,int slice) {
    if (slice>0) {
      for (int n=start[slice-1];n<start[slice];n++) flatten(motor,l,p,cells.get(n));
      return;
    }
    int y=0;
    for(int x=-2;x<=2;x++) for(int h=0;h<4;h++) flatten(motor,l,p,at(slice,x,y+h));
  }

  static String blocked(BlockPos pos, BlockState state) {
    return "Blocked by " + state.getBlock().getName().getString() + " at " + pos.toShortString();
  }

  static String hazard(ServerLevel l, ServerPlayer p, BlockPos b, BlockState s) {
    if (!l.getWorldBorder().isWithinBounds(b) || l.isOutsideBuildHeight(b)) return "World limit";
    if (!s.getFluidState().isEmpty()) return "Fluid";
    if (s.isAir()) return "";
    if (s.getDestroySpeed(l,b) < 0) return "Unbreakable " + s.getBlock().getName().getString();
    if (!l.mayInteract(p,b) || p.blockActionRestricted(l,b,p.gameMode.getGameModeForPlayer())
        || s.getBlock() instanceof net.minecraft.world.level.block.GameMasterBlock && !p.canUseGameMasterBlocks())
      return "Protected";
    return "";
  }

  String scan(CrawlerMotor motor,ServerLevel l, ServerPlayer player, int distance, boolean returning, boolean preview) {
    int end=returning?distance:preview?plan.length():Math.min(plan.length(),distance+1);
    int from=preview?-10:Math.max(-10,distance-10);
    for (int i=from;i<=end;i++) {
      int r=i>0?plan.radius():2;
      for (int side=-r;side<=r;side+=r*2) {
        var b=at(i,side+(i>0?plan.shift():0),0);
        if (!SurveyMenu.loaded(l,b)) return "Chunk unavailable at "+b.toShortString();
      }
    }
    if (CreateTraffic.trainIn(l,track)) return "Train in berth";
    var crossing=new CrawlerCrossing();
    var rail=forward.getAxis()==Direction.Axis.X?MineTrack.get().east():MineTrack.get().south();
    for (int i=from;i<=end;i++) {
      // The row behind the reel is for the player's interface, chute and storage.
      if (i==-10) continue;
      int bed=floor[Math.max(i,0)];
      int radius=i>0 && player.isCreative()?plan.radius():2;
      int center=i>0 && player.isCreative()?plan.shift():0;
      for (int j=center-radius;j<=center+radius;j++) {
        var ground=at(i,j,bed-1);
        if (i>=-7 && !(plan.area() && i>distance && !player.isCreative()) &&
            (l.isOutsideBuildHeight(ground) || !support(l,ground)) && !crossing.span(motor,player,ground))
          return "Support floor at "+ground.toShortString();
        if (i>distance || Math.abs(j)>2) continue;
        for (int y=0;y<(i < -7?3:4);y++) {
          var b=at(i,j,bed+y);
          if (i==-9 && j==2) continue; // The fixed motor and its supply column stay behind the crawler.
          var s=l.getBlockState(b);
          if (clear(s) || (i<=0 && y==0 && s==rail)) continue;
          if(!s.getFluidState().isEmpty()) return "Fluid at "+b.toShortString();
          return blocked(b,s);
        }
      }
      if (i<=distance) continue;
      if (plan.area()) {
        int height=(start[i]-start[i-1])/plan.width();
        for (int x=-plan.radius();x<=plan.radius();x++) {
          var base=at(i,x+plan.shift(),bed);
          var hit=CrawlerTerrain.column(l,player,base,height,motor);
          var cell=hit.cell();
          if (cell.unsafe(plan.prep()))
            return (cell.cost()>0?"Enable Prep":cell.label)+" at "+base.above(hit.y()).toShortString();
        }
        continue;
      }
      for (int n=start[i-1];n<start[i];n++) {
        var b=cells.get(n);
        var reason=motor.jobs().blocked(l,b)?"Protected":hazard(l,player,b,l.getBlockState(b));
        if (!reason.isEmpty()) return reason+" at "+b.toShortString();
      }
    }
    return preview?"":crossing.place(motor,player);
  }
}
