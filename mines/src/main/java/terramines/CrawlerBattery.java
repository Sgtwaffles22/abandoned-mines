package terramines;

import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;

/** A removable pack. The dock owns one real stack, including any custom name. */
public final class CrawlerBattery extends Item {
  static final int FULL=20*60*10;
  CrawlerBattery() { super(new Properties().stacksTo(1)); }

  static int charge(ItemStack stack) {
    return Math.clamp(stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY)
        .copyTag().getInt("XL8Charge"),0,FULL);
  }
  static int percent(int charge) { return charge==0?0:Math.max(1,charge*100/FULL); }
  @Override public boolean isBarVisible(ItemStack stack) { return true; }
  @Override public int getBarWidth(ItemStack stack) { return Math.round(13f*charge(stack)/FULL); }
  @Override public int getBarColor(ItemStack stack) { return charge(stack)<=FULL/10?0xff6541:0x46dbab; }
  @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag) {
    lines.add(Component.literal(percent(charge(stack))+"% • 10 min at full charge"));
    lines.add(Component.literal("Use on a parked XL8 dock. Supply rotation to charge."));
    lines.add(Component.literal("Remote → M → Battery to drive without a cable."));
  }

  static final class Pack {
    private ItemStack stack=ItemStack.EMPTY;
    private int energy;
    private boolean wireless;
    boolean fitted() { return !stack.isEmpty(); }
    int percent() { return CrawlerBattery.percent(energy); }
    boolean wireless() { return wireless; }
    float drive(float shaft) { return wireless?(energy>0?96:0):shaft; }
    void insert(ItemStack held,ServerPlayer player) {
      stack=held.copyWithCount(1);
      energy=charge(stack);
      held.consume(1,player);
    }
    ItemStack release() {
      if(!fitted()) return ItemStack.EMPTY;
      var out=stack;
      CustomData.update(DataComponents.CUSTOM_DATA,out,t->t.putInt("XL8Charge",energy));
      stack=ItemStack.EMPTY;
      energy=0;
      wireless=false;
      return out;
    }
    void toggle() { if(fitted()) wireless=!wireless; }

    // Only the stationary shaft charges the pack. Never feed simulated RPM into Create.
    void tick(CrawlerMotor motor,boolean working) {
      if(!fitted()) return;
      int before=energy;
      if(motor.parked()) {
        float rpm=Math.abs(motor.getSpeed());
        if(rpm>0) energy=Math.min(FULL,energy+Math.clamp(Math.round(rpm/16),1,16));
      } else if(wireless && working && energy>0) energy--;
      if(energy==before) return;
      if(energy==FULL || energy==0 || before==0 || percent()!=CrawlerBattery.percent(before)) motor.sync();
      else motor.setChanged();
    }
    void write(CompoundTag t,HolderLookup.Provider access,boolean packet) {
      if(!fitted()) return;
      if(!packet) t.put("Battery",stack.save(access));
      t.putInt("BatteryEnergy",energy);
      t.putBoolean("Wireless",wireless);
    }
    void read(CompoundTag t,HolderLookup.Provider access,boolean packet) {
      stack=ItemStack.EMPTY;
      if(t.contains("BatteryEnergy")) {
        var cell=packet?new ItemStack(CrawlerDock.BATTERY.get()):ItemStack.parseOptional(access,t.getCompound("Battery"));
        if(cell.is(CrawlerDock.BATTERY.get())) stack=cell.copyWithCount(1);
      }
      energy=fitted()?Math.clamp(t.getInt("BatteryEnergy"),0,FULL):0;
      wireless=fitted() && t.getBoolean("Wireless");
    }
  }
}
