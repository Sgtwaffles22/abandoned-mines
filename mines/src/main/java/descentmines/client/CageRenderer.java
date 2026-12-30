package descentmines.client;

import com.mojang.blaze3d.vertex.*;
import descentmines.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;

public final class CageRenderer extends EntityRenderer<MineLift> {
  public static void register(IEventBus bus) {
    bus.addListener(
        (EntityRenderersEvent.RegisterRenderers e) ->
            e.registerEntityRenderer(MineLift.TYPE.get(), CageRenderer::new));
    bus.addListener(
        (RegisterMenuScreensEvent e) -> e.register(SurveyMenu.TYPE.get(), SurveyScreen::new));
    bus.addListener(
        (RegisterMenuScreensEvent e) -> e.register(LiftMenu.TYPE.get(), LiftScreen::new));
  }

  private CageRenderer(EntityRendererProvider.Context c) {
    super(c);
  }

  private static ResourceLocation skin(String name) {
    return ResourceLocation.fromNamespaceAndPath(
        "descent_mines", "textures/entity/" + name + ".png");
  }

  private static final ResourceLocation[] SKINS = {
    skin("timber"), skin("copper"), skin("verdigris")
  };

  @Override
  public ResourceLocation getTextureLocation(MineLift car) {
    return SKINS[Math.clamp(car.style(), 0, 2)];
  }

  // Each face crops its own pixel rectangle from a 64x64 material patch.
  // One model unit always spans one texel. No rescaled block faces.
  private record Mesh(PoseStack.Pose pose, VertexConsumer out, int light) {
    void vertex(int k, int x, int y, int z, int u, int v, int nx, int ny, int nz) {
      out.addVertex(pose, x / 16f, y / 16f, z / 16f)
          .setColor(-1)
          .setUv((k % 4 * 64 + u) / 256f, (k / 4 * 64 + v) / 128f)
          .setOverlay(OverlayTexture.NO_OVERLAY)
          .setLight(k == 5 || k == 7 ? LightTexture.FULL_BRIGHT : light)
          .setNormal(pose, nx, ny, nz);
    }

    void box(int k, int x, int y, int z, int w, int h, int d) {
      int a = x + w, b = y + h, c = z + d;
      for (int n : new int[] {-1, 1}) {
        int X = n > 0 ? a : x, Z = n > 0 ? c : z, Y = n > 0 ? b : y;
        int L = n > 0 ? x : a, R = n > 0 ? a : x;
        vertex(k, L, y, Z, 0, h, 0, 0, n);
        vertex(k, R, y, Z, w, h, 0, 0, n);
        vertex(k, R, b, Z, w, 0, 0, 0, n);
        vertex(k, L, b, Z, 0, 0, 0, 0, n);
        int F = n > 0 ? c : z, B = n > 0 ? z : c;
        vertex(k, X, y, F, 0, h, n, 0, 0);
        vertex(k, X, y, B, d, h, n, 0, 0);
        vertex(k, X, b, B, d, 0, n, 0, 0);
        vertex(k, X, b, F, 0, 0, n, 0, 0);
        vertex(k, x, Y, F, 0, d, 0, n, 0);
        vertex(k, a, Y, F, w, d, 0, n, 0);
        vertex(k, a, Y, B, w, 0, 0, n, 0);
        vertex(k, x, Y, B, 0, 0, 0, n, 0);
      }
    }

    void model(int style, boolean closed) {
      box(0, -24, 0, -24, 48, 3, 48);
      box(0, -24, 42, -24, 48, 4, 48);
      for (int a : new int[] {-23, 5}) box(1, a, 46, -4, 18, 2, 8);
      box(2, -5, 46, -5, 10, 2, 10);
      box(6, -10, 40, -5, 20, 2, 10);
      for (int i = -1; i <= 1; i++) box(5, i * 6 - 2, 39, -4, 4, 1, 8);
      for (int i : new int[] {-1, 1}) {
        int x = i == 1 ? 19 : -24;
        for (int j : new int[] {-1, 1}) {
          int z = j == 1 ? 19 : -24;
          box(1, x + 1, 3, z + 1, 3, 39, 3);
          for (int y : new int[] {3, 16, 36}) box(2, x, y, z, 5, 6, 5);
        }
        for (int y : new int[] {5, 17, 36}) box(y == 17 ? 2 : 1, i * 21 - 2, y, -19, 4, 3, 38);
        for (int j = -16; j <= 16; j += style == 0 ? 8 : 4)
          box(style == 0 ? 1 : 3, i * 21 - 1, 3, j - 1, 2, 39, 2);
        box(1, -19, 35, i * 21 - 2, 38, 7, 4);
        // Protective metal shades and glowing lamp glass.
        int u = i * 13;
        box(6, u - 4, 35, 23, 8, 7, 1);
        box(5, u - 3, 36, 24, 6, 5, 1);
        box(2, u - 4, 41, 24, 8, 1, 2);
        box(2, u - 4, 35, 24, 8, 1, 2);
        box(6, u - 4, 35, -19, 8, 7, 1);
        box(5, u - 3, 36, -18, 6, 5, 1);
      }
      box(1, -20, 3, -23, 40, 12, 4);
      box(2, -20, 15, -23, 40, 3, 4);
      for (int i = -16; i <= 16; i += style == 0 ? 8 : 4)
        box(style == 0 ? 1 : 3, i - 1, 18, -22, 2, 17, 2);
      box(4, -23, 0, 24, 46, 3, 1);
      box(2, -8, 36, 23, 16, 5, 1);
      box(6, -6, 37, 24, 12, 3, 1);
      for (int j = -1; j <= 1; j++) box(j == 0 ? 7 : 5, j * 4 - 1, 38, 25, 2, 1, 1);
      box(6, 12, 14, -19, 6, 14, 2);
      for (int j = 0; j < 5; j++) box(j == 0 ? 7 : 2, 14, 16 + j * 2, -17, 2, 1, 1);
      if (closed) {
        for (int i = -16; i <= 16; i += 4) box(3, i - 1, 3, 20, 2, 32, 2);
        box(4, -19, 16, 19, 38, 4, 4);
      }
    }
  }

  @Override
  public void render(
      MineLift car, float yaw, float partial, PoseStack p, MultiBufferSource buf, int light) {
    int lit = LightTexture.pack(Math.max(12, LightTexture.block(light)), LightTexture.sky(light));
    p.pushPose();
    p.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-90f * car.rotation().ordinal()));
    new Mesh(p.last(), buf.getBuffer(RenderType.entitySolid(getTextureLocation(car))), lit)
        .model(car.style(), car.moving());
    p.popPose();
    super.render(car, yaw, partial, p, buf, light);
  }
}
