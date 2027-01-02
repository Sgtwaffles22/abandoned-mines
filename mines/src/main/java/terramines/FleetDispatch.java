package terramines;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import terramines.CrawlerRoute.Spec;

/** A station dispatches server-owned, dock-relative templates. No client supplies a work position. */
public final class FleetDispatch {
  public enum Op { JOIN, MODE, ASSIGN, POOL, UNDO, RUN, HOLD, RESET, STOP }
  private record Ticket(UUID target,Spec spec) {}
  private static final UUID ANY=StationPackets.NONE;
  private final MiningStation.Console console;
  private final List<UUID> members=new ArrayList<>();
  private final List<Ticket> pending=new ArrayList<>();
  private final Set<UUID> active=new HashSet<>();
  private UUID owner;
  private int revision,delay;
  private boolean shared=true,running;
  private String status="";
  FleetDispatch(MiningStation.Console console) { this.console=console; }

  boolean owns(ServerPlayer p) { return owner==null || owner.equals(p.getUUID()); }
  private void change(String text) {
    revision++;
    status=text;
    console.setChanged();
  }
  void order(ServerPlayer p,CrawlerMotor m,Op op,int slot,int version,int plans) {
    if(!owns(p) || !console.editable(p)) return;
    if(op==Op.STOP) { emergency(p);return; }
    if(op==Op.HOLD) {
      running=false;
      change("Held · current trips finish");
      return;
    }
    if(version!=revision || running) return;
    if(op==Op.RESET) {
      members.clear(); pending.clear(); active.clear(); owner=null; shared=true;
      change("Board cleared"); return;
    }
    if(m==null || !m.allowed(p) || m.getLevel()!=p.serverLevel()) return;
    var id=m.machine();
    switch(op) {
      case JOIN -> {
        if(members.contains(id)) {
          if(pending.stream().anyMatch(t->t.target.equals(id))) { status="Remove assigned jobs first";return; }
          members.remove(id);
          active.remove(id);
        } else {
          if(members.size()>=8) { status="Fleet full";return; }
          if(!m.ready() || m.jobs().armed()) { status="Park and hold the dock";return; }
          members.add(id);
        }
      }
      case MODE -> shared=!shared;
      case ASSIGN, POOL -> {
        var saved=m.jobs().templates();
        if(plans!=m.jobs().revision() || slot<0 || slot>=saved.size()) { status="Refresh saved plans";return; }
        if(pending.size()>=8) { status="Eight jobs maximum";return; }
        if(members.isEmpty() || op==Op.ASSIGN && !members.contains(id)) { status="Join a dock first";return; }
        pending.add(new Ticket(op==Op.ASSIGN?id:ANY,saved.get(slot)));
      }
      case UNDO -> { if(!pending.isEmpty()) pending.removeLast(); }
      case RUN -> {
        if(members.isEmpty() || pending.isEmpty()) return;
        running=true; delay=0;
      }
      default -> { return; }
    }
    owner=p.getUUID();
    change(running?"Checking fleet":"");
  }

