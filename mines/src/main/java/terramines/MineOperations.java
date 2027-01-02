package terramines;

import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.elevator.*;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.station.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.items.IItemHandler;
import static terramines.StationPackets.Command;

/** Local instruments. Movement and inventory transfer remain entirely with Create. */
final class MineOperations {
  private static final String DESK="terra_mines:freight_desk";
  private final MiningStation.Console desk;
  private final RailScope scope=new RailScope();
  private MineWorks.Site site;
  private boolean located,automatic,held,alarm;
  private int threshold=75;
  private UUID driver;
  private long stableSince;
  private int lastItems=-1,lastFloor;
  private int lastY=Integer.MIN_VALUE;
  private long changedY;
  private Lift passenger,freight;
  private String status="Manual";
  MineOperations(MiningStation.Console desk) { this.desk=desk; }
  boolean signal() { return automatic && alarm; }
  boolean owns(ServerPlayer p) { return driver==null || driver.equals(p.getUUID()) || p.hasPermissions(2); }
  void save(CompoundTag t) {
    t.putInt("TripPercent",threshold);
    if(automatic && driver!=null) t.putUUID("FreightOperator",driver);
  }
  void load(CompoundTag t) {
    int pct=t.getInt("TripPercent");
    threshold=pct>=25 && pct<=100 && pct%25==0?pct:75;
    driver=t.hasUUID("FreightOperator")?t.getUUID("FreightOperator"):null;
    automatic=driver!=null;
    located=false; lastItems=-1;
  }

