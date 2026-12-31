package descentmines;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Navigation never authorizes a build. Offers refer to a specific server snapshot. */
public final class SurveyPackets {
  public record Request(int menu, int revision, int x, int y, int z, int action)
      implements CustomPacketPayload {
    static final Type<Request> TYPE =
        new Type<>(ResourceLocation.parse("descent_mines:survey_request"));
    static final StreamCodec<FriendlyByteBuf, Request> CODEC =
        StreamCodec.of(
            (b, p) -> {
              b.writeVarInt(p.menu);
              b.writeVarInt(p.revision);
              b.writeInt(p.x);
              b.writeInt(p.y);
              b.writeInt(p.z);
              b.writeInt(p.action);
            },
            b ->
                new Request(b.readVarInt(), b.readVarInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt()));

    public Type<Request> type() {
      return TYPE;
    }
  }

  record Page(int menu, int revision, SurveyMenu.Snapshot survey, String message, boolean failed)
      implements CustomPacketPayload {
    static final Type<Page> TYPE = new Type<>(ResourceLocation.parse("descent_mines:survey_page"));
    static final StreamCodec<FriendlyByteBuf, Page> CODEC =
        StreamCodec.of(
            (b, p) -> {
              b.writeVarInt(p.menu);
              b.writeVarInt(p.revision);
              p.survey.write(b);
              b.writeUtf(p.message, 256);
              b.writeBoolean(p.failed);
            },
            b -> new Page(b.readVarInt(), b.readVarInt(), SurveyMenu.Snapshot.read(b),
                b.readUtf(256), b.readBoolean()));

    public Type<Page> type() {
      return TYPE;
    }
  }

  static void register(RegisterPayloadHandlersEvent event) {
    var r = event.registrar("12");
    PlanPackets.register(r);
    HaulMenu.register(r);
    RailTraffic.register(r);
    DispatchMenu.register(r);
    LineMenu.register(r);
    MiningMenu.register(r);
    r.playToServer(
        Request.TYPE,
        Request.CODEC,
        (msg, ctx) -> {
          if (ctx.player() instanceof ServerPlayer p
              && p.containerMenu instanceof SurveyMenu m
              && m.containerId == msg.menu
              && m.stillValid(p)) m.request(p, msg);
        });
    r.playToClient(
        Page.TYPE,
        Page.CODEC,
        (msg, ctx) -> {
          if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == msg.menu) {
            m.apply(msg.revision, msg.survey);
            m.message = msg.message;
            m.failed = msg.failed;
          }
        });
  }
}
