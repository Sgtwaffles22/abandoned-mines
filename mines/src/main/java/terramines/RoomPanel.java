package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.*;

/** The wall receives only short instrument readings. No operator, plans, positions or full IDs. */
public final class RoomPanel {
  private RoomPanel() {}
  static boolean present(ServerLevel l,BlockPos desk,Direction front) {
    var base=desk.relative(front.getOpposite(),2);
    for(int side=-2;side<=2;side++) {
      var column=base.relative(front.getClockWise(),side);
      if(!SurveyMenu.loaded(l,column)) return false;
      for(int y=1;y<=3;y++) if(!l.getBlockState(column.above(y)).is(Blocks.BLACK_CONCRETE)) return false;
    }
    return true;
  }
  static boolean pressed(ServerLevel l,BlockPos desk,Direction front) {
    var housing=desk.relative(front.getClockWise());
    if(!SurveyMenu.loaded(l,housing) || !l.getBlockState(housing).is(Blocks.RED_CONCRETE)) return false;
    var button=l.getBlockState(housing.above());
    return button.is(Blocks.STONE_BUTTON) && button.getValue(BlockStateProperties.ATTACH_FACE)==AttachFace.FLOOR
        && button.getValue(BlockStateProperties.POWERED);
  }
  public static String id(UUID id) { return id.toString().substring(0,6).toUpperCase(Locale.ROOT); }
  static CompoundTag readings(List<UUID> members,List<CrawlerMotor> machines,int pending,boolean running,boolean shared) {
    var panel=new CompoundTag();
    panel.putInt("Size",members.size());
    panel.putInt("Queue",pending);
    panel.putBoolean("Run",running);
    panel.putBoolean("Shared",shared);
    int index=0;
    for(var id:members.stream().sorted().toList()) {
      var row=new CompoundTag();
      row.putString("ID",id(id));
      panel.put("Row"+index++,row);
      var m=machines.stream().filter(v->v.machine().equals(id)).findFirst().orElse(null);
      if(m==null) { row.putString("State","Offline"); row.putBoolean("Warn",true); continue; }
      var u=CrawlerFleet.Unit.of(m);
      String state=m.paused()?"Paused":m.building()?"Fitting":m.service().busy()?"Service":m.fault()?"Fault":
          m.waitingForUnload() || m.ready() && !m.cargoClear()?"Unload":
          m.service().due()?"Parts":m.driveSpeed()==0?"Power":m.completed()?"Done":m.ready()?"Ready":switch(m.phase()) {
            case CUT -> "Cutting"; case ADVANCE -> "Advancing"; case RETURN,RETRACE -> "Returning";
            case DRIVE -> "Manual"; case REJOIN -> "Rejoining"; default -> u.state();
          };
      row.putBoolean("Online",true);
      row.putBoolean("Warn",m.fault() || m.paused() || m.service().due() || m.driveSpeed()==0);
      row.putString("State",state);
      row.putString("Job",u.job());
      row.putInt("Cut",u.total()==0?0:Math.clamp(100L*u.done()/u.total(),0,100));
      row.putInt("Fill",Math.clamp(100L*u.cargo()/Math.max(1,u.slots()),0,100));
      row.putInt("Health",m.service().enabled()?m.service().minimum():-1);
    }
    return panel;
  }
}
