package terramines;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import terramines.CrawlerRoute.Spec;

/** A dock owns the plans. Only the server can arm a queue or authorize a cut. */
public final class CrawlerJobs {
  public static final int LIMIT=8;
  public enum Action { ADD, REMOVE, SAVE, DELETE, PROTECT, UNDO, GUARD, RUN, HOLD }
  public record Zone(int x1,int z1,int x2,int z2) {
    public boolean contains(BlockPos b) {
      return b.getX()>=x1 && b.getX()<=x2 && b.getZ()>=z1 && b.getZ()<=z2;
    }
  }
  public record Job(Spec spec,int seconds,int parts) {}
  private final CrawlerMotor motor;
  private final List<Zone> zones=new ArrayList<>();
  private final List<Job> queue=new ArrayList<>();
  private final List<Spec> templates=new ArrayList<>();
  private boolean guard,armed,launching,inFlight;
  private UUID operator;
  private int revision;
  private String status="";
  long nextOrder;
  CrawlerJobs(CrawlerMotor motor) { this.motor=motor; }
  public List<Zone> zones() { return Collections.unmodifiableList(zones); }
  public List<Job> queue() { return Collections.unmodifiableList(queue); }
  public List<Spec> templates() { return Collections.unmodifiableList(templates); }
  public boolean guard() { return guard; }
  public boolean armed() { return armed; }
  public int revision() { return revision; }
  public String status() { return status; }

  public boolean protectedAt(BlockPos b,BlockState state) {
    for(var area:zones) if(area.contains(b)) return true;
    if(!guard || state.isAir()) return false;
    if(state.hasBlockEntity() || state.is(BlockTags.RAILS) || state.isSignalSource()) return true;
    return switch(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace()) {
      case "create","railways","terra_mines" -> true;
      default -> false;
    };
  }
  boolean blocked(ServerLevel l,BlockPos b) { return protectedAt(b,l.getBlockState(b)); }

  private Zone zone(BlockPos a,BlockPos b) {
    var tip=motor.tip();
    for(var p:List.of(a,b)) if(Math.abs((long)p.getX()-tip.getX())>160 || Math.abs((long)p.getZ()-tip.getZ())>160)
      throw new IllegalArgumentException("Stay within 160 m of the dock");
    return new Zone(Math.min(a.getX(),b.getX()),Math.min(a.getZ(),b.getZ()),
        Math.max(a.getX(),b.getX()),Math.max(a.getZ(),b.getZ()));
  }
  private CrawlerRoute route(Spec spec) {
    return new CrawlerRoute(motor.tip(),motor.facing(),motor.pairedRails(),spec);
  }
  private int estimate(CrawlerRoute r,ServerLevel level) {
    double drive=Math.abs(motor.driveSpeed());
    double rpm=Math.max(1,Math.min(256,drive==0?64:drive)*motor.service().efficiency());
    double ticks=2*r.length*r.spec.layers()*1280/rpm;
    double power=rpm/(motor.rack().has(CrawlerRack.Module.BIT)?32:64);
    for(int i=1;i<=r.length;i++) for(var b:r.row(i).cells) {
      var state=level.getBlockState(b);
      if(!CrawlerCut.clear(state)) ticks+=Math.ceil(Math.max(1,state.getDestroySpeed(level,b)*3.3)/power);
    }
    return (int)Math.ceil(ticks/20);
  }
  String order(ServerPlayer p,Action action,int index,int expected,byte[] bytes,BlockPos a,BlockPos b) {
    if(!p.isAlive() || p.serverLevel()!=motor.getLevel() || !motor.allowed(p)) return "Owner only";
    if(action==Action.HOLD) { hold("Queue held"); return ""; }
    if(expected!=revision) return "Plan changed. Try again";
    if(armed || !motor.ready()) return "Hold queue and park before editing";
    try {
      switch(action) {
        case PROTECT -> {
          if(zones.size()>=LIMIT) return "Zone limit reached";
          var area=zone(a,b);
          if(zones.contains(area)) return "Already protected";
          zones.add(area);
        }
        case UNDO -> {
          if(zones.isEmpty()) return "No zones";
          zones.removeLast();
        }
        case GUARD -> guard=!guard;
        case SAVE -> {
          if(templates.size()>=LIMIT) return "Template slots full";
          var spec=Spec.decode(bytes);
          route(spec);
          if(templates.contains(spec)) return "Already saved";
          templates.add(spec);
        }
        case DELETE -> {
          if(index<0 || index>=templates.size()) return "Select a template";
          templates.remove(index);
        }
        case ADD -> {
          if(queue.size()>=LIMIT) return "Queue full";
          var r=route(Spec.decode(bytes));
          int[] bill=new int[CrawlerRack.Supply.values().length];
          String error=RouteWorks.survey(motor,r,p,bill,new byte[129]);
          if(!error.isEmpty()) return error;
          queue.add(new Job(r.spec,estimate(r,p.serverLevel()),Arrays.stream(bill).sum()));
        }
        case REMOVE -> {
          if(index<0 || index>=queue.size()) return "Select a job";
          queue.remove(index);
        }
        case RUN -> {
          if(queue.isEmpty()) return "Queue empty";
          operator=p.getUUID();
          armed=true;
        }
        default -> { return "Unknown order"; }
      }
    } catch(IllegalArgumentException e) { return e.getMessage(); }
    changed(armed?"Queue armed":"");
    return "";
  }
  private void changed(String text) {
    status=text;
    revision++;
    motor.sync();
  }
  private void waiting(String text) {
    if(!text.equals(status)) changed(text);
  }
  void hold(String reason) {
    if(!armed || launching) return;
    armed=inFlight=false;
    operator=null;
    changed(reason);
  }
  void tick(ServerLevel l,boolean draining) {
    if(!armed) return;
    var p=l.getServer().getPlayerList().getPlayer(operator);
    if(p==null || !p.isAlive() || p.serverLevel()!=l || !motor.allowed(p)) { hold("Operator unavailable"); return; }
    if(!motor.ready()) return;
    if(inFlight && !motor.completed()) { hold("Job interrupted"); return; }
    if(motor.items()!=0 || draining) { waiting("Waiting for cargo output"); return; }
    if(motor.service().busy() || motor.service().due()) { waiting("Waiting for service / parts"); return; }
    if(queue.isEmpty()) { hold("Queue complete"); return; }
    if(motor.driveSpeed()==0) { waiting("Waiting for power"); return; }
    // Rebuild against current rails, attachments, protections, terrain and permissions.
    launching=true;
    try {
      String problem=motor.dispatch(p,route(queue.getFirst().spec));
      if(!problem.isEmpty()) { launching=false; hold(problem); return; }
      queue.removeFirst();
      inFlight=true;
      changed("Running · "+queue.size()+" pending");
    } catch(IllegalArgumentException badRoute) {
      launching=false;
      hold("Check route at dock");
    } finally { launching=false; }
  }

