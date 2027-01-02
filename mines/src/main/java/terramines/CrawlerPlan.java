package terramines;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** A bounded job, shared by the camera preview and the server. Length starts at the parked tool. */
public record CrawlerPlan(int length, int rise, boolean twin, boolean cycle, boolean paired,
                          int height, int bias, boolean prep) {
  // Height zero preserves legacy single-pass jobs, including partially cut saves.
  public CrawlerPlan(int length,int rise,boolean twin,boolean cycle,boolean paired) {
    this(length,rise,twin,cycle,paired,0,0,false);
  }
  public boolean area() { return height!=0; }
  public int passes() { return 1+(area() && twin?1:0)+(height==6?1:0); }
  public boolean crown(int pass) { return height==6 && pass==passes()-1; }
  public String stage(int pass) { return crown(pass)?"Roof":pass==0?"Pilot":"Widen"; }
  public CrawlerPlan passPlan(int pass) {
    if (!area() || pass==passes()-1) return this;
    return pass==0 ? new CrawlerPlan(length,rise,false,true,false,5,0,prep)
        : new CrawlerPlan(length,rise,true,true,paired,5,bias,prep);
  }

  public CrawlerPlan(int length,int rise,boolean twin,boolean cycle) {
    this(length,rise,twin,cycle,false);
  }
  public int shift() { return paired?2:bias*2; }
  public static final CrawlerPlan DEFAULT = new CrawlerPlan(8,0,false,false);

  public static boolean valid(int length,int rise) {
    return length>=8 && length<=64 && length%8==0 && Math.abs((long)rise)<=length/8;
  }
  public CrawlerPlan {
    if (paired && !twin || !valid(length,rise)
        || height!=0 && (height<5 || height>6 || !cycle)
        || height==0 && (prep || bias!=0) || bias < -1 || bias > 1
        || bias!=0 && (!twin || paired)) throw new IllegalArgumentException("Invalid XL8 cut");
  }
  public int radius() { return twin?4:2; }
  public int width() { return 2*radius()+1; }

  /** Same 32+16 split, anchor flats, stepped bed and extra headroom as TrackPlanner/TunnelPlan. */
  public record Slice(int floor,int height) {}
  public Slice slice(int i) {
    int clearance=i<=0?5:Math.max(5,height);
    if (rise==0 || i<=0) return new Slice(0,clearance);
    if (i>length) return new Slice(rise,clearance);
    int first=Math.min(32,length);
    int dy=Math.round((float)rise*first/length);
    boolean second=i>first;
    int step=second?i-first:i;
    var tip=new SurveyMenu.Tip(BlockPos.ZERO,Direction.NORTH,twin,0);
    var route=new SurveyMenu.Route(tip,second?length-first:first,Direction.NORTH,second?rise-dy:dy);
    boolean curves=MineTrack.get().narrow() || area() && MineEquipment.AVAILABLE;
    boolean span=route.rise()!=0 && curves && step>1 && step<route.rampEnd();
    int bed=span?route.bedHeight(step):route.height(step);
    boolean slope=span || !curves && (route.height(step+1)>bed || route.height(step-1)>bed);
    return new Slice((second?dy:0)+bed,clearance+(slope?1:0));
  }
}
