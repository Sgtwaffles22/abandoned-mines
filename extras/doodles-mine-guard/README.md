# Doodles Mine Guard 1.0.0

An experimental **dedicated server** add-on for Abandoned Mines. It limits how much work Create does when newly generated mine rails connect at the edge of loaded terrain. Players can join with their existing matching modpack.

**Main trade-off** — Create may temporarily see a track end at a chunk boundary. Load both sides and check the connection before running a train across it. If the connection stays broken, trigger a nearby track update once both sides are loaded.

## When this helps

A generated main line can span more than 4,000 blocks. During exploration the Minecraft server thread stalled while Create traced a line beyond the loaded chunks. A thread dump showed this path through the scheduled track update.

```text
TrackBlock.tick
  TrackPropagator.onRailAdded
    ITrackBlock.walkConnectedTracks
      ITrackBlock.getMaterialSimple
        ServerChunkCache.getChunk
```

Reducing Distant Horizons work alone left the stall reproducible. The guard addresses the synchronous reads shown above. The [separate Distant Horizons settings](DISTANT-HORIZONS.md) reduce background work and are optional.

## Tested environment

| Component | Version |
| --- | --- |
| Minecraft Java / runtime | 1.21.1 / Java 21 |
| NeoForge | 21.1.269 |
| Create | 6.0.10 |
| Abandoned Mines (`descent_mines`) | 1.2.2 |
| The Long Descent | 3.9.0-alpha.13, Hadal Depths with large oceans |
| Steam ’n’ Rails | 1.8.2 |
| Distant Horizons | 3.5.0 |

The metadata pins Create and Abandoned Mines to the exact versions above. The mixins rely on specific method calls and the site filter relies on the mine layout. Remove the guard before upgrading these mods and retest against the new versions. Steam ’n’ Rails and Distant Horizons were present during testing. The guard has no direct dependency on either.

## Build and install

1. Use Python 3.10 or newer and a JDK with Java 21 support. Start with a populated NeoForge server directory containing `libraries/` and the standard Create, Abandoned Mines and The Long Descent filenames listed in [build.py](build.py).
2. From this directory, run the following command with the path to that server. The script reads its dependencies and writes only under the local `build/` directory.

   ```sh
   python3 build.py /path/to/server --verify
   ```

   The tested archive has SHA-256 `d06b0a1f3626be07a7e533de1a5ecee47893874f0967f1fed57e8032445d5b71`. The verification build used Linux, javac 25.0.5.1 targeting Java 21, Python 3.15.3 and zlib 1.3.1.zlib-ng. Different compilers, compression libraries or line endings can change the hash. Omit `--verify` for a development build and retest it before deployment.
3. Stop Minecraft. Copy only `build/Doodles-Mine-Guard-1.0.0.jar` into the server's `mods/` directory. Keep the existing mods in place. Leave the client unchanged.
4. Start Minecraft and check the log for `Mine track guard ready (1.0.0)`. Check for mixin errors and follow the exploration checks below. The startup message alone verifies initialization.

## What the guard changes

* [TrackTick](src/doodles/guard/mixin/TrackTick.java) redirects the scheduled call to `TrackPropagator.onRailAdded` from `TrackBlock.tick`. Outside the server thread or matching gallery area it calls Create normally.
* [MineGuard](src/doodles/guard/MineGuard.java) checks Overworld sites at Y ≤ 217. It searches the current 1,792-block survey cell and up to two cells along each cardinal direction. The track must be exactly at a site's bottom elevation, within 128 blocks across the local centerline and within 24 blocks beyond either planned end. **Player-built tracks in this area can also match.**
* At most one matching graph update runs per level per game tick. Additional updates are scheduled again 1–9 ticks later. Heavy batches can take longer to finish.
* [TrackRead](src/doodles/guard/mixin/TrackRead.java) changes two block lookups during that update, in `walkConnectedTracks` and `getMaterialSimple`. It uses `getChunkNow` and returns air for an unavailable chunk for that lookup only. The guard never writes air to the world. A `finally` block restores normal reads after the update.

The guard leaves the original JARs, terrain generator and watchdog settings intact. It does not intercept ordinary train movement, track removal or every source of chunk loading.

## Verification and limits

On an isolated server using the same seed and reduced Distant Horizons workload, the first exploration jump reproduced a long pause without the guard. With the guard installed, a client without the add-on visited three previously unvisited areas, including that first destination. The long stall did not recur. One initial warning still reported **3,056 ms behind**. Later samples at the three stops were 20 TPS at 14.382, 47.861 and 7.806 ms per tick.

The logs showed at least 256 avoided unloaded reads and 32 rescheduled updates. The counters log at powers of two. Ten ordinary track blocks were placed outside the gallery area, track data persisted, and the test server saved and stopped cleanly. The deployed server initialized the guard and reported 20 TPS while idle. These checks cover a short single-player exploration run on a dedicated server. Sustained multiplayer load and continuous train routing across unloaded sections remain unverified.

To repeat the check on a test world, visit a newly generating mine area and watch the console for `Processing mine track update`, `Avoided … unloaded mine track reads` and `Spread … mine track updates`. Run `/neoforge tps` after each stop and check that save commands respond. Ride or inspect a route across a previously unloaded boundary after both sides load. Look for missing connections and verify that ordinary tracks outside the gallery still connect.

## Remove the guard

Stop Minecraft, move `Doodles-Mine-Guard-1.0.0.jar` out of `mods/` and restart. This restores normal Create behavior for future updates. Previously saved rail graphs persist and may need a track update at a boundary. Restore any [Distant Horizons changes](DISTANT-HORIZONS.md) independently.
