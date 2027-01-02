# XL8 mining crawler • 29.3.beta

## First cut

**Mine → Start → Collect** is the whole first job. You need Create, an XL8 Power Dock, an XL8 Mining Crawler, an XL8 Camera Remote and a source of power. Rails and a generated mine are optional.

1. **Place the dock.** Face the cut. Clear a level 5 × 11 area with six blocks of headroom. Place the dock on the right edge with one row behind and nine ahead. Hold the crawler kit to see the parking area in gold and the shaft input in blue.
2. **Power and pair.** Connect a shaft on the right. Try 64 RPM with 1,024 SU available. Right-click the dock with the crawler kit, then with the remote. Step clear of the tracks and right-click the air with the remote.
3. **Choose Mine.** Check the outline. The first cut is level, five blocks wide, five high and eight long. The distance button changes the total length from the parked cutter. Clear people and builds from the path. The cutter breaks machines and containers too.
4. **Press Start.** The XL8 cuts and returns by itself. **Return** brings it back early. **Space** stops it. Keep the area loaded and stay within 48 blocks of the dock.
5. **Collect.** Stand beside the dock with the camera open and choose **Collect**. Anything that doesn’t fit stays in the vault. You can also sneak and right-click the dock with an empty hand. To go farther next time, choose **Mine** and increase the distance before starting.

For manual driving, use **WASD** in the camera. Press **F** to arm the cutter, then hold **W** to drill. **C** changes cameras, **G** changes speed and **L** switches the lights. Press **M** for power or advanced jobs. Hold **W** over the dock in your inventory for Create’s Ponder tutorials.

## Power modes

Check the gear beside the Power Dock. It follows Create shaft speed and direction even while the crawler is parked. The front and overhead work lamps light up when the shaft turns. The reel turns as the cable pays out or winds back in. A crawler running on battery can keep working while the dock gear is stopped.

| Mode | How to use it | Reach |
| --- | --- | --- |
| Tether | Default. Keep the shaft turning while working. | 48 m, or 64 m with an Extended Reel. Relays extend planned routes to 128 m. |
| Battery | Right-click the occupied dock with an XL8 Battery while parked. Charge it with shaft rotation. Choose **M → Battery**. | 128 m manual radius, 64 m straight cuts and 128 m planned routes. No cable or relays. |

Both modes use a home dock. The **operator** stays within 48 blocks of it even when the **crawler** travels farther. A full pack lasts ten minutes of active work at normal tick speed. At 64 RPM it charges from empty in two and a half minutes while parked in either mode. Switch modes between jobs. Stand beside the dock and use **M → Eject** to take the charged pack with you.

Return when the charge gets low. If power runs out, choose **Winch** to cancel the job and recover the crawler along its route. Keep the ground supported and the return path clear.

## Service gantry

Your existing Power Dock deploys the four-leg gantry over the XL8. The front legs and striped guards are built into the model. You don’t need to place extra blocks. If the roof stays folded, clear the two layers above the crawler. You can still drive out of a low bay. Charging and repairs need the open gantry, a parked crawler and a turning shaft.

