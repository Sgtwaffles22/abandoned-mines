package terramines.mixin;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Check the optional mod before Mixin resolves any Create classes. */
public final class MinesMixinPlugin implements IMixinConfigPlugin {
  private boolean guard;

  @Override
  public void onLoad(String mixinPackage) {
    var mods = LoadingModList.get();
    // A legacy installation should report the mod dependency error, not a redirect conflict.
    if (mods.getModFileById("doodles_mine_guard") != null) return;
    for (var mod : mods.getMods()) {
      if (!mod.getModId().equals("create")) continue;
      guard = mod.getVersion().toString().equals("6.0.10");
      if (!guard) {
        LoggerFactory.getLogger("AbandonedMines")
            .warn("Skipping dedicated server rail guard for untested Create {}", mod.getVersion());
      }
      break;
    }
  }

  @Override
  public boolean shouldApplyMixin(String target, String mixin) {
    if (mixin.endsWith(".PonySwitch") || mixin.endsWith(".StationDrill")) return LoadingModList.get().getModFileById("create") != null
        && LoadingModList.get().getModFileById("railways") != null;
    if (mixin.endsWith(".CrawlerEmission") || mixin.endsWith(".CrawlerCamera") || mixin.endsWith(".GirderControls") || mixin.endsWith(".DriveStructure") || mixin.endsWith(".DriveAnimation")
        || mixin.endsWith(".GirderPinion") || mixin.endsWith(".PonyConductor")) return LoadingModList.get().getModFileById("create") != null;
    return guard || !(mixin.endsWith(".TrackTick") || mixin.endsWith(".TrackRead"));
  }

  @Override
  public String getRefMapperConfig() {
    return null;
  }

  @Override
  public List<String> getMixins() {
    return null;
  }

  @Override
  public void acceptTargets(Set<String> own, Set<String> other) {}

  @Override
  public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

  @Override
  public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
