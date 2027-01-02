package terramines.client;

import static terramines.SurveyMenu.*;

import terramines.*;
import terramines.TrackPlanner.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;

public final class SurveyScreen extends AbstractContainerScreen<SurveyMenu> {
  private static final int GOLD = WorksPanel.GOLD, TEXT = WorksPanel.TEXT,
      MUTED = WorksPanel.MUTED, MINT = WorksPanel.LIVE, BAD = WorksPanel.ALERT;
  private static final int[] COLORS = {
    0xff101c29, 0xff354c61, 0xff192f42, 0xff489fea, 0xffee6538, 0xff987455, WorksPanel.PAINT
  };
  private static final String[] LABELS = {
    "Unsurveyed", "Terrain", "Open", "Water", "Lava", "Structure", "Track"
  };
  private static final int MAP_X = 9, MAP_Y = 26;
  private final SurveyViewport view = new SurveyViewport(SIZE);
  private final List<Key> keys = new ArrayList<>();
  private int selected = 0, option = 0;
  private boolean sent, waiting, loading;
  private boolean selectingTrack, junctionControls, facilityControls;
  private int revision, layer;
  private BlockPos keep;
  private int delay, emptyTicks, resultTicks;
  private Key build;
  private boolean excavation;
  private final FleetPanel fleet=new FleetPanel();

  private final class FleetPanel {
    boolean open;
    int page,poll,confirm,cooldown;
    UUID selected;
    List<CrawlerFleet.Unit> units=List.of();
    CrawlerFleet.Unit current() {
      for(var u:units) if(u.id().equals(selected)) return u;
      return null;
    }
    void enter() {
      open=true;
      menu.fleet=null;
      page=confirm=cooldown=poll=0;
      selected=null;
      units=List.of();
      rebuildWidgets();
    }
    void send(CrawlerFleet.Action action) {
      net.neoforged.neoforge.network.PacketDistributor.sendToServer(
          new CrawlerFleet.Order(menu.containerId,selected==null?new UUID(0,0):selected,action));
      if(action!=CrawlerFleet.Action.LIST) cooldown=5;
      poll=10;
    }
    void tick() {
      if(cooldown>0) cooldown--;
      if(confirm>0 && --confirm==0) rebuildWidgets();
      if(--poll<=0) send(CrawlerFleet.Action.LIST);
      if(menu.fleet==null || menu.fleet.units()==units) return;
      units=menu.fleet.units();
      if(current()==null) choose(0);
      else {
        page=units.indexOf(current())/5;
        rebuildWidgets();
      }
    }
    void choose(int index) {
      selected=index<units.size()?units.get(index).id():null;
      page=index/5;
      confirm=0;
      rebuildWidgets();
    }
    void buttons() {
      key(249,7,54,"Back",()->{open=false;rebuildWidgets();},()->true,()->false);
      for(int i=0;i<5 && page*5+i<units.size();i++) {
        int at=page*5+i;
        var u=units.get(at);
        String name="XL8 "+u.id().toString().substring(0,4).toUpperCase(Locale.ROOT);
        key(10,42+i*31,94,name,()->choose(at),()->true,()->u.id().equals(selected));
      }
      key(10,200,23,"<",()->choose((page-1)*5),()->page>0,()->false);
      key(81,200,23,">",()->choose((page+1)*5),()->(page+1)*5<units.size(),()->false);
      var u=current();
      if(u==null) return;
      key(111,200,91,u.paused()?"Resume":"Pause",()->{
        confirm=0;
        send(u.paused()?CrawlerFleet.Action.RESUME:CrawlerFleet.Action.PAUSE);
        rebuildWidgets();
      },()->u.running() && cooldown==0,()->u.paused());
      key(205,200,97,confirm>0?"Recall now?":"Recall",()->{
        if(confirm>0) { send(CrawlerFleet.Action.RECALL); confirm=0; }
        else confirm=60;
        rebuildWidgets();
      },()->u.running() && cooldown==0,()->confirm>0);
    }
    void metric(GuiGraphics g,int y,String title,String value,int color) {
      text(g,title,117,y,MUTED);
      text(g,value,296-font.width(value),y,color);
    }
    void bar(GuiGraphics g,int y,int n,int max,int color) {
      WorksPanel.meter(g,117,y,179,4,max>0?(float)n/max:0,color);
    }
    void draw(GuiGraphics g) {
      WorksPanel.stripes(g,11,11,21,9);
      text(g,"MINING OPERATIONS",39,12,GOLD);
      text(g,units.size()+" loaded",176,12,MUTED);
      text(g,"CRAWLERS",12,30,GOLD);
      for(int i=0;i<5 && page*5+i<units.size();i++) {
        var u=units.get(page*5+i);
        WorksPanel.lamp(g,16,66+i*31,u.paused()?BAD:u.running()?MINT:GOLD);
        text(g,u.state().toUpperCase(Locale.ROOT),24,62+i*31,MUTED);
      }
      center(g,(page+1)+" / "+Math.max(1,(units.size()+4)/5),57,205,TEXT);
      WorksPanel.well(g,110,29,193,166);
      var u=current();
      if(u==null) {
        center(g,menu.fleet==null?"Checking docks…":"No accessible XL8s",206,74,GOLD);
        center(g,"Load a dock you control",206,100,MUTED);
        center(g,"in this dimension.",206,112,MUTED);
        return;
      }
      text(g,u.job(),117,36,GOLD);
      String phase=u.state().toUpperCase(Locale.ROOT);
      text(g,phase,296-font.width(phase),36,u.paused()?BAD:MINT);
      text(g,"XYZ   "+u.pos().toShortString(),117,50,TEXT);
      metric(g,68,"Excavation",u.total()==0?"–":u.done()+" / "+u.total()+" m",TEXT);
      bar(g,80,u.done(),u.total(),MINT);
      metric(g,90,"Cargo",u.items()+" items  "+u.cargo()+"/"+u.slots()+" slots",TEXT);
      bar(g,102,u.cargo(),u.slots(),GOLD);
      metric(g,113,"Blocks cut",""+u.mined(),TEXT);
      metric(g,127,"Drops",u.produced()+"  ·  "+(u.ticks()>0?1200L*u.produced()/u.ticks():0)+"/min",TEXT);
      long sec=u.done()>0?u.ticks()*(u.total()-u.done())/(20L*u.done()):0;
      metric(g,141,"Cut ETA",!u.running() || u.paused() || sec<=0?"–":"~"+sec/60+"m "+sec%60+"s",GOLD);
      String note=confirm>0?"Recall cancels this job.":u.note().isEmpty()?u.running()?"In operation":"Ready":u.note();
      g.drawWordWrap(font,Component.literal(font.plainSubstrByWidth(note,320)),117,161,180,u.paused() || confirm>0?BAD:MUTED);
    }
  }
  private boolean hasCrawler() {
    return net.neoforged.fml.ModList.get().isLoaded("create") && (!menu.tips.isEmpty() || linkedHand()!=null);
  }

  private net.minecraft.world.InteractionHand linkedHand() {
    if(minecraft==null || minecraft.player==null) return null;
    for(var h:net.minecraft.world.InteractionHand.values())
      if(CrawlerRemote.find(minecraft.player,minecraft.player.getItemInHand(h))!=null) return h;
    return null;
  }

  private void previewCrawler() {
    menu.crawlerStatus = "Surveying...";
    net.neoforged.neoforge.network.PacketDistributor.sendToServer(
        new CrawlerPackets.Preview(menu.containerId,menu.revision,selected));
  }

  private void closeCrawler() {
    excavation = false;
    rebuildWidgets();
    request(-1);
  }

  private void drawCrawler(GuiGraphics g) {
    var end = tip().pos();
    var d = tip().direction();
    var right = d.getClockWise();
    var dock = end.relative(d,-9).relative(right,2);
    sectionTitle(g,"XL8    /    EXCAVATION",12);
    WorksPanel.well(g,9,30,294,71);
    boolean twin=tip().twin();
    int pitch=twin?7:12, far=twin?6:2;
    for (int a=-10;a<=8;a++) for (int b=-2;b<=far;b++) {
      int x=15+(a+10)*15, y=35+(b+2)*pitch;
      int color = a>0 ? 0xff27695d : a>=-7 ? 0xff364950 : 0xff50422e;
      g.fill(x,y,x+14,y+pitch-1,color);
      if ((b==0 || b==4) && a<=0) {
        g.fill(x,y+1,x+15,y+3,GOLD);
        g.fill(x,y+pitch-4,x+15,y+pitch-2,GOLD);
      }
      if (a==-9 && b==2) g.fill(x,y,x+14,y+pitch-1,0xffffa72b);
    }
    center(g,"Dock",36,103,GOLD);
    center(g,"Return berth",119,103,TEXT);
    center(g,"Cut " + d.getName(),239,103,MINT);
    center(g,twin?"Twin · 9 × 5 × 8   /   360 cells":"Single · 5 × 5 × 8   /   200 cells",156,119,TEXT);
    center(g,"Dock at "+dock.toShortString()+"   /   Power from "+right.getName(),156,132,GOLD);
    center(g,end.relative(d).relative(right,-2).toShortString()+"   to   "+
        end.relative(d,8).relative(right,far).above(4).toShortString(),156,145,MUTED);
    g.drawWordWrap(font,Component.literal(menu.crawlerStatus),16,162,282,MINT);
  }
  private boolean hauling, full, monitoring;
  private HaulMenu.Page dispatch;
  private int haulWait, haulTicks;
  private final UUID[] picks = {HaulMenu.NONE, HaulMenu.NONE, HaulMenu.NONE};

  public SurveyScreen(SurveyMenu menu, Inventory inv, Component name) {
    super(menu, inv, name);
    imageWidth = 312;
    imageHeight = 228;
    bounds();
    focus(menu.center);
    choose(menu.center);
  }

  private void bounds() {
    var low = menu.constrain(Integer.MIN_VALUE, layer, Integer.MIN_VALUE).subtract(menu.bench);
    var high = menu.constrain(Integer.MAX_VALUE, layer, Integer.MAX_VALUE).subtract(menu.bench);
    view.bounds(low.getX(), high.getX(), low.getZ(), high.getZ());
  }

  private void choose(BlockPos pos) {
    selected = option = 0;
    if (!menu.tips.isEmpty()) select(0);
    for (int i = 0; i < menu.tips.size(); i++)
      if (menu.tips.get(i).pos().equals(pos)) {
        select(i);
        return;
      }
    for (int i = 0; i < menu.tips.size(); i++)
      if (menu.tips.get(i).available() != 0) {
        select(i);
        return;
      }
  }

  private void focus(BlockPos at) {
    layer = at.getY();
    view.center(R + at.getX() - menu.bench.getX(), R + at.getZ() - menu.bench.getZ());
    delay = 0;
  }

  private BlockPos camera() {
    return menu.bench.offset(view.column(R) - R, layer - menu.bench.getY(), view.row(R) - R);
  }

  private byte cell(int col, int row) {
    if (planner.open && menu.chart != null) {
      int x = col + menu.bench.getX() - menu.chart.at().getX();
      int z = row + menu.bench.getZ() - menu.chart.at().getZ();
      if (x >= 0 && z >= 0 && x < SIZE && z < SIZE) return menu.chart.cells()[z * SIZE + x];
    }
    int x = col + menu.bench.getX() - menu.center.getX();
    int y = row + menu.bench.getZ() - menu.center.getZ();
    return x < 0 || x >= SIZE || y < 0 || y >= SIZE ? UNKNOWN : menu.map[y * SIZE + x];
  }

  private boolean needsPage() {
    int x = menu.center.getX() - menu.bench.getX();
    int z = menu.center.getZ() - menu.bench.getZ();
    return menu.center.getY() != layer
        || view.column(0) < x
        || view.row(0) < z
        || view.column(SIZE - 1) >= x + SIZE
        || view.row(SIZE - 1) >= z + SIZE;
  }

  private void request(int action) {
    request(action, camera());
  }

  private void request(int action, BlockPos c) {
    if (waiting || sent) return;
    resultTicks = 0;
    selectingTrack = action == SELECT_TRACK;
    if (action < BUILD) {
      waiting = true;
      loading = action >= 0;
      keep = menu.tips.isEmpty() || layer != menu.center.getY() ? null : tip().pos();
    } else {
      sent = true;
      keep = tip().pos();
    }
    net.neoforged.neoforge.network.PacketDistributor.sendToServer(
        new SurveyPackets.Request(menu.containerId, menu.revision, c.getX(), c.getY(), c.getZ(), action));
  }

  private void sync() {
    if (revision == menu.revision) return;
    if (!planner.idle() && menu.planReport == null) return;
    revision = menu.revision;
    if (!planner.idle()) {
      planner.tick();
      return;
    }
    boolean clearUndo = sent && !menu.failed && menu.undoToken != 0;
    if (clearUndo) menu.undoToken = 0;
    resultTicks = menu.message.isEmpty() ? 0 : menu.failed ? 160 : 80;
    boolean wasJunction = junctionControls;
    if (sent) {
      // A successful construction page follows the new end, including its new layer.
      bounds();
      if (!menu.failed && !menu.saved.isEmpty() && menu.saved.getLast().pos().equals(menu.center))
        keep = menu.center;
      if (!menu.failed && (!wasJunction || option != CROSSOVER && option < UPGRADES)) focus(keep);
      sent = false;
    } else if (!waiting) keep = null;
    boolean preserve = keep != null;
    int old = option;
    if (keep != null && (!view.inside(x(keep) - MAP_X, z(keep) - MAP_Y))) keep = null;
    choose(keep == null ? camera() : keep);
    if (selectingTrack && !menu.tips.isEmpty() && menu.tips.getFirst().existing())
      select(0);
    else if (preserve && !menu.tips.isEmpty() && tip().pos().equals(keep)
        && wasJunction == junction()
        && (old != CROSSOVER || tip().twin() && MineTrack.get().narrow()))
      option = old;
    waiting = loading = selectingTrack = false;
    bounds();
    if (clearUndo || menu.tips.isEmpty() != (build == null) || junction() != junctionControls) rebuildWidgets();
  }

