package terramines;

import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

/** A console is also one programmable redstone channel. Selection never rewires it. */
public final class MiningStation extends Block implements EntityBlock {
  MiningStation() {
    super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion().pushReaction(PushReaction.BLOCK));
    registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));
  }
  @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
    b.add(BlockStateProperties.HORIZONTAL_FACING);
  }
  @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
    return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,c.getHorizontalDirection().getOpposite());
  }
  @Override protected BlockState rotate(BlockState s,Rotation r) {
    return s.setValue(BlockStateProperties.HORIZONTAL_FACING,r.rotate(s.getValue(BlockStateProperties.HORIZONTAL_FACING)));
  }
  @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s) { return new Console(p,s); }
  @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> type) {
    return l.isClientSide || type!=CrawlerDock.CONSOLE.get()?null:(world,pos,state,be)->((Console)be).tick((ServerLevel)world);
  }
  @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos pos,Player p,BlockHitResult hit) {
    if (l.isClientSide) terramines.client.StationScreen.open(pos);
    return InteractionResult.sidedSuccess(l.isClientSide);
  }
  @Override protected boolean hasAnalogOutputSignal(BlockState s) { return true; }
  @Override protected int getAnalogOutputSignal(BlockState s, Level l, BlockPos pos) {
    return l.getBlockEntity(pos) instanceof Console c?c.analog:0;
  }
  @Override protected boolean isSignalSource(BlockState s) { return true; }
  @Override protected int getSignal(BlockState s,BlockGetter l,BlockPos pos,Direction side) {
    return side==s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite()
        && l.getBlockEntity(pos) instanceof Console c && c.signal?15:0;
  }
  @Override protected void onRemove(BlockState s,Level l,BlockPos pos,BlockState next,boolean moved) {
    super.onRemove(s,l,pos,next,moved);
    if(!next.is(this) && !l.isClientSide) l.updateNeighborsAt(pos,this);
  }

  public enum Input { OFF, START, STOP, RECALL, RESUME }
  public enum Output { OFF, FAULT, DONE, RUNNING }
  public static final class Console extends BlockEntity {
    final MineOperations ops=new MineOperations(this);
    boolean emergency() { return pressed; }
    final FleetDispatch dispatch=new FleetDispatch(this);
    BlockPos dock;
    UUID machine,operator;
    Input input=Input.OFF;
    Output output=Output.OFF;
    boolean progress;
    private boolean sampled,high,signal;
    private int analog;
    private CompoundTag wall=new CompoundTag();
    private boolean installed,pressed;
    private int refresh;
    public CompoundTag wall() { return wall; }
    boolean hasWall() { return installed; }
    private boolean instruments(ServerLevel l) {
      var front=getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
      boolean update=--refresh<=0;
      if(update) {
        refresh=10;
        installed=RoomPanel.present(l,worldPosition,front);
      }
      boolean down=installed && RoomPanel.pressed(l,worldPosition,front);
      if(down && !pressed) { dispatch.button(l);update=true; }
      pressed=down;
      if(update) {
        var next=installed?dispatch.display(l):new CompoundTag();
        if(installed) ops.instruments(next);
        if(!wall.equals(next)) {
          wall=next;
          l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }
      }
      return down;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider access) {
      var t=new CompoundTag();
      t.put("Instruments",wall);
      return t;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
      return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    Console(BlockPos pos,BlockState state) { super(CrawlerDock.CONSOLE.get(),pos,state); }

    boolean editable(ServerPlayer p) { return ops.owns(p) && dispatch.owns(p) && (operator==null || operator.equals(p.getUUID()) || p.hasPermissions(2)); }
    void bind(ServerPlayer p,CrawlerMotor m) {
      machine=m==null?null:m.machine();
      dock=m==null?null:m.getBlockPos();
      operator=m==null?null:p.getUUID();
      input=Input.OFF;
      output=Output.OFF;
      progress=false;
      changed();
    }
    void changed() { sampled=false; setChanged(); }
    CrawlerMotor motor(ServerLevel l) {
      return dock!=null && SurveyMenu.loaded(l,dock) && l.getBlockEntity(dock) instanceof CrawlerMotor m
          && m.machine().equals(machine) && m.phase()!=CrawlerMotor.Phase.EMPTY?m:null;
    }
    void tick(ServerLevel l) {
      boolean stopped=instruments(l);
      ops.tick(l);
      if(!stopped) dispatch.tick(l);
      var m=motor(l);
      var back=getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
      boolean power=input!=Input.OFF && l.hasSignal(worldPosition.relative(back),back);
      boolean pulse=power && !high && sampled;
      sampled=m!=null;
      high=power;
      if(!stopped && m!=null && pulse && operator!=null) {
        var player=l.getServer().getPlayerList().getPlayer(operator);
        if(player!=null && player.isAlive() && player.level()==l && m.allowed(player) && l.mayInteract(player,worldPosition))
          m.control(player,input==Input.STOP?CrawlerPackets.Action.PAUSE:CrawlerPackets.Action.valueOf(input.name()));
      }
      boolean out=ops.signal() || m!=null && switch(output) {
        case FAULT -> m.fault();
        case DONE -> m.completed();
        case RUNNING -> !m.ready() && !m.paused();
        default -> false;
      };
      int strength=m==null?0:progress?m.total>0?Math.clamp(15L*m.metres/m.total,0,15):0:m.cargoSignal();
      if(strength!=analog) {
        analog=strength;
        l.updateNeighbourForOutputSignal(worldPosition,getBlockState().getBlock());
      }
      if(out!=signal) {
        signal=out;
        l.updateNeighborsAt(worldPosition,getBlockState().getBlock());
      }
    }

    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider access) {
      super.saveAdditional(t,access);
      ops.save(t);
      dispatch.save(t);
      if(machine==null) return;
      t.putUUID("Machine",machine);
      t.putUUID("Operator",operator);
      t.putLong("Dock",dock.asLong());
      t.putString("Input",input.name());
      t.putString("Output",output.name());
      t.putBoolean("Progress",progress);
    }
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider access) {
      super.loadAdditional(t,access);
      if(t.contains("Instruments")) { wall=t.getCompound("Instruments");return; }
      ops.load(t);
      dispatch.read(t);
      sampled=false;
      if(!t.hasUUID("Machine") || !t.hasUUID("Operator") || !t.contains("Dock")) return;
      machine=t.getUUID("Machine");
      operator=t.getUUID("Operator");
      dock=BlockPos.of(t.getLong("Dock"));
      progress=t.getBoolean("Progress");
      try {
        input=Input.valueOf(t.getString("Input"));
        output=Output.valueOf(t.getString("Output"));
      } catch(IllegalArgumentException e) { input=Input.OFF; output=Output.OFF; }
    }
  }
}