  List<CrawlerMotor> fleet(ServerPlayer p) {
    return owns(p)?CrawlerDock.fleet(p,members):CrawlerDock.fleet(p);
  }
  private void emergency(ServerPlayer p) {
    if(members.isEmpty()) return;
    int online=0;
    for(var m:fleet(p)) if(members.contains(m.machine())) {
      online++;
      m.jobs().hold("Control room stop");
      if(!m.ready() && !m.paused()) m.control(p,CrawlerPackets.Action.PAUSE);
    }
    hold("STOP   "+online+"/"+members.size()+" docks reached");
  }
  void button(ServerLevel l) {
    if(owner==null) return;
    var p=l.getServer().getPlayerList().getPlayer(owner);
    if(p!=null && p.serverLevel()==l && console.editable(p)) emergency(p);
    else hold("Held · operator offline");
  }
  CompoundTag display(ServerLevel l) {
    var p=owner==null?null:l.getServer().getPlayerList().getPlayer(owner);
    return RoomPanel.readings(members,!members.isEmpty() && p!=null && p.serverLevel()==l?fleet(p):List.of(),pending.size(),running,shared);
  }
  private void hold(String msg) { running=false; change(msg); }
  void tick(ServerLevel level) {
    if(!running || --delay>0) return;
    delay=10;
    var p=level.getServer().getPlayerList().getPlayer(owner);
    if(p==null || !p.isAlive() || p.isSpectator() || !p.mayBuild() || p.serverLevel()!=level || !console.editable(p)
        || !level.mayInteract(p,console.getBlockPos())) { hold("Operator unavailable"); return; }
    var docks=new HashMap<UUID,CrawlerMotor>();
    for(var m:fleet(p)) if(members.contains(m.machine())) docks.put(m.machine(),m);
    if(docks.size()!=members.size()) { hold("Check missing dock"); return; }
    for(var m:docks.values()) {
      if(m.jobs().armed()) { hold("Local queue running");return; }
      if(active.contains(m.machine()) && m.ready()) {
        if(!m.completed()) { active.remove(m.machine()); hold("Trip interrupted");return; }
        if(m.dispatchClear()) active.remove(m.machine());
      }
    }
    if(pending.isEmpty() && active.isEmpty()) { hold("Batch complete");return; }
    if(shared && docks.values().stream().anyMatch(m->!m.dispatchClear())) {
      status="Shared · trip or unloading";return;
    }
    // Start at most one job per pass. The normal dispatch reserves its entire route
    // before another station or dock can launch, including bends and selected side cuts.
    String waiting="Waiting for an idle XL8";
    var tried=new HashSet<UUID>();
    for(int i=0;i<pending.size();i++) {
      var ticket=pending.get(i);
      for(var id:List.copyOf(members)) {
        if(!ticket.target.equals(ANY) && !ticket.target.equals(id)) continue;
        var m=docks.get(id);
        if(!m.dispatchClear() || m.driveSpeed()==0 || !tried.add(id)) continue;
        if(!level.mayInteract(p,m.getBlockPos())) { hold("Dock access denied");return; }
        String error;
        try {
          error=m.dispatch(p,new CrawlerRoute(m.tip(),m.facing(),m.pairedRails(),ticket.spec));
        } catch(IllegalArgumentException invalid) { error="Check dock alignment"; }
        if(!error.isEmpty()) {
          if(error.startsWith("Another crawler")) { waiting="Waiting for route clearance";continue; }
          // A changed site must be reviewed before moving the job to another location.
          hold(error);return;
        }
        pending.remove(i);
        active.add(id);
        members.remove(id);
        members.add(id);
        change("Sent to "+m.service().number());
        return;
      }
      if(shared) break;
    }
    status=waiting;
  }
  void report(CompoundTag out,ServerPlayer p,CrawlerMotor m,List<CrawlerMotor> fleet) {
    if(owns(p)) {
      out.put("Room",RoomPanel.readings(members,fleet,pending.size(),running,shared));
      out.putBoolean("Wall",console.hasWall());
      int index=0;
      for(var id:members.stream().sorted().toList()) out.putUUID("Member"+index++,id);
    }
    out.putBoolean("Manage",owns(p) && console.editable(p));
    out.putBoolean("Joined",m!=null && members.contains(m.machine()));
    out.putBoolean("Batch",running);
    out.putBoolean("Shared",shared);
    out.putInt("DispatchVersion",revision);

    out.putInt("Members",members.size());
    out.putInt("Pending",pending.size());
    out.putString("DispatchStatus",status);

    int i=0;
    if(m!=null) {
      out.putInt("PlansVersion",m.jobs().revision());
      out.putInt("Plans",m.jobs().templates().size());
      for(var spec:m.jobs().templates()) out.putString("Plan"+i++,spec.pattern().label+" "+spec.length()*spec.layers()+"m");
    }
    i=0;
    for(var t:pending) out.putString("Ticket"+i++,(t.target.equals(ANY)?"Any":t.target.toString().substring(0,6).toUpperCase(Locale.ROOT))
        +" · "+t.spec.pattern().label+" "+t.spec.length()*t.spec.layers()+"m");
  }
  void save(CompoundTag root) {
    if(owner==null) return;
    var tag=new CompoundTag();
    tag.putUUID("Owner",owner);
    tag.putBoolean("Shared",shared);
    tag.putInt("Version",revision);
    int i=0;
    for(var id:members) tag.putUUID("Dock"+i++,id);
    i=0;
    for(var t:pending) {
      tag.putUUID("Target"+i,t.target);
      tag.putByteArray("Job"+i++,t.spec.encode());
    }
    root.put("Dispatch",tag);
  }
  void read(CompoundTag root) {
    members.clear(); pending.clear(); active.clear(); running=false; owner=null;
    var tag=root.getCompound("Dispatch");
    if(!tag.hasUUID("Owner")) return;
    owner=tag.getUUID("Owner");
    shared=tag.getBoolean("Shared");
    revision=tag.getInt("Version")+1;
    for(int i=0;i<8;i++) {
      if(tag.hasUUID("Dock"+i)) members.add(tag.getUUID("Dock"+i));
      if(tag.hasUUID("Target"+i)) try {
        pending.add(new Ticket(tag.getUUID("Target"+i),Spec.decode(tag.getByteArray("Job"+i))));
      } catch(IllegalArgumentException invalid) { status="Invalid saved plan"; }
    }
    if(!pending.isEmpty()) status="Held after reload";
  }
}
