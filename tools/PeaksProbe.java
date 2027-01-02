package testmod;

import static testmod.Probe.require;

import terramines.MineWorks;
import terramines.RestorationBench;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** Fresh Ascension worlds with structures enabled. Check real decoration, not just /locate. */
public final class PeaksProbe {
  /** Terra Profunda 5.0.1, Ascension, seed 0. */
  public static void run(ServerLevel level) {
    require(level.getMaxBuildHeight() == 768, "expected compact peaks");
    require(MineWorks.site(level, -17, -23) == null, "submerged alpine lake bed");
    var high = entrance(level, -2, -6, 387);
    require(high.bottom() == 85, "expected above-sea-level station");
    entrance(level, -1, 0, 288);
    entrance(level, 2, -6, 320);
  }

  static MineWorks.Site entrance(ServerLevel level, int tx, int tz, int expectedY) {
    var site = MineWorks.site(level, tx, tz);
    require(site != null && site.top() == expectedY, "survey " + tx + "," + tz + " " + site);
    var source = level.getChunkSource();
    int height = source.getGenerator().getBaseHeight(
        site.x(), site.z(), Heightmap.Types.OCEAN_FLOOR_WG, level, source.randomState());
    require(height == site.top(), "ground " + height + " " + site);
    var pos = site.bench();
    level.getChunkAt(pos);
    require(level.getBlockEntity(pos) instanceof RestorationBench.Ledger, "missing bench " + site);
    require(site.equals(MineWorks.at(level, pos)), "bench site lookup " + site);
    for (int z = 6; z <= 15; z++) {
      var floor = site.at(0, height - 1, z);
      require(level.getBlockState(floor).isSolid(), "unsupported approach " + floor);
      for (int i = 1; i <= 3; i++)
        require(level.getBlockState(floor.above(i)).isAir(), "blocked approach " + floor.above(i));
    }
    require(level.canSeeSky(site.at(0, height, 15)), "buried yard " + site);
    System.out.println("PROBE PASS surface entrance and approach " + site);
    return site;
  }
}
