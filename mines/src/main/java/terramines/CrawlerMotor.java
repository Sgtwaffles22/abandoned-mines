package terramines;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.infrastructure.config.AllConfigs;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.*;

import static terramines.CrawlerCut.*;

/** One persisted owner for the motor, tether, tool position and vault. */
public final class CrawlerMotor extends KineticBlockEntity {
  public enum Phase { EMPTY, PARKED, CUT, ADVANCE, RETURN, DRIVE, RETRACE, UNLOAD, REJOIN }
  private Phase phase = Phase.EMPTY;
  private UUID owner, id = UUID.randomUUID();
  private CrawlerCut cut, passCut;
  private int pass;
  private boolean nextPass;
  private final CrawlerRack rack=new CrawlerRack();
  private final CrawlerService service=new CrawlerService(this);
  public CrawlerService service() { return service; }
  private Vec3 previousWear;
  private int cutState;
  private float spinSpeed,fanSpeed,fanAngle;
  public float fanAngle(float t) { return fanAngle+(t-1)*fanSpeed; }
  private int buildRow;
  private CrawlerRoute route;
  private int lined,sideStep,sideOres;
  int mined,produced,metres,total;
  long runTicks;
  private final CrawlerTools tools=new CrawlerTools();
  private boolean completed,cancelled,failed;
  public boolean completed() { return ready() && completed; }
  public boolean fault() { return paused && warning() || waitingStock || failed && !reason.isEmpty(); }
  GeologicalStation.Chart chart;
  long nextChart;
  private final CrawlerJobs jobs=new CrawlerJobs(this);
  public CrawlerJobs jobs() { return jobs; }
  private void beginJob(int length) {
    jobs.hold("Queue held by operator");
    tools.clear();
    completed=cancelled=failed=false;
    mined=produced=metres=0;
    total=length;
    runTicks=0;
  }
  private void recordDrops(List<ItemStack> batch) {
    for(var stack:batch) produced+=stack.getCount();
  }
  private BlockPos sideTarget;
  public BlockPos sideTarget() { return sideTarget; }
  public int sideOres() { return sideOres; }
  public CrawlerRoute route() { return route; }
  private final CrawlerBattery.Pack battery=new CrawlerBattery.Pack();
  public boolean wireless() { return battery.wireless(); }
  public boolean hasBattery() { return battery.fitted(); }
  public int batteryPercent() { return battery.percent(); }
  public float driveSpeed() { return battery.drive(getSpeed()); }
  public int cutRange() { return wireless()?64:rack.range(); }
  public int capacity() { return wireless()?CrawlerRoute.LIMIT:route==null?rack.range():route.capacity(rack.range()); }
  public String powerHint() {
    if(wireless()) return parked()?"Battery empty • Power the dock or select Tether":"Battery empty • M → Winch to return";
    return "Power the "+facing().getClockWise().getName()+" shaft"+(hasBattery()?" or select Battery":"");
  }
  public String insertBattery(ServerPlayer player,ItemStack stack) {
    if(phase==Phase.EMPTY) return "Fit the XL8 kit first";
    if(!allowed(player)) return "Owner only";
    if(!ready()) return "Return the XL8 before fitting a battery";
    if(hasBattery()) return "Remote → M → Eject to remove the current battery";
    if(!stack.is(CrawlerDock.BATTERY.get())) return "Use an XL8 Battery";
    battery.insert(stack,player);
    reason="";
    sync();
    if(!gantry()) return "Battery fitted • Clear six blocks of headroom to charge";
    return "Battery "+batteryPercent()+"% • Charge with rotation, then select M → Battery";
  }
  public String dispatch(ServerPlayer p,CrawlerRoute next) {
    if(service.busy()) return "Servicing XL8";
    if (!ready() || p.serverLevel()!=level || !allowed(p) || !p.isAlive()) return "Park your XL8 first";
    if (coupling.busy()) return refuse("Disconnect cargo interface");
    if (driveSpeed()==0) return refuse(powerHint());
    if (full() || !overflow.isEmpty()) return refuse("Unload vault first");
    var layout=new CrawlerRoute(tip(),facing(),pairedRails(),next.spec);
    String error=RouteWorks.survey(this,layout,p,new int[CrawlerRack.Supply.values().length],new byte[layout.length+1]);
    if(!error.isEmpty()) { danger(p,error); return refuse(error); }
    if(!wireless() && !rack.gather(p,this,CrawlerRack.Supply.RELAY,layout.relays(rack.range()))) return refuse("Supply cable relays at dock");
    owner=p.getUUID();
    beginJob(layout.length*layout.spec.layers());
    route=layout;
    plan=CrawlerPlan.DEFAULT;
    setPass(0);
    frontier=-1;
    phase=Phase.CUT;
    singleStep=paused=waitingStock=false;
    lined=distance=buildRow=sideStep=sideOres=0;
    sideTarget=null;
    work=fraction=0;
    reason="";
    CrawlerDock.reserve(this,true);
    sync();
    return "";
  }
  void acceptLiningDrops(List<ItemStack> drops) {
    recordDrops(drops);
    overflow.addAll(drops);
    stow();
  }
  private boolean waitingStock;
  private int stockDelay;
  public boolean building() { return buildRow>0; }
  public int buildRow() { return buildRow; }
  public CrawlerRack rack() { return rack; }
  long nextSurvey;
  public int pass() { return pass; }
  // Keep the progress display steady on the way to unload and back.
  public int remaining() {
    int done=frontier>=0?frontier:phase==Phase.RETURN?plan.length():distance;
    return (plan.passes()-pass)*plan.length()-done;
  }
  // The full volume stays reserved while only the active pass is mined.
  private CrawlerCut strokePath() {
    if (pass==plan.passes()-1) return path();
    if (passCut==null) passCut=new CrawlerCut(tip(),facing(),plan.passPlan(pass));
    return passCut;
  }
  private void setPass(int n) {
    pass=n;
    nextPass=false;
    passCut=null;
    cell=0;
    work=0;
  }
  private CrawlerPlan plan=CrawlerPlan.DEFAULT;
  // Number of completely traversed slices. -1 means no automatic restart.
  private int frontier=-1;
  public CrawlerPlan plan() { return plan; }
  public boolean waitingForUnload() { return phase==Phase.UNLOAD; }
  boolean cargoClear() { return items==0 && overflow.isEmpty() && !coupling.busy(); }
  boolean dispatchClear() {
    return ready() && cargoClear() && !service.busy() && !service.due();
  }
  public boolean ready() { return phase==Phase.PARKED; }
  public int frontier() { return frontier; }
  private final CrawlerPilot pilot = new CrawlerPilot();
  private InteractionHand drivingHand;
  private final CrawlerCoupling coupling=new CrawlerCoupling();
  private boolean linked,ram,held,winching;
  private int aim,winchTick,blockedTicks;
  private float extension;
  private float chargeArm,oldChargeArm;
  public float chargeArm(float partial) { return oldChargeArm+partial*(chargeArm-oldChargeArm); }
  private boolean folded;
  private int gantryTimer;
  public boolean gantry() { return !folded; }
  private boolean roofClear(ServerLevel l) {
    var side=facing().getCounterClockWise();
    for(int i=1;i<=9;i++) for(int j=0;j<=4;j++) {
      var b=worldPosition.relative(facing(),i).relative(side,j).above(4);
      if(l.isOutsideBuildHeight(b.above()) || !l.hasChunkAt(b) || !l.isEmptyBlock(b) || !l.isEmptyBlock(b.above())) return false;
    }
    return true;
  }
  public boolean charging() { return gantry() && parked() && hasBattery() && batteryPercent()<100 && getSpeed()!=0; }
  public BlockPos unloaderPos() { return CrawlerCoupling.socket(worldPosition,facing()); }
  public boolean unloadingDock() { return CrawlerCoupling.receiver(level,unloaderPos(),facing()); }
  public boolean linked() { return linked; }
  public boolean hydraulic() { return ram; }
  public boolean winching() { return winching; }
  public float extension() { return extension; }
  public float headLift() { return (phase==Phase.CUT || phase==Phase.ADVANCE) && plan.crown(pass)?1:aim*extension; }
  public float treadLift(boolean left) { return manual()?(left?pilot.left:pilot.right).lift():0; }
  public float treadSlope(boolean left) { return manual()?(left?pilot.left:pilot.right).slope():0; }
  private CrawlerPilot.Suspension lastLeft=CrawlerPilot.Suspension.FLAT,lastRight=CrawlerPilot.Suspension.FLAT;
  private CrawlerPilot.Suspension leftTrack=lastLeft,rightTrack=lastRight;
  public float trackOffset(boolean left,float t) {
    return net.minecraft.util.Mth.lerp(t,(left?lastLeft:lastRight).lift(),(left?leftTrack:rightTrack).lift());
  }
  public float trackAngle(boolean left,float t) {
    return net.minecraft.util.Mth.lerp(t,(left?lastLeft:lastRight).slope(),(left?leftTrack:rightTrack).slope());
  }
  private float oldExtension,oldLift,oldPad,pad,oldSleeve,sleeve,feed,lift;
  public float feed(float t) { return oldExtension+(feed-oldExtension)*t; }
  public float lift(float t) { return oldLift+(lift-oldLift)*t; }
  public float pads(float t) { return oldPad+(pad-oldPad)*t; }
  public float sleeve(float t) { return oldSleeve+(sleeve-oldSleeve)*t; }
  private void retract() {
    if (!ram) return;
    ram=held=false;
    extension=work=0;
    aim=0;
    pilot.release();
    pilot.reserveAt(this);
  }
  private String hydraulic(ServerPlayer p,int height) {
    if(service.busy()) return "Servicing XL8";
    if (ram || paused || !(ready() || phase==Phase.DRIVE)) return status();
    if (coupling.busy()) return refuse("Disconnect the cargo interface first");
    if (driveSpeed()==0) return refuse(powerHint());
    if (full() || !overflow.isEmpty()) return refuse("Unload vault first");
    if (pilot.velocity!=0 || pilot.throttle!=0 || pilot.turn!=0) return refuse("Brake before extending");
    if (pilot.pose.height()!=Math.round(pilot.pose.height())) return refuse("Level the tracks before cutting");
    String problem=pilot.check(this,p,pilot.pose,false,false);
    if (!problem.isEmpty()) return refuse(problem);
    if (pilot.grounded.height()!=pilot.pose.height()) return refuse("Level the tracks before cutting");
    problem=pilot.stroke(this,p,height);
    if (!problem.isEmpty()) return refuse(problem);
    owner=p.getUUID();
    if(ready()) beginJob(0);
    phase=Phase.DRIVE;
    pilot.release();
    service.stroke();
    ram=true;
    aim=height;
    work=extension=0;
    reason="";
    sync();
    return status();
  }
  private void stroke(ServerLevel l,ServerPlayer p,float rpm) {
    if (held) return;
    var previous=pilot.target;
    String problem=pilot.stroke(this,p,aim);
    if (!problem.isEmpty()) { stop(problem); return; }
    if (headOccupied(l,p,rpm)) return;
    // Advance against material, then finish the stroke when the face is clear.
    float limit=pilot.target==null?1:.62f;
    extension=Math.min(limit,extension+Math.min(.12f,rpm/1024));
    if (extension>=limit && pilot.target!=null) {
      if (!pilot.target.equals(previous)) work=0;
      cutBlock(l,p,pilot.target,rpm);
    } else if (extension==1) {
      held=true;
      reason="Stroke complete. Retract to drive";
    }
    sync();
  }
  // Previous and current client samples keep camera and drivetrain in phase.
  private Vec3 lastPosition, currentPosition;
  private float lastPitch, pitch;
  private int items;
  private int[] summary=new int[0];
  public int items() { return items; }
  public int sampleIndex() { return summary.length<2 ? -1 : (int)(level.getGameTime()/40%(summary.length/2)); }
  public int cargoId(int index) { return summary[index*2]; }
  public int cargoCount(int index) { return summary[index*2+1]; }
  float pitchDegrees() { return manual()?pilot.pose.pitch():route!=null?route.pitch(offset()):plan.rise()==0?0:path().pitch(offset()); }
  public float visualPitch(float partial) { return lastPitch + (pitch-lastPitch)*partial; }
  private boolean lights=true;
  public boolean lights() { return lights && driveSpeed()!=0; }
  public boolean lightsEnabled() { return lights; }
  private boolean reversing;
  public boolean reversing() { return reversing; }
  public void reversing(boolean active) { reversing=active; }
  private float lastYaw, currentYaw, lastTravel, travel, lastSpin, spin, signedTravel;
  public Vec3 visualPosition(float t) {
    return lastPosition==null ? position() : lastPosition.lerp(currentPosition,t);
  }
  public float visualYaw(float t) {
    return lastPosition==null ? yaw() : net.minecraft.util.Mth.rotLerp(t,lastYaw,currentYaw);
  }
  public float visualTravel(float t) { return lastTravel+(travel-lastTravel)*t; }
  public float visualSpin(float t) { return lastSpin+(spin-lastSpin)*t; }
  private void animate() {
    service.animate();
    float targetFan=paused || driveSpeed()==0?0:parked()?4:8+Math.min(256,Math.abs(driveSpeed()))*.04f;
    fanSpeed=net.minecraft.util.Mth.approach(fanSpeed,targetFan,1.2f);
    fanAngle=(fanAngle+fanSpeed)%360;
    lastLeft=leftTrack; lastRight=rightTrack;
    leftTrack=manual()?pilot.left:CrawlerPilot.Suspension.FLAT;
    rightTrack=manual()?pilot.right:CrawlerPilot.Suspension.FLAT;
    oldExtension=feed; oldLift=lift; oldPad=pad; oldSleeve=sleeve;
    pad=net.minecraft.util.Mth.approach(pad,!paused && (ram || phase==Phase.CUT && contact)?1f:0f,.16f);
    oldChargeArm=chargeArm;
    chargeArm=net.minecraft.util.Mth.approach(chargeArm,charging()?1:0,.18f);
    sleeve=net.minecraft.util.Mth.approach(sleeve,linked?1f:0f,.25f);
    feed=net.minecraft.util.Mth.approach(feed,ram?extension:contact?.32f:0f,.14f);
    lift=net.minecraft.util.Mth.approach(lift,headLift(),.14f);
    if (contact && spinning() && (level.getGameTime()&1)==0) {
      var point=position().add(forward().scale(3.55+feed)).add(0,1.98+lift,0);
      var delta=forward().yRot(1.5707964f).scale((level.random.nextFloat()-.5)*2.9);
      var material=Block.stateById(cutState);
      var sound=material.getSoundType();
      boolean metal=sound==SoundType.METAL || sound==SoundType.COPPER || sound==SoundType.ANVIL;
      var hit=point.add(delta).add(0,level.random.nextFloat()-.5,0);
      if(!material.isAir()) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK,material),
          hit.x,hit.y,hit.z,delta.x*.09,.14,delta.z*.09);
      level.addParticle(metal?ParticleTypes.ELECTRIC_SPARK:ParticleTypes.POOF,
          hit.x,hit.y,hit.z,delta.x*.04,.05,delta.z*.04);
    }
    if(active() && !paused && !parked() && driveSpeed()!=0 && level.getGameTime()%40<3) {
      var vent=position().add(forward().scale(-1.58)).add(0,3.12,0);
      level.addParticle(ParticleTypes.CLOUD,vent.x,vent.y,vent.z,0,.055,0);
    }
    if(service.arms(1)>.95f && level.getGameTime()%3==0) {
      var torch=home().relative(facing(),service.travel(service.arms(1))-5.5).relative(facing().getCounterClockWise(),
          level.random.nextBoolean()?1.25:-1.25);
      level.addParticle(ParticleTypes.ELECTRIC_SPARK,torch.x,torch.y+2.15,torch.z,0,.08,.05);
    }
    lastPosition=currentPosition;
    lastYaw=currentYaw;
    lastPitch=pitch;
    pitch=pitchDegrees();
    lastTravel=travel;
    lastSpin=spin;
    currentPosition=position();
    currentYaw=yaw();
    signedTravel = lastPosition == null ? 0 : (float)currentPosition.subtract(lastPosition).dot(forward());
    travel += signedTravel;
    if (lastPosition!=null && !paused && (signedTravel!=0 || turnDelta()>0) && !parked()) {
      var point=currentPosition.subtract(forward().scale(3.1)).add(0,.18,0);
      if ((level.getGameTime()&3)==0) {
        var side=forward().yRot(1.5707964f);
        for(int sign : new int[]{-1,1}) {
          var track=point.add(side.scale(sign*1.5));
          var ground=level.getBlockState(BlockPos.containing(track.add(0,-.5,0)));
          if (!ground.isAir() && ground.getFluidState().isEmpty())
            level.addParticle(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,ground),
                track.x,track.y,track.z,0,.05,0);
        }
      }
    }
    spinSpeed=net.minecraft.util.Mth.approach(spinSpeed,spinning()?Math.abs(driveSpeed())*.1f:0,spinning()?2.4f:1.4f);
    spin+=spinSpeed;
  }
  public boolean manual() { return phase == Phase.DRIVE || phase == Phase.RETRACE; }
  public boolean spinning() { return !paused && (phase == Phase.CUT || phase == Phase.ADVANCE || phase == Phase.DRIVE && (pilot.cutting || ram && !held)); }
  public Vec3 home() { return Vec3.atBottomCenterOf(tip()).relative(facing(),-3.5); }
  public Vec3 position() { return manual() ? pilot.pose.center(home()) : route!=null ? route.position(offset()) : home().relative(facing(),offset()).add(0,plan.rise()==0?0:path().elevation(offset()),0); }
  public float yaw() { return route!=null?route.yaw(offset()):facing().toYRot() + (manual() ? pilot.pose.angle() : 0); }
  public Vec3 forward() { return Vec3.directionFromRotation(0,yaw()); }
  public float reel() { return (float)position().distanceTo(Vec3.atBottomCenterOf(worldPosition)); }
  private int distance, cell, occupied, slots;
  private float work, fraction;
  private boolean paused, singleStep, contact;
  private Runnable clientAudio;
  private long nextUnloadSound;
  private int sirenCooldown;
  private Vec3 sirenAt;
  // Use the server sound broadcast so players outside the block-entity tracking
  // radius can hear the warning. Volume 12 gives the variable-range cue 192 m.
  private void danger(ServerPlayer p,String why) {
    if(sirenCooldown>0 || p==null || p.isCreative() || p.isSpectator()) return;
    if(!(why.startsWith("Unsupported") || why.startsWith("Support floor") || why.startsWith("Repair floor")
        || why.startsWith("Fluid") || why.startsWith("Water") || why.startsWith("Lava")
        || why.startsWith("Cavern") || why.startsWith("Enable Prep") || why.startsWith("Check floor")
        || why.startsWith("Unbreakable") || why.startsWith("Train in") || why.startsWith("Low ceiling"))) return;
    sirenAt=position().add(0,2,0);
    sirenCooldown=160;
    siren();
  }
  private void siren() {
    level.playSound(null,sirenAt.x,sirenAt.y,sirenAt.z,CrawlerSound.WARNING.event(),
        net.minecraft.sounds.SoundSource.BLOCKS,12f,sirenCooldown==140?.79f:1f);
  }
  public boolean cuttingBlock() { return contact; }
  public float signedTravelDelta() { return signedTravel; }
  public float turnDelta() {
    return lastPosition == null ? 0 : Math.abs(net.minecraft.util.Mth.wrapDegrees(currentYaw-lastYaw));
  }
  private void unloaded() {
    long now = level.getGameTime();
    if (now < nextUnloadSound) return;
    nextUnloadSound = now + 62; // One discharge per clip, even with a funnel extracting every tick.
    CrawlerSound.UNLOAD.atDock(this,.56f);
  }
  private static final String UNLOAD_VAULT = "Unload vault";
  private static final String STEP_COMPLETE = "Step complete. Step again or resume";
  private String reason = "";
  public boolean warning() {
    return paused ? !STEP_COMPLETE.equals(reason)
        : (phase == Phase.RETURN || phase == Phase.RETRACE) && UNLOAD_VAULT.equals(reason);
  }
  private final ItemStackHandler cargo = new ItemStackHandler(1) {
    protected void onContentsChanged(int slot) { recount(); setChanged(); }
  };
  private final List<ItemStack> overflow = new ArrayList<>();
  final IItemHandler output = new IItemHandler() {
    public int getSlots() { return cargo.getSlots(); }
    public int getSlotLimit(int i) { return cargo.getSlotLimit(i); }
    public boolean isItemValid(int i, ItemStack s) { return false; }
    public ItemStack insertItem(int i, ItemStack s, boolean simulate) { return s; }
    public ItemStack getStackInSlot(int i) { return parked() ? cargo.getStackInSlot(i) : ItemStack.EMPTY; }
    public ItemStack extractItem(int i, int n, boolean simulate) {
      if (!parked() || isRemoved()) return ItemStack.EMPTY;
      var stack = cargo.extractItem(i,n,simulate);
      if (!simulate && !stack.isEmpty()) { unloaded(); stow(); sync(); }
      return stack;
    }
  };

  public CrawlerMotor(BlockPos pos, BlockState state) {
    super(CrawlerDock.MOTOR.get(), pos, state);
  }
  @Override public float calculateStressApplied() { return lastStressApplied = 16; }
  public Direction facing() { return getBlockState().getValue(CrawlerDock.HORIZONTAL_FACING); }
  public BlockPos tip() { return worldPosition.relative(facing().getCounterClockWise(),2).relative(facing(),9); }
  private CrawlerCut path() {
    if (cut == null || cut.forward != facing() || !cut.plan.equals(plan)) cut = new CrawlerCut(tip(),facing(),plan);
    return cut;
  }
  Set<BlockPos> reserved() {
    return manual() || ready() ? pilot.footprint : route!=null?route.volume:path().volume;
  }
  public Phase phase() { return phase; }
  private void park() {
    completed=!cancelled && total>0 && metres==total;
    tools.clear();
    winching=false; blockedTicks=0;
    route=null;
    sideTarget=null;
    lined=0;
    phase = Phase.PARKED;
    frontier=-1;
    CrawlerSound.DOCK_LOCK.atDock(this,.68f);
  }
  public boolean parked() { return ready() || waitingForUnload(); }
  public boolean paused() { return paused; }
  public UUID machine() { return id; }
  public float offset() { return distance + fraction; }
  public int row() { return Math.min(4,cell/plan.width()); }
  public int occupied() { return occupied; }
  public int slots() { return slots; }
  public String reason() { return reason; }
  private boolean active() { return phase != Phase.EMPTY && !ready(); }
  private int lastSignal;
  int cargoSignal() { return occupied==0?0:1+14*occupied/Math.max(1,slots); }
  private void recount() {
    occupied = items = 0;
    var counts=new LinkedHashMap<Integer,Integer>();
    for (int i=0;i<cargo.getSlots();i++) {
      var stack = cargo.getStackInSlot(i);
      if (stack.isEmpty()) continue;
      occupied++;
      items+=stack.getCount();
      int id=Item.getId(stack.getItem());
      counts.merge(id,stack.getCount(),Integer::sum);
    }
    // Counts only. Container contents and other item components stay on the server.
    summary=new int[counts.size()*2];
    int cursor=0;
    for (var entry:counts.entrySet()) {
      summary[cursor++]=entry.getKey();
      summary[cursor++]=entry.getValue();
    }
  }
  void sync() { setChanged(); sendData(); }
  private void stow() {
    for (var it = overflow.listIterator(); it.hasNext();) {
      var left = ItemHandlerHelper.insertItemStacked(cargo,it.next(),false);
      if (left.isEmpty()) it.remove();
      else { it.set(left); break; }
    }
  }
  boolean allowed(ServerPlayer p) {
    return (p.getUUID().equals(owner) || p.hasPermissions(2)) && p.mayBuild()
        && !p.isSpectator() && level.mayInteract(p,worldPosition);
  }
  String install(ServerPlayer p, ItemStack stack) {
    if (phase != Phase.EMPTY) return "XL8 already installed";
    String problem = pilot.check(this,p,CrawlerPilot.Pose.HOME,false,true);
    if (!problem.isEmpty()) return problem;
    slots = Math.max(1,AllConfigs.server().logistics.vaultCapacity.get());
    cargo.setSize(slots);
    stack.consume(1,p);
    owner = p.getUUID();
    park();
    CrawlerDock.reserve(this,true);
    sync();
    return "XL8 fitted • Use the Camera Remote on this dock, then right-click in the air.";
  }
  String bounds() {
    return "Cut " + path().at(1,-2,0).toShortString() + " to " + path().at(8,2,4).toShortString();
  }
  // Keeping the chassis on the left rail puts the kinetic input between tracks.
  // Lock the two-block offset for the entire job, including unload and reload.
  public boolean pairedRails() {
    var other=tip().relative(facing().getClockWise(),4);
    if (!level.hasChunkAt(tip()) || !level.hasChunkAt(other)) return false;
    var rail=facing().getAxis()==Direction.Axis.X?MineTrack.get().east():MineTrack.get().south();
    return level.getBlockState(tip())==rail && level.getBlockState(other)==rail;
  }
  String preview(ServerPlayer player,boolean twin) {
    if (active()) return status();
    return preview(player,new CrawlerCut(tip(),facing(),new CrawlerPlan(8,0,twin,false,twin)));
  }
  private String preview(ServerPlayer player,CrawlerCut route) {
    if (CrawlerDock.busy(player.serverLevel(),route.volume,this)) return "Another crawler is working here";
    return route.scan(this,player.serverLevel(),player,0,false,true);
  }
  String status() {
    return (wireless()?"Battery "+batteryPercent()+"% | ":"Tether | ") + (paused ? "Paused " : "") + phase + (manual() ? " " + Math.round(reel()) + " m | " : " " + distance + "/" + (route==null?plan.length():route.length) + " | ") + Math.round(Math.abs(driveSpeed()))
        + " RPM | " + occupied + "/" + slots + " slots " + reason;
  }
  String interact(ServerPlayer p) {
    if (phase == Phase.EMPTY) return "Clear 5 wide × 11 long × 6 high. Use the XL8 kit here, then link a remote.";
    if (active() && !(waitingForUnload() && p.isShiftKeyDown())) return control(p,p.isShiftKeyDown() ? CrawlerPackets.Action.RECALL :
        paused ? CrawlerPackets.Action.RESUME : CrawlerPackets.Action.PAUSE);
    if (!allowed(p)) return "Owner only";
    if (p.isShiftKeyDown() || occupied>0) return collect(p);
    return control(p,CrawlerPackets.Action.START);
  }
  private String collect(ServerPlayer p) {
    if (!parked() || !p.canInteractWithBlock(worldPosition,1)) return "Stand beside the parked XL8";
    for (int i=0;i<cargo.getSlots();i++) {
      ItemStack stack = cargo.getStackInSlot(i).copy();
      int count = stack.getCount();
      if (count == 0) continue;
      var remainder = ItemHandlerHelper.insertItemStacked(
          new net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper(p.getInventory()),stack,false);
      if (!cargo.extractItem(i,count - remainder.getCount(),false).isEmpty()) unloaded();
    }
    stow();
    sync();
    return occupied>0?"More cargo in vault • Make room in your inventory":status();
  }
  public String control(ServerPlayer p, CrawlerPackets.Action action) {
    return control(p,action,CrawlerPlan.DEFAULT);
  }
  public String control(ServerPlayer p, CrawlerPackets.Action action,CrawlerPlan requested) {
    if (phase == Phase.EMPTY) return "Install XL8 first";
    if (action != CrawlerPackets.Action.PAUSE && !allowed(p)) return "Owner only";

    switch (action) {
      case COLLECT -> { return collect(p); }
      case POWER_MODE, EJECT_BATTERY -> {
        if(!ready() || !hasBattery()) return "Fit a battery to a parked XL8 first";
        if(action==CrawlerPackets.Action.EJECT_BATTERY) {
          if(!p.canInteractWithBlock(worldPosition,1)) return refuse("Stand beside the dock to eject");
          p.getInventory().placeItemBackInInventory(battery.release());
        } else {
          if(!wireless() && batteryPercent()==0) return "Charge at a powered dock first";
          battery.toggle();
        }
        reason="";
        failed=false;
        sync();
        return status();
      }
      case REMOVE_TRACK, REMOVE_FRAME, REMOVE_CARGO, REMOVE_BIT, REMOVE_REEL, REMOVE_VEIN, REMOVE_SILK, REMOVE_FORTUNE, REMOVE_CRUSHER -> {
        return removePart(p,CrawlerRack.Module.valueOf(action.name().substring(7)));
      }
      case TRACK, FRAMES, OUTPUT, REFUND -> {
        if (!ready() && !(action==CrawlerPackets.Action.REFUND && (building() || route!=null) && paused)) return refuse("Park before changing the build");
        if (action==CrawlerPackets.Action.TRACK) rack.toggleRails();
        if (action==CrawlerPackets.Action.FRAMES) rack.cycleFrames();
        if (action==CrawlerPackets.Action.OUTPUT) rack.cycleOutput();
        if (action==CrawlerPackets.Action.REFUND && ready()) service.collect(p);
        if (action==CrawlerPackets.Action.REFUND) rack.collect(stack->p.getInventory().placeItemBackInInventory(stack),route!=null);
        reason="";
        sync();
        return status();
      }
      case RAM_LOW, RAM_LEVEL, RAM_HIGH -> {
        return hydraulic(p,action==CrawlerPackets.Action.RAM_LOW?-1:action==CrawlerPackets.Action.RAM_HIGH?1:0);
      }
      case RETRACT -> {
        if (ram) {
          retract();
          if (pilot.atHome()) park();
          reason="";
          sync();
        }
        return status();
      }
      case LIGHTS -> { lights=!lights; sync(); return status(); }
      case START, STEP -> {
        if(service.busy()) return "Servicing XL8";
        if (manual() || route!=null) return status();
        if (action == CrawlerPackets.Action.STEP && paused && (phase==Phase.CUT || phase==Phase.ADVANCE)) break;
        if (!ready()) return status();
        if (coupling.busy()) return refuse("Disconnect the cargo interface first");
        if (requested.length()>cutRange()) return refuse("Fit the extended reel");
        if (requested.twin() && requested.paired()!=pairedRails()) return refuse("Rails changed. Reopen the remote");
        var route=new CrawlerCut(tip(),facing(),requested);
        String problem = preview(p,route);
        if (!problem.isEmpty()) { danger(p,problem); return refuse(problem); }
        if (driveSpeed() == 0) return refuse(powerHint());
        if (!overflow.isEmpty() || full()) return refuse("Unload vault first");
        CrawlerDock.reserve(this,true);
        cut=route;
        beginJob(requested.length()*requested.passes());
        plan=requested;
        setPass(0);
        frontier=-1;
        phase = Phase.CUT;
        distance = cell = 0;
        work = fraction = 0;
      }
      case PAUSE -> {
        if (!active()) { jobs.hold("Queue stopped"); return status(); }
        stop("Emergency stop");
        return status();
      }
      case RESUME -> { if (!paused || !active()) return status(); }
      case WINCH, RECALL -> {
        jobs.hold("Queue recalled");
        if(active()) { cancelled=true; tools.clear(); }
        retract();
        nextPass=waitingStock=false;
        buildRow=0;
        winching=action==CrawlerPackets.Action.WINCH && active() && !waitingForUnload();
        winchTick=0;
        if (!active()) return status();
        frontier=-1;
        if (waitingForUnload()) { park(); paused=false; reason="Cycle cancelled"; pilot.reserveAt(this); sync(); return status(); }
        if(route!=null) { lined=0; sideTarget=null; }
        if (manual()) { pilot.release(); phase = Phase.RETRACE; }
        else phase = Phase.RETURN;
      }
      default -> { return status(); }
    }
    owner = p.getUUID();
    if (action!=CrawlerPackets.Action.RESUME || STEP_COMPLETE.equals(reason))
      singleStep = action == CrawlerPackets.Action.STEP;
    paused = false;
    reason = "";
    sync();
    return status();
  }
  private boolean full() {
    if (occupied < slots) return false;
    for (int i=0;i<slots;i++) {
      var stack = cargo.getStackInSlot(i);
      if (stack.getCount() < Math.min(stack.getMaxStackSize(),cargo.getSlotLimit(i))) return false;
    }
    return true;
  }
  private String refuse(String message) {
    if(ready()) { failed=true; completed=false; }
    if (!message.equals(reason)) { reason = message; sync(); }
    return message;
  }
  private void stop(String why) {
    if(owner!=null && level instanceof ServerLevel l) danger(l.getServer().getPlayerList().getPlayer(owner),why);
    retract();
    winching=false;
    pilot.release();
    paused = true;
    reason = why;
    sync();
  }
  private void back(String why) {
    sideTarget=null;
    retract();
    frontier=!manual() && (route!=null || plan.cycle()) && UNLOAD_VAULT.equals(why) ? distance : -1;
    phase = manual() ? Phase.RETRACE : Phase.RETURN;
    pilot.release();
    reason = why;
    work = 0;
    sync();
  }
  String loadPart(ServerPlayer p,ItemStack stack) {
    if (!allowed(p) || phase==Phase.EMPTY) return "Install your XL8 first";
    var m=CrawlerRack.module(stack);
    if (m==null) {
      if (CrawlerRack.supply(stack)==null) return "Fit construction equipment first";
      int n=rack.deposit(stack);
      sync();
      return n+" added to construction stock";
    }
    if (!ready() || coupling.busy()) return "Park and disconnect the XL8 first";
    if (rack.has(m)) return "Already fitted";
    if (m==CrawlerRack.Module.SILK && (rack.has(CrawlerRack.Module.FORTUNE) || rack.has(CrawlerRack.Module.CRUSHER))
        || (m==CrawlerRack.Module.FORTUNE || m==CrawlerRack.Module.CRUSHER) && rack.has(CrawlerRack.Module.SILK))
      return "Silk Touch cannot be combined with Fortune or the Crusher";
    if (m==CrawlerRack.Module.CARGO && (items>0 || !overflow.isEmpty())) return "Empty the vault first";
    rack.toggle(m);
    stack.consume(1,p);
    if (m==CrawlerRack.Module.CARGO) { slots+=18; cargo.setSize(slots); }
    reason="";
    sync();
    return "Fitted "+m.item().getDescription().getString();
  }

  private String removePart(ServerPlayer p,CrawlerRack.Module m) {
    if (!ready() || coupling.busy()) return refuse("Park and disconnect first");
    if (!rack.has(m)) return status();
    if (m==CrawlerRack.Module.CARGO && (items>0 || !overflow.isEmpty())) return refuse("Empty the vault first");
    if (m==CrawlerRack.Module.CARGO) { slots-=18; cargo.setSize(slots); }
    rack.toggle(m);
    p.getInventory().placeItemBackInInventory(new ItemStack(m.item()));
    if (m==CrawlerRack.Module.REEL && plan.length()>rack.range()) plan=CrawlerPlan.DEFAULT;
    reason="";
    sync();
    return status();
  }

  String supply(ServerPlayer p,ItemStack stack) {
    if (!allowed(p) || !stack.is(Items.COBBLESTONE)) return "Owner only";
    if (!paused || (phase!=Phase.CUT && phase!=Phase.ADVANCE) || !plan.prep()) return "Pause a Prep cut to supply cobblestone";
    var left=ItemHandlerHelper.insertItemStacked(cargo,stack.copy(),false);
    int count=stack.getCount()-left.getCount();
    stack.shrink(count);
    sync();
    return count+" cobblestone supplied";
  }

  // One placement per tick, bottom up. A refused placement restores air and costs nothing.
  private boolean prepare(ServerLevel l,ServerPlayer p) {
    int i=distance+1;
    for (int x=-plan.radius();x<=plan.radius();x++) {
      var base=path().at(i,x+plan.shift(),path().floor[i]);
      var ground=CrawlerTerrain.footing(l,p,base).cell();
      if (ground.unsafe(plan.prep()) || phase==Phase.REJOIN && ground.cost()>0) {
        stop("Check floor at "+base.below().toShortString());
        return false;
      }
      if (ground.cost()==0) continue;
      var b=base.below(ground.cost());
      if(jobs.blocked(l,b)) { stop("Protected at "+b.toShortString()); return false; }
      int slot=0;
      while (slot<slots && !cargo.getStackInSlot(slot).is(Items.COBBLESTONE)
          && !cargo.getStackInSlot(slot).is(Items.COBBLED_DEEPSLATE)) slot++;
      if (slot==slots) {
        stop("Use cobblestone on the dock, then Resume");
        return false;
      }
      var state=((BlockItem)cargo.getStackInSlot(slot).getItem()).getBlock().defaultBlockState();
      if (!l.isUnobstructed(state,b,net.minecraft.world.phys.shapes.CollisionContext.empty())) {
        stop("Clear floor at "+b.toShortString());
        return false;
      }
      var snapshot=BlockSnapshot.create(l.dimension(),l,b);
      if (!l.setBlock(b,state,Block.UPDATE_KNOWN_SHAPE)) {
        stop("Cannot fill "+b.toShortString());
        return false;
      }
      if (EventHooks.onBlockPlace(p,snapshot,Direction.UP) || isRemoved() || paused || l.getBlockState(b)!=state) {
        if (l.getBlockState(b)==state) snapshot.restore();
        stop("Placement denied at "+b.toShortString());
        return false;
      }
      cargo.extractItem(slot,1,false);
      l.sendBlockUpdated(b,snapshot.getState(),state,Block.UPDATE_ALL);
      l.updateNeighborsAt(b,state.getBlock());
      sync();
      return false;
    }
    return true;
  }

  private boolean vein(ServerLevel l,ServerPlayer p,float rpm) {
    if (!rack.has(CrawlerRack.Module.VEIN)) return false;
    var b=tools.target(l,p,route==null?OreSurvey.Policy.OFF:route.spec.ore());
    if(b==null) return false;
    if(route!=null && CreateTraffic.trainIn(l,route.bed)) { stop("Train in route"); return true; }
    if(cutBlock(l,p,b,rpm)) { tools.taken(b); sync(); }
    return true;
  }

  private boolean faceBlock(ServerLevel l,ServerPlayer p,BlockPos b,float rpm) {
    var state=l.getBlockState(b);
    if(!cutBlock(l,p,b,rpm)) return false;
    // A planned side bore owns its own ore targets and budget.
    if(rack.has(CrawlerRack.Module.VEIN) && (route==null || route.bores[distance+1]==null))
      tools.start(b,state,route==null?facing():route.direction[distance+1]);
    return true;
  }

  private void mine(ServerLevel l, ServerPlayer p, float rpm) {
    if(vein(l,p,rpm)) return;
    boolean newSlice = cell == 0 && work == 0;
    int start = strokePath().start[distance], size = strokePath().start[distance+1]-start;
    // Revisit fallen gravel or a changed cell before advancing the chassis.
    while (cell < size && CrawlerCut.clear(l.getBlockState(strokePath().cells.get(start+cell)))) cell++;
    if (cell == size) {
      if (plan.area() && !prepare(l,p)) return;
      cell = 0;
      phase = Phase.ADVANCE;
      sync();
      return;
    }
    BlockPos b = strokePath().cells.get(start + cell);
    if (faceBlock(l,p,b,rpm)) { cell++; sync(); }
    else if (newSlice && work > 0) sync(); // First contact with a slow block.
  }

  private boolean cutBlock(ServerLevel l, ServerPlayer p, BlockPos b, float rpm) {
    BlockState s = l.getBlockState(b);
    if(jobs.protectedAt(b,s)) { stop("Protected at "+b.toShortString()); return false; }
    cutState=Block.getId(s);
    if ((work += rpm/(rack.has(CrawlerRack.Module.BIT)?32f:64f)) < Math.max(1,s.getDestroySpeed(l,b)*3.3f)) {
      setChanged();
      return false;
    }
    work = 0;

    String problem = CrawlerCut.hazard(l,p,b,s);
    if (!problem.isEmpty()) { stop(problem + " at " + b.toShortString()); return false; }
    if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l,b,s,p)).isCanceled()
        || l.getBlockState(b) != s || isRemoved() || paused) { stop("Protected at " + b.toShortString()); return false; }
    // Build loot with the actual block entity so packed storage can retain its data.
    // Loose contents are released by the block's own removal hook. Never copy an inventory twice.
    var entity = s.hasBlockEntity() ? l.getBlockEntity(b) : null;
    var drops = l.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)
        ? Block.getDrops(s,l,b,entity,p,CrawlerTools.pick(l,rack)) : List.<ItemStack>of();
    if(rack.has(CrawlerRack.Module.CRUSHER) && entity==null) drops=CrawlerTools.crush(l,drops);
    // Simulate the entire batch together. Multiple drops may compete for the last slot.
    var trial = new ItemStackHandler(slots);
    for (int i=0;i<slots;i++) trial.setStackInSlot(i,cargo.getStackInSlot(i).copy());
    for (var stack : drops) if (!ItemHandlerHelper.insertItemStacked(trial,stack.copy(),false).isEmpty()) {
      if (occupied==0) stop("Drop too large for vault at "+b.toShortString());
      else back(UNLOAD_VAULT);
      return false;
    }
    if (l.getBlockState(b) != s || (entity != null && l.getBlockEntity(b) != entity)
        || !s.onDestroyedByPlayer(l,b,p,true,s.getFluidState()) || l.getBlockState(b) == s) {
      stop("Cannot break " + b.toShortString());
      return false;
    }
    service.cut();
    mined++;
    ProductionLedger.get(l).cut(l.getGameTime(),getBlockPos(),s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES),
        drops.stream().mapToInt(ItemStack::getCount).sum());
    recordDrops(drops);
    s.getBlock().destroy(l,b,s);
    l.levelEvent(2001,b,Block.getId(s));
    for (var stack : drops) if (!stack.isEmpty()) overflow.add(stack);
    stow();

    if (!overflow.isEmpty() || full()) back(UNLOAD_VAULT);
    return true;
  }

  // A heartbeat carries intent only. Neither pose nor a target block comes from the client.
  void steer(ServerPlayer p, InteractionHand hand, int throttle, int turn, boolean drill) {
    steer(p,hand,throttle,turn,drill,2);
  }
  void steer(ServerPlayer p, InteractionHand hand, int throttle, int turn, boolean drill,int gear) {
    if(service.busy()) return;
    if (ram || gear<0 || gear>2) return;
    if (Math.abs(throttle)>1 || Math.abs(turn)>1 || !allowed(p)
        || CrawlerRemote.find(p,p.getItemInHand(hand)) != this) return;
    if (throttle<=0 || drill) blockedTicks=0;
    if (throttle==0 && turn==0) {
      if (phase==Phase.DRIVE && pilot.lease>0) { pilot.brake(); work=0; sync(); }
      return;
    }
    if (ready()) {
      if (coupling.busy()) { refuse("Disconnect the cargo interface first"); return; }
      if (driveSpeed()==0) { refuse(powerHint()); return; }
      owner=p.getUUID();
      beginJob(0);
      phase=Phase.DRIVE;
      paused=false;
      reason="";
      pilot.reset();
      pilot.reserveAt(this);
      CrawlerDock.reserve(this,true);
    }
    if (phase!=Phase.DRIVE || paused || !p.getUUID().equals(owner)) return;
    drivingHand=hand;
    pilot.gear=gear;
    pilot.lease=10;
    pilot.throttle=throttle;
    pilot.turn=turn;
    pilot.cutting=drill && throttle>0 && turn==0;
  }

  private void drive(ServerLevel l,ServerPlayer p,float rpm) {
    if (ram) { stroke(l,p,rpm); return; }
    boolean returning = phase==Phase.RETRACE;
    if (returning && pilot.atHome()) {
      pilot.reset();
      park();
      work=0;
      pilot.reserveAt(this);
      sync();
      return;
    }
    if (!returning) {
      if (pilot.lease==0) return;
      if (--pilot.lease==0 || drivingHand==null || CrawlerRemote.find(p,p.getItemInHand(drivingHand))!=this) {
        pilot.release(); work=0;
        if (reason.equals("Cutter contact")) reason="";
        sync(); return;
      }
      if (pilot.full()) { back("Rewinding route"); return; }
      if (pilot.cutting && (full() || !overflow.isEmpty())) { back(UNLOAD_VAULT); return; }
    }
    if (headOccupied(l,p,rpm)) return;
    var next=pilot.next(facing().toYRot(),rpm,returning);
    if (!returning && pilot.turn==0 && pilot.throttle==0 && pilot.velocity==0) {
      pilot.release(); sync(); return;
    }
    var prior=pilot.target;
    String problem=pilot.check(this,p,next,!returning && pilot.cutting,false);
    if (!problem.isEmpty()) {
      danger(p,problem);
      if (returning) stop(problem);
      else {
        pilot.velocity=0; work=0;
        // A sustained hang-up releases one tread sample, never digging on the way back.
        if (pilot.throttle>0 && !pilot.cutting && problem.startsWith("Unsupported") && !pilot.atHome()
            && ++blockedTicks>=12) {
          blockedTicks=0;
          if (pilot.check(this,p,pilot.next(facing().toYRot(),rpm,true),false,false).isEmpty()
              && pilot.roll(this,l,p)) {
            pilot.move(pilot.grounded,true);
            CrawlerHead.runOver(this,l,p);
            stop("Backed off edge. Steer or winch");
            return;
          }
        }
        refuse(problem);
      }
      return;
    }
    blockedTicks=0;
    reason="";
    if (pilot.target!=null) {
      if (!pilot.target.equals(prior)) work=0;
      cutBlock(l,p,pilot.target,rpm);
    } else {
      work=0;
      if (returning || !pilot.pose.equals(pilot.grounded)) {
        if (!pilot.roll(this,l,p)) { stop("Protected obstacle"); return; }
        pilot.move(pilot.grounded,returning);
        CrawlerHead.runOver(this,l,p);
      }
    }
    sync();
  }

  private boolean headOccupied(ServerLevel l, ServerPlayer p, float rpm) {
    if (spinning() && CrawlerHead.engaged(this,l,p,rpm)) {
      pilot.velocity=0;
      if (!reason.equals("Cutter contact")) { reason="Cutter contact"; sync(); }
      return true;
    }
    if (reason.equals("Cutter contact")) { reason=""; sync(); }
    return false;
  }

  @Override public void tick() {
    super.tick();
    if (level.isClientSide) {
      if (phase != Phase.EMPTY) {
        animate();
        if (clientAudio == null) clientAudio = new terramines.client.CrawlerAudio(this);
        clientAudio.run();
      }
      return;
    }
    if (!(level instanceof ServerLevel l)) return;
    if(sirenCooldown>0 && (--sirenCooldown==140 || sirenCooldown==120)) siren();
    if(--gantryTimer<=0) {
      gantryTimer=10;
      boolean blocked=!roofClear(l);
      if(folded!=blocked) { folded=blocked; sync(); }
    }
    if(lastSignal!=cargoSignal()) {
      lastSignal=cargoSignal();
      l.updateNeighbourForOutputSignal(worldPosition,getBlockState().getBlock());
    }
    if (rack.output()==0 || coupling.direct()
        || CrawlerCoupling.receiver(l,unloaderPos(),facing())) coupling.tick(l,this);
    else {
      if (coupling.attached()) coupling.disconnect();
      coupling.idle();
      rack.unload(l,this);
    }
    if (linked!=coupling.attached()) {
      linked=coupling.attached();
      if (!linked && reason.equals("Disconnect the cargo interface first")) reason="";
      sync();
    }
    if(parked() && gantry()) battery.tick(this,false);
    service.tick();
    jobs.tick(l,coupling.busy() || !overflow.isEmpty());
    if(service.enabled() && phase!=Phase.EMPTY) {
      var here=position();
      if(previousWear!=null) service.moving(Math.min(.5,here.distanceTo(previousWear)));
      previousWear=here;
    } else previousWear=null;
    if (!active() || paused || service.busy()) return;
    float rpm = Math.min(256,Math.abs(driveSpeed()));
    if (winching) {
      // A ratchet can recover the machine without kinetic power. Same collision checks as recall.
      if (++winchTick%3!=0) return;
      rpm=64;
    }
    if (rpm == 0) { stop(wireless()?powerHint():"No power"); return; }
    var p = l.getServer().getPlayerList().getPlayer(owner);
    if (p == null || !p.isAlive() || p.level() != l || !allowed(p)) { stop("Operator unavailable"); return; }
    runTicks++;
    if(!waitingForUnload() && !waitingStock && !winching
        && (phase!=Phase.DRIVE || pilot.lease>0 && (pilot.throttle!=0 || pilot.turn!=0 || pilot.velocity!=0) || ram && !held)) {
      battery.tick(this,true);
      service.running();
    }
    if(!winching && phase!=Phase.RETURN && phase!=Phase.RETRACE) rpm*=service.efficiency();
    if (manual()) { drive(l,p,rpm); return; }
    if (waitingForUnload()) {
      // Extraction remains available while paused. Only an empty, running dock can redeploy.
      if (occupied>0 || !overflow.isEmpty() || coupling.busy()) return;
      if (CrawlerDock.busy(l,reserved(),this)) { stop("Another XL8 in path"); return; }
      phase=frontier>0?Phase.REJOIN:Phase.CUT;
      if (frontier==0) frontier=-1;
      reason="";
      sync();
      return;
    }
    if (waitingStock && --stockDelay>0) return;
    if(route!=null) { followRoute(l,p,rpm); return; }
    String hazard = path().scan(this,l,p,distance,phase==Phase.RETURN,false);
    if (!hazard.isEmpty()) { stop(hazard); return; }
    if (headOccupied(l,p,rpm)) return;
    if (phase==Phase.CUT) {
      mine(l,p,rpm);
      return;
    }
    float previous=offset();
    float delta=Math.min(0.2f,rpm/1280f);
    if (phase==Phase.ADVANCE || phase==Phase.REJOIN) {
      if (plan.area() && !prepare(l,p)) return;
      for (int n=strokePath().start[distance];n<strokePath().start[distance+1];n++) {
        var b=strokePath().cells.get(n);
        var state=l.getBlockState(b);
        if (!CrawlerCut.clear(state)) {
          if (phase==Phase.REJOIN) { stop(CrawlerCut.blocked(b,state)); return; }
          phase=Phase.CUT;
          cell=0;
          sync();
          return;
        }
      }
      if (fraction==0) {
        if (distance==0) for (int i=-7;i<=0;i++) strokePath().flattenLane(this,l,p,i);
        strokePath().flattenLane(this,l,p,distance+1);
      }
      fraction += delta;
      if (fraction >= 1) {
        distance++;
        if(phase==Phase.ADVANCE) metres=route==null?pass*plan.length()+distance:route.layer*route.length+distance;
        fraction=0;
        if (phase==Phase.REJOIN) {
          if (distance>=frontier) { frontier=-1; phase=Phase.CUT; }
        } else {
          phase=Phase.CUT;
          if (distance==plan.length()) {
            nextPass=pass+1<plan.passes();
            if (!nextPass && plan.area() && rack.builds()) buildRow=plan.length();
            back(nextPass?plan.stage(pass)+" complete":"Cut complete");
          }
          else if (singleStep) stop(STEP_COMPLETE);
        }
      }
    } else {
      if (building() && offset()-delta<=buildRow-1+.0001f) {
        String problem=CrawlerBuild.fit(p,this,path(),buildRow);
        if (problem!=null) {
          waitingStock=problem.startsWith("Supply ");
          if (waitingStock) { stockDelay=10; refuse(problem); }
          else stop(problem);
          return;
        }
        waitingStock=false;
        buildRow--;
        reason=building()?"":"Tunnel complete";
      }
      fraction -= delta;
      if (fraction<=0 && distance==0) {
        fraction=0;
        cell=0;
        if (nextPass) {
          setPass(pass+1);
          phase=Phase.CUT;
          reason="";
          if (singleStep) stop(STEP_COMPLETE);
        } else if (frontier>=0) {
          phase=Phase.UNLOAD;
          reason="Waiting for empty vault";
          CrawlerSound.DOCK_LOCK.atDock(this,.68f);
        } else {
          park();
          pilot.reserveAt(this);
        }
      } else if (fraction<0) {
        distance--;
        fraction++;
        strokePath().flattenLane(this,l,p,distance-7);
      }
    }
    if (previous!=offset()) CrawlerHead.runOver(this,l,p);
    sync();
  }

  private boolean routeProblem(String problem) {
    waitingStock=problem.startsWith("Supply ");
    if(problem.isEmpty()) { reason=""; return false; }
    if(waitingStock) { stockDelay=10; refuse(problem); }
    else stop(problem);
    return true;
  }

  // Run one side stroke from the opened slice before sealing its mouth. Recheck
  // the remaining stone on each bite, including after stopping to unload.
  private boolean sideCut(ServerLevel l,ServerPlayer p,float rpm,RouteWorks works,OreSurvey.Bore bore) {
    if(bore==null || sideStep<0) return true;
    if(sideStep>=route.stroke(bore)) {
      sideTarget=null;
      if(routeProblem(works.closeBore(bore))) return false;
      sideStep=-1;
      return true;
    }
    if(CreateTraffic.trainIn(l,route.bed)) { stop("Train in route"); return false; }
    for(int k=1;k<=route.stroke(bore);k++) {
      var b=bore.at(route,k);
      if(!SurveyMenu.loaded(l,b)) { stop("Unloaded at "+b.toShortString()); return false; }
      if(k<=sideStep ? !l.isEmptyBlock(b) : !OreSurvey.safe(l,p,b,route.spec.ore())
          || k>=bore.depth() && !l.getBlockState(b).is(net.neoforged.neoforge.common.Tags.Blocks.ORES)) {
        stop("Check side cut at "+b.toShortString()); return false;
      }
      if(!l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new net.minecraft.world.phys.AABB(b),
          e->e.isAlive() && !e.isSpectator()).isEmpty()) {
        stop("Move away from side cut "+b.toShortString()); return false;
      }
    }
    var b=bore.at(route,sideStep+1);
    if(!b.equals(sideTarget)) { sideTarget=b; sync(); return false; }
    boolean ore=l.getBlockState(b).is(net.neoforged.neoforge.common.Tags.Blocks.ORES);
    if(cutBlock(l,p,b,rpm)) {
      sideStep++;
      if(ore) sideOres++;
      sideTarget=null;
      sync();
    }
    return false;
  }

  // A route is a single full-profile job. The same distance cursor runs backwards
  // for unloading, winching and construction. Only the final return places track.
  private void followRoute(ServerLevel l,ServerPlayer p,float rpm) {
    var works=new RouteWorks(this,route,p);
    String cable=wireless()?"":CableGuide.update(this,p);
    if(!cable.isEmpty()) { stop(cable); return; }
    if(!wireless() && phase!=Phase.RETURN && !rack.gather(p,this,CrawlerRack.Supply.RELAY,route.relays(rack.range()))) {
      routeProblem("Supply cable relay at dock"); return;
    }
    if (headOccupied(l,p,rpm)) return;
    float delta=Math.min(.2f,rpm/1280f);
    if(phase==Phase.CUT) {
      int next=distance+1;
      if(lined<next) {
        if(routeProblem(works.clearance(distance)) || routeProblem(works.prepare(next))) return;
        lined=next;
        sync();
      }
      if(full() || !overflow.isEmpty()) { back(UNLOAD_VAULT); return; }
      if(vein(l,p,rpm)) return;
      var cells=route.row(next).cells;
      while(cell<cells.size()) {
        var b=cells.get(cell);
        if(!SurveyMenu.loaded(l,b)) { stop("Unloaded at "+b.toShortString()); return; }
        if(!CrawlerCut.clear(l.getBlockState(b))) {
          if(CreateTraffic.trainIn(l,route.bed)) { stop("Train in route"); return; }
          if(faceBlock(l,p,b,rpm)) { cell++; sync(); }
          return;
        }
        cell++;
      }
      if(!sideCut(l,p,rpm,works,route.bores[next])) return;
      phase=Phase.ADVANCE;
      cell=0;
      sync();
      return;
    }
    if(routeProblem(works.clearance(phase==Phase.RETURN && lined==route.length && route.lastLayer() && rack.builds() && frontier<0?Math.min(distance,buildRow):distance))) return;
    float previous=offset();
    if(phase==Phase.RETURN) {
      if(building() && offset()-delta<=buildRow-1+.0001f) {
        if(routeProblem(works.finish(buildRow))) return;
        buildRow--;
      }
      fraction-=delta;
      if(distance==0 && fraction<=0) {
        fraction=0;
        if(frontier>=0) {
          phase=Phase.UNLOAD;
          reason="Waiting for empty vault";
          CrawlerSound.DOCK_LOCK.atDock(this,.68f);
        } else {
          boolean complete=lined==route.length && buildRow==0;
          if(complete && !route.lastLayer()) {
            route=route.nextLayer();
            lined=sideStep=cell=0;
            phase=Phase.CUT;
            reason="";
            sync();
            return;
          }
          park();
          reason=complete?"Route complete":"Recalled";
          pilot.reserveAt(this);
        }
      } else if(fraction<0) { distance--; fraction++; }
    } else {
      for(var b:route.row(distance+1).cells) {
        if(!SurveyMenu.loaded(l,b)) { stop("Unloaded at "+b.toShortString()); return; }
        var state=l.getBlockState(b);
        if(!CrawlerCut.clear(state)) {
          if(phase==Phase.REJOIN) { stop(CrawlerCut.blocked(b,state));return; }
          phase=Phase.CUT;
          cell=0;
          sync();
          return;
        }
        if(!state.isAir()) {
          CrawlerCut.flatten(this,l,p,b);
          if(!l.isEmptyBlock(b)) { stop("Protected at "+b.toShortString());return; }
        }
      }
      for(var b:route.row(distance+1).bases) if(!CrawlerCut.support(l,b.below())) {
        stop("Repair floor at "+b.below().toShortString());return;
      }
      fraction+=delta;
      if(fraction>=1) {
        distance++;
        if(phase==Phase.ADVANCE) metres=route==null?pass*plan.length()+distance:route.layer*route.length+distance;
        fraction=0;
        if(phase==Phase.REJOIN) {
          if(distance>=frontier) { frontier=-1; phase=Phase.CUT; }
        } else if(distance==route.length) {
          buildRow=rack.builds() && route.lastLayer()?route.length:0;
          back("Cut complete");
        } else { sideStep=0; phase=Phase.CUT; }
      }
    }
    if(previous!=offset()) CrawlerHead.runOver(this,l,p);
    sync();
  }

  @Override public void initialize() {
    super.initialize();
    if (level instanceof ServerLevel && phase!=Phase.EMPTY) {
      CrawlerDock.reserve(this,true);
      if (manual() || parked()) pilot.reserveAt(this);
    }
  }
  @Override public void invalidate() {
    coupling.disconnect();
    if (level instanceof ServerLevel) CrawlerDock.reserve(this,false);
    super.invalidate();
  }
  void recover() {
    if (phase == Phase.EMPTY) return;
    if(route!=null && level instanceof ServerLevel l)
      for(int i=8;i<=route.length;i+=8) CableGuide.remove(this,l,route.center[i]);
    phase = Phase.EMPTY;
    CrawlerDock.reserve(this,false);
    if(hasBattery()) Block.popResource(level,worldPosition,battery.release());
    service.drop();
    rack.drop(stack->Block.popResource(level,worldPosition,stack));
    Block.popResource(level,worldPosition,new ItemStack(CrawlerDock.KIT.get()));
    for (int i=0;i<cargo.getSlots();i++) Block.popResource(level,worldPosition,cargo.extractItem(i,64,false));
    for (var stack : overflow) Block.popResource(level,worldPosition,stack);
    overflow.clear();
  }

  @Override protected void write(CompoundTag t, HolderLookup.Provider access, boolean packet) {
    super.write(t,access,packet);
    t.putUUID("Machine",id);
    t.putBoolean("Finished",completed);
    t.putBoolean("Cancelled",cancelled);
    t.putBoolean("StartFailed",failed);
    if(!packet) {
      t.putInt("JobMined",mined);
      t.putInt("JobDrops",produced);
      t.putLong("JobTicks",runTicks);
      t.putInt("JobLength",total);
      t.putInt("JobMetres",metres);
    }
    if (owner != null) t.putUUID("Operator",owner);
    battery.write(t,access,packet);
    rack.write(t,access,packet);
    service.write(t,access,packet);
    jobs.write(t,packet);
    if(!packet && chart!=null) chart.save(t);
    if(packet) t.putInt("CutState",cutState);
    t.putInt("BuildRow",buildRow);
    t.putInt("SideOres",sideOres);
    if(packet && sideTarget!=null) t.putLong("SideTarget",sideTarget.asLong());
    if(route!=null) {
      t.putInt("QuarryLayer",route.layer);
      t.putByteArray("XL8Route",route.spec.encode());
      t.putBoolean("RoutePaired",!route.center[0].equals(tip()));
      t.putInt("RouteLined",lined);
      if(!packet) {
        t.putInt("SideStep",sideStep);
        t.putIntArray("SideBores",route.saveBores());
        t.putIntArray("SideSeams",route.saveSeams());
      }
    }
    t.putString("Phase",phase.name());
    t.putInt("BoreLength",plan.length());
    t.putInt("Rise",plan.rise());
    t.putBoolean("Twin",plan.twin());
    t.putBoolean("PairedRails",plan.paired());
    t.putBoolean("Cycle",plan.cycle());
    t.putInt("CutHeight",plan.height());
    t.putInt("CutBias",plan.bias());
    t.putBoolean("Prep",plan.prep());
    t.putInt("Pass",pass);
    t.putBoolean("NextPass",nextPass);
    t.putInt("Frontier",frontier);
    t.putBoolean("SingleStep",singleStep);
    if (manual()) pilot.write(t,packet);
    if (packet) {
      t.putBoolean("Folded",folded);
      t.putBoolean("Socket",linked); t.putBoolean("Winch",winching);
      t.putBoolean("Ram",ram); t.putBoolean("Held",held);
      t.putInt("Aim",aim); t.putFloat("Extension",extension);
    }
    t.putBoolean("LampsOff",!lights);
    t.putBoolean("Paused",paused);
    t.putString("Reason",reason);
    t.putInt("Step",distance);
    t.putInt("Cell",cell);
    t.putFloat("Travel",fraction);
    t.putFloat("Work",work);
    if (packet) t.putBoolean("Contact", spinning() && reason.isEmpty()
        && (manual() ? pilot.target != null : work > 0 || cell > 0));
    if (packet) {
      t.putInt("ItemsTotal",items);
      t.putIntArray("CargoTypes",summary);
    }
    t.putInt("Used",occupied);
    t.putInt("Slots",slots);
    if (!packet) {
      t.put("Cargo",cargo.serializeNBT(access));
      ListTag pending = new ListTag();
      for (var s : overflow) pending.add(s.save(access));
      t.put("Pending",pending);
    }
  }
  @Override protected void read(CompoundTag t, HolderLookup.Provider access, boolean packet) {
    super.read(t,access,packet);
    if (!t.hasUUID("Machine")) return;
    id = t.getUUID("Machine");
    completed=t.getBoolean("Finished");
    cancelled=t.getBoolean("Cancelled");
    failed=t.getBoolean("StartFailed");
    if(!packet) {
      mined=t.getInt("JobMined");
      produced=t.getInt("JobDrops");
      runTicks=t.getLong("JobTicks");
      total=t.getInt("JobLength");
      metres=t.getInt("JobMetres");
    }
    owner = t.hasUUID("Operator") ? t.getUUID("Operator") : null;
    phase = Phase.valueOf(t.getString("Phase"));
    battery.read(t,access,packet);
    rack.read(t,access,packet);
    service.read(t,access,packet);
    jobs.read(t,packet);
    if(!packet) chart=GeologicalStation.Chart.read(t);
    if(packet) cutState=t.getInt("CutState");
    buildRow=t.getInt("BuildRow");
    lined=t.getInt("RouteLined");
    sideStep=t.getInt("SideStep");
    sideOres=t.getInt("SideOres");
    sideTarget=packet && t.contains("SideTarget")?BlockPos.of(t.getLong("SideTarget")):null;
    if(t.contains("XL8Route")) {
      var bytes=t.getByteArray("XL8Route");
      if(!packet || route==null || route.layer!=t.getInt("QuarryLayer") || !Arrays.equals(bytes,route.spec.encode()) ||
          t.getBoolean("RoutePaired")!=!route.center[0].equals(tip()))
        route=new CrawlerRoute(tip(),facing(),t.getBoolean("RoutePaired"),CrawlerRoute.Spec.decode(bytes),t.getInt("QuarryLayer"));
      if(!packet) {
        route.restoreBores(t.getIntArray("SideBores"));
        route.restoreSeams(t.getIntArray("SideSeams"));
      }
    } else route=null;
    int length=t.getInt("BoreLength"), rise=t.getInt("Rise");
    plan=CrawlerPlan.valid(length,rise)?new CrawlerPlan(length,rise,t.getBoolean("Twin"),t.getBoolean("Cycle"),t.getBoolean("PairedRails"),
        t.getInt("CutHeight"),t.getInt("CutBias"),t.getBoolean("Prep")):CrawlerPlan.DEFAULT;
    int savedPass=Math.clamp(t.getInt("Pass"),0,plan.passes()-1);
    if (pass!=savedPass || passCut!=null && !passCut.plan.equals(plan.passPlan(savedPass))) passCut=null;
    pass=savedPass;
    nextPass=t.getBoolean("NextPass") && pass+1<plan.passes() && phase==Phase.RETURN;
    frontier=t.contains("Frontier")?t.getInt("Frontier"):-1;
    singleStep=t.getBoolean("SingleStep");
    if (manual()) pilot.read(t,packet); else pilot.reset();
    if (!packet && coupling.attached()) coupling.disconnect();
    folded=packet && t.getBoolean("Folded");
    linked=packet && t.getBoolean("Socket");
    winching=packet && t.getBoolean("Winch");
    ram=packet && t.getBoolean("Ram");
    held=ram && t.getBoolean("Held");
    aim=ram?t.getInt("Aim"):0;
    extension=ram?t.getFloat("Extension"):0;
    lights=!t.getBoolean("LampsOff");
    paused = t.getBoolean("Paused");
    reason = t.getString("Reason");
    distance = t.getInt("Step");
    cell = t.getInt("Cell");
    fraction = t.getFloat("Travel");
    work = t.getFloat("Work");
    contact = packet && t.getBoolean("Contact");
    if (packet) {
      items=t.getInt("ItemsTotal");
      summary=t.getIntArray("CargoTypes");
    }
    occupied = t.getInt("Used");
    slots = t.getInt("Slots");
    if (!packet) {
      cargo.deserializeNBT(access,t.getCompound("Cargo"));
      recount();
      overflow.clear();
      for (Tag entry : t.getList("Pending",Tag.TAG_COMPOUND)) ItemStack.parse(access,entry).ifPresent(overflow::add);
      if (active()) {
        paused = true;
        reason = "Reloaded. Check path and resume";
        updateSpeed = true;
      }
    }
  }
}
