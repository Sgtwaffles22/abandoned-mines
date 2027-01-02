package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

/** Side holes start in the wall of a straight slice. All coordinates originate on the server. */
public final class OreSurvey {
  public static final String[] FOCUS={"Any","Diamond","Iron","Copper","Gold","Coal","Redstone","Lapis","Emerald","Zinc","Other"};
  public record Policy(int depth,int budget,int focus,boolean only,boolean follow) {
    public Policy(int depth,int budget,int focus,boolean only) { this(depth,budget,focus,only,false); }
    public static final Policy OFF=new Policy(0,16,0,false);
    public Policy {
      if(depth<0 || depth>6 || depth%2!=0 || budget!=16 && budget!=32 && budget!=64 ||
          focus<0 || focus>=FOCUS.length || only && focus==0) throw new IllegalArgumentException("Invalid ore settings");
    }
  }
  static int group(BlockState state) {
    for(var tag:state.getTags().toList()) {
      var id=tag.location();
      if(!id.getNamespace().equals("c") || !id.getPath().startsWith("ores/")) continue;
      for(int i=1;i<FOCUS.length-1;i++) if(FOCUS[i].equalsIgnoreCase(id.getPath().substring(5))) return i;
    }
    return FOCUS.length-1;
  }
  private static boolean ore(BlockState s) { return s.is(Tags.Blocks.ORES); }

  // A single lateral stroke. This is also the save format, relative to the route.
  public record Bore(int row,int sign,int y,int depth) {
    int code() { return row<<8 | (sign>0?128:0) | y<<4 | depth; }
    static Bore decode(int code) { return new Bore(code>>>8,(code&128)==0?-1:1,code>>4&7,code&15); }
    public BlockPos at(CrawlerRoute r,int step) {
      if(step>depth) return r.seams.get(row).get(step-depth-1);
      return r.center[row].relative(r.direction[row].getClockWise(),sign*(r.radius+step)).above(y);
    }
  }
  private record Candidate(Bore bore,int priority,int count) {}
  // Each map hit contains its route row, signed transverse offset, height, selection and block state.
  public record Hit(int row,int lateral,int along,int y,boolean selected,int state) {
    int code() { return (along+16)<<24 | row<<16 | (lateral+32)<<8 | y | (selected?128:0); }
    public static Hit read(int code,int state) {
      return new Hit((code>>>16)&255,((code>>8)&255)-32,(code>>>24)-16,code&7,(code&128)!=0,state);
    }
    public BlockPos at(CrawlerRoute route) {
      return route.center[row].relative(route.direction[row].getClockWise(),lateral).relative(route.direction[row],along).above(y);
    }
  }
  public static final int MAX_HITS=512;
  private final List<Hit> hits=new ArrayList<>();
  private final List<Candidate> candidates=new ArrayList<>();
  private final CrawlerRoute route;
  private final Policy policy;

  OreSurvey(CrawlerRoute route) { this.route=route; policy=route.spec.ore(); }

  static boolean safe(ServerLevel l,ServerPlayer p,BlockPos b,Policy policy) {
    if(!SurveyMenu.loaded(l,b)) return false;
    var s=l.getBlockState(b);
    if(s.hasBlockEntity() || !CrawlerCut.hazard(l,p,b,s).isEmpty()) return false;
    if(ore(s)) {
      if(policy.only && group(s)!=policy.focus) return false;
    } else if(!s.is(BlockTags.BASE_STONE_OVERWORLD) && !s.is(BlockTags.BASE_STONE_NETHER)) return false;
    for(Direction d:Direction.values()) {
      var n=b.relative(d);
      if(!SurveyMenu.loaded(l,n) || !l.getFluidState(n).isEmpty()) return false;
    }
    return true;
  }