  @Override
  protected void containerTick() {
    super.containerTick();
    if (resultTicks > 0) resultTicks--;
    if (fleet.open) { fleet.tick(); return; }
    if (mines.open) { mines.tick(); return; }
    if (hauling) {
      if (haulWait > 0) haulWait--;
      if (menu.haul != null && menu.haul != dispatch) {
        dispatch = menu.haul;
        haulWait = haulTicks = 0;
        full = dispatch.full();
        picks[0] = dispatch.train();
        picks[1] = dispatch.load();
        picks[2] = dispatch.unload();
        if (desk.preferred != null && !dispatch.active()) {
          for (int row = 1; row <= 2; row++)
            for (var stop : choices(row)) if (stop.id().equals(desk.preferred)) picks[row] = stop.id();
        }
        desk.preferred = null;
        for (int i = 1; i <= 2; i++)
          if (!dispatch.active() && pick(i) == null)
            picks[i] = choices(i).isEmpty() ? HaulMenu.NONE : choices(i).getFirst().id();
        rebuildWidgets();
      } else if (dispatch != null && dispatch.active() && haulWait == 0 && ++haulTicks >= 100) {
        haulTicks = 0;
        sendHaul(HaulMenu.Action.LIST);
      }
      return;
    }
    sync();
    planner.tick();
    if (planner.open || !planner.idle()) return;
    tickDispatch();
    if (delay > 0) delay--;
    else if (!view.pressed() && !waiting && !sent) {
      // On first arrival the surrounding starter rails can still be generating.
      if (needsPage()
          || menu.tips.isEmpty()
              && camera().equals(menu.bench)
              && ++emptyTicks % 40 == 0
              && emptyTicks <= 400) request(-1);
    }
  }

  @Override
  public boolean keyPressed(int key, int scan, int modifiers) {
    if (!planner.idle()) return key == 256 ? super.keyPressed(key, scan, modifiers) : true;
    if (planner.open) {
      if (key == 256) { if (planner.idle()) planner.leave(); return true; }
      if (key == 259) { planner.pop(); return true; }
      if (key == 268 || key == 269) {
        planner.overview = false;
        focus((key == 268 || planner.line == null ? tip().pos() : planner.line.end()).atY(menu.center.getY()));
        return true;
      }
    }
    if (excavation) {
      if (key == 256) { closeCrawler(); return true; }
      return super.keyPressed(key,scan,modifiers);
    }
    if (fleet.open || mines.open) return super.keyPressed(key, scan, modifiers);
    if (!hauling && monitoring && desk.editing()) {
      if (key == 256) desk.back();
      else if (key == 257 || key == 335) desk.submit();
      else if (nameBox != null) nameBox.keyPressed(key, scan, modifiers);
      return true;
    }
    if (!hauling && monitoring && panel == Panel.NAME) {
      if (key == 256) panel(Panel.TRAIN);
      else if (key == 257 || key == 335) saveName();
      else if (nameBox != null) nameBox.keyPressed(key, scan, modifiers);
      return true;
    }
    if (hauling) return super.keyPressed(key, scan, modifiers);
    switch (key) {
      case 263, 65 -> view.pan(-16, 0);
      case 262, 68 -> view.pan(16, 0);
      case 265, 87 -> view.pan(0, -16);
      case 264, 83 -> view.pan(0, 16);
      case 268 -> home();
      case 269 -> {
        if (menu.saved.isEmpty()) focus(menu.bench);
        else {
          int i = menu.saved.size() - 1;
          for (int n = 0; n < menu.saved.size(); n++)
            if (menu.saved.get(n).pos().equals(camera()))
              i = Math.floorMod(n - 1, menu.saved.size());
          var at = menu.saved.get(i).pos();
          focus(at);
          for (int n = 0; n < menu.tips.size(); n++)
            if (menu.tips.get(n).pos().equals(at)) select(n);
        }
      }
      default -> {
        return super.keyPressed(key, scan, modifiers);
      }
    }
    delay = 2;
    return true;
  }

  private void home() {
    layer = menu.bench.getY();
    view.reset();
  }

  private Tip tip() {
    return planner.open ? planner.origin : menu.tips.get(selected);
  }

  private boolean junction() {
    return !menu.tips.isEmpty() && tip().existing();
  }

  private boolean facility() {
    return junction() && option >= UPGRADES;
  }

  private Route route() {
    return tip().route(option);
  }

  private Problem problem() {
    return menu.problems.get(selected * OPTIONS + option);
  }

  private void select(int i) {
    selected = Math.floorMod(i, menu.tips.size());
    option = junction() ? SPUR_LEFT : 0;
    for (int k = 0; k < OPTIONS; k++)
      if (tip().allowed(k)) {
        option = k;
        break;
      }
  }

  private void cycle(int next) {
    select(next);
    var at = tip().pos();
    view.center(R + at.getX() - menu.bench.getX(), R + at.getZ() - menu.bench.getZ());
  }

  private int turn() {
    if (option >= SPUR_LEFT) return option < SPUR_RIGHT ? 4 : 5;
    if (option == CROSSOVER) return 3;
    return option < 4 || option >= FLAT ? 0 : option < 7 ? 1 : 2;
  }

  private int length() {
    return (route().spur() == 0 ? route().length() : Math.abs(route().spur())) / 8;
  }

  private int code(int turn, int n) {
    if (turn >= 4) return (turn == 4 ? SPUR_LEFT : SPUR_RIGHT) + n - 1;
    return turn == 0 ? straight(n, Math.clamp(route().rise(), -n, n)) : turn == 1 ? n + 2 : n + 5;
  }

  private void turn(int t) {
    option = code(t, t == 0 || t >= 4 ? length() : Math.max(2, length()));
  }

  private void grade(int delta) {
    option = straight(length(), delta == 0 ? 0 : route().rise() + delta);
  }

  // Several grades project to the same dot. Keep the selected height when
  // clicking a different distance, just as the distance buttons do.
  private int projected(int flat) {
    return flat < 4 ? code(0, flat + 1) : flat;
  }

  private boolean allowed() {
    return !sent
        && !waiting
        && !view.pressed()
        && !needsPage()
        && !menu.tips.isEmpty()
        && (unsurveyed() || tip().allowed(option) && affordable(minecraft.player, route()));
  }

  private boolean unsurveyed() {
    return problem() != null && problem().reason() == Reason.UNLOADED;
  }

  @Override
  protected void init() {
    super.init();
    keys.clear();
    nameBox = null;
    junctionControls = junction();
    facilityControls = facility();
    if (fleet.open) { fleet.buttons(); return; }
    if (planner.open) { planner.buttons(); return; }
    if (excavation && !menu.tips.isEmpty() && hasCrawler()) {
      key(13,198,140,"Refresh preview",this::previewCrawler,()->true,()->false);
      key(159,198,140,"Back to track",this::closeCrawler,()->true,()->false);
      return;
    }
    excavation = false;
    if (mines.open) { mines.buttons(); return; }
    if (hauling) {
      haulButtons();
      return;
    }
    build = null;
    if (MineTrack.get().narrow())
      key(9, 5, 49, "Ore haul", this::openHaul,
          () -> !waiting && !sent && panel != Panel.NAME && !desk.editing(), () -> false);
    if (MineTrack.get().narrow())
      key(140, 5, 45, "Mining", mines::open,
          () -> !waiting && !sent && panel != Panel.NAME && !desk.editing(), () -> false);
    key(60, 5, 43, monitoring ? "Build" : "Traffic", () -> {
      monitoring = !monitoring;
      inspect(null);
    }, () -> true, () -> monitoring);
    if (monitoring) {
      if (desk.active()) desk.buttons();
      else if (selectedTrain != null) panelButtons();
      else if (MineTrack.get().narrow()) {
        key(193, 5, 54, "Stops", () -> desk.browse(Tab.STATION),
            () -> desk.free() && !desk.latest.stations().isEmpty(), () -> false);
        key(249, 5, 55, "Switches", () -> desk.browse(Tab.SWITCH),
            () -> desk.free() && !desk.latest.switches().isEmpty(), () -> false);
      }
      return;
    }
    planner.header();
    if(net.neoforged.fml.ModList.get().isLoaded("create")) {
      key(menu.undoToken==0?263:271,5,menu.undoToken==0?41:33,"Fleet",fleet::enter,
          ()->!sent && !waiting && planner.idle(),()->false);
      keys.getLast().setHeight(12);
    }
    if (hasCrawler()) {
      key(menu.undoToken==0?229:214,5,menu.undoToken==0?32:23,"XL8",()->{
        var hand=linkedHand();
        if(hand!=null) {
          var be=CrawlerRemote.find(minecraft.player,minecraft.player.getItemInHand(hand));
          minecraft.player.closeContainer();
          minecraft.setScreen(new RouteScreen(hand,be));
          return;
        }
        excavation=true;
        option=0;
        previewCrawler();
        rebuildWidgets();
      },()-> !waiting && !sent && (linkedHand()!=null || !menu.tips.isEmpty() && !tip().existing()),()->false);
      keys.getLast().setHeight(12);
      keys.getLast().setTooltip(net.minecraft.client.gui.components.Tooltip.create(
          Component.literal("Hold a linked remote to plot a route. Otherwise preview a track end.")));
    }
    if (menu.tips.isEmpty()) return;
    key(193, 18, 18, "<", () -> cycle(selected - 1), () -> menu.tips.size() > 1, () -> false);
    key(286, 18, 18, ">", () -> cycle(selected + 1), () -> menu.tips.size() > 1, () -> false);
    if (facilityControls) facilityButtons();
    else routeButtons();
    key(
        193,
        191,
        111,
        "Build shaft",
        () -> {
          if (allowed()) request(selected * OPTIONS + option + (unsurveyed() ? 0 : BUILD));
        },
        this::allowed,
        this::allowed);
    build = keys.getLast();
    build.setTooltip(
        net.minecraft.client.gui.components.Tooltip.create(
            Component.literal(
                "Clear the route first. Building spends the quoted materials.")));
  }

  private List<HaulMenu.Choice> choices(int row) {
    if (dispatch == null) return List.of();
    return row == 0 ? dispatch.trains() : row == 1 ? dispatch.loads() : dispatch.unloads();
  }

  private HaulMenu.Choice pick(int row) {
    for (var c : choices(row)) if (c.id().equals(picks[row])) return c;
    return null;
  }

  private void sendHaul(HaulMenu.Action action) {
    haulWait = 80;
    net.neoforged.neoforge.network.PacketDistributor.sendToServer(
        new HaulMenu.Request(menu.containerId, action, picks[0], picks[1], picks[2], full));
  }

  private void changeHaul(int row, int step) {
    var list = choices(row);
    int index = list.indexOf(pick(row));
    picks[row] = list.get(Math.floorMod(index + step, list.size())).id();
    if (row == 0) {
      picks[1] = picks[2] = HaulMenu.NONE;
      sendHaul(HaulMenu.Action.LIST);
    }
  }

  private int missingDocks() {
    if (dispatch == null || dispatch.active() || pick(1) == null || pick(2) == null) return 0;
    return (pick(1).upgrade() ? 1 : 0) + (pick(2).upgrade() ? 1 : 0);
  }

  private void haulButtons() {
    boolean active = dispatch != null && dispatch.active();
    key(10, 8, 66, "< Survey", () -> {
      hauling = false;
      if (monitoring) inspect(selectedTrain);
      else rebuildWidgets();
    }, () -> true, () -> false);
    key(235, 8, 67, "Refresh", () -> sendHaul(HaulMenu.Action.LIST), () -> haulWait == 0, () -> false);
    for (int i = 0; i < 3; i++) {
      int row = i;
      for (int step : new int[] {-1, 1})
        key(step < 0 ? 79 : 280, 37 + i * 32, 22, step < 0 ? "<" : ">",
            () -> changeHaul(row, step),
            () -> haulWait == 0 && (!active || row == 0) && choices(row).size() > 1, () -> false);
    }
    key(79, 131, 98, "Batch", () -> full = false, () -> !active && haulWait == 0, () -> !full);
    key(181, 131, 121, "Full wagons", () -> full = true, () -> !active && haulWait == 0, () -> full);
    key(79, 198, 154, active ? "Stop hauling" : "Start hauling",
        () -> sendHaul(active ? HaulMenu.Action.STOP
            : missingDocks() > 0 ? HaulMenu.Action.UPGRADE : HaulMenu.Action.START),
        () -> haulWait == 0 && pick(0) != null && (active || pick(1) != null && pick(2) != null),
        () -> !active && pick(1) != null && pick(2) != null);
  }

