package terramines.client;

import terramines.CrawlerDock;
import terramines.CrawlerMotor;
import java.util.*;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.registration.*;
import net.createmod.ponder.api.scene.*;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Client-only. Structure coordinates and English strings are baked by tools/ponder_assets.py. */
final class MinePonder implements PonderPlugin {
  private static final ResourceLocation MINING = id("mining");
  private static final BlockPos DOCK = new BlockPos(4, 1, 2);
  private static final List<String> ITEMS = List.of("power_dock", "xl8", "crawler_remote",
      "xl8_battery", "xl8_unloader", "hazard_stripes", "crawler_drive", "xl8_relay", "xl8_reel", "xl8_bit", "xl8_cargo", "xl8_track",
      "xl8_frame", "geological_station", "mining_station", "xl8_silk", "xl8_fortune", "xl8_vein", "xl8_crusher",
      "survey_bench", "girder_drive", "elevator_barrier", "xl8_teeth", "xl8_shoes", "xl8_fluid", "xl8_grease");

  static void register(IEventBus bus) {
    bus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(() -> PonderIndex.addPlugin(new MinePonder())));
  }

  public String getModId() { return "terra_mines"; }

  private static ResourceLocation id(String name) {
    return ResourceLocation.fromNamespaceAndPath("terra_mines", name);
  }

  public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
    helper.registerTag(MINING).item(CrawlerDock.KIT.get())
        .title("Abandoned Mines")
        .description("Excavation, cargo handling, railways and mine elevators")
        .addToIndex().register();
    for (String item : ITEMS) helper.addTagToComponent(id(item), MINING);
  }

  public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> h) {
    h.forComponents(id("power_dock"), id("xl8"), id("crawler_remote"), id("crawler_drive"))
        .addStoryBoard("berth", MinePonder::setup, MINING);
    h.forComponents(id("xl8_battery"), id("power_dock"), id("crawler_remote"), id("xl8"))
        .addStoryBoard("berth", MinePonder::battery, MINING);
    h.forComponents(id("crawler_remote"), id("xl8"), id("xl8_bit"))
        .addStoryBoard("berth", MinePonder::pilot, MINING);
    h.forComponents(id("xl8_unloader"), id("power_dock"), id("xl8_cargo"), id("xl8"), id("crawler_remote"))
        .addStoryBoard("ports", MinePonder::unload, MINING);
    h.forComponents(id("xl8_relay"), id("xl8_reel"), id("power_dock"), id("crawler_remote"))
        .addStoryBoard("guides", MinePonder::tether, MINING);
    h.forComponents(id("crawler_drive"), id("xl8_bit"), id("xl8_cargo"), id("xl8_reel"),
        id("xl8_track"), id("xl8_frame"), id("xl8"))
        .addStoryBoard("berth", MinePonder::kits, MINING);
    h.forComponents(id("xl8_track"), id("xl8_frame"), id("crawler_remote"))
        .addStoryBoard("track", MinePonder::lining, MINING);
    h.forComponents(id("crawler_remote"), id("xl8"), id("xl8_relay"))
        .addStoryBoard("routes", MinePonder::plan, MINING);
    h.forComponents(id("xl8_teeth"), id("xl8_shoes"), id("xl8_fluid"), id("xl8_grease"), id("mining_station"), id("power_dock"))
        .addStoryBoard("control", MinePonder::service, MINING);
    h.forComponents(id("geological_station"), id("crawler_remote"))
        .addStoryBoard("geology", MinePonder::geology, MINING);
    h.forComponents(id("mining_station"), id("power_dock"))
        .addStoryBoard("control", MinePonder::console, MINING)
        .addStoryBoard("control_room", MinePonder::room, MINING);
    h.forComponents(id("xl8_vein"), id("xl8_silk"), id("xl8_fortune"), id("xl8_crusher"), id("xl8"))
        .addStoryBoard("berth", MinePonder::cutters, MINING);
    h.forComponents(id("survey_bench"))
        .addStoryBoard("track", MinePonder::survey, MINING);
    h.forComponents(id("girder_drive"), id("elevator_barrier"), id("hazard_stripes"))
        .addStoryBoard("lift", MinePonder::elevator, MINING)
        .addStoryBoard("lift", MinePonder::barriers, MINING);
  }

  private static void base(SceneBuilder s, int n) {
    s.configureBasePlate(0, 0, n);
    s.scaleSceneView(5.8f/n);
    s.showBasePlate();
    s.idle(10);
  }

  private static void tip(SceneBuilder s, double x, double y, double z, String text) {
    s.overlay().showText(90).text(text).pointAt(new Vec3(x,y,z)).placeNearTarget().attachKeyFrame();
    s.idle(100);
  }

  private static void click(SceneBuilder s, BlockPos at, String item) {
    var hint = s.overlay().showControls(Vec3.atCenterOf(at).add(0,.5,0),Pointing.DOWN,52).rightClick();
    if (!item.isEmpty()) hint.withItem(new ItemStack(BuiltInRegistries.ITEM.get(id(item))));
    s.idle(35);
  }

  private static void fit(SceneBuilder s, SceneBuildingUtil u, String... parts) {
    s.world().modifyBlockEntityNBT(u.select().position(DOCK), CrawlerMotor.class, tag -> {
      tag.putUUID("Machine",new UUID(0,1));
      tag.putString("Phase","PARKED");
      for (String part : parts) tag.putBoolean("XL8_"+part,true);
    });
    s.idle(8);
  }

  private static void setup(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_setup","Powering and fitting the XL8");
    base(s,13);
    s.overlay().showOutline(PonderPalette.GREEN,DOCK,u.select().fromTo(4,1,1,8,6,11),95);
    tip(s,6.5,1,6.5,"Clear a level berth 5 wide, 11 long and 6 high. Face the direction of travel.");
    s.world().showSection(u.select().position(DOCK),Direction.DOWN);
    tip(s,4.5,1.5,2.5,"Place the Power Dock two blocks right of center. Leave one row behind it and nine ahead.");
    s.world().showSection(u.select().fromTo(2,1,2,3,1,2),Direction.EAST);
    tip(s,3.5,1.5,2.5,"Connect a shaft on the right. At 64 RPM the dock needs 1,024 SU.");
    click(s,DOCK,"xl8");
    fit(s,u);
    tip(s,5,2,3,"Fit the XL8 kit. The overhead gantry charges batteries and services the parked machine.");
    click(s,DOCK,"crawler_remote");
    tip(s,4,2,2,"Use the Camera Remote on the same dock to pair it. Step aside and use it in the air.");
    tip(s,5,2,3,"Clear the path. Choose Mine, check the outline, then Start. The XL8 returns automatically.");
    tip(s,4,2,2,"Stand beside the dock and press Collect on the remote to take the cargo.");
    s.markAsFinished();
  }

  private static void battery(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_battery","Choosing tether or battery power");
    base(s,13);
    s.world().showSection(u.select().layersFrom(1),Direction.DOWN);
    fit(s,u);
    tip(s,3.5,1.5,2.5,"Tether uses the right shaft. Start here for unlimited running time while powered.");
    click(s,DOCK,"xl8_battery");
    tip(s,4.5,1.5,2.5,"Use a battery on the dock with the XL8 parked. Rotation charges it in either mode.");
    click(s,DOCK,"crawler_remote");
    tip(s,5,2,3,"Open the remote and press M. Choose Battery for wireless driving and routes without cable relays.");
    tip(s,6,3,6,"A full pack gives ten minutes of work. Choose Return to come home early. Use Winch if empty.");
    tip(s,4.5,1.5,2.5,"Switch back to Tether while parked. Stand by the dock and choose Eject to carry the charge elsewhere.");
    s.markAsFinished();
  }

  private static void pilot(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_manual","Driving the XL8 by camera");
    base(s,13);
    s.world().showSection(u.select().layersFrom(1),Direction.DOWN);
    fit(s,u);
    click(s,DOCK,"crawler_remote");
    tip(s,4,2,2,"Pair at the dock. Use the remote from a safe spot. Press C to switch cameras.");
    s.overlay().showBigLine(PonderPalette.GREEN,new Vec3(6,2,7),new Vec3(6,2,12),90);
    tip(s,6,2,9,"W and S drive. A and D turn. Clear the dock before steering. Space stops the tracks.");
    s.rotateCameraY(80);
    s.idle(25);
    tip(s,6,2,11,"Press F to arm the cutter. Hold W without steering to dig. Keep people and builds clear.");
    tip(s,5,2,3,"Open M and choose Recall to retrace your path. Unload once the crawler parks.");
    s.markAsFinished();
  }

  private static void unload(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_unload","Unloading the XL8");
    base(s,7);
    s.scaleSceneView(.72f);
    var dock = new BlockPos(1,2,3);
    s.world().showSection(u.select().position(dock),Direction.DOWN);
    tip(s,1,2.5,3.5,"Select Recall in the remote menu. Wait for the crawler to park or request unloading.");
    s.overlay().showControls(Vec3.atCenterOf(dock).add(0,.55,0),Pointing.DOWN,70).rightClick().whileSneaking();
    tip(s,1,2.5,3.5,"With an empty hand, sneak and right-click the Power Dock. Make room in your inventory first.");
    s.world().showSection(u.select().fromTo(3,3,2,3,4,2),Direction.DOWN);
    tip(s,3.5,4,2,"Hold an Unloading Dock. Place it at the cyan outline, two left, one behind and two above the Power Dock.");
    tip(s,3.5,3,2,"Put storage below or behind it. Leave two air blocks ahead. The sleeves connect automatically. Redstone releases them.");
    s.world().hideSection(u.select().fromTo(3,3,2,3,4,2),Direction.UP);
    s.world().showSection(u.select().position(1,1,3),Direction.UP);
    tip(s,1,1.5,3.5,"Without an Unloading Dock, use a vault below the Power Dock and choose M → Build → Vault.");
    s.rotateCameraY(-60);
    s.idle(30);
    s.world().showSection(u.select().position(1,2,2),Direction.SOUTH);
    tip(s,1.5,2.5,2,"Split sends rubble to a second vault behind the dock. Other drops go below.");
    s.world().showSection(u.select().position(1,3,3),Direction.DOWN);
    tip(s,1.5,4,3,"Sort adds a third vault above for building supplies. Keep the vaults separate.");
    s.markAsFinished();
  }

  private static void tether(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_cable","Power cables and relay stations");
    base(s,9);
    s.scaleSceneView(.56f);
    s.rotateCameraY(-90);
    s.idle(25);
    s.world().showSection(u.select().position(2,1,2),Direction.DOWN);
    tip(s,2.5,1.7,2.5,"Stock relays by using them on the Power Dock. The XL8 deploys them on planned routes.");
    tip(s,2.5,1.5,2.5,"Each relay adds 32 m. An 80 m route needs one relay on a standard 48 m reel.");
    s.world().showSection(u.select().position(2,1,6),Direction.DOWN);
    s.overlay().showBigLine(PonderPalette.BLUE,new Vec3(2.5,1.68,2.5),new Vec3(2.5,1.68,6.5),330);
    tip(s,2.5,1.7,6.5,"The reel places guides at eight-block intervals behind the crawler. Keep the route loaded.");
    s.world().showSection(u.select().position(6,1,6),Direction.DOWN);
    s.overlay().showBigLine(PonderPalette.BLUE,new Vec3(2.5,1.68,6.5),new Vec3(6.5,1.68,6.5),230);
    tip(s,6.5,1.7,6.5,"Rollers carry the cable around bends. Clear any obstruction at the reported mount.");
    s.world().showSection(u.select().fromTo(5,4,2,7,5,2),Direction.DOWN);
    s.overlay().showBigLine(PonderPalette.BLUE,new Vec3(6.5,1.68,6.5),new Vec3(6.5,4.5,2.5),130);
    tip(s,6.5,4.5,2.5,"A solid roof can take a hanger. The guides retract on return and relays can be reused.");
    s.idle(30);
    s.world().hideSection(u.select().layersFrom(1),Direction.UP);
    s.idle(25);
    s.markAsFinished();
  }

  private static void service(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_service","Servicing and marking an XL8");
    base(s,13);
    s.world().showSection(u.select().fromTo(1,1,1,8,4,5),Direction.DOWN);
    fit(s,u);
    var console=new BlockPos(2,1,6);
    s.world().showSection(u.select().position(console),Direction.DOWN);
    click(s,console,"");
    tip(s,2,2,6,"On servers with wear enabled, open Care to check teeth, tracks, hydraulics and grease.");
    click(s,DOCK,"xl8_teeth");
    tip(s,4,2,2,"Use spare parts on the installed dock or feed them into its top face. Other faces still output cargo.");
    tip(s,5,3,4,"Auto replaces parts at 25% condition or less. Park with power for three seconds per part.");
    click(s,console,"");
    tip(s,2,2,6,"Repair replaces the most worn stocked part early. Stripe cycles the side markings.");
    tip(s,4,2,2,"Use dye or a renamed name tag on a parked dock to mark the XL8. Yellow restores factory paint.");
    s.markAsFinished();
  }

  private static void geology(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_geology","Surveying underground layers");
    base(s,13);
    s.world().showSection(u.select().layersFrom(1),Direction.DOWN);
    tip(s,7,1,6,"Drive the rear shaft of a Geological Survey Station. Each RPM costs 4 SU.");
    click(s,DOCK,"crawler_remote");
    tip(s,4,2,2,"Pair the remote with an installed XL8. Stay within 48 blocks of its dock.");
    click(s,new BlockPos(7,1,7),"crawler_remote");
    tip(s,7,2,7,"Scan 49 blocks across and 25 layers deep. Keep the area loaded until the chart reaches the dock.");
    tip(s,7,2,7,"Open Routes → Map → Survey. Change Y to check ore, water, lava and cavities before drawing a route.");
    s.markAsFinished();
  }

  private static void room(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_room","Building an XL8 control room");
    base(s,11);
    s.world().showSection(u.select().fromTo(0,1,0,10,5,3),Direction.DOWN);
    tip(s,5,2,2,"Open Room at a Mining Control Station. Save schematic exports this build for a Create Schematic Table.");
    tip(s,5,3,0,"Or build a 5 by 3 black concrete wall two blocks behind the desk. Start one block above it.");
    tip(s,5,1,2,"Join your parked crawlers in Dispatch. The wall shows their cut progress, vault fill and condition.");
    tip(s,4,2,2,"Put a stone button on red concrete on your left as you face the desk. Press to hold the batch and stop loaded members.");
    tip(s,5,1,2,"Select a unit in Room to inspect it. Resume each stopped trip individually before running pending jobs.");
    s.markAsFinished();
  }

  private static void console(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_console","Running a mining control station");
    base(s,13);
    var console=new BlockPos(2,1,6);
    s.world().showSection(u.select().fromTo(1,1,1,8,4,5),Direction.DOWN);
    fit(s,u);
    s.world().showSection(u.select().position(console),Direction.DOWN);
    click(s,console,"");
    tip(s,2,2,6,"Select a loaded XL8. Check production, inspect local ore on Map, or watch its live Camera.");
    tip(s,2,2,6,"In Dispatch, join idle docks and assign a saved route to one or any participating XL8. Confirm the batch to start.");
    tip(s,2,2,6,"Shared mode waits for unloading and service between jobs. Parallel mode runs non-overlapping cuts together.");
    tip(s,2,2,6,"Open Wiring and choose Link XL8. Set the rear input to Start, Stop, Recall or Resume.");
    s.world().showSection(u.select().position(3,1,6),Direction.DOWN);
    tip(s,3,2,6,"Pulse the rear once. Start launches a flat eight-block cut while the operator is online.");
    tip(s,2,2,6,"Choose a front signal for faults, completion or running. Read cargo or progress with a side comparator.");
    tip(s,4,2,2,"Place a Create Display Link on the dock or linked station for live readings.");
    s.markAsFinished();
  }

  private static void cutters(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_cutters","Choosing an ore attachment");
    base(s,13);
    s.world().showSection(u.select().layersFrom(1),Direction.DOWN);
    fit(s,u);
    click(s,DOCK,"xl8_vein");
    fit(s,u,"VEIN");
    tip(s,6,2,11,"Vein Miner follows connected ore up to three blocks from an automatic cut. Keep clear of the walls.");
    click(s,DOCK,"xl8_silk");
    tip(s,4,2,2,"Fit Silk Touch to collect intact blocks. Remove it in Build before fitting Fortune or the Crusher.");
    click(s,DOCK,"xl8_fortune");
    tip(s,4,2,2,"Fortune III increases eligible drops. Pair it with the Industrial Crusher to process raw ores.");
    click(s,DOCK,"xl8_crusher");
    fit(s,u,"VEIN","FORTUNE","CRUSHER");
    tip(s,4,2,2,"The Crusher uses Create crushing recipes. Drops with no matching recipe go straight to the vault.");
    s.markAsFinished();
  }

  private static void kits(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_modules","Fitting and removing attachments");
    base(s,13);
    s.world().showSection(u.select().layersFrom(1),Direction.DOWN);
    fit(s,u);
    tip(s,4,2,2,"Craft each upgrade with a Crawler Drive in the center and iron sheets in all four corners.");
    tip(s,4,2,2,"Park the XL8 and let the storage interface disconnect. Right-click the dock with each finished kit.");
    click(s,DOCK,"xl8_cargo");
    fit(s,u,"CARGO");
    tip(s,6,3,6,"Empty the vault before adding or removing the Cargo Extension. It adds 18 slots.");
    click(s,DOCK,"xl8_bit");
    fit(s,u,"BIT");
    tip(s,6,2,11,"The Heavy Cutter doubles cutting work per tick. Travel speed and drops stay the same.");
    click(s,DOCK,"xl8_reel");
    fit(s,u,"REEL");
    tip(s,6,3,2,"The Extended Reel raises range from 48 to 64 m. Click a fitted kit in M → Build to remove it.");
    s.markAsFinished();
  }

  private static void lining(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_lining","Installing track and lit supports");
    base(s,9);
    s.scaleSceneView(.51f);
    tip(s,4,1,4,"Fit the Track Layer and Support Arms on a parked XL8. Choose M → Build, Track on and Frame 4.");
    tip(s,4,1,3,"Feed track, Metal Girders and glowstone into the dock by hand or from a chest above.");
    for (int z=7;z>0;z--) {
      s.world().showSection(u.select().position(4,1,z),Direction.DOWN);
      s.idle(6);
    }
    tip(s,4.5,1.2,5,"The XL8 lays track on the final withdrawal. Supply narrow gauge with Steam ’n’ Rails or Create track otherwise.");
    for (int x : new int[]{1,7})
      s.world().showSection(u.select().fromTo(x,1,4,x,5,4),Direction.DOWN);
    s.idle(15);
    s.world().showSection(u.select().fromTo(1,6,4,7,6,4),Direction.DOWN);
    tip(s,4.5,6.5,4,"Choose a frame every 4, 8 or 16 blocks. If work pauses, check the missing stock and refill the dock.");
    s.markAsFinished();
  }

  private static void plan(SceneBuilder s, SceneBuildingUtil u) {
    s.title("xl8_patterns","Planning an automatic excavation");
    base(s,9);
    s.world().showSection(u.select().layersFrom(1),Direction.DOWN);
    tip(s,4,2,4,"Park and open M → Routes → Patterns. Pick Strip for parallel runs, Pillars for a grid or Quarry for layers.");
    for (int x : new int[]{2,6}) {
      for (int i=1;i<=7;i++) {
        int z = x==2 ? i : 8-i;
        s.world().setBlock(new BlockPos(x,1,z),Blocks.AIR.defaultBlockState(),false);
        s.idle(4);
      }
      if (x==2) {
        tip(s,2,1,5,"Strip joins the runs with a crosscut. Check the shaded area for water, buildings and other hazards.");
        for (int i=3;i<=5;i++) {
          s.world().setBlock(new BlockPos(i,1,7),Blocks.AIR.defaultBlockState(),false);
          s.idle(4);
        }
      }
    }
    tip(s,4,1,4,"More patterns offers a spiral, branches, stairs, an open pit, ore following and a twin rail corridor.");
    tip(s,4,1,4,"Map lets you drag a cut from the dock. Select Guard and drag over a building to protect every level.");
    tip(s,6,1,4,"Choose lining under Finish. Check Stock and load supplies and relays before confirming Start route.");
    tip(s,2,1,5,"In Jobs, add your routes in order and confirm Run queue. Connect a cargo output so the next job can start.");
    tip(s,4,2,3,"Monitor the active pass in the remote. Keep the route loaded and stay clear of the cutting head.");
    s.markAsFinished();
  }

  private static void survey(SceneBuilder s, SceneBuildingUtil u) {
    s.title("mine_survey","Restoring a mine and extending rails");
    base(s,9);
    s.world().showSection(u.select().position(2,1,6),Direction.DOWN);
    click(s,new BlockPos(2,1,6),"");
    tip(s,2.5,2,6.5,"At a sealed mine, use the Restoration bench by the entrance. Pay in batches to unlock lifts, station, rails and trains.");
    s.world().hideSection(u.select().position(2,1,6),Direction.UP);
    s.world().showSection(u.select().position(2,1,2),Direction.DOWN);
    s.world().showSection(u.select().fromTo(4,1,1,4,1,3),Direction.DOWN);
    click(s,new BlockPos(2,1,2),"");
    tip(s,2,1.5,2,"Open the Mine Survey Bench. Drag to pan, scroll to zoom and select an existing rail end.");
    s.overlay().showOutline(PonderPalette.GREEN,new Object(),u.select().position(4,1,3),90);
    tip(s,4.5,1,3.5,"Clear the tunnel first. Choose direction, length and grade, or open Plan for multiple sections.");
    for (int z=4;z<=7;z++) {
      s.world().showSection(u.select().position(4,1,z),Direction.DOWN);
      s.idle(8);
    }
    tip(s,4,1,6,"Check the materials and build. Use Traffic for trains and signals, or hold a paired remote to plan XL8 routes.");
    s.markAsFinished();
  }

  private static void elevator(SceneBuilder s, SceneBuildingUtil u) {
    s.title("girder_lift","Building a Girder Drive elevator");
    base(s,9);
    s.scaleSceneView(.48f);
    s.world().showSection(u.select().fromTo(1,1,3,1,7,3),Direction.DOWN);
    var car=s.world().showIndependentSection(u.select().position(2,1,3),Direction.WEST);
    tip(s,2,1.5,3,"Place the drive against a continuous vertical line of Create Metal Girders. Extend the guide past every stop.");
    s.world().showSectionAndMerge(u.select().fromTo(2,1,2,6,2,4).substract(u.select().position(2,1,3)),Direction.DOWN,car);
    tip(s,4,1,4,"Super Glue the deck, drive and Contraption Controls together. Keep the guide and landings outside the glue.");
    s.world().showSection(u.select().fromTo(2,1,5,6,6,5),Direction.DOWN);
    s.overlay().showOutline(PonderPalette.GREEN,new Object(),u.select().fromTo(4,1,4,4,1,5),95);
    tip(s,4.5,1.5,4.5,"Fit one horizontal Redstone Contact on the car. Face it with a fixed contact at each floor in the same column.");
    click(s,new BlockPos(2,1,3),"");
    tip(s,2,1.5,3,"Right-click the drive to assemble. Scroll over the Contraption Controls to select a floor and click to travel.");
    s.world().moveSection(car,new Vec3(0,5,0),50);
    s.idle(60);
    s.markAsFinished();
  }

  private static void barriers(SceneBuilder s, SceneBuildingUtil u) {
    s.title("landing_barriers","Guarding a lift entrance");
    base(s,9);
    s.scaleSceneView(.48f);
    s.rotateCameraY(165);
    s.world().showSection(u.select().fromTo(1,1,3,1,7,3),Direction.DOWN);
    s.world().showSection(u.select().fromTo(2,1,5,6,6,5),Direction.DOWN);
    var car=s.world().showIndependentSection(u.select().fromTo(2,1,2,6,2,4),Direction.DOWN);
    s.idle(40);
    s.world().showSection(u.select().fromTo(2,1,6,6,1,6),Direction.DOWN);
    tip(s,4.5,1.5,6.5,"The yellow floor marks the drop. For a moving gate, replace a row with Elevator Barriers.");
    tip(s,4.5,1.5,6.5,"Face the shaft. Place five barriers across the floor behind the fixed contact. Leave the space above clear.");
    tip(s,5.5,2,5.5,"Put a stone button on the floor one block right of the contact. The panels rise when the car leaves.");
    s.world().moveSection(car,new Vec3(0,5,0),45);
    s.world().showSection(u.select().fromTo(2,2,6,6,2,6),Direction.UP);
    s.idle(50);
    click(s,new BlockPos(4,2,6),"");
    tip(s,4.5,2.5,6.5,"Right-click a raised panel to call the lift. It retracts once the car docks.");
    s.world().moveSection(car,new Vec3(0,-5,0),45);
    s.idle(45);
    s.world().hideSection(u.select().fromTo(2,2,6,6,2,6),Direction.DOWN);
    tip(s,3,1.5,6,"For a downward barrier, mount it under a block. Align ceiling and floor rows two to six blocks apart.");
    s.markAsFinished();
  }
}
