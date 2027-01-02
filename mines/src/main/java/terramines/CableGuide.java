package terramines;

import java.util.Map;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.*;

/** Temporary hardware belongs to a single reel. No item form or drops, even on recovery. */
public final class CableGuide extends Block implements EntityBlock {
  private final VoxelShape shape;
  CableGuide(boolean ceiling,boolean wide) {
    super(Properties.of().strength(1.5f).noLootTable().noOcclusion().sound(SoundType.METAL)
        .pushReaction(PushReaction.BLOCK));
    int gap=wide?1:3;
    shape=box(gap,ceiling?5:0,gap,16-gap,ceiling?16:14,16-gap);
  }
  @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos pos,CollisionContext c) { return shape; }
  @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Anchor(pos,state); }

  static final class Anchor extends BlockEntity {
    BlockPos dock;
    UUID reel;
    Anchor(BlockPos pos,BlockState state) { super(CrawlerDock.ANCHOR.get(),pos,state); }
    boolean belongs(CrawlerMotor be) { return be.machine().equals(reel) && be.getBlockPos().equals(dock); }
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider access) {
      super.saveAdditional(t,access);
      if(reel!=null) { t.putUUID("Reel",reel); t.putLong("Dock",dock.asLong()); }
    }
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider access) {
      super.loadAdditional(t,access);
      if(t.hasUUID("Reel")) { reel=t.getUUID("Reel"); dock=BlockPos.of(t.getLong("Dock")); }
    }
  }
  @Override protected void onPlace(BlockState state,Level l,BlockPos pos,BlockState before,boolean moving) {
    if(!l.isClientSide) l.scheduleTick(pos,this,100);
  }
  @Override protected void tick(BlockState state,ServerLevel l,BlockPos pos,RandomSource random) {
    if(l.getBlockEntity(pos) instanceof Anchor a && a.reel!=null && (!SurveyMenu.loaded(l,a.dock)
        || l.getBlockEntity(a.dock) instanceof CrawlerMotor be && a.belongs(be) && deployed(be,pos))) {
      l.scheduleTick(pos,this,100);
    } else l.removeBlock(pos,false);
  }
  static int reach(CrawlerMotor be) {
    // Keep all posts outside the swept body, including the return clearance check.
    return (int)be.offset()-(be.phase()==CrawlerMotor.Phase.RETURN?13:12);
  }
  private static boolean deployed(CrawlerMotor be,BlockPos pos) {
    if(be.route()!=null) for(int i=8;i<=reach(be);i+=8) {
      var foot=be.route().center[i];
      if(foot.equals(pos) || foot.above(5).equals(pos)) return true;
    }
    return false;
  }
  static void remove(CrawlerMotor be,ServerLevel l,BlockPos foot) {
    if(!SurveyMenu.loaded(l,foot)) return;
    for(var b:new BlockPos[]{foot,foot.above(5)})
      if(l.getBlockEntity(b) instanceof Anchor a && a.belongs(be)) l.removeBlock(b,false);
  }
  static String update(CrawlerMotor be,ServerPlayer p) {
    var route=be.route();
    var l=p.serverLevel();
    int reach=reach(be);
    for(int i=8;i<=route.length-12;i+=8) {
      var foot=route.center[i];
      if(i>reach+1) break;
      if(!SurveyMenu.loaded(l,foot)) return "Unloaded cable at "+foot.toShortString();
      if(i>reach) { remove(be,l,foot); continue; }
      var top=foot.above(5);
      if(l.getBlockEntity(foot) instanceof Anchor bottom && bottom.belongs(be)
          || l.getBlockEntity(top) instanceof Anchor upper && upper.belongs(be)) continue;
      if(be.phase()==CrawlerMotor.Phase.RETURN) continue;
      boolean relay=route.relayAt(i,be.rack().range());
      boolean corner=route.bends.contains(i);
      boolean hang=!relay && !corner && l.getBlockState(top.above()).isFaceSturdy(l,top.above(),Direction.DOWN);
      var pos=hang?top:foot;
      var block=(relay?CrawlerDock.STATION:corner?CrawlerDock.CORNER:hang?CrawlerDock.HANGER:CrawlerDock.POST).get();
      if(!l.isEmptyBlock(pos) || !l.isUnobstructed(block.defaultBlockState(),pos,CollisionContext.empty())
          || be.jobs().blocked(l,pos) || !l.mayInteract(p,pos) || p.blockActionRestricted(l,pos,p.gameMode.getGameModeForPlayer()))
        return "Clear cable mount at "+pos.toShortString();
      String result=TunnelPlan.place(p,Map.of(pos,block.defaultBlockState()),be,
          ()->!be.isRemoved() && !be.paused() && be.route()==route && l.getBlockState(pos).is(block) && l.getBlockEntity(pos) instanceof Anchor,()->{
            var a=(Anchor)l.getBlockEntity(pos);
            a.dock=be.getBlockPos();
            a.reel=be.machine();
            a.setChanged();
          },()->{},false);
      if(result!=null) return "Cable denied at "+pos.toShortString();
    }
    return "";
  }
}