  private void renderHaul(GuiGraphics g) {
    sectionTitle(g,"ORE HAUL",13);
    int docks = missingDocks();
    var action = keys.getLast();
    String label = dispatch != null && dispatch.active() ? "Stop hauling"
        : docks > 0 ? "Upgrade stops" : "Start hauling";
    if (!action.getMessage().getString().equals(label)) action.setMessage(Component.literal(label));
    String[] labels = {"Pit Pony", "Load", "Unload"};
    for (int i = 0; i < 3; i++) {
      int y = 33 + 32 * i;
      WorksPanel.well(g,10,y,292,26);
      g.fill(10, y, 12, y + 26, i == 0 ? GOLD : MINT);
      text(g, labels[i], 17, y + 9, i == 0 ? GOLD : MINT);
      var choice = pick(i);
      if (choice == null) {
        String empty = dispatch != null && dispatch.active() ? "Stop unavailable" : "None found";
        center(g, haulWait > 0 ? "Searching…" : empty, 190, y + 9, MUTED);
      } else {
        center(g, font.plainSubstrByWidth(choice.name(), 172), 190, y + 3, TEXT);
        center(g, choice.pos().toShortString(), 190, y + 15, MUTED);
      }
    }
    text(g, "Depart", 17, 136, GOLD);
    center(g, docks > 0 ? "Add reverse docks · " + (minecraft.player.isCreative() ? "Free"
        : 4 * docks + " iron + " + 8 * docks + " planks")
        : full ? "Wait for full wagons, then unload to empty."
        : "Leave after 3s idle with cargo. Unload to empty.", 156, 155, MUTED);
    String status = haulWait > 0 ? "Checking railway…" : dispatch == null ? "Refresh the railway list." : dispatch.status();
    WorksPanel.well(g,10,169,292,22);
    var lines = font.split(Component.literal(status), 280);
    int y = lines.size() == 1 ? 176 : 171;
    for (var line : lines) {
      g.drawString(font, line, 156 - font.width(line) / 2, y, dispatch != null && dispatch.active() ? MINT : GOLD, false);
      y += 10;
    }
  }

