package terramines;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.block.IBE;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.Tags;

/** A bounded, powered survey. Only the last complete chart is committed to the paired dock. */
public final class GeologicalStation extends HorizontalKineticBlock implements IBE<GeologicalStation.Scanner> {
  public static final int RADIUS=24, SIZE=49, HEIGHT=25, VOLUME=SIZE*SIZE*HEIGHT;
  public static final int UNKNOWN=0,ROCK=1,AIR=2,WATER=3,LAVA=4,HARD=5,ORE=6;
  GeologicalStation() {
    super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion().pushReaction(PushReaction.BLOCK));
  }
  public Class<Scanner> getBlockEntityClass() { return Scanner.class; }
  public BlockEntityType<Scanner> getBlockEntityType() { return CrawlerDock.SCANNER.get(); }
  public Direction.Axis getRotationAxis(BlockState s) { return s.getValue(HORIZONTAL_FACING).getAxis(); }
  public boolean hasShaftTowards(LevelReader l,BlockPos pos,BlockState s,Direction d) {
    return d==s.getValue(HORIZONTAL_FACING).getOpposite();
  }
  public BlockState getStateForPlacement(BlockPlaceContext c) {
    return defaultBlockState().setValue(HORIZONTAL_FACING,c.getHorizontalDirection().getOpposite());
  }
  @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState s,Level l,BlockPos pos,
      Player player,InteractionHand hand,BlockHitResult hit) {
    if(!stack.is(CrawlerDock.REMOTE.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    if(player instanceof ServerPlayer p && l.getBlockEntity(pos) instanceof Scanner scanner)
      p.displayClientMessage(Component.literal(scanner.start(p,CrawlerRemote.find(p,stack))),true);
    return ItemInteractionResult.sidedSuccess(l.isClientSide);
  }
  @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos pos,Player player,BlockHitResult hit) {
    if(!l.isClientSide && l.getBlockEntity(pos) instanceof Scanner scanner)
      player.displayClientMessage(Component.literal(scanner.status()),true);
    return InteractionResult.sidedSuccess(l.isClientSide);
  }
  public record Chart(BlockPos center,byte[] data) {
    public Chart {
      if(data.length!=VOLUME) throw new IllegalArgumentException("Invalid chart");
    }
    public int at(BlockPos b) {
      int x=b.getX()-center.getX()+RADIUS,z=b.getZ()-center.getZ()+RADIUS,y=b.getY()-center.getY()+16;
      if(x<0 || z<0 || y<0 || x>=SIZE || z>=SIZE || y>=HEIGHT) return UNKNOWN;
      return data[(y*SIZE+z)*SIZE+x]&255;
    }
    public static String label(int code) {
      return switch(code) {
        case UNKNOWN -> "Unsurveyed";
        case AIR -> "Air / cavity";
        case ROCK -> "Solid";
        case WATER -> "Water";
        case LAVA -> "Lava";
        case HARD -> "Obstacle";
        default -> code>ORE && code-ORE<OreSurvey.FOCUS.length?OreSurvey.FOCUS[code-ORE]+" ore":"Ore";
      };
    }
    void save(CompoundTag tag) {
      tag.putLong("SurveyOrigin",center.asLong());
      tag.putByteArray("SurveyCells",data);
    }
    static Chart read(CompoundTag tag) {
      byte[] bytes=tag.getByteArray("SurveyCells");
      return tag.contains("SurveyOrigin") && bytes.length==VOLUME?new Chart(BlockPos.of(tag.getLong("SurveyOrigin")),bytes):null;
    }
  }
  public static final class Scanner extends KineticBlockEntity {
    private BlockPos dock;
    private UUID target,operator;
    private byte[] cells;
    private int layer;
    private float charge;
    // Only the activity flag goes to observers. The unfinished chart stays server-side.
    private boolean scanning;
    public boolean scanning() { return level!=null && level.isClientSide?scanning:cells!=null; }
    @Override protected void write(CompoundTag t,HolderLookup.Provider access,boolean packet) {
      super.write(t,access,packet);
      if(packet) t.putBoolean("Scanning",cells!=null);
    }
    @Override protected void read(CompoundTag t,HolderLookup.Provider access,boolean packet) {
      super.read(t,access,packet);
      if(packet) scanning=t.getBoolean("Scanning");
    }
    Scanner(BlockPos p,BlockState s) { super(CrawlerDock.SCANNER.get(),p,s); }
    @Override public float calculateStressApplied() { return lastStressApplied=4; }
    String status() {
      if(getSpeed()==0) return "Connect rotation to the rear shaft";
      return cells==null?"Use a paired XL8 remote to survey":"Surveying   "+layer+" / "+HEIGHT;
    }
    String start(ServerPlayer p,CrawlerMotor m) {
      if(!p.isAlive() || p.serverLevel()!=level || !worldPosition.closerToCenterThan(p.position(),6)
          || !level.mayInteract(p,worldPosition) || m==null || m.getLevel()!=level || !m.allowed(p))
        return "Use your linked remote within 48 blocks of its dock";
      if(cells!=null || getSpeed()==0) return status();
      dock=m.getBlockPos();
      target=m.machine();
      operator=p.getUUID();
      cells=new byte[VOLUME];
      layer=0; charge=0; sendData();
      return "Survey started   49 x 49 x 25";
    }
    private int sample(ServerLevel l,BlockPos b) {
      if(l.isOutsideBuildHeight(b) || !l.getWorldBorder().isWithinBounds(b) || !SurveyMenu.loaded(l,b)) return UNKNOWN;
      var s=l.getBlockState(b);
      if(s.isAir()) return AIR;
      var fluid=s.getFluidState();
      if(fluid.is(FluidTags.WATER)) return WATER;
      if(fluid.is(FluidTags.LAVA)) return LAVA;
      if(!fluid.isEmpty() || s.hasBlockEntity() || s.getDestroySpeed(l,b)<0) return HARD;
      if(s.is(Tags.Blocks.ORES)) return ORE+OreSurvey.group(s);
      return ROCK;
    }
    @Override public void tick() {
      super.tick();
      if(!(level instanceof ServerLevel l) || cells==null) return;
      var p=l.getServer().getPlayerList().getPlayer(operator);
      if(p==null || !p.isAlive() || p.serverLevel()!=l || !l.mayInteract(p,worldPosition) ||
          !SurveyMenu.loaded(l,dock) || !(l.getBlockEntity(dock) instanceof CrawlerMotor m)
          || !m.machine().equals(target) || !m.allowed(p)) {
        cells=null; sendData(); return;
      }
      charge+=Math.min(256,Math.abs(getSpeed()));
      if(charge<256) return;
      charge-=256;
      var start=worldPosition.offset(-RADIUS,layer-16,-RADIUS);
      for(int z=0;z<SIZE;z++) for(int x=0;x<SIZE;x++)
        cells[(layer*SIZE+z)*SIZE+x]=(byte)sample(l,start.offset(x,0,z));
      if(++layer==HEIGHT) {
        m.chart=new Chart(worldPosition,cells);
        m.setChanged();
        cells=null; sendData();
        p.displayClientMessage(Component.literal("Survey complete   M > Routes > Map > Survey"),false);
      }
    }
  }
}
