package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** A tracked vehicle can counter-rotate its treads. Movement and digging run only on the server. */
final class CrawlerPilot {
  static final int MAX_SAMPLES = 8192;
  record Pose(float x, float z, float angle, float height, float pitch) {
    static final Pose HOME = new Pose(0,0,0,0,0);
    Vec3 center(Vec3 base) { return base.add(x,height,z); }
  }

  private final Deque<Pose> trail = new ArrayDeque<>();
  Pose pose = Pose.HOME;
  int throttle, turn, lease, gear = 2;
  float velocity;
  Pose grounded;
  // Fit a separate line to each tread, relative to the chassis plane.
  record Suspension(float lift,float slope) {
    static final Suspension FLAT=new Suspension(0,0);
  }
  private static final class Samples {
    double z,y,zy,zz;
    int n;
    void add(double along,int height) {
      z+=along; y+=height; zy+=along*height; zz+=along*along; n++;
    }
    Suspension fit(float height,float pitch) {
      if (n==0) return Suspension.FLAT;
      double m=(zy-z*y/n)/Math.max(.1,zz-z*z/n);
      return new Suspension((float)Math.clamp((y-z*m)/n-height,-.5,.5),
          (float)Math.clamp(Math.toDegrees(Math.atan(m))-pitch,-10,10));
    }
  }
  Suspension left=Suspension.FLAT,right=Suspension.FLAT,nextLeft,nextRight;
  void brake() {
    throttle = turn = 0;
    cutting = false;
    target = null;
  }
  boolean cutting;
  BlockPos target;
  final Set<BlockPos> footprint = new HashSet<>();

  void release() {
    velocity = 0;
    throttle = turn = lease = 0;
    cutting = false;
    target = null;
  }

  void reset() {
    release();
    trail.clear();
    pose = Pose.HOME;
    left=right=Suspension.FLAT;
    footprint.clear();
  }

  boolean atHome() { return trail.isEmpty(); }
  boolean full() { return trail.size() >= MAX_SAMPLES; }

  Pose next(float yaw, float rpm, boolean recall) {
    if (recall) return trail.getLast();
    float speed = Math.min(1.5f,rpm/64);
    float ratio = gear == 0 ? .35f : gear == 1 ? .65f : 1f;
    float angle = pose.angle + turn * 2.5f * speed * ratio;
    // Coast only on deliberate key release. A lost lease or E-stop calls release().
    float desired = throttle * speed * ratio;
    if (turn != 0 && throttle == 0) velocity = 0;
    float step = (velocity*desired < 0 || Math.abs(desired)<Math.abs(velocity)) ? .34f : .20f;
    velocity = net.minecraft.util.Mth.approach(velocity,desired,step);
    if (velocity*throttle < 0) velocity = 0;
    double a = Math.toRadians(yaw + angle);
    return new Pose(pose.x - (float)Math.sin(a)*velocity*.1f,
        pose.z + (float)Math.cos(a)*velocity*.1f,angle,pose.height,pose.pitch);
  }

  void move(Pose next,boolean recall) {
    if (recall) trail.removeLast();
    else trail.addLast(pose);
    pose = next;
    left=nextLeft; right=nextRight;
    target = null;
  }

  // Project onto the two vehicle axes and two world axes. This keeps turns
  // possible in open rooms without letting the rear swing through a post.
  private record Box(double x,double z,double sin,double cos,double width,double length) {
    boolean hits(int bx,int bz) {
      double dx=bx+.5-x, dz=bz+.5-z;
      double c=Math.abs(cos),s=Math.abs(sin), margin=.5*(c+s);
      return Math.abs(dx)<.5+c*width+s*length && Math.abs(dz)<.5+c*length+s*width
          && Math.abs(dx*cos+dz*sin)<width+margin && Math.abs(dz*cos-dx*sin)<length+margin;
    }
  }

  void reserveAt(CrawlerMotor be) {
    footprint.clear();
    var c=be.position();
    double yaw=Math.toRadians(be.yaw());
    Box body=new Box(c.x,c.z,Math.sin(yaw),Math.cos(yaw),1.99,3.99);
    var center=BlockPos.containing(c);
    for (var b:BlockPos.betweenClosed(center.offset(-5,0,-5),center.offset(5,3,5)))
      if (body.hits(b.getX(),b.getZ())) footprint.add(b.immutable());
  }

