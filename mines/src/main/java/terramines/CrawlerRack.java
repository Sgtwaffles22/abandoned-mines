package terramines;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The dock owns fitted hardware and construction stock. Neither goes into the discharge port. */
public final class CrawlerRack {
  public enum Module {
    TRACK("Track"), FRAME("Arms"), CARGO("Cargo"), BIT("Bit"), REEL("Reel"),
    VEIN("Vein"), SILK("Silk"), FORTUNE("Fortune"), CRUSHER("Crush");
    public final String label;
    private Supplier<Item> item;
    Module(String label) { this.label=label; }
    public Item item() { return item.get(); }
  }
  public enum Supply {
    RAIL, GIRDER, LIGHT, BRICK, SLATE, GLASS, WALK, RELAY;
    public static final List<Supply> BASIC=List.of(RAIL,GIRDER,LIGHT);
    public Item item() {
      return switch (this) {
        case RAIL -> track().east().getBlock().asItem();
        case GIRDER -> MineEquipment.part("metal_girder").getBlock().asItem();
        case LIGHT -> Items.GLOWSTONE;
        case BRICK -> Items.STONE_BRICKS;
        case SLATE -> Items.DEEPSLATE_BRICKS;
        case GLASS -> Items.GLASS;
        case WALK -> Items.POLISHED_ANDESITE;
        case RELAY -> CrawlerDock.RELAY.get();
      };
    }
  }
  static MineTrack track() { return MineTrack.get().narrow()?MineTrack.get():MineTrack.surface(); }
  static void register(DeferredRegister<Item> items) {
    for (var mod:Module.values()) mod.item=items.register("xl8_"+mod.name().toLowerCase(Locale.ROOT),
        ()->new Item(new Item.Properties().stacksTo(1)));
  }
  static Module module(ItemStack stack) {
    for (var mod:Module.values()) if (stack.is(mod.item())) return mod;
    return null;
  }
  static Supply supply(ItemStack stack) {
    for (var s:Supply.values()) if (stack.is(s.item())) return s;
    return null;
  }

  private static final TagKey<Item> SPOIL=TagKey.create(Registries.ITEM,ResourceLocation.parse("terra_mines:xl8_spoil"));
  private final EnumSet<Module> fitted=EnumSet.noneOf(Module.class);
  private final ItemStackHandler store=new ItemStackHandler(36);
  private final int[] totals=new int[Supply.values().length];
  private boolean lay;
  private int spacing,output,delay;
  public boolean has(Module m) { return fitted.contains(m); }
  public boolean rails() { return lay && has(Module.TRACK); }
  public int spacing() { return has(Module.FRAME)?spacing:0; }
  public int output() { return output; }
  public boolean builds() { return rails() || spacing()>0; }
  public int count(Supply s) { return totals[s.ordinal()]; }
  public int range() { return has(Module.REEL)?64:48; }
  void toggle(Module m) {
    if (!fitted.remove(m)) fitted.add(m);
    if (m==Module.TRACK) lay=has(m);
    if (m==Module.FRAME) spacing=has(m)?8:0;
  }
  void toggleRails() { if (has(Module.TRACK)) lay=!lay; }
  void cycleFrames() {
    if (has(Module.FRAME)) spacing=switch(spacing) { case 4->8; case 8->16; case 16->0; default->4; };
  }
  void cycleOutput() { output=(output+1)%4; }

