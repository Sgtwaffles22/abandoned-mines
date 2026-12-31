package testmod;

import static testmod.Probe.require;

import descentmines.MineWorks;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

/** Run on a fresh seed-0 minecraft:normal server with structures on and no terrain mod. */
public final class StandaloneProbe {
  public static void run(ServerLevel level) throws Exception {
    require(!ModList.get().isLoaded("descent"), "terrain mod present");
    require(level.getMinBuildHeight() == -64 && level.getMaxBuildHeight() == 320, "world height");
    var server = level.getServer();
    require(MineWorks.site(server.getLevel(net.minecraft.world.level.Level.NETHER), 0, 0) == null,
        "Nether site");
    var dispatcher = server.getCommands().getDispatcher();
    var source = server.createCommandSourceStack();
    require(dispatcher.execute("descent locate mine", source) == 1, "locate mine");
    int count = 0;
    for (int i = -3; i <= 3; i++)
      for (int j = -3; j <= 3; j++) {
        var site = MineWorks.site(level, i, j);
        if (site == null) continue;
        require(site.bottom() >= level.getMinBuildHeight() + 24, "floor " + site);
        require(site.top() - site.bottom() >= 64, "drop " + site);
        var stops = site.levels();
        require(stops.length == 2 && stops[0] == site.top() && stops[1] == site.bottom(), "stops");
        for (int k = 1; k < stops.length; k++) require(stops[k-1] > stops[k], "stop order");
        count++;
      }
    require(count > 0, "no sites");
    System.out.println("PROBE PASS normal Overworld locate, dimension and depth checks for " + count + " sites");
    YardProbe.run(level);
  }
}
