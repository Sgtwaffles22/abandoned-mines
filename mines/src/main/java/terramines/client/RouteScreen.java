package terramines.client;

import terramines.*;
import terramines.CrawlerRoute.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import static terramines.client.WorksPanel.*;

/** The linked remote and the survey bench edit the same dock-relative route. */
public final class RouteScreen extends Screen {
  // Keep an unfinished draft while the player steps away to fetch supplies.
  private static final Map<CrawlerMotor,Spec> drafts=new WeakHashMap<>();
  private final InteractionHand hand;
  private final CrawlerMotor motor;
  private CrawlerRoute layout;
  private CrawlerPackets.Quote quote;
  private int left,top,refresh,tab;
  private boolean confirm,sent,live,paused;
  private String message="";
  private int ttl;
  private double scale,cx,cz;
  private boolean shifted,panning,runConfirm,advanced;
  private int layer,tool,job,template,revision;
  // Keep labels and callbacks on the same server revision between client ticks.
  private List<CrawlerJobs.Job> pending=List.of();
  private List<Spec> savedPlans=List.of();
  private BlockPos drag;
  private GeologicalStation.Chart survey;
  public static void chart(CrawlerPackets.ChartReply q) {
    if(!(Minecraft.getInstance().screen instanceof RouteScreen s) || !s.motor.machine().equals(q.machine()) || s.tab!=5) return;
    s.survey=q.chart();
    var at=s.survey.center();
    s.layer=at.getY();
    s.cx=at.getX(); s.cz=at.getZ(); s.scale=2.5;
    s.shifted=true;
    s.page(5);
  }
  private static int rockColor(int code) {
    return switch(code) {
      case GeologicalStation.UNKNOWN -> 0xff101216;
      case GeologicalStation.AIR -> 0xff316365;
      case GeologicalStation.WATER -> 0xff328ada;
      case GeologicalStation.LAVA -> 0xffff5726;
      case GeologicalStation.HARD -> 0xffb6434b;
      case GeologicalStation.ROCK -> 0xff373c43;
      default -> 0xffecadff;
    };
  }
  private final CrawlerJobs jobs;
  public static void notice(CrawlerPackets.Notice q) {
    if(Minecraft.getInstance().screen instanceof RouteScreen v && v.motor.machine().equals(q.machine())) {
      v.warn(q.message());
      v.runConfirm=false;
      v.rebuildWidgets();
    }
  }
  private void order(CrawlerJobs.Action action,int at,BlockPos a,BlockPos b) {
    PacketDistributor.sendToServer(new CrawlerPackets.Order(hand,motor.machine(),action,at,revision,layout.spec.encode(),a,b));
    runConfirm=confirm=false;
    ttl=0;
    rebuildWidgets();
  }
  private void order(CrawlerJobs.Action action,int at) { order(action,at,BlockPos.ZERO,BlockPos.ZERO); }
  private void page(int index) {
    if(index==4 || index==0) advanced=layout.spec.pattern().advanced();
    if(index!=5 && survey!=null) { survey=null; shifted=false;layer=motor.tip().getY(); }
    tab=index;
    runConfirm=confirm=false;
    drag=null;
    ttl=0;
    rebuildWidgets();
  }
  private void load(Spec spec,int page) {
    try {
      layout=new CrawlerRoute(motor.tip(),motor.facing(),motor.pairedRails(),spec);
      drafts.put(motor,spec);
      quote=null;
      shifted=false;
      refresh=2;
      page(page);
    } catch(IllegalArgumentException bad) { warn(bad.getMessage()); }
  }
  private void planner(int x,boolean free) {
    boolean edit=free && !jobs.armed();
    if(tab==5) {
      for(int i=0;i<3;i++) {
        int choice=i;
        key(x+42*i,48,choice==2?48:40,new String[]{"Draw","Area","Guard"}[i],free,tool==i,()->{
          tool=choice; page(5);
        });
      }
      key(x,83,31,"-",layer>motor.getLevel().getMinBuildHeight() && (survey==null || layer>survey.center().getY()-16),false,()->{layer--;rebuildWidgets();});
      key(x+101,83,31,"+",layer<motor.getLevel().getMaxBuildHeight()-1 && (survey==null || layer<survey.center().getY()+8),false,()->{layer++;rebuildWidgets();});
      key(x,102,65,"Fit",true,false,()->{survey=null;shifted=false;layer=motor.tip().getY();rebuildWidgets();});
      key(x+67,102,65,survey==null?"Survey":"Live",free,survey!=null,()->{
        if(survey==null) PacketDistributor.sendToServer(new CrawlerPackets.Command(hand,motor.machine(),CrawlerPackets.Action.SURVEY));
        else { survey=null; layer=motor.tip().getY(); rebuildWidgets(); }
      });
      key(x,125,132,"Auto guard   "+(jobs.guard()?"On":"Off"),edit,jobs.guard(),()->order(CrawlerJobs.Action.GUARD,0));
      key(x,144,132,"Undo zone   "+jobs.zones().size()+"/8",edit && !jobs.zones().isEmpty(),false,()->order(CrawlerJobs.Action.UNDO,0));
    } else if(tab==6) {
      int count=pending.size(),saved=savedPlans.size();
      job=Math.clamp(job,0,Math.max(0,count-1));
      template=Math.clamp(template,0,Math.max(0,saved-1));
      key(x,48,65,"Add job",edit && count<8 && quote!=null && quote.error().isEmpty(),false,()->order(CrawlerJobs.Action.ADD,0));
      key(x+67,48,65,"Remove",edit && count>0,false,()->order(CrawlerJobs.Action.REMOVE,job));
      key(x,67,20,"<",job>0,false,()->{job--;page(6);});
      key(x+112,67,20,">",job+1<count,false,()->{job++;page(6);});
      key(x+22,67,88,count==0?"No jobs":"View "+(job+1)+"/"+count,free && count>0,false,()->load(pending.get(job).spec(),2));
      key(x,116,65,"Save",edit && saved<8,false,()->order(CrawlerJobs.Action.SAVE,0));
      key(x+67,116,65,"Delete",edit && saved>0,false,()->order(CrawlerJobs.Action.DELETE,template));
      key(x,135,20,"<",template>0,false,()->{template--;page(6);});
      key(x+112,135,20,">",template+1<saved,false,()->{template++;page(6);});
      key(x+22,135,88,saved==0?"No saves":"Load "+(template+1)+"/"+saved,edit && saved>0,false,()->load(savedPlans.get(template),5));
    }
  }
  private String describe(Spec s) {
    return s.pattern().label+"   "+s.length()*s.layers()+" m";
  }
  private void details(GuiGraphics g) {
    if(tab==5) {
      label(g,new String[]{"Drag from start or end","Drag across dock axis","Drag to protect all Y"}[tool],173,69,TEXT);
      g.drawCenteredString(font,"Y "+layer,237,87,GOLD);
      lamp(g,173,169,0xffecadff);label(g,"Ore",181,167,MUTED);
      lamp(g,206,169,0xff52b8ff);label(g,"Water",214,167,MUTED);
      lamp(g,249,169,ALERT);label(g,"Hazard",257,167,MUTED);
    } else if(tab==6) {
      if(!pending.isEmpty()) {
        var entry=pending.get(job);
        label(g,describe(entry.spec()),173,87,TEXT);
        label(g,"~"+entry.seconds()+" s   /   "+entry.parts()+" parts",173,98,GOLD);
      }
      if(!savedPlans.isEmpty()) label(g,describe(savedPlans.get(template)),173,155,TEXT);
      label(g,pending.size()+" pending   ~"+pending.stream().mapToInt(CrawlerJobs.Job::seconds).sum()+" s",173,168,GOLD);
    }
  }
  private static final int W=312,H=230;
  private static final ScreenRectangle MAP=new ScreenRectangle(11,28,154,128);
  private static final int MAP_X=MAP.left()+MAP.width()/2, MAP_Z=MAP.top()+MAP.height()/2;
  private static final String[] names={"Track","Girder","Light","Brick","Slate","Glass","Walk","Relay"};
  public RouteScreen(InteractionHand hand,CrawlerMotor motor) {
    super(Component.literal("XL8 route planner"));
    this.hand=hand; this.motor=motor; jobs=motor.jobs(); layer=motor.tip().getY();
    revision=jobs.revision()-1;
    live=motor.route()!=null;
    if(live) tab=2;
    layout=live?motor.route():new CrawlerRoute(motor.tip(),motor.facing(),motor.pairedRails(),
        drafts.getOrDefault(motor,new Spec(motor.pairedRails(),false,false,0,0,0,List.of(new Leg(0,16,0)))));
    advanced=layout.spec.pattern().advanced();
  }
  public boolean isPauseScreen() { return false; }
  private void warn(String msg) { message=msg; ttl=65; }
  public static void receive(CrawlerPackets.Quote q) {
    if(!(Minecraft.getInstance().screen instanceof RouteScreen v) || !q.machine().equals(v.motor.machine())
        || !Arrays.equals(v.layout.spec.encode(),q.spec())) return;
    if(q.running()) { drafts.remove(v.motor); CrawlerView.open(v.hand,v.motor); return; }
    if(q.error().equals("Refreshing")) { v.refresh=6; return; }
    v.sent=false;
    v.quote=q;
    v.rebuildWidgets();
  }
  public void tick() {
    var p=minecraft.player;
    if(p==null || !p.isAlive() || motor.isRemoved() || CrawlerRemote.find(p,p.getItemInHand(hand))!=motor) { onClose();return; }
    if(ttl>0) ttl--;
    if(!live && !sent && motor.route()!=null) { minecraft.setScreen(new RouteScreen(hand,motor)); return; }
    if(revision!=jobs.revision()) {
      confirm=runConfirm=false;
      quote=null;
      refresh=1;
      rebuildWidgets();
    }
    if(live && motor.route()!=null) layout=motor.route();
    if(live && paused!=motor.paused()) rebuildWidgets();
    if(live && motor.route()==null) { CrawlerView.open(hand,motor); return; }
    if(!live && !sent && !confirm && !runConfirm && --refresh<=0) {
      send(false);
      refresh=60;
    }
  }
  private void send(boolean start) {
    PacketDistributor.sendToServer(new CrawlerPackets.Trace(hand,motor.machine(),layout.spec.encode(),start));
  }
  private void pattern(Pattern type,int length,int size,boolean left) {
    try {
      var s=layout.spec;
      var next=type==Pattern.CUSTOM?new Spec(s.twin(),s.walks(),s.seal(),s.wall(),s.floor(),s.roof(),
          List.of(new Leg(0,16,0)),s.ore()):s.pattern(type,length,size,left);
      layout=new CrawlerRoute(motor.tip(),motor.facing(),motor.pairedRails(),next);
      drafts.put(motor,next);
      quote=null;
      runConfirm=confirm=false;
      ttl=0;
      refresh=3;
      if(type==Pattern.CUSTOM) { survey=null; tab=0; shifted=false; layer=motor.tip().getY(); }
      rebuildWidgets();
    } catch(IllegalArgumentException problem) { warn(problem.getMessage()); }
  }
  private void edit(List<Leg> legs,int field) {
    if(live || sent) return;
    Spec s=layout.spec;
    try {
      var o=s.ore();
      int focus=field==9?(o.focus()+1)%OreSurvey.FOCUS.length:o.focus();
      var ore=new OreSurvey.Policy(field==7?(o.depth()+2)%8:o.depth(),
          field==8?(o.budget()==64?16:o.budget()*2):o.budget(),focus,
          focus>0 && (field==10?!o.only():o.only()),field==11?!o.follow():o.follow());
      var next=new Spec(field==1?!s.twin():s.twin(),field==2?!s.walks():s.walks(),field==3?!s.seal():s.seal(),
          (s.wall()+(field==4?1:0))%4,(s.floor()+(field==5?1:0))%4,(s.roof()+(field==6?1:0))%4,legs,ore,s.pattern(),s.size(),s.left());
      layout=new CrawlerRoute(motor.tip(),motor.facing(),motor.pairedRails(),next);
      drafts.put(motor,next);
      quote=null;
      runConfirm=confirm=false;
      ttl=0;
      refresh=3;
      rebuildWidgets();
    } catch(IllegalArgumentException problem) { warn(problem.getMessage()); }
  }
  private void append(int turn,int length) {
    var list=new ArrayList<>(layout.spec.legs());
    list.add(new Leg(turn,length,0));
    edit(list,0);
  }
  private void adjust(int dy) {
    var list=new ArrayList<>(layout.spec.legs());
    var last=list.removeLast();
    int n=last.length();
    if(dy==0) n=n==32?8:n+8;
    list.add(new Leg(last.turn(),n,last.rise()+dy));
    edit(list,0);
  }
  private void key(int x,int y,int w,String label,boolean active,boolean lit,Runnable click) {
    var button=new Button(left+x,top+y,w,16,Component.literal(label),b->click.run(),supplier->supplier.get()) {
      @Override public void renderWidget(GuiGraphics g,int mx,int my,float t) {
        WorksPanel.button(g,Minecraft.getInstance().font,label,getX(),getY(),getWidth(),16,active,lit,isHoveredOrFocused());
      }
    };
    button.active=active;
    addRenderableWidget(button);
  }
  protected void init() {
    paused=motor.paused();
    if(revision!=jobs.revision()) {
      confirm=runConfirm=false;
      if(pending.size()<jobs.queue().size()) job=jobs.queue().size()-1;
      if(savedPlans.size()<jobs.templates().size()) template=jobs.templates().size()-1;
      pending=List.copyOf(jobs.queue());
      savedPlans=List.copyOf(jobs.templates());
      revision=jobs.revision();
    }
    left=(width-W)/2;top=(height-H)/2;
    var s=layout.spec;
    var last=s.legs().getLast();
    boolean free=!live && !sent;
    int x=171;
    if(!live) {
      int[] offsets={0,32,69,105,134};
      for(int k=0;k<4;k++) {
        int page=k;
        key(x+offsets[k],27,offsets[k+1]-offsets[k]-2,new String[]{"Path","Finish","Stock","Ore"}[k],free,tab==page,()->{
          page(page);
        });
      }
    }
    boolean custom=s.pattern()==Pattern.CUSTOM;
    boolean quarry=s.pattern().layered();
    if(!live) {
      key(65,7,40,"Map",free,tab==5,()->page(5));
      key(107,7,44,"Jobs",free,tab==6,()->page(6));
      key(153,7,62,"Patterns",free,tab==4,()->page(4));
      planner(x,free);
    } else if(jobs.armed()) key(65,7,105,"Hold queue ("+pending.size()+")",true,false,()->order(CrawlerJobs.Action.HOLD,0));
    if(tab==4 || tab==0 && !custom) {
      int run=s.legs().getFirst().length();
      int size=s.size();
      var type=s.pattern();
      key(x,46,132,advanced?"< Basic patterns":"More patterns >",free,false,()->{advanced=!advanced;confirm=false;rebuildWidgets();});
      for(var t:Pattern.values()) {
        if(t.advanced()!=advanced) continue;
        int k=t.ordinal()-(advanced?4:0);
        key(x+(k%2)*67,65+k/2*19,65,t==Pattern.ROOM?"Pillars":t.label,free,t==type,
            ()->pattern(t,Math.max(16,run),2,false));
      }
      if(advanced && type.advanced()) {
        if(type!=Pattern.SPIRAL) key(x+59,124,73,run+" m",free,false,
            ()->pattern(type,run==32?(quarry && size==4?24:16):run+8,size,s.left()));
        if(type==Pattern.PIT || type==Pattern.BRANCH) {
          int max=quarry?Math.min(4,run/8+1):4;
          key(x+59,143,73,quarry?""+size:size*2+" m",free,false,
              ()->pattern(type,run,size==max?2:size+1,s.left()));
        }
        if(type==Pattern.SPIRAL || type==Pattern.BRANCH)
          key(x+59,162,73,s.left()?"Left":"Right",free,false,()->pattern(type,run,size,!s.left()));
        if(type==Pattern.VEIN) key(x,162,132,"Ore options",free,false,()->page(3));
      } else if(!advanced && !type.advanced() && !custom) {
        key(x+60,104,72,run+" m",free,false,()->pattern(type,run==32?(quarry && size==4?24:16):run+8,size,s.left()));
        int max=type==Pattern.STRIP?3:quarry?Math.min(4,run/8+1):4;
        key(x+60,120,72,type==Pattern.ROOM?size+" x "+size:""+size,free,false,
            ()->pattern(type,run,size==max?2:size+1,s.left()));
        if(type==Pattern.STRIP) {
          key(x+60,139,72,s.left()?"Left":"Right",free,false,()->pattern(type,run,size,!s.left()));
          key(x+60,158,72,s.twin()?"Twin":"Single",free,false,()->edit(s.legs(),1));
        }
      }
    } else if(tab==0) {
      key(x,61,42,"Left",free,false,()->append(-1,16));
      key(x+44,61,44,"Ahead",free,false,()->append(0,16));
      key(x+90,61,42,"Right",free,false,()->append(1,16));
      key(x+63,99,69,last.length()+" m",free,false,()->adjust(0));
      key(x+63,118,18,"-",free,false,()->adjust(-1));
      key(x+114,118,18,"+",free,false,()->adjust(1));
      key(x+63,137,69,s.twin()?"Twin":"Single",free,false,()->edit(s.legs(),1));
      key(x,162,132,"Undo last leg",free && s.legs().size()>1,false,()->edit(s.legs().subList(0,s.legs().size()-1),0));
    } else if(tab==1) {
      int[] mat={s.wall(),s.floor(),s.roof()};
      for(int k=0;k<3;k++) {
        int field=k+4;
        key(x+51,61+k*19,81,CrawlerRoute.MATERIALS[mat[k]],free && !quarry && (k!=0 || !s.pattern().wide()),false,()->edit(s.legs(),field));
      }
      key(x,133,132,"Walkway   "+(s.walks()?"On":"Off"),free && !quarry && s.pattern()!=Pattern.RAIL,s.walks(),()->edit(s.legs(),2));
      key(x,152,132,"Seal water   "+(s.seal()?"On":"Off"),free && !quarry,s.seal(),()->edit(s.legs(),3));
    } else if(tab==3) {
      var o=s.ore();
      boolean drill=o.depth()!=0;
      key(x+61,44,71,o.follow()?"Follow":"Straight",free && drill,o.follow(),()->edit(s.legs(),11));
      key(x+56,61,76,drill?o.depth()+" m":"Off",free && !quarry,drill,()->edit(s.legs(),7));
      key(x+56,80,76,OreSurvey.FOCUS[o.focus()],free && drill,false,()->edit(s.legs(),9));
      key(x+56,99,76,o.only()?"Only":"Prefer",free && drill && o.focus()!=0,o.only(),()->edit(s.legs(),10));
      key(x+56,118,76,o.budget()+" blocks",free && drill,false,()->edit(s.legs(),8));
    }
    key(9,206,74,"Camera",!sent,false,()->CrawlerView.open(hand,motor));
    if(live) key(85,206,80,"Recall",true,false,()->{
      PacketDistributor.sendToServer(new CrawlerPackets.Command(hand,motor.machine(),CrawlerPackets.Action.RECALL));
      CrawlerView.open(hand,motor);
    });
    else if(confirm || runConfirm) key(85,206,80,"Cancel",true,false,()->{confirm=runConfirm=false; refresh=0;rebuildWidgets();});
    else if(tab==2) key(85,206,80,"Refresh",free,false,()->{refresh=0;quote=null;rebuildWidgets();});
    else key(85,206,80,"Reset",free,false,()->pattern(Pattern.CUSTOM,16,2,false));
    if(live && motor.paused()) key(x,163,132,"Collect stock",true,false,()->
        PacketDistributor.sendToServer(new CrawlerPackets.Command(hand,motor.machine(),CrawlerPackets.Action.REFUND)));
    boolean ok=quote!=null && quote.error().isEmpty();
    if(!live && (tab==6 || jobs.armed())) {
      key(171,206,132,jobs.armed()?"Hold queue":runConfirm?"Confirm queue":"Run queue",jobs.armed() || free && !pending.isEmpty(),true,()->{
        if(jobs.armed()) order(CrawlerJobs.Action.HOLD,0);
        else if(runConfirm) order(CrawlerJobs.Action.RUN,0);
        else { runConfirm=true;ttl=0;rebuildWidgets(); }
      });
    } else key(171,206,132,live?(motor.paused()?"Resume":"Stop"):confirm?"Confirm excavation":"Start route",live || free && ok,!live && ok,()->{
      if(live) {
        PacketDistributor.sendToServer(new CrawlerPackets.Command(hand,motor.machine(),motor.paused()?CrawlerPackets.Action.RESUME:CrawlerPackets.Action.PAUSE));
        CrawlerView.open(hand,motor);
      } else if(!confirm) { confirm=true; ttl=0; rebuildWidgets(); }
      else { sent=true; confirm=false; send(true); rebuildWidgets(); }
    });
    if(shifted) return;
    int xmin=Integer.MAX_VALUE,xmax=Integer.MIN_VALUE,zmin=xmin,zmax=xmax;
    for(var pt:layout.center) {
      xmin=Math.min(xmin,pt.getX()); xmax=Math.max(xmax,pt.getX());
      zmin=Math.min(zmin,pt.getZ()); zmax=Math.max(zmax,pt.getZ());
    }
    cx=((double)xmin+xmax)/2;cz=((double)zmin+zmax)/2;
    int pad=Math.max(22,2*(layout.radius+4+(layout.spec.ore().follow()?12:layout.spec.ore().depth())));
    // Keep neighboring route samples within the three-pixel stroke, even after rounding.
    scale=Math.min(3.0,Math.min(142.0/(xmax-xmin+pad),121.0/(zmax-zmin+pad)));
  }
  private int x(BlockPos b) { return MAP_X+(int)Math.round((b.getX()-cx)*scale); }
  private int z(BlockPos b) { return MAP_Z+(int)Math.round((b.getZ()-cz)*scale); }
  private Leg pointer(int mx,int my) {
    if(live || sent || confirm || !(tab==0 || tab==5 && tool==0) || layout.spec.pattern()!=Pattern.CUSTOM || !MAP.containsPoint(mx,my)) return null;
    var at=layout.center[layout.length];
    double dx=(mx-x(at))/scale,dz=(my-z(at))/scale;
    double span=Math.max(Math.abs(dx),Math.abs(dz));
    if(span<4) return null;
    Direction target=Math.abs(dx)>Math.abs(dz)?dx>0?Direction.EAST:Direction.WEST:dz>0?Direction.SOUTH:Direction.NORTH;
    var d=layout.direction[layout.length];
    if(target==d.getOpposite()) return null;
    return new Leg(target==d?0:target==d.getClockWise()?1:-1,8*Math.clamp(Math.round(span/8),1,4),0);
  }
  public boolean mouseClicked(double mx,double my,int button) {
    int u=(int)mx-left,v=(int)my-top;
    if(MAP.containsPoint(u,v)) {
      if(button==1 || button==2) { panning=true;return true; }
      if(button==0 && tab==5 && !sent && !confirm && !live) {
        if(tool==2 && jobs.armed()) { warn("Hold queue first"); return true; }
        drag=world(u,v);
        return true;
      }
    }
    Leg leg=pointer(u,v);
    if(button==0 && leg!=null) { append(leg.turn(),leg.length());return true; }
    return super.mouseClicked(mx,my,button);
  }
  private BlockPos world(int u,int v) {
    return new BlockPos((int)Math.round(cx+(u-MAP_X)/scale),layer,(int)Math.round(cz+(v-MAP_Z)/scale));
  }
  private void constrain() {
    var origin=motor.tip();
    cx=Math.clamp(cx,origin.getX()-160.,origin.getX()+160.);
    cz=Math.clamp(cz,origin.getZ()-160.,origin.getZ()+160.);
    shifted=true;
  }
  @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
    int u=(int)mx-left,v=(int)my-top;
    if(!MAP.containsPoint(u,v)) return super.mouseScrolled(mx,my,dx,dy);
    double old=scale;
    scale=Math.clamp(old*Math.pow(1.25,dy),.45,9);
    cx+=(u-MAP_X)*(1/old-1/scale);
    cz+=(v-MAP_Z)*(1/old-1/scale);
    constrain();
    return true;
  }
  @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
    if(panning) { cx-=dx/scale; cz-=dy/scale; constrain();return true; }
    return drag!=null || super.mouseDragged(mx,my,button,dx,dy);
  }
  private int axis(BlockPos b,Direction d) {
    var delta=b.subtract(motor.tip());
    return delta.getX()*d.getStepX()+delta.getZ()*d.getStepZ();
  }
  private void select(BlockPos a,BlockPos b,boolean line) {
    Direction d=motor.facing(),side=d.getClockWise();
    int run=Math.max(axis(a,d),axis(b,d));
    int low=Math.min(axis(a,side),axis(b,side)),high=Math.max(axis(a,side),axis(b,side));
    if(run<4 || !line && (low>0 || high<0)) { warn("Drag across the line ahead of the dock");return; }
    int span=line?0:Math.max(-low,high);
    int length=8*Math.clamp(Math.round(run/8f),span>5?2:1,4);
    var s=layout.spec;
    if(span>5) load(s.pattern(Pattern.ROOM,length,Math.clamp(span-5,2,4),false),5);
    else load(new Spec(line?s.twin():span>3,s.walks(),s.seal(),s.wall(),s.floor(),s.roof(),
        List.of(new Leg(0,length,0)),s.ore()),5);
  }
  @Override public boolean mouseReleased(double mx,double my,int button) {
    if(button!=0 && panning) { panning=false; return true; }
    if(button!=0 || drag==null) return super.mouseReleased(mx,my,button);
    var a=drag;
    drag=null;
    int u=(int)mx-left,v=(int)my-top;
    if(!MAP.containsPoint(u,v) || live || sent || confirm) return true;
    var b=world(u,v);
    if(tool==2) order(CrawlerJobs.Action.PROTECT,0,a,b);
    else if(tool==1) select(a,b,false);
    else if(a.atY(layer).distManhattan(layout.center[0].atY(layer))<=2 && !a.equals(b)) select(a,b,true);
    else {
      var leg=pointer(u,v);
      if(leg!=null) append(leg.turn(),leg.length());
      else warn("Drag forward from the start or extend Custom");
    }
    return true;
  }
  private void box(GuiGraphics g,BlockPos a,BlockPos b,int color) {
    int half=(int)Math.ceil(scale*.5);
    int l=Math.min(x(a),x(b))-half,t=Math.min(z(a),z(b))-half;
    int r=Math.max(x(a),x(b))+half+1,d=Math.max(z(a),z(b))+half+1;
    g.fill(l,t,r,d,0x44000000 | color & 0xffffff);
    g.renderOutline(l,t,r-l,d-t,color);
  }
  private void label(GuiGraphics g,String s,int x,int y,int color) {
    g.drawString(font,s,x,y,color,false);
  }
  private void map(GuiGraphics g,int mx,int my) {
    well(g,9,26,158,155);
    // GuiGraphics clips in screen coordinates, independent of the translated panel pose.
    g.enableScissor(left+MAP.left(),top+MAP.top(),left+MAP.right(),top+MAP.bottom());
    var level=motor.getLevel();
    double stride=Math.max(1,Math.ceil(2/scale));
    int size=(int)Math.ceil(stride*scale);
    var tip=motor.tip();
    for(int a=MAP.left();a<MAP.right();a+=size) for(int b=MAP.top();b<MAP.bottom();b+=size) {
      var at=world(a+size/2,b+size/2);
      int shade=0xff14171b;
      if(survey!=null) shade=rockColor(survey.at(at));
      else if(level.hasChunkAt(at)) {
        var state=level.getBlockState(at);
        shade=jobs.protectedAt(at,state) || state.getDestroySpeed(level,at)<0 ||
            state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)?0xffcc5142:
            !state.getFluidState().isEmpty()?0xff287ac2:
            state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)?0xffecadff:
            state.isAir()?0xff23282c:0xff393c3e;
      }
      g.fill(a,b,a+size,b+size,shade);
    }
    for(int i=-16;i<=16;i++) {
      int u=x(tip.east(i*8)),v=z(tip.south(i*8));
      g.fill(u,MAP.top(),u+1,MAP.bottom(),0x38666872);
      g.fill(MAP.left(),v,MAP.right(),v+1,0x38666872);
    }
    int w=(int)Math.ceil(scale);
    for(int i=1;i<=layout.length;i++) {
      int flag=quote==null?0:quote.flags()[i];
      int color=flag==1?0xbb925927:flag==2?0xbb2c93d7:flag==3?0xccba3833:0x99357460;
      for(var b:layout.row(i).lining()) g.fill(x(b)-w/2,z(b)-w/2,x(b)-w/2+w,z(b)-w/2+w,0x884692a9);
      for(var b:layout.row(i).bases) g.fill(x(b)-w/2,z(b)-w/2,x(b)-w/2+w,z(b)-w/2+w,color);
    }
    if(quote!=null) for(int code:quote.side()) {
      var b=OreSurvey.Hit.read(code,0).at(layout);
      g.fill(x(b)-w/2,z(b)-w/2,x(b)-w/2+w,z(b)-w/2+w,0xff56b99f);
    }
    for(int i=0;i<=layout.length;i++) {
      var b=layout.center[i];
      int u=x(b),v=z(b);
      int r=Math.max(1,w/2);
      g.fill(u-r,v-r,u+r+1,v+r+1,live && i<=motor.offset()?LIVE:PAINT);
      if(quote!=null && quote.flags()[i]==3) g.renderOutline(u-r-2,v-r-2,2*r+5,2*r+5,ALERT);
      if(!motor.wireless() && layout.relayAt(i,motor.rack().range())) g.fill(u-3,v-3,u+4,v+4,0xff52b8ff);
    }
    for(var area:jobs.zones()) box(g,new BlockPos(area.x1(),layer,area.z1()),new BlockPos(area.x2(),layer,area.z2()),0xffff5c50);
    int next=0;
    for(int i:layout.nodes) {
      var b=layout.center[i];
      g.fill(x(b)-5,z(b)-5,x(b)+6,z(b)+6,INK);
      label(g,""+(++next),x(b)-2,z(b)-3,GOLD);
    }
    String mineral=null;
    if((tab==3 || tab==5) && survey==null && quote!=null) {
      int nearest=36;
      int[] hits=quote.ores();
      for(int i=0;i<hits.length;i+=2) {
        var hit=OreSurvey.Hit.read(hits[i],hits[i+1]);
        var b=hit.at(layout);
        if(tab==5 && layer!=tip.getY() && b.getY()!=layer) continue;
        int u=x(b),v=z(b);
        int color=hit.selected()?LIVE:0xffecadff;
        g.fill(u-2,v-2,u+3,v+3,INK);
        g.fill(u-1,v-1,u+2,v+2,color);
        int dist=(u-mx)*(u-mx)+(v-my)*(v-my);
        if(dist>=nearest) continue;
        nearest=dist;
        var state=net.minecraft.world.level.block.Block.stateById(hit.state());
        mineral=state.getBlock().getName().getString()+"  Y "+b.getY();
      }
    }
    var last=layout.center[layout.length];
    var leg=pointer(mx,my);
    if(leg!=null) {
      var dir=layout.direction[layout.length];
      if(leg.turn()!=0) dir=leg.turn()==1?dir.getClockWise():dir.getCounterClockWise();
      for(int i=1;i<=leg.length();i+=2) {
        var p=last.relative(dir,i);
        g.fill(x(p)-1,z(p)-1,x(p)+1,z(p)+1,LIVE);
      }
    }
    if(drag!=null && tool!=0) box(g,drag,world(mx,my),tool==2?ALERT:GOLD);
    var here=live?BlockPos.containing(motor.position()):layout.center[0];
    g.fill(x(here)-3,z(here)-3,x(here)+4,z(here)+4,LIVE);
    label(g,"N",15,31,MUTED);
    if(survey!=null) label(g,"SCAN",28,31,LIVE);
    if(survey!=null || layer!=tip.getY()) {
      String altitude="Y "+layer;
      label(g,altitude,161-font.width(altitude),31,GOLD);
    }
    g.disableScissor();
    String info=leg!=null?"Add "+leg.length()+" m · "+(leg.turn()==0?"ahead":leg.turn()==1?"right":"left"):
        "Exit Y "+layout.finalY()+"    "+layout.cells()+" cells";
    if(tab==6) {
      boolean match=job<pending.size() && pending.get(job).spec().equals(layout.spec);
      info=(match?"Job "+(job+1):"Draft")+"  /  "+describe(layout.spec);
    }
    if(tab==5 && MAP.containsPoint(mx,my)) {
      var b=world(mx,my);
      info=survey!=null?b.toShortString()+"  "+GeologicalStation.Chart.label(survey.at(b)):mineral!=null?mineral:b.toShortString()+"  "+(level.hasChunkAt(b)?level.getBlockState(b).getBlock().getName().getString():"Unknown");
      if(drag!=null && tool!=0) info=(tool==1?"Area ":"Guard ")+(Math.abs(drag.getX()-b.getX())+1)+" x "+(Math.abs(drag.getZ()-b.getZ())+1)+" m";
    }
    if(tab==3) info=mineral==null?"Hover over ore for type":mineral;
    label(g,font.plainSubstrByWidth(info,147),15,164,leg==null?TEXT:LIVE);
  }
  @Override public void render(GuiGraphics g,int mx,int my,float t) {
    g.pose().pushPose();g.pose().translate(left,top,0);
    frame(g,0,0,W,H);
    stripes(g,10,10,23,10);
    label(g,"XL8",39,11,PAINT);
    var legs=layout.spec.legs();
    String count=layout.spec.layers()>1?(live?"Pass "+(layout.layer+1)+"/"+layout.spec.layers():layout.length*layout.spec.layers()+" m total"):legs.size()+(legs.size()==1?" leg":" legs")+"    "+layout.length+" m";
    label(g,count,301-font.width(count),11,TEXT);
    map(g,mx-left,my-top);
    boolean known=quote!=null && quote.error().isEmpty();
    var supplies=CrawlerRack.Supply.values();
    int shortfall=0;
    if(known) for(var s:supplies) if(motor.rack().count(s)<quote.bill()[s.ordinal()]) shortfall++;
    var type=layout.spec.pattern();
    if(tab==5 || tab==6) details(g);
    else if(tab==4 || tab==0 && type!=Pattern.CUSTOM) {
      if(advanced) {
        if(!type.advanced()) label(g,"Choose a pattern",173,133,MUTED);
        else {
          label(g,type==Pattern.SPIRAL?"128 m   /   8 m drop":"Length",173,128,TEXT);
          label(g,switch(type) {
            case BRANCH -> "Reach";
            case SPIRAL -> motor.wireless()?"Battery • No relays":"Three relays at 48 m";
            case PIT -> "Layers";
            case STAIRS -> "Drop   "+layout.length/8+" m";
            case VEIN -> "Side cuts + ore follow";
            default -> "Twin track + walks";
          },173,147,GOLD);
          if(type==Pattern.SPIRAL || type==Pattern.BRANCH) label(g,"Turn",173,166,TEXT);
          if(type==Pattern.RAIL) label(g,"Enable track kit",173,166,MUTED);
          if(type==Pattern.PIT) label(g,"Stepped sides",173,166,MUTED);
        }
      } else if(type==Pattern.CUSTOM || type.advanced()) {
        label(g,"Choose a preset or",173,107,TEXT);
        label(g,"edit legs under Path.",173,120,TEXT);
      } else {
        label(g,"Length",173,105,TEXT);
        label(g,type==Pattern.ROOM?"Pillars":type==Pattern.STRIP?"Lanes":"Layers",173,124,TEXT);
        if(type==Pattern.STRIP) {
          label(g,"Bend",173,143,TEXT);
          label(g,"Width",173,162,TEXT);
        } else {
          label(g,(layout.radius*2+1)+" m wide   /   "+(type==Pattern.ROOM?"Rock posts":"Bare cut"),173,146,GOLD);
          label(g,type==Pattern.ROOM?"Frames off":"1 m drop per pass",173,161,MUTED);
        }
      }
    } else if(tab==0) {
      int rise=legs.getLast().rise();
      label(g,"ADD LEG",173,49,GOLD);
      label(g,"LEG "+legs.size(),173,87,GOLD);
      label(g,"Length",173,103,TEXT);
      label(g,"Rise",173,122,TEXT);
      label(g,"Width",173,141,TEXT);
      g.drawCenteredString(font,(rise>0?"+":"")+rise,268,122,TEXT);
    } else if(tab==1) {
      label(g,"LINING",173,49,GOLD);
      label(g,"Walls",173,65,TEXT);label(g,"Floor",173,84,TEXT);label(g,"Roof",173,103,TEXT);
      label(g,"OPTIONS",173,121,GOLD);
    } else if(tab==3) {
      label(g,"DRILL",173,49,GOLD);
      label(g,"Reach",173,65,TEXT);
      label(g,"Mineral",173,84,TEXT);
      label(g,"Priority",173,103,TEXT);
      label(g,"Cut limit",173,122,TEXT);
      well(g,171,141,132,39);
      int selected=0,n=known?quote.ores().length/2:0;
      for(int i=0;i<n;i++) if((quote.ores()[i*2]&128)!=0) selected++;
      lamp(g,178,151,0xffecadff);
      lamp(g,178,166,LIVE);
      label(g,"Detected",188,149,TEXT);
      label(g,"Side targets",188,164,TEXT);
      String total=known?n+(n==OreSurvey.MAX_HITS?"+":""):"–";
      String picked=known?""+selected:"–";
      label(g,total,296-font.width(total),149,0xffecadff);
      label(g,picked,296-font.width(picked),164,LIVE);
    } else {
      int y=live?30:49;
      label(g,live?"DOCK STOCK":known?"DOCK / NEEDED":"IN DOCK",173,y,GOLD);
      y+=13;
      for(int pass=0;pass<2;pass++) for(var s:supplies) {
        int i=s.ordinal(),have=motor.rack().count(s),need=known?quote.bill()[i]:0;
        if((known?need:have)==0 || (pass==0)!=(have<need)) continue;
        g.pose().pushPose();g.pose().translate(173,y,0);g.pose().scale(.75f,.75f,1);
        g.renderItem(new ItemStack(s.item()),0,0);
        g.pose().popPose();
        label(g,names[i],188,y+2,TEXT);
        String amount=known?have+" / "+need:""+have;
        label(g,amount,301-font.width(amount),y+2,have<need?ALERT:known?LIVE:MUTED);
        y+=14;
      }
      if(y==(live?43:62)) label(g,known?"No supplies needed":"Empty",173,y,MUTED);
    }
    boolean error=ttl>0 || quote!=null && !known;
    String hint=ttl>0?message:live?motor.reason().isEmpty()?((motor.sideTarget()!=null?"Side drilling":"Running")+"   /   "+(int)motor.offset()+" m   /   "+motor.sideOres()+" side ore"):motor.reason()
        :sent?"Starting…":confirm?(layout.spec.ore().follow() && layout.spec.ore().depth()>0?"Breaks builds. Follows ore up to 12 m from wall.":layout.spec.ore().depth()>0?"Breaks builds. Side cuts up to "+layout.spec.ore().depth()+" m beyond walls.":"This cut can break builds. Confirm to proceed."):quote==null?"Surveying…":
        !known?quote.error():type.layered() && (tab==1 || tab==3)?"Quarry uses bare walls and scans only.":
        tab==3?(layout.spec.ore().depth()==0?"Scan only. Set reach to drill beyond the walls.":"Cut limit includes stone. One side cut per row."):
        shortfall>0?shortfall+" low in dock   ·   Supply by hand or chest":
        tab==4 || tab==0 && type!=Pattern.CUSTOM?"Presets replace the path. Reset for custom.":
        tab==0?"Click the map or choose a direction to add a leg":
        tab==1?"Bare keeps the existing surface":"All materials in stock";
    if(!live && ttl==0) {
      if(runConfirm) hint="All queued cuts can break builds. Confirm to run.";
      else if(jobs.armed() || tab==6 && !jobs.status().isEmpty() && (known || quote==null)) hint=jobs.status();
      else if(known && !confirm && tab==5 && survey!=null) hint="Survey   Teal cavities   Orange lava   Pink ore";
      else if(known && !confirm && tab==5) hint=tool==1?"Snap to dock. Width selects single, twin or pillars.":tool==2?"Guard blocks all cuts. Auto guards machines and rail.":"Wheel zoom   /   Right drag pan   /   Left drag cut";
      else if(known && tab==6) hint="View job for stock. Times exclude service and stops.";
    }
    lamp(g,13,194,error || confirm || runConfirm?ALERT:shortfall>0?GOLD:LIVE);
    label(g,font.plainSubstrByWidth(hint,278),22,192,error || confirm || runConfirm?ALERT:MUTED);
    g.pose().popPose();
    for(var child:children()) if(child instanceof Button b) b.render(g,mx,my,t);
  }
}
