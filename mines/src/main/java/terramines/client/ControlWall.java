package terramines.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import terramines.MiningStation.Console;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import static terramines.client.WorksPanel.*;

/** The console projects onto the near face of the concrete, in all four rotations. */
public final class ControlWall implements BlockEntityRenderer<Console> {
  private final Font font;
  public ControlWall(BlockEntityRendererProvider.Context c) { font=c.getFont(); }
  @Override public AABB getRenderBoundingBox(Console c) { return new AABB(c.getBlockPos()).inflate(4); }
  private void line(PoseStack pose,MultiBufferSource out,String value,int x,int y,int color) {
    font.drawInBatch(value,x,y,color,false,pose.last().pose(),out,Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
  }
  private static void part(PoseStack pose,MultiBufferSource out,Block block,float x,float y,float z,
                           float width,float height,float depth,int light) {
    pose.pushPose();
    pose.translate(x-width/2,y-height/2,z-depth/2);
    pose.scale(width,height,depth);
    Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(),pose,out,light,
        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
    pose.popPose();
  }
  private static void rotor(PoseStack pose,MultiBufferSource out,float angle,int light) {
    part(pose,out,Blocks.BLACK_CONCRETE,0,0,.026f,.84f,.84f,.045f,light);
    pose.pushPose();
    pose.mulPose(Axis.ZP.rotationDegrees(angle));
    for(int i=0;i<5;i++) {
      pose.mulPose(Axis.ZP.rotationDegrees(72));
      part(pose,out,Blocks.IRON_BLOCK,.032f,.206f,.09f,.115f,.27f,.055f,light);
      part(pose,out,Blocks.GRAY_CONCRETE,-.054f,.241f,.081f,.055f,.19f,.049f,light);
    }
    pose.popPose();
    part(pose,out,Blocks.CUT_COPPER,0,0,.125f,.18f,.18f,.09f,light);
    for(int i=-1;i<=1;i++)
      part(pose,out,Blocks.POLISHED_DEEPSLATE,0,i*.235f,.2f,.91f,.031f,.04f,light);
  }
  public void render(Console c,float t,PoseStack pose,MultiBufferSource out,int light,int overlay) {
    var data=c.wall();
    if(data.isEmpty()) return;
    var front=c.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
    pose.pushPose();
    pose.translate(.5,0,.5);
    pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
    var level=c.getLevel();
    long tick=level.getGameTime();
    for(int side:new int[]{-1,1}) {
      var at=c.getBlockPos().relative(front.getOpposite(),2).relative(front.getCounterClockWise(),side*3).above(3);
      if(!level.hasChunkAt(at) || !com.simibubi.create.AllBlocks.BRASS_CASING.has(level.getBlockState(at))) continue;
      pose.pushPose();
      pose.translate(side*3,3.5,-1.49);
      rotor(pose,out,side*((tick%360)+t)*4,light);
      if(com.simibubi.create.AllBlocks.BRASS_CASING.has(level.getBlockState(at.below(2)))) {
        boolean warn=data.getBoolean("Alarm");
        part(pose,out,Blocks.BLACK_CONCRETE,0,-2,.04f,.8f,.34f,.07f,light);
        part(pose,out,warn?(tick%20<10?Blocks.RED_CONCRETE:Blocks.RED_TERRACOTTA):
            data.getBoolean("Run")?Blocks.LIME_CONCRETE:Blocks.YELLOW_CONCRETE,0,-2,.1f,.66f,.17f,.06f,LightTexture.FULL_BRIGHT);
      }
      pose.popPose();
    }
    pose.translate(-2.5,4,-1.49);
    pose.scale(1f/64,-1f/64,1f/64);
    line(pose,out,"///  XL8    "+data.getString("Site").toUpperCase(java.util.Locale.ROOT),10,10,PAINT);
    if(data.contains("Freight")) line(pose,out,font.plainSubstrByWidth(data.getString("Freight"),295),10,159,
        data.getBoolean("Alarm")?ALERT:MUTED);
    line(pose,out,data.getBoolean("Run")?"RUNNING":"STANDBY",260,10,data.getBoolean("Run")?LIVE:GOLD);
    int[] col={10,70,146,215,252,287};
    String[] titles={"UNIT","JOB","STATE","CUT","LOAD","CARE"};
    for(int i=0;i<6;i++) line(pose,out,titles[i],col[i],31,MUTED);
    int size=data.getInt("Size");
    for(int i=0;i<8;i++) {
      int y=49+i*15;
      if(i>=size) { line(pose,out,"- - -",10,y,EDGE);continue; }
      var row=data.getCompound("Row"+i);
      line(pose,out,row.getString("ID"),10,y,GOLD);
      line(pose,out,row.getString("State"),146,y,row.getBoolean("Warn")?ALERT:LIVE);
      if(!row.getBoolean("Online")) continue;
      line(pose,out,font.plainSubstrByWidth(row.getString("Job"),72),70,y,TEXT);
      for(int k=0;k<3;k++) {
        int pct=row.getInt(k==0?"Cut":k==1?"Fill":"Health");
        line(pose,out,pct<0?"--":pct+"%",col[k+3],y,k==1 && pct>=90 || k==2 && pct>=0 && pct<=25?ALERT:TEXT);
      }
    }
    if(size==0) line(pose,out,"Open Dispatch and choose Join fleet",66,96,GOLD);
    line(pose,out,data.getBoolean("Shared")?"SHARED":"PARALLEL",10,174,PAINT);
    line(pose,out,size+" / 8  DOCKS",122,174,TEXT);
    line(pose,out,data.getInt("Queue")+" PENDING",249,174,GOLD);
    pose.popPose();
  }
}
