# Mine operations • 29.3.beta

Use matching 29.3.beta builds on the server and clients. Create enables the **XL8 Mining Control Station**. The same desk works without a crawler or a control-room wall.

## Restoring the control rooms

With Create installed, complete **Trains** at the surface Restoration Bench. Trains work immediately. The last two upgrades are built in order.

| Upgrade | Where to go | Materials |
| --- | --- | --- |
| Surface ops | From the platform opposite the freight lift, climb the two-wide stairs beside the signal. The terminal opens **Lifts**. | 96 iron ingots, 64 planks, 15 black concrete, 1 Mining Control Station |
| Mine control | Take either lift to Mines. Enter from the platform between the lift bays. The terminal opens **Room**. | 64 iron ingots, 64 planks, 15 black concrete, 1 Mining Control Station |

Each desk has a live wall and a stop button on the red block. Use **Mine → Output** at either desk for the same district totals. Link crawlers at the desk that will dispatch them. Each desk has its own fleet links and automation settings. Leave automatic freight control on one desk only.

A blocked build keeps your deposits. Check the coordinates shown on the bench, move the obstruction and retry. The bench and its original sign disappear when both upgrades are finished.

**Previously completed Beta 27 mines** • Sneak and right-click the original underground Mine Survey Bench with an empty hand. This reopens the surface bench for the two room upgrades. Keep the passenger lift contact and the original surface bench space clear of changes. This action leaves existing buildings and machinery in place.

## First shift

1. Restore the lifts and railway at the surface workbench. Keep the freight vaults attached to the car.
2. Use a restored desk or place a Mining Control Station in the surface building or underground concourse within 96 blocks horizontally of the shaft. Right-click the desk. Select **Mine** if the lift controls are not already open.
3. Build the loading and unloading equipment yourself. Test a small batch with the manual floor buttons before enabling automatic trips.
4. At **Lifts**, choose a load target and select **Automatic**. At **Express**, select a connected unloading station and a minimum cargo amount. Choose **Run schedule**.

The desk orders movements. It never inserts items into vaults, places processing equipment or loads distant chunks. Keep the lift, yard and machinery loaded. The freight operator must be online in that dimension with building access. The established Create schedule continues under Create's own rules.

## Rail map

North is up. The map covers 141 × 141 blocks around the mine at track height and one block above and below. Away from a mine, it centers on the desk. Dark tiles outside loaded chunks are unknown. Track geometry refreshes every five seconds. Signals and carriage positions refresh about twice per second.

- Gold lines show track. Blue dots show bogeys, with a larger marker on the first visible car. Hover over that marker for the train name.
- Green, amber and red lights show Create signal aspects. A grey light has no confirmed aspect.
- The XL8 meter counts occupied slots across the accessible fleet. Check **Status** for a full, stalled or waiting crawler.

## Freight lift

| Control | Result |
| --- | --- |
| Load 25%, 50%, 75% or 100% | Counts stack fullness across mounted item storage. Partial stacks contribute proportionally. |
| Automatic | At Mines, depart when the target is reached. At Surface, wait until every slot is empty. Cargo must stay unchanged for three seconds before each departure. |
| Manual | Cancel future automatic trips. The current trip finishes. |
| Call to surface / Send to mines | Request a floor while docked and switch to manual. |
| Power from directly above | Hold automatic departures. Remove power to restart the dwell timer. The fleet button also holds departures while pressed. |
| Front redstone | An automatic freight warning also powers the existing output. Check the **Lifts** page for the cause. |
| Create Display Link | Attach to the desk and select **Mine Freight Lift** for position, vault fill and mode. |

Only one desk can arm a freight lift at a time. Choose **Manual** on the original controller before moving control. A missing landing contact, unloaded lift, older automatic mill, unavailable vaults or operator without access prevents dispatch. A shaft check means the lift has stayed between floors for at least ten seconds. The passenger car is monitored separately and keeps its own Create controls.

## Ore Express

Park the generated Ore Express at its home station. Give every stop a unique name. Connect a second mine or unloading yard to the same Create track graph, with a path back to the home station. The desk lists up to 128 named destinations. Set a minimum of 1, 64, 256 or 1,024 items. The automatic schedule waits for cargo and three seconds of loading inactivity, unloads at the selected stop and returns empty.

The driver or an operator can start the route. **STOP haul** removes the automatic haul schedule. It is not an emergency brake. The desk leaves player schedules alone. Stop the haul and park at home before changing the destination. The three bars show the generated wagons' mounted storage. Each connected mine controls its own train.

## Output

Switch between **Ore blocks** and **Items** for the XL8 history. Hover over a column to inspect one five-minute interval. The graph covers the current minute and the preceding 59 server game minutes. Time stops while the server is paused. The newest interval is on the right.

- XL8 ore counts successful cuts of ore-tagged blocks. Items include rock, ore and other cutter drops after processing. Tunnel lining and loose container contents are excluded.
- District output adds XL8 drops and mining station drill drops. Each 112 × 112 chunk mine placement tile has separate totals per dimension. The dock or drill location determines the district.
- Pit Pony and Express totals measure net wagon removals while parked at the same stop, sampled every five ticks. They include manual extraction. Cargo changes between samples, during travel or across a restart cannot be reconstructed. Unloading is never added to production.
- Counts begin with Beta 27. Existing trains register when a nearby terminal first reads the mine. Reassembled trains with a new Create identity are outside the generated train counters.

## Control room

Use **Room → Save schematic** to export the existing room. On the black concrete display, place brass casings immediately outside both top and bottom corners. The upper pair displays spinning fans. The lower pair shows amber standby, green running or flashing red warnings. A working underground room or automatic freight desk emits a low machinery sound. The Blocks volume slider controls it.

Newly restored stations receive a mine name and elevation sign. Existing buildings and player equipment stay in place.
