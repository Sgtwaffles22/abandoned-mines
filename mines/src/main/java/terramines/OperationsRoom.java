package terramines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.AABB;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Coordinates are relative to the centre of the instrument wall, facing the tracks. */
final class OperationsRoom {
  static final int SURFACE=5, UNDERGROUND=6;
  private final MineWorks.Site site;
  private final boolean surface;
  private final int cx,base,back;
  private final Map<BlockPos,BlockState> plan=new LinkedHashMap<>();
  private final BlockState steel,brick,window,trim,deck;
  private final String roof;
  final BlockPos sign;

  static BlockPos console(MineWorks.Site s,boolean surface) {
    return surface?s.at(-13*s.freightSide(),s.top()+4,7):s.at(s.surveyX(),s.bottom(),0);
  }

  OperationsRoom(MineWorks.Site site,int stage) {
    this.site=site;
    surface=stage==SURFACE;
    var center=site.local(console(site,surface));
    cx=center.getX(); base=center.getY(); back=center.getZ()-2;
    steel=part("industrial_iron_block",POLISHED_DEEPSLATE);
    brick=part(switch(site.kind()) {
      case PINE->"small_ochrum_bricks"; case COPPER->"small_crimsite_bricks"; case FLOOD->"cut_tuff_bricks";
    },DEEPSLATE_BRICKS);
    roof=switch(site.kind()) {
      case PINE->"waxed_weathered_copper_shingle"; case COPPER->"waxed_exposed_copper_shingle";
      case FLOOD->"waxed_oxidized_copper_shingle";
    };
    window=part(site.kind()==MineWorks.Kind.PINE?"spruce_window":"industrial_iron_window",GLASS);
    trim=part("polished_cut_limestone",CALCITE);
    deck=part("cut_deepslate_bricks",DEEPSLATE_BRICKS);
    if(surface) raisedPlatform(-site.freightSide());
    shell(surface?4:3);
    instruments();
    sign=site.at(cx,base+3,back+7);
    put(0,3,7,SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING,Direction.SOUTH));
  }

  private static BlockState part(String id,Block fallback,String... properties) {
    return MineEquipment.stock(id,fallback,properties);
  }
  private void put(int x,int y,int z,BlockState block) {
    plan.put(site.at(cx+x,base+y,back+z),site.orient(block));
  }
  private void put(int x,int y,int z,Block block) { put(x,y,z,block.defaultBlockState()); }

  private void raisedPlatform(int side) {
    // Keep the wing doors, paired siding signals and full train clearance open.
    for(int x=-4;x<=4;x++) for(int z=0;z<=6;z++) {
      boolean post=Math.abs(x)==4 && (z==0 || z==6);
      if(post) {
        put(x,-4,z,deck);
        for(int y=-3;y<-1;y++) put(x,y,z,part("metal_girder",POLISHED_DEEPSLATE));
      }
      put(x,-1,z,Math.abs(x)==4 || z==0 || z==6?steel:part("polished_cut_andesite",POLISHED_ANDESITE));
    }
    // Two clear lanes from the platform, directly outside the signal at u=18, z=11.
    for(int z=6;z>=1;z--) {
      int rise=Math.min(6-z,3);
      for(int u=6;u<=7;u++) {
        for(int t=0;t<rise;t++) put(u*side,t-4,z,deck);
        put(u*side,rise-4,z,z>=3?DEEPSLATE_BRICK_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH):steel);
        for(int t=1;t<=3;t++) put(u*side,rise-4+t,z,AIR);
      }
      if(z==6) continue; // Existing train signal
      for(int t=0;t<=rise;t++) put(5*side,t-4,z,brick);
      if(z>=3) {
        put(5*side,rise-3,z,steel);
        if(z==5) put(5*side,rise-2,z,LANTERN);
      } else {
        put(5*side,-1,z,steel);
        for(int t=0;t<=2;t++) put(5*side,t,z,AIR);
      }
    }
    for(int u=5;u<=7;u++) {
      put(u*side,-1,0,steel);
      put(u*side,0,0,brick);
    }
    put(7*side,1,0,LANTERN);
  }

  private void shell(int radius) {
    for(int x=-radius;x<=radius;x++) for(int z=0;z<=6;z++) {
      boolean side=Math.abs(x)==radius, end=z==0 || z==6;
      boolean door=surface?x==-radius*site.freightSide() && (z==1 || z==2):z==6 && Math.abs(x)<=1;
      for(int y=0;y<=3;y++) {
        BlockState block=AIR.defaultBlockState();
        if((side || end) && !(door && y<3)) {
          boolean pillar=side && end || z==6 && Math.abs(x)==2;
          block=pillar?(y==0?deck:brick):y==0?steel:y==3?trim:window;
        }
        put(x,y,z,block);
      }
      if(surface) {
        int rise=Math.min(z,6-z);
        for(int y=4;y<4+rise;y++)
          put(x,y,z,side?(z==3 && y==5?window:brick):y==4?deck:AIR.defaultBlockState());
        put(x,4+rise,z,z==3?part(roof+"s",DEEPSLATE_TILES):
            part(roof+"_stairs",DEEPSLATE_TILE_STAIRS,"facing",z<3?"south":"north"));
      } else put(x,4,z,side || end?deck:steel);
    }
    for(int dx:new int[]{-2,2}) put(dx,3,4,LANTERN.defaultBlockState().setValue(HANGING,true));
  }

  private void instruments() {
    for(int x=-3;x<=3;x++) {
      put(x,0,0,deck);
      for(int y=1;y<=3;y++) {
        if(Math.abs(x)<3) put(x,y,0,BLACK_CONCRETE);
        else if(y==2) put(x,y,0,OCHRE_FROGLIGHT);
        else put(x,y,0,part("brass_casing",CUT_COPPER));
      }
    }
    for(int x=-2;x<=2;x++) {
      put(x,0,1,steel);
      put(x,0,2,part("andesite_casing",POLISHED_ANDESITE));
    }
    put(-1,0,2,RED_CONCRETE);
    put(-1,1,2,STONE_BUTTON.defaultBlockState().setValue(ATTACH_FACE,AttachFace.FLOOR));
    put(0,0,2,CrawlerDock.CONTROL.get().defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH));
  }

  MineWorks.Obstruction obstruction(ServerLevel level) {
    // Air in the plan reserves headroom and the access path. Never clear an existing build.
    for(var pos:plan.keySet()) {
      if(!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos))
        return new MineWorks.Obstruction(pos,false);
      var state=level.getBlockState(pos);
      if(!state.isAir() && !state.is(SNOW)) return new MineWorks.Obstruction(pos,false);
    }
    var bounds=new AABB(site.at(cx-7,base-4,back)).minmax(new AABB(site.at(cx+7,base+7,back+7)));
    for(var living:level.getEntitiesOfClass(LivingEntity.class,bounds,e->!e.isSpectator())) {
      var box=living.getBoundingBox().deflate(1e-6);
      for(var pos:BlockPos.betweenClosed(BlockPos.containing(box.minX,box.minY,box.minZ),
          BlockPos.containing(box.maxX,box.maxY,box.maxZ))) {
        var target=plan.get(pos);
        if(target!=null && !target.isAir()) return MineWorks.Obstruction.OCCUPIED;
      }
    }
    return null;
  }

  void install(ServerLevel level) {
    plan.forEach((pos,state)->{
      if(!state.isAir() || level.getBlockState(pos).is(SNOW)) level.setBlock(pos,state,18);
    });
  }
}
