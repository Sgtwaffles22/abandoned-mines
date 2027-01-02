package terramines;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

/** Read-only survey of the requested clearance and bearing surface. Shared by the map and motor. */
public final class CrawlerTerrain {
  private CrawlerTerrain() {}
  public enum Cell {
    OPEN("Open"), ROCK("Solid"), ORE("Ore"), FILL("Fill 1"), DEEP_FILL("Fill 2"),
    DROP("Cavern"), WATER("Water"), LAVA("Lava"), FLUID("Fluid"), LOCKED("Restricted"), UNKNOWN("Unloaded");
    public final String label;
    Cell(String label) { this.label=label; }
    public int cost() { return this==FILL?1:this==DEEP_FILL?2:0; }
    public boolean unsafe(boolean prep) {
      return switch (this) {
        case OPEN, ROCK, ORE -> false;
        case FILL, DEEP_FILL -> !prep;
        default -> true;
      };
    }
    private static final Cell[] all=values();
    public static Cell decode(int value) { return (value&15)<all.length?all[value&15]:UNKNOWN; }
    public static int offset(byte value) { return ((value&255)>>4)-3; }
  }

  // One byte per map tile. The upper nibble locates the hit from three below the bed to the ceiling.
  record Hit(Cell cell,int y) {
    byte encode() { return (byte)(((y+3)<<4) | cell.ordinal()); }
  }

  private static Cell fluid(BlockState s) {
    return s.getFluidState().is(FluidTags.WATER)?Cell.WATER:s.getFluidState().is(FluidTags.LAVA)?Cell.LAVA:Cell.FLUID;
  }

  // Only fill empty columns resting on real ground. Never pave across a void or replace a block.
  static Hit footing(ServerLevel l,ServerPlayer p,BlockPos base) {
    for (int depth=1;depth<=3;depth++) {
      var b=base.below(depth);
      if (l.isOutsideBuildHeight(b) || !l.getWorldBorder().isWithinBounds(b)) return new Hit(Cell.LOCKED,-depth);
      var state=l.getBlockState(b);
      if (!state.getFluidState().isEmpty()) return new Hit(fluid(state),-depth);
      if (CrawlerCut.support(l,b)) return new Hit(depth==1?Cell.OPEN:depth==2?Cell.FILL:Cell.DEEP_FILL,1-depth);
      if (!state.isAir() || !l.mayInteract(p,b) || p.blockActionRestricted(l,b,p.gameMode.getGameModeForPlayer()))
        return new Hit(Cell.LOCKED,-depth);
    }
    return new Hit(Cell.DROP,-1);
  }

  static Hit column(ServerLevel l,ServerPlayer p,BlockPos base,int height) {
    return column(l,p,base,height,null);
  }
  static Hit column(ServerLevel l,ServerPlayer p,BlockPos base,int height,CrawlerMotor motor) {
    if (!SurveyMenu.loaded(l,base)) return new Hit(Cell.UNKNOWN,0);
    Hit ground=footing(l,p,base);
    if(motor!=null && ground.cell.unsafe(false) && CrawlerCrossing.eligible(motor,p,base.below()))
      ground=new Hit(Cell.OPEN,0);
    if (ground.cell.unsafe(true)) return ground;
    Hit material=ground;
    for (int y=0;y<=height;y++) {
      var b=base.above(y);
      var state=l.getBlockState(b);
      // Include the first ceiling block to spot a fluid that would pour in from above.
      if (!state.getFluidState().isEmpty()) return new Hit(fluid(state),y);
      if (y==height) break;
      if(motor!=null && motor.jobs().protectedAt(b,state)) return new Hit(Cell.LOCKED,y);
      if (!CrawlerCut.hazard(l,p,b,state).isEmpty()) return new Hit(Cell.LOCKED,y);
      if (material.cell!=Cell.ORE && state.is(Tags.Blocks.ORES)) material=new Hit(Cell.ORE,y);
      else if (material.cell==Cell.OPEN && !CrawlerCut.clear(state)) material=new Hit(Cell.ROCK,y);
    }
    return ground.cell.cost()>0?ground:material;
  }

  static byte[] survey(ServerPlayer p,CrawlerMotor motor,CrawlerPlan plan,int[] ores) {
    byte[] cells=new byte[plan.length()*plan.width()];
    int n=0;
    for (int i=1;i<=plan.length();i++) {
      var slice=plan.slice(i);
      var row=motor.tip().relative(motor.facing(),i).above(slice.floor());
      for (int x=-plan.radius();x<=plan.radius();x++) {
        var base=row.relative(motor.facing().getClockWise(),x+plan.shift());
        var hit=column(p.serverLevel(),p,base,slice.height(),motor);
        if(hit.cell()==Cell.ORE) ores[n]=net.minecraft.world.level.block.Block.getId(
            p.serverLevel().getBlockState(base.above(hit.y())));
        cells[n++]=hit.encode();
      }
    }
    return cells;
  }
}
