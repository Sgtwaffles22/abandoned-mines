package terramines.client;

import terramines.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import terramines.CrawlerPackets.Action;
import terramines.CrawlerTerrain.Cell;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CrawlerView extends Screen {
  static void register() {
    var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
    bus.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> CrawlerLights.update());
    bus.addListener((net.neoforged.neoforge.client.event.RenderHandEvent e) -> {
      if (Minecraft.getInstance().screen instanceof CrawlerView || Minecraft.getInstance().screen instanceof StationScreen s && s.live()!=null) e.setCanceled(true);
    });
    bus.addListener((net.neoforged.neoforge.client.event.RenderGuiEvent.Post e) -> dockGuide(e.getGuiGraphics()));
    bus.addListener((net.neoforged.neoforge.client.event.RenderGuiEvent.Pre e) -> {
      if (Minecraft.getInstance().screen instanceof CrawlerView || Minecraft.getInstance().screen instanceof StationScreen s && s.live()!=null) e.setCanceled(true);
    });
  }
  private static void dockGuide(GuiGraphics g) {
    var mc=Minecraft.getInstance();
    if(mc.player==null || mc.level==null || mc.screen!=null || mc.options.hideGui
        || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit)
        || hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK
        || !(mc.level.getBlockEntity(hit.getBlockPos()) instanceof CrawlerMotor m)) return;
    var held=mc.player.getMainHandItem();
    String title="XL8   /   "+(m.phase()==CrawlerMotor.Phase.EMPTY?"SETUP":m.wireless()?"BATTERY":"TETHER");
    String info=Math.round(Math.abs(m.getSpeed()))+" RPM";
    if(m.hasBattery()) info+="   •   "+m.batteryPercent()+"%";
    String tip;
    if(held.is(CrawlerDock.UNLOADER.get().asItem())) tip="Place at cyan outline • Storage below or behind";
    else if(!m.gantry()) tip="Gantry folded • Clear 6 blocks high over the berth";
    else if(m.service().busy()) tip="Gantry servicing XL8 • "+(int)(100*m.service().progress())+"%";
    else if(m.phase()==CrawlerMotor.Phase.EMPTY)
      tip=held.is(CrawlerDock.KIT.get())?"Clear gold box • Shaft in blue • Use kit here":"Use XL8 kit here • Clear 5 wide, 11 long, 6 high";
    else if(held.is(CrawlerDock.BATTERY.get()))
      tip=m.hasBattery()?"Remote • M → Eject to swap packs":"Use here while parked • Shaft power charges pack";
    else if(held.is(CrawlerDock.REMOTE.get()))
      tip=CrawlerRemote.find(mc.player,held)==m?"Linked • Right-click in air • M for jobs":"Right-click here to link this remote";
    else if(m.parked() && m.occupied()>0)
      tip="Empty hand • Sneak + right-click to take cargo";
    else if(!m.ready()) tip="Empty hand • Click to "+(m.paused()?"resume":"pause")+" • Sneak-click to recall";
    else if(m.driveSpeed()==0) tip=m.powerHint();
    else tip="Link remote here • Empty hand starts 8 m cut";
    int w=Math.min(g.guiWidth()-12,Math.max(245,mc.font.width(tip)+20));
    int x=(g.guiWidth()-w)/2,y=g.guiHeight()-96;
    plate(g,x,y,w,33);
    g.drawString(mc.font,title,x+8,y+6,LIGHT,false);
    g.drawString(mc.font,info,x+w-8-mc.font.width(info),y+6,WHITE,false);
    g.drawString(mc.font,mc.font.plainSubstrByWidth(tip,w-16),x+8,y+19,WHITE,false);
  }
  private final InteractionHand hand;
  private final CrawlerMotor motor;
  private float yaw, pitch = 27;
  private boolean forward, reverse, left, right, cutter, toggleDown, cameraDown, gearDown, lampDown;
  private int heartbeat, gear=2;
  private Key arm, camera, speed, lamps, menu, stop, resume, start, step, recall, exit;
  private boolean expanded, menuDown;
  private Key ramLow,ramLevel,ramHigh,stow,winch;
  private Key length, profile, down, up, cycle, scan, clearance, side, prep, recovery;
  private boolean workshop,home;
  private Key quickMenu,scanMenu,buildMenu,tether,battery,eject;
  private boolean homePage() { return expanded && motor.ready() && home; }
  private void page(boolean survey,boolean equipment) {
    home=false;
    if(survey && !job.area()) area(5,0,true);
    if(!survey && job.area()) configure(new CrawlerPlan(job.length(),job.rise(),job.twin(),true));
    workshop=equipment;
    buttons();
  }
  private Key routes, build, back, rails, frames, output, refund;
  private final Key[] modules=new Key[CrawlerRack.Module.values().length];
  private byte[] terrain;
  private int[] minerals;
  private int refresh, cost, hazard;
  private boolean scanning() { return job.area() && !motor.manual(); }

  public static void receive(CrawlerPackets.Terrain reply) {
    if (!(Minecraft.getInstance().screen instanceof CrawlerView v) || !v.motor.machine().equals(reply.machine())
        || !v.job.equals(reply.plan()) || reply.cells().length!=v.job.length()*v.job.width()) return;
    if(reply.ores().length!=reply.cells().length) return;
    v.minerals=reply.ores();
    v.terrain=reply.cells();
    v.cost=0;
    v.hazard=-1;
    for (int i=0;i<v.terrain.length;i++) {
      Cell cell=Cell.decode(v.terrain[i]);
      v.cost+=cell.cost();
      if (v.hazard<0 && cell.unsafe(v.job.prep())) v.hazard=i;
    }
    v.buttons();
  }
  private CrawlerPlan job;
  private CrawlerPlan.Slice[] slices;
  private int lens;
  private float velocity;
  private static final String[] VIEWS={"Front","Drill","Rear"}, GEARS={"Crawl","Work","Fast"};
  private static final int PAINT=WorksPanel.PAINT, LIGHT=WorksPanel.GOLD, INK=WorksPanel.INK,
      EDGE=WorksPanel.EDGE, FACE=0xf51e1d20, WHITE=WorksPanel.TEXT,
      MUTED=WorksPanel.MUTED, ALERT=WorksPanel.ALERT;

  private CrawlerView(InteractionHand hand, CrawlerMotor motor) {
    super(Component.literal("XL8 camera"));
    this.hand = hand;
    this.motor = motor;
    configure(motor.plan());
  }
  public static void open(InteractionHand hand, CrawlerMotor motor) {
    Minecraft.getInstance().setScreen(new CrawlerView(hand,motor));
  }
  public Vec3 eye(float partial) { return eye(motor,lens,partial); }
  static Vec3 eye(CrawlerMotor motor,int lens,float partial) {
    float pitch=motor.visualPitch(partial);
    double z=lens==0 ? 1.42 : lens==1 ? 2.38+motor.feed(partial) : -3.7;
    Vec3 mount=motor.visualPosition(partial).add(Vec3.directionFromRotation(-pitch,motor.visualYaw(partial)).scale(z));
    // The cutter teeth sweep over the hub. Look along the outside shoulder instead.
    if (lens==1) return mount.add(Vec3.directionFromRotation(0,motor.visualYaw(partial)-90).scale(1.68)).add(0,3.62+motor.lift(partial),0);
    boolean low=!motor.getLevel().getBlockState(net.minecraft.core.BlockPos.containing(mount.add(0,4,0))).isAir();
    double rise=lens==0?Math.max(0,motor.lift(partial)):0;
    if (rise>0 && !motor.getLevel().isEmptyBlock(net.minecraft.core.BlockPos.containing(mount.add(0,5,0)))) rise=0;
    return mount.add(0,low ? 3.90 : 4.77+rise,0);
  }
  public float rotation(float partial) { return motor.visualYaw(partial)+yaw+(lens==2?180:0); }
  public float tilt(float partial) { return pitch+(lens==2?1:-1)*motor.visualPitch(partial); }
  public boolean isPauseScreen() { return false; }
  public void renderBackground(GuiGraphics g,int x,int y,float partial) {}
  // Recessed black steel with a one-pixel lip, matching the crawler's tread housings.
  private static void plate(GuiGraphics g,int x,int y,int w,int h) {
    g.fill(x+2,y,x+w-2,y+h,INK);
    g.fill(x,y+2,x+w,y+h-2,INK);
    g.fill(x+1,y+1,x+w-1,y+h-1,EDGE);
    g.fill(x+2,y+2,x+w-2,y+h-2,FACE);
    g.fill(x+1,y+h-2,x+w-1,y+h-1,0xff302e2d);
  }
  private static class Key extends Button {
    final String shortcut;
    boolean lit, danger;
    Key(int x,int y,int width,String label,String shortcut,String help,OnPress press) {
      super(x,y,width,18,Component.literal(label),press,DEFAULT_NARRATION);
      this.shortcut=shortcut;
      setTooltip(Tooltip.create(Component.literal(help)));
      setTooltipDelay(java.time.Duration.ofMillis(450));
    }
    @Override public void renderWidget(GuiGraphics g,int mx,int my,float partial) {
      var font=Minecraft.getInstance().font;
      int x=getX(),y=getY();
      boolean hover=active && isHoveredOrFocused(), selected=lit && !danger;
      int text=WorksPanel.key(g,x,y,getWidth(),18,active,selected,hover,danger);
      int left=x+(getWidth()-font.width(getMessage())-(shortcut.isEmpty()?0:14))/2;
      if (!shortcut.isEmpty()) {
        g.fill(left,y+3,left+11,y+14,INK);
        g.drawCenteredString(font,shortcut,left+6,y+5,danger?WHITE:PAINT);
        left+=14;
      }
      g.drawString(font,getMessage(),left,y+5,text,false);
    }
  }
  private int span() { return Math.min(366,width-12); }
  private int barY() { return height-32; }
  private Key key(int slot,String label,String shortcut,String help,Runnable click) {
    boolean extra=slot>=6, setup=slot>=10;
    int i=slot>=24?slot-24:slot>=20?slot-20:slot>=15?slot-15:setup?slot-10:extra?slot-6:slot,n=slot>=20?4:setup?5:extra?4:6;
    int w=span()-10, left=(width-span())/2+6;
    return addRenderableWidget(new Key(left+w*i/n,barY()+(slot>=24?-101:slot>=15?-80:setup?-59:extra?-38:4),w*(i+1)/n-w*i/n-2,
        label,shortcut,help,b->click.run()));
  }
  private void command(Action action) {
    PacketDistributor.sendToServer(new CrawlerPackets.Command(hand,motor.machine(),action,job));
  }
  private void run(Action action) {
    cancelCut();
    clearKeys();
    expanded=workshop=false;
    buttons();
    command(action);
  }
  private void configure(CrawlerPlan plan) {
    boolean paired=motor.ready()?plan.twin() && motor.pairedRails():plan.paired();
    job=new CrawlerPlan(plan.length(),plan.rise(),plan.twin(),plan.cycle(),paired,plan.height(),paired?0:plan.bias(),plan.prep());
    terrain=null;
    refresh=0;
    hazard=-1;
    cost=0;
    slices=new CrawlerPlan.Slice[job.length()];
    for (int i=0;i<slices.length;i++) slices[i]=job.slice(i+1);
  }
  private void area(int height,int bias,boolean prep) {
    configure(new CrawlerPlan(job.length(),job.rise(),job.twin(),true,job.paired(),height,bias,prep));
    buttons();
  }
  private CrawlerPlan dimensions(int length,int rise,boolean twin) {
    return new CrawlerPlan(length,rise,twin,job.cycle(),false,job.height(),twin?job.bias():0,job.prep());
  }
  private void resizeCut() {
    int next=job.length()<16?16:job.length()<32?32:job.length()<48?48:job.length()<motor.cutRange()?64:8;
    selectLength(next);
  }
  private void selectLength(int next) {
    configure(dimensions(next,Math.clamp(job.rise(),-next/8,next/8),job.twin()));
    buttons();
  }
  private void grade(int delta) {
    int rise=job.rise()+delta;
    if (CrawlerPlan.valid(job.length(),rise)) configure(dimensions(job.length(),rise,job.twin()));
    buttons();
  }
  private Key mine, collect, power, homeRun, recover, finish, toolsMenu, driveArm, driveCam, brake, go, distance, confirm, cancel;
  private CrawlerPlan savedPlan;
  private int lastLength=8, collectTicks;
  private boolean closeToDock() {
    return minecraft.player!=null && minecraft.player.canInteractWithBlock(motor.getBlockPos(),1);
  }
  private Key compact(int i,String text,String shortcut,String help,Runnable click) {
    int left=(width-span())/2+6, w=span()-10;
    return addRenderableWidget(new Key(left+w*i/4,barY()+4,w*(i+1)/4-w*i/4-2,
        text,shortcut,help,b->click.run()));
  }
  private void previewCut() {
    clearKeys();
    cutter=false;
    savedPlan=job;
    configure(new CrawlerPlan(Math.min(lastLength,motor.cutRange()),0,false,false));
    if(lens==2) camera();
    buttons();
  }
  private void cancelCut() {
    if(savedPlan!=null) {
      configure(savedPlan);
      savedPlan=null;
    }
  }
  private void simpleControls() {
    mine=compact(0,"Mine","","Preview a straight, level cut. The XL8 returns automatically.",this::previewCut);
    collect=compact(0,"Collect","","Transfer cargo into your inventory beside the dock. Leftovers stay in the vault.",
        ()->{command(Action.COLLECT);collectTicks=50;});
    power=compact(0,"Battery","","Switch to a charged pack or the powered shaft.",()->command(Action.POWER_MODE));
    homeRun=compact(0,"Return","","Cancel the job and return to the dock.",()->run(Action.RECALL));
    recover=compact(0,"Winch","","Cancel the job and return slowly without power.",()->run(Action.WINCH));
    driveArm=compact(1,"Cutter","F","Hold W with the cutter armed to mine manually. Keep clear of people and builds.",this::toggle);
    driveCam=compact(1,"View","C","Cycle front, drill and rear cameras.",this::camera);
    toolsMenu=compact(2,"Menu","M","Power, advanced jobs and driving options.",this::fold);
    finish=compact(3,"Exit","","Leave the camera.",this::onClose);
    brake=compact(3,"STOP","","Space stops the XL8.",()->run(Action.PAUSE));
    go=compact(3,"Resume","","Continue the job.",()->run(Action.RESUME));
    distance=compact(0,"8 m","","Change the total length measured from the dock.",this::resizeCut);
    distance.setWidth((span()-10)/2-2);
    cancel=compact(2,"Cancel","","Return to the camera.",()->{cancelCut();buttons();});
    confirm=compact(3,"Start","","Break all eligible blocks in the outline and return to the dock.",()->{
      lastLength=job.length();
      savedPlan=null;
      run(Action.START);
    });
  }
  private void simpleButtons() {
    if(savedPlan!=null && (!motor.ready() || motor.occupied()>0 || expanded)) cancelCut();
    boolean preview=savedPlan!=null, driving=!expanded && !preview;
    boolean cargo=motor.parked() && motor.occupied()>0;
    boolean returning=motor.phase()==CrawlerMotor.Phase.RETURN || motor.phase()==CrawlerMotor.Phase.RETRACE;
    mine.visible=driving && motor.ready() && !cargo && motor.driveSpeed()!=0;
    mine.active=mine.lit=!motor.service().busy();
    power.visible=driving && motor.ready() && !cargo && motor.driveSpeed()==0;
    power.active=motor.wireless()?motor.getSpeed()!=0:motor.hasBattery() && motor.batteryPercent()>0;
    power.lit=power.active;
    power.setMessage(Component.literal(!power.active?"No power":motor.wireless()?"Tether":"Battery"));
    collect.visible=driving && cargo;
    collect.lit=collect.active=closeToDock();
    recover.visible=driving && !motor.parked() && motor.driveSpeed()==0;
    recover.active=!motor.winching();
    homeRun.visible=driving && !motor.ready() && !cargo && !recover.visible;
    homeRun.setMessage(Component.literal(motor.waitingForUnload()?"Cancel":returning?"Returning":"Return"));
    homeRun.active=!returning;
    driveArm.visible=driving && arm.active && motor.driveSpeed()!=0;
    driveArm.lit=arm.lit;
    driveArm.danger=arm.danger;
    driveArm.setMessage(arm.getMessage());
    driveCam.visible=driving && !driveArm.visible;
    toolsMenu.visible=driving;
    finish.visible=driving && motor.ready();
    brake.visible=driving && !motor.ready() && !motor.paused();
    brake.danger=true;
    go.visible=driving && motor.paused();
    go.lit=true;
    cancel.visible=confirm.visible=distance.visible=preview;
    confirm.active=motor.driveSpeed()!=0 && !motor.linked() && !motor.service().busy();
    confirm.lit=true;
    distance.setMessage(Component.literal("Length    "+job.length()+" m    >"));
    if(!expanded) arm.visible=speed.visible=camera.visible=lamps.visible=menu.visible=stop.visible=resume.visible=false;
    else arm.visible=speed.visible=camera.visible=lamps.visible=menu.visible=true;
  }
  private void fold() {
    cancelCut();
    if(expanded && motor.ready() && !home) { home=true; workshop=false; buttons(); return; }
    clearKeys();
    expanded=!expanded;
    home=expanded && motor.ready();
    workshop=false;
    buttons();
  }
  protected void init() {
    simpleControls();
    arm=key(0,"Cutter","F","Arm the cutter and hold W to drill. The head and tracks can kill.",this::toggle);
    speed=key(1,"Fast","G","Cycle drive speed through Crawl, Work and Fast.",this::gear);
    camera=key(2,"Front","C","Switch between front, drill and rear views. Drag to aim.",this::camera);
    lamps=key(3,"Lights","L","Toggle the headlights. Yellow means on.",()->command(Action.LIGHTS));
    menu=key(4,"Menu","","M opens automatic runs, recall and instrument readings.",this::fold);
    stop=key(5,"STOP","","Space engages the emergency brake.",()->run(Action.PAUSE));
    resume=key(5,"Resume","","Release the brake and continue.",()->run(Action.RESUME));
    start=key(6,"Start","","Start this cut from the dock. The cutter breaks builds and can kill.",()->run(Action.START));
    step=key(7,"Step 1","","Cut one slice and pause. The cutter breaks builds and can kill.",()->run(Action.STEP));
    recall=key(8,"Recall","","Return to the dock along the recorded path.",()->run(Action.RECALL));
    length=key(10,"8 m","","Cycle the distance from the parked head. Shortening clamps the rise.",this::resizeCut);
    profile=key(11,"Single","","Single is 5 wide. Twin is 9 wide. At paired rail ends, park on the left track. Twin aligns to both rails.",()->{
      configure(dimensions(job.length(),job.rise(),!job.twin())); buttons();
    });
    down=key(12,"Y −","","Lower the exit by one block. Keep solid ground below the path.",()->grade(-1));
    up=key(13,"Y +","","Raise the exit by one block per 8 m of cut.",()->grade(1));
    cycle=key(14,"Once","","Cycle returns when full, waits for an empty vault, then continues. Recall cancels.",()->{
      configure(new CrawlerPlan(job.length(),job.rise(),job.twin(),!job.cycle())); buttons();
    });
    ramLow=key(15,"Cut low","","Cut a stationary slice one block down. This removes floor ahead.",()->run(Action.RAM_LOW));
    ramLevel=key(16,"Cut mid","","Extend and cut one level slice without advancing.",()->run(Action.RAM_LEVEL));
    ramHigh=key(17,"Cut high","","Raise the cutter to leave the bottom row intact.",()->run(Action.RAM_HIGH));
    stow=key(18,"Retract","","Stow the cutter and release the stabilizers.",()->run(Action.RETRACT));
    winch=key(19,"Winch","","Slow cable recovery to the dock, even without power. Cancels the job.",()->run(Action.WINCH));
    scan=key(9,"Scan","","Switch between surveyed area excavation and quick cuts. Area runs always cycle when full.",()->{
      if (job.area()) configure(new CrawlerPlan(job.length(),job.rise(),job.twin(),true));
      else area(5,0,true);
      buttons();
    });
    clearance=key(20,"5 high","","Choose six blocks for a raised finishing pass. Grades keep their extra clearance.",
        ()->area(job.height()==5?6:5,job.bias(),job.prep()));
    side=key(21,"Center","","Widen left, evenly or right relative to the dock. Paired rails lock the center.",()->area(job.height(),job.bias()==1?-1:job.bias()+1,job.prep()));
    prep=key(22,"Prep","","Use vault cobblestone to fill dry holes up to two deep. Supply the dock if paused.",()->area(job.height(),job.bias(),!job.prep()));
    recovery=key(23,"Winch","","Cancel and recover the crawler, even without power.",()->run(Action.WINCH));
    int startX=(width-span())/2+7, cell=(span()-12)/3;
    tether=addRenderableWidget(new Key(startX,barY()-103,cell-2,"Tether","","Use shaft power. Cable relays extend planned routes.",
        b->command(Action.POWER_MODE)));
    battery=addRenderableWidget(new Key(startX+cell,barY()-103,cell-2,"Battery","","Use stored charge. No shaft, cable or relays needed while driving.",
        b->command(Action.POWER_MODE)));
    eject=addRenderableWidget(new Key(startX+cell*2,barY()-103,cell-2,"Eject","","Stand beside the dock to take the battery out.",
        b->command(Action.EJECT_BATTERY)));
    quickMenu=key(6,"Quick","","Straight cuts and hydraulic controls.",()->page(false,false));
    scanMenu=key(7,"Scan","","Survey terrain and choose a straight excavation.",()->page(true,false));
    buildMenu=key(8,"Build","","Manage attachments, supplies and cargo.",()->page(true,true));
    routes=key(9,"Routes","","Plot waypoints, inspect materials and select tunnel finishes.",()->{
      clearKeys();
      minecraft.setScreen(new RouteScreen(hand,motor));
    });
    build=key(14,"Build","","Configure attachments, supplies and automatic unloading.",()->{workshop=true;buttons();});
    back=key(7,"Scan","","Inspect the terrain and change this excavation.",()->{workshop=false;buttons();});
    rails=key(20,"Track","","Lay track on the final return. Fit the Track Layer on the dock first.",()->command(Action.TRACK));
    frames=key(21,"Frames","","Cycle the interval for girder frames with glowstone lights. Requires Support Arms.",()->command(Action.FRAMES));
    output=key(22,"Port","","Port uses the interface. Vault sends all below. Split puts rubble behind. Sort also returns tunnel supplies to the top vault.",()->command(Action.OUTPUT));
    refund=key(23,"Collect","","Collect build stock and unused service parts at the dock.",()->command(Action.REFUND));
    for (var m:CrawlerRack.Module.values()) {
      String help=switch(m) {
        case TRACK->"Track Layer for automatic single or twin track";
        case FRAME->"Support Arms for lit girder frames";
        case CARGO->"Cargo Extension adds 18 slots. Empty before changing";
        case BIT->"Heavy Cutter doubles cutting work per tick";
        case VEIN->"Follow connected ore on automatic cuts, up to three blocks";
        case SILK->"Silk Touch preserves blocks. Excludes Fortune and Crusher";
        case FORTUNE->"Fortune III. Cannot combine with Silk Touch";
        case CRUSHER->"Process raw ore drops with Create crushing recipes";
        case REEL->"Extended Reel increases reach to 64 m";
      };
      modules[m.ordinal()]=key(m.ordinal()<5?10+m.ordinal():19+m.ordinal(),m.label,"",help+". Click to detach while parked.",
          ()->command(Action.valueOf("REMOVE_"+m.name())));
    }
    exit=key(9,"Exit","","Esc closes the camera. Automatic runs continue.",this::onClose);
    buttons();
  }
  private void buttons() {
    if (!motor.ready() && !motor.manual() && !motor.plan().equals(job)) configure(motor.plan());
    var rack=motor.rack();
    if (motor.ready() && job.length()>motor.cutRange()) configure(dimensions(48,Math.clamp(job.rise(),-6,6),job.twin()));
    boolean survey=scanning();
    if (!survey) workshop=false;
    ramLow.visible=ramLevel.visible=ramHigh.visible=stow.visible=winch.visible=expanded && !survey;
    clearance.visible=side.visible=prep.visible=recovery.visible=expanded && survey;
    clearance.active=prep.active=motor.ready();
    side.active=motor.ready() && job.twin() && !job.paired();
    clearance.setMessage(Component.literal(job.height()+" high"));
    side.setMessage(Component.literal(job.paired()?"Paired":job.bias()==0?"Center":job.bias()<0?"Left":"Right"));
    prep.setMessage(Component.literal(job.prep()?"Prep on":"Prep off"));
    prep.lit=job.prep();
    recovery.active=!motor.parked() && !motor.winching();
    ramLow.active=ramLevel.active=ramHigh.active=!motor.hydraulic() && !motor.paused() && !motor.linked()
        && (motor.ready() || motor.phase()==CrawlerMotor.Phase.DRIVE);
    stow.active=stow.lit=motor.hydraulic();
    winch.active=!motor.parked() && !motor.winching();
    winch.lit=motor.winching();
    start.visible=step.visible=recall.visible=expanded;
    scan.visible=expanded && motor.ready();
    scan.setMessage(Component.literal(survey?"Quick":"Scan"));
    exit.visible=expanded && !motor.ready();
    length.visible=profile.visible=down.visible=up.visible=cycle.visible=expanded && !motor.manual();
    length.active=profile.active=cycle.active=start.active=motor.ready();
    length.setMessage(Component.literal(job.length()+" m"));
    profile.setMessage(Component.literal(job.twin()?"Twin":"Single"));
    cycle.setMessage(Component.literal(job.cycle()?"Cycle":"Once"));
    cycle.lit=job.cycle();
    cycle.active=motor.ready() && !survey;
    down.active=start.active && job.rise()>-job.length()/8;
    up.active=start.active && job.rise()<job.length()/8;
    start.setMessage(Component.literal("Auto "+job.length()));
    recall.setMessage(Component.literal(motor.waitingForUnload()?"Cancel":"Recall"));
    resume.visible=resume.active=motor.paused();
    resume.lit=true;
    stop.visible=!resume.visible;
    stop.active=stop.visible && !start.active;
    stop.danger=stop.active;
    recall.active=!start.active;
    step.active=start.active || (resume.active && (motor.phase()==CrawlerMotor.Phase.CUT || motor.phase()==CrawlerMotor.Phase.ADVANCE));
    arm.active=!motor.hydraulic() && (start.active || motor.phase()==CrawlerMotor.Phase.DRIVE && !motor.paused());
    if (survey && motor.ready() && (terrain==null || hazard>=0)) start.active=step.active=false;
    if (motor.hydraulic()) cutter=false;
    arm.lit=motor.spinning() || cutter && arm.active;
    arm.danger=motor.spinning();
    arm.setMessage(Component.literal(arm.danger?"Live":arm.lit?"Armed":"Cutter"));
    camera.setMessage(Component.literal(VIEWS[lens]));
    speed.setMessage(Component.literal(GEARS[gear]));
    lamps.lit=motor.lightsEnabled();
    cycle.visible&=!survey;
    build.visible=expanded && survey && !workshop;
    build.lit=rack.builds();
    rails.visible=frames.visible=output.visible=refund.visible=back.visible=expanded && workshop;
    rails.active=motor.ready() && rack.has(CrawlerRack.Module.TRACK);
    frames.active=motor.ready() && rack.has(CrawlerRack.Module.FRAME);
    output.active=motor.ready();
    refund.active=motor.ready() || motor.building() && motor.paused();
    rails.lit=rack.rails();
    frames.lit=rack.spacing()>0;
    output.lit=rack.output()!=0;
    rails.setMessage(Component.literal(rack.rails()?"Track on":"Track off"));
    frames.setMessage(Component.literal(rack.spacing()==0?"No frame":"Frame "+rack.spacing()));
    output.setMessage(Component.literal(switch(rack.output()) {case 1->"Vault";case 2->"Split";case 3->"Sort";default->"Port";}));
    for (var m:CrawlerRack.Module.values()) {
      var key=modules[m.ordinal()];
      key.visible=expanded && workshop;
      key.active=motor.ready() && rack.has(m);
      key.lit=rack.has(m);
    }
    if (workshop) {
      clearance.visible=side.visible=prep.visible=recovery.visible=false;
      length.visible=profile.visible=down.visible=up.visible=step.visible=false;
      scan.visible=false;
      exit.visible=expanded;
    }
    quickMenu.visible=scanMenu.visible=buildMenu.visible=homePage();
    tether.visible=battery.visible=eject.visible=homePage();
    tether.lit=!motor.wireless();
    tether.active=motor.wireless();
    battery.lit=motor.wireless();
    battery.active=!motor.wireless() && motor.hasBattery() && motor.batteryPercent()>0;
    eject.active=motor.hasBattery() && minecraft.player!=null && minecraft.player.canInteractWithBlock(motor.getBlockPos(),1);
    eject.setMessage(Component.literal(!motor.hasBattery()?"No pack":eject.active?"Eject":"Move closer"));
    routes.visible=expanded && (homePage() || workshop || motor.route()!=null);
    if(homePage()) {
      for(var k:new Key[]{ramLow,ramLevel,ramHigh,stow,winch,length,profile,down,up,cycle,scan,clearance,side,
          prep,recovery,build,back,rails,frames,output,refund,start,step,recall,exit}) k.visible=false;
      for(var k:modules) k.visible=false;
    }
    if(routes.visible) {
      if(!homePage() && motor.ready()) routes.setX(recall.getX());
      else { routes.setX(exit.getX()); exit.visible=false; }
    }
    if(motor.ready()) recall.visible=false;
    if(motor.route()!=null) {
      start.visible=step.visible=length.visible=profile.visible=up.visible=down.visible=cycle.visible=false;
      ramLow.visible=ramLevel.visible=ramHigh.visible=stow.visible=false;
      winch.setPosition(start.getX(),start.getY());
      winch.setWidth(start.getWidth());
    } else if(expanded) {
      winch.setPosition(cycle.getX(),ramLow.getY());
      winch.setWidth(cycle.getWidth());
    }
    simpleButtons();
    menu.lit=expanded;
    menu.setMessage(Component.literal(expanded && motor.ready() && !home?"Back":expanded?"Close":"Menu"));
  }
  public void tick() {
    if(collectTicks>0) collectTicks--;
    var player = minecraft.player;
    if (player == null || !player.isAlive() || motor.isRemoved()
        || CrawlerRemote.find(player,player.getItemInHand(hand)) != motor) { onClose(); return; }
    buttons();
    if (expanded && !homePage() && scanning() && --refresh<=0) {
      command(Action.SCAN);
      refresh=terrain==null?6:20;
    }
    velocity=.65f*velocity+.35f*motor.signedTravelDelta()*20;
    if (!minecraft.isWindowActive()) { clearKeys(); toggleDown=cameraDown=gearDown=lampDown=menuDown=false; }
    if ((forward||reverse||left||right) && --heartbeat<=0) send();
  }
  private void send() {
    heartbeat=4;
    if (minecraft.getConnection()==null) return;
    PacketDistributor.sendToServer(new CrawlerPackets.Steering(hand,motor.machine(),
        Boolean.compare(forward,reverse),Boolean.compare(right,left),cutter,gear));
  }
  private void clearKeys() {
    if (forward||reverse||left||right) {
      forward=reverse=left=right=false;
      send();
    }
  }
  @Override public void removed() { clearKeys(); super.removed(); }
  private void toggle() { if (arm.active) { cutter=!cutter; buttons(); send(); } }
  private void camera() { lens=(lens+1)%3; yaw=0; pitch=lens==1?19:25; buttons(); }
  private void gear() { gear=(gear+1)%3; buttons(); send(); }
  private boolean driveKey(int key,boolean down) {
    switch (key) {
      case 87,265 -> forward=down;
      case 83,264 -> reverse=down;
      case 65,263 -> left=down;
      case 68,262 -> right=down;
      default -> { return false; }
    }
    send();
    return true;
  }
  @Override public boolean keyReleased(int key,int scan,int mods) {
    if (key==77) { menuDown=false; return true; }
    if (key==70) { toggleDown=false; return true; }
    if (key==67) { cameraDown=false; return true; }
    if (key==71) { gearDown=false; return true; }
    if (key==76) { lampDown=false; return true; }
    return driveKey(key,false) || super.keyReleased(key,scan,mods);
  }
  @Override public boolean mouseClicked(double x,double y,int button) {
    if (button==0 && expanded && !homePage() && !workshop && scanning() && motor.ready()) {
      int left=(width-span())/2+8,top=barY()-panelHeight()+20,w=span()-16;
      if (x>=left && x<left+w && y>=top && y<top+36) {
        // Snap the clicked endpoint up to the next buildable eight-block section.
        selectLength(8*(1+(int)((x-left)*job.length()/(w*8))));
        return true;
      }
    }
    return super.mouseClicked(x,y,button);
  }
  public boolean mouseDragged(double x,double y,int key,double dx,double dy) {
    if (key != 0) return false;
    yaw = Math.clamp(yaw+(float)dx*.4f,-75f,75f);
    pitch = Math.clamp(pitch+(float)dy*.4f,-30f,70f);
    return true;
  }
  public boolean keyPressed(int key,int scan,int mods) {
    if (savedPlan!=null && key==256) { cancelCut(); buttons(); return true; }
    if (key==77) { if (!menuDown) fold(); menuDown=true; return true; }
    if(savedPlan!=null && key!=32) return super.keyPressed(key,scan,mods);
    if (key==71) { if (!gearDown) gear(); gearDown=true; return true; }
    if (key==76) { if (!lampDown) command(Action.LIGHTS); lampDown=true; return true; }
    if (key==70 || key==67) {
      if (key==70 && !toggleDown) { toggleDown=true; toggle(); }
      if (key==67 && !cameraDown) { cameraDown=true; camera(); }
      return true;
    }
    if (!expanded && savedPlan==null && driveKey(key,true)) return true;
    if (key == 32) { run(Action.PAUSE); return true; }
    return super.keyPressed(key,scan,mods);
  }
  private static String decimal(float n) { return String.format(java.util.Locale.ROOT,"%.1f",n); }

  private String state() {
    if (motor.paused()) return "Stopped";
    if (motor.winching()) return "Winching";
    if (motor.building()) return "Fit "+motor.buildRow()+" m";
    if (motor.hydraulic()) return "Ram "+decimal(motor.extension())+" m";
    if (motor.linked()) return "Coupled";
    if (motor.waitingForUnload()) return "Unloading";
    if (motor.ready()) return "Parked";
    if (motor.sideTarget()!=null) return "Side cut · "+motor.sideOres()+" ore";
    if (motor.route()!=null && motor.route().spec.layers()>1)
      return "Pass "+(motor.route().layer+1)+"/"+motor.route().spec.layers()+"  "+(int)motor.offset()+" m";
    if (motor.route()!=null) return (motor.building()?"Fit ":motor.phase()==CrawlerMotor.Phase.RETURN?"Back ":"Route ")+(int)motor.offset()+"/"+motor.route().length;
    if (motor.phase()==CrawlerMotor.Phase.REJOIN) return "Rejoin "+motor.frontier()+" m";
    if (motor.phase()==CrawlerMotor.Phase.RETURN || motor.phase()==CrawlerMotor.Phase.RETRACE) return "Recall";
    if (!motor.manual() && job.area()) return job.stage(motor.pass())+" "+(int)motor.offset()+"/"+job.length()+" m";
    if (!motor.manual()) return "Auto "+(int)motor.offset()+"/"+job.length()+" m";
    if (motor.spinning()) return "Cutting";
    if (motor.turnDelta()>0 && Math.abs(velocity)<.05f) return "Pivot";
    return (motor.reversing()?"Rev ":"")+decimal(Math.abs(velocity))+" m/s";
  }

  private void gauge(GuiGraphics g,int x,int w,String label,String value,float ratio) {
    int color=label.equals("Battery")?(ratio<=.1f?ALERT:WorksPanel.LIVE):ratio>=.9f?ALERT:PAINT;
    g.drawString(font,label,x,13,MUTED,false);
    g.drawString(font,value,x+w-font.width(value),13,WHITE,false);
    WorksPanel.meter(g,x,23,w,4,ratio,color);
  }

  private void instruments(GuiGraphics g) {
    if(!expanded && motor.service().enabled()) {
      var care=motor.service();
      plate(g,7,33,96,14);
      g.drawString(font,care.busy()?"Repair "+(int)(care.progress()*100)+"%":"Condition "+care.minimum()+"%",12,36,care.due()?ALERT:WHITE,false);
    }
    String status=state();
    plate(g,7,7,Math.max(96,55+font.width(status)),24);
    g.fill(10,10,38,28,PAINT);
    g.fill(10,10,38,11,LIGHT);
    WorksPanel.stripes(g,38,10,10,18);
    g.drawString(font,"XL8",24-font.width("XL8")/2,15,INK,false);
    g.drawString(font,status,54,15,motor.paused()?ALERT:WHITE,false);
    float paid=motor.manual()?motor.reel():motor.offset();
    String source=motor.wireless()?"Battery":"Cable";
    String cable=motor.wireless()?motor.batteryPercent()+"%":decimal(paid)+" m", vault=motor.occupied()+"/"+motor.slots();
    int a=font.width(source)+font.width(cable)+8, b=font.width("Vault")+font.width(vault)+8;
    int left=width-7-a-b-28;
    plate(g,left,7,a+b+28,24);
    gauge(g,left+7,a,source,cable,motor.wireless()?motor.batteryPercent()/100f:paid/motor.capacity());
    g.fill(left+13+a,12,left+14+a,26,EDGE);
    gauge(g,left+21+a,b,"Vault",vault,(float)motor.occupied()/Math.max(1,motor.slots()));
  }

  // Draw the same stepped clearance that the server will actually cut.
  void drawCut(CrawlerMotor be,PoseStack pose,MultiBufferSource buffers) {
    if (homePage() || motor.route()!=null || be!=motor || (!expanded && savedPlan==null) || motor.manual() || lens==2) return;
    var lines=buffers.getBuffer(RenderType.lines());
    var side=motor.facing().getClockWise();
    int r=job.radius();
    for (int i=0;i<slices.length;) {
      var slice=slices[i];
      int end=i+1;
      while (end<slices.length && end%4!=0 && slices[end].equals(slice)) end++;
      var first=motor.tip().relative(side,job.shift()).relative(motor.facing(),i+1).above(slice.floor()).subtract(motor.getBlockPos());
      var box=new AABB(first.relative(side,-r)).minmax(new AABB(first.relative(side,r).relative(motor.facing(),end-i-1).above(slice.height()-1)))
          .move(-.5,0,-.5).inflate(.01);
      boolean edge=i==0 || end%8==0;
      i=end;
      LevelRenderer.renderLineBox(pose,lines,box,edge?1f:.36f,edge?.72f:.92f,edge?.15f:.86f,edge?1:.46f);
    }
  }

  private int panelHeight() { return homePage()?128:motor.route()!=null?96:motor.manual()?106:scanning()?169:128; }

  private void profile(GuiGraphics g,int x,int y) {
    int w=span()-12;
    WorksPanel.well(g,x,y,w,21);
    int pixels=w/2-8;
    int bottom=y+13+job.rise()/2;
    for (int i=0;i<slices.length;i++) {
      int left=x+4+i*pixels/job.length(),right=x+4+(i+1)*pixels/job.length();
      int bed=bottom-slices[i].floor();
      g.fill(left,bed-slices[i].height(),right,bed,i<Math.max(motor.frontier(),motor.offset())?WorksPanel.LIVE:0xff456775);
      g.fill(left,bed,right,bed+1,PAINT);
      if (i%8==0) g.fill(left,y+3,left+1,y+18,0x90ffe6b3);
    }
    String rise=job.rise()==0?"Flat":(job.rise()>0?"Up ":"Down ")+Math.abs(job.rise());
    g.drawCenteredString(font,(job.paired()?"Paired":job.width()+" wide")+" · "+rise+" · Y "+(motor.tip().getY()+job.rise()),x+3*w/4,y+7,LIGHT);
  }

  private static int color(Cell cell) {
    return switch (cell) {
      case OPEN -> 0xff394049;
      case ROCK -> 0xffaaa8a0;
      case ORE -> WorksPanel.LIVE;
      case FILL,DEEP_FILL -> PAINT;
      case WATER -> 0xff499fee;
      case LAVA -> 0xffff653c;
      case DROP -> 0xffc989ed;
      case LOCKED,FLUID -> 0xfff44869;
      case UNKNOWN -> INK;
    };
  }
  private static final Cell[] LEGEND={Cell.ROCK,Cell.ORE,Cell.FILL,Cell.WATER,Cell.LAVA,Cell.DROP};
  private void scanner(GuiGraphics g,int x,int y,int mx,int my) {
    int w=span()-16, len=job.length(), lanes=job.width();
    int stage=motor.ready()?0:motor.pass();
    String title=motor.facing().getName().toUpperCase(java.util.Locale.ROOT)+"  "+lanes+" x "+job.height()+" x "+len
        +"   Y "+(motor.tip().getY()+job.rise());
    g.drawString(font,title,x,y,PAINT,false);
    String status=motor.ready()?job.passes()+" pass"+(job.passes()==1?"":"es"):job.stage(stage)+" "+(stage+1)+"/"+job.passes();
    g.drawString(font,status,x+w-font.width(status),y,WHITE,false);
    int top=y+14;
    WorksPanel.well(g,x-2,top-2,w+4,40);
    int hover=-1;
    if (terrain!=null) {
      for (int i=0;i<len;i++) for (int j=0;j<lanes;j++) {
        int n=i*lanes+j, left=x+i*w/len, right=x+(i+1)*w/len;
        int a=top+j*36/lanes,b=top+(j+1)*36/lanes;
        if (mx>=left && mx<right && my>=a && my<b) hover=n;
        g.fill(left,a,right-1,b-1,hover==n?WHITE:color(Cell.decode(terrain[n])));
      }
      int cursor=x+(int)(motor.offset()*w/len);
      g.fill(cursor-1,top-2,cursor+1,top+37,LIGHT);
    } else g.drawCenteredString(font,"Scanning terrain…",width/2,top+14,MUTED);
    for (int i=0;i<LEGEND.length;i++) {
      var c=LEGEND[i];
      int left=x+w*i/LEGEND.length;
      WorksPanel.lamp(g,left,top+42,color(c));
      g.drawString(font,c==Cell.FILL?"Fill":c.label,left+7,top+40,MUTED,false);
    }
    int n=hover>=0?hover:hazard;
    String line;
    if (n>=0) {
      int i=n/lanes,side=n%lanes-job.radius()+job.shift();
      var at=motor.tip().relative(motor.facing(),i+1).relative(motor.facing().getClockWise(),side).above(slices[i].floor());
      at=at.above(Cell.offset(terrain[n]));
      var cell=Cell.decode(terrain[n]);
      String material=cell==Cell.ORE?net.minecraft.world.level.block.Block.stateById(minerals[n]).getBlock().getName().getString():cell.label;
      line=(cell.cost()>0 && !job.prep()?"Enable Prep":font.plainSubstrByWidth(material,105))+"  "+(i+1)+" m   "+at.toShortString();
    } else {
      int remaining=motor.ready()?len*job.passes():motor.remaining();
      line=terrain==null?"Survey pending":"Cobblestone needed  "+cost+"    |    "+remaining+" m of passes left";
    }
    g.drawCenteredString(font,line,width/2,top+53,n>=0 && Cell.decode(terrain[n]).unsafe(job.prep())?ALERT:WHITE);
  }

  private void workshop(GuiGraphics g,int x,int y) {
    var rack=motor.rack();
    int w=span()-16;
    g.drawString(font,"TUNNEL  /  "+job.length()+" m",x,y,PAINT,false);
    String stock="In dock / needed";
    g.drawString(font,stock,x+w-font.width(stock),y,MUTED,false);
    int rows=motor.building()?motor.buildRow():job.length();
    int[] bill=CrawlerBuild.estimate(job,rack,rows);
    for (var s:CrawlerRack.Supply.BASIC) {
      int i=s.ordinal(),left=x+i*w/3;
      WorksPanel.well(g,left,y+13,w/3-2,30);
      g.renderItem(new net.minecraft.world.item.ItemStack(s.item()),left+4,y+20);
      String name=switch(s) {case RAIL->MineTrack.get().narrow()?"Narrow":"Track";case GIRDER->"Girders";case LIGHT->"Glowstone";default->throw new IllegalStateException();};
      g.drawString(font,name,left+24,y+18,WHITE,false);
      g.drawString(font,rack.count(s)+" / "+bill[i],left+24,y+30,rack.count(s)<bill[i]?ALERT:WorksPanel.LIVE,false);
    }
    int count=0;
    for (var m:CrawlerRack.Module.values()) if (rack.has(m)) count++;
    g.drawString(font,"KITS FITTED  "+count,x,y+51,PAINT,false);
    String line=motor.slots()+" slots    "+(motor.wireless()?"Battery":rack.range()+" m cable");
    g.drawString(font,line,x+w-font.width(line),y+51,WHITE,false);

  }

  private void details(GuiGraphics g,float partial,int mx,int my) {
    int x=(width-span())/2,y=barY()-panelHeight();
    plate(g,x,y,span(),panelHeight()-1);
    if(homePage()) {
      g.drawString(font,"POWER",x+9,y+9,LIGHT,false);
      String readout=Math.round(Math.abs(motor.getSpeed()))+" RPM shaft";
      if(motor.hasBattery()) readout+="   ·   "+motor.batteryPercent()+"%"+(motor.charging()?" charging":"");
      g.drawString(font,readout,x+span()-9-font.width(readout),y+9,MUTED,false);
      String help=!motor.gantry()?"Clear 6 high for charging and service":!motor.hasBattery()?"Optional • Use an XL8 Battery on the dock":
          motor.wireless()?"Crawler 128 m   •   Operator 48 m from dock":
          "Cable • "+motor.rack().range()+" m   /   Charge at the powered dock";
      g.drawCenteredString(font,help,width/2,y+51,WHITE);
      g.drawString(font,"ADVANCED JOBS",x+9,y+72,LIGHT,false);
      String drive="M to close and drive";
      g.drawString(font,drive,x+span()-9-font.width(drive),y+72,MUTED,false);
      g.drawCenteredString(font,"C view    •    G speed    •    L lights",width/2,barY()-15,MUTED);
      return;
    }
    if (scanning()) {
      if (workshop) workshop(g,x+8,y+6);
      else scanner(g,x+8,y+6,mx,my);
      String alert=warning();
      if (workshop && motor.ready() && (alert.isEmpty() || alert.endsWith("complete")))
        alert=hazard>=0?"Hazard detected. Check Scan.":"Supply by hand or from storage above dock";
      if (alert.isEmpty()) alert=motor.ready()?"Hover to inspect   ·   Click to trim in 8 m steps":"Left to right from dock   ·   Hover to inspect";
      g.drawCenteredString(font,font.plainSubstrByWidth(alert,span()-16),width/2,barY()-15,motor.warning()?ALERT:MUTED);
      return;
    }
    if(motor.route()!=null) {
      var r=motor.route();
      g.drawCenteredString(font,r.nodes.size()+" legs    "+(motor.wireless()?"Battery":motor.capacity()+" m cable")+"    Y "+r.center[r.length].getY(),width/2,y+27,LIGHT);
      WorksPanel.meter(g,x+12,y+40,span()-24,5,motor.offset()/r.length,LIGHT);
    } else if (!motor.manual()) profile(g,x+6,y+24);
    else g.drawCenteredString(font,"Hydraulic head  ·  "+(motor.hydraulic()?"Y "+decimal(motor.headLift()):"Choose cut height"),width/2,y+51,LIGHT);
    float rpm=Math.abs(motor.driveSpeed()), bearing=rotation(partial);
    String heading=net.minecraft.core.Direction.fromYRot(bearing).getName().toUpperCase(java.util.Locale.ROOT);
    g.drawString(font,motor.wireless()?"Battery "+motor.batteryPercent()+"%":Math.round(rpm)+" RPM   "+Math.round(rpm*16)+" SU",x+8,y+9,PAINT,false);
    g.drawCenteredString(font,heading+" "+Math.floorMod(Math.round(bearing+180),360)+"°",width/2,y+9,WHITE);
    String total=motor.items()+" items";
    int right=x+span()-8-font.width(total);
    g.drawString(font,total,right,y+9,WHITE,false);
    int sample=motor.sampleIndex();
    if (sample>=0) {
      String count=""+motor.cargoCount(sample);
      int pos=right-7-font.width(count);
      g.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Item.byId(motor.cargoId(sample))),pos-18,y+4);
      g.drawString(font,count,pos,y+9,PAINT,false);
    }
    g.drawCenteredString(font,motor.ready()?"Step 1 tests one slice • Auto cuts the full length":
        "Recall returns home • Winch works without power",width/2,barY()-15,MUTED);
  }

  private String warning() {
    if(savedPlan!=null) {
      if(motor.linked()) return "Disconnect the cargo interface first";
      if(motor.driveSpeed()==0) return motor.powerHint();
      return "5 × 5 • "+job.length()+" m from dock • Auto return\nClear people and builds before starting";
    }
    if (motor.service().busy()) return "Servicing • "+(int)(100*motor.service().progress())+"%";
    if (motor.parked() && !motor.gantry()) return "Gantry folded • Clear 6 high for charging and service";
    if (motor.linked() && motor.unloadingDock()) return "Unloading • "+motor.items()+" items left • Check storage";
    if (motor.hydraulic() && motor.reason().isEmpty()) return "Hydraulic cut · M to retract";
    if (motor.linked() && motor.reason().equals("Waiting for empty vault")) return "Unloading via Create interface";
    if (motor.winching()) return "Recovering along the return path";
    if (motor.parked() && motor.occupied()>0 && motor.linked()) return "Cargo interface connected";
    if (motor.parked() && motor.occupied()>0)
      return !closeToDock()?"Esc • Stand beside the dock to collect cargo":
          collectTicks>0?"Cargo remains • Make room in your inventory":"Collect "+motor.items()+" items from the vault";
    if (motor.driveSpeed()==0) return motor.powerHint();
    if (motor.paused() && !motor.warning()) return expanded?"Step done • Recall or Resume":"Step done • Return or Resume";
    if (!motor.reason().isEmpty() && (!motor.ready() || motor.fault())) return motor.reason();
    if (motor.wireless() && motor.batteryPercent()<=10 && !motor.parked()) return "Low battery • M → Recall";
    if (motor.wireless() && motor.manual() && motor.reel()>=motor.capacity()-5) return "Near wireless range limit";
    if (!motor.wireless() && motor.manual() && motor.reel()>=motor.cutRange()-4) return "Near cable limit ("+motor.cutRange()+" m)";
    if (motor.occupied()>=motor.slots()) return "All vault slots in use";
    if (motor.spinning()) return "Live cutter and tracks can kill";
    if (arm.lit) return "Hold W to drill";
    if(!expanded && motor.ready()) return "Mine to preview   •   WASD to drive";
    if(!expanded && motor.manual()) return "Space to stop   •   Return to dock";
    return "";
  }

  public void render(GuiGraphics g,int x,int y,float partial) {
    int mid=width/2, cy=height/2;
    instruments(g);
    if (!expanded) {
      g.fill(mid-6,cy,mid-2,cy+1,PAINT);
      g.fill(mid+3,cy,mid+7,cy+1,PAINT);
      g.fill(mid,cy-1,mid+1,cy+2,WHITE);
    } else details(g,partial,x,y);

    String warning=warning();
    if (!warning.isEmpty() && !(expanded && !homePage() && scanning())) {
      var lines=font.split(Component.literal(warning),width-30);
      int bottom=barY()-4-(expanded?panelHeight():0);
      int w=lines.stream().mapToInt(font::width).max().orElse(0)+18;
      int top=bottom-10*lines.size()-8;
      plate(g,mid-w/2,top,w,bottom-top);
      for (int i=0;i<lines.size();i++)
        g.drawCenteredString(font,lines.get(i),mid,top+5+i*10,motor.warning()?ALERT:PAINT);
    }
    int left=(width-span())/2;
    plate(g,left,barY(),span(),26);
    WorksPanel.stripes(g,left+4,barY()+3,3,19);
    WorksPanel.stripes(g,left+span()-7,barY()+3,3,19);
    super.render(g,x,y,partial);
  }
}
