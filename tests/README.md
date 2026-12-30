# Two-player lift regression

Run this test only in a disposable world. It registers two server players with simulated connections, manually ticks the cage and temporarily places a stone block in the shaft. The fixture stays out of the release JAR.

Compile `testmod/GroupLiftTest.java` in a NeoForge 21.1.269 server test mod with the terrain and companion JARs on the classpath. From the server thread, after the shaft chunk starts entity ticking, call `testmod.GroupLiftTest.run(level, site, cage)` with a repaired, empty cage parked at the surface and all landing platforms intact. Pass the site returned by `MineWorks.at(level, cage.blockPosition())`. Run once per mine design.

The checks cover a blocked doorway, outside dispatch with someone inside, refusal of the second mount, emergency braking, two open selectors, independent walking, exact positions at both stops, passenger packet counts, absence of player teleports, a single rider sneaking and a group reversing together. Any failure throws an assertion. The scenario ends with the cage at the surface and removes both test players.

# Tunnel support regression

Compile `testmod/TunnelFrameTest.java` in the same server test mod. In a newly generated mine, call `TunnelFrameTest.run(level, site, x, dir, junction, spur)` for the first branch on each side of the station. Supply the branch plan’s local X, direction, junction Z and signed spur length. Run once with Create and once without it.

The test checks both pillars and the full overhead span of a main tunnel, a connecting branch and each complete spur frame beyond the junction. It skips the decorative bases and caps on main pillars. Run for all three mine designs to cover the different brick and fallback materials.

# Survey bench regression

Compile `testmod/BenchTest.java` with the other server fixtures. Call `BenchTest.run(level, site, player)` with a simulated survival player in a disposable seed 0 Hadal world at each of the three fresh mines after the usual train and lift checks. The fixture clears this player's inventory, temporarily installs natural cave blocks, a barrel, water, bedrock and an iron block in the proposed cut, and builds a real extension. It checks the endpoint cap, rejects invalid clicks, missing materials and a newly blocked route, verifies exact payment across mixed planks, rejects repeat orders and cancelled placements and checks the new track and its eligibility for further construction. Run both with and without Create and Steam ’n’ Rails.

# Terrain compatibility

The build runs the release check on the staged JAR before replacing the output. It requires exactly one mandatory terrain dependency on both sides with the range `[3.9.0,4.0.0)`. Keep the stable lower bound and open patch compatibility when updating the companion. Check a new terrain build by starting the client and a disposable server with matching versions.

# Dedicated server rail guard regression

Run `python3 tests/check_release.py build/descent-mines-1.21.1-1.3.3.jar` with Python 3.11 or newer. Supply `--startup path/to/log` for each startup and clean shutdown log. The optional `--exploration path/to/log` expects a joined client, all three guard counters and three TPS reports as described in [the server test notes](../docs/RAIL-GUARD.md#checking-a-server).

On a disposable NeoForge server with Create 6.0.10 and Steam ’n’ Rails 1.8.2, compile `testmod/RailGuardTest.java` with the bench test. Call `RailGuardTest.run(level, site, player)` after the bench test at each site on the server thread. It checks the old reach in both directions, confirms the one-update budget, and builds a second rail line above Pine Hollow to test a curve outside the generated mine. It also checks that a nearby ordinary rail retains its normal tick.


# Survey map controls

Run these from the project root with Java 21 or newer. The viewport test checks pixel alignment, pointer anchoring, boundary clamping, resets and the difference between clicks and drags.

```sh
javac --release 21 -d build/viewport mines/src/main/java/descentmines/client/SurveyViewport.java tests/client/SurveyViewportTest.java
java -cp build/viewport descentmines.client.SurveyViewportTest
```

In the client, open the survey, pick a single line, zoom at its endpoint, drag from that endpoint and click a new destination. Verify the distance and payment. Right-click resets the view without changing the selection.

# Narrow-gauge locomotive

Compile `testmod/LocoTest.java` only in the Create and Steam ’n’ Rails fixture. Call `LocoTest.run(entity, site.rotation().rotate(Direction.EAST))` on the freshly assembled carriage in a ticking server level. This checks both bogeys against their physical wheel positions, stand alignment, exterior ladders and three simultaneous riders. Drive in both directions and steer through a 90-degree turnout with the surrounding chunks ticking. On a matching client, approach each ladder from the outside, hold forward and verify the rider reaches the open footplate.
