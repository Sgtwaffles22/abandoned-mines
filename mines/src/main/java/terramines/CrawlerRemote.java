package terramines;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

public final class CrawlerRemote extends Item {
  CrawlerRemote() { super(new Properties().stacksTo(1)); }

  static String bind(ServerPlayer p, ItemStack stack, CrawlerMotor motor) {
    if (!motor.allowed(p) || motor.phase() == CrawlerMotor.Phase.EMPTY) return "Install your XL8 first";
    CustomData.update(DataComponents.CUSTOM_DATA,stack,t -> {
      t.putUUID("XL8",motor.machine());
      t.putString("World",p.level().dimension().location().toString());
      t.putLong("Dock",motor.getBlockPos().asLong());
    });
    CrawlerSound.REMOTE_LINK.atDock(motor,.62f);
    return "Linked • Right-click in air, then M for jobs and power. Stay within 48 m of the dock.";
  }

  public static CrawlerMotor find(Player player, ItemStack stack) {
    if (!stack.is(CrawlerDock.REMOTE.get())) return null;
    var t = stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
    var level = player.level();
    if (!t.hasUUID("XL8") || !level.dimension().location().toString().equals(t.getString("World"))) return null;
    var at = BlockPos.of(t.getLong("Dock"));
    if (!at.closerToCenterThan(player.position(),48) || !level.hasChunkAt(at)) return null;
    return level.getBlockEntity(at) instanceof CrawlerMotor be && be.machine().equals(t.getUUID("XL8"))
        && be.phase() != CrawlerMotor.Phase.EMPTY ? be : null;
  }

  @Override public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext ctx) {
    var p=ctx.getPlayer();
    var at=ctx.getClickedPos();
    if(p==null || !p.isShiftKeyDown() || !ctx.getLevel().getBlockState(at).is(MineEquipment.part("track_station").getBlock()))
      return InteractionResult.PASS;
    if(p instanceof ServerPlayer player) player.displayClientMessage(net.minecraft.network.chat.Component.literal(
        MiningWorks.linkLoader(player,find(player,ctx.getItemInHand()),at)),false);
    return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
  }

  @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
    var stack = player.getItemInHand(hand);
    var be = find(player,stack);
    if (level.isClientSide && be != null) terramines.client.CrawlerView.open(hand,be);
    if (!level.isClientSide && be == null) player.displayClientMessage(net.minecraft.network.chat.Component.literal(
        "No XL8 signal. Link to an occupied dock and stay within 48 blocks."),true);
    return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
  }
}
