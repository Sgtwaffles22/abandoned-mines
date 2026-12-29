![Abandoned Mines](docs/banner.png)

# Abandoned Mines 1.2.4

An optional companion to [The Long Descent](https://github.com/Sgtwaffles22/the-long-descent). Explore abandoned headframes, repair their hoists and ride down to long rail galleries.

**Minecraft Java 1.21.1 · NeoForge 21.1.269 · Java 21**

[Download the companion](https://github.com/Sgtwaffles22/abandoned-mines/releases/tag/v1.2.4) · [Report an issue](https://github.com/Sgtwaffles22/abandoned-mines/issues)

## Compatibility

Abandoned Mines 1.2.4 supports **The Long Descent 3.9.0-alpha.13** and **3.9.0-alpha.11**. The alpha.12 experiment already contains mines, so the companion excludes it. Terrain 3.8.2 is also incompatible.

### Updating to 1.2.4

1. Stop the server and close Minecraft. Remove any older Abandoned Mines JAR and **remove Doodles Mine Guard** from the server if installed. The standalone guard conflicts with the built-in fix.
2. Put `descent-mines-1.21.1-1.2.4.jar` in `mods/` on the server and every client. Keep the compatible terrain JAR and your existing rail mods.
3. Start the server and reconnect. Existing mines, trains and multiplayer elevators need no conversion. Distant Horizons settings stay unchanged.

[Version 1.2.4](docs/RAIL-GUARD.md) limits Create's work at the edge of loaded terrain on dedicated servers. Create remains optional. The multiplayer elevator changes from 1.2.3 are included.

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

New supply barrels contain 3–6 stacks of Create components when available or ordinary mining supplies otherwise. Existing loot tables and previously generated barrels are left alone. Create also adds gears, machinery and metal supports.

With **Create 6.0.10** and **Steam ’n’ Rails 1.8.2**, approach the bottom landing in survival or creative. Give the railway several seconds to load. One **Pit Pony** locomotive appears at the station once the track graph is ready and the parking space is clear. Right-click the colored seat and use the controls at either end. The engine is a saved Create train. Taking it away does not cause another to spawn. Twin connecting curves let trains enter offshoots from both directions. Vanilla rails use switch levers.

| Installed mods | Surface | Underground |
| --- | --- | --- |
| Create and Steam ’n’ Rails | Standard Create | Narrow gauge |
| Create alone | Standard Create | Vanilla |
| Neither | Vanilla | Vanilla |

The default surface block with Create is `create:track`. The narrow track in the test pack is `railways:track_create_andesite_narrow`. Keep the same mods installed across a world to avoid incompatible sections. Existing chunks keep their original tracks.

Each underground main line extends **2,048–2,560 blocks each way** from the shaft, for **4,097–5,121 rail positions** including the center. Copper Crown has two main lines. Additional spurs appear farther out. Only the sections inside generated chunks are built. Existing terrain, protected structures and competing world generation can interrupt a route. These lengths describe the generation plan.

On dedicated servers with Create 6.0.10, long lines may connect in stages as chunks load. If a route breaks at a chunk boundary, load both sides and trigger a nearby track update. See the [rail guard guide](docs/RAIL-GUARD.md) for details.

## Existing worlds

A fresh world is recommended for testing. Old shafts with intact landing markers retain their previous floors. At an old landing, right-click the lodestone to call the cage, then right-click the cage to repair or travel. If an old broken cage is stranded, call it from the surface. Existing chunks keep the old layout. Newly generated lines can end abruptly at old borders. The operator command `/descent widen_spur` targets old restrictive support frames near you.

## Pit Pony controls

Both stands face the center seat. Choose the stand at the end you want to drive toward, then press forward. The change applies to newly assembled engines. Existing Create trains keep their saved blocks.

![Pit Pony with two control stands facing the driver's seat](docs/pit-pony.png)

## Building the companion

Use Python 3.10 or newer and a JDK with Java 21 support. Supply the local NeoForge 21.1.269 server libraries directory, the alpha.13 or alpha.11 terrain JAR, the mapped Minecraft 1.21.1 client JAR, the NeoForge 21.1.269 client patch JAR and the Create 6.0.10 mod JAR in that order.

```sh
python3 build.py "$LIBRARIES" "$TERRAIN" "$MAPPED_CLIENT" "$NEOFORGE_CLIENT" "$CREATE_API"
```

The build writes only `build/descent-mines-1.21.1-1.2.4.jar`. Create is a compile dependency for the optional train bridge. The build keeps all dependency JARs and compile-only annotations out of the mod. Run `java tools/LiftTextures.java` from this directory to regenerate the lift texture sheets.
