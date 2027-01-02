package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
import static terramines.CrawlerRack.Supply.*;
import terramines.CrawlerRack.Supply;

/** Bounded route instructions. Positions, corners and costs are derived afresh at the dock. */
public final class CrawlerRoute {
  public static final int LIMIT=128, MAX_LEGS=8, HEIGHT=6;
  public static final String[] MATERIALS={"Bare","Brick","Slate","Glass"};
  public record Leg(int turn,int length,int rise) {}
  public enum Pattern {
    CUSTOM("Custom"), STRIP("Strip"), ROOM("Room + pillar"), QUARRY("Quarry"),
    SPIRAL("Spiral"), BRANCH("Branch"), STAIRS("Stairs"), PIT("Open pit"), VEIN("Veins"), RAIL("Rail");
    public boolean layered() { return this==QUARRY || this==PIT; }
    public boolean advanced() { return ordinal()>=4; }
    public final String label;
    Pattern(String label) { this.label=label; }
    public boolean wide() { return this==ROOM || layered() || this==BRANCH; }
    public List<Leg> path(int run,int size,boolean left) {
      if(run<16 || run>32 || run%8!=0 || size<2 || size>4 || this==STRIP && size>3
          || layered() && (size-1)*8>run)
        throw new IllegalArgumentException("Allow 8 m per quarry level drop");
      if(this==SPIRAL) {
        int t=left?-1:1;
        return List.of(new Leg(0,32,-3),new Leg(t,32,-2),new Leg(t,32,-2),new Leg(t,16,0),new Leg(t,16,-1));
      }
      if(this==STAIRS) return List.of(new Leg(0,run,-run/8));
      List<Leg> path=new ArrayList<>();
      path.add(new Leg(0,run,0));
      if(this==STRIP) for(int lane=1;lane<size;lane++) {
        int turn=(lane%2==1)==left?-1:1;
        path.add(new Leg(turn,16,0));
        path.add(new Leg(turn,run,0));
      }
      return path;
    }
  }
  public record Spec(boolean twin,boolean walks,boolean seal,int wall,int floor,int roof,List<Leg> legs,OreSurvey.Policy ore,
                     Pattern pattern,int size,boolean left) {
    public Spec(boolean twin,boolean walks,boolean seal,int wall,int floor,int roof,List<Leg> legs,OreSurvey.Policy ore) {
      this(twin,walks,seal,wall,floor,roof,legs,ore,Pattern.CUSTOM,2,false);
    }
    public Spec pattern(Pattern p,int run,int n,boolean mirror) {
      boolean bare=p.layered();
      var policy=bare?OreSurvey.Policy.OFF:p==Pattern.VEIN?
          new OreSurvey.Policy(6,64,ore.focus(),ore.only(),true):ore;
      return new Spec(p==Pattern.RAIL || !p.wide() && p!=Pattern.SPIRAL && twin,
          p==Pattern.RAIL || !bare && walks,!bare && seal,p.wide()?0:wall,bare?0:floor,bare?0:roof,
          p.path(run,n,mirror),policy,p,n,mirror);
    }
    public int layers() { return pattern.layered()?size:1; }
    public Spec(boolean twin,boolean walks,boolean seal,int wall,int floor,int roof,List<Leg> legs) {
      this(twin,walks,seal,wall,floor,roof,legs,OreSurvey.Policy.OFF);
    }
    public Spec {
      legs=List.copyOf(legs);
      if (legs.isEmpty() || legs.size()>MAX_LEGS || Math.min(wall,Math.min(floor,roof))<0
          || Math.max(wall,Math.max(floor,roof))>3) throw new IllegalArgumentException("Invalid finishes or route size");
      if(pattern==Pattern.CUSTOM ? (size!=2 || left) :
          !legs.equals(pattern.path(legs.getFirst().length,size,left)) || pattern.wide() && (twin || wall!=0)
          || pattern==Pattern.SPIRAL && twin || pattern==Pattern.RAIL && !twin
          || pattern.layered() && (walks || seal || floor!=0 || roof!=0 || ore.depth()!=0))
        throw new IllegalArgumentException("Invalid mining pattern");
      int sum=0;
      for (int i=0;i<legs.size();i++) {
        Leg a=legs.get(i);
        if (a.turn< -1 || a.turn>1 || i==0 && a.turn!=0 || a.length<8 || a.length>32 || a.length%8!=0)
          throw new IllegalArgumentException("Use 8 to 32 m legs. Start straight.");
        sum+=a.length;
        int clear=a.length-(a.turn==0?0:7)-(i+1<legs.size() && legs.get(i+1).turn!=0?7:0);
        if (clear<1) throw new IllegalArgumentException("Leave 16 m between bends");
        if (Math.abs((long)a.rise)>clear/8) throw new IllegalArgumentException("Allow 8 m per rise plus 7 m per bend");
      }
      if(sum>LIMIT) throw new IllegalArgumentException("Maximum route length is 128 m");
    }
    public int length() { return legs.stream().mapToInt(Leg::length).sum(); }
    public byte[] encode() {
      byte[] data=new byte[7+legs.size()*3];
      data[0]=(byte)((twin?1:0)|(walks?2:0)|(seal?4:0));
      data[1]=(byte)(wall | (size-2)<<2 | (pattern.ordinal()>>2)<<4);data[2]=(byte)floor;data[3]=(byte)roof;
      // Low two pattern bits and the mirror flag retain the Beta 24 wire and save format.
      data[0]|=8 | ((pattern.ordinal()&3)<<4) | (left?64:0);
      data[4]=(byte)ore.depth(); data[5]=(byte)ore.budget();
      data[6]=(byte)(ore.focus() | (ore.follow()?64:0) | (ore.only()?128:0));
      int i=7;
      for (var a:legs) { data[i++]=(byte)a.turn; data[i++]=(byte)a.length; data[i++]=(byte)a.rise; }
      return data;
    }
    public static Spec decode(byte[] data) {
      if (data.length<7 || data.length>31 || data.length%3!=1) throw new IllegalArgumentException("Invalid XL8 route");
      List<Leg> legs=new ArrayList<>();
      boolean modern=(data[0]&8)!=0;
      var ore=modern?new OreSurvey.Policy(data[4],data[5],data[6]&63,data[6]<0,(data[6]&64)!=0):OreSurvey.Policy.OFF;
      for(int i=modern?7:4;i<data.length;i+=3) legs.add(new Leg(data[i],data[i+1],data[i+2]));
      int pattern=((data[0]>>4)&3) | ((data[1]&0xf0)>>2);
      if(pattern>=Pattern.values().length || data[0]<0) throw new IllegalArgumentException("Invalid XL8 pattern");
      return new Spec((data[0]&1)!=0,(data[0]&2)!=0,(data[0]&4)!=0,data[1]&3,data[2],data[3],legs,ore,
          Pattern.values()[pattern],2+((data[1]>>2)&3),(data[0]&64)!=0);
    }
  }
  public final Spec spec;
  public final int length,radius,layer;
  public boolean lastLayer() { return layer+1==spec.layers(); }
  CrawlerRoute nextLayer() { return new CrawlerRoute(tip,direction[0],shift!=0,spec,layer+1); }
  public final BlockPos[] center;
  public final Direction[] direction;
  public final List<Integer> nodes=new ArrayList<>();
  public final Set<Integer> bends=new TreeSet<>();
  public final Set<BlockPos> volume=new HashSet<>();
  final Set<BlockPos> bed=new HashSet<>();
  final List<Row> rows=new ArrayList<>();
  final int[] spans;
  final OreSurvey.Bore[] bores;
  final Map<Integer,List<BlockPos>> seams=new TreeMap<>();
  int stroke(OreSurvey.Bore b) { return b.depth()+seams.getOrDefault(b.row(),List.of()).size(); }
  OreSurvey.Hit relativeHit(OreSurvey.Bore bore,BlockPos pos) {
    var delta=pos.subtract(center[bore.row()]);
    var d=direction[bore.row()].getClockWise();
    return new OreSurvey.Hit(bore.row(),delta.getX()*d.getStepX()+delta.getZ()*d.getStepZ(),
        delta.getX()*d.getStepZ()-delta.getZ()*d.getStepX(),delta.getY(),true,0);
  }
  boolean inReach(OreSurvey.Bore bore,OreSurvey.Hit h) {
    int depth=h.lateral()*bore.sign()-radius;
    return h.y()>=1 && h.y()<=4 && depth>1 && depth<=12 && Math.abs(h.along())<=4;
  }
  int[] saveSeams() {
    return seams.entrySet().stream().flatMapToInt(e->e.getValue().stream()
        .mapToInt(pos->relativeHit(bores[e.getKey()],pos).code())).toArray();
  }
  void restoreSeams(int[] data) {
    if(!spec.ore.follow()) return;
    int budget=spec.ore.budget()-Arrays.stream(bores).filter(Objects::nonNull).mapToInt(OreSurvey.Bore::depth).sum();
    for(int code:data) {
      var h=OreSurvey.Hit.read(code,0);
      if(h.row()>length || --budget<0) break;
      var b=bores[h.row()];
      if(b==null || !inReach(b,h)) continue;
      var pos=h.at(this);
      if(volume.contains(pos)) continue;
      var branch=seams.computeIfAbsent(h.row(),k->new ArrayList<>());
      if(pos.distManhattan(b.at(this,b.depth()))!=1 && branch.stream().noneMatch(n->n.distManhattan(pos)==1)) continue;
      branch.add(pos);
      volume.add(pos);
    }
  }
  int[] readings=new int[0];
  int[] sideFootprint() {
    var cuts=java.util.stream.IntStream.builder();
    for(var bore:bores) if(bore!=null) for(int step=1;step<=stroke(bore);step++)
      cuts.add(relativeHit(bore,bore.at(this,step)).code());
    return cuts.build().toArray();
  }
  int[] saveBores() {
    return Arrays.stream(bores).filter(Objects::nonNull).mapToInt(OreSurvey.Bore::code).toArray();
  }
  void restoreBores(int[] codes) {
    int remaining=spec.ore().budget();
    for(int code:codes) {
      var b=OreSurvey.Bore.decode(code);
      if(b.row()<1 || b.row()>length || chamber[b.row()] || b.y()<1 || b.y()>4
          || b.depth()<1 || b.depth()>spec.ore().depth() || (remaining-=b.depth())<0) continue;
      bores[b.row()]=b;
      for(int step=1;step<=b.depth();step++) volume.add(b.at(this,step));
    }
  }
  final boolean[] chamber;
  private final int shift;
  private final BlockPos tip;
  public static final class Row {
    public final List<BlockPos> bases=new ArrayList<>();
    public Set<BlockPos> lining() { return Collections.unmodifiableSet(shell.keySet()); }
    final Map<BlockPos,Supply> shell=new LinkedHashMap<>();
    final Set<BlockPos> edges=new LinkedHashSet<>();
    final List<BlockPos> cells=new ArrayList<>();
  }
  public Row row(int i) { return rows.get(i); }
  public int relays(int base) { return Math.max(0,(length-base+31)/32); }
  public int capacity(int base) { return base+32*relays(base); }
  public boolean relayAt(int i,int base) { return i>=base-8 && i<length-8 && (i-base+8)%32==0; }
  public boolean guideAt(int i) { return i>0 && (i%8==0 || bends.contains(i)); }
  public int finalY() { return spec.layers()>1?tip.getY()-spec.layers()+1:center[length].getY(); }
  public int cells() {
    // Count the union of all layers, not the swept air on repeated passes.
    int cells=0;
    for(int i=1;i<=length;i++) {
      cells+=row(i).cells.size();
      for(var b:row(i).bases) cells+=depthAt(i,b);
    }
    return cells;
  }
  private int depthAt(int i,BlockPos base) {
    int last=spec.layers()-1;
    if(spec.pattern==Pattern.PIT) last=Math.min(last,9-base.distManhattan(center[i]));
    return drop(i,last);
  }
  private static int drop(int row,int layer) { return Math.min(layer,(row+6)/8); }
  public static Supply material(int i) {
    return switch(i) {case 1->BRICK;case 2->SLATE;case 3->GLASS;default->null;};
  }
  public CrawlerRoute(BlockPos tip,Direction facing,boolean paired,Spec spec) {
    this(tip,facing,paired,spec,0);
  }
  CrawlerRoute(BlockPos tip,Direction facing,boolean paired,Spec spec,int layer) {
    if(layer<0 || layer>=spec.layers()) throw new IllegalArgumentException("Invalid quarry layer");
    this.layer=layer;
    this.tip=tip;
    this.spec=spec;
    shift=paired && spec.twin?2:0;
    radius=spec.pattern==Pattern.PIT?9-layer:spec.pattern==Pattern.ROOM?5+spec.size:spec.pattern==Pattern.QUARRY?6:spec.twin?4:2;
    length=spec.length();
    center=new BlockPos[length+1];
    direction=new Direction[length+1];
    chamber=new boolean[length+1];
    spans=new int[length+1];
    bores=new OreSurvey.Bore[length+1];
    Arrays.fill(spans,1);
    for (int i=0;i<=length;i++) rows.add(new Row());
    direction[0]=facing;
    center[0]=tip.relative(facing.getClockWise(),shift);
    int n=0;
    // Flat approaches give each pair of Create curve anchors its own track blocks.
    for(int k=0;k<spec.legs.size();k++) {
      Leg a=spec.legs.get(k);
      var d=direction[n];
      if (a.turn!=0) {
        bends.add(n);
        d=a.turn<0?d.getCounterClockWise():d.getClockWise();
        Arrays.fill(chamber,n-5,n+6,true);
        span(n-6,n+6);
      }
      int lo=a.turn!=0?8:1,hi=a.length-(k+1<spec.legs.size() && spec.legs.get(k+1).turn!=0?7:0);
      if (a.rise!=0) span(n+lo,n+hi);
      for(int i=1;i<=a.length;i++) {
        double t=Math.clamp((i-lo)/(double)Math.max(1,hi-lo),0,1);
        int y=(int)Math.floor(a.rise*t+1e-6);
        center[n+i]=center[n].relative(d,i).above(y);
        direction[n+i]=d;
      }
      n+=a.length;
      nodes.add(n);
    }
    // Each quarry pass takes another metre below the previous floor, with a shared approach.
    if(layer>0) {
      span(1,layer*8);
      for(int i=1;i<=length;i++) center[i]=center[i].below(drop(i,layer));
    }
    // An eleven-square turning bay clears the rear corners during a pivot.
    // Excavate the full bay before the body swivels. Each column belongs to one row only.
    Map<Long,Integer> owner=new HashMap<>();
    for(int i=-10;i<=0;i++) for(int x=-5;x<=5;x++)
      owner.put(key(center[0].relative(facing,i).relative(facing.getClockWise(),x)),i);
    for(int i=1;i<=length;i++) {
      if(chamber[i]) continue;
      int wing=spec.pattern==Pattern.BRANCH && (i+5)%8<3?spec.size*2:0;
      boolean west=(((i+5)/8)%2==1)==spec.left;
      for(int x=-radius-(west?wing:0);x<=radius+(west?0:wing);x++) {
        if(spec.pattern==Pattern.ROOM && Math.abs(x)>=3 && Math.abs(x)<3+spec.size
            && Math.floorMod(i-4,8)<spec.size) continue;
        column(owner,i,center[i].relative(direction[i].getClockWise(),x));
      }
    }
    for(int bend:bends) for(int z=-5;z<=5;z++) for(int x=-5;x<=5;x++)
      column(owner,bend-5+(z+5)/2,center[bend].relative(direction[bend],z).relative(direction[bend].getClockWise(),x));
    for(int i=1;i<=length;i++) for(var b:row(i).bases) {
      boolean edge=false;
      for(var d:Direction.Plane.HORIZONTAL) {
        var outside=b.relative(d);
        Integer other=owner.get(key(outside));
        if(other!=null) {
          if(other>0 && (Math.abs(other-i)>12 || Math.abs(center[other].getY()-b.getY())>1))
            throw new IllegalArgumentException("Leave more room between legs");
          if(other<=0 && i>1) throw new IllegalArgumentException("Route returns into berth");
          continue;
        }
        boolean end=i==length && d==direction[i];
        if(!end) edge=true;
        for(int y=0;y<HEIGHT;y++) {
          var side=outside.above(y);
          if(!end) row(i).edges.add(side);
          if(!end && spec.wall!=0) row(i).shell.put(side,material(spec.wall));
        }
      }
      if(spec.walks && edge) row(i).shell.put(b.below(),WALK);
      else if(spec.floor!=0) row(i).shell.put(b.below(),material(spec.floor));
      if(spec.roof!=0) row(i).shell.put(b.above(HEIGHT),material(spec.roof));
    }
    // Shared inside corners are lined once.
    Set<BlockPos> claimed=new HashSet<>();
    for(var r:rows) {
      r.shell.keySet().removeIf(b->!claimed.add(b));
      volume.addAll(r.shell.keySet());
      volume.addAll(r.edges);
    }
    for(int i=-9;i<=0;i++) for(int x=-2;x<=2;x++) {
      var b=tip.relative(facing,i).relative(facing.getClockWise(),x);
      bed.add(b);
      for(int h=0;h<4;h++) volume.add(b.above(h));
    }
  }
  private void span(int a,int b) {
    spans[a]=b-a+1;
    Arrays.fill(spans,a+1,b+1,0);
  }
  private static long key(BlockPos b) { return BlockPos.asLong(b.getX(),0,b.getZ()); }
  private void column(Map<Long,Integer> owner,int i,BlockPos b) {
    if(owner.put(key(b),i)!=null) throw new IllegalArgumentException("Route crosses itself or the dock");
    var row=row(i);
    row.bases.add(b);
    bed.add(b);
    if(spec.layers()>1) for(int h=0;h<=depthAt(i,b);h++) {
      var lower=new BlockPos(b.getX(),tip.getY()-h,b.getZ());
      bed.add(lower);
      volume.add(lower.below());
      volume.add(lower.above(HEIGHT));
    }
    volume.add(b.below());
    volume.add(b.above(HEIGHT));
    for(int h=0;h<HEIGHT;h++) {
      row.cells.add(b.above(h));
      volume.add(b.above(h));
    }
  }
  public Vec3 point(double step) {
    if(step<=0) return Vec3.atBottomCenterOf(tip).relative(direction[0],step);
    int i=Math.min(length-1,(int)step);
    var v=Vec3.atBottomCenterOf(center[i]).lerp(Vec3.atBottomCenterOf(center[i+1]),step-i);
    return v.relative(direction[0].getClockWise(),-shift*Math.max(0,1-step/6));
  }
  public Vec3 position(double offset) { return point(offset-3.5); }
  public float yaw(double offset) {
    double at=offset-3.5;
    int i=Math.clamp((int)Math.ceil(at),0,length);
    for(int bend:bends) if(Math.abs(at-bend)<=1.5) {
      int sign=direction[bend].getClockWise()==direction[bend+1]?1:-1;
      return direction[bend].toYRot()+sign*90*(float)((at-bend+1.5)/3);
    }
    return direction[i].toYRot();
  }
  public float pitch(double offset) {
    return (float)Math.toDegrees(Math.atan2(point(offset-1.5).y-point(offset-7).y,5.5));
  }
}
