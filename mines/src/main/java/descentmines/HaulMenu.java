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

/** An on-demand railway listing. Map pans never scan trains or stations. */
public final class HaulMenu {
  private HaulMenu() {}
  public static final UUID NONE = new UUID(0, 0);
  public enum Action { LIST, START, STOP, UPGRADE }

  public record Choice(UUID id, String name, BlockPos pos, boolean upgrade) {
    static Choice read(FriendlyByteBuf b) {
      return new Choice(b.readUUID(), b.readUtf(128), b.readBlockPos(), b.readBoolean());
    }
    void write(FriendlyByteBuf b) {
      b.writeUUID(id);
      b.writeUtf(name, 128);
      b.writeBlockPos(pos);
      b.writeBoolean(upgrade);
    }
  }

  public record Request(int menu, Action action, UUID train, UUID load, UUID unload, boolean full)
      implements CustomPacketPayload {
    static final Type<Request> TYPE = new Type<>(ResourceLocation.parse("descent_mines:haul_request"));
    static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((b, r) -> {
      b.writeVarInt(r.menu);
      b.writeEnum(r.action);
      b.writeUUID(r.train);
      b.writeUUID(r.load);
      b.writeUUID(r.unload);
      b.writeBoolean(r.full);
    }, b -> new Request(b.readVarInt(), b.readEnum(Action.class), b.readUUID(),
        b.readUUID(), b.readUUID(), b.readBoolean()));
    public Type<Request> type() { return TYPE; }
  }

  public record Page(int menu, List<Choice> trains, List<Choice> loads, List<Choice> unloads,
                     UUID train, UUID load, UUID unload, boolean active, boolean full, String status)
      implements CustomPacketPayload {
    static final Type<Page> TYPE = new Type<>(ResourceLocation.parse("descent_mines:haul_page"));
    static final StreamCodec<FriendlyByteBuf, Page> CODEC = StreamCodec.of((b, p) -> {
      b.writeVarInt(p.menu);
      for (var list : List.of(p.trains, p.loads, p.unloads))
        b.writeCollection(list, (buf, choice) -> choice.write(buf));
      b.writeUUID(p.train);
      b.writeUUID(p.load);
      b.writeUUID(p.unload);
      b.writeBoolean(p.active);
      b.writeBoolean(p.full);
      b.writeUtf(p.status, 256);
    }, b -> new Page(b.readVarInt(), b.readList(Choice::read), b.readList(Choice::read),
        b.readList(Choice::read), b.readUUID(), b.readUUID(), b.readUUID(), b.readBoolean(),
        b.readBoolean(), b.readUtf(256)));
    public Type<Page> type() { return TYPE; }
  }

  static void register(PayloadRegistrar r) {
    r.playToServer(Request.TYPE, Request.CODEC, (msg, ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !(p.containerMenu instanceof SurveyMenu m)
          || m.containerId != msg.menu || !m.stillValid(p) || !MineTrack.get().narrow()) return;
      long now = p.serverLevel().getGameTime();
      if (now == m.lastHaul) return;
      m.lastHaul = now;
      m.haul = OreHaul.handle(p, m, msg);
      PacketDistributor.sendToPlayer(p, m.haul);
    });
    r.playToClient(Page.TYPE, Page.CODEC, (msg, ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == msg.menu) m.haul = msg;
    });
  }
}
