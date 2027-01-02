package terramines;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.material.PushReaction;

/** Passive cargo head. The XL8 owns both the inventory and the transfer clock. */
public final class UnloadingDock extends HorizontalDirectionalBlock {
  UnloadingDock() {
    super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion().pushReaction(PushReaction.BLOCK));
  }
  @Override protected com.mojang.serialization.MapCodec<? extends HorizontalDirectionalBlock> codec() {
    return CODEC;
  }
  private static final com.mojang.serialization.MapCodec<UnloadingDock> CODEC=simpleCodec(p->new UnloadingDock());
  @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING); }

  private CrawlerMotor source(Level l,BlockPos at,Direction d) {
    var pos=at.relative(d).relative(d.getClockWise(),2).below(2);
    return l.hasChunkAt(pos) && l.getBlockEntity(pos) instanceof CrawlerMotor m && m.facing()==d?m:null;
  }
  @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
    var facing=ctx.getHorizontalDirection();
    for(var d:Direction.Plane.HORIZONTAL) if(source(ctx.getLevel(),ctx.getClickedPos(),d)!=null) {
      facing=d;
      break;
    }
    return defaultBlockState().setValue(FACING,facing);
  }
  @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos at,Player p,BlockHitResult hit) {
    if(!l.isClientSide) {
      var m=source(l,at,s.getValue(FACING));
      String info=m==null?"Mount 2 left, 1 behind and 2 above the Power Dock":
          l.hasNeighborSignal(at)?"Transfer paused by redstone":!m.parked()?"Waiting for XL8":
          m.items()==0?"XL8 vault empty":!m.linked()?"Clear two spaces ahead of the inlet":
          m.items()+" items left • Put storage below or behind this dock";
      p.displayClientMessage(Component.literal(info),true);
    }
    return InteractionResult.sidedSuccess(l.isClientSide);
  }
}