  void write(CompoundTag t,HolderLookup.Provider access,boolean packet) {
    for (var mod:Module.values()) t.putBoolean("XL8_"+mod.name(),has(mod));
    t.putBoolean("LayTrack",lay);
    t.putInt("FrameInterval",spacing);
    t.putInt("Discharge",output);
    if (packet) t.putIntArray("BuildCounts",totals);
    else t.put("BuildStock",store.serializeNBT(access));
  }
  void read(CompoundTag t,HolderLookup.Provider access,boolean packet) {
    fitted.clear();
    for (var mod:Module.values()) if (t.getBoolean("XL8_"+mod.name())) fitted.add(mod);
    lay=t.getBoolean("LayTrack");
    spacing=t.getInt("FrameInterval");
    output=t.getInt("Discharge");
    if (packet) {
      var counts=t.getIntArray("BuildCounts");
      Arrays.fill(totals,0);
      System.arraycopy(counts,0,totals,0,Math.min(counts.length,totals.length));
    } else {
      if (t.contains("BuildStock")) { var saved=t.getCompound("BuildStock").copy(); saved.putInt("Size",36); store.deserializeNBT(access,saved); }
      recount();
    }
  }
  private void recount() {
    Arrays.fill(totals,0);
    for (int i=0;i<store.getSlots();i++) {
      var stack=store.getStackInSlot(i);
      if (stack.isEmpty()) continue;
      var s=supply(stack);
      if (s!=null) totals[s.ordinal()]+=stack.getCount();
    }
  }
  void empty(java.util.function.Consumer<ItemStack> give) { collect(give,false); }
  void collect(java.util.function.Consumer<ItemStack> give,boolean keepRelays) {
    for(int i=0;i<store.getSlots();i++) {
      if (keepRelays && store.getStackInSlot(i).is(Supply.RELAY.item())) continue;
      var stack=store.extractItem(i,64,false);
      if (!stack.isEmpty()) give.accept(stack);
    }
    recount();
  }
  void drop(java.util.function.Consumer<ItemStack> give) {
    empty(give);
    for (var mod:fitted) give.accept(new ItemStack(mod.item()));
    fitted.clear();
  }
  int deposit(ItemStack stack) {
    var rest=ItemHandlerHelper.insertItemStacked(store,stack.copy(),false);
    int n=stack.getCount()-rest.getCount();
    stack.shrink(n);
    recount();
    return n;
  }

  // Sort can stage a stack from the supply vault. Reserve room for other part types.
  private int request(Supply s,int deficit) {
    if(output!=3 || s==Supply.RELAY || deficit>=64) return deficit;
    int free=0;
    for(int i=0;i<store.getSlots();i++) if(store.getStackInSlot(i).isEmpty()) free++;
    return free>Supply.values().length ? 64 : deficit;
  }
  boolean gather(ServerPlayer p,CrawlerMotor be,Supply s,int required) {
    var l=p.serverLevel();
    if (count(s)>=required) return true;
    var above=be.getBlockPos().above();
    if (!l.mayInteract(p,above) || p.blockActionRestricted(l,above,p.gameMode.getGameModeForPlayer())) return false;
    var input=l.getCapability(Capabilities.ItemHandler.BLOCK,above,Direction.DOWN);
    if (input==null || l.getBlockEntity(above) instanceof CrawlerMotor) return false;
    for (int i=0;i<input.getSlots() && count(s)<required;i++) {
      if (!input.getStackInSlot(i).is(s.item())) continue;
      int deficit=required-count(s);
      int amount=l.getBlockState(above).is(MineEquipment.part("item_vault").getBlock())?request(s,deficit):deficit;
      var sample=input.extractItem(i,amount,true);
      if (!sample.is(s.item()) || !ItemHandlerHelper.insertItemStacked(store,sample.copy(),true).isEmpty()) continue;
      var taken=input.extractItem(i,sample.getCount(),false);
      if (taken.isEmpty()) continue;
      deposit(taken);
      if (!taken.isEmpty()) Block.popResource(l,above,taken);
      be.sync();
    }
    return count(s)>=required;
  }
  void pay(int[] cost) {
    for (var s:Supply.values()) {
      if (s.ordinal()>=cost.length) break;
      int remaining=cost[s.ordinal()];
      for (int i=0;remaining>0 && i<store.getSlots();i++)
        if (store.getStackInSlot(i).is(s.item())) remaining-=store.extractItem(i,remaining,false).getCount();
    }
    recount();
  }

  // Transfer only the accepted count. Full or absent vaults leave their cargo aboard.
  void unload(ServerLevel l,CrawlerMotor be) {
    if (output==0 || !be.parked() || be.items()==0 || be.linked() || --delay>0) return;
    delay=4;
    var vault=MineEquipment.part("item_vault").getBlock();
    var out=be.output;
    for(int i=0;i<out.getSlots();i++) {
      var stack=out.getStackInSlot(i);
      if (stack.isEmpty()) continue;
      var dir=output==3 && supply(stack)!=null?Direction.UP:
          output>=2 && stack.is(SPOIL)?be.facing().getOpposite():Direction.DOWN;
      var pos=be.getBlockPos().relative(dir);
      if (!SurveyMenu.loaded(l,pos) || !l.getBlockState(pos).is(vault)) continue;
      var handler=l.getCapability(Capabilities.ItemHandler.BLOCK,pos,dir.getOpposite());
      if (handler==null) continue;
      int sent=stack.getCount()-ItemHandlerHelper.insertItemStacked(handler,stack.copy(),false).getCount();
      if (sent>0) { out.extractItem(i,sent,false); return; }
    }
  }
}
