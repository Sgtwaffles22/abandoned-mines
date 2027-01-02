package terramines;

import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The dock owns a separate set of four fixed parts bins. Work is charged once on completion. */
public final class CrawlerService {
  private static final ModConfigSpec.Builder CONFIG=new ModConfigSpec.Builder();
  static final ModConfigSpec.IntValue RATE=CONFIG.comment(
      "XL8 wear multiplier. 0 disables wear and servicing. 1 is normal. Higher values wear parts faster.")
      .defineInRange("xl8WearRate",0,0,10);

  public enum Part {
    TEETH("Teeth",4000), SHOES("Tracks",2000), FLUID("Hydraulics",6000), GREASE("Grease",24000);
    final int life;
    public final String label;
    Supplier<Item> item;
    Part(String label,int life) { this.label=label; this.life=life; }
    public Item item() { return item.get(); }
  }
  private static final Part[] PARTS=Part.values();
  static void register(DeferredRegister<Item> items,ModContainer mod) {
    LegacyData.copyConfig();
    mod.registerConfig(ModConfig.Type.SERVER,CONFIG.build());
    for(var part:PARTS) part.item=items.register("xl8_"+part.name().toLowerCase(Locale.ROOT),()->new Item(new Item.Properties()));
  }

  public static final int DURATION=60;
  private final CrawlerMotor motor;
  private final int[] wear=new int[4], stock=new int[4];
  private int current=-1, ticks, rate;
  private boolean manual;
  private int paint=-1, stripes;
  private String company="";
  private float oldArms,arms;
  CrawlerService(CrawlerMotor motor) { this.motor=motor; }

  public int color() { return paint; }
  public int stripes() { return stripes; }
  public String company() { return company; }
  public String number() { return motor.machine().toString().substring(0,6).toUpperCase(Locale.ROOT); }
  public boolean enabled() { return rate>0; }
  public boolean busy() { return current>=0; }
  public int health(int i) {
    if(wear[i]==0) return 100;
    return Math.min(99,100-(int)(100L*wear[i]/capacity(i)));
  }
  public int minimum() { return Math.min(Math.min(health(0),health(1)),Math.min(health(2),health(3))); }
  public float arms(float t) { return oldArms+(arms-oldArms)*t; }
  public int servicing() { return current; }
  public double travel(float reach) {
    double work=switch(current) { case 0->8.45; case 1->5.6; case 2->6.75; default->3.5; };
    return 2.3+(work-2.3)*reach;
  }
  public float progress() { return (float)ticks/DURATION; }
  public int count(int i) { return stock[i]; }
  public int rate() { return rate; }
  public boolean automatic() { return !manual; }
  private static int capacity(int i) { return PARTS[i].life*100; }
  public boolean due() { return enabled() && minimum()<=25; }
  float efficiency() { return enabled() && minimum()==0?.5f:1; }

  private void add(Part part,int amount) {
    if(rate==0 || amount<=0) return;
    int i=part.ordinal();
    int before=health(i);
    wear[i]=Math.min(capacity(i),wear[i]+amount*rate);
    if(health(i)!=before) motor.sync();
    else motor.setChanged();
  }
  void cut() { add(Part.TEETH,100); add(Part.FLUID,100); }
  void stroke() { add(Part.FLUID,1000); }
  void moving(double distance) { add(Part.SHOES,(int)Math.round(distance*100)); }
  void running() { add(Part.GREASE,100); }

  private final ItemStackHandler bins=new ItemStackHandler(4) {
    @Override public boolean isItemValid(int i,ItemStack stack) {
      return !motor.isRemoved() && motor.phase()!=CrawlerMotor.Phase.EMPTY
          && stack.is(PARTS[i].item()) && stack.isComponentsPatchEmpty();
    }
    @Override protected void onContentsChanged(int i) {
      stock[i]=getStackInSlot(i).getCount();
      if(motor.getLevel()!=null) motor.sync();
    }
  };
  // Preserve all cargo slots for upward extraction. Parts are insert-only to automation.
  final IItemHandler port=new IItemHandler() {
    public int getSlots() { return 4+motor.output.getSlots(); }
    public int getSlotLimit(int i) { return i<4?64:motor.output.getSlotLimit(i-4); }
    public boolean isItemValid(int i,ItemStack stack) { return i<4 && bins.isItemValid(i,stack); }
    public ItemStack getStackInSlot(int i) { return i<4?bins.getStackInSlot(i).copy():motor.output.getStackInSlot(i-4); }
    public ItemStack insertItem(int i,ItemStack stack,boolean simulate) {
      return i<4?bins.insertItem(i,stack,simulate):stack;
    }
    public ItemStack extractItem(int i,int n,boolean simulate) {
      return i<4?ItemStack.EMPTY:motor.output.extractItem(i-4,n,simulate);
    }
  };

