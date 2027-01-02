package terramines.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import terramines.*;
import java.io.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.*;

public final class CrawlerRenderer implements BlockEntityRenderer<CrawlerMotor> {
  private record Part(boolean lift,int axis,float x,float y,float z,float[] mesh) {}
  private record Model(RenderType type,Part[] parts) {}
  // Leave the full input column free for the dock's upper, rear and lower vaults.
  // Move the drum and its fairlead together, staying inside the five-block berth.
  private static final double DRUM_X = 1.6 + 14.5 / 16;
  private final Model dock, borer;

  public CrawlerRenderer(BlockEntityRendererProvider.Context context) {
    dock = read("dock");
    borer = read("borer");
  }
  private static Model read(String stem) {
    var path = "terra_mines:xl8/" + stem;
    try (var stream = Minecraft.getInstance().getResourceManager().open(ResourceLocation.parse(path+".mesh"));
         var data = new DataInputStream(new BufferedInputStream(stream))) {
      Part[] parts = new Part[data.readInt()];
      for (int i=0;i<parts.length;i++) {
        var part = new Part(data.readBoolean(),data.readByte(),data.readFloat(),data.readFloat(),data.readFloat(),
            new float[data.readInt()]);
        parts[i] = part;
        for (int j=0;j<part.mesh.length;j++) part.mesh[j] = data.readFloat();
      }
      return new Model(RenderType.entityCutoutNoCull(ResourceLocation.parse(path+".png")),parts);
    } catch (IOException e) { throw new IllegalStateException(path,e); }
  }
  private static void mesh(PoseStack stack,VertexConsumer vertices,Part part,int light,int color) {
    var pose=stack.last();
    float[] a=part.mesh;
    for (int i=0;i<a.length;i+=8)
      vertices.addVertex(pose,a[i],a[i+1],a[i+2]).setColor(color).setUv(a[i+3],a[i+4])
          .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,a[i+5],a[i+6],a[i+7]);
  }

  // A shoe follows two straight runs and a semicircle around each end sprocket.
  private static void belt(PoseStack stack,VertexConsumer v,Part part,int light,double travel) {
    final double radius=7./15, length=16./3, arc=Math.PI*radius, loop=2*(length+arc);
    final int shoes=42;
    for (int i=0;i<shoes;i++) {
      double u=((travel%loop)+loop+loop*i/shoes)%loop;
      double angle, z;
      if (u<length) { angle=0; z=u; }
      else if (u<length+arc) { angle=(u-length)/radius; z=length; }
      else if (u<2*length+arc) { angle=Math.PI; z=2*length+arc-u; }
      else { angle=Math.PI+(u-2*length-arc)/radius; z=0; }
      stack.pushPose();
      stack.translate(0,part.y+radius*Math.cos(angle),part.z+z+radius*Math.sin(angle));
      stack.mulPose(Axis.XP.rotation((float)angle));
      stack.translate(0,-part.y-radius,-part.z);
      mesh(stack,v,part,light,-1);
      stack.popPose();
    }
  }

  // Nine wraps across the barrel. The guide follows the last winding both ways.
  private static double guide(double payout,int range) { return Math.clamp(payout/range,0,1)*1.2-.6; }

  private void draw(PoseStack stack,MultiBufferSource buffers,Model m,int light,CrawlerMotor be,float partial,
                    double travel,double turn,double payout,float input) {
    var vertices=buffers.getBuffer(m.type);
    boolean powered=(m==dock?be.getSpeed():be.driveSpeed())!=0, flash=powered && !be.parked() && be.phase()!=CrawlerMotor.Phase.EMPTY
        && be.getLevel().getGameTime()%16<7;
    float feed=be.feed(partial), lift=be.lift(partial), pads=be.pads(partial), sleeve=be.sleeve(partial);
    float vibration=be.cuttingBlock()?(float)Math.sin((be.getLevel().getGameTime()+partial)*2)*.018f:0;
    for (Part part:m.parts) {
      double run=travel+turn*part.x;
      stack.pushPose();
      if (part.axis==19 || part.axis==8 || part.axis==1 && part.y<1) {
        stack.translate(0,be.trackOffset(part.x>0,partial),0);
        stack.mulPose(Axis.XP.rotationDegrees(-be.trackAngle(part.x>0,partial)));
        if (part.axis==8) { belt(stack,vertices,part,light,run); stack.popPose(); continue; }
      }
      switch (part.axis) {
        case 20 -> stack.translate(0,0,feed);
        case 2,21 -> stack.translate(vibration,lift,feed);
        case 22 -> stack.translate(0,.42,0);
        case 23 -> stack.translate(0,.42,-sleeve);
        case 24 -> stretch(stack,1,1,1+feed/.28f,0,1.98f);
        case 25 -> stretch(stack,1,1+pads,1,.37f,0);
        case 26 -> stack.translate(0,-.17*pads,0);
        case 27 -> stretch(stack,1,1,1+sleeve/.12f,0,-3.88f);
      }
      boolean winding=part.axis>=9 && part.axis<=17;
      if (part.axis==18) stack.translate(guide(payout,be.capacity()),0,0);
      if (winding || part.axis==28 || part.axis>=1 && part.axis<=3) {
        stack.translate(part.x,part.y,part.z);
        if (part.axis==2) stack.mulPose(Axis.ZP.rotationDegrees(be.visualSpin(partial)));
        else if (part.axis==28) stack.mulPose(Axis.XP.rotation(input));
        else if (winding || part.axis==3) {
          stack.mulPose(Axis.XP.rotation((float)(-payout/.71)));
          if (winding) {
            float wrap=(float)Math.clamp(payout*9/be.rack().range()-(part.axis-9),0,1);
            stack.scale(1,1-.22f*wrap,1-.22f*wrap);
          }
        } else stack.mulPose(Axis.XP.rotation((float)(run/(7./15))));
        stack.translate(-part.x,-part.y,-part.z);
      }
      boolean on=switch(part.axis) {
        case 4 -> be.lights();
        case 5 -> flash;
        case 6 -> powered;
        case 7 -> powered && be.reversing();
        default -> false;
      };
      mesh(stack,vertices,part,on ? LightTexture.FULL_BRIGHT : light,part.axis>=4 && part.axis<=7 && !on ? 0xff595959 : -1);
      stack.popPose();
    }
  }

  private static void stretch(PoseStack stack,float sx,float sy,float sz,float y,float z) {
    stack.translate(0,y,z);
    stack.scale(sx,sy,sz);
    stack.translate(0,-y,-z);
  }

  private static void cable(VertexConsumer v,PoseStack.Pose pose,Vec3 from,Vec3 to,int light,double time,double speed) {
    Vec3 axis=to.subtract(from);
    double len=axis.length();
    if (len<.01) return;
    Vec3 horizontal=new Vec3(axis.z,0,-axis.x).normalize();
    if (horizontal.lengthSqr()<.01) horizontal=new Vec3(1,0,0);
    Vec3 vertical=axis.cross(horizontal).normalize();
    Vec3[] rim=new Vec3[8];
    for(int i=0;i<8;i++) rim[i]=horizontal.scale(.075*Math.cos(i*Math.PI/4)).add(vertical.scale(.075*Math.sin(i*Math.PI/4)));
    double tension=Math.clamp(speed,0,1);
    double sag=Math.min(.88,len*len*.012)*(1-.72*tension+.035*Math.sin(time*.18));
    Vec3 prev=to;
    int segments=Math.max(10,(int)Math.ceil(len*8));
    for (int k=1;k<=segments;k++) {
      double t=(double)k/segments, wave=4*t*(1-t);
      Vec3 curr=to.lerp(from,t).add(0,-sag*wave,0)
          .add(horizontal.scale(wave*speed*.075*Math.sin(time*.36-k*.18)));
      boolean stripe=k<3 || k>=segments-1 || k%16==0;
      // Isolate each ring with degenerate vertices in the shared triangle strip.
      for(int n=-1;n<=18;n++) {
        int j=Math.clamp(n,0,17);
        Vec3 r=rim[(j/2)%8];
        var point=(j%2==0?prev:curr).add(r);
        int shade=(int)(r.y*140);
        v.addVertex(pose,(float)point.x,(float)point.y,(float)point.z)
            .setColor((stripe?244:48)+shade,(stripe?164:49)+shade,(stripe?35:55)+shade,255).setLight(light);
      }
      prev=curr;
    }
  }
  public boolean shouldRenderOffScreen(CrawlerMotor be) { return true; }
  @Override public int getViewDistance() { return 176; }
  public AABB getRenderBoundingBox(CrawlerMotor be) {
    var at = be.position();
    var box=new AABB(be.getBlockPos()).minmax(new AABB(at,at));
    if(be.route()!=null) for(int bend:be.route().bends) box=box.minmax(new AABB(be.route().center[bend]));
    if(be.sideTarget()!=null) box=box.minmax(new AABB(be.sideTarget()));
    box=box.minmax(new AABB(be.tip()));
    return box.inflate(6);
  }
  // Use the same kit geometry on the machine and in the player's inventory.
  private static void module(CrawlerMotor be,CrawlerRack.Module part,PoseStack pose,MultiBufferSource buffers,
      int light,double x,double y,double z,float width,float height,float depth) {
    if (!be.rack().has(part)) return;
    pose.pushPose();
    pose.translate(x,y,z);
    pose.scale(width,height,depth);
    Minecraft.getInstance().getItemRenderer().renderStatic(new net.minecraft.world.item.ItemStack(part.item()),
        net.minecraft.world.item.ItemDisplayContext.NONE,light,OverlayTexture.NO_OVERLAY,pose,buffers,be.getLevel(),0);
    pose.popPose();
  }

  // The hydraulic takeoff pivots from the cutter hub. Keep the final spindle
  // horizontal so it enters the one-block opening even on a graded route.
  private static void lateral(CrawlerMotor be,PoseStack pose,MultiBufferSource buffers,int light,
                              Vec3 body,float partial) {
    var route=be.route();
    var target=be.sideTarget();
    int row=(int)be.offset()+1;
    if(route==null || target==null || row>route.length) return;
    var origin=Vec3.atBottomCenterOf(be.getBlockPos());
    var center=route.center[row];
    var axis=route.direction[row].getClockWise();
    if(target.distSqr(center.relative(axis))>target.distSqr(center.relative(axis.getOpposite())))
      axis=axis.getOpposite();
    var pivot=Vec3.atCenterOf(center.atY(target.getY())).subtract(origin);
    var hub=body.add(0,2,0).add(be.forward().scale(3.4));
    var bit=Vec3.atCenterOf(target).subtract(origin).relative(axis,-.70);
    ram(pose,buffers,light,hub,pivot,.32f);
    ram(pose,buffers,light,pivot,bit,.21f);
    pose.pushPose();
    pose.translate(bit.x,bit.y,bit.z);
    pose.mulPose(axis.getRotation());
    pose.mulPose(Axis.YP.rotationDegrees(be.visualSpin(partial)));
    pose.scale(.77f,.7f,.77f);
    Minecraft.getInstance().getItemRenderer().renderStatic(new net.minecraft.world.item.ItemStack(CrawlerRack.Module.BIT.item()),
        net.minecraft.world.item.ItemDisplayContext.NONE,light,OverlayTexture.NO_OVERLAY,pose,buffers,be.getLevel(),0);
    pose.popPose();
  }
  private static void ram(PoseStack pose,MultiBufferSource buffers,int light,Vec3 start,Vec3 end,float size) {
    var diff=end.subtract(start);
    if(diff.length()<.05) return;
    pose.pushPose();
    pose.translate(start.x,start.y,start.z);
    pose.mulPose(new org.joml.Quaternionf().rotationTo(0,1,0,(float)diff.x,(float)diff.y,(float)diff.z));
    pose.scale(size,(float)diff.length(),size);
    pose.translate(-.5,0,-.5);
    Minecraft.getInstance().getBlockRenderer().renderSingleBlock(net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState(),
        pose,buffers,light,OverlayTexture.NO_OVERLAY);
    pose.popPose();
  }

  public void render(CrawlerMotor be,float partial,PoseStack stack,MultiBufferSource buffers,int light,int overlay) {
    float inputAngle=KineticInputs.renderInput(be,be.facing().getClockWise(),stack,buffers,light);
    stack.pushPose();
    stack.translate(.5,0,.5);
    var mc=Minecraft.getInstance();
    if(be.phase()==CrawlerMotor.Phase.EMPTY && mc.player!=null && mc.level==be.getLevel()
        && mc.player.isHolding(CrawlerDock.KIT.get()) && be.getBlockPos().closerToCenterThan(mc.player.position(),16)) {
      var origin=be.getBlockPos();
      var end=be.tip().relative(be.facing().getCounterClockWise(),2).above(5);
      var start=origin.relative(be.facing().getOpposite());
      var berth=new AABB(start.subtract(origin)).minmax(new AABB(end.subtract(origin))).move(-.5,.01,-.5);
      var lines=buffers.getBuffer(RenderType.lines());
      LevelRenderer.renderLineBox(stack,lines,berth,1f,.72f,.08f,1f);
      var input=new AABB(origin.relative(be.facing().getClockWise()).subtract(origin)).move(-.5,.01,-.5);
      LevelRenderer.renderLineBox(stack,lines,input,.2f,.9f,1f,1f);
    }
    if(mc.player!=null && mc.player.isHolding(CrawlerDock.UNLOADER.get().asItem()) && be.getBlockPos().closerToCenterThan(mc.player.position(),18)) {
      var target=new AABB(be.unloaderPos().subtract(be.getBlockPos())).move(-.5,0,-.5);
      LevelRenderer.renderLineBox(stack,buffers.getBuffer(RenderType.lines()),target.inflate(.015),.12f,1f,.82f,1f);
    }
    Vec3 body=be.visualPosition(partial).subtract(Vec3.atBottomCenterOf(be.getBlockPos()));
    float angle=be.visualYaw(partial),pitch=be.visualPitch(partial);
    Vec3 from=Vec3.ZERO.relative(be.facing().getCounterClockWise(),DRUM_X - 7.0/12).relative(be.facing(),1.20).add(0,.72,0);
    Vec3 to=body.add(0,.08,0).add(new Vec3(-.917,1.58,-3.94)
        .xRot((float)Math.toRadians(-pitch)).yRot((float)Math.toRadians(-angle)));
    double payout=be.phase()==CrawlerMotor.Phase.EMPTY?0:Math.max(0,from.distanceTo(to)-1.01);
    // Guide shoes unfold behind the reel. Do not project a chord through uncut rock at bends.
    var route=be.route();

    if(route!=null) payout=Math.max(0,be.offset()+be.signedTravelDelta()*(partial-1));
    if(be.wireless()) payout=0;
    from=from.relative(be.facing().getCounterClockWise(),guide(payout,be.capacity()));
    stack.pushPose();
    stack.mulPose(Axis.YP.rotationDegrees(-be.facing().toYRot()));
    IndustrialRig.dock(stack,buffers,be,light,partial);
    stack.translate(DRUM_X,0,0);
    draw(stack,buffers,dock,light,be,partial,0,0,payout,inputAngle);
    module(be,CrawlerRack.Module.REEL,stack,buffers,light,-.7,2.38,-.28,1.26f,.85f,.84f);
    stack.popPose();
    if (be.phase() != CrawlerMotor.Phase.EMPTY) {
      if(!be.wireless() && route!=null) {
        var origin=Vec3.atBottomCenterOf(be.getBlockPos());
        for(int i=8;i<=route.length;i+=8) {
          var foot=route.center[i];
          if(!be.getLevel().hasChunkAt(foot)) continue;
          var state=be.getLevel().getBlockState(foot);
          boolean overhead=be.getLevel().getBlockState(foot.above(5)).is(CrawlerDock.HANGER.get());
          if(!overhead && !(state.getBlock() instanceof terramines.CableGuide)) continue;
          var point=Vec3.atBottomCenterOf(foot).subtract(origin).add(0,overhead?5.5:.68,0);
          cable(buffers.getBuffer(RenderType.leash()),stack.last(),from,point,light,be.getLevel().getGameTime()+partial,
              Math.min(1,Math.abs(be.signedTravelDelta())*10));
          from=point;
        }
      }
      if(!be.wireless()) cable(buffers.getBuffer(RenderType.leash()),stack.last(),from,to,light,be.getLevel().getGameTime()+partial,
          Math.min(1,Math.abs(be.signedTravelDelta())*10+be.turnDelta()*.25));
      if (Minecraft.getInstance().screen instanceof CrawlerView view)
        view.drawCut(be,stack,buffers);
      lateral(be,stack,buffers,light,body,partial);
      stack.translate(body.x,body.y+.08,body.z);
      stack.mulPose(Axis.YP.rotationDegrees(-angle));
      stack.mulPose(Axis.XP.rotationDegrees(-pitch));
      int local=LevelRenderer.getLightColor(be.getLevel(),net.minecraft.core.BlockPos.containing(be.position().add(0,3,0)));
      draw(stack,buffers,borer,local,be,partial,be.visualTravel(partial),Math.toRadians(angle-be.facing().toYRot()),0,0);
      IndustrialRig.body(stack,buffers,be,local,partial);
      float working=be.building() && !be.paused()?(float)Math.abs(Math.sin(be.visualTravel(partial)*Math.PI)):0;
      module(be,CrawlerRack.Module.TRACK,stack,buffers,local,0,.88-.14*working,-3.76,2.14f,1.35f,1.2f);
      for(int side:new int[]{-1,1}) {
        module(be,CrawlerRack.Module.FRAME,stack,buffers,local,1.78*side,1.86+.15*working,-1.8,.62f,1.48f+.3f*working,1.45f);
        module(be,CrawlerRack.Module.CARGO,stack,buffers,local,1.35*side,2.8,-2.77,1.15f,1.18f,1.5f);
      }
      if (be.rack().has(CrawlerRack.Module.BIT)) {
        stack.pushPose();
        stack.translate(0,1.94+be.lift(partial),3.83+be.feed(partial));
        stack.mulPose(Axis.ZP.rotationDegrees(be.visualSpin(partial)));
        stack.mulPose(Axis.XP.rotationDegrees(90));
        module(be,CrawlerRack.Module.BIT,stack,buffers,local,0,0,0,.94f,.67f,1.02f);
        stack.popPose();
      }
    }
    stack.popPose();
  }
}
