package terramines.client;

import terramines.*;
import terramines.StationPackets.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import static terramines.client.WorksPanel.*;
import static terramines.StationPackets.*;

/** Read-only live video. Driving always requires a paired hand-held remote. */
public final class StationScreen extends Screen {
  private final BlockPos station;
  private Report report;
  private UUID selected=NONE;
  private int tab,page,poll,age,confirm,lens;
  private boolean watching;
  private int plan,ticket,boardVersion;
  private FleetDispatch.Op check;
  private void dispatch(FleetDispatch.Op op) {
    if((op==FleetDispatch.Op.RUN || op==FleetDispatch.Op.RESET) && check!=op) {
      check=op; rebuildWidgets(); return;
    }
    check=null;
    exportMessage="";
    var data=report.service();
    PacketDistributor.sendToServer(new Request(station,selected,Action.DISPATCH,op,plan,
        data.getInt("DispatchVersion"),data.getInt("PlansVersion")));
    poll=6;
    rebuildWidgets();
  }
  private int minimum=1;
  private UUID destination=NONE;
  private boolean drops;
  private String notice="";
  private int noticeTime;
  private net.minecraft.nbt.CompoundTag ops=new net.minecraft.nbt.CompoundTag();
  private void command(Command cmd) {
    PacketDistributor.sendToServer(new Request(station,cmd==Command.START?destination:selected,Action.MINE,
        FleetDispatch.Op.HOLD,cmd.ordinal(),minimum,0));
    poll=10;
  }
  private void opsKeys() {
    for(int i=0;i<4;i++) {
      int pageId=6+i;
      key(10+i*74,30,70,new String[]{"Rail map","Lifts","Express","Output"}[i],true,tab==pageId,
          ()->{tab=pageId;noticeTime=poll=0;rebuildWidgets();});
    }
    if(ops.isEmpty()) return;
    if(tab==7) {
      boolean edit=ops.getBoolean("Edit"),auto=ops.getBoolean("Auto");
      boolean docked=edit && ops.getBoolean("FreightCarDocked");
      key(12,148,89,"Load "+ops.getInt("Limit")+"%",edit,false,()->command(Command.LIMIT));
      key(105,148,96,"Automatic",edit && !auto,auto,()->command(Command.AUTO));
      key(205,148,96,"Manual",report.editable() && auto,!auto,()->command(Command.MANUAL));
      key(12,170,142,"Call to surface",docked,false,()->command(Command.UP));
      key(158,170,143,"Send to mines",docked,false,()->command(Command.DOWN));
    }
    if(tab==8) {
      int n=ops.getInt("Stops"),index=0;
      for(int i=0;i<n;i++) if(destination.equals(ops.getUUID("Id"+i))) index=i;
      destination=n>0?ops.getUUID("Id"+index):NONE;
      int sel=index;
      boolean auto=ops.getBoolean("Haul"),edit=ops.getBoolean("Driver");
      key(12,143,21,"<",n>1 && !auto,false,()->{destination=ops.getUUID("Id"+((sel+n-1)%n)); rebuildWidgets();});
      key(280,143,21,">",n>1 && !auto,false,()->{destination=ops.getUUID("Id"+((sel+1)%n)); rebuildWidgets();});
      int target=auto?ops.getInt("Minimum"):minimum;
      key(12,169,142,"Min. "+target+(target==1?" item":" items"),!auto && ops.getBoolean("Train"),false,()->{
        minimum=switch(minimum) { case 1->64;case 64->256;case 256->1024;default->1; };rebuildWidgets();
      });
      key(158,169,143,auto?"STOP haul":"Run schedule",edit && (auto || n>0 && !ops.getBoolean("Schedule")),auto,
          ()->command(auto?Command.STOP:Command.START));
    }
    if(tab==9) key(216,56,81,drops?"Items":"Ore blocks",true,drops,()->{drops=!drops;rebuildWidgets();});
  }
  private void opsText(GuiGraphics g,int mx,int my) {
    well(g,left+10,top+52,292,tab==6?159:tab==9?160:86);
    if(ops.isEmpty()) {text(g,"Reading instruments...",18,62,MUTED);return;}
    String help="";
    String site=ops.getString("Site").toUpperCase(Locale.ROOT);
    if(tab==6) {
      int x=left+17,y=top+61;
      g.fill(x,y,x+141,y+141,INK);
      var known=BitSet.valueOf(ops.getLongArray("Known"));
      for(int i=known.nextSetBit(0);i>=0;) {
        int end=Math.min(known.nextClearBit(i),i-i%141+141);
        g.fill(x+i%141,y+i/141,x+i%141+end-i,y+i/141+1,0xff282e33);
        i=known.nextSetBit(end);
      }
      for(int k=6;k<141;k+=16) {
        g.fill(x+k,y,x+k+1,y+141,0x223de5c7);g.fill(x,y+k,x+141,y+k+1,0x223de5c7);
      }
      var rails=BitSet.valueOf(ops.getLongArray("Rails"));
      for(int i=rails.nextSetBit(0);i>=0;i=rails.nextSetBit(i+1)) {
        int a=x+i%141,b=y+i/141;g.fill(a,b,a+2,b+2,GOLD);
      }
      int[] lights=ops.getIntArray("Signals"),cars=ops.getIntArray("Wheels");
      int red=0,green=0,yellow=0,count=0;
      String hover="";
      for(int mark:lights) {
        int i=mark&65535,state=mark>>>16;
        if(state==3) red++;if(state==2) yellow++;if(state==1) green++;
        lamp(g,x+i%141-1,y+i/141-1,new int[]{EDGE,LIVE,PAINT,ALERT}[state]);
      }
      for(int mark:cars) {
        int i=mark&65535,a=x+i%141,b=y+i/141;
        boolean lead=mark>65535;
        g.fill(a-1,b-1,a+2,b+2,0xff60c8fc);
        if(lead) {
          count++;lamp(g,a-1,b-1,0xff60c8fc);
          if(Math.abs(mx-a)<6 && Math.abs(my-b)<6) hover=ops.getString("Unit"+i);
        }
      }
      text(g,"N",20,64,MUTED);
      text(g,font.plainSubstrByWidth(site,124),168,62,GOLD);
      var center=BlockPos.of(ops.getLong("Center"));
      text(g,"Y "+center.getY()+"  /  141 m",168,78,MUTED);
      lamp(g,left+169,top+99,0xff60c8fc);
      text(g,count+" trains",180,97,TEXT);
      lamp(g,left+169,top+114,LIVE);text(g,green+" clear",180,112,TEXT);
      lamp(g,left+169,top+129,PAINT);text(g,yellow+" caution",180,127,TEXT);
      lamp(g,left+169,top+144,ALERT);text(g,red+" stop",180,142,TEXT);
      int blocked=ops.getInt("Blocked"),used=ops.getInt("Used"),slots=ops.getInt("Slots");
      text(g,"XL8   "+used+"/"+slots+" slots",168,160,MUTED);
      meter(g,left+168,top+171,123,3,used/(float)Math.max(1,slots),blocked>0?ALERT:LIVE);
      boolean inside=mx>=x && mx<x+141 && my>=y && my<y+141;
      text(g,blocked>0?blocked+" need attention":rails.isEmpty()?"No loaded track":"Loaded track",168,180,blocked>0?ALERT:GOLD);
      text(g,font.plainSubstrByWidth(!hover.isEmpty()?hover:inside?"X"+(center.getX()+mx-x-70)+" Z"+(center.getZ()+my-y-70):"Hover for position",128),168,194,TEXT);
      return;
    } else if(tab==7) {
      text(g,site,17,60,GOLD);
      value(g,ops.getString("Mode"),60,ops.getBoolean("Alarm")?ALERT:LIVE);
      for(int i=0;i<2;i++) {
        String k=i==0?"Passenger":"FreightCar";
        int y=80+16*i;
        lamp(g,left+18,top+y+2,ops.getBoolean(k+"Docked")?LIVE:ops.contains(k)?GOLD:EDGE);
        text(g,i==0?"Passenger":"Freight",29,y,TEXT);
        value(g,ops.contains(k)?ops.getString(k):"Offline",y,MUTED);
      }
      int pct=ops.getInt("FreightCarPct");
      text(g,"Vaults   "+ops.getInt("FreightCarItems")+" items",17,113,TEXT);
      value(g,pct+"%   /   "+ops.getInt("FreightCarSlots")+" slots",113,pct>=95?ALERT:GOLD);
      meter(g,left+17,top+126,278,4,pct/100f,PAINT);
      help=!ops.contains("FreightCar")?"Load a restored freight lift nearby":ops.getBoolean("Auto")?"Returns empty   /   Power above to hold":"Calling a floor switches to manual";
    } else if(tab==8) {
      boolean haul=ops.getBoolean("Haul");
      text(g,"ORE EXPRESS",17,60,GOLD);
      value(g,ops.getBoolean("Train")?font.plainSubstrByWidth(ops.getString("TrainAt"),175):"Offline",60,MUTED);
      for(int i=1;i<=3;i++) {
        String k="Car"+i;int y=62+i*17;
        int pct=ops.getInt(k+"Pct");
        text(g,"Car "+i,17,y,TEXT);
        meter(g,left+57,top+y+2,121,5,pct/100f,pct>=95?ALERT:PAINT);
        value(g,ops.getInt(k+"Slots")==0?"No storage":ops.getInt(k+"Items")+" items  "+pct+"%",y,MUTED);
      }
      String name="Connect a named stop";
      for(int i=0;i<ops.getInt("Stops");i++) if(destination.equals(ops.getUUID("Id"+i))) name=ops.getString("Name"+i);
      name=font.plainSubstrByWidth(haul?ops.getString("Route"):name,232);
      text(g,name,(312-font.width(name))/2,148,GOLD);
      help=!ops.getBoolean("Train")?"Restore the Ore Express at a mine":haul?"Cyclic haul   /   Returns empty":ops.getBoolean("Schedule")?"Create schedule installed":"Loads here   /   Unloads at destination";
    } else {
      var d=ops.getCompound("Totals");
      long[] series=d.getLongArray(drops?"Yield":"Trend");
      long max=Arrays.stream(series).max().orElse(0);
      text(g,"XL8   /   LAST HOUR",17,61,GOLD);
      text(g,Arrays.stream(series).sum()+(drops?" items":" ore blocks"),17,77,TEXT);
      value(g,"Peak "+max+" / 5 min",79,MUTED);
      for(int i=0;i<series.length;i++) {
        int x=left+18+i*23,h=(int)(39*series[i]/Math.max(1,max));
        g.fill(x,top+92,x+20,top+133,STEEL);
        g.fill(x,top+133-h,x+20,top+133,drops?LIVE:PAINT);
        if(mx>=x && mx<x+20 && my>=top+92 && my<top+134) help=series[i]+"  /  "+(60-i*5)+" to "+(55-i*5)+" min ago";
      }
      text(g,"60m",18,137,MUTED); value(g,"Now",137,MUTED);
      text(g,"XL8 ore  "+d.getLong("Ore"),17,152,TEXT);
      value(g,"Cut  "+d.getLong("Blocks"),152,TEXT);
      text(g,"Pit Pony  "+d.getLong("Pony"),17,166,LIVE);
      value(g,"Express  "+d.getLong("Express"),166,LIVE);
      text(g,"District output",17,180,GOLD);
      value(g,(d.getLong("Items")+d.getLong("StationItems"))+" items",180,GOLD);
      if(help.isEmpty()) help="XL8 "+d.getLong("Items")+" items   /   Drills "+d.getLong("StationItems")+" items";
    }
    text(g,font.plainSubstrByWidth(noticeTime>0?notice:help,283),15,198,noticeTime>0?GOLD:MUTED);
  }
  private void board() {
    var data=report.service();
    boolean running=data.getBoolean("Batch"),joined=data.getBoolean("Joined");
    boolean edit=data.getBoolean("Manage") && !running;
    int count=data.getInt("Plans"),jobs=data.getInt("Pending");
    plan=Math.clamp(plan,0,Math.max(0,count-1));
    ticket=Math.clamp(ticket,0,Math.max(0,jobs-1));
    key(116,55,87,joined?"Leave fleet":"Join fleet",edit && !selected.equals(NONE),joined,()->dispatch(FleetDispatch.Op.JOIN));
    key(207,55,89,data.getBoolean("Shared")?"Shared":"Parallel",edit,false,()->dispatch(FleetDispatch.Op.MODE));
    key(116,78,20,"<",edit && plan>0,false,()->{plan--;check=null;rebuildWidgets();});
    key(276,78,20,">",edit && plan+1<count,false,()->{plan++;check=null;rebuildWidgets();});
    key(116,99,87,"Assign here",edit && joined && count>0 && jobs<8,false,()->dispatch(FleetDispatch.Op.ASSIGN));
    key(207,99,89,"Any idle",edit && count>0 && jobs<8 && data.getInt("Members")>0,false,()->dispatch(FleetDispatch.Op.POOL));
    key(116,121,20,"<",ticket>0,false,()->{ticket--;rebuildWidgets();});
    key(276,121,20,">",ticket+1<jobs,false,()->{ticket++;rebuildWidgets();});
    key(116,144,54,"Undo",edit && jobs>0,false,()->dispatch(FleetDispatch.Op.UNDO));
    key(173,144,54,check==FleetDispatch.Op.RESET?"Sure?":"Clear",edit,false,()->dispatch(FleetDispatch.Op.RESET));
    key(230,144,66,running?"Hold":check==FleetDispatch.Op.RUN?"Confirm":"Run",running?data.getBoolean("Manage"):edit && jobs>0,true,
        ()->dispatch(running?FleetDispatch.Op.HOLD:FleetDispatch.Op.RUN));
  }
  private void boardText(GuiGraphics g) {
    var data=report.service();
    int count=data.getInt("Plans"),jobs=data.getInt("Pending");
    String saved=count==0?"Save in Routes > Jobs":(plan+1)+"/"+count+"  "+data.getString("Plan"+plan);
    String job=jobs==0?"No pending jobs":(ticket+1)+"/"+jobs+"  "+data.getString("Ticket"+ticket);
    g.drawCenteredString(font,font.plainSubstrByWidth(saved,136),left+206,top+83,TEXT);
    g.drawCenteredString(font,font.plainSubstrByWidth(job,136),left+206,top+126,GOLD);
    String msg=check==FleetDispatch.Op.RESET?"Remove members and jobs?":check==FleetDispatch.Op.RUN?"Cuts from member docks. Confirm?":
        !data.getBoolean("Manage")?"Another operator owns this board":data.getString("DispatchStatus");
    if(msg.isBlank()) msg="Undo removes the last job";
    text(g,data.getInt("Members")+" docks  /  "+jobs+" pending",117,165,GOLD);
    text(g,font.plainSubstrByWidth(msg,179),117,177,MUTED);
  }
  private int left,top;
  private String exportMessage="";
  private int exportTicks;
  private void exportRoom() {
    exportTicks=80;
    var folder=minecraft.gameDirectory.toPath().resolve("schematics");
    try(var in=minecraft.getResourceManager().open(net.minecraft.resources.ResourceLocation.parse(
          "terra_mines:ponder/control_room.nbt"))) {
      java.nio.file.Files.createDirectories(folder);
      java.nio.file.Files.copy(in,folder.resolve("XL8_Control_Room.nbt"));
      exportMessage="Saved XL8_Control_Room.nbt";
    } catch(java.nio.file.FileAlreadyExistsException exists) {
      exportMessage="XL8_Control_Room.nbt already exists";
    } catch(java.io.IOException problem) {
      exportMessage="Cannot write to the schematics folder";
    }
  }
  private void roomKeys() {
    if(report==null) return;
    var data=report.service();
    var panel=data.getCompound("Room");
    int size=panel.getInt("Size");
    var members=report.fleet();
    for(int i=0;i<size;i++) {
      var row=panel.getCompound("Row"+i);
      if(!row.getBoolean("Online")) continue;
      for(int j=0;j<members.size();j++) {
        var uuid=members.get(j).id();
        if(!data.hasUUID("Member"+i) || !uuid.equals(data.getUUID("Member"+i))) continue;
        int index=j;
        key(11,41+i*16,53,id(uuid),true,selected.equals(uuid),()->{tab=0;choose(index);});
        break;
      }
    }
    key(10,194,104,"Save schematic",true,false,this::exportRoom);
    key(120,194,78,"Hold batch",data.getBoolean("Manage") && data.getBoolean("Batch"),false,()->dispatch(FleetDispatch.Op.HOLD));
    key(204,194,98,"STOP fleet",size>0 && data.getBoolean("Manage"),false,()->dispatch(FleetDispatch.Op.STOP));
  }
  private void roomText(GuiGraphics g) {
    well(g,left+9,top+27,294,162);
    if(report==null) return;
    var data=report.service();
    var panel=data.getCompound("Room");
    int size=panel.getInt("Size");
    text(g,"UNIT",18,31,MUTED);
    text(g,"JOB",69,31,MUTED);
    text(g,"STATE",138,31,MUTED);
    text(g,"CUT",201,31,MUTED);
    text(g,"LOAD",237,31,MUTED);
    text(g,"CARE",272,31,MUTED);
    for(int i=0;i<size;i++) {
      var row=panel.getCompound("Row"+i);
      int y=44+16*i;
      if(i%2==0) g.fill(left+65,top+y-4,left+300,top+y+12,0xff252931);
      text(g,row.getString("State"),138,y,row.getBoolean("Warn")?ALERT:LIVE);
      if(!row.getBoolean("Online")) { text(g,row.getString("ID"),18,y,MUTED);continue; }
      text(g,font.plainSubstrByWidth(row.getString("Job"),66),69,y,TEXT);
      for(int k=0;k<3;k++) {
        int pct=row.getInt(k==0?"Cut":k==1?"Fill":"Health");
        int x=201+35*k;
        text(g,pct<0?"--":pct+"%",x,y,TEXT);
        if(pct>=0) meter(g,left+x,top+y+9,26,2,pct/100f,k==1?PAINT:k==2 && pct<=25?ALERT:LIVE);
      }
    }
    if(size==0) {
      text(g,data.getBoolean("Manage")?"Join a parked XL8 from Dispatch":"Another operator owns this fleet",57,85,GOLD);
      text(g,"Save the room for your Schematic Table",48,108,TEXT);
    }
    String note=data.getString("DispatchStatus");
    if(note.isBlank()) note=panel.getInt("Queue")+" pending";
    if(!exportMessage.isEmpty()) note=exportMessage;
    text(g,font.plainSubstrByWidth(note,217),15,175,note.startsWith("STOP")?ALERT:GOLD);
    value(g,data.getBoolean("Wall")?"WALL ON":"NO WALL",175,data.getBoolean("Wall")?LIVE:MUTED);
  }

