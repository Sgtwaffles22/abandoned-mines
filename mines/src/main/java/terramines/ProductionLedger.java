package terramines;

import com.simibubi.create.Create;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** One district per mine placement tile. Count the output once, before it changes hands. */
final class ProductionLedger extends SavedData {
  private final Set<Long> completedRooms=new HashSet<>();
  boolean roomsDone(BlockPos bench) { return completedRooms.contains(bench.asLong()); }
  void finishRooms(BlockPos bench) { if(completedRooms.add(bench.asLong())) setDirty(); }

  private final Map<Long,Totals> districts=new HashMap<>();
  private final Map<UUID,Manifest> trains=new HashMap<>();
  static ProductionLedger get(ServerLevel level) {
    return level.getDataStorage().computeIfAbsent(new Factory<>(ProductionLedger::new,ProductionLedger::load),"terra_mines_production");
  }
  static long district(BlockPos pos) {
    int size=MineWorks.TILE*16;
    return ChunkPos.asLong(Math.floorDiv(pos.getX(),size),Math.floorDiv(pos.getZ(),size));
  }
  static final class Totals {
    long blocks,ore,items,express,pony,stationItems,stationOre;
    final long[] stamps=new long[60], ores=new long[60], drops=new long[60];
    void record(long tick,boolean vein,int count) {
      long minute=tick/1200;
      int i=Math.floorMod(minute,60);
      if(stamps[i]!=minute) { stamps[i]=minute; ores[i]=drops[i]=0; }
      blocks++;
      items+=count;
      drops[i]+=count;
      if(vein) { ore++; ores[i]++; }
    }
    CompoundTag summary(long tick) {
      var t=new CompoundTag();
      long[] trend=new long[12],yield=new long[12];
      for(int i=0;i<60;i++) {
        long age=tick/1200-stamps[i];
        if(age>=0 && age<60) { trend[11-(int)age/5]+=ores[i]; yield[11-(int)age/5]+=drops[i]; }
      }
      t.putLongArray("Trend",trend);
      t.putLongArray("Yield",yield);
      t.putLong("Blocks",blocks); t.putLong("Ore",ore); t.putLong("Items",items);
      t.putLong("StationItems",stationItems); t.putLong("StationOre",stationOre);
      t.putLong("Express",express); t.putLong("Pony",pony);
      return t;
    }
  }
  void cut(long tick,BlockPos origin,boolean ore,int count) {
    districts.computeIfAbsent(district(origin),k->new Totals()).record(tick,ore,count);
    setDirty();
  }
  void drill(BlockPos origin,boolean ore,int count) {
    var d=districts.computeIfAbsent(district(origin),k->new Totals());
    d.stationItems+=count;
    if(ore) d.stationOre++;
    setDirty();
  }
  CompoundTag summary(long tick,BlockPos pos) {
    var d=districts.get(district(pos));
    return (d==null?new Totals():d).summary(tick);
  }
  // Never infer deliveries across reloads, missing storage, disassembly or different stops.
  private static final class Manifest {
    final long district;
    final boolean express;
    UUID stop;
    long previous;
    Manifest(long d,boolean e) { district=d; express=e; }
  }
  void watch(BlockPos origin,UUID id,boolean express) {
    if(trains.putIfAbsent(id,new Manifest(district(origin),express))==null) setDirty();
  }
  static void tick(LevelTickEvent.Post event) {
    if(event.getLevel() instanceof ServerLevel l && l.dimension()==net.minecraft.world.level.Level.OVERWORLD
        && l.getGameTime()%5==0) get(l).observe();
  }
  private void observe() {
    trains.forEach((id,m)->{
      var train=Create.RAILWAYS.trains.get(id);
      if(train==null || train.invalid || train.derailed || train.getCurrentStation()==null
          || train.carriages.size()<2) { m.stop=null;return; }
      long total=0;
      for(int i=1;i<train.carriages.size();i++) {
        var storage=train.carriages.get(i).storage;
        if(storage==null || storage.getMountedItems()==null) { m.stop=null;return; }
        var cargo=storage.getMountedItems();
        for(int j=0;j<cargo.getSlots();j++) total+=cargo.getStackInSlot(j).getCount();
      }
      sample(id,train.getCurrentStation().getId(),total);
    });
  }
  void sample(UUID id,UUID station,long total) {
    var m=trains.get(id);
    if(station.equals(m.stop) && total<m.previous) {
      var d=districts.computeIfAbsent(m.district,k->new Totals());
      if(m.express) d.express+=m.previous-total; else d.pony+=m.previous-total;
      setDirty();
    }
    m.stop=station; m.previous=total;
  }
  @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider) {
    tag.putLongArray("ControlRooms",completedRooms.stream().mapToLong(Long::longValue).toArray());
    var list=new ListTag();
    districts.forEach((key,d)->{
      var t=new CompoundTag();
      t.putLong("District",key); t.putLong("Blocks",d.blocks); t.putLong("Ore",d.ore);
      t.putLong("StationItems",d.stationItems); t.putLong("StationOre",d.stationOre);
      t.putLong("Items",d.items); t.putLong("Express",d.express); t.putLong("Pony",d.pony);
      t.putLongArray("Minutes",d.stamps.clone()); t.putLongArray("Ores",d.ores.clone()); t.putLongArray("Drops",d.drops.clone());
      list.add(t);
    });
    tag.put("Districts",list);
    var fleet=new ListTag();
    trains.forEach((id,m)->{
      var t=new CompoundTag(); t.putUUID("Train",id); t.putLong("District",m.district);
      t.putBoolean("Express",m.express); fleet.add(t);
    });
    tag.put("Fleet",fleet);
    return tag;
  }
  static ProductionLedger load(CompoundTag tag,HolderLookup.Provider provider) {
    var log=new ProductionLedger();
    for(long pos:tag.getLongArray("ControlRooms")) log.completedRooms.add(pos);
    for(var entry:tag.getList("Districts",Tag.TAG_COMPOUND)) {
      var t=(CompoundTag)entry;
      var d=new Totals();
      d.blocks=t.getLong("Blocks"); d.ore=t.getLong("Ore"); d.items=t.getLong("Items");
      d.stationItems=t.getLong("StationItems"); d.stationOre=t.getLong("StationOre");
      d.pony=t.getLong("Pony"); d.express=t.getLong("Express");
      restore(d.stamps,t.getLongArray("Minutes")); restore(d.ores,t.getLongArray("Ores")); restore(d.drops,t.getLongArray("Drops"));
      log.districts.put(t.getLong("District"),d);
    }
    for(var entry:tag.getList("Fleet",Tag.TAG_COMPOUND)) {
      var t=(CompoundTag)entry;
      if(t.hasUUID("Train")) log.trains.put(t.getUUID("Train"),new Manifest(t.getLong("District"),t.getBoolean("Express")));
    }
    return log;
  }
  private static void restore(long[] to,long[] from) { System.arraycopy(from,0,to,0,Math.min(from.length,to.length)); }
}