Fit a battery to charge in either power mode. The five bars above the open end of the bay show its charge in 20% steps. The small lights above the front lamps turn turquoise while charging and yellow during repairs. If your server enables [wear](#maintenance-and-paint), supply spares at the Power Dock. The overhead trolley moves to the part being serviced. **Care** lets you start repairs early.

### Separate unloading dock

1. Hold the **XL8 Unloading Dock** next to the Power Dock. Place it on the cyan outline. Facing the cut, measure from the shaft input block **two left, one back and two up**. It turns to face the parked XL8 automatically.
2. Look for the yellow arrows on the sides. Put a chest, Create Item Vault or other accepting inventory directly below the Unloading Dock or against its back. Leave both spaces in front of its opening clear.
3. Bring a loaded XL8 home. The two sleeves meet above the reel. The dock pushes one stack every six ticks, trying below first and behind second. When the vault is empty, the connector retracts and releases the crawler.
4. If storage fills, the rest stays on board. Right-click the Unloading Dock with an empty hand to check its status. Power it with redstone to disconnect before driving away with cargo.

The receiver takes priority over automatic sorting while installed. For manual collection, use **Collect**. Existing [Create interface setups](#rear-cargo-port) still work without the new receiver.

### Crossing hazards

**Creative** builds a free deepslate brick deck under the moving crawler across gaps and exposed water or lava. Previews never place blocks. Fixed-grade routes still need a clear passage or the appropriate water sealing equipment. The crawler respects protected ground and world limits.

**Survival** sounds three blasts a second apart when a hazard stops a job or blocks a start. Listen within 192 blocks of the crawler with block sounds enabled. There is an eight-second cooldown. Read the warning on the remote, secure the crossing and resume the job.

## Advanced controls

Use matching 29.3.beta builds on the client and server. See [Maintenance and paint](#maintenance-and-paint), the [Mining Control Station](#mining-control-station), [mining patterns](#mining-patterns), [fleet dispatch](#fleet-dispatch) and [cable hardware](#cable-hardware).

## Mine terminal

Choose **Mine** at the desk for live rail traffic, freight lift controls, Ore Express schedules and hourly production history. See the [operator guide](OPERATIONS.md) for setup and limits.

## Industrial control room

Use matching 29.3.beta JARs on the client and server. The XL8 requires Create. An existing Mining Control Station works immediately.

1. Right-click the station. Choose **Room → Save schematic** to put **XL8_Control_Room.nbt** in the client instance's **schematics** folder. If that name exists, move or rename the old file before exporting again.
2. Use a Create Schematic Table and an Empty Schematic to select **XL8_Control_Room**. Choose a clear site **11 blocks wide, 9 deep and 7 high**, including the floor. Keep the building outside crawler berths and cuts. The entrance is three blocks wide. Rotate it toward your yard. Keep the desk, red button and wall together.
3. Place the build with Create. In survival, supply your Schematicannon with the required materials. The new desk starts unlinked. You can also open **Room** at any existing station without placing a building.
4. At the desk, select each parked XL8 and use **Dispatch → Join fleet**. Open **Room** to see up to eight members. Click a unit ID for status, map, camera, maintenance and individual controls. Select **Dispatch** to assign a saved job.
5. **Cut** shows job distance completed. **Load** shows occupied vault slots. **Care** is the lowest remaining component condition, with a dash when wear is off. The wall updates twice per second. It displays short unit IDs and readings to anyone in view. Access to controls stays with the operator.

### Build just the wall

Stand in front of the Mining Control Station facing its screen. Leave one block of space behind the station. In the next column, center a wall of **15 black concrete** on the station. The bottom row sits one block higher than the station. Build five across and three high. Keep the face clear. **WALL ON** in Room confirms detection.

For the physical stop, place **red concrete** directly to the left of the station at desk height. Put a **stone button** on top. This control requires the complete wall. After rotating or mirroring a build, check that the button remains on your left.

### Stop and recovery

* **Hold batch** prevents new assignments from this station. Current trips finish.
* **STOP fleet** or the desk button holds the batch and local queues on accessible, loaded members and pauses their active trips. The station reports how many docks it reached. It leaves unrelated machines alone. Keep the board owner online in the same dimension and the docks loaded. An offline dock cannot receive a stop.
* The stop is a one-time command. Releasing the button does not resume trips. Check the cause and keep other start inputs disabled. Select each unit and use **Resume** or **Recall**. Restart pending work separately with **Dispatch → Run → Confirm**. A station displays **Offline** for members it cannot reach.
* If the wall is blank, check block type, height, distance and orientation. Open **Room** directly to inspect the roster. Hold **W** over the Mining Control Station for the in-game building tutorial.

## Geological Survey Station

The coil turns with the rear shaft. A steady line means the station has power and is waiting for a survey. A moving trace means a survey is in progress. If rotation stops, the coil stops and the display goes dark until power returns.

1. Fit the XL8 to a powered dock and pair its remote. Place a Geological Survey Station near the proposed cut. Connect Create rotation to the rear shaft. Budget 4 SU per RPM.
2. Stay within 48 blocks of the dock and right-click the station with the linked remote. Keep both chunks loaded. An empty hand shows progress. Rotation can pause and resume during a scan.
3. After the completion message, open **M → Routes → Map → Survey**. Use **−** and **+** to inspect levels from 16 blocks below the scanner through 8 above. The chart covers 49 × 49 blocks per layer. Hover for the block category or mineral group.
4. Pink marks ore, teal shows air, blue indicates water, orange warns of lava and red indicates obstacles. Unknown cells include unloaded chunks. Draw on this map or use **Live** to check current terrain. **Fit** returns to the route overview.

Only the last complete scan is stored at the dock. The chart is a snapshot and includes open sky as air. Rescan after digging. The server checks actual terrain before dispatch.

## Advanced patterns

Open **M → Routes → Patterns → More patterns** while parked. Check **Stock** before launch. Switching to another preset replaces the path. Save a draft first if you want to reuse it.

| Pattern | Excavation |
| --- | --- |
| Spiral | A 128 m inward descent drops 8 m. Pick left or right. In Tether mode supply three relays at normal range or two with the extended reel. |
| Branch | A main passage opens alternating three-block-wide side cuts every 8 m. Choose the first side and 4, 6 or 8 m of extra reach. |
| Stairs | Descend one block per 8 m of travel over 16, 24 or 32 m. |
| Open pit | Cut a 19-block-wide first pass. Each lower pass steps inward one block on each side. Allow 8 m of approach per drop. |
| Veins | Start with a straight route, 6 m side bores and a 64-block side-cut budget. Choose a mineral under **Ore**. Follow traces connected seams within reach. The optional Vein Miner kit works separately on the main cutting face. |
| Rail | Fit and enable the Track kit. The crawler builds two tracks with polished andesite walkways. For a bare 16 m run, supply 32 tracks and 32 polished andesite. |

## Fleet dispatch

1. Use **Routes → Jobs → Save** at a dock. Fit the necessary kits and check the work area at every receiving dock. Each plan starts from the receiving XL8's position and facing. Its own protected zones apply. A shared plan does not copy zones, supplies or survey data.
2. Open **Mining Control Station → Dispatch**. Select a parked XL8, hold its local queue and choose **Join fleet**. Repeat for up to eight machines. Keep each machine loaded.
3. Select a saved plan with the upper arrows. **Assign here** targets the selected member. **Any idle** rotates among available members. Only use it when the cut is safe at every participating dock. Add up to eight jobs. Use the lower arrows to inspect pending jobs. **Undo** removes the last one.
4. Leave **Shared** on when docks use common unloading or supply equipment. The station waits for all members to park, unload, disconnect and finish service before dispatching again. Connect your own item transport and supply stock at the docks. **Parallel** allows simultaneous trips. Active cuts reserve their work areas and conflicting launches wait for clearance.
5. Choose **Run → Confirm**. Stay online in the same dimension. **Hold** stops new assignments and lets current trips finish. Use **Stop** or **Recall** on an individual XL8 when needed. **Clear** removes the roster and pending jobs after confirmation. It leaves saved plans intact.

If a dock disappears, a local queue starts or a route fails its checks, review the station message and resolve the problem before restarting. After a reload, confirm the remaining batch again. A job leaves the pending list when it launches.

## Maintenance and paint

**Paint and markings** work with wear disabled. Park the XL8 and use a dye on its Power Dock to change the body panels. Yellow restores the factory finish. A renamed name tag sets a company name of up to 16 characters. Both sides show the six-character machine ID used by the station. Under **Care**, click **Stripe** to cycle through hazard yellow, white and solid body color.

**Wear is off by default.** After the first world launch, close the world or stop the server. In `config/terra_mines-server.toml`, set `xl8WearRate = 1` for normal wear or 2–10 for faster wear. Setting it to 0 suspends wear and repairs and removes the speed penalty. Previously recorded wear stays saved.

| Part | Normal service life | What uses it |
| --- | --- | --- |
| Cutter Teeth | 4,000 blocks | Successful cuts |
| Track Shoes | About 2,000 m | Travel, including return trips |
| Hydraulic Fluid | 6,000 units | One per cut plus ten per ram stroke |
| Grease | 20 minutes | Powered work at 20 ticks per second |

Open **Care** to see condition and spare counts. The handheld camera shows the lowest condition. At zero, the machine runs at half effective RPM on work passes. Return and recovery retain their normal speed.

1. Right-click the installed dock with a stack of spares or feed a hopper or Create funnel into the **top**. Each part has its own 64-item bin. Cargo remains available for extraction. Automation cannot pull out repair parts.
2. **Auto** replaces stocked parts at 25% condition or lower when the crawler parks, including unloading stops. Choose **Manual** to turn this off. **Repair** replaces the most worn stocked part early.
3. Keep the dock powered for three seconds per part. Movement is locked during repairs. If power drops, the job stops with the part still in its bin. Automatic repairs restart when power returns.
4. To get unused spares back, park, open **Build** on the remote and use **Collect**. This also returns unused construction supplies. A part currently in service stays reserved.

[See all four service recipes](MECHANICAL-CRAFTING.md#service-parts) or hold **W** over a spare in game.

## Mining Control Station

1. Place a station outside the berth with the screen facing you. Right-click it and select a loaded XL8 you control. Stay within six blocks of the station. You can switch machines without changing the wiring.
2. **Status** shows coordinates, excavated distance, occupied slots, blocks cut and drops per minute. **Map** shows a 17×17 area centered on the crawler, north up. Hover over a yellow ore cell for the block name and XYZ. The survey checks five blocks of clearance, with hazards taking priority. The green line follows the planned path.
3. Choose **Camera** to watch a loaded machine. Click the center button to cycle between Front, Drill and Rear. Escape returns to the station. Use the handheld remote for steering. The station never force-loads chunks.
4. **STOP** brakes the selected machine. **Resume** continues the job. **Recall** asks for confirmation before cancelling the job and returning to the dock.

### Wiring a dock

Select an XL8, open **Wiring** and click **Link XL8**. New links begin with the input and output off. Check the six-character ID before connecting power. The player who linked the station must be online in the same dimension with dock access for the station to issue redstone commands. A server operator can also reconfigure a link.

| Connection | Options |
| --- | --- |
| Rear input | Choose Start, Stop, Recall or Resume. Supply a rising edge after configuring the station. Start launches the dock’s flat 8 m single cut. Recall cancels the current job. |
| Front output | Fault lights on a stop, missing supplies or a failed start. Done lights after the final return of a completed job. Running stays lit during an active, unpaused job. |
| Side comparator | Choose Cargo for occupied slots or Progress for excavation distance. A comparator on the power dock always reads cargo. |
| Create Display Link | Place it directly on a dock or linked station. Select Machine State, Vault Cargo, Cut Progress, Production Rate or XL8 Condition. Readings refresh every ten ticks. |

Use separate stations linked to the same dock for independent redstone commands. A held signal does not repeat. After loading the world or changing a setting, let the input go low before pulsing it. Keep the cutting path clear before enabling Start. An XL8 can destroy builds and hurt players. Use the paired remote to start a custom route.

### Station crafting

At a crafting table, put an Electron Tube between two Iron Sheets on top, a Brass Casing between two Redstone Dust in the middle, and a Redstone Comparator between two Iron Sheets below. For the [Mechanical Crafter](MECHANICAL-CRAFTING.md), swap the top and bottom rows.

## Remote controls

| Input | Action |
| --- | --- |
| W / S | Drive forward / reverse. Release to brake. |
| A / D | Pivot left / right. Combine with travel to steer through a curve. |
| Arrow keys | Alternative steering and travel controls. |
| F or Cutter button | Arm or disarm the head. Hold W without steering to excavate. Turning and reversing never mine. |
| C | Cycle through front, drill and rear cameras. Drag to aim. |
| G | Cycle between Fast, Crawl and Work. This affects manual travel and steering. |
| L | Toggle the headlights. The switch setting stays with the dock. |
| Mine | Preview a level cut, select the length and choose Start. |
| Return | Cancel the job and retrace the path to the dock. |
| Collect | Take parked cargo while standing beside the dock. |
| M or Menu | Open power and advanced jobs. Close the menu to drive. |
| Space or STOP | Brake and latch the stop. Press Resume before driving again. |
| Menu → Scan | Survey an area from the dock, set a multi-pass job and prepare the floor. |
| Menu → Cut low / Cut mid / Cut high | Start one hydraulic stroke with the tracks stopped. |
| Menu → Retract | Stop the stroke and fold the head and stabilizers. |
| Menu → Winch | Cancel the job and slowly rewind along the recorded path. Works without rotational power. |
| Menu → Recall | Retrace the outbound path to park and expose the vault for unloading. |
| Esc | Close the camera. Manual inputs end. Automatic runs and recall continue. |

Stay in the same dimension and within **48 blocks of the dock**. Manual range is 128 blocks on battery, 48 on tether and 64 on tether with the Extended Reel. The operator limit stays at 48. Automatic distances start at the parked cutter. A 48-block cut therefore extends beyond the manual driving radius. The machine needs loaded terrain. It will not force-load chunks. It stops at gaps, steep changes, water, protected blocks and obstructions. Drive with the cutter off to cross a one-block rise or drop. The tracks follow separate slopes on a staggered step. Keep solid support under the machine and extra headroom above it. Finish crossing before you drill. Automatic cuts follow the selected grade. Recall follows the recorded route and recalculates the current ground height. The cable pays out as the vehicle moves and can cross scenery on bends.

**Keep clear of both tracks, even with the cutter off.** The treads can run over mobs and players during travel, including reverse, pivots and automatic return. The spinning head damages targets on contact and holds position until clear. Normal damage protections, armor and PvP rules apply. The parked machine does no contact damage.

### Snow and recovery

Manual travel and recall push through snow layers, powder snow and snow blocks in the travel lane. Solid snow underneath the tracks can support the machine. Manual travel can break fences, gates and wool carpets at tread height. Keep clear of builds. Block protections still apply.

If an older build paused at “Blocked by Snow”, use **Resume** after updating. Let the machine finish retracing the route. Holding forward at an unsupported edge can trigger a short back-off and brake. Release the keys, press **Resume** and steer away, or use **Winch**. The winch cannot pull through solid obstructions or across missing ground. Restore the path before trying again.

## Reading the dashboard

The XL8 badge shows the drive state or travel speed. The two gauges on the right show cable distance or battery charge, plus occupied vault slots. The yellow Lights button means headlights are switched on. The cutter button turns yellow when armed and red while spinning. **STOP** changes to **Resume** when the brake is latched.

Press **M** or choose **Menu** at the dock. Select **Quick** to see RPM, stress, camera heading and cargo. Use **Back** to return to the four tasks and **Close** to drive. The cargo display cycles through item types with their counts beside the total. Choose **Auto**, **Step 1** or **Recall** here. The number on Auto is the selected length. Press **M** again to hide the panel.

At 64 RPM, Fast reaches 2 blocks per second, Work reaches 1.3 and Crawl reaches 0.7. The two track belts move independently and counter-rotate on a pivot.

Headlights illuminate nearby terrain while the dock has power. The red tail markers remain on with power. Reverse lamps follow the backup beeper. The amber beacon flashes while the machine is deployed. These lights are visual on each client and do not place blocks or affect server mob spawning.

## Sound cues

The dock latches when you fit the XL8 or it finishes returning. Pairing a remote plays a short electronic chirp. Unloading plays a discharge sound when items actually leave the vault, including through a chute or funnel.

The motor starts when you drive or begin an automatic run. Idle hum continues when you release the keys in manual mode. The rhythm of the steel treads follows travel speed in either direction. Listen for a scrape during tight turns and pivots. When the head meets a block, the tread sounds fade out until the crawler moves again. The head winds up, changes from a whir to a grind on contact, and brakes when you stop cutting. The alarm signals an emergency stop, loss of power, a safety stop or a full vault forcing a return. Check the remote for the reason.

A steady beep from the rear means the XL8 is moving backward. This includes reverse segments of a recall. The beep stops when the crawler parks, moves forward or pivots in place. The higher double beep is the fault alarm.

Adjust **Music & Sounds → Blocks** for volume and enable **Show Subtitles** for text cues. No separate resource pack is required.

## Cutting and unloading

Travel starts with the cutter off. The rotating head clears the leading edge up to five blocks high. Align to a cardinal direction for a straight 5×5 bore. **The cutter can dismantle player builds, rails, Create machines and storage.** Check the full path before pressing F and driving forward, using Step 1 or starting Auto 8. Disarm with F to drive over compatible rails. Turning, reversing and returning never cut blocks.

The XL8 accepts breakable blocks regardless of material. The standard cutter uses an unenchanted netherite pickaxe for loot. Fitted [ore attachments](#attachments) can change the drops. A packed shulker box keeps its contents. Chests and other storage that spill their inventories when broken can leave loose items in the tunnel. Empty them first if you want to keep the items safe.

The head stops for fluids, unbreakable blocks, protected areas and cancelled break events. The block-drop gamerule still applies. Grass, ferns and dead bushes pass under the treads. The machine needs solid footing.

Recall when finished. A full vault also triggers a return. To unload by hand, sneak and right-click the **Power Dock** at the shaft connection with an empty main hand. The owner receives as much cargo as fits. Free up inventory space and repeat if needed. A Create chute or funnel can also extract items. Capacity follows Create’s single-vault slot setting. Recover the kit by breaking the dock after unloading. Pair the remote again after moving the dock.

### Hydraulic head

Stop on level ground. Open **M** and select **Quick** if parked. Each cut key starts the cutter immediately, even if the drive cutter is disarmed. The four stabilizers deploy and the head extends one block into the face. The cut is five blocks high and up to five wide when aligned to a cardinal direction.

| Control | Rows cut relative to the track surface |
| --- | --- |
| Cut low | −1 through +3. Removes the floor ahead. Check what is underneath before advancing. |
| Cut mid | 0 through +4. Matches the normal bore. |
| Cut high | +1 through +5. Leaves the bottom row in place. |

**Retract** releases the tracks. **Recall** stows the head and returns to the dock. **STOP** interrupts cutting. Closing the camera leaves a commanded stroke running to completion. After a reload the head is stowed and the drive is paused.

## Pit Pony pickups

1. With the XL8 parked, open **M → Build** and click the output button until it reads **Sort**. Place separate Create Item Vaults above, behind and below the power dock. Behind means opposite the direction of travel. Feed construction materials into the upper vault. When a material runs short, Sort can stage up to one stack from that vault. Cable relays are drawn only in the required quantity.
2. With Steam ’n’ Rails installed, use the survey bench to build **Load** and **Unload** stops on connected narrow-gauge track. Use three-interface stops that match your wagons. Give the stops unique names. Keep both ends loaded.
3. Stay within 48 blocks of the paired dock. Sneak and right-click the **Create Train Station** block at the loader with the paired XL8 remote. Open **Mine Survey Bench → Mining** and select that loader. An existing mining station already appears here.
4. Use Create belts, funnels or chutes to feed the loader’s **center vault** from the lower dock vault. The Mining panel shows the input coordinates. Filter valuables here if you want an ore-only shipment. The threshold counts all items in the center vault and its chute. The remote registers a pickup point and leaves transport to your machinery.
5. Choose an unloader, a threshold and either a particular Pit Pony or **Nearest idle**. Enable auto pickup. An empty, stationary, unoccupied Pony needs a clear path and no existing schedule. The owner must be online. At the threshold the dispatcher schedules one collection and delivery, then waits for the order to finish. Check **Traffic** for progress.
6. Feed your freight lift or processing line from the unloader with your own equipment. To stop new orders, turn off auto pickup. Sneak and use the remote on the loader again to remove the entry. An active train finishes its trip.

Without narrow gauge, use the three vaults directly. The XL8 resumes a full-cargo trip once it has emptied and the port is clear. A missing or full destination can keep it at the dock. A final return leaves it parked.

## Planning an automatic cut

Choose **M → Quick** in the remote with the crawler parked. The front and drill cameras outline the proposed cut. Check the side profile, exit Y and width before pressing **Auto**. A preview shows geometry. The server checks the actual terrain at launch and during travel.

| Setting | Effect |
|---|---|
| Distance | Click the distance to cycle through 8, 16, 32 and 48 blocks from the parked tool. Battery power or the Extended Reel also allows 64. |
| Single / Twin | Clear 5 or 9 blocks across. The roof is five blocks above the bed, with extra clearance on grades. |
| Y − / Y + | Lower or raise the exit by one, up to one block per eight blocks of travel. Shorter cuts clamp the rise. |
| Once / Cycle | Once ends the run on a full vault. Cycle unloads and returns to finish the selected distance. |
| Step 1 | Cut a single slice and pause. Step again or resume the run. |

On bare ground, center the machine on the intended tunnel. For an existing rail pair four blocks apart, line up on the left rail facing the cut. The dock sits between the tracks. Choose Twin and verify **Paired** on the remote. The cut shifts two blocks right to clear both lanes. The survey bench shows dock placement and an eight-block level preview. An empty-hand dock start always runs a single, flat eight-block cut. Quick cuts leave bare ground. Use the survey bench for separate track construction or select an area job for automatic track laying.

Grades use the railway planner’s stepped bed. A 48-block run uses the planner’s 32 + 16 split. The crawler needs solid support under its treads along the entire route. It can leave a rising bed in rock or cut down into it. Quick cuts require an existing floor. Select **Scan → Prep on** to fill shallow gaps.

## Surveying and excavating an area

With the XL8 parked, open the camera remote and choose **M → Scan**. The dock determines the heading. The map starts at the parked cutter on the left and runs toward the exit on the right. The top edge is the crawler’s left side. An amber line follows the cutter. Hover over a cell for the distance and block coordinates.

1. Choose a length of 8, 16, 32 or 48 blocks. Click the map to keep the section containing the cursor and everything before it. Each section is eight blocks long, so you can also select 24 or 40. With battery power or the Extended Reel fitted, select 64 and click the map to trim to 56 if needed. Use the length button to extend the preview again.
2. Choose **Single** for five blocks across or **Twin** for nine. With Twin, choose **Center** to add two blocks on each side, or **Left** or **Right** to add all four on that side. **Paired** locks the widening to the existing second track.
3. Select **5 high** or **6 high**. Set the exit elevation with **Y −** and **Y +**. The crawler leaves extra clearance along grades. Check the outline in the camera. The cutter can remove machines, containers and other builds inside it.
4. Check the scan and **Prep** setting. Try **Step 1** for a single slice, or start **Auto**. Press **M** during the run to see the active pass, remaining excavation distance and live terrain. **Quick** returns to the basic controls while parked.

| Map color | Meaning |
|---|---|
| Dark gray / light gray | Open space / material to cut. Solid can include a player build. |
| Mint | Ore in the column. Hover for the first ore block from the floor up. |
| Yellow | A gap that needs one or two cobblestone. |
| Blue / orange-red | Water / lava in the bed, cut or first block above the ceiling. |
| Purple | No support within filling depth. |
| Red / black | Restricted block or other fluid / unloaded chunk. |

The map refreshes about once a second and shows one result per column. Hazards and floor repairs take priority over ore. The server checks the whole plan before launch and checks each slice again before work. It does not load distant chunks. Fluids can still enter from outside the planned area. Clear hazards or shorten the plan to a safe section.

**Prep on** cuts high spots down to the chosen bed and fills empty spaces from the bottom up using one cobblestone or cobbled deepslate from the vault per block. Each gap needs a solid base within two blocks of the intended floor. If the XL8 runs out, right-click the dock with cobblestone while the job is paused, then press **Resume**. The dock accepts as much of the held stack as fits. **Prep off** requires existing support across the entire width.

For a first run, choose **8 m**, **Twin**, **Center**, **6 high**, flat and **Prep on**. The XL8 cuts a five-by-five pilot tunnel, backs up, widens it, then returns for the roof pass. That gives 24 metres of cutting in an eight-block tunnel. Each return uses the cleared path. A full vault triggers **Cycle** on every area job. Connect an unloading line or empty the vault by hand. **Recall** cancels any remaining passes. After reloading the world, check the route and press **Resume**.

## Map and protection

Park the XL8. Open **M → Routes → Map** with the linked remote. Scroll over the map to zoom around the cursor and drag with the right mouse button to pan. Use **− / +** to inspect a different Y level. **Fit to route** restores the view at the dock elevation. The layer controls change the survey view only. To adjust the slope, use **Path → Rise**.

* **Draw** a straight first leg by dragging forward from the green starting square. Click beyond the endpoint or drag from it to add straight runs and turns. Legs snap to 8, 16, 24 or 32 m. Allow room for the square turning bay. A route can have up to eight legs and 128 m of travel.
* **Area** replaces the draft. Drag across the centre line ahead of the dock. The far edge sets the length, up to 32 m. The widest side selects a single tunnel, twin tunnel or room with rock pillars. Check the green footprint and preserved pillars before starting. **Patterns** also offers multi-pass quarries.
* **Guard** a building by dragging a rectangle over it. Red zones cover every height, including the edges. Mark up to eight areas within 160 blocks of the cutting start along each axis. **Undo zone** removes the newest rectangle. Zones apply to this dock, including free driving, the hydraulic cutter, side cuts, ground preparation and finishing. Mark the same site at each dock that can reach it.
* **Auto guard** is off initially. Turn it on to protect block entities, rails, redstone signal sources and blocks from Create, Steam ’n’ Rails and Abandoned Mines. Mark ordinary wood, stone, wiring and other builds manually. Auto guard cannot identify who placed a block.
* Pink marks ore, blue marks water and red warns of protected or hazardous terrain. Hover to inspect a position. At dock height, the server overlays surveyed ore across the cutting profile. Other layers filter those hits to the selected height. Teal marks planned side drilling. The optional Vein attachment can discover extra blocks during cutting. Those targets are checked when reached.
* Dark unsurveyed ground may lie outside loaded chunks. Zooming out samples the terrain at lower resolution. A server survey checks the actual path and highlights the first failing row when available. Guarded cuts stop even if a block changes after dispatch.

## Jobs and templates

1. Plan a route. In **Jobs**, click **Save** to keep a reusable template at this dock. Cycle the lower arrows and click **Load** to copy a template into the draft. Saved routes remember the layout, finishes and ore policy. The current dock determines attachments and rail alignment.
2. Click **Add job** to append the draft. Repeat with another plan. The upper arrows select a pending job. **View** copies that job into the editor and opens **Stock** for an updated supply list. Editing the draft leaves queued jobs unchanged. Remove a pending entry and add the revised plan to replace it.
3. Review the selected job's estimated seconds and material count, and the total seconds for pending jobs. Estimates use terrain and drive speed when added, assuming 64 RPM if unpowered. Side work, later world changes, unloads, service and supply delays can change the actual time. Jobs start from the same dock and can recut earlier work. Use Guard and check overlaps.
4. Connect a cargo output, stock consumables and confirm **Run queue**. Stay online in the same dimension and keep the dock and route loaded. The XL8 returns and waits for an empty vault, a disconnected interface, sufficient power and any due service before the next job. Supply parts if wear is enabled. If a new obstacle blocks launch, the job stays first in line. Resolve the warning and confirm the queue again.
5. **Hold queue** prevents the next dispatch and lets a trip in progress finish. **Stop** pauses an active trip. **Recall** brings it home and holds the queue. Taking over manually also holds pending work. A reload preserves the current trip, eight pending slots, eight templates and protection settings. Resume an interrupted trip and explicitly run pending jobs again.

## Mining patterns

Park the XL8 and choose **M → Routes → Patterns** on its linked remote. Select a preset to replace the draft path. Check the shaded area on the map, the **Stock** quote and the nearby terrain before confirming. **Reset** returns to a single custom leg. As with any route, the cutter can destroy player builds and containers. Test a short route away from your base first.

| Preset | Controls | What gets cut |
| --- | --- | --- |
| Strip | Length, lanes, first bend and width | Two or three parallel runs of 16, 24 or 32 m. The crawler alternates direction and cuts a 16 m connection between runs. Three 32 m runs use the full 128 m route allowance. |
| Pillars | Length and pillar size | A room 15, 17 or 19 blocks wide. Two lines of 2×2, 3×3 or 4×4 columns remain every eight metres. The center stays open for one track. The XL8 skips wall lining and frames to preserve the original rock. Missing rock stays missing. |
| Quarry | Length and layers | A 13-wide, six-high initial cut followed by one to three passes a metre deeper each. The crawler returns to the dock between passes. It keeps an access ramp, so only the far end reaches full depth. Four layers need at least 24 m. |

Quarries use a bare finish with side cutting and water sealing off. The survey checks every layer before dispatch. Supports for gaps still need supplies. Enabled rails and framing go in on the final withdrawal. All three presets support cargo returns. If the output backs up, empty the vault to continue. The saved layer and cut position survive a reload.

## Fleet

Open **Mine Survey Bench → Fleet**. The list shows up to 64 nearby loaded XL8s in the same dimension, five per page. Select a machine by its short ID. The bench checks the same ownership and dock access rules as the XL8, including operator privileges. It updates every half second at normal tick speed and never loads distant chunks.

* **XYZ** tracks the crawler. Excavation counts completed rows across all passes. Returning to unload and retracing the same ground do not increase this number.
* **Cargo** shows items and occupied slots. The amber bar measures slots. **Blocks cut** counts cutter breaks. **Drops** counts collected loot, including lining work, and shows items per running minute for the job. The last job stays visible until a new one starts.
* **Cut ETA** estimates remaining excavation from elapsed running ticks per completed metre. Hauling and supply delays affect the estimate. It excludes the last return and has no value during manual driving or before the first metre.
* **Pause** stops the selected crawler. **Resume** restarts after a pause. Click **Recall** twice to cancel the job and retrieve the machine. Start a new route with the paired remote.

## Cable hardware

This section only applies to Tether mode.

On planned routes the dock installs reusable hardware at eight-metre intervals after the rear has cleared the site by enough room to turn. A solid ceiling takes a hanger. Open ground gets a post. A corner uses a roller and a range extension uses a relay station. The cable sags between mounts and pulls tighter in motion. Short runs under 20 m use the reel alone.

The dock handles the mounts automatically. Stock the reusable relay items for long runs as described below. Keep mounting spaces clear. The reel retrieves its hardware on the return, including unload trips and recalls. Rejoining reinstalls it. These temporary blocks have no item drops. Breaking a mount does not refund another relay. A replacement block belongs to the player and can obstruct the return.

## Targeting ore

Park the XL8 and open **M → Routes → Ore**. For a first run, set Reach to **4 m**, choose **Diamond**, keep **Prefer** and leave the cut limit at **16 blocks**. Check the map before confirming the route.

* **Pink** marks detected ore. **Green** marks ore selected for side drilling. Hover to read the mineral and elevation. Multiple blocks can share a map square. The display reports up to 512 ore blocks. The separate **M → Scan** terrain map also identifies the first ore in a column when a hazard or footing problem does not take precedence.
* **Reach** starts at **Off**. This surveys four blocks beyond dry walls without adding cuts. Choose 2, 4 or 6 blocks for automatic extraction. The crawler stays on the main alignment. A lateral tool drills one straight, one-block-wide hole per selected row, then retracts. The XL8 replaces the mouth with the chosen wall finish. **Bare** leaves it open.
* With Reach enabled, click **Straight** to switch to **Follow**. The drill starts at the ore found within Reach and follows face-connected ore of that family up to 12 blocks from the wall, four rows either way and heights 1–4. For **Other**, the exact block must match. The approach and branches share the same cut limit. Click **Follow** to return to straight strokes.
* **Mineral** uses common ore tags, including modded ores. **Other** covers ore families outside the named choices. **Prefer** gives the chosen mineral first claim on the budget, then favors richer seams and shorter cuts. **Only** skips side cuts that would break another ore. Both modes still excavate the full main tunnel and its requested lining.
* **Cut limit** is a route-wide allowance of 16, 32 or 64 extra blocks, including stone between the tunnel and ore. Four holes four blocks deep spend 16 blocks. The XL8 works in travel order, returns to unload when full and continues its saved cut. A reload pauses work until you resume.

The tool samples heights 1–4 above the track on straight sections. It skips wet rows, turning bays and holes that would cross the route. Side cuts require tagged base stone or ore and stop for fluids, block entities, denied breaks or unloaded terrain. Player-placed stone and ore can qualify. Keep buildings and players clear, especially near bare walls. Check the route again if terrain changed since the preview.

## Planning a route

Park the XL8. Hold its linked remote and select **XL8** on the Mine Survey Bench, or open the remote and choose **M → Routes**. A bench without a linked remote retains its track-end dock preview. Routes start at the parked cutter and follow the dock heading. Keep the berth dry and level, and stay within 48 blocks of the dock to operate the remote.

**Check the entire route before confirming.** The cutter breaks player builds and the lining can replace terrain one block beyond the bore. Allow room for the turning bays and the stringers beneath bridges. Keep players and trains out of the work area.

### First run

1. Fit the Track Layer for rails and Support Arms for lit frames. Both are optional. Choose **M → Build** to configure them or set up automatic unloading.
2. Open **Routes**. Start with the default 16 m leg. Choose **Right** to add a second 16 m leg. The numbered marks show the two endpoints. The green marker shows the start and the amber line shows the route.
3. On **Path**, click the length to change the last leg in eight-block steps. Use **−** or **+** for its rise. Choose **Single** for a five-wide bore or **Twin** for nine. Both are six blocks high. You can also click the map to append a leg along the closest cardinal direction. Use **Undo last leg** to edit the previous one. **Reset** returns to one 16 m leg.
4. On **Finish**, choose walls, floor and roof independently. Bare leaves the surface alone where supported. Brick uses stone bricks, Slate uses deepslate bricks and Glass uses ordinary clear glass. Walkway adds polished andesite strips along the deck edges. The roller guides and cable retract automatically.
5. Open **Stock**. The list shows the dock count and estimated requirement for each material, with shortages first. Put the supplies into the dock by hand or feed it from a chest or vault directly above. The quote excludes that external inventory. Terrain changes and flowing water can change demand. Your draft stays available if you leave to fetch materials while the dock remains loaded.
6. Press **Start route** and check the warning before confirming. The machine lines each section, excavates and advances. It can reverse to unload and follow the same route back. Track and lit supports go in during the final withdrawal. The XL8 skips frames inside turns to keep them clear. Use the remote menu to view the live route, stop, resume or recall.

### Limits and cable

Plan up to eight legs of 8, 16, 24 or 32 blocks, up to 128 blocks total. Allow 16 blocks between successive turns. The XL8 cuts an 11 × 11 turning bay and links the rails with Create curves. Grades need eight straight blocks per block of elevation, plus seven flat blocks at each end that meets a bend. A route cannot cross itself or loop back into the berth.

Battery routes need no cable hardware. In Tether mode the standard reel reaches 48 m, or 64 m with the Extended Reel. Each **XL8 Cable Relay Station** adds 32 m to a planned route. For example, an 80 m route on the standard reel requires one relay. Stock the relay at the dock before starting. It deploys as part of the tether and can be reused after return. It does not extend free driving or remote range. Blue squares on the map mark relay points.

At a crafting table, craft one station with a Create Metal Girder at top center, a Create Rope Pulley between two copper ingots in the middle row, and an iron sheet at bottom center.

### Water, gaps and interruptions

The map samples terrain at the dock elevation. The server checks the full routed bore including height changes. Blue sections indicate water, brown indicates a gap and red marks a blocked section. **Seal water** drains ordinary water inside the cut and uses glass for wet sections and temporary plugs on the advancing face. Lava, waterlogged equipment and unbreakable blocks can still stop the job. Water flowing into the berth or into finished sections may require manual repairs.

Unsupported floors get a continuous deck. Bare floors use deepslate bricks at gaps. Deeper gaps add metal girders below the outer edges. Keep the entire route loaded. The XL8 does not force-load chunks.

A shortage pauses progress until supplies arrive. If the stock is full of the wrong materials, stop the job and open **Routes → Collect stock**. Active relays stay reserved. Use **Resume** after clearing a blockage or reloading a saved job. **Recall** cancels remaining work and leaves completed construction in place.

## Building a tunnel

Start with a clear test area. **A second excavation over a finished tunnel can destroy the track and supports.** Check the footprint before starting.

1. Park the XL8 and let the rear storage interface disconnect. Right-click the Power Dock once with the **XL8 Track Layer** and once with the **XL8 Support Arms**. Both switch on when fitted.
2. Open the remote and choose **M → Scan**. Set **8 m**, **Twin**, **Center**, **6 high**, flat. Turn **Prep** on for shallow dry gaps.
3. Choose **Build**. Leave **Track on** and select **Frame 4**. Supply **16 track items, 36 Create Metal Girders and 2 glowstone blocks**. Use narrow gauge with Steam ’n’ Rails or standard Create track with Create alone. Check the track icon in the panel.
4. Right-click the dock with the supplies, or place a supply chest directly on top of the dock. The panel counts only supplies already in the dock. A stocked chest can still show a shortfall until the machine starts building.
5. Use **Scan** to return to the map and press **Auto**. The crawler finishes the pilot, widening and roof passes first. On its final return it works from the far end back toward the dock. Expect two tracks four blocks apart and lit frames at rows 1 and 5. Mid-job unloading trips, Recall and Winch skip construction.

### Attachments

All five original kits work with the new ore kits. **Silk Touch excludes Fortune and the Crusher**. Vein Miner works with either setup. With the XL8 parked and disconnected, click a fitted kit in the Build panel to return it to your inventory. Empty the cargo vault before fitting or removing the Cargo Extension.

At a crafting table, craft each kit with a Crawler Drive in the center and iron sheets in all four corners. Place two of each remaining ingredient as shown.

| Kit | Above and below | Left and right | Effect |
| --- | --- | --- | --- |
| Track Layer | Create train track | Deployer | Toggle track laying for single and twin area jobs, including grades. |
| Support Arms | Metal girder | Mechanical piston | Place a girder frame with a central glowstone every 4, 8 or 16 blocks, or turn frames off. The default is 8. |
| Cargo Extension | Andesite casing | Item vault | Add 18 cargo slots. |
| Heavy Cutter | Diamond | Mechanical drill | Double cutting work per tick. Drops and driving speed stay the same. |
| Extended Reel | Copper ingot | Rope pulley | Extend the cable from 48 to 64 blocks. Terrain still needs to be loaded. |
| Vein Miner | Amethyst shard | Mechanical drill | Follow connected blocks of the same ore in the current automatic cutting face. |
| Silk Touch Cutter | Slimeball | Echo shard | Use Silk Touch I loot rules, including for non-ore blocks. |
| Fortune Cutter | Block of emerald | Diamond | Apply Fortune III to eligible drops. |
| Industrial Crusher | Brass casing | Crushing wheel | Run each eligible raw material or ore drop through a matching Create crushing recipe once. Preserve unmatched and custom stacks. |

The Vein Miner follows face-connected ore up to three blocks from each hit, with up to 12 extra cuts per hit. It stays at or above the hit in that slice, skips adjacent fluids, respects protection checks and leaves planned side-bore rows to the route planner. It only works during automatic excavation. Inspect the walls before starting. Extra cuts can reach outside the planned tunnel. After a world reload, the crawler resumes its main cut and searches for veins at new ore contacts.

### Stock and interruptions

The dock keeps 36 construction slots separate from mined cargo. **In dock / needed** compares those supplies with the remaining build. Budget one track item per block per lane. A frame needs two full-height posts, a crossbeam between them and one glowstone in place of the center girder. The panel includes extra height on grades. An inclined connection takes its track items together when both ends are clear.

The dock draws each shortfall from storage above it as it works. If supplies run out, top up the chest or use the materials on the dock. The crawler retries automatically every half second. If the stock slots are full of the wrong items, pause construction, use **Collect**, restock and resume. Collect also returns unused stock when parked. Floor preparation draws from the cargo vault separately.

If an obstruction or protection stops construction, check the reported position and press **Resume** once clear. **Recall** abandons the remaining work and leaves completed rows in place.

### Cargo routing

Choose a mode in **Build** while parked. Positions are relative to the Power Dock block and the direction the XL8 drives out.

| Mode | Setup |
| --- | --- |
| Port | Use the rear Portable Storage Interface described below. This is the default. |
| Vault | Put a Create Item Vault directly below the dock for all cargo. |
| Split | Put a second Create Item Vault directly behind the dock for rubble. Everything else goes to the vault below. |
| Sort | Add a third Create Item Vault directly above the dock. Tunnel supplies go up, rubble goes behind, and all other loot goes below. |

Sort, Vault and Split disengage the rear port. Leave other extractors disconnected if you want the dock to handle sorting. Items that do not fit stay aboard until there is room. The item tag `terra_mines:xl8_spoil` controls which drops count as rubble.

## Unloading cycles

### Rear cargo port

Choose the [XL8 Unloading Dock](#separate-unloading-dock) for automatic transfer into adjacent storage. To pull items with Create instead, leave that socket free and follow these steps.

1. Stand facing the same direction as the parked crawler. Start at the Power Dock block where the kinetic shaft connects.
2. Count **two blocks left, one behind and two up**. Place a Create **Portable Storage Interface** there with its opening facing forward toward the rear of the XL8. Leave the two spaces in front of the interface clear above the reel.
3. Put a chute below the interface and a chest below the chute, or connect your own extraction line. Leave the interface unpowered by redstone to engage.
4. Recall a loaded XL8. At **Coupled**, the machine and interface meet over the reel. Your equipment pulls from the vault. Extraction stops when the connection breaks. Empty the vault or disable the interface with redstone and wait for retraction before driving away.

You can still use a chute or funnel directly on the dock or unload by hand.

### Automatic return

Leave room downstream. When the vault fills or the next drop will not fit, **Cycle** returns to the dock. The vault must empty completely before the XL8 departs. It can restart immediately, so stand clear. The cutter stays off until it reaches the unfinished slice. A new obstruction in the cleared route stops the machine. The final return stays parked.

Use **STOP** to pause, **Resume** to continue or **Recall** to abandon the job and return. While waiting at the dock, use **Cancel** to prevent another departure. Closing the camera leaves automatic jobs running. Unloading still works while paused at the dock.

## Crafting

For automated crafting, see the [3×3 Mechanical Crafter layouts](MECHANICAL-CRAFTING.md) for the crawler, dock, remote, relay and attachments.

| Craft | Ingredients |
| --- | --- |
| XL8 Battery | Iron Sheet · Copper Sheet · Iron Sheet / Brass Sheet · Block of Redstone · Brass Sheet / Iron Sheet · Copper Sheet · Iron Sheet |
| XL8 Unloading Dock | Iron Sheet · Iron Sheet · Iron Sheet / Brass Casing · Portable Storage Interface · Brass Casing / Iron Sheet · Chute · Iron Sheet |
| Power Dock | 1 brass casing, 2 shafts, 1 large cogwheel, 3 metal girders |
| Crawler Drive | 1 precision mechanism, 2 andesite casings, 2 shafts, 4 iron sheets |
| XL8 Mining Crawler | 1 crawler drive, 5 mechanical drills assembled into one cutter, 1 item vault, 2 metal girders |
| Mining Control Station | 4 iron sheets, 2 redstone dust, 1 brass casing, 1 electron tube, 1 comparator |
| Geological Survey Station | 4 iron sheets, 2 copper sheets, 1 brass casing, 1 electron tube, 1 amethyst shard |
| Camera Remote | 1 electron tube, 2 golden sheets, 1 brass casing, 1 redstone dust |

## Recovery

Loss of manual input brakes the crawler. Power loss, logout or reloading a moving machine pauses it. Restore power and clear the route, then resume or recall. The return path stores up to 8,192 movement samples before an automatic rewind. The machine stops if its way back is blocked.

After updating, a rig paused by “Return path elevation changed” can continue with **Resume**. Keep the area supported and the berth level with the dock. The rig follows the saved turns and checks current footing, clearance and train traffic on each move.

The dock owns the model, drive and cargo. The body checks world clearance but does not provide a rideable or solid moving platform. Keep trains clear of the working area.
