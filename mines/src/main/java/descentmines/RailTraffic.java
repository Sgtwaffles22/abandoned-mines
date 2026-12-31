package descentmines;

import static descentmines.SurveyMenu.*;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** An independent, read-only layer. A train update must never invalidate a build selection. */
public final class RailTraffic {
  static final int CELLS = SIZE * SIZE, MAX_TRAINS = 128, MAX_CARS = 64, MAX_HEADS = 1024;
  public enum Aspect { RED, YELLOW, GREEN, INVALID }
  public record Head(int cell, BlockPos device, Direction axis, Aspect aspect) {}
  public record Train(UUID id, String name, int speed, List<Integer> cars) {}
  public record Page(int menu, int revision, List<Train> trains, List<Head> signals, BitSet occupied, BitSet reserved)
      implements CustomPacketPayload {
    static final Type<Page> TYPE = new Type<>(ResourceLocation.parse("descent_mines:traffic"));
    static final StreamCodec<FriendlyByteBuf, Page> CODEC = StreamCodec.of((b, p) -> {
      b.writeVarInt(p.menu);
      b.writeVarInt(p.revision);
      b.writeCollection(p.trains, (out, t) -> {
        out.writeUUID(t.id);
        out.writeUtf(t.name, 64);
        out.writeVarInt(t.speed);
        out.writeCollection(t.cars, (buf, i) -> buf.writeShort(i));
      });
      b.writeCollection(p.signals, (out, s) -> {
        out.writeShort(s.cell);
        out.writeBlockPos(s.device);
        out.writeEnum(s.axis);
        out.writeEnum(s.aspect);
      });
      b.writeByteArray(p.occupied.toByteArray());
      b.writeByteArray(p.reserved.toByteArray());
    }, b -> new Page(b.readVarInt(), b.readVarInt(),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_TRAINS),
            in -> new Train(in.readUUID(), in.readUtf(64), in.readVarInt(),
                in.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_CARS),
                    RailTraffic::readCell))),
        b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_HEADS),
            in -> new Head(readCell(in), in.readBlockPos(), in.readEnum(Direction.class), in.readEnum(Aspect.class))),
        BitSet.valueOf(b.readByteArray((CELLS + 7) / 8)), BitSet.valueOf(b.readByteArray((CELLS + 7) / 8))));
    public Type<Page> type() { return TYPE; }
    boolean matches(int id, int version) { return menu == id && revision == version; }
  }

  private static int readCell(FriendlyByteBuf b) {
    int i = b.readUnsignedShort();
    if (i >= CELLS) throw new IllegalArgumentException("Invalid survey cell");
    return i;
  }

  static void register(PayloadRegistrar r) {
    r.playToClient(Page.TYPE, Page.CODEC, (p, ctx) -> {
      if (ctx.player().containerMenu instanceof SurveyMenu m && p.matches(m.containerId, m.revision))
        m.traffic = p;
    });
  }

  public static BlockPos position(BlockPos center, int cell) {
    return center.offset(cell % SIZE - R, 0, cell / SIZE - R);
  }

  static int index(BlockPos center, BlockPos p) {
    int x = p.getX() - center.getX() + R, z = p.getZ() - center.getZ() + R;
    return p.getY() != center.getY() || x < 0 || x >= SIZE || z < 0 || z >= SIZE ? -1 : z * SIZE + x;
  }

  static int visible(SurveyMenu m, BlockPos p) {
    int i = index(m.center, p);
    return i >= 0 && m.map[i] != UNKNOWN ? i : -1;
  }

  static Train marker(UUID id, String name, double speed, List<Integer> cars) {
    return new Train(id, name.substring(0, Math.min(64, name.length())),
        (int) Math.round(Math.abs(speed) * 200), cars); // tenths of a block per second
  }

  interface Source {
    void sample(ServerLevel level, SurveyMenu menu, Page page, boolean refresh);
  }

  private final Source create = ModList.get().isLoaded("create") ? new CreateTraffic() : null;
  private long next, refreshAt;

  void update(ServerPlayer reader, SurveyMenu menu) {
    var level = reader.serverLevel();
    long now = level.getGameTime();
    if (now < next) return;
    next = now + 5;
    var page = new Page(menu.containerId, menu.revision, new ArrayList<>(), new ArrayList<>(), new BitSet(), new BitSet());
    if (create != null) create.sample(level, menu, page, now >= refreshAt);
    if (now >= refreshAt) refreshAt = now + 40;
    var box = new AABB(menu.center).inflate(R, 0, R);
    for (var cart : level.getEntitiesOfClass(AbstractMinecart.class, box)) {
      if (page.trains.size() >= MAX_TRAINS) break;
      int i = visible(menu, cart.blockPosition());
      if (i < 0 || menu.map[i] != TRACK) continue;
      page.trains.add(marker(cart.getUUID(), cart.getName().getString(), cart.getDeltaMovement().length(), List.of(i)));
      page.occupied.set(i);
    }
    if (!page.equals(menu.traffic)) {
      menu.traffic = page;
      PacketDistributor.sendToPlayer(reader, page);
    }
  }
}
