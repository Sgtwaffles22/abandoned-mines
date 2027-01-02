package terramines;

import static net.minecraft.commands.Commands.literal;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("terra_mines")
public final class TerraMines {
  public TerraMines(IEventBus bus,net.neoforged.fml.ModContainer container) {
    bus.addListener(LegacyData::resolveRename);
    MineLift.register(bus);
    GirderDrive.register(bus);
    if (MineEquipment.AVAILABLE) LiftBarrier.register(bus);
    if (MineEquipment.AVAILABLE) CrawlerDock.register(bus,container);
    FreightLift.register(bus);
    SurveyBench.register(bus);
    FoundryPart.register(bus);
    OreConveyor.register(bus);
    MiningMenu.listen();
    var tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "terra_mines");
    tabs.register("mines", TerraMines::creativeTab);
    LegacyData.register(tabs,bus);
    if (FMLEnvironment.dist == Dist.CLIENT) terramines.client.CageRenderer.register(bus);
    NeoForge.EVENT_BUS.addListener(TerraMines::commands);
    NeoForge.EVENT_BUS.addListener(MineWorks::checkSite);
  }

  private static CreativeModeTab creativeTab() {
    return CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.terra_mines.mines"))
        .icon(() -> new ItemStack(SurveyBench.BLOCK.get()))
        .displayItems(
            (parameters, output) -> {
              output.accept(SurveyBench.BLOCK.get());
              if (MineEquipment.AVAILABLE) output.accept(GirderDrive.BLOCK.get());
              if (MineEquipment.AVAILABLE) {
                output.accept(LiftBarrier.BASE.get());
                output.accept(LiftBarrier.STRIPES.get());
              }
              if (MineEquipment.AVAILABLE) CrawlerDock.items(output);
            })
        .build();
  }

  private static void commands(RegisterCommandsEvent event) {
    event
        .getDispatcher()
        .register(
            literal("terra")
                .requires(s -> s.hasPermission(2))
                .then(literal("widen_spur").executes(c -> SpurRepair.run(c.getSource())))
                .then(literal("locate").then(MineWorks.commands())));
  }
}
