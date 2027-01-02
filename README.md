![Create: Abandoned Mines](docs/banner.png)

# Create: Abandoned Mines 1.3.4

An optional companion to [Terra Profunda](https://github.com/Sgtwaffles22/terra-profunda) (formerly The Long Descent). Explore abandoned headframes, repair their hoists and ride down to long rail galleries.

**Minecraft Java 1.21.1 · NeoForge 21.1.269 · Java 21**

[Companion releases](https://github.com/Sgtwaffles22/create-abandoned-mines/releases) · [Report an issue](https://github.com/Sgtwaffles22/create-abandoned-mines/issues)

## Current prerelease

[Download 29.3.beta](https://github.com/Sgtwaffles22/create-abandoned-mines/releases/tag/v29.3.beta) · [Beta guide and source](https://github.com/Sgtwaffles22/create-abandoned-mines/tree/v29.3.beta#readme) · [XL8 quick start](https://github.com/Sgtwaffles22/create-abandoned-mines/blob/v29.3.beta/docs/XL8.md#first-cut)

Run `/terra locate mine` and click the green coordinates to fill in a teleport command for the surface entrance. Press Enter when ready. This beta also includes the XL8 mining crawler, charging gantry and control rooms. Create enables the XL8. Terra Profunda is optional for a standard Overworld.

## Compatibility for earlier releases

- **Terra Profunda 4.0.x:** install [Create: Abandoned Mines 1.4.0-beta.3](https://github.com/Sgtwaffles22/create-abandoned-mines/releases/tag/v1.4.0-beta.3), a prerelease tested against Terra Profunda 4.0.1. It also supports The Long Descent 3.9.x. See the [beta guide](https://github.com/Sgtwaffles22/create-abandoned-mines/tree/v1.4.0-beta.3#readme) for its newer features.
- **The Long Descent 3.9.x:** [Abandoned Mines 1.3.4](https://github.com/Sgtwaffles22/create-abandoned-mines/releases/tag/v1.3.4) is the stable release covered by the documentation below. This build was tested with [The Long Descent 3.9.2](https://github.com/Sgtwaffles22/terra-profunda/releases/tag/v3.9.2).

Close Minecraft, stop the server and back up your world. Replace the previous companion with the chosen compatible version on the server and every client. Keep one matching terrain JAR installed. The [rail guard](docs/RAIL-GUARD.md) runs on dedicated servers with Create 6.0.10. Remove any standalone Doodles Mine Guard JAR.

## New in 1.3.4

Extend either end of the railway from the original survey bench. Drag the map in any direction at 1× or while zoomed in. The map follows each paid extension and the bench remembers its rail ends between visits.

In newly generated mines, a vanilla mineshaft corridor crossing the middle of the shaft can be sealed behind its lining. The central station and its lift share the same generation check. Unrelated structures and block entities such as cave spider spawners can still exclude a site. Existing chunks stay as they are.

## Mine features

- Zoom and pan the [Mine Survey Bench map](#mine-survey-bench). Fungal terrain is diggable. If a route is blocked, check the marked location.
- Ride the elevator from the spot where you boarded. When the gate opens, walk out or choose the next floor.
- Newly assembled [Pit Pony locomotives](#pit-pony-controls) have two narrow-gauge bogeys under the control stands, exterior brass ladders and three seats.

Main tunnels and connecting branches use deepslate bricks at Pine Hollow, polished blackstone bricks at Copper Crown and mossy stone bricks at The Drowned Works. Only short spurs use Create girder frames. Without Create, spurs keep their original wood or brick supports. Previously generated chunks keep their existing frames.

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

New main lines reach 48 blocks each way from the bottom station. Each side keeps a branch and its short spur. Copper Crown has two parallel lines. Previously generated tunnels stay in place.

Look beside the bottom landing for the copper-trimmed table with a map on top. You can also craft one. Across the top row place paper, a compass and paper. Across the middle place an iron ingot, a crafting table and an iron ingot. Put one copper ingot in the bottom center.

1. Right-click the bench. The north-up map shows a 177 × 177 window at bench height. Gold lines are rails, outlined squares are rail ends and blue marks the bench. Drag with the left mouse button, or pan 16 blocks at a time with WASD or the arrow keys. Scroll to zoom from 1× to 8× around the pointer. Right-click the map or press **Home** to return to the bench. Panning reads loaded terrain only.
2. Click an end or cycle with the arrows. Pick a destination dot or use the direction and distance buttons. Single lines can run straight for 8, 16, 24 or 32 blocks. A left or right bend runs 8 blocks forward before turning and costs at least 16 blocks. Both tracks of a twin line extend straight together.
3. The panel shows inventory counts and the price. Each 8 blocks of **one track** costs **2 iron ingots, 4 planks and 8 rails**. Mix any planks. Use regular rails with vanilla tracks or the matching narrow-gauge track with Create and Steam ’n’ Rails. Keep materials in your main inventory or hotbar. Creative building is free.
4. If the route enters dark, unloaded terrain, click **Survey route**. The server temporarily loads the selected route for inspection. Surveying is free. If the route is clear, check the preview and click **Build shaft** to confirm. Construction excavates the route immediately, including stone, ore, mycelium, mushrooms and other natural cave growth, without returning drops. It installs a track bed, lights and rails. Main lines use brick frames. Extending a spur with steel frames continues the girders. A red marker identifies the first obstruction. The panel identifies the obstruction or prompts you to survey unloaded terrain. Fluids, machinery, containers, other tracks and protected blocks can prevent construction. Avoid routes through player builds made of natural rock. The server rechecks the route and payment before building.
5. After construction the map centers on the new rail end. Continue building from the same bench. Click **Ends** or press **End** to cycle through the most recent ends extended by this bench. The server saves up to 64 endpoints per bench location, shared by players. Previously built lines become bookmarked when you extend them with this version. A rail end needs three straight, supported track blocks.

The map can pan 192 blocks beyond the bounds of the bench and its saved ends in each direction. That area grows as you build. A survey only holds one route for a short time. If it unloads, survey it again before building.

![A second 32-block order from the same bench at 1× zoom](docs/survey-map.png)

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

The build writes only `build/descent-mines-1.21.1-1.3.4.jar`. Create is a compile dependency for the optional train bridge. The build keeps all dependency JARs and compile-only annotations out of the mod. Run `java tools/LiftTextures.java` from this directory to regenerate the lift texture sheets.
