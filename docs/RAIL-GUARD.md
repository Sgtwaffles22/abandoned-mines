# Mine rail updates in 1.4.0-beta.3

The dedicated server fix formerly distributed as Doodles Mine Guard is now part of Create: Abandoned Mines. Remove the old guard JAR before starting. Install Create: Abandoned Mines 1.4.0-beta.3 on the server and every client. See the [installation guide](../README.md#compatibility).

## Why exploration could stall

Create traces connected rails when scheduled block ticks add rails to its network. An existing 1.2.4 main line can span over 4,000 blocks. Version 1.3.4 generates a 97-block starter line and allows players to extend it at a bench. Near a frontier the server thread could end up waiting for a chunk outside the loaded area. A thread dump during reproduction showed this path.

```text
TrackBlock.tick
  TrackPropagator.onRailAdded
    ITrackBlock.walkConnectedTracks
      ITrackBlock.getMaterialSimple
        ServerChunkCache.getChunk
```

The stall reproduced even with a reduced Distant Horizons workload. The fix leaves Distant Horizons settings unchanged.

## Where the fix applies

The [mixin plugin](../mines/src/main/java/descentmines/mixin/MinesMixinPlugin.java) enables both rail hooks together on **dedicated servers with Create 6.0.10**. Other Create versions retain their original behavior. Clients and integrated single-player servers do not load the hooks. Neither Create nor Steam ’n’ Rails is required to use Create: Abandoned Mines.

* [MineWorks](../mines/src/main/java/descentmines/MineWorks.java) uses the generator's own survey grid and rotation. It filters out distant candidates before surveying, then checks the mine's bottom elevation and gallery footprint. The update check retains the full 1.2.4 bounds and orientation for saved lines. It does not extend newly generated lines. The area includes player-built track at the same depth, up to 128 blocks off the centerline and 24 blocks beyond either end.
* [MineGuard](../mines/src/main/java/descentmines/MineGuard.java) also recognizes narrow track on a survey bench tunnel bed with the matching ceiling five blocks above. It checks the origin and its four neighbors in loaded chunks to include the connecting tip. This works without changing save data. Hand-built track with the same materials and spacing can also match. Altering the ceiling or track bed can prevent detection beyond the original survey area.
* [TrackTick](../mines/src/main/java/descentmines/mixin/TrackTick.java) intercepts the scheduled call to add a rail. [MineGuard](../mines/src/main/java/descentmines/MineGuard.java) admits one matching update per level per tick. Additional updates are rescheduled 1–9 ticks later.
* [TrackRead](../mines/src/main/java/descentmines/mixin/TrackRead.java) bounds two lookups during that update to chunks already available on the same server thread. An unavailable chunk appears empty for that lookup. No blocks are removed. A finally block restores the prior lookup behavior even if the update fails.

Train movement, rail removal and ordinary scheduled track updates outside these areas continue through Create. Other sources of generation lag can still cause hitches.

## Checking a server

1. Confirm NeoForge lists the matching Create: Abandoned Mines version and only one copy of the companion. Verify the separate guard is absent.
2. In a test world with Create 6.0.10 and Steam ’n’ Rails 1.8.2, explore several previously unvisited mine areas. The server logs `Processing mine track update` for matching work. Look for `Avoided … unloaded mine track reads` and `Spread … mine track updates` when those events happen. Each counter logs at powers of two.
3. Sample `/neoforge tps` after moving, check ordinary track placement away from the mines, run `/save-all flush` and restart. Test a route across a previously unloaded boundary once both sides load.

Track discovery can finish in stages. If a connection remains missing, load both sides and trigger a nearby track update. Check signaling before dispatching a train. A saved graph can retain a boundary after downgrading.

To roll back, stop Minecraft and restore the previous matching Create: Abandoned Mines version on the server and clients. Do not combine the standalone guard with this build. Back up worlds before updating. Versions before 1.3.0 do not include the Mine Survey Bench.
