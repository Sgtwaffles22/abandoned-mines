package terramines;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class CrawlerPackets {
  public enum Action { SURVEY, START, PAUSE, RESUME, RECALL, STEP, LIGHTS, RAM_LOW, RAM_LEVEL, RAM_HIGH, RETRACT, WINCH, SCAN,
    TRACK, FRAMES, OUTPUT, REFUND, REMOVE_TRACK, REMOVE_FRAME, REMOVE_CARGO, REMOVE_BIT, REMOVE_REEL, REMOVE_VEIN, REMOVE_SILK, REMOVE_FORTUNE, REMOVE_CRUSHER, POWER_MODE, EJECT_BATTERY, COLLECT }

  private static void writePlan(FriendlyByteBuf b,CrawlerPlan p) {
    b.writeByte(p.length()); b.writeByte(p.rise());
    b.writeBoolean(p.twin()); b.writeBoolean(p.cycle()); b.writeBoolean(p.paired());
    b.writeByte(p.height()); b.writeByte(p.bias()); b.writeBoolean(p.prep());
  }
  private static CrawlerPlan readPlan(FriendlyByteBuf b) {
    return new CrawlerPlan(b.readByte(),b.readByte(),b.readBoolean(),b.readBoolean(),b.readBoolean(),
        b.readByte(),b.readByte(),b.readBoolean());
  }

  public record Terrain(UUID machine,CrawlerPlan plan,byte[] cells,int[] ores) implements CustomPacketPayload {
    static final Type<Terrain> TYPE = new Type<>(ResourceLocation.parse("terra_mines:xl8_terrain"));
    static final StreamCodec<FriendlyByteBuf,Terrain> CODEC = StreamCodec.of((b,x) -> {
      b.writeUUID(x.machine); writePlan(b,x.plan); b.writeByteArray(x.cells); b.writeVarIntArray(x.ores);
    }, b -> new Terrain(b.readUUID(),readPlan(b),b.readByteArray(64*9),b.readVarIntArray(64*9)));
    public Type<Terrain> type() { return TYPE; }
  }

  public record Command(InteractionHand hand, UUID machine, Action action, CrawlerPlan plan) implements CustomPacketPayload {
    public Command(InteractionHand hand,UUID machine,Action action) { this(hand,machine,action,CrawlerPlan.DEFAULT); }
    static final Type<Command> TYPE = new Type<>(ResourceLocation.parse("terra_mines:xl8_control"));
    static final StreamCodec<FriendlyByteBuf,Command> CODEC = StreamCodec.of((b,x) -> {
      b.writeEnum(x.hand); b.writeUUID(x.machine); b.writeEnum(x.action);
      writePlan(b,x.plan);
    }, b -> new Command(b.readEnum(InteractionHand.class),b.readUUID(),b.readEnum(Action.class),readPlan(b)));
    public Type<Command> type() { return TYPE; }
  }

  public record Steering(InteractionHand hand,UUID machine,int throttle,int turn,boolean cutter,int gear)
      implements CustomPacketPayload {
    static final Type<Steering> TYPE = new Type<>(ResourceLocation.parse("terra_mines:xl8_steer"));
    static final StreamCodec<FriendlyByteBuf,Steering> CODEC = StreamCodec.of((b,x) -> {
      b.writeEnum(x.hand); b.writeUUID(x.machine); b.writeByte(x.throttle); b.writeByte(x.turn); b.writeBoolean(x.cutter); b.writeByte(x.gear);
    }, b -> new Steering(b.readEnum(InteractionHand.class),b.readUUID(),b.readByte(),b.readByte(),b.readBoolean(),b.readByte()));
    public Type<Steering> type() { return TYPE; }
  }

  public record Preview(int menu, int revision, int tip) implements CustomPacketPayload {
    static final Type<Preview> TYPE = new Type<>(ResourceLocation.parse("terra_mines:xl8_preview"));
    static final StreamCodec<FriendlyByteBuf,Preview> CODEC = StreamCodec.of((b,x) -> {
      b.writeVarInt(x.menu); b.writeVarInt(x.revision); b.writeVarInt(x.tip);
    }, b -> new Preview(b.readVarInt(),b.readVarInt(),b.readVarInt()));
    public Type<Preview> type() { return TYPE; }
  }

  record Result(int menu, int revision, String message) implements CustomPacketPayload {
    static final Type<Result> TYPE = new Type<>(ResourceLocation.parse("terra_mines:xl8_result"));
    static final StreamCodec<FriendlyByteBuf,Result> CODEC = StreamCodec.of((b,x) -> {
      b.writeVarInt(x.menu); b.writeVarInt(x.revision); b.writeUtf(x.message,512);
    }, b -> new Result(b.readVarInt(),b.readVarInt(),b.readUtf(512)));
    public Type<Result> type() { return TYPE; }
  }

  static String survey(ServerPlayer p, SurveyMenu.Tip tip) {
    if (tip.existing()) return "Choose a track end";
    var l = p.serverLevel();
    var cut = new CrawlerCut(tip.pos(),tip.direction());
    String setup = "Dock " + cut.dock.toShortString() + " facing " + cut.forward.getName();
    if (!SurveyMenu.loaded(l,cut.dock)) return setup + ". Move closer to load it.";
    if (!(l.getBlockEntity(cut.dock) instanceof CrawlerMotor be) || be.facing() != cut.forward)
      return setup + ". Input on " + cut.forward.getClockWise().getName() + " side.";
    var problem = be.preview(p,tip.twin());
    if (!problem.isEmpty()) return problem;
    return be.phase() == CrawlerMotor.Phase.EMPTY ? "Clear berth. Install XL8 at " + cut.dock.toShortString()
        : be.status() + (tip.twin()?" | Select Twin on remote":" | Start at dock or by remote");
  }

  public record Trace(InteractionHand hand,UUID machine,byte[] spec,boolean start) implements CustomPacketPayload {
    static final Type<Trace> TYPE=new Type<>(ResourceLocation.parse("terra_mines:xl8_trace"));
    static final StreamCodec<FriendlyByteBuf,Trace> CODEC=StreamCodec.of((b,x)->{
      b.writeEnum(x.hand); b.writeUUID(x.machine); b.writeByteArray(x.spec); b.writeBoolean(x.start);
    },b->new Trace(b.readEnum(InteractionHand.class),b.readUUID(),b.readByteArray(31),b.readBoolean()));
    public Type<Trace> type() { return TYPE; }
  }
  public record Quote(UUID machine,byte[] spec,int[] bill,byte[] flags,int[] ores,int[] side,String error,boolean running) implements CustomPacketPayload {
    static final Type<Quote> TYPE=new Type<>(ResourceLocation.parse("terra_mines:xl8_quote"));
    static final StreamCodec<FriendlyByteBuf,Quote> CODEC=StreamCodec.of((b,x)->{
      b.writeUUID(x.machine); b.writeByteArray(x.spec); b.writeVarIntArray(x.bill);
      b.writeByteArray(x.flags); b.writeVarIntArray(x.ores); b.writeVarIntArray(x.side); b.writeUtf(x.error,512); b.writeBoolean(x.running);
    },b->new Quote(b.readUUID(),b.readByteArray(31),b.readVarIntArray(8),b.readByteArray(129),b.readVarIntArray(2*OreSurvey.MAX_HITS),b.readVarIntArray(64),b.readUtf(512),b.readBoolean()));
    public Type<Quote> type() { return TYPE; }
  }

  public record Order(InteractionHand hand,UUID machine,CrawlerJobs.Action action,int index,int revision,
                      byte[] spec,net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b) implements CustomPacketPayload {
    static final Type<Order> TYPE=new Type<>(ResourceLocation.parse("terra_mines:xl8_order"));
    static final StreamCodec<FriendlyByteBuf,Order> CODEC=StreamCodec.of((buf,q)->{
      buf.writeEnum(q.hand); buf.writeUUID(q.machine); buf.writeEnum(q.action); buf.writeByte(q.index);
      buf.writeInt(q.revision); buf.writeByteArray(q.spec); buf.writeBlockPos(q.a); buf.writeBlockPos(q.b);
    },buf->new Order(buf.readEnum(InteractionHand.class),buf.readUUID(),buf.readEnum(CrawlerJobs.Action.class),
        buf.readByte(),buf.readInt(),buf.readByteArray(31),buf.readBlockPos(),buf.readBlockPos()));
    public Type<Order> type() { return TYPE; }
  }
  public record Notice(UUID machine,String message) implements CustomPacketPayload {
    static final Type<Notice> TYPE=new Type<>(ResourceLocation.parse("terra_mines:xl8_notice"));
    static final StreamCodec<FriendlyByteBuf,Notice> CODEC=StreamCodec.of((buf,q)->{
      buf.writeUUID(q.machine); buf.writeUtf(q.message,512);
    },buf->new Notice(buf.readUUID(),buf.readUtf(512)));
    public Type<Notice> type() { return TYPE; }
  }
  public record ChartReply(UUID machine,GeologicalStation.Chart chart) implements CustomPacketPayload {
    static final Type<ChartReply> TYPE=new Type<>(ResourceLocation.parse("terra_mines:xl8_geology"));
    static final StreamCodec<FriendlyByteBuf,ChartReply> CODEC=StreamCodec.of((b,q)->{
      b.writeUUID(q.machine); b.writeBlockPos(q.chart.center()); b.writeByteArray(q.chart.data());
    },b->new ChartReply(b.readUUID(),new GeologicalStation.Chart(b.readBlockPos(),b.readByteArray(GeologicalStation.VOLUME))));
    public Type<ChartReply> type() { return TYPE; }
  }
  static void register(PayloadRegistrar r) {
    r.versioned("28").playToClient(ChartReply.TYPE,ChartReply.CODEC,(q,ctx)->terramines.client.RouteScreen.chart(q));
    r.versioned("28").playToClient(Notice.TYPE,Notice.CODEC,(q,ctx)->terramines.client.RouteScreen.notice(q));
    r.versioned("28").playToServer(Order.TYPE,Order.CODEC,(q,ctx)->{
      if(!(ctx.player() instanceof ServerPlayer p)) return;
      var be=CrawlerRemote.find(p,p.getItemInHand(q.hand));
      if(be==null || !be.machine().equals(q.machine) || !be.allowed(p)) return;
      var jobs=be.jobs();
      long now=p.serverLevel().getGameTime();
      if(now<jobs.nextOrder && q.action!=CrawlerJobs.Action.HOLD) {
        ctx.reply(new Notice(q.machine,"Retry shortly")); return;
      }
      jobs.nextOrder=now+3;
      var error=jobs.order(p,q.action,q.index,q.revision,q.spec,q.a,q.b);
      if(!error.isEmpty()) ctx.reply(new Notice(q.machine,error));
    });
    CrawlerFleet.register(r.versioned("28"));
    StationPackets.register(r.versioned("28"));
    r.versioned("28").playToClient(Quote.TYPE,Quote.CODEC,(q,ctx)->terramines.client.RouteScreen.receive(q));
    r.versioned("28").playToServer(Trace.TYPE,Trace.CODEC,(q,ctx)->{
      if(!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
      var be=CrawlerRemote.find(p,p.getItemInHand(q.hand));
      if(be==null || !be.machine().equals(q.machine)) return;
      int[] bill=new int[CrawlerRack.Supply.values().length];
      byte[] flags=new byte[129];
      int[] ores=new int[0],side=new int[0];
      String problem;
      long now=p.serverLevel().getGameTime();
      if(!be.allowed(p)) problem="Owner only";
      else if(!be.ready()) problem="Park the crawler first";
      else if(!q.start && now<be.nextSurvey) problem="Refreshing";
      else if(q.start && p.getCooldowns().isOnCooldown(CrawlerDock.REMOTE.get())) problem="Retry shortly";
      else {
        be.nextSurvey=now+5;
        try {
          var route=new CrawlerRoute(be.tip(),be.facing(),be.pairedRails(),CrawlerRoute.Spec.decode(q.spec));
          if(q.start) {
            p.getCooldowns().addCooldown(CrawlerDock.REMOTE.get(),5);
            problem=be.dispatch(p,route);
          } else {
            problem=RouteWorks.survey(be,route,p,bill,flags);
            ores=route.readings;
            side=route.sideFootprint();
          }
        } catch(IllegalArgumentException ex) { problem="Invalid XL8 route"; }
      }
      ctx.reply(new Quote(q.machine,q.spec,bill,flags,ores,side,problem,q.start && problem.isEmpty()));
    });
    r.versioned("28").playToServer(Steering.TYPE,Steering.CODEC,(cmd,ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
      var be=CrawlerRemote.find(p,p.getItemInHand(cmd.hand));
      if (be!=null && be.machine().equals(cmd.machine)) be.steer(p,cmd.hand,cmd.throttle,cmd.turn,cmd.cutter,cmd.gear);
    });
    r.versioned("28").playToServer(Command.TYPE,Command.CODEC,(cmd,ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
      var be = CrawlerRemote.find(p,p.getItemInHand(cmd.hand));
      if (be == null || !be.machine().equals(cmd.machine) || !be.allowed(p)) return;
      if(cmd.action==Action.SURVEY) {
        long now=p.serverLevel().getGameTime();
        if(now<be.nextChart) return;
        be.nextChart=now+10;
        if(be.chart==null) ctx.reply(new Notice(cmd.machine,"Use the remote on a powered Geological Station"));
        else ctx.reply(new ChartReply(cmd.machine,be.chart));
        return;
      }
      if (cmd.action==Action.SCAN) {
        long now=p.serverLevel().getGameTime();
        if (cmd.plan.length()>be.cutRange() || now<be.nextSurvey || be.manual() || !cmd.plan.area() || !be.ready() && !be.plan().equals(cmd.plan)) return;
        be.nextSurvey=now+5;
        int[] ores=new int[cmd.plan.length()*cmd.plan.width()];
        ctx.reply(new Terrain(cmd.machine,cmd.plan,CrawlerTerrain.survey(p,be,cmd.plan,ores),ores));
        return;
      }
      if (cmd.action != Action.PAUSE && p.getCooldowns().isOnCooldown(CrawlerDock.REMOTE.get())) return;
      p.getCooldowns().addCooldown(CrawlerDock.REMOTE.get(),4);
      be.control(p,cmd.action,cmd.plan);
    });
    r.versioned("28").playToClient(Terrain.TYPE,Terrain.CODEC,(q,ctx) ->
        terramines.client.CrawlerView.receive(q));
    r.playToServer(Preview.TYPE,Preview.CODEC,(q,ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !(p.containerMenu instanceof SurveyMenu m)
          || m.containerId != q.menu || m.revision != q.revision || !m.stillValid(p)
          || q.tip < 0 || q.tip >= m.tips.size() || p.level().getGameTime() - m.lastCrawler < 4) return;
      m.lastCrawler = p.level().getGameTime();
      ctx.reply(new Result(q.menu,q.revision,survey(p,m.tips.get(q.tip))));
    });
    r.playToClient(Result.TYPE,Result.CODEC,(q,ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == q.menu && m.revision == q.revision)
        m.crawlerStatus = q.message;
    });
  }
}
