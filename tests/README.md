# Two-player lift regression

Run this test only in a disposable world. It registers two server players with simulated connections, manually ticks the cage and temporarily places a stone block in the shaft. The fixture stays out of the release JAR.

Compile `testmod/GroupLiftTest.java` in a NeoForge 21.1.269 server test mod with the terrain and companion JARs on the classpath. From the server thread, after the shaft chunk starts entity ticking, call `testmod.GroupLiftTest.run(level, site, cage)` with a repaired, empty cage parked at the surface and all landing platforms intact. Pass the site returned by `MineWorks.at(level, cage.blockPosition())`. Run once per mine design.

The checks cover a blocked doorway, outside dispatch with someone inside, refusal of the second mount, emergency braking, two open selectors, independent walking, separate exits and one rider leaving during the return trip. Any failure throws an assertion. The scenario ends with the cage at the surface and removes both test players.

# Tunnel support regression

Compile `testmod/TunnelFrameTest.java` in the same server test mod. In a newly generated mine, call `TunnelFrameTest.run(level, site, x, dir, junction, spur)` for the first branch on each side of the station. Supply the branch plan’s local X, direction, junction Z and signed spur length. Run once with Create and once without it.

The test checks both pillars and the full overhead span of a main tunnel, a connecting branch and each complete spur frame beyond the junction. It skips the decorative bases and caps on main pillars. Run for all three mine designs to cover the different brick and fallback materials.

# Survey bench regression

Compile `testmod/BenchTest.java` with the other server fixtures. Call `BenchTest.run(level, site, player)` with a simulated survival player in a disposable seed 0 Hadal world at each of the three fresh mines after the usual train and lift checks. The fixture clears this player's inventory, temporarily installs a barrel in the proposed cut, and builds a real extension. It checks the endpoint cap, rejects invalid clicks, missing materials and a newly blocked route, verifies exact payment across mixed planks, rejects repeat orders and cancelled placements and checks the new track and its eligibility for further construction. Run both with and without Create and Steam ’n’ Rails.

# Dedicated server rail guard regression

Run `python3 tests/check_release.py build/descent-mines-1.21.1-1.3.1.jar` with Python 3.11 or newer. Supply `--startup path/to/log` for each startup and clean shutdown log. The optional `--exploration path/to/log` expects a joined client, all three guard counters and three TPS reports as described in [the server test notes](../docs/RAIL-GUARD.md#checking-a-server).

On a disposable NeoForge server with Create 6.0.10 and Steam ’n’ Rails 1.8.2, compile `testmod/RailGuardTest.java` with the bench test. Call `RailGuardTest.run(level, site, player)` after the bench test at each site on the server thread. It checks the old reach in both directions, confirms the one-update budget, and builds a second rail line above Pine Hollow to test a curve outside the generated mine. It also checks that a nearby ordinary rail retains its normal tick.
