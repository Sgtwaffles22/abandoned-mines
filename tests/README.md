# Two-player lift regression

Run this test only in a disposable world. It registers two server players with simulated connections, manually ticks the cage and temporarily places a stone block in the shaft. The fixture stays out of the release JAR.

Compile `testmod/GroupLiftTest.java` in a NeoForge 21.1.269 server test mod with the terrain and companion JARs on the classpath. From the server thread, after the shaft chunk starts entity ticking, call `testmod.GroupLiftTest.run(level, site, cage)` with a repaired, empty cage parked at the surface and all landing platforms intact. Pass the site returned by `MineWorks.at(level, cage.blockPosition())`. Run once per mine design.

The checks cover a blocked doorway, outside dispatch with someone inside, refusal of the second mount, emergency braking, two open selectors, independent walking, separate exits and one rider leaving during the return trip. Any failure throws an assertion. The scenario ends with the cage at the surface and removes both test players.

## Dedicated server rail regression

Use Python 3.11 or newer for the release checks. The script reads a built JAR and optional console logs locally. It never launches Minecraft or uploads logs.

1. Build the companion using the [root instructions](../README.md#building-the-companion). Run a server with the terrain mod and companion alone. Start a world, run `save-all flush`, stop and capture the console as `minimal.log`.
2. Follow the [rail exploration check](../docs/RAIL-GUARD.md#checking-a-server) on a separate test server. Capture `full.log` including at least three TPS reports after joining, a flushed save and a clean stop. Allow enough time for a generated gallery to trigger both guard counters.
3. Restart the same server, flush a save and stop. Capture `restart.log`. Inspect routes and tick times independently. The script checks log markers and reports TPS samples without imposing a machine-specific threshold.

```sh
python3 tests/check_release.py build/descent-mines-1.21.1-1.2.4.jar \
  --startup minimal.log --exploration full.log --startup restart.log
```
