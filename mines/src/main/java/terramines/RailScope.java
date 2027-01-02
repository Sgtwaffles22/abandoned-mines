package terramines;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.track.ITrackBlock;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Slow scan of loaded track geometry, fast sampling of aspects and bogeys. */
final class RailScope {
  private static final int R=70,S=2*R+1;
  private final BitSet rails=new BitSet(S*S),known=new BitSet(S*S);
  private final List<BlockPos> signals=new ArrayList<>();
  private long expires;
  private BlockPos center;
  private int index(BlockPos p) {
    int x=p.getX()-center.getX()+R,z=p.getZ()-center.getZ()+R;
    return x<0 || z<0 || x>=S || z>=S || Math.abs(p.getY()-center.getY())>3?-1:x+S*z;
  }
  private void scan(ServerLevel l) {
    rails.clear();known.clear();signals.clear();
    int minX=center.getX()-R,minZ=center.getZ()-R;
    var at=new BlockPos.MutableBlockPos();
    for(int cx=minX>>4;cx<=(minX+2*R)>>4;cx++) for(int cz=minZ>>4;cz<=(minZ+2*R)>>4;cz++) {
      var chunk=l.getChunkSource().getChunkNow(cx,cz);
      if(chunk==null) continue;
      for(var be:chunk.getBlockEntities().values())
        if(be instanceof SignalBlockEntity && signals.size()<256 && index(be.getBlockPos())>=0) signals.add(be.getBlockPos());
      for(int x=Math.max(minX,cx*16);x<=Math.min(minX+2*R,cx*16+15);x++)
        for(int z=Math.max(minZ,cz*16);z<=Math.min(minZ+2*R,cz*16+15);z++) {
          int i=x-minX+S*(z-minZ);
          known.set(i);
          for(int dy=-1;dy<=1;dy++)
            if(chunk.getBlockState(at.set(x,center.getY()+dy,z)).getBlock() instanceof ITrackBlock) { rails.set(i);break; }
        }
    }
    expires=l.getGameTime()+100;
  }
  void write(ServerLevel l,BlockPos pos,CompoundTag t) {
    if(!pos.equals(center) || l.getGameTime()>=expires) { center=pos;scan(l); }
    t.putLong("Center",pos.asLong());
    t.putLongArray("Rails",rails.toLongArray()); t.putLongArray("Known",known.toLongArray());
    var heads=new ArrayList<Integer>();
    for(var at:signals) if(SurveyMenu.loaded(l,at) && l.getBlockEntity(at) instanceof SignalBlockEntity head) {
      int i=index(head.edgePoint.getGlobalPosition());
      if(i>=0) heads.add(i | (switch(head.getState()) { case GREEN->1;case YELLOW->2;case RED->3;default->0; })<<16);
    }
    t.putIntArray("Signals",heads);
    var cars=new ArrayList<Integer>();
    for(var train:Create.RAILWAYS.trains.values()) {
      if(train.graph==null || train.invalid || train.derailed) continue;
      boolean first=true;
      for(var car:train.carriages) {
        if(cars.size()>=256) break;
        var w=CreateTraffic.wheel(l,train.graph,car.leadingBogey().leading());
        if(w==null) continue;
        int i=index(BlockPos.containing(w));
        if(i<0) continue;
        if(first) {
          String name=train.name.getString();
          t.putString("Unit"+i,name.substring(0,Math.min(name.length(),36)));
        }
        cars.add(i | (first?65536:0));
        first=false;
      }
    }
    t.putIntArray("Wheels",cars);
  }
}