  void write(CompoundTag t,boolean packet) {
    var n=new CompoundTag();
    n.putInt("Revision",revision);
    n.putBoolean("Guard",guard);
    n.putBoolean("Armed",armed);
    if(packet) n.putString("Status",status);
    for(int i=0;i<zones.size();i++) {
      var z=zones.get(i);
      n.putIntArray("Zone"+i,new int[]{z.x1,z.z1,z.x2,z.z2});
    }
    for(int i=0;i<templates.size();i++) n.putByteArray("Template"+i,templates.get(i).encode());
    for(int i=0;i<queue.size();i++) {
      var j=queue.get(i);
      n.putByteArray("Job"+i,j.spec.encode());
      n.putInt("Seconds"+i,j.seconds);
      n.putInt("Parts"+i,j.parts);
    }
    t.put("Planner",n);
  }
  void read(CompoundTag t,boolean packet) {
    var n=t.getCompound("Planner");
    if(packet && revision!=0 && revision==n.getInt("Revision") && armed==n.getBoolean("Armed")) return;
    revision=n.getInt("Revision");
    guard=n.getBoolean("Guard");
    // Never restart unattended work on chunk load. The motor persists its current trip.
    armed=packet && n.getBoolean("Armed");
    status=!packet && n.getBoolean("Armed")?"Queue held after reload":n.getString("Status");
    zones.clear(); templates.clear(); queue.clear();
    for(int i=0;i<LIMIT;i++) {
      var z=n.getIntArray("Zone"+i);
      if(z.length==4) zones.add(new Zone(z[0],z[1],z[2],z[3]));
      try {
        if(n.contains("Template"+i)) templates.add(Spec.decode(n.getByteArray("Template"+i)));
        if(n.contains("Job"+i)) queue.add(new Job(Spec.decode(n.getByteArray("Job"+i)),n.getInt("Seconds"+i),n.getInt("Parts"+i)));
      } catch(IllegalArgumentException invalid) {
        status="Skipped invalid saved route";
      }
    }
  }
}