  private void routeButtons() {
    key(193, 37, 54, junctionControls ? "Turn left" : "Spur left", () -> turn(4), () -> true, () -> turn() == 4);
    key(249, 37, 55, junctionControls ? "Turn right" : "Spur right", () -> turn(5), () -> true, () -> turn() == 5);
    for (var button : keys.subList(keys.size() - 2, keys.size()))
      button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
          Component.literal(junctionControls
              ? "Add a side track here. The original line stays in place."
              : "Extend the main line 16 blocks and add a level side track of the selected length. Both ends are saved.")));
    if (!junctionControls) {
      key(193, 56, 26, "Left", () -> turn(1), () -> true, () -> turn() == 1);
      key(221, 56, 34, "Ahead", () -> turn(0), () -> true, () -> turn() == 0);
      key(257, 56, 30, "Right", () -> turn(2), () -> true, () -> turn() == 2);
    }
    key(junctionControls ? 193 : 289, 56, junctionControls ? 111 : 15,
        junctionControls ? "X crossover" : "X", () -> option = CROSSOVER,
        () -> tip().twin() && MineTrack.get().narrow(), () -> option == CROSSOVER);
    keys.getLast().setTooltip(net.minecraft.client.gui.components.Tooltip.create(
        Component.literal(junctionControls
            ? "Connect two level narrow tracks four blocks apart. Leave four straight blocks on each side."
            : "Double crossover · 16 blocks of level twin narrow gauge. Switch tracks in either direction.")));
    for (int i = 1; i <= 4; i++) {
      int n = i;
      key(
          193 + (n - 1) * 28,
          76,
          26,
          String.valueOf(n * 8),
          () -> option = code(turn(), n),
          () -> turn() >= 4 || turn() == 0 || turn() != 3 && n > 1,
          () -> (!junction() || option != CROSSOVER) && length() == n);
    }
    if (!junctionControls) grades();
    else key(193, 96, 111, "Station / Loop", () -> option = Job.PLATFORM.option(turn() == 5),
        () -> true, () -> false);
  }

  private void facilityButtons() {
    for (var job : List.of(Job.PLATFORM, Job.LOOP, Job.LOAD, Job.UNLOAD)) {
      boolean left = job == Job.PLATFORM || job == Job.LOAD;
      key(left ? 193 : 249, job.freight() ? 56 : 37, left ? 54 : 55,
          job == Job.LOOP ? "Loop" : job.label, () -> option = job.option(route().right()),
          () -> job == Job.LOOP ? !tip().twin() : !job.freight() || MineTrack.get().narrow(),
          () -> route().job() == job);
      String help = switch (job) {
        case LOOP -> "41 straight single-track blocks. A second lane splits off and rejoins the line.";
        case PLATFORM -> "21 straight blocks. Build a lit passenger platform with seating.";
        case LOAD -> "25 straight narrow-gauge tracks. Feed wagons from overhead Create vaults.";
        default -> "25 straight narrow-gauge tracks. Receive cargo into lower Create vaults.";
      };
      keys.getLast().setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(help)));
    }
    key(193, 76, 54, "Left", () -> option = route().job().option(false), () -> true, () -> !route().right());
    key(249, 76, 55, "Right", () -> option = route().job().option(true), () -> true, () -> route().right());
    key(193, 96, 54, "Mine", () -> option = Job.MINE.option(route().right()),
        () -> MineTrack.get().narrow(), () -> route().job() == Job.MINE);
    keys.getLast().setTooltip(net.minecraft.client.gui.components.Tooltip.create(
        Component.literal("25 straight tracks. Connect power to the shaft and start the drill in Mining.")));
    key(249, 96, 55, "Back", () -> option = route().right() ? SPUR_RIGHT : SPUR_LEFT,
        () -> true, () -> false);
  }

  private void grades() {
    key(193, 96, 36, "Down", () -> grade(-1),
        () -> turn() == 0 && route().rise() > -length(), () -> route().rise() < 0);
    key(231, 96, 36, "Flat", () -> grade(0),
        () -> turn() == 0, () -> route().rise() == 0);
    key(269, 96, 35, "Up", () -> grade(1),
        () -> turn() == 0 && route().rise() < length(), () -> route().rise() > 0);
    for (var button : keys.subList(keys.size() - 3, keys.size()))
      button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
          Component.literal("Straight track can rise or fall one block per 8 blocks. Choose a longer run for more height. Bends stay level.")));
  }

  private void key(
      int x,
      int y,
      int w,
      String label,
      Runnable press,
      BooleanSupplier enabled,
      BooleanSupplier chosen) {
    keys.add(
        addRenderableWidget(new Key(leftPos + x, topPos + y, w, label, press, enabled, chosen)));
  }

  private class Key extends Button {
    private final BooleanSupplier enabled, chosen;

    Key(
        int x,
        int y,
        int w,
        String label,
        Runnable press,
        BooleanSupplier enabled,
        BooleanSupplier chosen) {
      super(x, y, w, 18, Component.literal(label), b -> press.run(), DEFAULT_NARRATION);
      this.enabled = enabled;
      this.chosen = chosen;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
      int x = getX(), y = getY(), w = getWidth();
      int h = getHeight();
      boolean on = chosen.getAsBoolean(), over = active && isHoveredOrFocused();
      WorksPanel.button(g,font,getMessage().getString(),x,y,w,h,active,on,over);
    }
  }

  private int x(BlockPos p) {
    return MAP_X + view.pixelX(R + p.getX() - menu.bench.getX()) + view.zoom() / 2;
  }

  private int z(BlockPos p) {
    return MAP_Y + view.pixelY(R + p.getZ() - menu.bench.getZ()) + view.zoom() / 2;
  }

  private int nearby(int x, int y) {
    if (!view.inside(x - MAP_X, y - MAP_Y)) return -1;
    int best = -1, d = 37;
    for (int i = 0; i < menu.tips.size(); i++) {
      var at = menu.tips.get(i).pos();
      if (!view.inside(x(at) - MAP_X, z(at) - MAP_Y)) continue;
      int dx = x(at) - x, dz = z(at) - y;
      if (dx * dx + dz * dz < d) {
        best = i;
        d = dx * dx + dz * dz;
      }
    }
    return best;
  }

  private int mapX(double mx) {
    return (int) Math.floor(mx) - leftPos - MAP_X;
  }

  private int mapY(double my) {
    return (int) Math.floor(my) - topPos - MAP_Y;
  }

  @Override
  public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
    int x = mapX(mx), y = mapY(my);
    if (fleet.open || excavation || mines.open || hauling || desk.editing() || panel == Panel.NAME || !view.inside(x, y) || vertical == 0)
      return super.mouseScrolled(mx, my, horizontal, vertical);
    planner.overview = false;
    view.zoomAt(x, y, vertical > 0 ? 1 : -1);
    delay = 2;
    return true;
  }

  private boolean overSaved(double mx, double my) {
    return !menu.saved.isEmpty()
        && mx >= leftPos + 105
        && mx < leftPos + 137
        && my >= topPos + 6
        && my < topPos + 22;
  }

  @Override
  public boolean mouseClicked(double mx, double my, int button) {
    if (fleet.open || excavation || mines.open || hauling) return super.mouseClicked(mx, my, button);
    sync();
    // A page or edit can change availability between renders, especially after End.
    for (var key : keys) key.active = key.enabled.getAsBoolean();
    if (monitoring && (desk.editing() || panel == Panel.NAME)) return super.mouseClicked(mx, my, button);
    if (monitoring && !desk.active() && button == 0 && selectedTrain == null && menu.traffic != null
        && mx >= leftPos + 193 && mx < leftPos + 304 && my >= topPos + 121 && my < topPos + 221) {
      int index = ((int) my - topPos - 121) / 50;
      if (index < menu.traffic.trains().size()) inspect(menu.traffic.trains().get(index).id());
      return true;
    }
    if (!planner.idle()) return true;
    if (!planner.open && button == 0 && overSaved(mx, my)) return keyPressed(269, 0, 0);
    int x = mapX(mx), y = mapY(my);
    if (view.inside(x, y)) {
      if (button == 0) {
        view.press(x, y);
        return true;
      }
      if (button == 1) {
        if (planner.open) { planner.pop(); return true; }
        home();
        if (!waiting) request(-1);
        return true;
      }
    }
    return super.mouseClicked(mx, my, button);
  }

  @Override
  public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
    if (button == 0 && view.pressed()) {
      view.drag(mapX(mx), mapY(my));
      return true;
    }
    return super.mouseDragged(mx, my, button, dx, dy);
  }

  @Override
  public boolean mouseReleased(double mx, double my, int button) {
    if (button != 0 || !view.pressed()) return super.mouseReleased(mx, my, button);
    int x = mapX(mx), y = mapY(my);
    if (!view.releaseIsClick(x, y)) {
      delay = 1;
      return true;
    }
    sync();
    if (monitoring) {
      if (!waiting && !sent && view.inside(x, y)) pickMarker(x + MAP_X, y + MAP_Y);
      return true;
    }
    if (waiting || sent) return true;
    if (planner.open) {
      if (planner.overview) planner.overview = false;
      else planner.add(view.column(x), view.row(y));
      return true;
    }
    int col = view.column(x), row = view.row(y);
    x += MAP_X;
    y += MAP_Y;
    int i = nearby(x, y);
    if (cell(col, row) == TRACK && layer == menu.center.getY()) {
      var at = new BlockPos(menu.bench.getX() + col - R, layer, menu.bench.getZ() + row - R);
      for (int k = 0; k < menu.tips.size(); k++) {
        var t = menu.tips.get(k);
        if (t.pos().equals(at) || t.twin() && t.pos().relative(t.direction().getClockWise(), 4).equals(at)) {
          select(k);
          return true;
        }
      }
      request(SELECT_TRACK, at);
      return true;
    }
    if (i >= 0) {
      select(i);
      return true;
    }
    if (menu.tips.isEmpty() || junction()) return true;
    int best = 30;
    for (int k = 0; k < FLAT; k++) {
      var r = tip().route(projected(k));
      var p = r.at(r.length());
      if (!view.inside(x(p) - MAP_X, z(p) - MAP_Y)) continue;
      int dx = x(p) - x, dz = z(p) - y;
      if (dx * dx + dz * dz < best) {
        best = dx * dx + dz * dz;
        option = projected(k);
      }
    }
    return true;
  }

  private void dot(GuiGraphics g, BlockPos p, int n, int color) {
    int x = x(p), z = z(p);
    if (x < 9 || x >= 186 || z < 26 || z >= 203) return;
    g.fill(
        Math.max(9, x - n),
        Math.max(26, z - n),
        Math.min(186, x + n + 1),
        Math.min(203, z + n + 1),
        color);
  }

  private static final int TRAIN = 0xff5feaff, OCCUPIED = 0xffff8146, INK = WorksPanel.WELL;
  private static final int[] LIGHTS = {0xffff535e, 0xffffdc52, 0xff64f887, 0xff9aa4b1};
  private static final String[] ASPECTS = {"Stop", "Caution", "Clear", "Invalid"};

  private BlockPos point(int i) {
    return RailTraffic.position(menu.center, i);
  }

  private static String speed(RailTraffic.Train t) {
    return t.speed() == 0 ? "Stopped" : t.speed() / 10 + "." + t.speed() % 10 + " b/s";
  }

  private void light(GuiGraphics g, int x, int y, int color) {
    g.fill(x - 3, y - 3, x + 4, y + 4, INK);
    g.fill(x - 2, y - 2, x + 3, y + 3, color);
    g.fill(x - 1, y - 1, x + 1, y, 0x99ffffff);
  }

  private String trafficLayer(GuiGraphics g, int mx, int my) {
    var live = menu.traffic;
    if (live == null || layer != menu.center.getY()) return null;
    String hint = null;
    boolean inside = view.inside(mx - MAP_X, my - MAP_Y);
    // Scissor bounds use screen coordinates even under the menu's translated pose.
    int left = leftPos + MAP_X, top = topPos + MAP_Y;
    g.enableScissor(left, top, left + SIZE, top + SIZE);
    var reserved = live.reserved();
    for (int i = reserved.nextSetBit(0); i >= 0; i = reserved.nextSetBit(i + 1))
      dot(g, point(i), Math.max(1, view.zoom() / 2), RESERVED);
    var cells = live.occupied();
    for (int i = cells.nextSetBit(0); i >= 0; i = cells.nextSetBit(i + 1)) {
      var p = point(i);
      int x = x(p), y = z(p), r = Math.max(1, view.zoom() / 2);
      if (!view.inside(x - MAP_X, y - MAP_Y)) continue;
      g.fill(x - r, y - r, x + r + 1, y + r + 1, OCCUPIED);
      if (inside && Math.abs(mx - x) <= r && Math.abs(my - y) <= r)
        hint = "Occupied · X " + p.getX() + " Z " + p.getZ();
    }
    if (monitoring) hint = desk.markers(g, mx, my, hint);
    for (var t : live.trains()) {
      for (int k = t.cars().size() - 1; k >= 0; k--) {
        var p = point(t.cars().get(k));
        int x = x(p), y = z(p), r = k == 0 ? 4 : 2;
        if (monitoring && k == 0 && t.id().equals(selectedTrain)) dot(g, p, r + 2, TEXT);
        dot(g, p, r + 1, INK);
        dot(g, p, r, TRAIN);
        if (k == 0) dot(g, p, 2, INK);
        if (inside && Math.abs(mx - x) <= r + 1 && Math.abs(my - y) <= r + 1)
          hint = font.plainSubstrByWidth(t.name(), 112) + " · " + speed(t);
      }
    }
    // Offset the two opposing heads on a post on opposite sides of the same rail.
    for (var h : live.signals()) {
      var p = point(h.cell());
      var d = h.axis().getClockWise();
      // Keep opposing lamps clear of the neighbouring lane at intermediate zoom.
      int reach = switch (view.zoom()) {
        case 3, 4, 5 -> view.zoom() * 2 + 4;
        case 6 -> 8;
        default -> 9;
      };
      int dx = d.getStepX(), dz = d.getStepZ(), x = x(p) + reach * dx, y = z(p) + reach * dz;
      int endX = x(p) + 3 * dx, endY = z(p) + 3 * dz;
      g.fill(Math.min(x, endX), Math.min(y, endY), Math.max(x, endX) + 1,
          Math.max(y, endY) + 1, MUTED);
      light(g, x, y, LIGHTS[h.aspect().ordinal()]);
      if (inside && Math.abs(mx - x) <= 3 && Math.abs(my - y) <= 3)
        hint = ASPECTS[h.aspect().ordinal()] + " · " + h.device().toShortString();
    }
    if (monitoring && panel == Panel.STATIONS && detail != null)
      for (var stop : detail.stops()) {
        var p = stop.rail();
        if (p.getY() != layer || !view.inside(x(p) - MAP_X, z(p) - MAP_Y)) continue;
        if (stop.id().equals(selectedStop)) dot(g, p, 6, TEXT);
        dot(g, p, 5, INK);
        dot(g, p, 4, STATION);
        dot(g, p, 2, INK);
        if (inside && Math.abs(x(p) - mx) <= 5 && Math.abs(z(p) - my) <= 5) hint = stop.name();
      }
    g.disableScissor();
    return hint;
  }

  private final Planner planner = new Planner();

  private final class Planner {
    boolean open, overview;
    int panDelay, confirm;
    PlanPackets.Action pending;
    PlanPackets.Report quote;
    final List<Point> points = new ArrayList<>();
    Mode mode;
    Tip origin;
    Finish finish = Finish.DEFAULT;
    Layout line;
    String error = "";

    boolean idle() { return pending == null; }

    void enter() {
      origin = tip();
      open = true;
      mode = junction() ? Mode.REFIT : Mode.EXTEND;
      points.clear();
      menu.chart = null;
      reset();
      var p = tip().pos().subtract(menu.bench);
      view.bounds(p.getX() - TrackPlanner.LIMIT, p.getX() + TrackPlanner.LIMIT, p.getZ() - TrackPlanner.LIMIT, p.getZ() + TrackPlanner.LIMIT);
      focus(tip().pos());
      rebuildWidgets();
    }

    void leave() {
      open = overview = false;
      menu.chart = null;
      bounds();
      focus(tip().pos());
      rebuildWidgets();
    }

    void reset() {
      error = "";
      line = null;
      quote = null;
      overview = false;
      if (!points.isEmpty()) line = TrackPlanner.solve(tip(), draft());
    }

    Draft draft() { return new Draft(selected, mode, finish, points); }

    void change(Point target, boolean replace) {
      if (!idle()) return;
      Point previous = replace ? points.removeLast() : null;
      points.add(target);
      try {
        var updated = TrackPlanner.solve(tip(), draft());
        reset();
        line = updated;
      } catch (IllegalArgumentException ex) {
        points.removeLast();
        if (previous != null) points.add(previous);
        error = ex.getMessage();
      }
      rebuildWidgets();
    }

    void add(int col, int row) {
      change(new Point(menu.bench.getX() + col - R, menu.bench.getZ() + row - R, 0),
          mode.refit() && !points.isEmpty());
    }

    void grade(int step) {
      var p = points.getLast();
      change(new Point(p.x(), p.z(), p.rise() + step), true);
    }

    void pop() {
      if (!idle() || points.isEmpty()) return;
      points.removeLast();
      reset();
      rebuildWidgets();
    }

    void send(PlanPackets.Action action) {
      if (!idle() || waiting || sent) return;
      if (action == PlanPackets.Action.UNDO && confirm == 0) {
        confirm = 60;
        rebuildWidgets();
        return;
      }
      pending = action;
      menu.planReport = null;
      error = "";
      confirm = 0;
      int token = action == PlanPackets.Action.UNDO ? menu.undoToken : quote == null ? 0 : quote.token();
      net.neoforged.neoforge.network.PacketDistributor.sendToServer(
          new PlanPackets.Order(menu.containerId, menu.revision, action, token,
              action == PlanPackets.Action.PREVIEW ? draft() : null));
      rebuildWidgets();
    }

    void tick() {
      if (confirm > 0 && --confirm == 0) rebuildWidgets();
      if (!idle() && menu.planReport != null) {
        var report = menu.planReport;
        pending = null;
        if (report.finished()) {
          open = overview = false;
          menu.chart = null;
          bounds();
          focus(menu.center);
          choose(menu.center);
          resultTicks = 120;
        } else if (report.failed()) {
          quote = null;
          error = report.message();
          menu.message = error;
          menu.failed = true;
          resultTicks = 140;
        } else {
          quote = report;
          panDelay = 0;
          menu.chart = null;
          overview = line.length() > 85;
        }
        rebuildWidgets();
      }
      if (!open || overview || view.pressed() || !idle()) return;
      if (panDelay > 0) { panDelay--; return; }
      if (menu.chart == null || !camera().equals(menu.chart.at())) {
        panDelay = 6;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
            new PlanPackets.Pan(menu.containerId, menu.revision, camera()));
      }
    }

    void header() {
      if (!menu.tips.isEmpty()) {
        key(menu.undoToken==0?193:187, 5, menu.undoToken==0?34:26, "Plan", this::enter, () -> idle() && !waiting && !sent, () -> false);
        keys.getLast().setHeight(12);
        help("Draw a route from this end. Click existing track first to renovate, widen or branch.");
      }
      if (menu.undoToken != 0) {
        key(238, 5, 32, !idle() ? "Wait" : confirm > 0 ? "Sure?" : "Undo",
            () -> send(PlanPackets.Action.UNDO), () -> idle() && !waiting && !sent, () -> confirm > 0);
        keys.getLast().setHeight(12);
        help("Restore the last planner build and refund materials. Available until you close the bench.");
      }
    }

    void help(String text) {
      keys.getLast().setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(text)));
    }

    void style(Finish next) {
      finish = next;
      quote = null;
      error = "";
      rebuildWidgets();
    }

    void buttons() {
      key(9, 5, 34, "Back", this::leave, this::idle, () -> false);
      key(45, 5, 32, "Fit", () -> overview = !overview, () -> line != null, () -> overview);
      help("Show the whole route. Click the overview to return to the map.");
      key(79, 5, 32, "End", () -> {
        overview = false;
        focus((line == null ? tip().pos() : line.end()).atY(menu.center.getY()));
      }, () -> true, () -> false);
      key(113, 5, 34, "Undo", this::pop, () -> idle() && line != null, () -> false);
      help("Remove the last waypoint. Right-click the map to do the same.");
      key(149, 5, 37, "Clear", () -> {
        points.clear(); reset(); rebuildWidgets();
      }, () -> idle() && line != null, () -> false);
      if (tip().existing()) {
        key(193, 5, 111, mode.label + "  >", () -> {
          mode = switch (mode) {
            case REFIT -> tip().twin() ? Mode.BRANCH : Mode.LEFT;
            case LEFT -> Mode.RIGHT;
            case RIGHT -> Mode.BRANCH;
            default -> Mode.REFIT;
          };
          points.clear(); reset(); rebuildWidgets();
        }, this::idle, () -> true);
        help("Cycle projects. Double left or right follows your direction of construction.");
      }
      var style = finish.style();
      var light = finish.light();
      String material = switch (style) {
        case INHERIT -> "Mine style";
        case COPPER -> "Industrial";
        default -> label(style);
      };
      key(214, 28, 90, material + "  >", () -> style(new Finish(
          Style.values()[(style.ordinal() + 1) % Style.values().length], light, finish.spacing())),
          this::idle, () -> false);
      help("Cycle the mine finish, timber, blackstone, deepslate and industrial copper.");
      key(214, 49, 90, (light == Light.FROG ? "Froglight" : label(light)) + "  >", () -> style(
          new Finish(style, Light.values()[(light.ordinal() + 1) % Light.values().length], finish.spacing())),
          this::idle, () -> false);
      help("Change the frame lights. Glass roofs retain their glowstone.");
      key(193, 70, 111, "Frames  " + finish.spacing() + " m  >", () -> style(
          new Finish(style, light, finish.spacing() == 8 ? 4 : finish.spacing() + 2)), this::idle, () -> false);
      if (!mode.refit()) {
        key(193, 91, 23, "−", () -> grade(-1), () -> idle() && line != null, () -> false);
        key(281, 91, 23, "+", () -> grade(1), () -> idle() && line != null, () -> false);
        help("Raise the last waypoint. Each block of rise needs eight straight blocks.");
      }
      boolean ready = quote != null;
      String label = !idle() ? (ready ? "Building…" : "Surveying…") : ready ? "Build plan" : "Preview";
      key(193, 191, 111, label, () -> send(ready ? PlanPackets.Action.BUILD : PlanPackets.Action.PREVIEW),
          () -> idle() && line != null && (!ready || affordablePlan()), () -> ready && affordablePlan());
      help("Clear a 5×5 tunnel for one track or 9×5 for two before building. Slopes need extra headroom.");
    }

    String label(Enum<?> e) {
      return e.name().charAt(0) + e.name().substring(1).toLowerCase(Locale.ROOT);
    }

    boolean affordablePlan() {
      if (line == null) return false;
      if (minecraft.player.isCreative()) return true;
      for (int i = 0; i < 3; i++) if (have(minecraft.player, i) < line.cost(i)) return false;
      return true;
    }

    void sidebar(GuiGraphics g) {
      if (!tip().existing()) center(g, tip().twin() ? "TWIN PLAN" : "TRACK PLAN", 248, 10, GOLD);
      g.renderItem(new ItemStack(switch (finish.style()) {
        case INHERIT -> Items.COMPASS;
        case TIMBER -> Items.STRIPPED_SPRUCE_LOG;
        case BLACKSTONE -> Items.POLISHED_BLACKSTONE_BRICKS;
        case DEEPSLATE -> Items.DEEPSLATE_TILES;
        case COPPER -> Items.WAXED_CUT_COPPER;
      }), 194, 29);
      g.renderItem(new ItemStack(switch (finish.light()) {
        case DEFAULT -> Items.TORCH;
        case LANTERN -> Items.LANTERN;
        case SOUL -> Items.SOUL_LANTERN;
        case FROG -> Items.OCHRE_FROGLIGHT;
        case GLOWSTONE -> Items.GLOWSTONE;
      }), 194, 50);
      var end = line == null ? tip().pos() : line.end();
      center(g, "Y " + end.getY(), 248, 96, mode.refit() ? MUTED : TEXT);
      g.fill(193,112,304,113,WorksPanel.BRASS);
      WorksPanel.well(g,192,114,113,75);
      if (line == null) {
        String guide = mode.refit() ? "Click the last rail on a straight stretch. Includes the first rail."
            : mode == Mode.BRANCH ? "Click beside the track to make a branch. Add points to extend it."
            : "Click ahead to add waypoints. Use + or − to change the last point’s height.";
        g.drawWordWrap(font, Component.literal(guide), 198, 120, 101, TEXT);
        center(g, "8 m grid · 256 m max", 248, 175, GOLD);
      } else {
        center(g, line.length() + " / 256 m", 248, 117, GOLD);
        for (int i = 0; i < 3; i++) {
          int y = 129 + i * 19;
          var item = i == 0 ? Items.IRON_INGOT : i == 1 ? Items.OAK_PLANKS : railItem();
          g.renderItem(new ItemStack(item), 193, y);
          text(g, i == 0 ? "Iron" : i == 1 ? "Planks" : "Rails", 211, y + 4, TEXT);
          int cost = line.cost(i);
          boolean creative = minecraft.player.isCreative();
          int count = have(minecraft.player, i);
          String amount = creative ? "" + cost : count + "/" + cost;
          text(g, amount, 303 - font.width(amount), y + 4, creative || count >= cost ? MINT : BAD);
        }
      }
      center(g, minecraft.player.isCreative() ? "Creative · free" : "Have / cost", 248, 213, MUTED);
    }

    void draw(GuiGraphics g, int mx, int my) {
      if (overview && line != null) overview(g);
      else {
        if (line != null) {
          for (var r : line.routes()) rails(r, (pos, color) -> dot(g, pos, Math.max(1, view.zoom() / 2), color));
          for (var pos : line.stops()) { dot(g, pos, 3, INK); dot(g, pos, 2, GOLD); }
          if (quote != null) for (var pos : quote.diamonds()) dot(g, pos, 2, RESERVED);
        }
        dot(g, tip().pos(), 4, INK);
        dot(g, tip().pos(), 3, TEXT);
        dot(g, tip().pos(), 1, INK);
        if (view.inside(mx - MAP_X, my - MAP_Y) && idle()) {
          var hover = new Point(menu.bench.getX() + view.column(mx - MAP_X) - R,
              menu.bench.getZ() + view.row(my - MAP_Y) - R, 0);
          var trial = mode.refit() ? new ArrayList<Point>() : new ArrayList<>(points);
          trial.add(hover);
          try {
            var ghost = TrackPlanner.solve(tip(), new Draft(selected, mode, finish, trial));
            var at = ghost.end();
            dot(g, at, 3, TEXT);
            dot(g, at, 2, INK);
          } catch (IllegalArgumentException ignored) { /* invalid targets have no snap marker */ }
        }
      }
      String summary = points.size() + " / 16 pts";
      if (quote != null) summary = quote.diamonds().size() + " crossings"
          + (quote.bridges() > 0 ? " · Bridge" : "") + (quote.glass() > 0 ? " · Glass" : "");
      if (mode.refit() && quote == null) summary = "Straight track";
      g.fill(11, 188, 17 + font.width(summary), 201, 0xee101b21);
      text(g, summary, 14, 191, MINT);
      String note = !idle() ? "Checking the whole route…" : !error.isEmpty() ? error :
          quote != null ? quote.message() : line == null ? "Drag to pan · Scroll to zoom" :
          "End  " + line.end().toShortString();
      var lines = font.split(Component.literal(note), 176);
      int y = lines.size() == 1 ? 210 : 205;
      for (var part : lines) {
        g.drawString(font, part, 97 - font.width(part) / 2, y, error.isEmpty() ? GOLD : BAD, false);
        y += 10;
      }
      sidebar(g);
    }

    void rails(Route r, java.util.function.BiConsumer<BlockPos, Integer> mark) {
      if (r.tip().existing()) {
        for (int i = 0; i <= Math.abs(r.spur()); i++) mark.accept(r.branch(i), MINT);
        return;
      }
      for (int lane = 0; lane <= (r.tip().twin() ? 4 : 0); lane += 4)
        for (int i = 1; i <= r.laneLength(lane); i++)
          mark.accept(r.rail(i, lane), r.rise() > 0 ? RESERVED : r.rise() < 0 ? OCCUPIED : MINT);
    }

    void overview(GuiGraphics g) {
      g.fill(9, 26, 186, 203, INK);
      int x0 = tip().pos().getX(), x1 = x0, z0 = tip().pos().getZ(), z1 = z0;
      for (var pos : line.stops()) {
        x0 = Math.min(x0, pos.getX()); x1 = Math.max(x1, pos.getX());
        z0 = Math.min(z0, pos.getZ()); z1 = Math.max(z1, pos.getZ());
      }
      int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
      double scale = Math.min(3, 136.0 / Math.max(1, Math.max(x1 - x0, z1 - z0)));
      for (int i = 0; i < 9; i++) {
        g.fill(17 + 20 * i, 41, 18 + 20 * i, 187, 0x1657dbbf);
        g.fill(10, 44 + 17 * i, 185, 45 + 17 * i, 0x1657dbbf);
      }
      java.util.function.BiConsumer<BlockPos, Integer> mark = (pos, color) -> {
        int px = 97 + (int) Math.round((pos.getX() - cx) * scale);
        int py = 114 + (int) Math.round((pos.getZ() - cz) * scale);
        int size = color == GOLD || color == TEXT ? 3 : 1;
        g.fill(px - size, py - size, px + size + 1, py + size + 1, color);
      };
      for (var r : line.routes()) rails(r, mark);
      if (quote != null) for (var pos : quote.diamonds()) mark.accept(pos, RESERVED);
      mark.accept(tip().pos(), TEXT);
      for (var pos : line.stops()) mark.accept(pos, GOLD);
      center(g, "ROUTE  ·  N ↑", 97, 31, GOLD);
    }
  }

  private final MiningPanel mines = new MiningPanel();

  private final class MiningPanel {
    private boolean open;
    private int wait, refresh, notice;
    private MiningMenu.Page page;
    private String message = "";
    private BlockPos selected = BlockPos.ZERO;

    void open() {
      open = true;
      page = menu.mining = null;
      notice = 0;
      send(MiningMenu.Action.LIST, HaulMenu.NONE, 0);
      rebuildWidgets();
    }

    private void send(MiningMenu.Action action, UUID id, int threshold) {
      net.neoforged.neoforge.network.PacketDistributor.sendToServer(
          new MiningMenu.Request(menu.containerId, action, selected, id, threshold));
      if (action != MiningMenu.Action.LIST) wait = 25;
      refresh = 20;
    }

    void tick() {
      if (wait > 0) wait--;
      if (notice > 0) notice--;
      if (page != menu.mining && menu.mining != null) {
        var next = menu.mining;
        boolean redraw = page == null || page.mines().isEmpty() != next.mines().isEmpty()
            || page.enabled() != next.enabled() || page.auto() != next.auto();
        page = next;
        selected = page.at();
        wait = 0;
        if (!page.message().isBlank()) {
          notice = 65;
          message = page.message();
        }
        if (redraw) rebuildWidgets();
      }
      if (--refresh <= 0 && wait == 0) send(MiningMenu.Action.LIST, HaulMenu.NONE, 0);
    }

    private int index() {
      for (int i = 0; i < page.mines().size(); i++)
        if (page.mines().get(i).at().equals(page.at())) return i;
      return 0;
    }

    private void step(int row, int delta) {
      if (row == 0) {
        selected = page.mines().get(Math.floorMod(index() + delta, page.mines().size())).at();
        send(MiningMenu.Action.LIST, HaulMenu.NONE, 0);
        wait = 8;
      } else if (row == 1) {
        var choices = MiningMenu.LIMITS;
        int i = Math.max(0, Arrays.binarySearch(choices, page.threshold()));
        send(MiningMenu.Action.THRESHOLD, HaulMenu.NONE, choices[Math.floorMod(i + delta, choices.length)]);
      } else {
        var choices = new ArrayList<>(row == 2 ? page.unloaders() : page.trains());
        if (row == 3) choices.addFirst(new MiningMenu.Choice(HaulMenu.NONE, "Nearest idle"));
        UUID target = row == 2 ? page.destination() : page.pony();
        int pos = -1;
        for (int i = 0; i < choices.size(); i++) if (choices.get(i).id().equals(target)) pos = i;
        if (!choices.isEmpty()) {
          int next = pos < 0 ? (delta > 0 ? 0 : choices.size() - 1) : Math.floorMod(pos + delta, choices.size());
          send(row == 2 ? MiningMenu.Action.DESTINATION : MiningMenu.Action.PONY, choices.get(next).id(), 0);
        }
      }
    }

    void buttons() {
      key(9, 6, 65, "< Survey", () -> {
        open = false;
        if (monitoring) inspect(selectedTrain);
        else rebuildWidgets();
      }, () -> true, () -> false);
      if (page == null || page.mines().isEmpty()) return;
      for (int n = 0; n < 4; n++) {
        int row = n;
        for (int d : new int[]{-1, 1})
          key(d > 0 ? 284 : row == 0 ? 9 : 162, row == 0 ? 29 : 74 + 32 * (row - 1), 19,
              d < 0 ? "<" : ">", () -> step(row,d),
              () -> wait == 0 && switch (row) {
                case 0 -> page.mines().size() > 1;
                case 2 -> !page.unloaders().isEmpty();
                case 3 -> !page.trains().isEmpty();
                default -> true;
              }, () -> false);
      }
      if(!page.pickupOnly()) key(9, 183, 143, page.enabled() ? "Pause drill" : "Start drill",
          () -> send(MiningMenu.Action.DRILL, HaulMenu.NONE, 0), () -> wait == 0, () -> page.enabled());
      key(160, 183, 143, page.auto() ? "Disable auto pickup" : "Enable auto pickup",
          () -> send(MiningMenu.Action.AUTO, HaulMenu.NONE, 0), () -> wait == 0, () -> page.auto());
    }

    private String label(List<MiningMenu.Choice> choices, UUID id, String empty) {
      for (var choice : choices) if (choice.id().equals(id)) return choice.name();
      return id.equals(HaulMenu.NONE) ? empty : "Unavailable";
    }

    private void field(GuiGraphics g, int y, String label, String value) {
      text(g, label, 15, y, MUTED);
      text(g, value, 146 - font.width(value), y, TEXT);
    }

    void draw(GuiGraphics g) {
      sectionTitle(g,"MINE OPERATIONS",11);
      if (page == null || page.mines().isEmpty()) {
        WorksPanel.icon(g,146,43,2);
        center(g, page == null ? "Reading stations…" : "No mining stations", 156, 73, GOLD);
        if (page != null)
          g.drawWordWrap(font, Component.literal("Select the center of 25 straight narrow-gauge tracks. Choose Station / Loop, then Mine. Connect rotational power to the input shaft behind the belt."), 48, 96, 219, TEXT);
        return;
      }
      var s = page.mines().get(index());
      String count = page.mines().stream().filter(MiningMenu.Summary::running).count() + "/" + page.mines().size() + " active";
      text(g, count, 302 - font.width(count), 11, MINT);
      center(g, font.plainSubstrByWidth(s.name(), 225), 156, 34, TEXT);
      WorksPanel.well(g,9,52,143,127);
      WorksPanel.well(g,160,52,143,127);
      String rpm = page.pickupOnly()?"":page.rpm() + " RPM";
      text(g, font.plainSubstrByWidth(s.state(), 128 - font.width(rpm)), 15, 59, s.running() ? MINT : GOLD);
      text(g, rpm, 146 - font.width(rpm), 59, MUTED);
      if(page.pickupOnly()) {
        text(g,"XL8 freight loader",15,74,MINT);
        field(g, 87, "In chute", ""+page.chute());
        field(g, 100, "To pickup", ""+Math.max(0,page.threshold()-s.stock()));
        WorksPanel.meter(g,15,115,130,5,s.stock()/(float)page.threshold(),MINT);
      } else {
      field(g, 74, "Bore", page.depth() + " / " + MiningMenu.DEPTH + " m");
      field(g, 87, "Ore / min", "" + page.rate());
      field(g, 100, "Total ore", "" + page.total());
      field(g, 113, "Waste rock", "" + page.spoil());
      }
      g.fill(15, 126, 146, 127, 0xff494c53);
      field(g, 131, "Vault slots", page.used() + "/" + page.slots());
      field(g, 144, "Ready", s.stock() + " items");
      var lines = font.split(Component.literal(page.cargo()), 131);
      for (int i = 0; i < Math.min(2, lines.size()); i++)
        g.drawString(font, lines.get(i), 15, 157 + i * 10, GOLD, false);
      String[] labels = {"PICKUP AT", "UNLOADER", "PIT PONY"};
      String[] values = {page.threshold() + (page.threshold() == 1 ? " item" : " items"),
          label(page.unloaders(), page.destination(), page.unloaders().isEmpty() ? "No unloader" : "Choose stop"),
          label(page.trains(), page.pony(), "Nearest idle")};
      for (int i = 0; i < 3; i++) {
        center(g, labels[i], 232, 61 + i * 32, MUTED);
        center(g, font.plainSubstrByWidth(values[i], 97), 232, 79 + i * 32, TEXT);
      }
      String[] status = page.collection().split(" · ", 2);
      center(g, font.plainSubstrByWidth(status[0], 134), 232, status.length == 2 ? 158 : 164, page.auto() ? MINT : GOLD);
      if (status.length == 2) center(g, font.plainSubstrByWidth(status[1], 134), 232, 168, TEXT);
      center(g, font.plainSubstrByWidth(notice > 0 ? message : page.power(), 290),
          156, 209, notice > 0 ? BAD : MUTED);
    }
  }

  private final NetworkPanel desk = new NetworkPanel();
  private enum Tab { OFF, STATION, SWITCH, ROUTE, PICK, SAVED, DELETE, NAME_STOP, NAME_ROUTE }
  private static final int RESERVED = 0xff77bcff;

  private final class NetworkPanel {
    Tab tab = Tab.OFF;
    LineMenu.Page latest, preview;
    UUID stop, preferred;
    BlockPos fork;
    int refresh, index, pending;
    boolean loop;
    final List<UUID> stops = new ArrayList<>();
    String title = "";

    boolean active() { return tab != Tab.OFF; }
    boolean editing() { return tab == Tab.NAME_STOP || tab == Tab.NAME_ROUTE; }
    boolean free() { return pending == 0 && latest != null; }

    void show(Tab next) {
      tab = next;
      noticeTicks = 0;
      rebuildWidgets();
    }

    void back() {
      show(switch (tab) {
        case NAME_STOP -> Tab.STATION;
        case NAME_ROUTE, PICK, SAVED -> Tab.ROUTE;
        case DELETE -> Tab.SAVED;
        default -> Tab.OFF;
      });
    }

    void request(LineMenu.Action action, int exit) {
      boolean station = action == LineMenu.Action.CALL || action == LineMenu.Action.RENAME;
      UUID id = station ? stop : selectedTrain;
      var route = switch (action) {
        case DELETE -> saved();
        case RENAME -> new LineMenu.Route(nameBox.getValue(), false, List.of());
        case SAVE, RUN, PREVIEW -> new LineMenu.Route(title, loop, stops);
        default -> new LineMenu.Route("", false, List.of());
      };
      if (route == null) return;
      if (action != LineMenu.Action.LIST) pending = 40;
      refresh = 30;
      net.neoforged.neoforge.network.PacketDistributor.sendToServer(new LineMenu.Request(
          menu.containerId, menu.revision, action, id == null ? HaulMenu.NONE : id,
          fork == null ? BlockPos.ZERO : fork, exit, route));
    }

    void tick() {
      if (!MineTrack.get().narrow()) return;
      if (editing() && nameBox != null && !nameBox.isFocused()) setFocused(nameBox);
      if (pending > 0) pending--;
      if (menu.network != latest) {
        latest = menu.network;
        if (latest == null) {
          preview = null;
          refresh = pending = 0;
        } else if (latest.action() != LineMenu.Action.LIST) {
          pending = 0;
          String msg = latest.message();
          if (latest.action() == LineMenu.Action.PREVIEW)
            preview = latest.length() > 0 ? latest : null;
          if (msg.equals("Route started.")) inspect(selectedTrain);
          if (msg.equals("Station renamed.") && tab == Tab.NAME_STOP) back();
          if (msg.equals("Route saved.") && tab == Tab.NAME_ROUTE) back();
          if (msg.equals("Route deleted.") && tab == Tab.DELETE) back();
          notice = msg;
          noticeTicks = 55;
        }
      }
      if (--refresh <= 0 && pending == 0 && !waiting) request(LineMenu.Action.LIST, -1);
    }

    LineMenu.Station current() {
      if (latest != null) for (var s : latest.stations()) if (s.id().equals(stop)) return s;
      return null;
    }

    LineMenu.Switch turnout() {
      if (latest != null) for (var s : latest.switches()) if (s.at().equals(fork)) return s;
      return null;
    }

    LineMenu.Route saved() {
      if (latest == null || latest.saved().isEmpty()) return null;
      return latest.saved().get(Math.floorMod(index, latest.saved().size()));
    }

    void cycle(int delta) {
      if (latest == null) return;
      if (tab == Tab.PICK) { cycleStop(delta); return; }
      if (tab == Tab.SAVED) { index += delta; return; }
      if (tab == Tab.SWITCH) {
        var list = latest.switches();
        if (!list.isEmpty()) fork = list.get(Math.floorMod(list.indexOf(turnout()) + delta, list.size())).at();
      } else {
        var list = latest.stations();
        if (!list.isEmpty()) stop = list.get(Math.floorMod(list.indexOf(current()) + delta, list.size())).id();
      }
    }

    void browse(Tab next) {
      show(next);
      index = 0;
      if (next == Tab.SWITCH) fork = null;
      if (next == Tab.STATION) stop = null;
      if (next != Tab.SAVED) cycle(1);
    }

    void plan() {
      title = "";
      stops.clear();
      preview = null;
      loop = false;
      show(Tab.ROUTE);
    }

    void append(UUID id) {
      if (!free() || stops.size() >= LineMenu.MAX_STOPS) return;
      if (!stops.isEmpty() && stops.getLast().equals(id)) return;
      stops.add(id);
      preview = null;
      noticeTicks = 0;
    }

    boolean near(BlockPos p, int mx, int my) {
      return Math.abs(x(p) - mx) <= 5 && Math.abs(z(p) - my) <= 5;
    }

    boolean pick(int mx, int my) {
      if (!free() || editing()) return false;
      if (tab != Tab.ROUTE && tab != Tab.STATION && tab != Tab.SWITCH && active()) return false;
      for (var s : latest.stations()) if (near(s.rail(), mx, my)) {
        if (tab == Tab.ROUTE) append(s.id());
        else { stop = s.id(); show(Tab.STATION); }
        return true;
      }
      if (tab != Tab.ROUTE) for (var s : latest.switches()) if (near(s.at(), mx, my)) {
        fork = s.at();
        show(Tab.SWITCH);
        return true;
      }
      return false;
    }

    String markers(GuiGraphics g, int mx, int my, String hint) {
      if (latest == null || !monitoring || panel != Panel.TRAIN) return hint;
      if (tab == Tab.ROUTE && preview != null) {
        var path = preview.path();
        for (int i = path.nextSetBit(0); i >= 0; i = path.nextSetBit(i + 1))
          dot(g, point(i), Math.max(1, view.zoom() / 2), MINT);
      }
      if (tab == Tab.SWITCH && turnout() != null)
        for (var cell : turnout().highlight()) dot(g, cell, Math.max(1, view.zoom() / 2), MINT);
      for (var s : latest.switches()) {
        var p = s.at();
        if (tab == Tab.SWITCH && p.equals(fork)) dot(g, p, 6, TEXT);
        dot(g, p, 4, INK);
        dot(g, p, 3, s.locked() ? BAD : GOLD);
        dot(g, p, 1, INK);
        if (near(p, mx, my)) hint = s.locked() ? "Junction · locked" : "Junction · select exit";
      }
      for (var s : latest.stations()) {
        var p = s.rail();
        if (tab == Tab.STATION && s.id().equals(stop) || tab == Tab.PICK && s.id().equals(selectedStop)) dot(g, p, 6, TEXT);
        dot(g, p, 5, INK);
        dot(g, p, 4, STATION);
        dot(g, p, 2, INK);
        if (near(p, mx, my)) hint = s.name();
      }
      return hint;
    }

    void submit() {
      if (!free() || nameBox == null || nameBox.getValue().isBlank()) return;
      if (tab == Tab.NAME_STOP) request(LineMenu.Action.RENAME, -1);
      else {
        title = nameBox.getValue().strip();
        request(LineMenu.Action.SAVE, -1);
      }
    }

    void buttons() {
      key(193, 5, 54, "< Back", this::back, () -> pending == 0, () -> false);
      if (editing()) {
        nameBox = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font,
            leftPos + 194, topPos + 94, 109, 18, Component.literal("Name")));
        nameBox.setMaxLength(40);
        nameBox.setValue(tab == Tab.NAME_ROUTE ? title : current() != null ? current().name() : "");
        nameBox.setHighlightPos(0);
        setFocused(nameBox);
        key(193, 176, 111, "Save name", this::submit,
            () -> free() && !nameBox.getValue().isBlank(), () -> true);
        return;
      }
      if (tab == Tab.ROUTE) {
        key(249, 5, 55, "Saved", () -> browse(Tab.SAVED), () -> free() && saved() != null, () -> false);
        key(193, 157, 54, "Undo", () -> { stops.removeLast(); preview = null; },
            () -> free() && !stops.isEmpty(), () -> false);
        key(249, 157, 55, "Loop", () -> { loop = !loop; preview = null; }, this::free, () -> loop);
        key(193, 178, 54, "Add stop", () -> {
          selectedStop = stops.isEmpty() ? null : stops.getLast();
          cycleStop(1);
          show(Tab.PICK);
        }, () -> free() && detail != null && !detail.stops().isEmpty()
            && stops.size() < LineMenu.MAX_STOPS, () -> false);
        key(249, 178, 55, "Preview", () -> request(LineMenu.Action.PREVIEW, -1),
            () -> free() && stops.size() >= 2, () -> preview == null);
        key(193, 199, 54, "Save", () -> show(Tab.NAME_ROUTE), () -> free() && preview != null, () -> false);
        key(249, 199, 55, "Start", () -> request(LineMenu.Action.RUN, -1),
            () -> free() && preview != null && ready(), () -> preview != null);
        return;
      }
      if (tab == Tab.DELETE) {
        key(193, 199, 111, "Confirm delete", () -> request(LineMenu.Action.DELETE, -1),
            () -> free() && saved() != null, () -> false);
        return;
      }
      for (int step : new int[]{-1, 1})
        key(step < 0 ? 255 : 281, 5, 23, step < 0 ? "<" : ">", () -> cycle(step), this::free, () -> false);
      if (tab == Tab.PICK) {
        key(193, 199, 111, "Add to route", () -> {
          append(selectedStop);
          back();
        }, () -> free() && station() != null && (stops.isEmpty() || !stops.getLast().equals(selectedStop)), () -> true);
      } else if (tab == Tab.SAVED) {
        key(193, 178, 111, "Load route", () -> {
          var r = saved();
          title = r.name();
          stops.clear();
          stops.addAll(r.stops());
          loop = r.loop();
          preview = null;
          show(Tab.ROUTE);
        }, () -> free() && saved() != null, () -> true);
        key(193, 199, 111, "Delete", () -> show(Tab.DELETE), () -> free() && saved() != null, () -> false);
      } else if (tab == Tab.STATION) {
        key(193, 157, 111, "Rename", () -> show(Tab.NAME_STOP), () -> free() && current() != null, () -> false);
        key(193, 178, 111, "Call Pit Pony", () -> request(LineMenu.Action.CALL, -1),
            () -> free() && current() != null && (current().train().equals("No train") || current().train().startsWith("Departed")), () -> true);
        key(193, 199, 111, "Use in ore haul", () -> {
          preferred = stop;
          openHaul();
        }, () -> free() && current() != null && !current().kind().equals("Platform"), () -> false);
      } else {
        for (int i = -1; i < 3; i++) {
          int exit = i;
          String label = switch (i) { case 0 -> "Straight"; case 1 -> "Left"; case 2 -> "Right"; default -> "Driver control"; };
          key(193, 136 + 21 * ((i + 4) % 4), 111, label, () -> request(LineMenu.Action.TURN, exit),
              () -> free() && turnout() != null && !turnout().locked()
                  && (exit == -1 ? !turnout().physical() : (turnout().exits() & (1 << exit)) != 0),
              () -> turnout() != null && turnout().selected() == exit);
        }
      }
    }

    String stationName(UUID id) {
      if (latest != null) for (var s : latest.stations()) if (s.id().equals(id)) return s.name();
      if (detail != null) for (var s : detail.stops()) if (s.id().equals(id)) return s.name();
      return "Off map";
    }

    void draw(GuiGraphics g) {
      WorksPanel.well(g,193,27,111,tab == Tab.SWITCH ? 105 : tab == Tab.ROUTE || tab == Tab.STATION ? 126 : 147);
      if (editing()) {
        lines(g, tab == Tab.NAME_STOP ? "STATION NAME" : "ROUTE NAME", 35, GOLD, 1);
        lines(g, "Choose a unique name.", 54, TEXT, 3);
        lines(g, "Enter to save", 129, MUTED, 1);
      } else if (tab == Tab.PICK) {
        lines(g, "ADD STOP", 34, STATION, 1);
        var s = station();
        if (s != null) {
          lines(g, s.name(), 53, TEXT, 4);
          lines(g, s.rail().toShortString(), 103, GOLD, 2);
          lines(g, "On this railway", 143, MUTED, 1);
        } else lines(g, "Stop unavailable", 55, BAD, 2);
      } else if (tab == Tab.STATION) {
        var s = current();
        if (s == null) { lines(g, "Stop off map", 35, MUTED, 1); return; }
        lines(g, s.kind().toUpperCase(Locale.ROOT), 34, STATION, 1);
        lines(g, s.name(), 48, TEXT, 2);
        lines(g, s.train(), 71, GOLD, 2);
        if (s.slots() > 0) {
          lines(g, s.items() + " · " + s.cargo(), 94, TEXT, 2);
          lines(g, s.used() + "/" + s.slots() + " slots · " + (s.items() > 0 && s.fill() == 0 ? "<1" : s.fill()) + "%", 119, MINT, 1);
          g.fill(199, 135, 299, 141, 0xff494c53);
          g.fill(199, 135, 199 + Math.max(s.items() > 0 ? 1 : 0, s.fill()), 141, MINT);
        } else lines(g, s.rail().toShortString(), 110, MUTED, 2);
      } else if (tab == Tab.SWITCH) {
        var s = turnout();
        if (s == null) { lines(g, "Junction off map", 35, MUTED, 2); return; }
        lines(g, s.physical() ? "TRACK SWITCH" : "JUNCTION", 34, GOLD, 1);
        lines(g, s.at().toShortString(), 48, TEXT, 2);
        String exit = switch (s.selected()) { case 0 -> "Straight"; case 1 -> "Left"; case 2 -> "Right"; default -> "Driver control"; };
        lines(g, exit, 72, MINT, 1);
        lines(g, s.locked() ? "Locked" : s.physical() ? "Switch ready" : "Default for manual trains. Schedules use Create.", 88, s.locked() ? BAD : MUTED, 4);
      } else {
        var r = tab == Tab.ROUTE ? new LineMenu.Route(title, loop, stops) : saved();
        if (r == null) { lines(g, "No saved routes", 35, MUTED, 1); return; }
        String header = tab == Tab.DELETE ? "DELETE ROUTE?" : tab == Tab.ROUTE
            ? (r.loop() ? "LOOP" : "ONE WAY") + " · " + r.stops().size() + "/8" : r.name();
        lines(g, header, 34, tab == Tab.DELETE ? BAD : GOLD, 1);
        if (tab == Tab.DELETE) { lines(g, r.name(), 54, TEXT, 3); return; }
        int y = 48;
        for (var id : r.stops()) {
          text(g, "" + ((y - 48) / 11 + 1), 199, y, STATION);
          text(g, font.plainSubstrByWidth(stationName(id), 88), 210, y, TEXT);
          y += 11;
        }
        if (tab == Tab.SAVED) lines(g, r.loop() ? "Loop" : "One way", 143, MUTED, 1);
        else if (preview != null) lines(g, "~" + preview.length() + " blocks", 140, MINT, 1);
        else if (stops.size() < 2) lines(g, "Click purple stops in travel order.", y + 9, STATION, 4);
        else lines(g, "Preview to start", 140, MUTED, 1);
      }
    }
  }

  private enum Panel { TRAIN, NAME, STOP, STATIONS }
  private Panel panel = Panel.TRAIN;
  private UUID selectedTrain, selectedStop;
  private DispatchMenu.Report detail;
  private net.minecraft.client.gui.components.EditBox nameBox;
  private int inspectTicks, dispatchWait, noticeTicks;
  private String notice = "";
  private static final int STATION = 0xffcc9cff;

  private RailTraffic.Train train() {
    if (selectedTrain != null && menu.traffic != null)
      for (var t : menu.traffic.trains()) if (selectedTrain.equals(t.id())) return t;
    return null;
  }

  private void inspect(UUID id) {
    desk.tab = Tab.OFF;
    selectedTrain = id;
    selectedStop = null;
    menu.report = detail = null;
    dispatchWait = noticeTicks = inspectTicks = 0;
    panel = Panel.TRAIN;
    if (id != null && MineTrack.get().narrow()) command(DispatchMenu.Action.INSPECT);
    rebuildWidgets();
  }

  private void command(DispatchMenu.Action action) {
    if (selectedTrain == null || train() == null || dispatchWait > 0) return;
    String name = action == DispatchMenu.Action.RENAME ? nameBox.getValue() : "";
    net.neoforged.neoforge.network.PacketDistributor.sendToServer(new DispatchMenu.Request(
        menu.containerId, menu.revision, selectedTrain, action,
        selectedStop == null ? HaulMenu.NONE : selectedStop, name));
    // Periodic status reads should never disable the controls between frames.
    if (action != DispatchMenu.Action.INSPECT || detail == null) dispatchWait = 40;
    inspectTicks = 0;
  }

  private void tickDispatch() {
    // Rebuilding widgets inside a mouse press leaves focus on the old button until release.
    if (panel == Panel.NAME && nameBox != null && !nameBox.isFocused()) setFocused(nameBox);
    if (noticeTicks > 0) noticeTicks--;
    if (monitoring) desk.tick();
    if (!monitoring || selectedTrain == null) return;
    if (menu.traffic == null) {
      detail = null;
      inspectTicks = 20;
      dispatchWait = 0;
      return;
    }
    if (train() == null) {
      inspect(null);
      notice = "Train left the survey area.";
      noticeTicks = 60;
      return;
    }
    if (!MineTrack.get().narrow()) return;
    if (dispatchWait > 0) dispatchWait--;
    var next = menu.report;
    if (next != null && next != detail && next.train().equals(selectedTrain)) {
      boolean changed = detail == null || next.mode() != detail.mode() || next.paused() != detail.paused();
      detail = next;
      inspectTicks = 0;
      if (changed || !next.message().isEmpty()) dispatchWait = 0;
      if (!next.message().isEmpty()) {
        notice = next.message();
        noticeTicks = 65;
      }
      if (changed && panel != Panel.NAME && !desk.editing()) {
        panel = Panel.TRAIN;
        rebuildWidgets();
      }
    }
    if (panel != Panel.NAME && ++inspectTicks >= 20 && dispatchWait == 0)
      command(DispatchMenu.Action.INSPECT);
  }

  private void panel(Panel next) {
    panel = next;
    rebuildWidgets();
  }

  private DispatchMenu.Stop station() {
    if (detail != null)
      for (var stop : detail.stops()) if (stop.id().equals(selectedStop)) return stop;
    return null;
  }

  private void cycleStop(int delta) {
    if (detail == null || detail.stops().isEmpty()) return;
    var stops = detail.stops();
    selectedStop = stops.get(Math.floorMod(stops.indexOf(station()) + delta, stops.size())).id();
  }

  private boolean ready() {
    return detail != null && train() != null && !waiting && dispatchWait == 0;
  }

  private void saveName() {
    if (!ready() || nameBox.getValue().isBlank()) return;
    command(DispatchMenu.Action.RENAME);
    panel(Panel.TRAIN);
  }

  private void panelButtons() {
    key(193, 5, 54, panel == Panel.TRAIN ? "< Fleet" : "< Back", () -> {
      if (panel == Panel.TRAIN) inspect(null);
      else panel(Panel.TRAIN);
    }, () -> true, () -> false);
    if (detail == null || detail.mode() == DispatchMenu.Mode.VIEW) return;
    if (panel == Panel.NAME) {
      nameBox = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font,
          leftPos + 194, topPos + 94, 109, 18, Component.literal("Train name")));
      nameBox.setMaxLength(48);
      nameBox.setValue(train().name());
      nameBox.setHighlightPos(0);
      setFocused(nameBox);
      key(193, 176, 111, "Save name", this::saveName,
          () -> ready() && !nameBox.getValue().isBlank(), () -> true);
      return;
    }
    if (panel == Panel.STATIONS) {
      for (int step : new int[]{-1, 1})
        key(step < 0 ? 193 : 283, 86, 21, step < 0 ? "<" : ">", () -> cycleStop(step),
            () -> detail != null && detail.stops().size() > 1, () -> false);
      key(193, 199, 111, "Send train", () -> command(DispatchMenu.Action.SEND),
          () -> ready() && station() != null && train().speed() == 0, () -> true);
      return;
    }
    if (panel == Panel.STOP) {
      key(193, 199, 111, "End route", () -> command(DispatchMenu.Action.STOP),
          this::ready, () -> false);
      return;
    }
    key(249, 5, 55, "Rename", () -> panel(Panel.NAME), this::ready, () -> false);
    if (detail.managed()) {
      key(193, 178, 111, detail.paused() ? "Resume" : "Pause",
          () -> command(detail.paused() ? DispatchMenu.Action.RESUME : DispatchMenu.Action.PAUSE),
          () -> ready() && (!detail.paused() || train().speed() == 0), () -> true);
      key(193, 199, 111, "Stop route", () -> panel(Panel.STOP), this::ready, () -> false);
    } else if (detail.mode() == DispatchMenu.Mode.IDLE) {
      key(193, 178, 111, "Send to station", () -> {
        selectedStop = null;
        cycleStop(1);
        panel(Panel.STATIONS);
      }, () -> ready() && !detail.stops().isEmpty() && train().speed() == 0, () -> true);
      key(193, 199, 54, "Ore haul", this::openHaul, this::ready, () -> false);
      key(249, 199, 55, "Routes", desk::plan, () -> ready() && desk.free() && train().speed() == 0, () -> false);
    }
  }

  private void openHaul() {
    if (monitoring && selectedTrain != null) {
      picks[0] = selectedTrain;
      picks[1] = picks[2] = HaulMenu.NONE;
      dispatch = menu.haul = null;
    }
    hauling = true;
    sendHaul(HaulMenu.Action.LIST);
    rebuildWidgets();
  }

  private void lines(GuiGraphics g, String label, int y, int color, int max) {
    var rows = font.split(Component.literal(label), 101);
    for (int n = 0; n < Math.min(rows.size(), max); n++)
      g.drawString(font, rows.get(n), 199, y + n * 10, color, false);
  }

  private void renderTrain(GuiGraphics g) {
    var t = train();
    if (t == null) {
      center(g, "Updating…", 248, 65, MUTED);
      return;
    }
    WorksPanel.well(g,193,26,111,52);
    g.fill(193, 26, 195, 78, TRAIN);
    lines(g, t.name(), 31, TEXT, 2);
    var p = point(t.cars().getFirst());
    text(g, speed(t), 199, 54, TRAIN);
    String pos = "X " + p.getX() + "  Z " + p.getZ();
    text(g, font.width(pos) <= 101 ? pos : p.getX() + ", " + p.getZ(), 199, 65, MUTED);
    if (detail == null || detail.mode() == DispatchMenu.Mode.VIEW) {
      lines(g, detail == null && MineTrack.get().narrow() ? "Checking train…"
          : "View only. Select a loaded Pit Pony you own to dispatch it.", 94, MUTED, 7);
      return;
    }
    if (panel == Panel.NAME) {
      text(g, "Train name", 195, 82, GOLD);
      lines(g, "Enter to save. Esc to cancel.", 122, MUTED, 3);
      return;
    }
    if (panel == Panel.STATIONS) {
      var stop = station();
      center(g, stop == null ? "Pick stop" : (detail.stops().indexOf(stop) + 1) + " / "
          + detail.stops().size(), 248, 91, GOLD);
      WorksPanel.well(g,193,109,111,49);
      g.fill(193, 109, 195, 158, STATION);
      if (stop != null) {
        lines(g, stop.name(), 114, TEXT, 2);
        lines(g, stop.rail().toShortString(), 136, MUTED, 2);
      }
      lines(g, "One way. Parks at the selected stop.", 166, MUTED, 3);
      return;
    }
    if (panel == Panel.STOP) {
      lines(g, "End this route?", 91, BAD, 2);
      lines(g, "The train will brake and its bench schedule will be removed. Cargo stays aboard.", 110, TEXT, 8);
      return;
    }
    text(g, detail.status(), 195, 84, MINT);
    lines(g, detail.destination().isBlank() ? detail.stops().isEmpty() ? "No loaded stops"
        : "Ready for orders" : detail.destination(), 97, MUTED, 2);
    WorksPanel.well(g,193,120,111,53);
    text(g, "Cargo", 199, 125, GOLD);
    String slots = detail.used() + "/" + detail.slots() + " slots";
    text(g, slots, 299 - font.width(slots), 125, MUTED);
    g.fill(199, 138, 298, 142, 0xff494c53);
    if (detail.used() > 0) g.fill(199, 138, 199 + Math.max(1, 99 * detail.used() / detail.slots()), 142, MINT);
    lines(g, detail.items() == 0 ? "Empty wagons" : detail.items() + " × " + detail.cargo(), 148, TEXT, 2);
    if (detail.mode() == DispatchMenu.Mode.EXTERNAL) lines(g, "Manage this schedule in Create.", 184, MUTED, 3);
  }

  private boolean pickMarker(int mx, int my) {
    var live = menu.traffic;
    if (live == null || layer != menu.center.getY()) return false;
    if (panel == Panel.STATIONS && detail != null) {
      for (var stop : detail.stops()) {
        var p = stop.rail();
        if (p.getY() == layer && Math.abs(mx - x(p)) <= 5 && Math.abs(my - z(p)) <= 5) {
          selectedStop = stop.id();
          return true;
        }
      }
      return false;
    }
    if (panel != Panel.TRAIN) return false;
    if (desk.active()) return desk.pick(mx, my);
    for (var t : live.trains()) {
      for (int i : t.cars()) {
        var p = point(i);
        if (Math.abs(mx - x(p)) <= 5 && Math.abs(my - z(p)) <= 5) {
          inspect(t.id());
          return true;
        }
      }
    }
    return desk.pick(mx, my);
  }

  private void trafficPanel(GuiGraphics g) {
    var live = menu.traffic;
    if (!MineTrack.get().narrow()) center(g, "LIVE TRAFFIC", 248, 10, GOLD);
    WorksPanel.well(g,193,26,111,75);
    g.fill(198, 31, 205, 38, TRAIN);
    text(g, "Train", 210, 31, TEXT);
    if (MineTrack.get().narrow()) {
      g.fill(246, 31, 253, 38, STATION);
      text(g, "Stop", 258, 31, TEXT);
    }
    g.fill(198, 45, 209, 48, OCCUPIED);
    text(g, "Occupied", 214, 42, TEXT);
    g.fill(198, 56, 209, 59, RESERVED);
    text(g, "Reserved", 214, 53, TEXT);
    g.fill(198, 64, 299, 65, 0xff494c53);
    for (int i = 0; i < 4; i++) {
      int x = 203 + 50 * (i % 2), y = 74 + 14 * (i / 2);
      light(g, x, y, LIGHTS[i]);
      text(g, ASPECTS[i], x + 7, y - 4, TEXT);
    }
    if (live == null || layer != menu.center.getY()) {
      center(g, "Surveying…", 248, 119, MUTED);
      return;
    }
    int count = live.trains().size(), heads = live.signals().size();
    String totals = count + (count == 1 ? " train" : " trains") + " · " + heads
        + (heads == 1 ? " signal" : " signals");
    center(g, font.width(totals) <= 110 ? totals : count + " trains · " + heads + " sig.",
        248, 108, MINT);
    if (count == 0) center(g, "No trains here", 248, 147, MUTED);
    for (int i = 0; i < Math.min(count, 2); i++) {
      var t = live.trains().get(i);
      var p = point(t.cars().getFirst());
      int y = 121 + i * 50;
      WorksPanel.well(g,193,y,111,47);
      g.fill(193, y, 195, y + 47, TRAIN);
      var lines = font.split(Component.literal(t.name()), 101);
      for (int n = 0; n < Math.min(2, lines.size()); n++)
        g.drawString(font, lines.get(n), 199, y + 4 + n * 10, TEXT, false);
      text(g, speed(t), 199, y + 25, TRAIN);
      String coords = "X " + p.getX() + "  Z " + p.getZ();
      text(g, font.width(coords) <= 101 ? coords : p.getX() + ", " + p.getZ(), 199, y + 36, MUTED);
    }
    if (count == 1) center(g, "Click to manage", 248, 210, MINT);
  }

  private void map(GuiGraphics g, int mx, int my) {
    WorksPanel.well(g,7,24,181,182);
    g.renderOutline(8,25,179,179,WorksPanel.BRASS);
    g.fill(189,6,190,222,WorksPanel.INK);
    g.fill(190,6,191,222,0xff50535a);
    WorksPanel.well(g,8,207,179,15);
    int lastX = view.column(SIZE - 1), lastY = view.row(SIZE - 1);
    for (int row = view.row(0); row <= lastY; row++) {
      int from = view.column(0);
      while (from <= lastX) {
        byte b = cell(from, row);
        int to = from + 1;
        while (to <= lastX && cell(to, row) == b) to++;
        g.fill(
            MAP_X + Math.max(0, view.pixelX(from)),
            MAP_Y + Math.max(0, view.pixelY(row)),
            MAP_X + Math.min(SIZE, view.pixelX(to)),
            MAP_Y + Math.min(SIZE, view.pixelY(row + 1)),
            COLORS[b]);
        from = to;
      }
    }
    for (int k = view.column(0); k <= lastX; k++)
      if (Math.floorMod(k - 8, 16) == 0) {
        int x = MAP_X + view.pixelX(k);
        if (x >= MAP_X) g.fill(x, 26, x + 1, 203, 0x2cc7e9ff);
      }
    for (int k = view.row(0); k <= lastY; k++)
      if (Math.floorMod(k - 8, 16) == 0) {
        int y = MAP_Y + view.pixelY(k);
        if (y >= MAP_Y) g.fill(9, y, 186, y + 1, 0x2cc7e9ff);
      }
    if (planner.open) {
      planner.draw(g, mx, my);
      return;
    }
    if (!monitoring && !menu.tips.isEmpty()) {
      var r = route();
      int ink = tip().allowed(option) ? MINT : BAD;
      if (r.upgrade()) {
        for (int i = -r.reach(); i <= r.reach(); i++) {
          if (r.job() == Job.LOOP) {
            int offset = MineTrack.get().narrow() ? Math.min(4, (20 - Math.abs(i) + 1) / 2)
                : Math.abs(i) <= 12 ? 4 : 0;
            if (offset > 0) dot(g, r.site(i, offset), Math.max(1, view.zoom() / 2), ink);
            if (!MineTrack.get().narrow() && Math.abs(i) == 12)
              for (int j = 1; j < 4; j++) dot(g, r.site(i, j), Math.max(1, view.zoom() / 2), ink);
          } else {
            for (int j = 2; j <= 6; j++)
              dot(g, r.site(i, j), view.zoom() / 2, j == 2 || j == 6 ? ink : 0xff284c4a);
          }
        }
        if (r.job() != Job.LOOP) {
          dot(g, r.site(r.stationOffset(), 3), 2, GOLD);
          if (r.job().freight()) {
            int pitch = terramines.WagonLayout.LONG.pitch;
            for (int i : new int[]{-pitch, 0, pitch}) dot(g, r.site(i, 3), 2, GOLD);
          }
        }
      }
      for (int lane = 0; !r.upgrade() && lane <= (tip().twin() ? 4 : 0); lane += 4)
        for (int i = junction() ? 4 : 1; i <= (junction() ? 12 : r.laneLength(lane)); i++)
          dot(g, r.rail(i, lane), Math.max(1, view.zoom() / 2), ink);
      for (int i = 1; i <= Math.abs(r.spur()); i++)
        dot(g, r.branch(i), Math.max(1, view.zoom() / 2), ink);
      if (r.spur() != 0) dot(g, r.branch(Math.abs(r.spur())), 3, GOLD);
      if (r.crossover())
        for (int i = 0; i <= 8; i++) {
          int offset = Math.round(i / 2f);
          dot(g, r.rail(4 + i, offset), Math.max(1, view.zoom() / 2), GOLD);
          dot(g, r.rail(4 + i, 4 - offset), Math.max(1, view.zoom() / 2), GOLD);
        }
      for (int i = 0; !junction() && i < FLAT; i++) {
        int offer = projected(i);
        var choice = tip().route(offer);
        var dest = choice.at(choice.length());
        dot(g, dest, offer == option ? 3 : 1, tip().allowed(offer) ? MINT : BAD);
        if (offer == option) dot(g, dest, 1, 0xff152325);
      }
    }
    int over = monitoring ? -1 : nearby(mx, my);
    for (int i = 0; !monitoring && i < menu.tips.size(); i++) {
      var p = menu.tips.get(i).pos();
      int marker = menu.tips.get(i).existing() ? 2 : 4;
      dot(g, p, marker, 0xff101818);
      dot(g, p, marker - 1, i == selected || over == i ? TEXT : GOLD);
      dot(g, p, marker / 3, i == selected ? 0xffb9531d : 0xff242a27);
    }
    dot(g, menu.bench, 3, 0xff17252a);
    dot(g, menu.bench, 2, 0xff77cfff);
    var problem = monitoring ? null : problem();
    if (problem != null) {
      dot(g, problem.pos(), 3, BAD);
      dot(g, problem.pos(), 2, 0xff371f21);
      dot(g, problem.pos(), 1, TEXT);
    }
    String hint = trafficLayer(g, mx, my);
    center(g, "N", 97, 30, TEXT);
    g.fill(11, 28, 30, 41, 0xee101b21);
    center(g, view.zoom() + "×", 20, 31, MINT);
    String depth = "Y " + menu.center.getY();
    g.fill(179 - font.width(depth), 28, 184, 41, 0xee101b21);
    text(g, depth, 182 - font.width(depth), 31, MUTED);
    if (!monitoring && !menu.tips.isEmpty()) {
      boolean glass = (tip().glass() & (1L << option)) != 0;
      boolean bridge = (tip().bridge() & (1L << option)) != 0;
      if (glass || bridge) {
        String works = glass && bridge ? "Glass roof + bridge" : glass ? "Glass roof" : "Bridge";
        g.fill(11, 188, 18 + font.width(works), 201, 0xee10202a);
        text(g, works, 14, 191, MINT);
      }
    }

    int x = view.column(mx - MAP_X), z = view.row(my - MAP_Y);
    if (!monitoring && resultTicks > 0) {
      var lines = font.split(Component.literal(menu.message), 176);
      int ty = lines.size() == 1 ? 210 : 205;
      for (var line : lines) {
        g.drawString(font, line, 97 - font.width(line) / 2, ty, menu.failed ? BAD : MINT, false);
        ty += 10;
      }
    } else if (overSaved(mx + leftPos, my + topPos)) {
      center(g, "Jump to saved end · End", 97, 210, GOLD);
    } else if (waiting || needsPage()) {
      center(
          g,
          loading ? "Surveying route…" : view.pressed() ? "Release to survey" : "Updating map…",
          97,
          210,
          MINT);
    } else if (monitoring && noticeTicks > 0) {
      center(g, font.plainSubstrByWidth(notice, 175), 97, 210, GOLD);
    } else if (hint != null) {
      center(g, font.plainSubstrByWidth(hint, 175), 97, 210, TEXT);
    } else if (!monitoring && view.inside(mx - MAP_X, my - MAP_Y) && cell(x, z) == TRACK && over < 0) {
      center(g, "Click track to build here", 97, 210, GOLD);
    } else if (problem != null) {
      String details =
          switch (problem.reason()) {
            case UNLOADED -> "Survey before building";
            case BLOCK -> "Clear at " + problem.pos().toShortString();
            default -> "Check " + problem.pos().toShortString();
          };
      text(g, details, 10, 210, BAD);
    } else if (view.inside(mx - MAP_X, my - MAP_Y)) {
      String type = over >= 0 ? menu.tips.get(over).existing() ? "Junction" : "Rail end" : LABELS[cell(x, z)];
      if (over >= 0) {
        x = R + menu.tips.get(over).pos().getX() - menu.bench.getX();
        z = R + menu.tips.get(over).pos().getZ() - menu.bench.getZ();
      }
      text(
          g,
          type + "   X " + (menu.bench.getX() + x - R) + "   Z " + (menu.bench.getZ() + z - R),
          10,
          210,
          TEXT);
    } else {
      center(g, "Drag · Scroll zoom · RMB home", 97, 210, MUTED);
    }
  }

  private void sectionTitle(GuiGraphics g,String label,int y) {
    int w=font.width(label);
    WorksPanel.stripes(g,156-w/2-19,y,13,8);
    WorksPanel.stripes(g,156+(w+1)/2+6,y,13,8);
    center(g,label,156,y,GOLD);
  }

  private void text(GuiGraphics g, String s, int x, int y, int color) {
    g.drawString(font, s, x, y, color, false);
  }

  private void center(GuiGraphics g, String s, int x, int y, int color) {
    text(g, s, x - font.width(s) / 2, y, color);
  }

  @Override
  protected void renderLabels(GuiGraphics g, int x, int y) {}

  @Override
  protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
    sync();
    if (junctionControls != junction() || facilityControls != facility()) rebuildWidgets();
    if (!fleet.open && !excavation && !planner.open && !mines.open && !hauling && !monitoring && !menu.tips.isEmpty()) {
      String label = sent ? "Building…" : loading ? "Surveying…" : unsurveyed() ? "Survey route"
          : facility() ? route().job() == Job.LOOP ? "Build loop" : "Build station"
          : junction() ? "Build junction" : "Build shaft";
      if (!build.getMessage().getString().equals(label)) build.setMessage(Component.literal(label));
    }
    for (var key : keys) key.active = key.enabled.getAsBoolean();
    g.pose().pushPose();
    g.pose().translate(leftPos, topPos, 0);
    WorksPanel.frame(g,0,0,imageWidth,imageHeight);
    if (planner.open) {
      map(g, mx - leftPos, my - topPos);
      g.pose().popPose();
      return;
    }
    if (excavation && !menu.tips.isEmpty() && hasCrawler()) { drawCrawler(g); g.pose().popPose(); return; }
    if (fleet.open) { fleet.draw(g); g.pose().popPose(); return; }
    if (mines.open) { mines.draw(g); g.pose().popPose(); return; }
    if (hauling) {
      renderHaul(g);
      g.pose().popPose();
      return;
    }
    if (!MineTrack.get().narrow()) text(g, "SURVEY", 13, 10, GOLD);
    if (!menu.saved.isEmpty()) {
      boolean hover = overSaved(mx, my);
      WorksPanel.button(g,font,"Ends",105,5,33,18,true,false,hover);
    }

    if (monitoring) {
      map(g, mx - leftPos, my - topPos);
      if (desk.active()) desk.draw(g);
      else if (selectedTrain == null) trafficPanel(g);
      else renderTrain(g);
      g.pose().popPose();
      return;
    }
    String heading = menu.tips.isEmpty() ? "RAIL EXTENSION"
        : facility() ? route().job().label.toUpperCase(Locale.ROOT)
        : junction() ? "EXISTING TRACK"
        : route().spur() != 0 ? "16 main + " + Math.abs(route().spur()) + " spur"
        : route().crossover() ? "CROSSOVER" : tip().twin() ? "TWIN TRACK"
        : MineTrack.get().narrow() ? "NARROW GAUGE" : "STANDARD RAIL";
    if (menu.undoToken == 0 && !net.neoforged.fml.ModList.get().isLoaded("create")) {
      String shortTitle = menu.tips.isEmpty() ? "SURVEY" : junction() ? "TRACK"
          : tip().twin() ? "TWIN" : MineTrack.get().narrow() ? "NARROW" : "RAIL";
      center(g, font.width(heading) <= 60 ? heading : shortTitle, 274, 7, GOLD);
    }
    map(g, mx - leftPos, my - topPos);
    if (menu.tips.isEmpty()) {
      WorksPanel.icon(g,238,35,3);
      center(g, "No rail ends", 248, 61, GOLD);
      g.drawWordWrap(
          font,
          Component.literal(
              "Click track to build here. Drag to pan. Right-click for the bench. End for saved rail"
                  + " ends."),
          196,
          82,
          104,
          MUTED);
    } else {
      var r = route();
      var dest = r.destination();

      String dir = tip().direction().getName().toUpperCase(Locale.ROOT);
      center(g, dir + " " + (selected + 1) + "/" + menu.tips.size(), 248, 23, TEXT);
      String change = r.rise() == 0 ? "Flat" : (r.rise() > 0 ? "+" : "") + r.rise();
      String info = r.upgrade() ? r.side().getName() + " · " + (2 * r.reach() + 1) + " blocks"
          : junction() ? r.crossover() ? "Both directions" : "Turn " + r.branchDirection().getName() + " · " + Math.abs(r.spur())
          : "Y " + dest.getY() + "  (" + change + ")";
      center(g, info, 248, 118, junction() || r.rise() != 0 ? MINT : MUTED);
      WorksPanel.well(g,193,128,111,50);
      String[] labels = {"Iron", "Planks", MineTrack.get().narrow() ? "Track" : "Rails"};
      for (int i = 0; i < 3; i++) {
        int y = 129 + i * 16;
        var icon =
            new ItemStack(i == 0 ? Items.IRON_INGOT : i == 1 ? Items.OAK_PLANKS : railItem());
        g.renderItem(icon, 193, y);
        text(g, labels[i], 212, y + 4, TEXT);
        int owned = have(minecraft.player, i);
        String tally =
            minecraft.player.isCreative() ? "Free" : Math.min(999, owned) + "/" + r.cost(i);
        text(
            g,
            tally,
            303 - font.width(tally),
            y + 4,
            minecraft.player.isCreative() || owned >= r.cost(i) ? MINT : BAD);
      }
      boolean ok = tip().allowed(option);
      var problem = problem();
      String status = affordable(minecraft.player, r) ? "Ready to build" : "Need materials";
      if (!ok) {
        status = problem == null ? "Route blocked" : problem.reason().label;
        if (problem != null && problem.block() != null) {
          status = "Clear " + problem.block().getName().getString();
          if (font.width(status) > 110) status = font.plainSubstrByWidth(status, 101) + "…";
        }
      }
      center(g, status, 248, 179, ok ? allowed() ? MINT : GOLD : BAD);
      center(g, "X " + dest.getX() + "  Z " + dest.getZ(), 248, 213, MUTED);
    }
    g.pose().popPose();
  }
}
