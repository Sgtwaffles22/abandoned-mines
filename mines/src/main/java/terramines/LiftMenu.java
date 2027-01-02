package terramines;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class LiftMenu extends AbstractContainerMenu {
  private static final DeferredRegister<MenuType<?>> TYPES =
      DeferredRegister.create(Registries.MENU, "terra_mines");
  public static final Supplier<MenuType<LiftMenu>> TYPE =
      TYPES.register(
          "floor_selector",
          () ->
              IMenuTypeExtension.create(
                  (id, inv, buf) ->
                      new LiftMenu(id, buf.readVarInt(), buf.readVarIntArray(5), buf.readInt())));

  public static void register(IEventBus bus) {
    LegacyData.register(TYPES,bus);
  }

  private final int cageId;
  public final int here;
  public final int[] stops;

  private LiftMenu(int id, int cageId, int[] levels, int here) {
    super(TYPE.get(), id);
    this.cageId = cageId;
    this.here = here;
    if (levels.length != 2 && levels.length != 5 || here < 0 || here >= levels.length) throw new IllegalArgumentException("Invalid landings");
    stops = levels.clone();
  }

  static void open(ServerPlayer p, MineWorks.Site s, MineLift car, int here, int[] stops) {
    p.openMenu(
        new SimpleMenuProvider(
            (id, inv, who) -> new LiftMenu(id, car.getId(), stops, here),
            Component.literal(s.kind().name)),
        buf -> {
          buf.writeVarInt(car.getId());
          buf.writeVarIntArray(stops);
          buf.writeInt(here);
        });
  }

  @Override
  public boolean stillValid(Player p) {
    var car = cage(p);
    return car != null
        && car.isAlive()
        && !car.moving()
        && car.getBlockY() == stops[here]
        && !p.isSpectator()
        && !p.isPassenger()
        && p.mayBuild()
        && p.canInteractWithEntity(car, 0);
  }

  private MineLift cage(Player p) {
    return p.level().getEntity(cageId) instanceof MineLift car ? car : null;
  }

  public boolean aboard(Player p) {
    var car = cage(p);
    return car != null && car.onDeck(p);
  }

  @Override
  public ItemStack quickMoveStack(Player p, int slot) {
    return ItemStack.EMPTY;
  }

  @Override
  public boolean clickMenuButton(Player player, int index) {
    if (!(player instanceof ServerPlayer p)
        || p.containerMenu != this
        || index < 0
        || index >= stops.length
        || index == here
        || !stillValid(p)) return false;
    var car = cage(p);
    p.closeContainer();
    return car != null && car.operate(p, index);
  }
}
