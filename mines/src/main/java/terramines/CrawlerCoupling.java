package terramines;

import com.simibubi.create.AllEntityTypes;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.actors.psi.PortableItemInterfaceBlockEntity;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** A stationary Create interface pulls directly from the parked machine's rear socket. */
final class CrawlerCoupling {
  private PortableItemInterfaceBlockEntity port;
  private int release, extension;
  private boolean unloading;
  boolean direct() { return unloading; }
  static boolean receiver(net.minecraft.world.level.Level level,BlockPos at,Direction d) {
    if(!level.hasChunkAt(at)) return false;
    var state=level.getBlockState(at);
    return state.is(CrawlerDock.UNLOADER.get()) && state.getValue(BlockStateProperties.HORIZONTAL_FACING)==d;
  }

  // Wait for both sleeves to meet. Move one stack per pulse, directly into storage.
  private void transfer(ServerLevel l,CrawlerMotor motor,BlockPos at,Direction facing) {
    if(++extension<6) return;
    extension=0;
    var out=motor.output;
    for(var side:new Direction[]{Direction.DOWN,facing.getOpposite()}) {
      var target=at.relative(side);
      if(!l.hasChunkAt(target)) continue;
      var dest=l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,target,side.getOpposite());
      if(dest==null || dest==out) continue;
      for(int i=0;i<out.getSlots();i++) {
        var offer=out.extractItem(i,64,true);
        if(offer.isEmpty()) continue;
        int sent=offer.getCount()-net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(dest,offer.copy(),false).getCount();
        if(sent>0) { out.extractItem(i,sent,false); return; }
      }
    }
  }
  private Object session;

  static BlockPos socket(BlockPos dock,Direction facing) {
    return dock.relative(facing.getCounterClockWise(),2).relative(facing,-1).above(2);
  }

  static boolean aligned(ServerLevel l,BlockPos at,Direction facing) {
    return l.hasChunkAt(at) && l.getBlockState(at).getOptionalValue(BlockStateProperties.FACING).orElse(null)==facing
        && l.getBlockEntity(at) instanceof PortableItemInterfaceBlockEntity;
  }

  private boolean clear(ServerLevel l,BlockPos at,Direction facing) {
    for (int i=1;i<=2;i++) {
      var b=at.relative(facing,i);
      if (!l.hasChunkAt(b) || !l.isEmptyBlock(b)) return false;
    }
    return true;
  }

  boolean attached() { return unloading || port!=null; }
  boolean busy() { return attached() || release>0; }
  void disconnect() {
    unloading=false;
    extension=0;
    session=null;
    port=null;
    release=6; // Create's keep-alive ends, then the two sleeves retract.
  }

  void idle() { if (release>0) release--; }

  void tick(ServerLevel l,CrawlerMotor motor) {
    if (release>0) { release--; return; }
    if (!attached() && (!motor.parked() || motor.items()==0)) return;
    Direction d=motor.facing();
    var at=socket(motor.getBlockPos(),d);
    if (receiver(l,at,d)) {
      if(port!=null) { disconnect(); return; }
      if(motor.parked() && motor.items()>0 && !l.hasNeighborSignal(at) && clear(l,at,d)) {
        unloading=true;
        transfer(l,motor,at,d);
      } else if(unloading) disconnect();
      return;
    }
    if(unloading) { disconnect(); return; }
    if (!motor.parked() || motor.items()==0 || !aligned(l,at,d) || !clear(l,at,d)) {
      if (port!=null) disconnect();
      return;
    }
    var candidate=(PortableItemInterfaceBlockEntity)l.getBlockEntity(at);
    if (port!=null) {
      if (candidate!=port || port.isRemoved() || port.isPowered() || port.keepAlive==0) disconnect();
      else port.keepAlive=3;
      return;
    }
    if (candidate.isPowered() || candidate.isTransferring() || candidate.keepAlive>0) return;
    // Create requires a contraption identity for the duration of the handshake.
    // Never spawn a second machine or copy cargo. Cached handles expire with this session.
    var mount=new BearingContraption();
    mount.entity=new ControlledContraptionEntity(AllEntityTypes.CONTROLLED_CONTRAPTION.get(),l);
    mount.entity.setPos(motor.home());
    mount.getStorage().initialize();
    Object token=session=new Object();
    mount.getStorage().attachExternal(new IItemHandlerModifiable() {
      private boolean live() {
        return session==token && !motor.isRemoved() && motor.parked() && !candidate.isRemoved()
            && !candidate.isPowered() && candidate.canTransfer() && aligned(l,at,d) && clear(l,at,d);
      }
      public int getSlots() { return motor.output.getSlots(); }
      public int getSlotLimit(int i) { return motor.output.getSlotLimit(i); }
      public boolean isItemValid(int i,ItemStack s) { return false; }
      public ItemStack insertItem(int i,ItemStack s,boolean simulate) { return s; }
      public void setStackInSlot(int i,ItemStack s) { /* extraction only */ }
      public ItemStack getStackInSlot(int i) { return live()?motor.output.getStackInSlot(i).copy():ItemStack.EMPTY; }
      public ItemStack extractItem(int i,int count,boolean simulate) {
        return live()?motor.output.extractItem(i,count,simulate):ItemStack.EMPTY;
      }
    });
    port=candidate;
    port.keepAlive=3;
    port.startTransferringTo(mount,2);
  }
}