  static boolean accepts(ItemStack stack) {
    for(var part:PARTS) if(stack.is(part.item())) return true;
    return stack.getItem() instanceof DyeItem || stack.is(Items.NAME_TAG) && stack.has(DataComponents.CUSTOM_NAME);
  }
  String use(ServerPlayer p,ItemStack stack) {
    if(!motor.allowed(p) || motor.phase()==CrawlerMotor.Phase.EMPTY) return "Install your XL8 first";
    for(var part:PARTS) if(stack.is(part.item())) {
      int i=part.ordinal();
      int n=stack.getCount()-bins.insertItem(i,stack.copy(),false).getCount();
      if(n==0) return "Use standard parts and check bin space";
      stack.consume(n,p);
      return part.label+" in dock  "+stock[i];
    }
    if(!motor.ready() || busy()) return "Park before changing the livery";
    if(stack.getItem() instanceof DyeItem dye) {
      paint=dye.getDyeColor()==DyeColor.YELLOW?-1:dye.getDyeColor().getTextureDiffuseColor();
    } else {
      String name=stack.getHoverName().getString().strip();
      company=name.substring(0,name.offsetByCodePoints(0,Math.min(16,name.codePointCount(0,name.length()))));
    }
    stack.consume(1,p);
    motor.sync();
    return "XL8 "+number()+"  "+company;
  }

  void collect(ServerPlayer p) {
    for(int i=0;i<4;i++) if(current!=i && stock[i]>0)
      p.getInventory().placeItemBackInInventory(bins.extractItem(i,64,false));
  }
  void drop() {
    for(int i=0;i<4;i++) if(stock[i]>0)
      Block.popResource(motor.getLevel(),motor.getBlockPos(),bins.extractItem(i,64,false));
  }
  void toggleAuto() { manual=!manual; motor.sync(); }
  void changeStripes() {
    if(motor.ready() && !busy()) { stripes=(stripes+1)%3; motor.sync(); }
  }
  private boolean available() {
    return enabled() && motor.gantry() && motor.parked() && !motor.paused() && motor.getSpeed()!=0;
  }
  boolean start(boolean requested) {
    if(!available() || busy() || !requested && manual) return false;
    int slot=-1;
    for(int i=0;i<4;i++) {
      if(stock[i]==0 || wear[i]==0 || !requested && health(i)>25) continue;
      if(slot<0 || health(i)<health(slot)) slot=i;
    }
    if(slot<0) return false;
    current=slot;
    ticks=0;
    motor.sync();
    return true;
  }
  void tick() {
    int setting=RATE.get();
    if(rate!=setting) { rate=setting; motor.sync(); }
    if(!busy()) {
      if(due()) start(false);
      return;
    }
    if(!available() || stock[current]==0) {
      current=-1;
      ticks=0;
      motor.sync();
      return;
    }
    ticks++;
    if(ticks==DURATION) {
      int slot=current;
      current=-1;
      ticks=0;
      if(!bins.extractItem(slot,1,false).isEmpty()) wear[slot]=0;
      motor.sync();
    } else if(ticks%5==0) motor.sync();
    else motor.setChanged();
  }
  void animate() {
    oldArms=arms;
    float target=busy()?Math.clamp(Math.min(ticks,DURATION-ticks)/15f,0,1):0;
    arms=net.minecraft.util.Mth.approach(arms,target,.1f);
  }

  CompoundTag summary() {
    var t=new CompoundTag();
    t.putIntArray("Health",new int[]{health(0),health(1),health(2),health(3)});
    t.putIntArray("Stock",stock.clone());
    for(int i=0;i<4;i++) if(wear[i]>0 && stock[i]>0) t.putBoolean("Parts",true);
    t.putBoolean("Available",available());
    t.putInt("Rate",rate);
    t.putBoolean("Manual",manual);
    t.putInt("Repair",current+1);
    t.putInt("Ticks",ticks);
    t.putString("Company",company);
    t.putInt("Stripe",stripes);
    return t;
  }
  void write(CompoundTag root,HolderLookup.Provider access,boolean packet) {
    var t=summary();
    t.putInt("Paint",paint);
    t.putIntArray("Wear",wear.clone());
    if(!packet) t.put("Bins",bins.serializeNBT(access));
    root.put("XL8Service",t);
  }
  void read(CompoundTag root,HolderLookup.Provider access,boolean packet) {
    var t=root.getCompound("XL8Service");
    int[] saved=t.getIntArray("Wear"), counts=t.getIntArray("Stock");
    if(!packet) {
      var inv=t.getCompound("Bins").copy();
      inv.putInt("Size",4);
      bins.deserializeNBT(access,inv);
    }
    for(int i=0;i<4;i++) {
      wear[i]=saved.length==4?Math.clamp(saved[i],0,capacity(i)):0;
      stock[i]=packet && counts.length==4?counts[i]:bins.getStackInSlot(i).getCount();
    }
    rate=packet?t.getInt("Rate"):0;
    manual=t.getBoolean("Manual");
    ticks=Math.clamp(t.getInt("Ticks"),0,DURATION-1);
    current=Math.clamp(t.getInt("Repair"),0,4)-1;
    paint=t.contains("Paint")?t.getInt("Paint"):-1;
    stripes=Math.clamp(t.getInt("Stripe"),0,2);
    company=t.getString("Company");
  }
}
