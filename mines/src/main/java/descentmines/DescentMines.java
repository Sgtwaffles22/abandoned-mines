package descentmines;

import static net.minecraft.commands.Commands.literal;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod("descent_mines")
public final class DescentMines {
  public DescentMines(IEventBus bus) {
    MineLift.register(bus);
    SurveyBench.register(bus);
    if (FMLEnvironment.dist == Dist.CLIENT) descentmines.client.CageRenderer.register(bus);
    NeoForge.EVENT_BUS.addListener(DescentMines::commands);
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