  private void mark(int row,int side,int along,int y,BlockState s) {
    if(hits.size()<MAX_HITS) hits.add(new Hit(row,side,along,y,false,Block.getId(s)));
  }
  void sample(ServerPlayer p,int row,boolean wet) {
    var l=p.serverLevel();
    var d=route.direction[row].getClockWise();
    var center=route.center[row];
    for(var b:route.row(row).cells) {
      var state=l.getBlockState(b);
      if(ore(state)) {
        var delta=b.subtract(center);
        mark(row,delta.getX()*d.getStepX()+delta.getZ()*d.getStepZ(),
            delta.getX()*d.getStepZ()-delta.getZ()*d.getStepX(),delta.getY(),state);
      }
    }
    if(wet || route.chamber[row]) return;
    for(int sign:new int[]{-1,1}) for(int y=1;y<=4;y++) {
      int priority=0,count=0;
      for(int step=1;step<=(policy.depth==0?4:policy.depth);step++) {
        var bore=new Bore(row,sign,y,step);
        var b=bore.at(route,step);
        if(!route.row(row).edges.contains(bore.at(route,1)) || step>1 && route.volume.contains(b)
            || !safe(l,p,b,policy)) break;
        var s=l.getBlockState(b);
        if(!ore(s)) continue;
        mark(row,sign*(route.radius+step),0,y,s);
        if(policy.depth==0) continue;
        if(group(s)==policy.focus) priority++;
        candidates.add(new Candidate(bore,priority,++count));
      }
    }
  }
  // Prefer the requested mineral, then rich seams with little overburden. Execute in travel order.
  // Flood only face-connected ore of the same family. Keep the cutter outside other
  // rows' walls, with a skin of stone above and below the side cut.
  private void trace(ServerPlayer p,Bore bore,Set<BlockPos> reserved) {
    var l=p.serverLevel();
    var start=bore.at(route,bore.depth);
    var source=l.getBlockState(start);
    int family=group(source);
    var queue=new ArrayDeque<BlockPos>();
    var visited=new HashSet<BlockPos>();
    queue.add(start);
    while(!queue.isEmpty()) {
      var at=queue.remove();
      for(var face:Direction.values()) {
        if(reserved.size()>=policy.budget) return;
        var b=at.relative(face);
        if(!visited.add(b) || reserved.contains(b) || route.volume.contains(b)) continue;
        var hit=route.relativeHit(bore,b);
        if(!route.inReach(bore,hit) || !safe(l,p,b,policy)) continue;
        var s=l.getBlockState(b);
        if(!ore(s) || group(s)!=family || family==FOCUS.length-1 && !s.is(source.getBlock())) continue;
        reserved.add(b);
        route.seams.computeIfAbsent(bore.row,k->new ArrayList<>()).add(b);
        queue.add(b);
        if(hits.size()<MAX_HITS && hits.stream().noneMatch(h->h.at(route).equals(b)))
          mark(bore.row,hit.lateral,hit.along,hit.y,s);
      }
    }
  }
  int[] select(ServerPlayer p) {
    candidates.sort(Comparator.comparingInt(Candidate::priority).reversed()
        .thenComparing(Comparator.comparingInt(Candidate::count).reversed())
        .thenComparingInt(c->c.bore.depth));
    var reserved=new HashSet<BlockPos>();
    for(var candidate:candidates) {
      var b=candidate.bore;
      if(route.bores[b.row]!=null || reserved.size()+b.depth>policy.budget) continue;
      boolean overlap=false;
      for(int i=1;i<=b.depth;i++) if(reserved.contains(b.at(route,i))) overlap=true;
      if(overlap) continue;
      route.bores[b.row]=b;
      for(int i=1;i<=b.depth;i++) reserved.add(b.at(route,i));
      if(policy.follow) trace(p,b,reserved);
    }
    route.volume.addAll(reserved);
    int[] report=new int[hits.size()*2];
    int next=0;
    for(var h:hits) {
      report[next++]=h.code() | (reserved.contains(h.at(route))?128:0);
      report[next++]=h.state;
    }
    return report;
  }
}
