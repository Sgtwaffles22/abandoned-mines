package terramines;

import static terramines.TrackPlanner.*;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The server holds both the quoted plan and the single-use undo journal. */
public final class PlanPackets {
  public enum Action { PREVIEW, BUILD, UNDO }

  public record Order(int menu, int revision, Action action, int token, Draft draft)
      implements CustomPacketPayload {
    static final Type<Order> TYPE = new Type<>(ResourceLocation.parse("terra_mines:plan_order"));
    static final StreamCodec<FriendlyByteBuf, Order> CODEC = StreamCodec.of((b, m) -> {
      b.writeVarInt(m.menu);
      b.writeVarInt(m.revision);
      b.writeEnum(m.action);
      b.writeVarInt(m.token);
      if (m.action != Action.PREVIEW) return;
      var d = m.draft;
      b.writeVarInt(d.index());
      b.writeEnum(d.mode());
      b.writeEnum(d.finish().style());
      b.writeEnum(d.finish().light());
      b.writeByte(d.finish().spacing());
      b.writeCollection(d.points(), (out, p) -> {
        out.writeInt(p.x());
        out.writeInt(p.z());
        out.writeByte(p.rise());
      });
    }, b -> {
      int id = b.readVarInt(), rev = b.readVarInt();
      var action = b.readEnum(Action.class);
      int token = b.readVarInt();
      return new Order(id, rev, action, token, action != Action.PREVIEW ? null :
          new Draft(b.readVarInt(), b.readEnum(Mode.class),
              new Finish(b.readEnum(Style.class), b.readEnum(Light.class), b.readUnsignedByte()),
              b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, POINTS),
                  in -> new Point(in.readInt(), in.readInt(), in.readByte()))));
    });
    public Type<Order> type() { return TYPE; }
  }

  public record Report(int menu, int revision, int token, int undo, String message, boolean failed,
                       boolean finished, List<BlockPos> diamonds, int glass, int bridges)
      implements CustomPacketPayload {
    static final Type<Report> TYPE = new Type<>(ResourceLocation.parse("terra_mines:plan_report"));
    static final StreamCodec<FriendlyByteBuf, Report> CODEC = StreamCodec.of((b, m) -> {
      b.writeVarInt(m.menu);
      b.writeVarInt(m.revision);
      b.writeVarInt(m.token);
      b.writeVarInt(m.undo);
      b.writeUtf(m.message, 256);
      b.writeBoolean(m.failed);
      b.writeBoolean(m.finished);
      b.writeCollection(m.diamonds, (out, pos) -> out.writeBlockPos(pos));
      b.writeVarInt(m.glass);
      b.writeVarInt(m.bridges);
    }, b -> new Report(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
        b.readUtf(256), b.readBoolean(), b.readBoolean(), b.readList(in -> in.readBlockPos()),
        b.readVarInt(), b.readVarInt()));
    public Type<Report> type() { return TYPE; }
  }

  // Moving the camera must not replace the original list of offers.
  public record Pan(int menu, int revision, BlockPos at) implements CustomPacketPayload {
    static final Type<Pan> TYPE = new Type<>(ResourceLocation.parse("terra_mines:plan_pan"));
    static final StreamCodec<FriendlyByteBuf, Pan> CODEC = StreamCodec.of((b, m) -> {
      b.writeVarInt(m.menu);
      b.writeVarInt(m.revision);
      b.writeBlockPos(m.at);
    }, b -> new Pan(b.readVarInt(), b.readVarInt(), b.readBlockPos()));
    public Type<Pan> type() { return TYPE; }
  }
  public record Chart(int menu, int revision, BlockPos at, byte[] cells) implements CustomPacketPayload {
    static final Type<Chart> TYPE = new Type<>(ResourceLocation.parse("terra_mines:plan_chart"));
    static final StreamCodec<FriendlyByteBuf, Chart> CODEC = StreamCodec.of((b, m) -> {
      b.writeVarInt(m.menu);
      b.writeVarInt(m.revision);
      b.writeBlockPos(m.at);
      b.writeBytes(m.cells);
    }, b -> {
      int id = b.readVarInt(), rev = b.readVarInt();
      var pos = b.readBlockPos();
      byte[] cells = new byte[SurveyMenu.SIZE * SurveyMenu.SIZE];
      b.readBytes(cells);
      return new Chart(id, rev, pos, cells);
    });
    public Type<Chart> type() { return TYPE; }
  }

  static void register(PayloadRegistrar r) {
    if (MineEquipment.AVAILABLE) CrawlerPackets.register(r);
    r.playToServer(Pan.TYPE, Pan.CODEC, (req, ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !(p.containerMenu instanceof SurveyMenu m)
          || m.containerId != req.menu || m.revision != req.revision || !m.stillValid(p)
          || req.at.getY() != m.center.getY() || req.at.distManhattan(m.center) > 720) return;
      var l = p.serverLevel();
      if (l.getGameTime() - m.lastChart < 4) return;
      m.lastChart = l.getGameTime();
      ctx.reply(new Chart(req.menu, req.revision, req.at, SurveyMenu.terrain(l, req.at, null)));
    });
    r.playToClient(Chart.TYPE, Chart.CODEC, (data, ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == data.menu
          && m.revision == data.revision) m.chart = data;
    });
    r.playToServer(Order.TYPE, Order.CODEC, (order, ctx) -> {
      if (ctx.player() instanceof ServerPlayer p && p.containerMenu instanceof SurveyMenu m
          && m.containerId == order.menu && m.stillValid(p)) m.plan(p, order);
    });
    r.playToClient(Report.TYPE, Report.CODEC, (report, ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == report.menu
          && m.revision == report.revision) {
        m.planReport = report;
        m.undoToken = report.undo;
      }
    });
  }
}
