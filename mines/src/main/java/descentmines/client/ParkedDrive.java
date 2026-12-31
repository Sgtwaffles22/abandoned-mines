package descentmines.client;

import com.mojang.math.Transformation;
import descentmines.GirderDrive;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.*;
import org.joml.Matrix4f;

/** A placed drive has no block entity. Resolve the guide during chunk meshing so
 * existing worlds and new placements use the same clearance as assembled cars. */
final class ParkedDrive extends BakedModelWrapper<BakedModel> {
  private static final ModelProperty<Boolean> TUCKED = new ModelProperty<>();
  private final Direction facing;

  private final BakedModel retracted;

  ParkedDrive(BakedModel model, BakedModel retracted, BlockState state) {
    super(model);
    this.retracted = retracted;
    facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
  }

  @Override
  public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
    var rail = pos.relative(facing);
    for (int i = -1; i <= 1; i++)
      if (GirderDrive.joint(world.getBlockState(rail.above(i))))
        return data.derive().with(TUCKED, true).build();
    return super.getModelData(world, pos, state, data);
  }

  @Override
  public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random,
      ModelData data, RenderType layer) {
    if (data.has(TUCKED)) return retracted.getQuads(state, side, random, data, layer);
    return super.getQuads(state, side, random, data, layer);
  }
}