  private StationScreen(BlockPos at) { super(Component.literal("Mining Control Station")); station=at;
    var level=Minecraft.getInstance().level;
    if(level!=null && level.getBlockEntity(at) instanceof terramines.MiningStation.Console c)
      tab=switch(c.wall().getString("RoomType")) {
        case "Surface" -> 7;
        case "Mine" -> 5;
        default -> 0;
      };
  }
  public static void open(BlockPos at) { Minecraft.getInstance().setScreen(new StationScreen(at)); }
  public static void receive(Report r) {
    if(!(Minecraft.getInstance().screen instanceof StationScreen s) || !r.station().equals(s.station)) return;
    if(!s.selected.equals(r.selected())) { s.watching=false; s.confirm=0; }
    if(!s.selected.equals(r.selected())) s.plan=0;
    if(s.boardVersion!=r.service().getInt("DispatchVersion") || !s.selected.equals(r.selected())) {
      s.check=null;
      s.boardVersion=r.service().getInt("DispatchVersion");
      s.ticket=Math.max(0,r.service().getInt("Pending")-1);
    }
    if(r.service().contains("Ops")) {
      s.ops=r.service().getCompound("Ops");
      if(s.ops.contains("Message")) { s.notice=s.ops.getString("Message");s.noticeTime=70; }
    }
    s.report=r;
    s.selected=r.selected();
    s.age=0;
    var current=s.unit();
    s.page=current==null?0:Math.max(0,r.fleet().indexOf(current))/5;
    s.rebuildWidgets();
  }
  private CrawlerFleet.Unit unit() {
    if(report!=null) for(var u:report.fleet()) if(selected.equals(u.id())) return u;
    return null;
  }
  private void send(Action a) {
    PacketDistributor.sendToServer(new Request(station,selected,a));
    poll=10;
  }
  @Override public boolean isPauseScreen() { return false; }
  @Override public void tick() {
    if(minecraft.player==null || minecraft.level==null || !station.closerToCenterThan(minecraft.player.position(),6)
        || !minecraft.level.getBlockState(station).is(CrawlerDock.CONTROL.get()) || ++age>65) { onClose(); return; }
    if(exportTicks>0 && --exportTicks==0) exportMessage="";
    if(watching && live()==null) { watching=false; rebuildWidgets(); }
    if(confirm>0 && --confirm==0) rebuildWidgets();
    if(noticeTime>0) noticeTime--;
    if(--poll<=0) send(tab>=6?Action.MINE:tab==1?Action.MAP:Action.READ);
  }
  private CrawlerMotor camera() {
    if(report==null || minecraft.level==null || !minecraft.level.hasChunkAt(report.dock())) return null;
    return minecraft.level.getBlockEntity(report.dock()) instanceof CrawlerMotor m && m.machine().equals(selected)
        && minecraft.level.hasChunkAt(BlockPos.containing(m.position()))?m:null;
  }
  public CrawlerMotor live() { return watching?camera():null; }
  public Vec3 eye(float t) { return CrawlerView.eye(live(),lens,t); }
  public float rotation(float t) { return live().visualYaw(t)+(lens==2?180:0); }
  public float tilt(float t) { return 25+(lens==2?1:-1)*live().visualPitch(t); }
  @Override public void onClose() {
    if(watching) { watching=false; rebuildWidgets(); }
    else super.onClose();
  }
  private static String id(UUID uuid) { return uuid.equals(NONE)?"None":uuid.toString().substring(0,6).toUpperCase(Locale.ROOT); }
  private void key(int x,int y,int w,String label,boolean enabled,boolean on,Runnable press) {
    int height=tab==5 && x==11?16:18;
    var b=addRenderableWidget(new Button(left+x,top+y,w,height,Component.literal(label),btn->press.run(),supplier->supplier.get()) {
      @Override public void renderWidget(GuiGraphics g,int mx,int my,float t) {
        int color=WorksPanel.key(g,getX(),getY(),getWidth(),getHeight(),active,on,isHoveredOrFocused(),active && label.startsWith("STOP"));
        g.drawString(font,label,getX()+(getWidth()-font.width(label))/2,getY()+(getHeight()-8)/2,color,false);
      }
    });
    b.active=enabled;
  }
  private void choose(int index) {
    selected=report.fleet().get(index).id();
    plan=0; check=null;
    confirm=0;
    page=index/5;
    report=new Report(station,report.fleet(),selected,BlockPos.ZERO,report.linked(),report.editable(),
        report.input(),report.output(),report.progress(),new int[0],new net.minecraft.nbt.CompoundTag());
    poll=0;
    rebuildWidgets();
  }
  @Override protected void init() {
    left=(width-312)/2;
    top=(height-222)/2;
    var u=unit();
    if(watching && u!=null) {
      key(10,194,90,"< Station",true,false,this::onClose);
      key(111,194,90,new String[]{"Front","Drill","Rear"}[lens],true,true,()->{lens=(lens+1)%3; rebuildWidgets();});
      key(212,194,90,"STOP",u.running() && !u.paused(),false,()->send(Action.PAUSE));
      return;
    }
    key(61,7,40,tab>=6?"Back":"Mine",true,tab>=6,()->{tab=tab>=6?0:6;noticeTime=poll=confirm=0;check=null;rebuildWidgets();});
    key(105,7,62,tab==5?"Back":"Room",true,tab==5,()->{tab=tab==5?0:5;exportMessage="";check=null;confirm=poll=0;rebuildWidgets();});
    key(171,7,70,"Dispatch",true,tab==4,()->{tab=4;poll=confirm=0;check=null;rebuildWidgets();});
    key(245,7,58,"Close",true,false,this::onClose);
    if(tab>=6) { opsKeys();return; }
    if(tab==5) { roomKeys();return; }
    for(int i=0;i<4;i++) {
      int next=i;
      key(110+i*49,30,46,new String[]{"Status","Map","Wiring","Care"}[i],true,tab==i,
          ()->{tab=next; check=null;poll=0; confirm=0; rebuildWidgets();});
    }
    if(report==null) return;
    var units=report.fleet();
    for(int i=0;i<5 && page*5+i<units.size();i++) {
      int index=page*5+i;
      var item=units.get(index);
      key(10,47+28*i,93,"XL8 "+id(item.id()),true,item.id().equals(selected),()->choose(index));
    }
    key(10,194,24,"<",page>0,false,()->choose((page-1)*5));
    key(79,194,24,">",(page+1)*5<units.size(),false,()->choose((page+1)*5));
    if(tab==2) {
      boolean linked=u!=null && selected.equals(report.linked()) && report.editable();
      key(117,78,85,"Link XL8",report.editable() && u!=null && !linked,false,()->send(Action.BIND));
      key(208,78,85,"Unlink",report.editable() && !report.linked().equals(NONE),false,()->send(Action.CLEAR));
      key(213,101,80,report.input().name(),linked,linked && report.input()!=MiningStation.Input.OFF,()->send(Action.INPUT));
      key(213,123,80,report.output().name(),linked,linked && report.output()!=MiningStation.Output.OFF,()->send(Action.OUTPUT));
      key(213,145,80,report.progress()?"Progress":"Cargo",linked,false,()->send(Action.METER));
    }
    if(tab==4) board();
    if(u==null) return;
    if(tab==3) {
      var s=report.service();
      boolean auto=!s.getBoolean("Manual"),idle=s.getInt("Repair")==0;
      key(115,166,57,auto?"Auto":"Manual",s.getInt("Rate")>0,auto && s.getInt("Rate")>0,()->send(Action.AUTO));
      key(177,166,57,"Repair",idle && s.getBoolean("Available") && s.getBoolean("Parts"),false,()->send(Action.SERVICE));
      key(239,166,57,"Stripe",idle && !u.running(),false,()->send(Action.STRIPES));
    }
    key(110,194,62,"Camera",camera()!=null,false,()->{watching=true; lens=0; rebuildWidgets();});
    key(175,194,62,u.paused()?"Resume":"STOP",u.running(),false,()->send(u.paused()?Action.RESUME:Action.PAUSE));
    key(240,194,63,confirm>0?"Confirm":"Recall",u.running(),confirm>0,()->{
      if(confirm>0) {send(Action.RECALL); confirm=0;} else confirm=60;
      rebuildWidgets();
    });
  }
  private void text(GuiGraphics g,String value,int x,int y,int color) {
    g.drawString(font,value,left+x,top+y,color,false);
  }
  private void value(GuiGraphics g,String value,int y,int color) {
    text(g,value,295-font.width(value),y,color);
  }
  private void status(GuiGraphics g,CrawlerFleet.Unit u) {
    text(g,u.job(),117,59,GOLD);
    value(g,u.state().toUpperCase(Locale.ROOT),59,u.paused()?ALERT:LIVE);
    text(g,"XYZ  "+u.pos().toShortString(),117,73,TEXT);
    text(g,"Excavation",117,89,MUTED);
    value(g,u.done()+" / "+u.total()+" m",89,TEXT);
    meter(g,left+117,top+100,178,4,(float)u.done()/Math.max(1,u.total()),LIVE);
    text(g,"Vault",117,110,MUTED);
    value(g,u.items()+" items   "+u.cargo()+"/"+u.slots(),110,TEXT);
    meter(g,left+117,top+121,178,4,(float)u.cargo()/Math.max(1,u.slots()),PAINT);
    text(g,u.mined()+" blocks cut",117,131,TEXT);
    value(g,(u.ticks()>0?1200L*u.produced()/u.ticks():0)+"/min",131,TEXT);
    text(g,u.produced()+" drops",117,144,MUTED);
    String note=confirm>0?"Recall cancels this job.":!u.note().isBlank()?u.note():camera()==null?"Camera outside loaded area":"Signal online";
    g.drawWordWrap(font,Component.literal(font.plainSubstrByWidth(note,325)),left+117,top+161,179,u.paused()?ALERT:LIVE);
  }
  private void care(GuiGraphics g) {
    var s=report.service();
    int[] health=s.getIntArray("Health"),stock=s.getIntArray("Stock");
    if(health.length!=4 || stock.length!=4) return;
    String company=s.getString("Company");
    text(g,font.plainSubstrByWidth(company.isBlank()?"XL8  "+id(selected):company,119),117,59,GOLD);
    value(g,"Spares",59,MUTED);
    int rate=s.getInt("Rate"),repair=s.getInt("Repair");
    for(int i=0;i<4;i++) {
      int y=74+i*18, color=rate==0?MUTED:health[i]<=25?ALERT:LIVE;
      text(g,CrawlerService.Part.values()[i].label,117,y,TEXT);
      text(g,health[i]+"%",211,y,color);
      value(g,"× "+stock[i],y,TEXT);
      meter(g,left+117,top+y+10,178,3,health[i]/100f,color);
    }
    String hint=rate==0?"Wear disabled by server":repair!=0?"Repairing "+CrawlerService.Part.values()[repair-1].label+"  "+s.getInt("Ticks")*100/CrawlerService.DURATION+"%":
        !s.getBoolean("Available")?"Park at a powered dock":!s.getBoolean("Parts")?"Wear ×"+rate+"  /  Feed dock from top":
        s.getBoolean("Manual")?"Manual repair  /  Wear ×"+rate:"Auto at 25%  /  Wear ×"+rate;
    if(rate>0 && repair==0) for(int i=0;i<4;i++) if(health[i]<=25 && stock[i]==0) {
      hint="Restock "+CrawlerService.Part.values()[i].label+" at dock"; break;
    }
    text(g,hint,117,150,repair>0?LIVE:GOLD);
  }
  private void map(GuiGraphics g,CrawlerFleet.Unit u,int mx,int my) {
    int[] cells=report.cells();
    if(cells.length!=SIZE*SIZE) { text(g,"Scanning...",119,67,MUTED); return; }
    int ox=left+117,oz=top+57;
    String hint="Hover for coordinates";
    for(int i=0;i<cells.length;i++) {
      int x=ox+i%SIZE*6,z=oz+i/SIZE*6;
      int code=cells[i];
      var cell=CrawlerTerrain.Cell.decode(code);
      int color=switch(cell) {
        case ORE->PAINT; case ROCK->0xff545763; case OPEN->0xff263637;
        case WATER->0xff4296db; case UNKNOWN->INK; default->ALERT;
      };
      g.fill(x,z,x+6,z+6,color);
      if((code&256)!=0) g.fill(x+1,z+1,x+5,z+5,LIVE);
      if(i==cells.length/2) g.fill(x,z,x+6,z+6,TEXT);
      if(mx>=x && mx<x+6 && my>=z && my<z+6) {
        var at=u.pos().offset(i%SIZE-8,CrawlerTerrain.Cell.offset((byte)code),i/SIZE-8);
        String name=cell==CrawlerTerrain.Cell.ORE?Block.stateById(code>>>9).getBlock().getName().getString():cell.label;
        hint=at.toShortString()+"  "+name;
        g.renderOutline(x,z,6,6,TEXT);
      }
    }
    text(g,"NORTH ↑",227,61,TEXT);
    text(g,"Ore",227,79,PAINT);
    text(g,"Path",227,93,LIVE);
    text(g,"Water",227,107,0xff72baff);
    text(g,"Hazard",227,121,ALERT);
    text(g,"■ XL8",227,141,TEXT);
    g.drawWordWrap(font,Component.literal(font.plainSubstrByWidth(hint,320)),ox,top+164,180,TEXT);
  }
  @Override public void render(GuiGraphics g,int mx,int my,float t) {
    var u=unit();
    if(watching && u!=null) {
      well(g,left+10,top+9,292,19);
      text(g,"● LIVE   XL8 "+id(selected)+"   "+u.state().toUpperCase(Locale.ROOT),16,14,LIVE);
      value(g,u.cargo()+"/"+u.slots()+" slots",14,GOLD);
    } else {
      frame(g,left,top,312,222);
      stripes(g,left+11,top+12,21,9);
      text(g,"XL8",38,12,GOLD);
      if(tab>=6) {
        opsText(g,mx,my);
        for(var renderable:renderables) renderable.render(g,mx,my,t);
        return;
      }
      if(tab==5) {
        roomText(g);
        for(var renderable:renderables) renderable.render(g,mx,my,t);
        return;
      }
      text(g,"FLEET",12,33,MUTED);
      well(g,left+110,top+52,193,137);
      if(report!=null) {
        for(int i=0;i<5 && page*5+i<report.fleet().size();i++) {
          var row=report.fleet().get(i+page*5);
          lamp(g,left+14,top+68+i*28,row.paused()?ALERT:row.running()?LIVE:GOLD);
          text(g,row.state(),24,66+i*28,MUTED);
        }
        g.drawCenteredString(font,(page+1)+"/"+Math.max(1,(report.fleet().size()+4)/5),left+56,top+199,TEXT);
      }
      if(tab==2 && report!=null) {
        text(g,"Linked   "+id(report.linked()),117,61,GOLD);
        text(g,"Rear input",117,106,TEXT);
        text(g,"Front output",117,128,TEXT);
        text(g,"Comparator",117,150,TEXT);
        text(g,!report.editable()?"Linked by another operator":report.input()==MiningStation.Input.START?
            "Pulse starts an 8 m cut": "One pulse per command",117,173,MUTED);
      } else if(tab==4 && report!=null) boardText(g);
      else if(u==null) text(g,report==null?"Connecting...":"No accessible XL8s",119,66,MUTED);

      else if(tab==3) care(g);
      else if(tab==1) map(g,u,mx,my);
      else status(g,u);
    }
    for(var renderable:renderables) renderable.render(g,mx,my,t);
  }
}
