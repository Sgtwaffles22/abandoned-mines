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

/** Workbench infrastructure and itinerary messages. No optional mod types on the wire. */
public final class LineMenu {
  private LineMenu() {}
  public static final int MAX_STOPS = 8, MAX_SAVED = 16;
  public enum Action { LIST, TURN, RENAME, CALL, PREVIEW, SAVE, RUN, DELETE }
  public record Station(UUID id, String name, BlockPos rail, String kind, String train,
                        String cargo, int items, int used, int slots, int fill) {}
  public record Switch(BlockPos at, int exits, int selected, boolean locked, boolean physical,
                       List<BlockPos> highlight) {}
  public record Route(String name, boolean loop, List<UUID> stops) {
    public Route { stops = List.copyOf(stops); }
    static Route read(FriendlyByteBuf b) {
      return new Route(b.readUtf(40), b.readBoolean(),
          b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_STOPS), buf -> buf.readUUID()));
    }
    void write(FriendlyByteBuf b) {
      b.writeUtf(name, 40);
      b.writeBoolean(loop);
      b.writeCollection(stops, (buf, id) -> buf.writeUUID(id));
    }
  }

  public record Request(int menu, int revision, Action action, UUID target, BlockPos at,
                        int exit, Route route) implements CustomPacketPayload {
    static final Type<Request> TYPE = new Type<>(ResourceLocation.parse("descent_mines:line_order"));
    static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((b, p) -> {
      b.writeVarInt(p.menu);
      b.writeVarInt(p.revision);
      b.writeEnum(p.action);
      b.writeUUID(p.target);
      b.writeBlockPos(p.at);
      b.writeByte(p.exit);
      p.route.write(b);
    }, b -> new Request(b.readVarInt(), b.readVarInt(), b.readEnum(Action.class),
        b.readUUID(), b.readBlockPos(), b.readByte(), Route.read(b)));
    public Type<Request> type() { return TYPE; }
  }

  public record Page(int menu, int revision, Action action, List<Station> stations,
                     List<Switch> switches, List<Route> saved, BitSet path,
                     int length, String message) implements CustomPacketPayload {
    static final Type<Page> TYPE = new Type<>(ResourceLocation.parse("descent_mines:line_view"));
    static final StreamCodec<FriendlyByteBuf, Page> CODEC = StreamCodec.of((b, p) -> {
      b.writeVarInt(p.menu);
      b.writeVarInt(p.revision);
      b.writeEnum(p.action);
      b.writeCollection(p.stations, (out, s) -> {
        out.writeUUID(s.id);
        out.writeUtf(s.name, 128);
        out.writeBlockPos(s.rail);
        out.writeUtf(s.kind, 16);
        out.writeUtf(s.train, 80);
        out.writeUtf(s.cargo, 64);
        out.writeVarInt(s.items);
        out.writeVarInt(s.used);
        out.writeVarInt(s.slots);
        out.writeByte(s.fill);
      });
      b.writeCollection(p.switches, (out, s) -> {
        out.writeBlockPos(s.at);
        out.writeByte(s.exits);
        out.writeByte(s.selected);
        out.writeBoolean(s.locked);
        out.writeBoolean(s.physical);
        out.writeCollection(s.highlight, (buf, at) -> buf.writeBlockPos(at));
      });
      b.writeCollection(p.saved, (out, r) -> r.write(out));
      b.writeByteArray(p.path.toByteArray());
      b.writeVarInt(p.length);
      b.writeUtf(p.message, 128);
    }, b -> new Page(b.readVarInt(), b.readVarInt(), b.readEnum(Action.class),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 128), in ->
            new Station(in.readUUID(), in.readUtf(128), in.readBlockPos(), in.readUtf(16),
                in.readUtf(80), in.readUtf(64), in.readVarInt(), in.readVarInt(), in.readVarInt(),
                in.readUnsignedByte())),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 256), in ->
            new Switch(in.readBlockPos(), in.readByte(), in.readByte(), in.readBoolean(), in.readBoolean(),
                in.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 16), buf -> buf.readBlockPos()))),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_SAVED), Route::read),
        BitSet.valueOf(b.readByteArray((RailTraffic.CELLS + 7) / 8)), b.readVarInt(), b.readUtf(128)));
    public Type<Page> type() { return TYPE; }
  }

  static void register(PayloadRegistrar r) {
    r.playToServer(Request.TYPE, Request.CODEC, (req, ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !(p.containerMenu instanceof SurveyMenu m)
          || m.containerId != req.menu || m.revision != req.revision || !m.stillValid(p)
          || !MineTrack.get().narrow()) return;
      long now = p.serverLevel().getGameTime();
      if (req.action == Action.LIST) {
        if (now - m.lastNetwork < 5) return;
        m.lastNetwork = now;
      } else {
        if (now - m.lastOrder < 2) return;
        m.lastOrder = now;
      }
      m.network = RailDesk.handle(p, m, req);
      PacketDistributor.sendToPlayer(p, m.network);
    });
    r.playToClient(Page.TYPE, Page.CODEC, (msg, ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == msg.menu
          && m.revision == msg.revision) m.network = msg;
    });
  }
}