  // A single candidate pose is at most 0.15 blocks or 3.75 degrees away.
  // Only the leading edge can excavate. Sides, reverse and pivots always stop.
  String check(CrawlerMotor be, ServerPlayer player, Pose next, boolean drill, boolean installing) {
    ServerLevel l = player.serverLevel();
    Vec3 c = next.center(be.home());
    int homeY = be.getBlockPos().getY();
    if (drill && pose.height!=Math.round(pose.height)) return "Level the tracks before cutting";
    int datum = homeY + Math.round(pose.height);
    int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
    double sumY = 0, sumZ = 0, sumZY = 0, sumZZ = 0;
    int count = 0;
    var port=new Samples();
    var starboard=new Samples();
    double yaw = Math.toRadians(be.facing().toYRot()+next.angle);
    double s=Math.sin(yaw), k=Math.cos(yaw);
    var crossing=new CrawlerCrossing();
    Box body = new Box(c.x,c.z,s,k,1.99,3.99);
    Box head = new Box(c.x-3.63*s,c.z+3.63*k,s,k,1.99,.36);
    if (!be.getBlockPos().closerToCenterThan(c,be.capacity())) return be.wireless()?"Wireless range limit":"Power cable limit";
    int x0=(int)Math.floor(c.x), z0=(int)Math.floor(c.z);
    var rails = new HashSet<BlockPos>();
    var volume = new HashSet<BlockPos>();
    BlockPos first = null;
    var stock = MineTrack.get().east().getBlock();
    var standard = MineTrack.surface().east().getBlock();
    for (int x=x0-5; x<=x0+5; x++) for (int z=z0-5; z<=z0+5; z++) {
      if (!body.hits(x,z)) continue;
      BlockPos base = new BlockPos(x,datum,z);
      boolean nose = drill && head.hits(x,z);
      // The reel extends sideways from the one-block kinetic input.
      var fromDock=base.subtract(be.getBlockPos());
      int along=fromDock.getX()*be.facing().getStepX()+fromDock.getZ()*be.facing().getStepZ();
      var side=be.facing().getCounterClockWise();
      int across=fromDock.getX()*side.getStepX()+fromDock.getZ()*side.getStepZ();
      if (along==0 && across>=0 && across<=3) return "Clear the reel before turning";
      if (!SurveyMenu.loaded(l,base)) return "Chunk unavailable";
      if (!l.getWorldBorder().isWithinBounds(base) || l.isOutsideBuildHeight(base.below()))
        return "World limit";
      int y = datum;
      // The cutter must always mine the face, never ride up the material it is cutting.
      // The surface of a pond may sit one block above the current roadbed.
      if (!installing && CrawlerCrossing.liquid(l.getBlockState(base)) && crossing.span(be,player,base)) y++;
      else if (!installing && !drill) {
        // Push drifts aside on supported ground. Keep a snow floor intact.
        if (stepSurface(l,base) && !(l.getBlockState(base).is(Blocks.SNOW_BLOCK)
            && CrawlerCut.support(l,base.below()))) y++;
        else if (!CrawlerCut.support(l,base.below())
            && clearDrop(l,base.below()) && stepSurface(l,base.below(2))) y--;
      }
      base = new BlockPos(x,y,z);
      if (l.isOutsideBuildHeight(base.below()) || l.isOutsideBuildHeight(base.above(nose?4:3))) return "World limit";
      if (!CrawlerCut.support(l,base.below()) && (installing || !crossing.span(be,player,base.below())))
        return "Unsupported at " + base.below().toShortString();
      low=Math.min(low,y); high=Math.max(high,y);
      double longitudinal = (z+.5-c.z)*k - (x+.5-c.x)*s;
      double lateral = (x+.5-c.x)*k + (z+.5-c.z)*s;
      if (Math.abs(lateral)>.8 && longitudinal<=2.35)
        (lateral>0?port:starboard).add(longitudinal,y-homeY);
      sumY+=y-homeY; sumZ+=longitudinal; sumZY+=longitudinal*(y-homeY); sumZZ+=longitudinal*longitudinal;
      count++;
      rails.add(base);
      for (int h=0;h<(nose ? 5 : 4);h++) {
        BlockPos b=base.above(h);
        volume.add(b);
        var state=l.getBlockState(b);
        // A disarmed vehicle can drive over a rail. A live cutter can remove it.
        if (CrawlerCut.clear(state) || (!nose && h==0 && (state.is(stock) || state.is(standard))
            && state.getFluidState().isEmpty())) continue;
        if (!nose && !installing && (h==0 || state.is(Blocks.SNOW_BLOCK)) && crushable(state)) {
          String denied=be.jobs().protectedAt(b,state)?"Protected":CrawlerCut.hazard(l,player,b,state);
          if (!denied.isEmpty()) return denied+" at "+b.toShortString();
          continue;
        }
        if (!installing && !state.getFluidState().isEmpty()) return "Fluid at "+b.toShortString();
        if (!nose) return CrawlerCut.blocked(b,state);
        String hazard=be.jobs().protectedAt(b,state)?"Protected":CrawlerCut.hazard(l,player,b,state);
        if (!hazard.isEmpty()) return hazard+" at "+b.toShortString();
        if (first==null) first=b;
      }
    }
    if (high>low) {
      if (high-low>1) return "Unsupported or uneven step";
      // The low end needs overhead clearance as the nose rises.
      for (var base : rails) if (base.getY()==low) {
        var top=base.above(4);
        if (l.isOutsideBuildHeight(top) || !CrawlerCut.clear(l.getBlockState(top))) return "Low ceiling on step";
        volume.add(top);
      }
    }
    float height=(float)(sumY/count);
    float pitch=(float)Math.toDegrees(Math.atan((sumZY-sumZ*height)/Math.max(.1,sumZZ-sumZ*sumZ/count)));
    nextLeft=port.fit(height,pitch);
    nextRight=starboard.fit(height,pitch);
    grounded=new Pose(next.x,next.z,next.angle,height,pitch);
    if (!be.getBlockPos().closerToCenterThan(grounded.center(be.home()),be.capacity())) return be.wireless()?"Wireless range limit":"Power cable limit";
    // History guides X/Z and heading only. The cutter can change the ground
    // under a previous sample. Refit the treads to today's supported surface.
    // The final berth alone must still be level with the fixed dock.
    if (be.phase()==CrawlerMotor.Phase.RETRACE && trail.size()==1 && (low!=homeY || high!=homeY))
      return "Level the dock floor at Y "+(homeY-1);
    if (CrawlerDock.busy(l,volume,be)) return "Another XL8 in path";
    if (CreateTraffic.trainIn(l,rails)) return "Train in path";
    // A blocked turn or a stationary hydraulic check must never place blocks.
    if(!installing && !next.equals(pose)) {
      var error=crossing.place(be,player);
      if(!error.isEmpty()) return error;
    }
    footprint.clear();
    footprint.addAll(volume);
    target=first;
    return "";
  }