  record Cargo(int count,int percent,int slots) {
    static Cargo of(IItemHandler inv) {
      if(inv==null || inv.getSlots()==0) return new Cargo(0,0,0);
      double used=0;
      int count=0;
      for(int i=0;i<inv.getSlots();i++) {
        var stack=inv.getStackInSlot(i);
        if(stack.isEmpty()) continue;
        count+=stack.getCount();
        used+=Math.min(1.,(double)stack.getCount()/Math.max(1,Math.min(inv.getSlotLimit(i),stack.getMaxStackSize())));
      }
      return new Cargo(count,(int)Math.floor(100*used/inv.getSlots()),inv.getSlots());
    }
    void write(CompoundTag tag,String prefix) {
      tag.putInt(prefix+"Items",count); tag.putInt(prefix+"Pct",percent); tag.putInt(prefix+"Slots",slots);
    }
  }
  private record Lift(ElevatorColumn column,ElevatorContactBlockEntity landing,Cargo cargo,int y,int stop,String position) {}
  private Lift read(ServerLevel l,int x) {
    var a=site.at(x,site.top()-1,3);
    var b=site.at(x,site.bottom()-1,3);
    if(!SurveyMenu.loaded(l,a) || !(l.getBlockEntity(a) instanceof ElevatorContactBlockEntity upper)
        || !(l.getBlockEntity(b) instanceof ElevatorContactBlockEntity)
        || LegacyData.read(upper.getPersistentData(),"terra_mines:mill").contains("terra_mines:mill")) return null;
    var box=new AABB(b).expandTowards(0,a.getY()-b.getY(),0).inflate(6);
    for(var entity:l.getEntitiesOfClass(GantryContraptionEntity.class,box)) {
      if(!(entity.getContraption() instanceof ElevatorContraption car)) continue;
      var col=ElevatorColumn.get(l,car.getGlobalColumn());
      if(col==null || !col.isActive() || !col.contactAt(a.getY()).equals(a)
          || !col.getContacts().contains(a) || !col.getContacts().contains(b)) continue;
      double h=entity.getY()+car.getContactYOffset();
      Integer target=car.getCurrentTargetY(l);
      int stop=target==null || h!=target?0:h==a.getY()?1:h==b.getY()?-1:0;
      String where=stop==1?"Surface":stop==-1?"Mines":target==null || h==target?"Held":target>h?"Rising":"Descending";
      return new Lift(col,upper,Cargo.of(car.getStorage().getAllItems()),(int)Math.round(h)+1,stop,where);
    }
    return null;
  }
  private boolean available(ServerLevel l) {
    if(freight==null) return false;
    var tag=freight.landing.getPersistentData();
    if(!tag.contains(DESK)) return true;
    var pos=BlockPos.of(tag.getLong(DESK));
    if(pos.equals(desk.getBlockPos())) return true;
    return SurveyMenu.loaded(l,pos) && (!(l.getBlockEntity(pos) instanceof MiningStation.Console c) || !c.ops.automatic);
  }
  private boolean permitted(ServerPlayer p) {
    if(p==null || p.isSpectator() || !p.isAlive() || !p.mayBuild() || p.level()!=desk.getLevel()
        || !desk.editable(p) || freight==null) return false;
    var l=p.serverLevel();
    return l.mayInteract(p,desk.getBlockPos()) && l.mayInteract(p,freight.landing.getBlockPos())
        && l.mayInteract(p,freight.column.contactAt(site.bottom()-1));
  }
  private void refresh(ServerLevel l) {
    if(!located) {
      site=MineWorks.nearConsole(l,desk.getBlockPos());
      located=true;
    }
    if(site==null) return;
    passenger=read(l,0); freight=read(l,site.freightCenter());
    held=l.hasSignal(desk.getBlockPos().above(),Direction.UP) || desk.emergency();
  }
  static int destination(int stop,int count,int percent,int threshold,long idle) {
    if(idle<60) return 0;
    if(stop==1 && count==0) return -1;
    if(stop==-1 && count>0 && percent>=threshold) return 1;
    return 0;
  }
  void tick(ServerLevel l) {
    long now=l.getGameTime();
    if((now+desk.getBlockPos().asLong())%10!=0) return;
    refresh(l);
    if(site==null) return;
    if(freight==null || freight.stop!=0 || lastY!=freight.y) {
      changedY=now;
      lastY=freight==null?Integer.MIN_VALUE:freight.y;
    }
    status=cycle(l,now);
    if(freight!=null && freight.stop==0 && now-changedY>=200) status="Check shaft";
    alarm=automatic && (freight==null || held || status.startsWith("Check") || status.startsWith("Owner"))
        || freight!=null && freight.cargo.percent>=95 && freight.stop==1
        || status.equals("Check shaft");
    if(desk.getBlockPos().getY()<site.top()-8 && (desk.hasWall() || automatic)
        && (now+desk.getBlockPos().asLong())%320==0)
      l.playSound(null,desk.getBlockPos(),CrawlerSound.MOTOR_IDLE.event(),net.minecraft.sounds.SoundSource.BLOCKS,.22f,.72f);
  }
  private String cycle(ServerLevel l,long now) {
    if(!automatic || freight==null || held || !available(l) || freight.stop==0
        || freight.cargo.slots==0 || !permitted(l.getServer().getPlayerList().getPlayer(driver))) {
      lastItems=-1;
      return !automatic?"Manual":held?"Redstone hold":freight==null?"Check lift":!available(l)?"Check controller":
          freight.stop==0?"In transit":freight.cargo.slots==0?"Check vaults":"Owner away / protected";
    }
    if(lastItems!=freight.cargo.count || freight.stop!=lastFloor) {
      lastItems=freight.cargo.count; lastFloor=freight.stop; stableSince=now;
    }
    int to=destination(lastFloor,lastItems,freight.cargo.percent,threshold,now-stableSince);
    if(to!=0) {
      freight.column.target((to==1?site.top():site.bottom())-1);
      lastItems=-1;
      return "Dispatched";
    }
    return lastFloor==1?lastItems>0?"Awaiting unload":"Departing":freight.cargo.percent>=threshold?"Departing":"Loading";
  }
  String display() {
    return freight==null?"Freight offline":freight.position+" Y"+freight.y+" / "+freight.cargo.percent+"% / "+status;
  }
  void instruments(CompoundTag data) {
    if(site!=null) {
      if(desk.getBlockPos().equals(OperationsRoom.console(site,true))) data.putString("RoomType","Surface");
      else if(desk.getBlockPos().equals(OperationsRoom.console(site,false))) data.putString("RoomType","Mine");
    }
    data.putString("Site",site==null?"Mine Control":site.kind().name);
    boolean warn=alarm;
    for(int i=0;i<data.getInt("Size");i++) warn|=data.getCompound("Row"+i).getBoolean("Warn");
    data.putBoolean("Alarm",warn);
    if(freight!=null) data.putString("Freight",display());
  }
  private String order(ServerPlayer p,Command cmd) {
    var l=p.serverLevel();
    if(!desk.editable(p)) return "Station locked";
    if(cmd==Command.MANUAL) {
      automatic=false;driver=null;lastItems=-1;status="Manual";desk.setChanged();
      return "Automatic trips off";
    }
    if(!permitted(p) || !available(l)) return "Check contacts, controller and permissions";
    if(cmd==Command.LIMIT) {
      threshold=threshold%100+25; lastItems=-1; desk.setChanged(); return "Load target "+threshold+"%";
    }
    if(held) return "Release redstone / emergency stop";
    if(cmd==Command.AUTO) {
      if(freight.cargo.slots==0) return "Attach freight vaults first";
      var contact=freight.landing;
      contact.getPersistentData().putLong(DESK,desk.getBlockPos().asLong());
      contact.setChanged();
      driver=p.getUUID(); automatic=true;lastItems=-1;desk.setChanged();status="Armed";
      return "Automatic trips enabled";
    }
    if(cmd!=Command.UP && cmd!=Command.DOWN) return "Unknown command";
    if(freight.stop==0) return "Wait for docking";
    order(p,Command.MANUAL);
    freight.column.target((cmd==Command.UP?site.top():site.bottom())-1);
    return cmd==Command.UP?"Surface requested":"Mines requested";
  }
  private void lift(CompoundTag t,String key,Lift car) {
    if(car==null) return;
    t.putString(key,car.position+"   Y "+car.y);
    car.cargo.write(t,key);
    t.putBoolean(key+"Docked",car.stop!=0);
  }
  CompoundTag report(ServerPlayer p,StationPackets.Request q,List<CrawlerMotor> fleet) {
    var l=p.serverLevel();
    var tag=new CompoundTag();
    refresh(l);
    var cmd=Command.values()[q.slot()];
    if(cmd!=Command.READ && cmd!=Command.START && cmd!=Command.STOP) tag.putString("Message",order(p,cmd));
    instruments(tag);
    tag.putBoolean("Auto",automatic); tag.putInt("Limit",threshold);
    tag.putBoolean("Edit",permitted(p) && available(l));
    tag.putString("Mode",held?"Redstone hold":status);
    lift(tag,"Passenger",passenger);lift(tag,"FreightCar",freight);
    var origin=desk.getBlockPos();
    if(site!=null) {
      origin=site.at(0,site.bottom(),0);
      express(l,p,q,cmd,tag);
      var pony=MineEngine.id(l,site);
      if(Create.RAILWAYS.trains.containsKey(pony)) ProductionLedger.get(l).watch(origin,pony,false);
    }
    int used=0,slots=0,blocked=0;
    for(var motor:fleet) {
      used+=motor.occupied(); slots+=motor.slots();
      if(motor.waitingForUnload() || motor.fault() || motor.occupied()>=motor.slots()) blocked++;
    }
    tag.putInt("Used",used); tag.putInt("Slots",slots); tag.putInt("Blocked",blocked);
    tag.put("Totals",ProductionLedger.get(l).summary(l.getGameTime(),origin));
    scope.write(l,origin,tag);
    return tag;
  }
  private void express(ServerLevel l,ServerPlayer p,StationPackets.Request q,Command cmd,CompoundTag t) {
    var train=Create.RAILWAYS.trains.get(SurfaceTrain.id(l,site));
    if(train==null || train.graph==null) {
      if(cmd==Command.START || cmd==Command.STOP) t.putString("Message","Ore Express unavailable");
      return;
    }
    ProductionLedger.get(l).watch(desk.getBlockPos(),train.id,true);
    var pos=SurfaceTrain.station(site);
    GlobalStation home=SurveyMenu.loaded(l,pos) && l.getBlockEntity(pos) instanceof StationBlockEntity be?be.getStation():null;
    boolean edit=desk.editable(p) && OreHaul.permitted(p,train) && l.mayInteract(p,pos);
    t.putBoolean("Driver",edit); t.putBoolean("Train",true);
    var points=train.graph.getPoints(EdgePointType.STATION).stream()
        .filter(o->o!=home && !o.assembling && o.name!=null && !o.name.isBlank() && !o.name.equals("Track Station"))
        .sorted(Comparator.comparing((GlobalStation o)->o.name).thenComparing(GlobalStation::getId)).limit(128).toList();
    t.putInt("Stops",points.size());
    for(int i=0;i<points.size();i++) {
      t.putString("Name"+i,shortName(points.get(i).name)); t.putUUID("Id"+i,points.get(i).getId());
    }
    if(cmd==Command.START || cmd==Command.STOP) {
      String msg="Only the driver can dispatch";
      if(edit && cmd==Command.STOP) {
        msg="No automatic Ore Express schedule";
        if(OreHaul.dispatch(train)!=null) {
          train.runtime.discardSchedule(); Create.RAILWAYS.markTracksDirty(); msg="Automatic haul stopped";
        }
      } else if(edit) {
        var dest=points.stream().filter(o->o.getId().equals(q.id())).findFirst().orElse(null);
        int min=q.revision();
        msg=home==null || train.graph.getPoint(EdgePointType.STATION,home.getId())!=home?"Check surface station":
            dest==null?"Destination changed":min!=1 && min!=64 && min!=256 && min!=1024?"Invalid cargo target":
            SurfaceTrain.start(train,home,dest,min);
      }
      t.putString("Message",shortName(msg));
    }
    t.putBoolean("Schedule",train.runtime.getSchedule()!=null);
    var route=OreHaul.dispatch(train);
    if(route!=null) {
      t.putBoolean("Haul",true);
      t.putInt("Minimum",Math.max(1,route.getInt("TerraMinimum")));
      var legs=train.runtime.getSchedule().entries;
      t.putString("Route",shortName(legs.getLast().instruction.getData().getString("Text")));
    }
    t.putString("TrainAt",train.derailed?"Derailed":train.getCurrentStation()!=null?shortName(train.getCurrentStation().name):
        train.navigation.destination!=null?"To "+shortName(train.navigation.destination.name):"On line");
    int n=Math.min(train.carriages.size()-1,3);
    t.putInt("Cars",n);
    for(int i=1;i<=n;i++) {
      var storage=train.carriages.get(i).storage;
      Cargo.of(storage==null?null:storage.getMountedItems()).write(t,"Car"+i);
    }
  }
  private static String shortName(String s) { return s.substring(0,Math.min(s.length(),64)); }
}
