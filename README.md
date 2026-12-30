![Create: Abandoned Mines](docs/banner.png)

# Create: Abandoned Mines 1.4.0-beta.3

An optional companion to [Terra Profunda](https://github.com/Sgtwaffles22/terra-profunda). Explore abandoned headframes, repair their hoists and ride down to long rail galleries.

**Minecraft Java 1.21.1 · NeoForge 21.1.269 · Java 21**

[Companion releases](https://github.com/Sgtwaffles22/create-abandoned-mines/releases) · [Report an issue](https://github.com/Sgtwaffles22/create-abandoned-mines/issues)

## Compatibility

Create: Abandoned Mines requires **Terra Profunda 4.0.x or The Long Descent 3.9.x**. Use the same terrain and companion versions on the server and clients. The mod ID remains `descent_mines`.

Close Minecraft, stop the server and back up your world. On the server and every client, replace the previous companion JAR (including older `abandoned-mines-` or `descent-mines-` files) with `create-abandoned-mines-1.21.1-1.4.0-beta.3.jar`. Keep one matching terrain JAR installed. The [rail guard](docs/RAIL-GUARD.md) runs on dedicated servers with Create 6.0.10. Remove any standalone Doodles Mine Guard JAR.

## Creative inventory

Open the **Create: Abandoned Mines** tab using the Mine Survey Bench icon. The bench is currently the only active item unique to this mod.

## Ore wagons and loading stations

With **Create 6.0.10** and **Steam ’n’ Rails 1.8.2**, each new Pit Pony pulls two wagons. Each wagon has three item vault blocks and a portable storage interface on each side. In the tested pack each wagon holds 60 stacks. Create manages the cargo, transfer timing and save data.

![Pit Pony and vault wagons](docs/freight-train.png)

1. Go to a new bottom landing in Survival or Creative and let the Pit Pony assemble. Keep the near track clear. At Copper Crown use the line closest to the elevator.
2. Find the two high vaults ahead of the engine. Feed the vaults through their intake funnels. Copper floor markers identify the loading bays.
3. Drive 18 blocks toward the headlamp. Slow to a crawl **before** the wagon interfaces reach the platform. Stop with the two pairs facing one another. Wait for the interfaces to extend and the chutes to empty. If you overshoot, back away and approach slowly.
4. Return to the original parking spot at the turquoise markers. The interfaces feed the lower vaults. Collect from the depots or connect your own item transport. A full destination stops the flow.

![Create loading bays](docs/freight-load.png)

To add a stop, place platform interfaces six blocks apart along a straight line, three blocks sideways from the track center and two above rail level. Face them toward the wagons and leave the intervening block clear. Put a chute and vault above each interface to load, or below to unload.

Existing trains and stations keep their old parts. The old ore station remains registered for existing saves. Newly generated mines use Create equipment and the old station recipe has been retired. Without both rail mods, mines use vanilla rails and skip the freight equipment.

## Changes in 1.3.4

Extend either end of the railway from the original survey bench. Drag the map in any direction at 1× or while zoomed in. The map follows each paid extension and the bench remembers its rail ends between visits.

In newly generated mines, a vanilla mineshaft corridor crossing the middle of the shaft can be sealed behind its lining. The central station and its lift share the same generation check. Unrelated structures and block entities such as cave spider spawners can still exclude a site. Existing chunks stay as they are.

## Mine features

- Zoom and pan the [Mine Survey Bench map](#mine-survey-bench). Check the preview for glass roofs, bridges and blocks that will be replaced.
- Ride the elevator from the spot where you boarded. When the gate opens, walk out or choose the next floor.
- Newly assembled [Pit Pony locomotives](#pit-pony-controls) have two narrow-gauge bogeys under the control stands, exterior brass ladders and three seats.

Main tunnels and connecting branches use deepslate bricks at Pine Hollow, polished blackstone bricks at Copper Crown and mossy stone bricks at The Drowned Works. All new spurs use polished blackstone brick frames, including the ones built at the workbench. Previously generated chunks keep their existing frames.

![Copper Crown surface cage with the call button to the right](docs/landing.png)

## Trying an elevator

1. Start a fresh **Hadal Depths** world with structures enabled. With cheats enabled, run `/descent locate mine`. Add `pine_hollow`, `copper_crown` or `drowned_works` for a specific design. The command surveys candidate locations. Generation conflicts can prevent a building from appearing.
2. At the surface, right-click the **cage**. If damaged, it tells you the repair cost. Right-click the cage holding an iron ingot with all the supplies in your inventory. Power is restored at every landing. Creative players can repair with one iron ingot in hand.
3. Have everyone step fully onto the deck. One rider right-clicks the cage and selects a destination for the group. The current floor is green. Esc cancels. Selecting a floor from the platform sends an empty cage and leaves you there. An occupied cage won’t accept a call or dispatch from outside.
4. Walk with WASD while the lift moves. Boarding and arrival preserve your position on the deck. To return early, hold sneak for six ticks. In a group, everyone must hold sneak together. The cage travels back with you aboard. If a new obstruction blocks travel, the cage reverses to the starting floor or holds the brake until the return path clears.
5. To recall an idle cage, press the **gold-colored bamboo button** under **CALL LIFT** at any of the five landings. Wait on the platform, clear of the open shaft. The button sends no rider and opens no menu. Keep the lodestone, copper bulb and opposite chiseled deepslate marker intact. A blocked shaft or a player straddling the threshold can prevent departure.

| Condition | Chance | Iron ingots | Copper ingots | Redstone dust |
| --- | ---: | ---: | ---: | ---: |
| Working | 15% | 0 | 0 | 0 |
| Damaged winch | 45% | 4 | 2 | 1 |
| Jammed brake | 25% | 8 | 4 | 2 |
| Broken drive | 15% | 12 | 6 | 3 |

## Mines and railways

New shafts reach 64–1,500 blocks below local ground. The world floor and integrated Nether limit the maximum drop. Maintenance, Supply Depot and Cave-in are at one quarter, one half and three quarters of the descent. Each seed selects one of four compass orientations per site, including its entrances, platforms, tracks and branches.

| Mine | Landmark | Underground |
| --- | --- | --- |
| Pine Hollow | Timber A-frame and workshop | Single haul road, yellow seat |
| Copper Crown | Twin towers and brick mill | Twin tracks, red seat |
| The Drowned Works | Snow-capped pump house | Trestle and flooded cistern, cyan seat |

New supply barrels contain 3–6 stacks of Create components when available or ordinary mining supplies otherwise. Existing loot tables and previously generated barrels are left alone. Create also adds gears, machinery and metal spur supports.

With **Create 6.0.10** and **Steam ’n’ Rails 1.8.2**, approach the bottom landing in survival or creative. Give the railway several seconds to load. One **Pit Pony** locomotive appears at the station once the track graph is ready and the parking space is clear. Right-click the colored seat and use the controls at either end. The engine is a saved Create train. Taking it away does not cause another to spawn. Twin connecting curves let trains enter offshoots from both directions. Vanilla rails use switch levers.

| Installed mods | Surface | Underground |
| --- | --- | --- |
| Create and Steam ’n’ Rails | Standard Create | Narrow gauge |
| Create alone | Standard Create | Vanilla |
| Neither | Vanilla | Vanilla |

The default surface block with Create is `create:track`. The narrow track in the test pack is `railways:track_create_andesite_narrow`. Keep the same mods installed across a world to avoid incompatible sections. Existing chunks keep their original tracks.

## Mine Survey Bench

Survey benches are permanent once placed, including in Creative. Right-click to use one. Mining, explosions, pistons and railway construction cannot remove it. If a route crosses a bench, the planner marks its location and stops before spending materials. An operator can still remove a misplaced bench with `/setblock <x> <y> <z> air`.

New main lines reach 48 blocks each way from the bottom station. Each side keeps a branch and its short spur. Copper Crown has two parallel lines. Previously generated tunnels stay in place.

Look beside the bottom landing for the copper-trimmed table with a map on top. You can also craft one. Across the top row place paper, a compass and paper. Across the middle place an iron ingot, a crafting table and an iron ingot. Put one copper ingot in the bottom center.

1. Right-click the bench. The north-up map shows a 177 × 177 window at bench height. Gold lines are rails, outlined squares are rail ends and blue marks the bench. Drag with the left mouse button, or pan 16 blocks at a time with WASD or the arrow keys. Scroll to zoom from 1× to 8× around the pointer. Right-click the map or press **Home** to return to the bench. Panning reads loaded terrain only.
2. Choose an end on the map or cycle with the arrows. Pick **Ahead** and 8, 16, 24 or 32 blocks. Use **Up** and **Down** to set a height change of up to one block per eight blocks of run. **Flat** resets the grade. The readout shows the destination Y. Both lines of a twin track rise and fall together.
3. Use **Left** or **Right** for a level 90° bend of at least 16 blocks on single or twin track. Use **Spur left** or **Spur right** to keep the main line going for 16 blocks and branch off halfway along it. The distance buttons set the single spur length. Both ends are saved. Narrow gauge gets curves from both directions. Vanilla gets a lever at the junction.
4. On twin narrow gauge, **X** builds a level 16-block scissors crossover with both straight paths intact. New Copper Crown stations have one on each approach. Steer into a crossover to change lines.
5. Each eight blocks of one track costs **2 iron ingots, 4 planks and 8 rails**. The preview counts the main line and spur together. A crossover costs 8 iron, 16 planks and 48 narrow tracks including the diagonals. Creative is free.
6. Click **Survey route** if the route needs to load. Check the map and price before clicking **Build shaft**. The map follows the new end at the same zoom and keeps your last order selected. Click Build again to repeat. **Ends** or the End key cycles through up to 64 saved ends per bench, including those at other elevations.

### Junctions on existing track

Click a straight section of gold track on the map, away from the square end markers. Zoom in to select an exact block. The **Existing Track** controls show the heading used for left and right. Select **Build junction** to confirm.

- **Turn left** and **Turn right** add an 8, 16, 24 or 32 block side line. On twin track the turn starts on the outside rail. Narrow gauge uses two curves so trains can enter from either direction. Leave three straight blocks on either side of the turn. Vanilla rails use a lever. Only the new side line costs materials, and its end is saved.
- **X crossover** connects two parallel narrow tracks four blocks apart. Click either track halfway along nine clear, level blocks. Both straight paths remain. Adding the diagonals costs 4 iron ingots, 8 planks and 16 narrow tracks. The map stays in place.
- **Automatic crossings** appear when you build a level line straight across compatible narrow track at the same height. Each intersection uses Create's diamond crossing. Trains continue straight on their own line. Vanilla rails, incompatible gauges and curve anchors cannot share that crossing, so the planner stops before taking materials.

**Building can destroy player builds, inventories, machinery and bedrock.** A gold marker warns of the first unusual block in the cut. Keep people and trains clear. The server checks permissions, world boundaries, occupied placements, materials and live track before construction.

Wet sections automatically receive glass roofs with glowstone along the center and seals at exposed water faces. Three or more open blocks below the bed trigger masonry arches and crossbeams. Paired piers reach solid ground up to 128 blocks below track level. Deeper spans use the arch alone. These features are included in the displayed cost.

![Workbench spur preview](docs/survey-map.png)

The map can pan 192 blocks beyond the bounds of the bench and its saved ends in each direction. That area grows as you build. A survey only holds one route for a short time. If it unloads, survey it again before building.

![Twin line crossover](docs/crossover.png)

![A flooded spur with a glass roof](docs/WetSpur.png)

![Blackstone bridge test](docs/Bridge.png)

## Existing worlds

A fresh world is recommended for testing. Old shafts with intact landing markers retain their previous floors. At an old landing, right-click the lodestone to call the cage, then right-click the cage to repair or travel. If an old broken cage is stranded, call it from the surface. Existing chunks keep the old layout. Newly generated lines can end abruptly at old borders. The operator command `/descent widen_spur` targets old restrictive support frames near you.

## Pit Pony controls

Walk into either exterior brass ladder to climb onto the open side step. The colored seat between the controls is for the driver. The two light gray seats are for passengers. Face the stand at the end you want to drive toward, then press forward.

Each control stand sits over a small narrow-gauge bogey, one block in from the end. The engine spawns assembled. Keep it assembled to preserve the compact wheelbase. Create 6.0.10 stations require at least three blocks between bogey centers for manual assembly, so a disassembled engine needs wider spacing to reassemble. Existing saved trains keep their original blocks and wheelbase.

![Pit Pony with two control stands facing the driver's seat](docs/pit-pony.png)

## Building the companion

Use Python 3.11 or newer and a JDK with Java 21 support. Supply the local NeoForge 21.1.269 server libraries directory, a supported terrain JAR, the mapped Minecraft 1.21.1 client JAR, the NeoForge 21.1.269 client patch JAR and the Create 6.0.10 mod JAR in that order.

```sh
python3 build.py "$LIBRARIES" "$TERRAIN" "$MAPPED_CLIENT" "$NEOFORGE_CLIENT" "$CREATE_API"
```

The build writes only `build/create-abandoned-mines-1.21.1-1.4.0-beta.3.jar`. Create is a compile dependency for the optional train bridge. The build keeps all dependency JARs and compile-only annotations out of the mod. Run `java tools/LiftTextures.java` from this directory to regenerate the lift texture sheets.


The standalone regression check in `tools/RouteTest.java` uses the built mod and mapped server libraries on the Java classpath. Compile it with `javac --release 21 -proc:none -cp "$CP" -d build/tests tools/RouteTest.java` and run `java -cp "build/tests:$CP" descentmines.RouteTest`. Put the patched server JAR first in `CP`. The test covers the route options, twin end geometry, spur costs, bookmarks, packet masks and saved elevations.
