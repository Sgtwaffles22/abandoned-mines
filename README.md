![Create: Abandoned Mines](docs/banner.png)

# Create: Abandoned Mines 1.4.0-beta.12.6

Explore abandoned mines in the standard Overworld or in a deep terrain preset. Ride down to underground rail galleries and extend them from the Mine Survey Bench.

**Minecraft Java 1.21.1 · NeoForge 21.1.269 · Java 21**

[Releases](https://github.com/Sgtwaffles22/create-abandoned-mines/releases) · [Report an issue](https://github.com/Sgtwaffles22/create-abandoned-mines/issues)

## Compatibility

**Terra Profunda is optional as of Beta 11.7.** Start a normal Overworld with structures enabled and explore new chunks. Create adds Girder Drives and standard-gauge tracks. Install Steam ’n’ Rails alongside Create for narrow-gauge trains. With neither installed, mines use the original lifts and vanilla rails.

If your save uses a [Terra Profunda](https://github.com/Sgtwaffles22/terra-profunda) world preset, keep its terrain mod installed. This update preserves deep-world generation and the `descent_mines` ID. It does not convert a save to vanilla terrain.

Close Minecraft, stop the server and back up your world. On the server and every client, replace the previous mod JAR (including older `abandoned-mines-` or `descent-mines-` files) with `create-abandoned-mines-1.21.1-1.4.0-beta.12.6.jar`. The [rail guard](docs/RAIL-GUARD.md) runs on dedicated servers with Create 6.0.10. Remove any standalone Doodles Mine Guard JAR.

## Girder Drive controls

On an assembled Girder Drive elevator, aim at any part of the Contraption Controls and scroll down for a lower floor or up for a higher one. Right-click to confirm. Aim away to scroll the hotbar. The car requests its floor list from Create when you return to an already assembled elevator.

The new drive model uses solid guide shoes that retract at wider girder joints. It replaces the temporary exposed rollers and gears on placed and moving drives. Existing elevators pick up the new model automatically.

## Restoring a mine

A new mine starts with a surface building, two sealed lift bays and an empty yard. Look for the **RESTORATION** sign at the front entrance and right-click the bench beside it. The side rooms have clear floors of 7×10 blocks beside the freight tower and 11×10 blocks in the opposite wing. Both have seven clear blocks of height under the beams. Lanterns light the yard.

New Create entrances have a metal girder frame under the copper canopy. Once the last upgrade finishes, the surface Restoration Bench and its original sign disappear. Previously completed sites clear them when the chunk ticks again. The underground Mine Survey Bench stays in place.

**Deposit materials** takes up to 64 of each outstanding item from your main inventory. Any planks count. Everyone at this site shares the same ledger. Close the screen to gather more and return when ready. Each stage has a separate **Build** button. In Creative use **Build free** to test one stage at a time.

| Stage | Iron ingots | Planks | Additional materials with Create |
| --- | ---: | ---: | --- |
| Passenger lift | 48 | 64 | 32 metal girders |
| Freight lift | 64 | 96 | 48 metal girders and 3 item vaults |
| Mine station | 96 | 192 | 48 andesite alloy |
| Rail network | 128 | 128 | 128 underground tracks and 40 standard tracks |
| Trains | 192 | 64 | 16 railway casings and 4 precision mechanisms |

The panel shows the installed track type. Without Steam ’n’ Rails the underground cost uses vanilla rails. Without Create the first three stages only require iron and planks, the railway uses 128 vanilla rails and there is no train stage.

Keep the lift bays, mine footprint and siding clear. Restoration excavates terrain along the generated routes. The shafts open first, and the mine entrances open at stage three. Stay nearby while construction runs. Unloaded work resumes when the bench ticks again. If the panel reports a blockage, clear the bay or siding and retry with the same deposit.

The **Mine Station** stage opens one service ladder behind the shorter wing. Look for the hatch between two lanterns. The lined shaft runs down to a lit passage at the back of the lower hall, between the two lift bays. With Create, the open hall has a stepped arch along the platform. Four outer posts join the horizontal girder rings up each shaft to the underside of the surface floor. The four inner guides carry the lift.

The **Mine Survey Bench** unlocks after the railway is built. Find it against the back wall beside the ladder passage. Existing benches at the older trackside position still recognize the original mine style. The final stage enables the surface Ore Express and, with narrow gauge installed, the Pit Pony below. Visit each station to let its train assemble.

These stages apply to newly generated mines. Existing facilities, mill machinery, floor contacts and rail networks keep their layouts.

### Girder Drive and Create elevators

The starter car has a 5×5 industrial iron rim, an andesite casing inset, four slim girder posts and open sides. Each roof corner has a Girder Drive. Four vertical guides connect to a 9×9 outer girder frame. Iron surrounds cover the landing edges up to the service ladder hatch on both lifts. A flush, lit opening connects each lower landing to the mine. The freight car keeps its three vaults and side interface. Both lifts run between **Surface** and **Mines**. The car stays assembled between calls.

The expanded shafts and cleared rooms only appear in new mines. The freight tower sits two blocks closer to the main hall to keep its walls inside the yard. Existing structures and player builds stay in place.

**Both restored lifts start automatically** when you approach the mine. Intact four-drive starter cars from Beta 12 also start on the first visit. Stand on the deck, point at the Contraption Controls near the back, scroll to select a floor and right-click to travel. The small button on the right side of each threshold calls the car using redstone. Stay clear of the open sides during travel.

To edit a stopped car, click a drive with an empty hand. The car stays disassembled until you restart it. For a starter car, right-click the controls with an empty hand or click a roof drive. For a custom assembly, use the drive.

### Build your own elevator

1. Build a vertical line of Create Metal Girders. Place the Girder Drive against its side. The drive is self-powered and leaves Create’s rope settings unchanged.
2. Build your platform around the drive. Use **Super Glue** to attach the drive, deck, walls, storage and controls. Keep the guide and stationary landings outside the glue selection. Leave the entire path clear. The starter car’s dimensions are optional.
3. Fit exactly one horizontal **Redstone Contact** on the car. At the starting floor, place a second contact directly opposite, facing it. Repeat the fixed contact at the same X and Z for each stop. Extend the guide far enough for the drive to reach every stop.
4. Add **Contraption Controls** anywhere accessible on the car. Right-click the drive to assemble. Create registers the matching contacts as elevator floors. Use Create’s contact names and redstone inputs to label and call them.
5. To extend the travel range or edit the build, stop at a floor, click a drive, make the changes and reassemble.

Craft a Girder Drive with a Metal Girder above a Brass Casing, a small Cogwheel on each side of the casing and a Shaft below it. The drive also appears in the mod’s creative tab.

### Build your own ore handling

New sites leave the platforms clear for your loading, processing and storage equipment. The freight lift carries its own vaults and Portable Storage Interface. At either stop, face a stationary interface toward the port at the front left of the car. Leave one air block between them. Supply the lower interface and extract from the upper one. Use the floor contacts to connect your own redstone calls.

At the surface home stop, line up three stationary interfaces with the wagon ports **14, 22 and 30 blocks** behind the station marker. Leave two blocks between opposing interfaces and feed them from your processing line. The trains and their onboard inventories work independently of the former mill.

### Sending the Ore Express

![Ore Express and three seven-block wagons](docs/ore-express-siding.png)

The double-ended surface locomotive has low hoods, clear center windscreens and a copper shingle roof. Leave four clear blocks above the rails for the engine. Both locomotives have one brass ladder block on each side at footplate height. The optional Steam ’n’ Rails panels add vents, brass edging and nose markings.

**Updating an existing train**

Disassemble it at a Create station. Remove the bottom brass ladder block on each side, keeping the ones attached to the footplates. On the Ore Express, also remove the five metal girders and two lightning rods above the copper shingles. Reassemble the train at the station. Trains from before Beta 12.4 may also need [wider bogey spacing](#editing-a-train-at-a-create-station).

1. Finish the Trains stage and approach the yard in Survival or Creative. The first nearby player becomes the owner of the double-ended switcher. Climb either brass ladder and use the controls from the central seat. All three wagons start empty.
2. For a shuttle, extend the track at the **wagon end** and place a uniquely named Create station facing away from the mine. The train backs out and returns engine-first.
3. For a straight unloading platform, count **3, 11 and 19 blocks** back along the track from the destination stop toward the mine. At each offset place a Portable Storage Interface four blocks to the side and two blocks above the rail. Face it toward the train, leaving two air blocks between the interfaces. Extract items into your storage.
4. Right-click the brass casing under **ORE EXPRESS** with an empty main hand to select a connected station. Sneak-right-click to start or stop the shuttle. Only the owner or a server operator can change the route. The train waits for cargo and a pause in loading, travels to the selected stop and returns when empty.

The creative tab contains the Mine Survey Bench and, with Create installed, the Girder Drive. The building kit and slat conveyor are retired. Previous registry IDs remain readable for saved chunks, trains and inventories. Old parts now use stock appearances and old hoists keep their rear outlets. No existing buildings are regenerated.

The front siding has 39 blocks of straight track, two clear blocks beyond each end and a seven-block-wide, eight-block-high train corridor. With Create installed, connect standard-gauge track at either end. Without Create, the yard uses vanilla rails, barrels and masonry.

Explore new terrain to see the changes. Existing sites, player connections and saved underground networks keep their original layouts.

## Track planner and tunnel finishes

![Two waypoints, a one-block climb and a 112-block order on the Mine Survey Bench](docs/planner.png)

Select a rail end at the **Mine Survey Bench**, then click **Plan** above the direction arrows. The short **Build shaft** controls are still available outside the planner.

1. Click ahead to draw a route. Each gold point is a snapped waypoint. Click to one side to turn. The planner fits a level bend between straight runs and keeps both lanes together on twin track. Use up to 16 points and 256 blocks per order. To reverse direction, make two turns. Avoid folding a plan back over itself.
2. Click **+** or **−** to change the last waypoint’s Y. Allow eight straight blocks per block of height change. The route shows rises in blue, descents in orange and level sections in green. The terrain map stays at the starting elevation.
3. Drag to pan, scroll to zoom, or use **End** to focus the last point. **Fit** shows the whole route. Click the overview to return to editing. Right-click the map or press Backspace to remove the last point. **Clear** discards the drawing.
4. Choose the original mine finish, timber, blackstone, deepslate or industrial copper. Cycle the lights between the original design, lanterns, soul lanterns, froglights and glowstone. Choose a support every 4, 6 or 8 blocks. Tight bends leave room for the train, and glass roofs keep their own lighting.
5. **Preview** checks the full route and shows crossings, bridge and glass requirements. The sidebar totals iron, planks and rails. Creative shows the equivalent cost and spends nothing. **Build plan** checks the site again and builds the sections together. Panning alone never generates terrain. A preview can load chunks along the proposed route.

![The same route rebuilt level with timber frames and lanterns every eight blocks](docs/timber-bridge.png)

### Working on existing track

Click a straight rail on the regular map, then **Plan**. The top-right button cycles between the projects available there.

- **Renovate** changes the finish of a straight, level stretch. Click its last rail. The length includes your starting rail and snaps to multiples of eight. Renovation reuses the rails and costs 2 iron and 4 planks per eight blocks per lane.
- **Double left** and **Double right** add a parallel lane four blocks away. Left and right follow the direction from your first click to your last. You pay for the new lane. Add crossovers with **X** from the regular bench.
- **Branch** starts a turnout toward your first point. Keep adding waypoints to extend it. Compatible perpendicular narrow tracks create diamond crossings automatically. Vanilla rails use a lever for a branch and cannot form diamonds.

**Mine before extending track.** Both the short build and the planner check the route before charging for construction. Clear all five blocks of height starting at the rail level, five wide for single track or nine for double. Leave a solid floor. Existing solid boundaries stay in place. Grades need an extra block of height. Clear extra room for turns, branches and station platforms by hand. The bench shows the first obstruction. Use **Undo**, then **Confirm?**, to reverse the most recent planner job and refund the exact materials while the same bench screen remains open. A new build replaces the previous undo record. Undo is unavailable if construction replaced a block entity. Changed blocks, equipment, rail ends, protected areas or trains can also prevent undo. Existing sites only change where you order construction.

## Creative inventory

Open the **Create: Abandoned Mines** tab using the Mine Survey Bench icon. The bench is currently the only active item unique to this mod.

## Automated mining

![Mining controls with a powered drill and a 16-item pickup threshold](docs/mining.png)

Mining requires Create and Steam ’n’ Rails narrow gauge. Existing stations and manually scheduled trains keep their settings.

1. Select the middle of **25 straight, level rails** on a spur or main line. Choose **Station / Loop → Mine**, select the side facing the deposit and build. Allow room for the platform and for the bore extending beyond its back wall. The platform costs 32 iron ingots and 48 planks.
2. Connect your Create power source to the input shaft at the coordinates in **Mining**. One gearbox drives the drill and belt. Reverse the rotation if the belt runs away from the loading funnel.
3. Choose **Start drill**. The powered head works a 3×3 face up to 48 blocks beyond the platform. It uses real block drops without Fortune. Ore travels down the belt to the middle overhead vault, which aligns with a wagon from either approach. Waste rock collects in the separate lower vault. Empty that vault as needed.
4. Build an **Unload** stop on the same railway. In **Mining** select it, set a pickup threshold and choose a specific Pit Pony or **Nearest idle**. Enable automatic pickup. Use **Traffic** to manage a journey already underway.

The production figure counts ore items extracted over the last 1,200 game ticks. **Ready** includes the middle vault and the chute feeding the train. Items still on the belt are in transit. The station remembers its settings, mining progress and any drops awaiting transfer. The rolling production figure starts fresh when the world loads.

When several loads are ready, the largest stock gets first choice of an empty, stationary, unoccupied Pony. A scheduled pickup claims the station until the journey ends. The train waits for loading activity to settle, unloads until empty and becomes available for another assignment. Pausing a drill leaves pickups enabled. Disabling pickups allows the current order to finish.

Keep the builder online in the same dimension and keep the station, mining face and transfer stops loaded. The drill stops at fluids, block entities, protected locations and blocks outside its terrain and ore list. A blocked face can be cleared by hand. Choose the site carefully because construction and mining change the world.

## Live railway map

![A Pit Pony with two wagons between load and unload stations](docs/traffic.png)

Open the **Mine Survey Bench** to see traffic on the current survey level. Click **Traffic** for the dispatch view with a legend, train speeds in blocks per second and X/Z coordinates. Drag to pan, scroll to zoom or use **Ends** to revisit a saved level. **Build** restores the construction controls. Opening either view leaves the trains running.

- **Cyan squares** mark trains. The outlined square follows the first visible carriage, and smaller squares mark the other cars. Hover over a marker for the train name and speed.
- **Orange rails** show sections occupied by a train. A long section can stay orange until the last wagon clears it. On lines without intermediate signals, one section may cover the entire line. Blue marks sections reserved ahead by a train.
- **Signal lights** show Create’s live state. Green means clear, yellow means caution, red means stop and gray means invalid. Opposing heads appear on opposite sides of the same rail. Hover over a light for its state and the signal block’s coordinates.

The map samples traffic every five server ticks while the bench is open. The signal list and track layout refresh every two seconds and on a new survey. The overlay uses the surveyed area and does not force chunks to load. The sidebar counts the full survey page, including markers outside the zoomed view. Vanilla minecarts on the fallback railway show their location and occupied cell.

## Switches and stations

With Create and Steam ’n’ Rails installed, open **Traffic** at the Mine Survey Bench.

- Select a gold junction or use **Switches** and the arrows to browse. Choose **Straight**, **Left** or **Right** from the approach. Mint marks the selected exit. Red marks a locked junction. The server checks occupancy, reservations and nearby bogeys again on every change.
- Ordinary forks remember a shared default for manually driven trains. Hold the throttle without steering to take it. Steering overrides the default. **Driver control** clears it. A detected Steam ’n’ Rails switch uses its own available positions and locks. Scheduled trains follow Create navigation and signals.
- Select a purple marker or use **Stops** if a train covers the marker. Browse loaded stations at this survey level, rename an unused stop, check arrivals and recent departures, or call the closest reachable idle Pit Pony you control. A train already at the stop or on its way prevents a second call.
- Freight stops show the items and occupied slots in their vaults. The count excludes items in chutes and wagons. **Use in ore haul** preselects the station for a compatible train. Review the stops before starting the haul.

## Planning routes

![Planning a journey in the Mine Survey Bench](docs/routes.png)

1. In **Traffic**, select your parked Pit Pony, then **Routes**. Click two to eight purple stops in travel order. **Add stop** also lists up to 64 other loaded stops on this railway, including ones outside the map. Use **Undo** to remove the last stop. **Loop** includes the return leg, so leave the return to the first stop off the list.
2. Choose **Preview**. Mint shows the estimated path on this survey level. The estimate includes travel to the first stop. Previewing a route reserves no track. Create chooses the live path as the train travels.
3. Use **Save** to name a plan or **Start** to dispatch. **Saved** lets you load or delete one of up to 16 plans per player in this dimension. Saved plans follow station IDs through renames. Preview again after loading or editing a plan. All stops must be loaded and reachable on the same railway when starting.
4. The schedule waits for cargo activity to settle at each stop. Use **Pause**, **Resume** or **Stop route** in the train panel. A one-way schedule releases the train at the final stop. A loop runs until stopped. Use **Ore haul** for the separate cargo threshold controls.

## Pit Pony dispatch

![Managing the Hollow Express during an ore haul](docs/dispatch.png)

In **Traffic**, click the locomotive, either wagon or a train card. The white outline follows the selected train. **Fleet** returns to the overview. To issue orders you must own the loaded Pit Pony or have operator permissions. Other trains and vanilla carts remain view-only.

- **Rename** updates the train name in Create. Press Enter to save or Escape to cancel.
- **Ore haul** opens the loader and unloader choices for that train. The panel shows the current stop or destination, speed, operating state, item count and occupied wagon slots. A partly filled stack uses one slot.
- **Pause** brakes the train and keeps its route. Wait for it to stop, then choose **Resume** to continue. **Stop route** asks for confirmation before removing the bench schedule. The wagons keep their cargo.
- **Send to station** gives a parked train a single destination. Click a purple stop on the map or use the arrows to browse up to 64 nearby loaded narrow-gauge stops on its railway. Confirm with **Send train**. Create checks the path and handles signals. The train parks on arrival, even after you close the menu.
- A one-way order gives an unnamed destination a coordinate-based name. Give custom stations unique names without wildcards. Stop a bench route before sending a different order. Manage schedules installed outside the bench through Create.

## Automated ore hauling

Use matching builds on the server and clients. Dispatch requires Create and Steam ’n’ Rails narrow gauge. The vanilla railway remains available without those mods.

1. Build a **Load** stop and an **Unload** stop on the same railway using [Station / Loop](#stations-signals-and-passing-loops). On an east–west shuttle put the loader on the left at the east end and the unloader on the right at the west end. Park the train between them. Leave room for all three cars to clear each junction.
2. Feed the high station vaults and provide storage or extraction at the low vaults. Keep the freight stops loaded for Create to transfer items. The original manually aligned landing bays still work for hand driving. Automatic routes use the workbench freight stations with Create station blocks.
3. At the survey bench, click **Ore haul**. Use the arrows to choose your parked Pit Pony and both stops. The train owner or a server operator can dispatch it. The list shows loaded stops on the selected railway. Click **Refresh** after changing track or placing equipment.
4. **Upgrade stops** appears for older two-interface platforms. It adds a third transfer point for wagon-first arrivals at a cost of four iron ingots and eight planks per missing dock. The upgrade checks the site before spending materials. Clear any obstruction and try again if necessary.
5. Choose **Batch** to leave after at least one item arrives and transfers have been idle for three seconds. Choose **Full wagons** to wait for every slot to hold a full stack. Both modes wait for the train to empty at the unloader. All cargo counts, so filter unwanted items at the source.
6. Click **Start hauling**. Create follows the repeating schedule and obeys track signals. The bench gives default stops distinct coordinate names and preserves custom names. Use unique names without wildcards. Stop the route before renaming stops or changing the track.
7. **Stop hauling** removes the bench schedule and releases the train for manual driving. The bench does not replace a schedule installed elsewhere. A full receiving inventory will keep the train at the unloader until you clear space.

## Ore wagons and loading stations

With **Create 6.0.10** and **Steam ’n’ Rails 1.8.2**, each new Pit Pony pulls two wagons. Each wagon has three item vault blocks and a portable storage interface on each side. In the tested pack each wagon holds 60 stacks. Create manages the cargo, transfer timing and save data.

![Seven-block narrow-gauge wagons at Copper Crown](docs/long-ore-wagons.png)

Visit the Mines landing after the Trains stage. Keep the near track clear. At Copper Crown use the line closest to the elevator. Position your own loaders and unloaders opposite the empty wagons.

To add a stop, place platform interfaces **3, 11 and 19 blocks** behind the station marker along a straight line, three blocks sideways from the track center and two above rail level. Face them toward the wagons and leave the intervening block clear. Put a chute and vault above each interface to load, or below to unload.

Existing trains and stations keep their old parts. The old ore station remains registered for existing saves. Newly generated mines use Create equipment and the old station recipe has been retired. Without both rail mods, mines use vanilla rails and skip the freight equipment.

## Changes in 1.3.4

Extend either end of the railway from the original survey bench. Drag the map in any direction at 1× or while zoomed in. The map follows each paid extension and the bench remembers its rail ends between visits.

In newly generated mines, a vanilla mineshaft corridor crossing the middle of the shaft can be sealed behind its lining. The central station and its lift share the same generation check. Unrelated structures and block entities such as cave spider spawners can still exclude a site. Existing chunks stay as they are.

## Mine features

- Zoom and pan the [Mine Survey Bench map](#mine-survey-bench). Check the preview for glass roofs, bridges and blocks you need to clear.
- Ride the elevator from the spot where you boarded. When the car stops, walk out or choose the next floor.
- Newly assembled [Pit Pony locomotives](#pit-pony-controls) have two narrow-gauge bogeys four blocks apart, exterior brass ladders and three seats.

Main tunnels and connecting branches use deepslate bricks at Pine Hollow, polished blackstone bricks at Copper Crown and mossy stone bricks at The Drowned Works. All new spurs use polished blackstone brick frames, including the ones built at the workbench. Previously generated chunks keep their existing frames.



## Trying an elevator

1. Use a normal Overworld or a deep Overworld preset with structures enabled. With cheats enabled, run `/descent locate mine`. Add `pine_hollow`, `copper_crown` or `drowned_works` for a specific design. The command surveys candidate locations. Generation conflicts can prevent a building from appearing.
2. Restore the lifts at the surface bench. For new Create cars, follow [Girder Drive and Create elevators](#girder-drive-and-create-elevators).

### Older cages and vanilla fallback

1. At the surface, right-click the **cage**. If damaged, it tells you the repair cost. Right-click the cage holding an iron ingot with all the supplies in your inventory. Power is restored at every landing. Creative players can repair with one iron ingot in hand.
2. Have everyone step fully onto the deck. One rider right-clicks the cage and selects a destination for the group. The current floor is green. Esc cancels. Selecting a floor from the platform sends an empty cage and leaves you there. An occupied cage won’t accept a call or dispatch from outside.
3. Walk on the moving platform as on other Create contraptions. Stay away from the open doorway until the car docks. All passengers can hold sneak together for six ticks to return early.
4. Ring the **Desk Bell** to the right of the shaft to recall the empty cage. A call does not board players or open the menu. Keep the casings intact. In older mines or without Create, use the original call button.

| Condition | Chance | Iron ingots | Copper ingots | Redstone dust |
| --- | ---: | ---: | ---: | ---: |
| Working | 15% | 0 | 0 | 0 |
| Damaged winch | 45% | 4 | 2 | 1 |
| Jammed brake | 25% | 8 | 4 | 2 |
| Broken drive | 15% | 12 | 6 | 3 |

## Mines and railways

Shafts descend at least 64 blocks and leave 24 blocks between the bottom landing and the world floor. In a standard Overworld the lowest possible landing is Y −40. Deep worlds allow drops of up to 1,500 blocks, with the same clearance above an integrated Nether. New elevators have just two stops, Surface and Mines. Each seed selects one of four compass orientations per site, including its entrances, platforms, tracks and branches.

| Mine | Landmark | Underground |
| --- | --- | --- |
| Pine Hollow | Ochrum brick and green copper | Single haul road, yellow seat |
| Copper Crown | Crimsite brick and copper roof | Twin tracks, red seat |
| The Drowned Works | Tuff brick and oxidized copper | Trestle and flooded cistern, cyan seat |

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

New main lines reach 48 blocks each way from the bottom station. Each side keeps a branch and its short spur. Copper Crown has two parallel lines. Extensions carry the gallery’s brick frames, stair brackets, edging and timber or copper trim into each new section. New station grilles sit flush against their froglights. Previously generated tunnels and stations stay in place.

Look beside the bottom landing for the copper-trimmed table with a map on top. You can also craft one. Across the top row place paper, a compass and paper. Across the middle place an iron ingot, a crafting table and an iron ingot. Put one copper ingot in the bottom center.

1. Right-click the bench. The north-up map shows a 177 × 177 window at bench height. Gold lines are rails, outlined squares are rail ends and blue marks the bench. Drag with the left mouse button, or pan 16 blocks at a time with WASD or the arrow keys. Scroll to zoom from 1× to 8× around the pointer. Right-click the map or press **Home** to return to the bench. Panning reads loaded terrain only.
2. Choose an end on the map or cycle with the arrows. Pick **Ahead** and 8, 16, 24 or 32 blocks. Use **Up** and **Down** to set a height change of up to one block per eight blocks of run. **Flat** resets the grade. The readout shows the destination Y. Both lines of a twin track rise and fall together.
3. Use **Left** or **Right** for a level 90° bend of at least 16 blocks on single or twin track. Use **Spur left** or **Spur right** to keep the main line going for 16 blocks and branch off halfway along it. The distance buttons set the single spur length. Both ends are saved. Narrow gauge gets curves from both directions. Vanilla gets a lever at the junction.
4. On twin narrow gauge, **X** builds a level 16-block scissors crossover with both straight paths intact. New Copper Crown stations have one on each approach. Steer into a crossover to change lines.
5. Each eight blocks of one track costs **2 iron ingots, 4 planks and 8 rails**. The preview counts the main line and spur together. A crossover costs 8 iron, 16 planks and 48 narrow tracks including the diagonals. Creative is free.
6. Click **Survey route** if the route needs to load. Check the map and price before clicking **Build shaft**. The map follows the new end at the same zoom and keeps your last order selected. Once the next section is clear, click Build again to repeat. A green Build button keeps its offer when the survey expires. The server reloads the selected stretch as needed, then checks the rails and price again. Look below the map for the completed coordinates or the reason construction stopped. **Ends** or the End key cycles through up to 64 saved ends per bench, including those at other elevations.

### Stations, signals and passing loops

Click the **middle of a straight, level track** on the map. Choose **Station / Loop**, pick a layout, select **Left** or **Right** relative to the heading shown, and review the highlighted area before building. On double track, the station goes beside the outside rail on the selected side. Existing saves need no regeneration.

| Layout | Straight run | Iron ingots | Planks | Rails |
| --- | ---: | ---: | ---: | ---: |
| Platform | 21 blocks | 8 | 24 | 0 |
| Load or Unload | 25 blocks | 16 | 32 | 0 |
| Mine | 25 blocks | 32 | 48 | 0 |
| Passing loop | 41 blocks | 12 | 24 | 48 |

With Create and Steam 'n' Rails narrow gauge, each station includes a Create train station. Name it in Create to use it in a schedule. Freight stations have three portable storage interfaces. Two align with the wagons on each approach. Feed a loading station through its funnels. Collect from the depots at an unloading station.

A passing loop adds a parallel siding to single track and rejoins it at both ends. The two lanes are signalled for opposite directions. Leave room for the entire train between signals. The bench adds paired Create signals at stations and on clear approaches to new junctions and crossings. Existing builds stay as they are until you order construction.

With vanilla rails, the bench offers a seated platform and a loop with manual levers. Automatic signals and freight transfer require the Create railway setup.

### Junctions on existing track

Click a straight section of gold track on the map, away from the square end markers. Zoom in to select an exact block. The **Existing Track** controls show the heading used for left and right. Select **Build junction** to confirm.

- **Turn left** and **Turn right** add an 8, 16, 24 or 32 block side line. On twin track the turn starts on the outside rail. Narrow gauge uses two curves so trains can enter from either direction. Leave three straight blocks on either side of the turn. Vanilla rails use a lever. Only the new side line costs materials, and its end is saved.
- **X crossover** connects two parallel narrow tracks four blocks apart. Click either track halfway along nine clear, level blocks. Both straight paths remain. Adding the diagonals costs 4 iron ingots, 8 planks and 16 narrow tracks. The map stays in place.
- **Automatic crossings** appear when you build a level line straight across compatible narrow track at the same height. Each intersection uses Create's diamond crossing. Trains continue straight on their own line. Vanilla rails, incompatible gauges and curve anchors cannot share that crossing, so the planner stops before taking materials.

**Clear the marked obstruction before building.** The bench leaves the route and your materials intact when it finds rock, ore or equipment in the way. Keep people and trains clear. The server checks permissions, world boundaries, occupied placements, materials and live track before construction.

Drain water from the work area before building. Near water the planner can add glass roofs and glowstone in clear space. Three or more open blocks below the bed trigger masonry arches and crossbeams. Paired piers reach solid ground up to 128 blocks below track level. Deeper spans use the arch alone. These features are included in the displayed cost.

![Workbench spur preview](docs/survey-map.png)

The map can pan 192 blocks beyond the bounds of the bench and its saved ends in each direction. That area grows as you build. A survey only holds one route for a short time. If it unloads, survey it again before building.

![Twin line crossover](docs/crossover.png)

![A flooded spur with a glass roof](docs/WetSpur.png)

![Blackstone bridge test](docs/Bridge.png)

## Existing worlds

Use an undiscovered site or a fresh test world to try restoration. Old shafts with intact landing markers retain their previous floors. At an old landing, right-click the lodestone to call the cage, then right-click the cage to repair or travel. If an old broken cage is stranded, call it from the surface. Existing chunks keep the old layout. Newly generated lines can end abruptly at old borders. The operator command `/descent widen_spur` targets old restrictive support frames near you.

## Pit Pony controls

Jump onto either exterior brass ladder to reach the open side step. The colored seat between the controls is for the driver. The two light gray seats are for passengers. Face the stand at the end you want to drive toward, then press forward.

New Pit Ponies come without drills. Clear the route by hand or build your own mining machinery, then extend the track from the workbench. Use the two vault wagons to haul what you collect. Existing trains keep their equipment.

### Editing a train at a Create station

New ore wagons on both trains and the Pit Pony engine are seven blocks long. Keep one empty block between bodies and glue each car separately. Center the bogeys one block in from each end. Their centers are four blocks apart with three blocks between them. The surface engine keeps its six-block wheelbase. Create 6.0.10 checks for a minimum center distance of three blocks, including across couplings.

Existing five-block cars stay in place. To convert them, first leave room for the longer bodies. Space the cars eight blocks center to center, extend each end by one block and move both bogeys one block outward from the center. Keep the two control stands beside the Pit Pony driver. Leave the surface engine at its original length. Leave ten blocks between the Ore Express engine center and the first wagon center. Reapply Super Glue to each body and both outside ladders before assembling. Keep the rails and neighboring cars outside each selection.

The workbench matches short trains to older six-block dock spacing and long trains to eight-block spacing. Older stops use ports 2, 8 and 14 blocks behind the marker. For a different wheelbase or wagon count, use Create schedules and position interfaces to match your build.

![Pit Pony hauler at Copper Crown](docs/pit-pony-seven.png)

## Building the mod

Use Python 3.11 or newer and a JDK with Java 21 support. Supply the local NeoForge 21.1.269 server libraries directory, the mapped Minecraft 1.21.1 client JAR, the NeoForge 21.1.269 client patch JAR and the Create 6.0.10 mod JAR in that order.

```sh
python3 build.py "$LIBRARIES" "$MAPPED_CLIENT" "$NEOFORGE_CLIENT" "$CREATE_API"
```

The build writes only `build/create-abandoned-mines-1.21.1-1.4.0-beta.12.6.jar`. Create is a compile dependency for the optional train and elevator integrations. The build keeps all dependency JARs and compile-only annotations out of the mod.


The standalone regression check in `tools/RouteTest.java` uses the built mod and mapped server libraries on the Java classpath. Compile it with `javac --release 21 -proc:none -cp "$CP" -d build/tests tools/RouteTest.java` and run `java -cp "build/tests:$CP" descentmines.RouteTest`. Put the patched server JAR first in `CP`. The test covers the route options, twin end geometry, spur costs, bookmarks, packet masks and saved elevations.

Run `tools/StandaloneProbe.java` with `tools/YardProbe.java` inside the test mod on a fresh seed-0 normal Overworld without Terra Profunda. Enable structures. This checks the locate command, shaft depths, stops, surface layouts and rail choices. Repeat on a fresh seed-0 Hadal world with YardProbe alone for deep terrain coverage. Use `tools/LiftProbe.java` with Create and Steam ’n’ Rails to exercise the generated contraptions, five passenger floors and a standalone glued platform with a loaded chest. The Beta 12 test powers the signed inputs, feeds 37 raw iron and 5 raw copper on separate trips, and checks the three Ore Express cargo inventories, the board count and both pairs of signals. It assumes the stock processing recipes. Run `tools/YardProbe.java` for yard geometry and the vanilla fallback. For a manual check on Terra Profunda 4.1.16, these are the central shaft positions on that seed.

| Site | X | Y | Z | Entrance faces |
| --- | ---: | ---: | ---: | --- |
| Pine Hollow | -264 | 84 | 280 | North |
| Copper Crown | -1160 | 67 | -2472 | South |
| The Drowned Works | -872 | 65 | 3864 | East |
| The Drowned Works | 3896 | 71 | 4808 | West |


### Client check for elevator controls

Use a generated passenger lift with Create installed. In a normal seed-0 Overworld, Pine Hollow has its surface deck at X −264, Y 84, Z 280. Build the lift at the restoration bench and wait for automatic assembly.

1. Point at the lower face of the Contraption Controls and scroll down once. Check that the display selects Mines while the hotbar stays on the same slot.
2. Scroll back to Surface. Aim away and confirm that the wheel changes the hotbar slot.
3. Have a second player keep the car loaded, or force-load the shaft chunk in a test world. Leave entity tracking range and come back. Verify that both floor names still appear.
4. Select Mines and right-click. In this world the deck should arrive at Y −29. A test sending a target packet directly skips the scroll and display checks.
