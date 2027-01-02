package terramines;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Only identifiers cross from the client. Recheck the current station, train and dock on the server. */
public final class MiningMenu {
  private MiningMenu() {}
  public static final int DEPTH = 48;
  public static final int[] LIMITS = {1, 16, 32, 64, 128, 256, 512, 1024};
  public enum Action { LIST, DRILL, AUTO, THRESHOLD, DESTINATION, PONY }
  public record Request(int menu, Action action, BlockPos at, UUID target, int threshold)
      implements CustomPacketPayload {
    static final Type<Request> TYPE = new Type<>(ResourceLocation.parse("terra_mines:mine_order"));
    static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((b, q) -> {
      b.writeVarInt(q.menu);
      b.writeEnum(q.action);
      b.writeBlockPos(q.at);
      b.writeUUID(q.target);
      b.writeVarInt(q.threshold);
    }, b -> new Request(b.readVarInt(), b.readEnum(Action.class), b.readBlockPos(), b.readUUID(), b.readVarInt()));
    public Type<Request> type() { return TYPE; }
  }

  public record Choice(UUID id, String name) {
    void write(FriendlyByteBuf b) { b.writeUUID(id); b.writeUtf(name, 128); }
    static Choice read(FriendlyByteBuf b) { return new Choice(b.readUUID(), b.readUtf(128)); }
  }
  public record Summary(BlockPos at, String name, String state, boolean running, int stock) {}
  public record Page(int menu, List<Summary> mines, BlockPos at, String message, String cargo,
                     int rpm, int depth, int rate, int total, int slots, int used, int chute, int spoil,
                     boolean enabled, boolean auto, int threshold, UUID destination, UUID pony,
                     List<Choice> unloaders, List<Choice> trains, String collection, String power)
      implements CustomPacketPayload {
    public boolean pickupOnly() { return rpm<0; }
    static final Type<Page> TYPE = new Type<>(ResourceLocation.parse("terra_mines:mine_view"));
    static final StreamCodec<FriendlyByteBuf, Page> CODEC = StreamCodec.of((b, p) -> {
      b.writeVarInt(p.menu);
      b.writeCollection(p.mines, (out, s) -> {
        out.writeBlockPos(s.at); out.writeUtf(s.name, 128); out.writeUtf(s.state, 64);
        out.writeBoolean(s.running); out.writeVarInt(s.stock);
      });
      b.writeBlockPos(p.at); b.writeUtf(p.message, 128); b.writeUtf(p.cargo, 160);
      for (int n : new int[]{p.rpm,p.depth,p.rate,p.total,p.slots,p.used,p.chute,p.spoil}) b.writeVarInt(n);
      b.writeBoolean(p.enabled); b.writeBoolean(p.auto); b.writeVarInt(p.threshold);
      b.writeUUID(p.destination); b.writeUUID(p.pony);
      b.writeCollection(p.unloaders, (out, c) -> c.write(out));
      b.writeCollection(p.trains, (out, c) -> c.write(out));
      b.writeUtf(p.collection, 128); b.writeUtf(p.power, 80);
    }, b -> new Page(b.readVarInt(), b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 128),
        in -> new Summary(in.readBlockPos(), in.readUtf(128), in.readUtf(64), in.readBoolean(), in.readVarInt())),
        b.readBlockPos(), b.readUtf(128), b.readUtf(160), b.readVarInt(), b.readVarInt(), b.readVarInt(),
        b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
        b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readUUID(), b.readUUID(),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 64), Choice::read),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 64), Choice::read),
        b.readUtf(128), b.readUtf(80)));
    public Type<Page> type() { return TYPE; }
  }

  static void listen() {
    if (net.neoforged.fml.ModList.get().isLoaded("create") && net.neoforged.fml.ModList.get().isLoaded("railways"))
      NeoForge.EVENT_BUS.addListener(MiningMenu::tick);
  }

  private static void tick(LevelTickEvent.Post event) {
    if (event.getLevel() instanceof ServerLevel l && l.getGameTime() % 5 == 0 && MineTrack.get().narrow())
      MiningWorks.tick(l);
  }

  static void register(PayloadRegistrar r) {
    r.playToServer(Request.TYPE, Request.CODEC, (q, ctx) -> {
      if (!(ctx.player() instanceof ServerPlayer p) || !(p.containerMenu instanceof SurveyMenu m)
          || m.containerId != q.menu || !m.stillValid(p) || !MineTrack.get().narrow()) return;
      long now = p.serverLevel().getGameTime();
      if (q.action == Action.LIST) {
        if (now - m.lastMineRead < 3) return;
        m.lastMineRead = now;
      } else {
        if (now - m.lastMine < 2 || m.mining == null || !m.mining.at.equals(q.at)) return;
        m.lastMine = now;
      }
      m.mining = MiningWorks.handle(p, m, q);
      PacketDistributor.sendToPlayer(p, m.mining);
    });
    r.playToClient(Page.TYPE, Page.CODEC, (page, ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && m.containerId == page.menu) m.mining = page;
    });
  }
}
