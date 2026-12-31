package descentmines;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Train identity and survey revision travel together. Never address a moving train by list index. */
public final class DispatchMenu {
  private DispatchMenu() {}
  public enum Action { INSPECT, RENAME, SEND, PAUSE, RESUME, STOP }
  public enum Mode { VIEW, IDLE, HAUL, TRIP, EXTERNAL }
  public record Stop(UUID id, String name, BlockPos rail) {}
  public record Request(int menu, int revision, UUID train, Action action, UUID station, String name)
      implements CustomPacketPayload {
    static final Type<Request> TYPE = new Type<>(ResourceLocation.parse("descent_mines:dispatch"));
    static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((b, p) -> {
      b.writeVarInt(p.menu);
      b.writeVarInt(p.revision);
      b.writeUUID(p.train);
      b.writeEnum(p.action);
      b.writeUUID(p.station);
      b.writeUtf(p.name, 48);
    }, b -> new Request(b.readVarInt(), b.readVarInt(), b.readUUID(), b.readEnum(Action.class),
        b.readUUID(), b.readUtf(48)));
    public Type<Request> type() { return TYPE; }
  }

  public record Report(int menu, int revision, UUID train, Mode mode, boolean paused,
      String status, String destination, int items, int used, int slots, String cargo,
      List<Stop> stops, String message) implements CustomPacketPayload {
    static final Type<Report> TYPE = new Type<>(ResourceLocation.parse("descent_mines:dispatch_report"));
    static final StreamCodec<FriendlyByteBuf, Report> CODEC = StreamCodec.of((b, p) -> {
      b.writeVarInt(p.menu);
      b.writeVarInt(p.revision);
      b.writeUUID(p.train);
      b.writeEnum(p.mode);
      b.writeBoolean(p.paused);
      b.writeUtf(p.status, 64);
      b.writeUtf(p.destination, 128);
      b.writeVarInt(p.items);
      b.writeVarInt(p.used);
      b.writeVarInt(p.slots);
      b.writeUtf(p.cargo, 64);
      b.writeCollection(p.stops, (out, stop) -> {
        out.writeUUID(stop.id);
        out.writeUtf(stop.name, 128);
        out.writeBlockPos(stop.rail);
      });
      b.writeUtf(p.message, 128);
    }, b -> new Report(b.readVarInt(), b.readVarInt(), b.readUUID(), b.readEnum(Mode.class),
        b.readBoolean(), b.readUtf(64), b.readUtf(128), b.readVarInt(), b.readVarInt(),
        b.readVarInt(), b.readUtf(64),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 64),
            in -> new Stop(in.readUUID(), in.readUtf(128), in.readBlockPos())), b.readUtf(128)));
    public Type<Report> type() { return TYPE; }
    public boolean managed() { return mode == Mode.HAUL || mode == Mode.TRIP; }
  }

  static void register(PayloadRegistrar r) {
    r.playToServer(Request.TYPE, Request.CODEC, (req, ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !(p.containerMenu instanceof SurveyMenu m)
          || m.containerId != req.menu || m.revision != req.revision || !m.stillValid(p)
          || !MineTrack.get().narrow() || m.traffic == null
          || m.traffic.trains().stream().noneMatch(t -> t.id().equals(req.train))) return;
      long now = p.serverLevel().getGameTime();
      if (req.action == Action.INSPECT) {
        if (now == m.lastInspection) return;
        m.lastInspection = now;
      } else {
        if (now == m.lastDispatch) return;
        m.lastDispatch = now;
      }
      m.report = PonyDispatch.handle(p, m, req);
      PacketDistributor.sendToPlayer(p, m.report);
    });
    r.playToClient(Report.TYPE, Report.CODEC, (msg, ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == msg.menu
          && m.revision == msg.revision) m.report = msg;
    });
  }
}
