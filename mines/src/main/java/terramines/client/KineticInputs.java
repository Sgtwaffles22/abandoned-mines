package terramines.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import terramines.CrawlerDock;
import terramines.GeologicalStation;

/** Same shaft model, phase and signed rotation as the connected Create network. */
final class KineticInputs implements BlockEntityRenderer<GeologicalStation.Scanner> {
  static float renderInput(KineticBlockEntity be,Direction port,PoseStack pose,MultiBufferSource buffers,int light) {
    var shaft=CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF,be.getBlockState(),port);
    KineticBlockEntityRenderer.renderRotatingBuffer(be,shaft,pose,buffers.getBuffer(RenderType.solid()),light);
    // The machines' local drives turn around an axis pointing into the housing.
    float angle=KineticBlockEntityRenderer.getAngleForBe(be,be.getBlockPos(),port.getAxis());
    return angle*port.getOpposite().getAxisDirection().getStep();
  }

  @Override public void render(GeologicalStation.Scanner be,float partial,PoseStack pose,
      MultiBufferSource buffers,int light,int overlay) {
    Direction front=be.getBlockState().getValue(CrawlerDock.HORIZONTAL_FACING);
    float angle=renderInput(be,front.getOpposite(),pose,buffers,light);
    pose.pushPose();
    pose.translate(.5,0,.5);
    pose.mulPose(Axis.YP.rotationDegrees(180-front.toYRot()));
    IndustrialRig.scanner(pose,buffers,be,light,angle);
    pose.popPose();
  }
}
