# Two-player lift regression

Run this test only in a disposable world. It registers two server players with simulated connections, manually ticks the cage and temporarily places a stone block in the shaft. The fixture stays out of the release JAR.

Compile `testmod/GroupLiftTest.java` in a NeoForge 21.1.269 server test mod with the terrain and companion JARs on the classpath. From the server thread, after the shaft chunk starts entity ticking, call `testmod.GroupLiftTest.run(level, site, cage)` with a repaired, empty cage parked at the surface and all landing platforms intact. Pass the site returned by `MineWorks.at(level, cage.blockPosition())`. Run once per mine design.

The checks cover a blocked doorway, outside dispatch with someone inside, refusal of the second mount, emergency braking, two open selectors, independent walking, separate exits and one rider leaving during the return trip. Any failure throws an assertion. The scenario ends with the cage at the surface and removes both test players.
