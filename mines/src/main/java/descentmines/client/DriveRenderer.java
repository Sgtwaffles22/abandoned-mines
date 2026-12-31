package descentmines.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import descentmines.GirderDrive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.event.ModelEvent;

public final class DriveRenderer {
  private enum Part {
    FRAME, FORK;

    final ModelResourceLocation model = id("design_" + name().toLowerCase(java.util.Locale.ROOT));

    void draw(PoseStack pose, MultiBufferSource buffers, BlockState state, int light) {
      var mc = Minecraft.getInstance();
      mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),
          buffers.getBuffer(RenderType.solid()), state, mc.getModelManager().getModel(model),
          1, 1, 1, light, OverlayTexture.NO_OVERLAY);
    }
  }

  private static ModelResourceLocation id(String name) {
    return ModelResourceLocation.standalone(
        ResourceLocation.fromNamespaceAndPath("descent_mines", "block/drive/" + name));
  }

  private static boolean customAvailable() {
    return net.neoforged.fml.ModList.get().isLoaded("create");
  }

  static void register(ModelEvent.RegisterAdditional event) {
    if (!customAvailable()) return;
    for (Part part : Part.values()) event.register(part.model);
    for (var facing : net.minecraft.core.Direction.Plane.HORIZONTAL) {
      event.register(id("design_" + facing.getName()));
      event.register(id("folded_" + facing.getName()));
    }
  }

  static void install(java.util.Map<ModelResourceLocation, net.minecraft.client.resources.model.BakedModel> models) {
    if (!customAvailable()) return;
    for (var state : GirderDrive.BLOCK.get().getStateDefinition().getPossibleStates()) {
      var direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
      var model = models.get(id("design_" + direction.getName()));
      var folded = models.get(id("folded_" + direction.getName()));
      if (model != null && folded != null)
        models.put(net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state),
            new ParkedDrive(model, folded, state));
    }
    var item = models.get(id("design_north"));
    if (item != null) models.put(ModelResourceLocation.inventory(
        ResourceLocation.fromNamespaceAndPath("descent_mines", "girder_drive")), item);
  }

  public static void render(Level level, BlockPos anchor, BlockPos local, BlockState state,
      double anchorY, PoseStack pose, MultiBufferSource buffers) {
    var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
    double y = anchorY + local.getY();
    var pos = anchor.offset(local).atY((int) Math.floor(y));
    var guide = pos.relative(facing);
    double tuck = 0;
    for (int i = -1; i <= 2; i++) {
      var rail = guide.above(i);
      if (GirderDrive.joint(level.getBlockState(rail)))
        tuck = Math.max(tuck, DriveKinematics.retract(y - rail.getY()));
    }
    int light = LevelRenderer.getLightColor(level, pos);
    pose.pushPose();
    pose.translate(local.getX() + .5, local.getY(), local.getZ() + .5);
    pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
    pose.translate(-.5, 0, -.5);
    Part.FRAME.draw(pose, buffers, state, light);
    pose.pushPose();
    pose.translate(0, 0, tuck * DriveKinematics.STROKE);
    Part.FORK.draw(pose, buffers, state, light);
    pose.popPose();

    // Devon's new model has solid guide shoes, not the old exposed rollers.
    // Keep joint retraction without drawing any of the retired temporary mesh.
    pose.popPose();
  }
}
