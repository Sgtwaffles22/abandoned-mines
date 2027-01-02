package terramines.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import terramines.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;

/** Draw the physical lift entities with the same baked blocks used by the yard. */
public final class CageRenderer<T extends Entity> extends EntityRenderer<T> {
  private final BlockRenderDispatcher blocks;

  public static void register(IEventBus bus) {
    if (net.neoforged.fml.ModList.get().isLoaded("railways"))
      bus.addListener((net.neoforged.neoforge.event.AddPackFindersEvent e) ->
          e.addPackFinders(ResourceLocation.fromNamespaceAndPath("terra_mines", "resourcepacks/barrier"),
              net.minecraft.server.packs.PackType.CLIENT_RESOURCES,
              net.minecraft.network.chat.Component.literal("Elevator barrier • Steam ’n’ Rails"),
              net.minecraft.server.packs.repository.PackSource.BUILT_IN, true,
              net.minecraft.server.packs.repository.Pack.Position.TOP));
    if (net.neoforged.fml.ModList.get().isLoaded("create")) {
      CrawlerView.register();
      MinePonder.register(bus);
    }
    bus.addListener(
        (EntityRenderersEvent.RegisterRenderers e) -> {
          e.registerEntityRenderer(MineLift.TYPE.get(), CageRenderer::new);
          e.registerEntityRenderer(FreightLift.TYPE.get(), CageRenderer::new);
          if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            e.registerBlockEntityRenderer(terramines.CrawlerDock.MOTOR.get(), CrawlerRenderer::new);
            e.registerBlockEntityRenderer(terramines.CrawlerDock.SCANNER.get(), c -> new KineticInputs());
            e.registerBlockEntityRenderer(terramines.CrawlerDock.CONSOLE.get(), ControlWall::new);
          }
        });
    bus.addListener(
        (RegisterMenuScreensEvent e) -> {
          e.register(SurveyMenu.TYPE.get(), SurveyScreen::new);
          e.register(LiftMenu.TYPE.get(), LiftScreen::new);
          e.register(RestorationBench.MENU.get(), RestorationScreen::new);
        });
    if (net.neoforged.fml.ModList.get().isLoaded("create"))
      net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
          net.neoforged.bus.api.EventPriority.HIGHEST, (InputEvent.MouseScrollingEvent event) -> parkedScroll(event));
    bus.addListener((ModelEvent.RegisterAdditional e) -> DriveRenderer.register(e));
    bus.addListener((ModelEvent.ModifyBakingResult e) -> aliases(e));
  }

  private static void parkedScroll(InputEvent.MouseScrollingEvent event) {
    var mc = net.minecraft.client.Minecraft.getInstance();
    if (mc.player == null || mc.player.isSpectator() || mc.player.isShiftKeyDown()
        || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit)
        || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
        || GirderElevator.parkedDrive(mc.level, hit.getBlockPos()) == null) return;
    event.setCanceled(true);
    mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
        "Right-click the controls with an empty hand to start the elevator"), true);
  }

  // Keep old registry names loadable, but take their appearance from the active
  // resource pack. The JSONs only point to stock vanilla fallbacks without Create.
  private static void aliases(ModelEvent.ModifyBakingResult e) {
    var models = e.getModels();
    DriveRenderer.install(models);
    for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
      var id = entry.getKey().location();
      if (!id.getNamespace().equals("terra_mines")) continue;
      // XL8 fittings provide their own directional block and inventory models.
      if (id.getPath().startsWith("xl8_") || id.getPath().equals("power_dock")
          || id.getPath().equals("mining_station") || id.getPath().equals("geological_station")) continue;
      if (id.getPath().equals("girder_drive") || id.getPath().equals("elevator_barrier")
          || id.getPath().equals("hazard_stripes") || id.getPath().equals("barrier_panel")) continue;
      var state =
          MineEquipment.part(
              switch (id.getPath()) {
                case "survey_bench" -> "schematic_table";
                case "ore_station", "cross_plate" -> "brass_casing";
                case "ore_conveyor", "discharge_spout", "stack" -> "chute";
                case "ore_load", "bin_wall", "bin_rim", "bin_gate", "ore_board" -> "item_vault";
                case "cab_window", "cage_grille" -> "industrial_iron_window";
                case "hoist_column", "guide_rail", "winding_cable", "hoist_brace" -> "metal_girder";
                case "headlamp" -> "rose_quartz_lamp";
                default -> "railway_casing";
              });
      if (state == null) continue;
      var model = models.get(BlockModelShaper.stateToModelLocation(state));
      if (model != null)
        for (var old : entry.getValue().getStateDefinition().getPossibleStates())
          models.put(BlockModelShaper.stateToModelLocation(old), model);
      var item =
          models.get(
              ModelResourceLocation.inventory(BuiltInRegistries.BLOCK.getKey(state.getBlock())));
      if (item != null) models.put(ModelResourceLocation.inventory(id), item);
    }
  }

  private CageRenderer(EntityRendererProvider.Context context) {
    super(context);
    blocks = context.getBlockRenderDispatcher();
  }

  @Override
  public ResourceLocation getTextureLocation(T lift) {
    return TextureAtlas.LOCATION_BLOCKS;
  }

  private void draw(
      PoseStack pose,
      MultiBufferSource buf,
      int light,
      BlockState block,
      double x,
      double y,
      double z) {
    pose.pushPose();
    pose.translate(x - .5, y, z - .5);
    blocks.renderSingleBlock(block, pose, buf, light, OverlayTexture.NO_OVERLAY);
    pose.popPose();
  }

  private static final class Palette {
    private static final BlockState DECK =
        MineEquipment.stock("train_trapdoor", Blocks.IRON_TRAPDOOR);
    private static final BlockState GLASS =
        MineEquipment.stock("framed_glass_trapdoor", Blocks.COPPER_TRAPDOOR);
    private static final BlockState GIRDER = MineEquipment.stock("metal_girder", Blocks.IRON_BARS);
    private static final BlockState CASE = MineEquipment.stock("railway_casing", Blocks.IRON_BLOCK);
    private static final BlockState VAULT =
        MineEquipment.stock("item_vault", Blocks.BARREL, "axis", "x");
    private static final BlockState LIGHT =
        MineEquipment.stock("rose_quartz_lamp", Blocks.OCHRE_FROGLIGHT, "powering", "true");
  }

  @Override
  public void render(
      T lift, float yaw, float partial, PoseStack pose, MultiBufferSource buf, int light) {
    pose.pushPose();
    int lit = LightTexture.pack(Math.max(12, LightTexture.block(light)), LightTexture.sky(light));
    boolean freight = lift instanceof FreightLift;
    if (lift instanceof MineLift m ? m.guided() : ((FreightLift) lift).guided()) {
      boolean parked = lift instanceof MineLift m ? m.parkedBlocks() : ((FreightLift) lift).parkedBlocks();
      // Only a pre-11.4 save in transit needs the legacy car renderer.
      boolean gantry = lift instanceof MineLift m ? m.gantry() : ((FreightLift) lift).gantry();
      if (!parked && !gantry) {
        int turn = lift instanceof MineLift m ? m.rotation().ordinal() : ((FreightLift) lift).turn();
        Rotation rotation = Rotation.values()[turn];
        double height = net.minecraft.util.Mth.lerp(partial, lift.yOld, lift.getY());
        pose.pushPose();
        pose.translate(-.5, 0, -.5);
        for (var part : GirderDrive.car(freight)) {
          if (part.state().is(GirderDrive.BLOCK.get()))
            DriveRenderer.render(lift.level(), lift.blockPosition(), part.offset().rotate(rotation),
                part.state().rotate(rotation), height, pose, buf);
        }
        pose.popPose();
        pose.mulPose(Axis.YP.rotationDegrees(-90 * turn));
        for (var part : GirderDrive.car(freight)) {
          if (part.state().is(GirderDrive.BLOCK.get())) continue;
          var p = part.offset();
          draw(pose, buf, lit, part.state(), p.getX(), p.getY(), p.getZ());
        }
        if (!freight) {
          var gate = Palette.GLASS.setValue(BlockStateProperties.OPEN, true)
              .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
          for (int t = 0; t < 3; t++) draw(pose, buf, lit, gate, 0, t, 1);
        }
      }
    } else if (lift instanceof MineLift car) {
      pose.mulPose(Axis.YP.rotationDegrees(-90 * car.rotation().ordinal()));
      for (int i = -1; i <= 1; i++) {
        for (int j = -1; j <= 1; j++) {
          draw(pose, buf, lit, Palette.DECK, i, 0, j);
          draw(pose, buf, lit, i == 0 || j == 0 ? Palette.GLASS : Palette.DECK, i, 42 / 16., j);
        }
        for (var d : Direction.Plane.HORIZONTAL) {
          if (d == Direction.SOUTH && !car.moving()) continue;
          var frame = d == Direction.SOUTH && i != 0 ? Palette.DECK : Palette.GLASS;
          var panel =
              frame
                  .setValue(BlockStateProperties.OPEN, true)
                  .setValue(BlockStateProperties.HORIZONTAL_FACING, d.getOpposite());
          for (int t = 0; t < 2; t++)
            draw(
                pose,
                buf,
                lit,
                panel,
                d.getStepX() * 1.0 + i * d.getStepZ(),
                t + 3 / 16.,
                d.getStepZ() * 1.0 + i * d.getStepX());
        }
      }
    } else if (lift instanceof FreightLift car) {
      pose.mulPose(Axis.YP.rotationDegrees(-90 * car.turn()));
      for (int i = -1; i <= 1; i++)
        for (int j = -1; j <= 1; j++) {
          draw(pose, buf, lit, Palette.CASE, i, 0, j);
          draw(pose, buf, lit, i == 0 && j == 0 ? Palette.LIGHT : Palette.CASE, i, 4, j);
          if (i != 0 && j != 0)
            for (int t = 1; t <= 3; t++) draw(pose, buf, lit, Palette.GIRDER, i, t, j);
          if (j == 0) {
            draw(pose, buf, lit, Palette.VAULT, i, 1, 0);
            draw(pose, buf, lit, Palette.DECK, i, 2, 0);
          }
          if (i == 0 && j == 1)
            draw(pose, buf, lit, car.load() > 0 ? Palette.LIGHT : Palette.CASE, 0, 3, 1);
        }
    }
    pose.popPose();
    super.render(lift, yaw, partial, pose, buf, light);
  }
}
