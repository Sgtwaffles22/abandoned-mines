package terramines;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Only the server resolves a live machine. A bench never accepts a dock position from the client. */
public final class CrawlerFleet {
  public enum Action { LIST, PAUSE, RESUME, RECALL }
  public record Order(int menu,UUID id,Action action) implements CustomPacketPayload {
    static final Type<Order> TYPE=new Type<>(ResourceLocation.parse("terra_mines:fleet_order"));
    static final StreamCodec<FriendlyByteBuf,Order> CODEC=StreamCodec.of((b,o)->{
      b.writeVarInt(o.menu); b.writeUUID(o.id); b.writeEnum(o.action);
    },b->new Order(b.readVarInt(),b.readUUID(),b.readEnum(Action.class)));
    public Type<Order> type() { return TYPE; }
  }
  public record Unit(UUID id,BlockPos pos,String job,String state,String note,boolean running,boolean paused,
                     int done,int total,int cargo,int slots,int items,int mined,int produced,long ticks) {
    static Unit of(CrawlerMotor m) {
      var r=m.route();
      String job=r!=null?r.spec.pattern().label+(r.spec.layers()>1?" "+(r.layer+1)+"/"+r.spec.layers():"")
          :m.manual()?"Manual":m.ready()?"Docked":m.plan().stage(m.pass());
      return new Unit(m.machine(),BlockPos.containing(m.position()),job,
          m.paused()?"Paused":m.building()?"Fitting":m.phase().name().toLowerCase(Locale.ROOT),
          m.reason(),!m.ready(),m.paused(),m.metres,m.total,m.occupied(),m.slots(),m.items(),m.mined,m.produced,m.runTicks);
    }
    void write(FriendlyByteBuf b) {
      b.writeUUID(id); b.writeBlockPos(pos); b.writeUtf(job,64); b.writeUtf(state,64); b.writeUtf(note,512);
      b.writeBoolean(running); b.writeBoolean(paused);
      b.writeVarInt(done); b.writeVarInt(total); b.writeVarInt(cargo); b.writeVarInt(slots); b.writeVarInt(items);
      b.writeVarInt(mined); b.writeVarInt(produced); b.writeVarLong(ticks);
    }
    static Unit read(FriendlyByteBuf b) {
      return new Unit(b.readUUID(),b.readBlockPos(),b.readUtf(64),b.readUtf(64),b.readUtf(512),b.readBoolean(),b.readBoolean(),
          b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarLong());
    }
  }
  public record Report(int menu,List<Unit> units) implements CustomPacketPayload {
    static final Type<Report> TYPE=new Type<>(ResourceLocation.parse("terra_mines:fleet_report"));
    static final StreamCodec<FriendlyByteBuf,Report> CODEC=StreamCodec.of((b,r)->{
      b.writeVarInt(r.menu); b.writeByte(r.units.size());
      for(var unit:r.units) unit.write(b);
    },b->{
      int menu=b.readVarInt(),count=b.readUnsignedByte();
      if(count>64) throw new IllegalArgumentException("Invalid fleet size");
      var units=new ArrayList<Unit>();
      while(count-->0) units.add(Unit.read(b));
      return new Report(menu,List.copyOf(units));
    });
    public Type<Report> type() { return TYPE; }
  }
  static void register(PayloadRegistrar r) {
    r.playToServer(Order.TYPE,Order.CODEC,(o,ctx)->{
      if(!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || !(p.containerMenu instanceof SurveyMenu m)
          || m.containerId!=o.menu || !m.stillValid(p)) return;
      long now=p.serverLevel().getGameTime();
      if(o.action==Action.LIST) {
        if(now<m.nextFleet) return;
        m.nextFleet=now+8;
      } else {
        if(now<m.nextFleetAction) return;
        m.nextFleetAction=now+3;
      }
      var fleet=CrawlerDock.fleet(p);
      if(o.action!=Action.LIST) for(var motor:fleet) {
        if(!motor.machine().equals(o.id) || motor.ready()) continue;
        motor.control(p,CrawlerPackets.Action.valueOf(o.action.name()));
        break;
      }
      ctx.reply(new Report(o.menu,fleet.stream().map(Unit::of).toList()));
    });
    r.playToClient(Report.TYPE,Report.CODEC,(report,ctx)->{
      if(ctx.player().containerMenu instanceof SurveyMenu m && m.containerId==report.menu) m.fleet=report;
    });
  }
}
