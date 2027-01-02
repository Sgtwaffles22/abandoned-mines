# Extended reference and release history

> Archived from the 29.3.beta project overview. Historical beta entries and older workflows are retained for reference; use the current README and operator guides for the latest instructions.

![Create: Abandoned Mines](docs/banner.png)

# Create: Abandoned Mines 29.3.beta (prerelease)

Explore abandoned mines in the standard Overworld or in a deep terrain preset. Ride down to underground rail galleries and extend them from the Mine Survey Bench.

**Minecraft Java 1.21.1 · NeoForge 21.1.269 · Java 21**

[Download 29.3.beta](https://github.com/Sgtwaffles22/create-abandoned-mines/releases/tag/v29.3.beta) · [XL8 quick start](docs/XL8.md#first-cut) · [Stable 1.3.4](https://github.com/Sgtwaffles22/create-abandoned-mines/releases/tag/v1.3.4) · [Report an issue](https://github.com/Sgtwaffles22/create-abandoned-mines/issues)

## 29.3.beta • Clickable mine coordinates and Create power animations

Run `/terra locate mine` and click the green coordinates to fill in `/tp @s X Y Z` for the surface entrance. Press Enter to teleport. The command requires operator level 2.

The XL8 Power Dock and Geological Survey Station show rotating Create shafts. The dock gear follows the shaft, the reel follows the cable and the gantry lamps show when the dock has rotation. The survey station has a rotating copper coil and a live scan indicator. Existing blocks update in place.

## Beta 29.2 • Four-leg XL8 gantry

Two braced front legs flank the cutter. The bay still measures 5 × 11 with six blocks of headroom. The front beam and four leg guards now use a flat hazard texture. Resource packs can replace `assets/terra_mines/xl8/gantry.png` without rebuilding the mod.

## Beta 29.1 • XL8 gantry and cargo inlet

The gantry has braced rear masts, a split repair trolley, work lights and a five-segment battery gauge above the open end. The XL8 Unloading Dock now shows its own striped intake and downward arrows in the world and in inventory. An older renderer was displaying Create’s Railway Casing in its place. Existing docks update in place.

## Beta 29 • XL8 service gantry

The **Power Dock** now deploys a gantry over the parked XL8. Leave six blocks of headroom across the 5 × 11 bay. Shaft rotation recharges a fitted battery and runs the overhead repair trolley when wear is enabled.

Add an **XL8 Unloading Dock** at the cyan outline and place a chest below it. The rear connector extends, transfers cargo and retracts automatically. [Set up the bay and cargo receiver](docs/XL8.md#service-gantry).

In Creative the crawler lays a deepslate brick deck over gaps and exposed water or lava. In Survival a hazard stop triggers three warning blasts audible up to 192 blocks away.

## Beta 28 • XL8 and station access

[Make your first cut](docs/XL8.md#first-cut). Use **Mine** to preview a straight tunnel and **Start** to cut it. The XL8 comes home automatically. Stand by the dock and choose **Collect**. Press **M** for battery power, custom jobs, attachments and routes.

The surface control room now has a two-block-wide stairway facing the station platform. Both lift types get yellow and black floor markings at the surface and mine. **Check that the car is present before crossing the stripes.** The opening stays clear when the car leaves. Call the lift with its landing button.

New construction uses the Steam ’n’ Rails diagonal stripes when installed and the mod’s own Yellow Hazard Stripes otherwise. Existing buildings and installed barriers stay in place. You can still craft and place moving barriers.

## Beta 27.1 • Two control rooms

After **Trains**, use the surface Restoration Bench to build **Surface ops** above the yard and **Mine control** between the underground lift bays. The [control rooms](docs/OPERATIONS.md#restoring-the-control-rooms) share production totals. The two machine rooms stay clear for your own equipment.

## Beta 27 • Mine operations and logistics

Open **Mining Control Station → Mine** to view the rail map, monitor both lifts, set up automatic freight trips, schedule the Ore Express and inspect district production. Freight automation starts off. Players supply their own Create transfers and storage. See the [operator guide](docs/OPERATIONS.md) for wiring, operating limits and the control-room instruments.

## Beta 26 • XL8 industrial control room

Open **Room** on a Mining Control Station for an eight-unit dashboard. Choose **Save schematic** to export an 11 × 9 control room for Create's Schematic Table. You can also build the [live wall and stop button](docs/XL8.md#industrial-control-room) yourself.

**Hold batch** lets trips finish. **STOP fleet** pauses the station's accessible, loaded members and holds their queues. Resolve problems before resuming individual trips. Existing facilities and player builds stay in place.

## Beta 25 • XL8 surveys and dispatch

Drive the Geological Survey Station with Create rotation and use a linked remote to scan 25 layers. Open **Routes → Map → Survey** to inspect the result. Six new presets cover spiral descents, branching tunnels, stairs, terraced pits, vein following and twin railway corridors.

Save a plan under **Jobs**, then use **Mining Control Station → Dispatch** to run a batch with up to eight participating XL8s. Plans start at the receiving dock. Confirm its location and orientation before dispatching.

[Survey instructions](docs/XL8.md#geological-survey-station) · [Dispatch guide](docs/XL8.md#fleet-dispatch) · [New patterns](docs/XL8.md#advanced-patterns)

## Beta 24 • XL8 excavation planner

Open **M → Routes → Map** to draw a tunnel, size a cut, inspect terrain or protect a building. Under **Jobs**, save up to eight reusable plans and queue up to eight excavations per dock. The dock checks each route before dispatch and waits for unloading and service between trips.

[Planner controls and safety limits](docs/XL8.md#map-and-protection)

## Beta 23.3 • Shared Terra Core functions

The mine planner now shares its coordinate hash with Terra Profunda and uses the same loaded-chunk lookup as Bellwake. The required mod list stays the same.

## Beta 23.2 • Terra Core v1

Abandoned Mines reads the integrated Nether roof, ocean overlap and preview status through Terra Core v1 when Terra Profunda 7.1.0 is present. The mine clearance and coastal survey rules stay the same. Terra Profunda and Create remain optional at runtime.

## Beta 23.1 • Terra commands and IDs

Run `/terra locate mine` to find a nearby site. Add `pine_hollow`, `copper_crown` or `drowned_works` to choose a design. Use `/terra widen_spur` to repair older spur frames. Both commands require operator level 2.

Update command blocks and scripts to use `/terra`. Use `terra_mines` for resource packs, recipes, tags and registry IDs. The mod maps earlier block and item IDs when reading saves. Keep a backup before upgrading, and update the server and all clients together.

## Beta 23 • Industrial XL8

Watch the cutter coast down, the suspension cylinders follow each tread and the hydraulic hoses flex with the head. The dock now has a service gantry and spare parts bins. Give your crawler a company name with a renamed name tag, dye its body panels and change its stripes in **Mining Control Station → Care**.

[Maintenance](docs/XL8.md#maintenance-and-paint) is optional. Set `xl8WearRate = 1` in `config/terra_mines-server.toml` to enable it. The default of zero preserves existing gameplay. All 22 items have crafting-table recipes, Create Mechanical Crafter layouts and Ponder coverage with Create installed.

## Beta 22 • Mining Control Station and ore cutters

Use the [Mining Control Station](docs/XL8.md#mining-control-station) to check a crawler’s status, view ore around it, switch cameras and stop or recall the machine. Link a dock under **Wiring** to control it with redstone. A Create Display Link reads five live statistics from the dock or its linked station.

Fit the [Vein Miner, Fortune Cutter and Industrial Crusher](docs/XL8.md#attachments) together for raw ore processing. For intact blocks, swap Fortune and the Crusher for the Silk Touch Cutter. All 22 items support crafting-table and [Mechanical Crafter recipes](docs/MECHANICAL-CRAFTING.md). Hover over the station or a kit and hold **W** for Ponder.

## Beta 21.3 • Mechanical Crafter recipes

The original 13 items in the Abandoned Mines tab gained dedicated [3×3 Mechanical Crafter recipes](docs/MECHANICAL-CRAFTING.md), including the first five XL8 attachment kits. The Mine Survey Bench takes a copper sheet in this setup. Each barrier batch makes five. Crafting-table recipes and mine restoration requirements are unchanged.

## Beta 21.2 • XL8 route map

The route planner now keeps the terrain, grid, path and markers inside the full map panel at every GUI scale. The preview and click targets stay aligned when resizing the window.

## Beta 21.1 • Ponder and XL8 hardware

With Create installed, hover over any item in the Abandoned Mines tab and hold **W** (the default Ponder key). The tutorials cover powering and driving the XL8, unloading cargo, fitting upgrades, cable relays, excavation patterns, tunnel construction, mine restoration, rail planning, elevators and barriers. Use the arrows to switch chapters. The **Abandoned Mines** category also appears in the Ponder index.

The Power Dock has a recessed shaft socket with clearance for the external gear. Cable guides, relay stations, fitted upgrades and XL8 inventory models share striped bases, metalwork and copper details. Existing docks use the new models automatically.

**Empty a crawler by hand** with **M → Recall**. Once parked, sneak and right-click the Power Dock with an empty main hand. Leave room in your inventory. For automatic unloading, place a Create Item Vault directly below the dock and select **M → Build → Vault**.

## Beta 21 • Mining patterns, operations and cable hardware

Use **M → Routes → Patterns** for parallel strips, rooms with rock pillars or a stepped quarry. Check the footprint before dispatch. **Ore → Follow** lets the side drill chase connected deposits. Watch the XL8 set hangers, rollers and relay stations as it advances and retrieve them on return.

**Mine Survey Bench → Fleet** shows loaded crawlers you can operate, their progress, cargo and production. Pause, resume or recall a machine from the bench. See the [XL8 guide](docs/XL8.md#mining-patterns) for setup and limits. Use Beta 21 on both the server and clients.

## Beta 20 • XL8 ore targeting and freight pickup

Open **M → Routes → Ore** to preview deposits, select a preferred mineral and allow short side cuts. The XL8 can drill up to six blocks into a dry wall, close the opening with the selected lining and continue along the route. Side drilling starts off. Hover over ore on the **Scan** map to identify it.

**M → Build → Sort** separates tunnel supplies, rubble and valuables into three Create vaults. Feed a narrow-gauge loading station with your own Create equipment. Sneak and use a paired remote on the station, then choose a threshold, unloader and Pit Pony in **Survey Bench → Mining**.

See the [XL8 guide](docs/XL8.md#targeting-ore) for setup and limits.

## Beta 19 • XL8 routes and tunnel finishes

Hold the paired remote and select **XL8** at the Mine Survey Bench, or open the remote and choose **M → Routes**. Plot up to eight legs with bends and grades, choose a lining and check the materials before dispatch. The XL8 deploys cable guides on the way out, follows the cleared route to unload and installs track on the final return. Reusable cable relay stations add 32 blocks of reach each, up to a 128-block route in loaded terrain.

See the [route guide](docs/XL8.md#planning-a-route) for the map, stock list, water sealing and bridge construction.

## Beta 18 • XL8 tunnel construction

Fit a Track Layer and Support Arms to a parked XL8, then open **M → Scan → Build** on the remote. The crawler lays single or twin Create track and builds illuminated girder frames as it backs out after the last cut. Choose the frame spacing, check the bill of materials and feed supplies directly into the dock or from a chest above it.

Three more attachments expand cargo space, speed up cutting and extend the cable to 64 blocks. The dock can unload into a Create vault or separate rubble into a second vault. See the [operator guide](docs/XL8.md#building-a-tunnel) for recipes, vault placement and an eight-block test run.

## Beta 17 • XL8 area excavation

With the crawler parked, open the remote and choose **M → Scan**. Hover over the map to inspect the terrain, then click to trim the excavation in eight-block sections. Set the width, height and grade. The XL8 cuts a pilot tunnel and makes extra passes for wider or taller tunnels. A full vault sends it home to unload before it resumes.

**Prep** levels the bed and spends collected cobblestone to fill dry gaps up to two blocks deep. Check the footprint before starting. The cutter can destroy buildings, rails and storage. See the [XL8 operator guide](docs/XL8.md#surveying-and-excavating-an-area) for the map legend, supply instructions and a first run.

## Beta 16.1 • XL8 model fix

The cutter rings, tread shoes, hydraulic carriage and dock have more clearance between overlapping surfaces. This update only changes the models and keeps existing crawlers, controls and saved routes intact.

## Beta 16 • XL8 hydraulics and unloading

Open **M** while stopped to cut one slice at low, middle or high reach. Retract to drive. The treads follow uneven ground independently and push through snow on the way out and back. If a snowy return was paused on an older build, open the remote and press **Resume**. Use **Winch** for slow recovery without rotational power.

Add a Create Portable Storage Interface behind the reel to pull cargo from the returning XL8. The [operator guide](docs/XL8.md) shows how to align the port and connect a chute. Existing dock outputs still work.

## Beta 15 • XL8 excavation

Open the remote and press **M** at the dock. Choose 8, 16, 32 or 48 blocks, Single or Twin width, and the exit height. Check the projected tunnel before starting. **Cycle** returns a loaded crawler to the dock, waits for your Create machinery to empty it and travels back to the cut with the drill off. **Recall** cancels the cycle. The drum pays out and rewinds cable as the guide slides across the reel.

The XL8 flattens crops and brush as it travels. Keep it away from your farms. For a crawler paused by “Return path elevation changed”, clear the route and press **Resume**. Recall now follows the ground under the recorded route and checks that the final berth is level.

## Beta 14.5 • Industrial controls

The restoration bench, survey bench, mine lift menu and XL8 dashboard share riveted steel panels, amber controls and black-and-yellow hazard stripes. Original pixel art marks each restoration stage. Material gauges show deposits and turn green when full. Hover over a shortened material name to read it in full. If construction stalls, check the red status and the obstruction details above the retry button.

The railway planner uses a blue survey grid with gold rails and a mint route preview. The XL8 shows cable use and cargo capacity on segmented gauges. Existing shortcuts, restoration costs and world data are unchanged.

The GUI texture ships in the mod. To regenerate it after editing the artwork, run `java -Djava.awt.headless=true tools/PanelArt.java` from the repository root.

## Beta 14.4 • Surface lift entrances (legacy layout)

Pine Hollow, Copper Crown and the flooded variant now use the same surface landing layout in their own building materials. The passenger landing has an industrial iron floor. In this older layout, restoring the passenger lift installs five barriers at the front and six on each side. Restoring freight installs paired floor and ceiling rows. Underground entrances retain their five floor panels.

**Right-click any raised panel to call the lift.** The panels use the stone button next to that landing’s Create Elevator Contact. They stay up until the car docks. Saved barriers in this layout reconnect on load. Existing buildings are left in place.

To copy the passenger layout, face the lift from the front and count from the middle of the car. The fixed contact is three blocks toward you and faces the car. Center the front row five blocks toward you. Set each side row five blocks left or right of center, running from one block toward you to four blocks behind center. Place each row parallel to its doorway. Both facing directions work.

## Beta 14.3 • Lift restoration

Retry a stalled lift at the same restoration bench. Completed work and deposits carry over. Underground shaft and ladder excavation can clear ordinary sculk sensors, catalysts and naturally summoning shriekers. This includes player-placed ordinary sensors and catalysts. Calibrated sensors, containers, machinery and other block entities remain protected. The bench distinguishes players in the bay from blocked shaft coordinates and identifies the blocking material in chat for viewers.

The Elevator Barrier uses the revised panel texture orientation in every mounting position and animation stage.

## Beta 14.2 • Elevator Barrier

Player-built and legacy five-block rows remain supported at both stops. The center panel of each block slides up when the car leaves. The row retracts when the car docks. **Right-click a raised panel** to call the car using the landing's stone button.

To build the original row, stand outside facing the shaft. Replace the five floor blocks immediately behind the Elevator Contact with barriers. Center the row on the contact, keep all five facing the shaft and leave the space above clear. For panel calls, put a stone button on the floor one block to the right of the contact as seen from outside.

Click the top of a support for a rising barrier, its underside for a descending one, or a vertical face for a sideways slide. A ceiling row facing the shaft can share the floor row's contact if the bases line up vertically, two to six blocks apart. Leave a clear block for each panel to move into. Unlinked barriers extend by default and retract while receiving redstone power.

Craft five barriers per batch. On the top row place yellow dye, black dye and yellow dye. In the middle place an andesite casing, a piston and an andesite casing. Put redstone dust in the bottom center. Steam ’n’ Rails supplies the striped finish when installed.

### Previewing Blockbench edits

Run `python3 tools/export_barrier.py --preview --watch` for the local House of Doodles setup. Use `python3 tools/export_barrier.py path/to/barrierblock.bbmodel --preview path/to/resourcepacks --watch` to override both paths. Enable Elevator-Barrier-Preview once and press **F3 + T** after each save. The preview pack uses the project's embedded PNGs. Disable it to see the bundled model again.

Use unrotated Java block cubes and keep one moving cube named `barrier` spanning [0, 0, 7] to [16, 16, 9]. Changing its bounds requires matching collision changes in Java. To include new geometry in a release, use `python3 tools/export_barrier.py path/to/barrierblock.bbmodel --mod` before building. The release references the installed mods' textures.

## Beta 14.1 • Compact XL8 dashboard and elevator markings

The XL8 remote now has a yellow and black control bar with the cutter, drive speed, camera, lights and brake. Press **M** or click **Menu** for automatic runs, recall, power and cargo details. The camera controls and server protocol stay the same.

In Beta 14.1 with Steam ’n’ Rails installed, yellow and black hazard stripes surrounded the freight shaft and the underground landings. The surface passenger landing uses industrial iron from Beta 14.4 onward. Existing restored lifts are unchanged.

## Beta 14 • XL8 operator dashboard

Use **G** to select Crawl, Work or Fast, **C** to cycle between front, drill and rear views, and **L** to switch the headlights. The dashboard shows RPM, stress, cargo, speed and distance from the dock. The XL8 can climb a supported one-block step with the cutter off. Dead bushes can stay in the berth.

**Moving tracks and the spinning cutter can kill players and mobs.** Stand clear of both tread paths, including during recall and pivots. See the [operator guide](docs/XL8.md) for controls, lights and automatic runs. Use Beta 14.1 on the server and all clients for the new remote protocol.

## Beta 13.7 • XL8 backup beeper

A single beep repeats from the rear of the XL8 when it backs up, including during automatic returns. Forward travel and pivots in place are quiet apart from the usual machine sounds.

## Beta 13.6 • XL8 steel treads

Steel plates clank faster as the crawler picks up speed. A second scraping sound fades in during turns and pivots. The treads go quiet while the drill works against a block.

## Beta 13.5 • XL8 sound

The XL8 and Power Dock now have 12 positional sound effects with English subtitles. Listen for the change from free spin to cutting when the drill meets a block. Use the Blocks volume slider to adjust them. All sounds ship inside the mod.

## Beta 13.4 • XL8 drilling

The XL8 now cuts all breakable materials, including player builds, machines, track and containers. Check the route before activating the cutter, Step 1 or Auto 8. Block drops go into the vault. Loose inventory items can spill in the tunnel. The [XL8 guide](docs/XL8.md) covers storage, protected blocks and travel.

## Beta 13.3 • XL8 placement on grass

The crawler can deploy and drive through short grass, tall grass and ferns. The cutter leaves these plants intact. Obstruction messages at the dock now identify the block and its coordinates. Solid ground is still required under the treads.

## Beta 13.2 • Surface mines in Terra Profunda

The survey now uses the dimension’s build ceiling and checks for mountain lakes. Dry sites with shallow stations and sites above Y 281 can generate in Ascension worlds. Entrance and yard clearance follows the terrain height. Explore fresh chunks with structures enabled. Previously generated chunks stay unchanged.

## Beta 13.1 • XL8 mining crawler

Place a Create-powered dock on a level floor and link a remote. Use WASD to steer, F to arm the single rotary cutter and C for the rear camera. Recall retraces turns back to the dock. Rails are optional, and the bench still previews straight railway cuts.

[Setup, crafting, camera controls and limits](docs/XL8.md)

## Compatibility

**Terra Profunda is optional as of Beta 11.7.** Start a normal Overworld with structures enabled and explore new chunks. Create adds Girder Drives and standard-gauge tracks. Install Steam ’n’ Rails alongside Create for narrow-gauge trains. With neither installed, mines use the original lifts and vanilla rails.

If your save uses a [Terra Profunda](https://github.com/Sgtwaffles22/terra-profunda) world preset, keep its terrain mod installed. Deep-world saves retain their original terrain settings.

Close Minecraft, stop the server and back up your world. On the server and every client, replace the previous mod JAR with `create-abandoned-mines-1.21.1-29.3.beta.jar`. The [rail guard](docs/RAIL-GUARD.md) runs on dedicated servers with Create 6.0.10. Remove any standalone Doodles Mine Guard JAR.

For older saves, see the [1.3.4 guide for The Long Descent 3.9.x](https://github.com/Sgtwaffles22/create-abandoned-mines/tree/4387ec36f9bf8c94f9ba34aa7936b01a402dc5a7#compatibility-for-earlier-releases) or the [Beta 3 guide for Terra Profunda 4.0.x](https://github.com/Sgtwaffles22/create-abandoned-mines/tree/v1.4.0-beta.3#readme).

## Girder Drive controls

On an assembled Girder Drive elevator, aim at any part of the Contraption Controls and scroll down for a lower floor or up for a higher one. Right-click to confirm. Aim away to scroll the hotbar. The car requests its floor list from Create when you return to an already assembled elevator.

The new drive model uses solid guide shoes that retract at wider girder joints. It replaces the temporary exposed rollers and gears on placed and moving drives. Existing elevators pick up the new model automatically.

## Restoring a mine

A new mine starts with a surface building, two sealed lift bays and an empty yard. Look for the **RESTORATION** sign at the front entrance and right-click the bench beside it. The side rooms have clear floors of 7×10 blocks beside the freight tower and 11×10 blocks in the opposite wing. Both have seven clear blocks of height under the beams. Lanterns light the yard.

New buildings share a solid copper ridge over each wing, a stepped gable window, a deepslate freight tower base and nine hanging lanterns. Pine Hollow pairs ochrum brick with spruce windows and weathered copper. Copper Crown uses crimsite brick and exposed copper. The Drowned Works mirrors the layout in tuff brick and oxidized copper. The latter two have industrial iron windows.

New Create entrances have a metal girder frame under the copper canopy. Once the last upgrade finishes, the surface Restoration Bench and its original sign disappear. The underground Mine Survey Bench stays in place.

**Deposit materials** takes up to 64 of each outstanding item from your main inventory. Any planks count. Everyone at this site shares the same ledger. Close the screen to gather more and return when ready. Each stage has a separate **Build** button. In Creative use **Build free** to test one stage at a time.

| Stage | Iron ingots | Planks | Additional materials with Create |
| --- | ---: | ---: | --- |
| Passenger lift | 48 | 64 | 32 metal girders |
| Freight lift | 64 | 96 | 48 metal girders and 3 item vaults |
| Mine station | 96 | 192 | 48 andesite alloy |
| Rail network | 128 | 128 | 128 underground tracks and 40 standard tracks |
| Trains | 192 | 64 | 16 railway casings and 4 precision mechanisms |
| Surface ops | 96 | 64 | 15 black concrete and 1 Mining Control Station |
| Mine control | 64 | 64 | 15 black concrete and 1 Mining Control Station |

The panel shows the installed track type. Without Steam ’n’ Rails the underground cost uses vanilla rails. Without Create the first three stages only require iron and planks, the railway uses 128 vanilla rails and restoration ends at Rail network.

Keep the lift bays, mine footprint and siding clear. Restoration excavates terrain along the generated routes. The shafts open first, and the mine entrances open at stage three. Stay nearby while construction runs. Unloaded work resumes when the bench ticks again. If the panel reports a blockage, clear the bay or siding and retry with the same deposit.

The **Mine Station** stage opens one service ladder behind the shorter wing. Look for the hatch between two lanterns. The lined shaft runs down to a lit passage at the back of the lower hall, between the two lift bays. With Create, the open hall has a stepped arch along the platform. Four outer posts join the horizontal girder rings up each shaft to the underside of the surface floor. The four inner guides carry the lift.

The **Mine Survey Bench** unlocks after the railway is built. Find it against the back wall beside the ladder passage. Existing benches at the older trackside position still recognize the original mine style. The **Trains** stage enables the surface Ore Express and, with narrow gauge installed, the Pit Pony below. Visit each station to let its train assemble.

At a completed Beta 27 site with Create, sneak and right-click the underground Mine Survey Bench with an empty hand to reopen the surface bench at **Surface ops**. This requires the original survey bench location, passenger lift contact and a clear surface bench spot. Existing facilities stay in place. Both upgrades check the building area and keep your deposits if you need to clear a block and retry.

### Girder Drive and Create elevators

The starter car has a 5×5 industrial iron rim, an andesite casing inset, four continuous girder posts, open sides and a suspended lantern. Each roof corner has a Girder Drive. Four vertical guides connect to a 9×9 outer girder frame. Iron surrounds cover the landing edges up to the service ladder hatch on both lifts. A flush, lit opening connects each lower landing to the mine. The freight car carries three item vaults. Both lifts run between **Surface** and **Mines**. The car stays assembled between calls.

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

New sites leave the platforms clear for your loading, processing and storage equipment. New freight cars leave the choice of transfer point to you. To recreate the old dock, disassemble the parked car, replace the middle block of the front-left post with an outward-facing Portable Storage Interface and glue it to the car. Restart it with a Girder Drive. At either stop, face a stationary interface toward the car’s port. Leave one air block between them. Supply the lower interface and extract from the upper one. Use the floor contacts to connect your own redstone calls.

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
2. Click **+** or **−** to change the last waypoint’s Y. Allow eight straight blocks per block of height change. The route shows rises in blue, downhill sections in orange and level sections in green. The terrain map stays at the starting elevation.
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

1. Use a normal Overworld or a deep Overworld preset with structures enabled. With cheats enabled, run `/terra locate mine`. Add `pine_hollow`, `copper_crown` or `drowned_works` for a specific design. The command surveys candidate locations. Generation conflicts can prevent a building from appearing.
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

Use an undiscovered site or a fresh test world to try restoration. Old shafts with intact landing markers retain their previous floors. At an old landing, right-click the lodestone to call the cage, then right-click the cage to repair or travel. If an old broken cage is stranded, call it from the surface. Existing chunks keep the old layout. Newly generated lines can end abruptly at old borders. The operator command `/terra widen_spur` targets old restrictive support frames near you.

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
python3 build.py "$LIBRARIES" "$MAPPED_CLIENT" "$NEOFORGE_CLIENT" "$CREATE_API" --terra-api "$TERRA_API"
```

Set `TERRA_API` to the full path to Terra Profunda 7.1.1 for compilation. The build writes only `build/create-abandoned-mines-1.21.1-29.3.beta.jar`. Create is a compile dependency for the optional train and elevator integrations. The build keeps all dependency JARs and compile-only annotations out of the mod.


The generated resources are checked in. Run `python3 tools/xl8_models.py` (requires Pillow) for the hardware models and `python3 tools/ponder_assets.py` for Ponder structures and English text after editing `MinePonder.java`. Keep each title and tutorial tip on its own line so that the English text follows the scene order.

The standalone regression check in `tools/RouteTest.java` uses the built mod and mapped server libraries on the Java classpath. Compile it with `javac --release 21 -proc:none -cp "$CP" -d build/tests tools/RouteTest.java` and run `java -cp "build/tests:$CP" terramines.RouteTest`. Put the patched server JAR first in `CP`. The test covers the route options, twin end geometry, spur costs, bookmarks, packet masks and saved elevations.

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
