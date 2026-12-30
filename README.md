![Abandoned Mines](docs/banner.png)

# Abandoned Mines 1.3.1-local.391

An optional companion to [The Long Descent](https://github.com/Sgtwaffles22/the-long-descent). Explore abandoned headframes, repair their hoists and ride down to long rail galleries.

**Minecraft Java 1.21.1 · NeoForge 21.1.269 · Java 21**

[Companion releases](https://github.com/Sgtwaffles22/abandoned-mines/releases) · [Report an issue](https://github.com/Sgtwaffles22/abandoned-mines/issues)

## Compatibility

This compatibility release adds [The Long Descent 3.9.1](https://github.com/Sgtwaffles22/the-long-descent/releases/tag/v3.9.1) to the accepted versions and keeps support for 3.9.0, alpha.11 and alpha.13. The alpha.12 experiment includes mines and remains excluded. All gameplay code and assets are identical to Abandoned Mines 1.3.1.

[Download Abandoned Mines 1.3.1-local.391](https://github.com/Sgtwaffles22/abandoned-mines/releases/download/v1.3.1-local.391/descent-mines-1.21.1-1.3.1-local.391.jar). Close Minecraft and stop the server. Replace the previous companion on the server and every client. Keep one matching terrain JAR installed. The [rail guard](docs/RAIL-GUARD.md) runs on dedicated servers with Create 6.0.10. Remove any standalone Doodles Mine Guard JAR.

**New in 1.3.0** — Start with a short railway and use the Mine Survey Bench to extend it in the direction you choose.

Main tunnels and connecting branches use deepslate bricks at Pine Hollow, polished blackstone bricks at Copper Crown and mossy stone bricks at The Drowned Works. Only short spurs use Create girder frames. Without Create, spurs keep their original wood or brick supports. Previously generated chunks keep their existing frames.

![Copper Crown surface cage with the call button to the right](docs/landing.png)

## Trying an elevator

1. Start a fresh **Hadal Depths** world with structures enabled. With cheats enabled, run `/descent locate mine`. Add `pine_hollow`, `copper_crown` or `drowned_works` for a specific design. The command surveys candidate locations. Generation conflicts can prevent a building from appearing.
2. At the surface, right-click the **cage**. If damaged, it tells you the repair cost. Right-click the cage holding an iron ingot with all the supplies in your inventory. Power is restored at every landing. Creative players can repair with one iron ingot in hand.
3. Have everyone step fully onto the deck. One rider right-clicks the cage and selects a destination for the group. The current floor is green. Esc cancels. Selecting a floor from the platform sends an empty cage and leaves you there. An occupied cage won’t accept a call or dispatch from outside.
4. Each rider can walk with WASD inside the guard rails. Sneak to return to your departure landing. Other riders continue to their destination. If the last rider leaves before arrival, the empty cage travels back.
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

1. Right-click the bench. The north-up map covers 177 × 177 blocks at bench height. Gold lines are rails, outlined squares are rail ends and blue marks the bench. Move the cursor over the map to read coordinates. Dark unsurveyed squares are outside the loaded area.
2. Click an end or cycle with the arrows. Pick a destination dot or use the direction and distance buttons. Single lines can run straight for 8, 16, 24 or 32 blocks. A left or right bend runs 8 blocks forward before turning and costs at least 16 blocks. Both tracks of a twin line extend straight together.
3. The panel shows inventory counts and the price. Each 8 blocks of **one track** costs **2 iron ingots, 4 planks and 8 rails**. Mix any planks. Use regular rails with vanilla tracks or the matching narrow-gauge track with Create and Steam ’n’ Rails. Keep materials in your main inventory or hotbar. Creative building is free.
4. Check the preview before confirming. **Build shaft** excavates the route immediately, including ordinary stone and ore, without returning drops. It installs a track bed, lights and rails. Main lines use brick frames. Extending a spur with steel frames continues the girders. Fluids, containers, other tracks, protected blocks and unloaded sections can prevent construction. Avoid routes through player builds made of natural rock. The server rechecks the route and payment before building.
5. Reopen to survey the new end. For longer lines move the bench toward the work site on the same Y level as the track. A rail end needs at least three straight supported track blocks. Carry a spare bench to expand an existing mine.

## Existing worlds

A fresh world is recommended for testing. Old shafts with intact landing markers retain their previous floors. At an old landing, right-click the lodestone to call the cage, then right-click the cage to repair or travel. If an old broken cage is stranded, call it from the surface. Existing chunks keep the old layout. Newly generated lines can end abruptly at old borders. The operator command `/descent widen_spur` targets old restrictive support frames near you.

## Pit Pony controls

Both stands face the center seat. Choose the stand at the end you want to drive toward, then press forward. The change applies to newly assembled engines. Existing Create trains keep their saved blocks.

![Pit Pony with two control stands facing the driver's seat](docs/pit-pony.png)

## Building the companion

Use Python 3.10 or newer and a JDK with Java 21 support. Supply the local NeoForge 21.1.269 server libraries directory, the 3.9.1 terrain JAR, the mapped Minecraft 1.21.1 client JAR, the NeoForge 21.1.269 client patch JAR and the Create 6.0.10 mod JAR in that order.

```sh
python3 build.py "$LIBRARIES" "$TERRAIN" "$MAPPED_CLIENT" "$NEOFORGE_CLIENT" "$CREATE_API"
```

The build writes only `build/descent-mines-1.21.1-1.3.1-local.391.jar`. Create is a compile dependency for the optional train bridge. The build keeps all dependency JARs and compile-only annotations out of the mod. Run `java tools/LiftTextures.java` from this directory to regenerate the lift texture sheets.
