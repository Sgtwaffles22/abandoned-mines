package terramines;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class StationPackets {
  private StationPackets() {}
  public static final int SIZE=17;
  public static final UUID NONE=new UUID(0,0);
  public enum Action { DISPATCH, READ, MAP, PAUSE, RESUME, RECALL, BIND, CLEAR, INPUT, OUTPUT, METER, SERVICE, AUTO, STRIPES, MINE }
  public enum Command { READ, AUTO, MANUAL, UP, DOWN, LIMIT, START, STOP }
  public record Request(BlockPos station,UUID id,Action action,FleetDispatch.Op operation,int slot,int revision,int plans) implements CustomPacketPayload {
    public Request(BlockPos station,UUID id,Action action) { this(station,id,action,FleetDispatch.Op.HOLD,0,0,0); }
    static final Type<Request> TYPE=new Type<>(ResourceLocation.parse("terra_mines:station_command"));
    static final StreamCodec<FriendlyByteBuf,Request> CODEC=StreamCodec.of((b,q)->{
      b.writeBlockPos(q.station); b.writeUUID(q.id); b.writeEnum(q.action);
      b.writeEnum(q.operation); b.writeByte(q.slot); b.writeInt(q.revision); b.writeInt(q.plans);
    },b->new Request(b.readBlockPos(),b.readUUID(),b.readEnum(Action.class),b.readEnum(FleetDispatch.Op.class),b.readByte(),b.readInt(),b.readInt()));
    public Type<Request> type() { return TYPE; }
  }
  public record Report(BlockPos station,List<CrawlerFleet.Unit> fleet,UUID selected,BlockPos dock,
                       UUID linked,boolean editable,MiningStation.Input input,MiningStation.Output output,
                       boolean progress,int[] cells,net.minecraft.nbt.CompoundTag service) implements CustomPacketPayload {
    static final Type<Report> TYPE=new Type<>(ResourceLocation.parse("terra_mines:station_status"));
    static final StreamCodec<FriendlyByteBuf,Report> CODEC=StreamCodec.of((b,r)->{
      b.writeBlockPos(r.station); b.writeByte(r.fleet.size());
      for(var u:r.fleet) u.write(b);
      b.writeUUID(r.selected); b.writeBlockPos(r.dock); b.writeUUID(r.linked);
      b.writeBoolean(r.editable); b.writeEnum(r.input); b.writeEnum(r.output);
      b.writeBoolean(r.progress); b.writeVarIntArray(r.cells); b.writeNbt(r.service);
    },b->{
      var pos=b.readBlockPos();
      int count=b.readUnsignedByte();
      if(count>64) throw new IllegalArgumentException("Invalid station fleet");
      List<CrawlerFleet.Unit> units=new ArrayList<>();
      while(count-->0) units.add(CrawlerFleet.Unit.read(b));
      return new Report(pos,List.copyOf(units),b.readUUID(),b.readBlockPos(),b.readUUID(),b.readBoolean(),
          b.readEnum(MiningStation.Input.class),b.readEnum(MiningStation.Output.class),b.readBoolean(),b.readVarIntArray(SIZE*SIZE),Objects.requireNonNull(b.readNbt()));
    });
    public Type<Report> type() { return TYPE; }
  }

  // Low byte is the terrain hit, bit eight marks the route. Ore block state occupies the upper bits.
  private static int[] map(ServerPlayer p,CrawlerMotor m) {
    int[] cells=new int[SIZE*SIZE];
    var origin=BlockPos.containing(m.position()).offset(-SIZE/2,0,-SIZE/2);
    var l=p.serverLevel();
    for(int i=0;i<cells.length;i++) {
      var at=origin.offset(i%SIZE,0,i/SIZE);
      var hit=CrawlerTerrain.column(l,p,at,5,m);
      cells[i]=hit.encode()&255;
      if(hit.cell()==CrawlerTerrain.Cell.ORE) cells[i]|=Block.getId(l.getBlockState(at.above(hit.y())))<<9;
    }
    if(!m.manual()) {
      var route=m.route();
      for(int i=0;i<=(route==null?m.plan().length():route.length);i++) {
        var pos=route==null?m.tip().relative(m.facing(),i):route.center[i];
        int x=pos.getX()-origin.getX(),z=pos.getZ()-origin.getZ();
        if(x>=0 && z>=0 && x<SIZE && z<SIZE) cells[x+z*SIZE]|=256;
      }
    }
    return cells;
  }

  private static final Map<ServerPlayer,Long> nextRead=new WeakHashMap<>(),nextAction=new WeakHashMap<>();
  static Report handle(ServerPlayer p,Request q) {
    var l=p.serverLevel();
    if(!p.isAlive() || p.isSpectator() || !p.mayBuild() || !q.station.closerToCenterThan(p.position(),6)
        || !SurveyMenu.loaded(l,q.station) || !(l.getBlockEntity(q.station) instanceof MiningStation.Console c)
        || !l.mayInteract(p,q.station)) return null;
    if(q.action==Action.MINE && (q.slot<0 || q.slot>=Command.values().length)) return null;
    boolean read=q.action==Action.READ || q.action==Action.MAP || (q.action==Action.MINE && q.slot==Command.READ.ordinal());
    var limit=read?nextRead:nextAction;
    long now=l.getGameTime();
    if(now<limit.getOrDefault(p,-1L) && q.action!=Action.PAUSE && !(q.action==Action.DISPATCH && (q.operation==FleetDispatch.Op.HOLD || q.operation==FleetDispatch.Op.STOP))) return null;
    limit.put(p,now+(limit==nextRead?8:2));
    var fleet=c.dispatch.fleet(p);
    var motor=fleet.stream().filter(m->m.machine().equals(q.id)).findFirst().orElse(null);
    if(q.action==Action.DISPATCH) c.dispatch.order(p,motor,q.operation,q.slot,q.revision,q.plans);
    if(q.action==Action.CLEAR && c.editable(p)) c.bind(p,null);
    if(motor!=null) {
      if(q.action==Action.PAUSE || q.action==Action.RESUME || q.action==Action.RECALL)
        motor.control(p,CrawlerPackets.Action.valueOf(q.action.name()));
      else if(q.action==Action.SERVICE) motor.service().start(true);
      else if(q.action==Action.AUTO) motor.service().toggleAuto();
      else if(q.action==Action.STRIPES) motor.service().changeStripes();
      else if(c.editable(p)) {
        if(q.action==Action.BIND) c.bind(p,motor);
        else if(q.id.equals(c.machine)) {
          switch(q.action) {
            case INPUT -> { var all=MiningStation.Input.values(); c.input=all[(c.input.ordinal()+1)%all.length]; c.changed(); }
            case OUTPUT -> { var all=MiningStation.Output.values(); c.output=all[(c.output.ordinal()+1)%all.length]; c.changed(); }
            case METER -> { c.progress=!c.progress; c.changed(); }
            default -> {}
          }
        }
      }
    }
    if(motor==null && !fleet.isEmpty()) motor=fleet.stream().filter(m->m.machine().equals(c.machine)).findFirst().orElse(fleet.getFirst());
    var details=motor==null?new net.minecraft.nbt.CompoundTag():motor.service().summary();
    c.dispatch.report(details,p,motor,fleet);
    if(q.action==Action.MINE) details.put("Ops",c.ops.report(p,q,fleet));
    return new Report(q.station,fleet.stream().map(CrawlerFleet.Unit::of).toList(),motor==null?NONE:motor.machine(),
        motor==null?BlockPos.ZERO:motor.getBlockPos(),c.machine==null?NONE:c.machine,c.editable(p),
        c.input,c.output,c.progress,q.action==Action.MAP && motor!=null?map(p,motor):new int[0],
        details);
  }

  static void register(PayloadRegistrar r) {
    r.playToServer(Request.TYPE,Request.CODEC,(q,ctx)->{
      if(ctx.player() instanceof ServerPlayer p) {
        var response=handle(p,q);
        if(response!=null) ctx.reply(response);
      }
    });
    r.playToClient(Report.TYPE,Report.CODEC,(rpt,ctx)->terramines.client.StationScreen.receive(rpt));
  }
}
