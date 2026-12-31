package descentmines;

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

@Mod("descent_mines")
public final class DescentMines {
  public DescentMines(IEventBus bus) {
    MineLift.register(bus);
    GirderDrive.register(bus);
    FreightLift.register(bus);
    SurveyBench.register(bus);
    FoundryPart.register(bus);
    OreConveyor.register(bus);
    MiningMenu.listen();
    var tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "descent_mines");
    tabs.register("mines", DescentMines::creativeTab);
    tabs.register(bus);
    if (FMLEnvironment.dist == Dist.CLIENT) descentmines.client.CageRenderer.register(bus);
    NeoForge.EVENT_BUS.addListener(DescentMines::commands);
    NeoForge.EVENT_BUS.addListener(MineWorks::checkSite);
  }

  private static CreativeModeTab creativeTab() {
    return CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.descent_mines.mines"))
        .icon(() -> new ItemStack(SurveyBench.BLOCK.get()))
        .displayItems(
            (parameters, output) -> {
              output.accept(SurveyBench.BLOCK.get());
              if (MineEquipment.AVAILABLE) output.accept(GirderDrive.BLOCK.get());
            })
        .build();
  }

  private static void commands(RegisterCommandsEvent event) {
    event
        .getDispatcher()
        .register(
            literal("descent")
                .requires(s -> s.hasPermission(2))
                .then(literal("widen_spur").executes(c -> SpurRepair.run(c.getSource())))
                .then(literal("locate").then(MineWorks.commands())));
  }
}