  private static boolean crushable(BlockState s) {
    return !s.hasBlockEntity() && s.getFluidState().isEmpty() && (s.is(Blocks.SNOW_BLOCK) || s.is(BlockTags.FENCES)
        || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.WOOL_CARPETS));
  }

  boolean roll(CrawlerMotor be,ServerLevel l,ServerPlayer p) {
    for (var b:footprint) {
      var s=l.getBlockState(b);
      if (!crushable(s)) continue;
      if (be.jobs().protectedAt(b,s) || !CrawlerCut.hazard(l,p,b,s).isEmpty() ||
          NeoForge.EVENT_BUS.post(
              new BlockEvent.BreakEvent(l,b,s,p)).isCanceled()
          || l.getBlockState(b)!=s || !l.destroyBlock(b,true,p)) return false;
    }
    for (var b:footprint) CrawlerCut.flatten(be,l,p,b);
    return true;
  }

  // Only the forward strip is in reach. A low stroke never cuts under the treads.
  String stroke(CrawlerMotor be,ServerPlayer player,int aim) {
    var l=player.serverLevel();
    var c=be.position();
    var f=be.forward();
    var center=BlockPos.containing(c.add(f.scale(4.5)));
    var face=new HashSet<BlockPos>();
    var bed=new HashSet<BlockPos>();
    BlockPos first=null;
    for(int x=center.getX()-3;x<=center.getX()+3;x++) for(int z=center.getZ()-3;z<=center.getZ()+3;z++) {
      double dx=x+.5-c.x,dz=z+.5-c.z;
      double along=dx*f.x+dz*f.z;
      if (along<4 || along>=5 || Math.abs(dx*f.z-dz*f.x)>2.01) continue;
      var floor=new BlockPos(x,center.getY()+aim,z);
      if (!SurveyMenu.loaded(l,floor)) return "Chunk unavailable";
      bed.add(floor);
      for(int y=0;y<5;y++) {
        var b=floor.above(y);
        if (b.equals(be.getBlockPos())) return "Power dock in reach";
        face.add(b);
        var state=l.getBlockState(b);
        String hazard=be.jobs().protectedAt(b,state)?"Protected":CrawlerCut.hazard(l,player,b,state);
        if (!hazard.isEmpty()) return hazard+" at "+b.toShortString();
        if (!state.isAir() && first==null) first=b;
      }
    }
    if (face.isEmpty()) return "Align cutter with face";
    if (CrawlerDock.busy(l,face,be)) return "Another XL8 in path";
    if (CreateTraffic.trainIn(l,bed)) return "Train in path";
    footprint.addAll(face);
    target=first;
    return "";
  }

  private static boolean clearDrop(ServerLevel l, BlockPos b) {
    return !l.isOutsideBuildHeight(b) && CrawlerCut.clear(l.getBlockState(b));
  }

  private static boolean stepSurface(ServerLevel l, BlockPos b) {
    var state=l.getBlockState(b);
    return !l.isOutsideBuildHeight(b) && !CrawlerCut.clear(state) && state.getFluidState().isEmpty() && !state.hasBlockEntity()
        && state.isCollisionShapeFullBlock(l,b) && state.isFaceSturdy(l,b,Direction.UP);
  }

  void write(CompoundTag tag,boolean packet) {
    tag.putFloat("LeftLift",left.lift); tag.putFloat("RightLift",right.lift);
    tag.putFloat("LeftSlope",left.slope); tag.putFloat("RightSlope",right.slope);
    tag.putFloat("PilotY",pose.height);
    tag.putFloat("Pitch",pose.pitch);
    tag.putFloat("PilotX",pose.x);
    tag.putFloat("PilotZ",pose.z);
    tag.putFloat("PilotYaw",pose.angle);
    tag.putBoolean("Cutter",cutting);
    if (packet) return;
    int[] history=new int[trail.size()*3];
    int[] heights=new int[trail.size()];
    int n=0;
    for (var step:trail) {
      heights[n/3]=Float.floatToIntBits(step.height);
      history[n++]=Float.floatToIntBits(step.x);
      history[n++]=Float.floatToIntBits(step.z);
      history[n++]=Float.floatToIntBits(step.angle);
    }
    tag.putIntArray("TreadPath",history);
    tag.putIntArray("TreadHeights",heights);
  }

  void read(CompoundTag tag,boolean packet) {
    left=new Suspension(tag.getFloat("LeftLift"),tag.getFloat("LeftSlope"));
    right=new Suspension(tag.getFloat("RightLift"),tag.getFloat("RightSlope"));
    pose=new Pose(tag.getFloat("PilotX"),tag.getFloat("PilotZ"),tag.getFloat("PilotYaw"),tag.getFloat("PilotY"),tag.getFloat("Pitch"));
    if (packet) { cutting=tag.getBoolean("Cutter"); return; }
    release();
    trail.clear();
    var history=tag.getIntArray("TreadPath");
    var heights=tag.getIntArray("TreadHeights");
    for (int i=0;i+2<history.length && trail.size()<MAX_SAMPLES;i+=3)
      trail.addLast(new Pose(Float.intBitsToFloat(history[i]),Float.intBitsToFloat(history[i+1]),
          Float.intBitsToFloat(history[i+2]),i/3<heights.length ? Float.intBitsToFloat(heights[i/3]) : 0,0));
  }
}
