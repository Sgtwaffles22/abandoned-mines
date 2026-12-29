# Mine rail updates in 1.2.4

The dedicated server fix formerly distributed as Doodles Mine Guard is now part of Abandoned Mines. Remove the old guard JAR before starting. Install Abandoned Mines 1.2.4 on both the server and all clients. See the [installation guide](../README.md#updating-to-124).

## Why exploration could stall

Create traces connected rails when scheduled block ticks add rails to its network. An underground main line can span over 4,000 blocks. Near a frontier the server thread could end up waiting for a chunk outside the loaded area. A thread dump during reproduction showed this path.

```text
TrackBlock.tick
  TrackPropagator.onRailAdded
    ITrackBlock.walkConnectedTracks
      ITrackBlock.getMaterialSimple
        ServerChunkCache.getChunk
```

The stall reproduced even with a reduced Distant Horizons workload. The [optional Distant Horizons settings](DISTANT-HORIZONS.md) are separate and never applied automatically.

## Where the fix applies

The [mixin plugin](../mines/src/main/java/descentmines/mixin/MinesMixinPlugin.java) enables both rail hooks together on **dedicated servers with Create 6.0.10**. Other Create versions retain their original behavior. Clients and integrated single-player servers do not load the hooks. Neither Create nor Steam ’n’ Rails is required to use Abandoned Mines.

* [MineWorks](../mines/src/main/java/descentmines/MineWorks.java) uses the generator's own survey grid and rotation. It filters out distant candidates before surveying, then checks the mine's bottom elevation and gallery footprint. This approximation can include player-built track at the same depth, up to 128 blocks off the centerline and 24 blocks beyond either end.
* [TrackTick](../mines/src/main/java/descentmines/mixin/TrackTick.java) intercepts the scheduled call to add a rail. [MineGuard](../mines/src/main/java/descentmines/MineGuard.java) admits one matching update per level per tick. Additional updates are rescheduled 1–9 ticks later.
* [TrackRead](../mines/src/main/java/descentmines/mixin/TrackRead.java) bounds two lookups during that update to chunks already available on the same server thread. An unavailable chunk appears empty for that lookup. No blocks are removed. A finally block restores the prior lookup behavior even if the update fails.

Train movement, rail removal and ordinary scheduled track updates outside the gallery continue through Create. Other sources of generation lag can still cause hitches.

## Checking a server

1. Confirm NeoForge lists Abandoned Mines 1.2.4 and only one copy of the companion. Verify the separate guard is absent.
2. In a test world with Create 6.0.10 and Steam ’n’ Rails 1.8.2, explore several previously unvisited mine areas. The server logs `Processing mine track update` for matching work. Look for `Avoided … unloaded mine track reads` and `Spread … mine track updates` when those events happen. Each counter logs at powers of two.
3. Sample `/neoforge tps` after moving, check ordinary track placement away from the mines, run `/save-all flush` and restart. Test a route across a previously unloaded boundary once both sides load.

Track discovery can finish in stages. If a connection remains missing, load both sides and trigger a nearby track update. Check signaling before dispatching a train. A saved graph can retain a boundary after downgrading.

To roll back, stop Minecraft and restore the previous matching Abandoned Mines version on the server and clients. The older standalone guard was specific to 1.2.2. Do not combine it with 1.2.3 or 1.2.4.
