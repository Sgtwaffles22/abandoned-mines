package terramines;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Stage the next tread footprint, never an entire route. Previews are read-only. */
final class CrawlerCrossing {
  private final Map<BlockPos,BlockState> deck=new LinkedHashMap<>();

  static boolean liquid(BlockState s) { return s.is(Blocks.WATER) || s.is(Blocks.LAVA); }
  static boolean eligible(CrawlerMotor m,ServerPlayer p,BlockPos floor) {
    var l=p.serverLevel();
    if(!p.isCreative() || !SurveyMenu.loaded(l,floor) || l.isOutsideBuildHeight(floor)
        || !l.getWorldBorder().isWithinBounds(floor)) return false;
    var old=l.getBlockState(floor);
    return (old.isAir() || liquid(old)) && !m.jobs().protectedAt(floor,old) && l.mayInteract(p,floor)
        && !p.blockActionRestricted(l,floor,p.gameMode.getGameModeForPlayer());
  }

  boolean span(CrawlerMotor m,ServerPlayer p,BlockPos floor) {
    if(!eligible(m,p,floor)) return false;
    deck.put(floor,Blocks.DEEPSLATE_BRICKS.defaultBlockState());
    return true;
  }

  String place(CrawlerMotor m,ServerPlayer p) {
    if(deck.isEmpty()) return "";
    var l=p.serverLevel();
    for(var entry:deck.entrySet()) {
      var b=entry.getKey();
      if(!eligible(m,p,b) || !l.isUnobstructed(entry.getValue(),b,CollisionContext.empty()))
        return "Cannot bridge at "+b.toShortString();
    }
    String issue=TunnelPlan.place(p,deck,m,()->!m.isRemoved() && !m.paused() && p.isCreative()
        && deck.entrySet().stream().allMatch(e->l.getBlockState(e.getKey())==e.getValue()),()->{},()->{},false);
    return issue==null?"":issue;
  }
}
