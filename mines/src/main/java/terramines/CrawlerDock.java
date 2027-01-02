package terramines;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class CrawlerDock extends HorizontalKineticBlock implements IBE<CrawlerMotor> {
  private static final String MOD = "terra_mines";
  private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD);
  private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD);
  private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD);
  public static final Supplier<UnloadingDock> UNLOADER=BLOCKS.register("xl8_unloader",UnloadingDock::new);
  public static final Supplier<CrawlerDock> BLOCK = BLOCKS.register("power_dock", CrawlerDock::new);
  public static final Supplier<BlockEntityType<CrawlerMotor>> MOTOR = TYPES.register("power_dock",
      () -> BlockEntityType.Builder.of(CrawlerMotor::new, BLOCK.get()).build(null));
  public static final Supplier<GeologicalStation> GEO=BLOCKS.register("geological_station",GeologicalStation::new);
  public static final Supplier<BlockEntityType<GeologicalStation.Scanner>> SCANNER=TYPES.register("geological_station",
      ()->BlockEntityType.Builder.of(GeologicalStation.Scanner::new,GEO.get()).build(null));
  public static final Supplier<MiningStation> CONTROL=BLOCKS.register("mining_station",MiningStation::new);
  public static final Supplier<BlockEntityType<MiningStation.Console>> CONSOLE=TYPES.register("mining_station",
      ()->BlockEntityType.Builder.of(MiningStation.Console::new,CONTROL.get()).build(null));
  public static final Supplier<CableGuide> HANGER=BLOCKS.register("xl8_hanger",()->new CableGuide(true,false));
  public static final Supplier<CableGuide> POST=BLOCKS.register("xl8_post",()->new CableGuide(false,false));
  public static final Supplier<CableGuide> CORNER=BLOCKS.register("xl8_corner",()->new CableGuide(false,true));
  public static final Supplier<CableGuide> STATION=BLOCKS.register("xl8_station",()->new CableGuide(false,true));
  static final Supplier<BlockEntityType<CableGuide.Anchor>> ANCHOR=TYPES.register("xl8_guide",
      ()->BlockEntityType.Builder.of(CableGuide.Anchor::new,HANGER.get(),POST.get(),CORNER.get(),STATION.get()).build(null));
  public static final Supplier<Item> DRIVE = ITEMS.register("crawler_drive", () -> new Item(new Item.Properties()));
  public static final Supplier<Item> KIT = ITEMS.register("xl8", () -> new Item(new Item.Properties().stacksTo(1)));
  public static final Supplier<Item> RELAY = ITEMS.register("xl8_relay", () -> new Item(new Item.Properties()));
  public static final Supplier<Item> BATTERY = ITEMS.register("xl8_battery", CrawlerBattery::new);
  public static final Supplier<Item> REMOTE = ITEMS.register("crawler_remote", CrawlerRemote::new);

  static void register(IEventBus bus,net.neoforged.fml.ModContainer container) {
    CrawlerService.register(ITEMS,container);
    CrawlerSound.register(bus);
    CrawlerDisplay.register(bus);
    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ProductionLedger::tick);
    ITEMS.register("geological_station",()->new BlockItem(GEO.get(),new Item.Properties()));
    ITEMS.register("mining_station",()->new BlockItem(CONTROL.get(),new Item.Properties()));
    CrawlerRack.register(ITEMS);
    ITEMS.register("xl8_unloader",()->new BlockItem(UNLOADER.get(),new Item.Properties()));
    ITEMS.register("power_dock", () -> new BlockItem(BLOCK.get(), new Item.Properties()));
    LegacyData.register(BLOCKS,bus);
    LegacyData.register(ITEMS,bus);
    LegacyData.register(TYPES,bus);
    bus.addListener((RegisterCapabilitiesEvent e) ->
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MOTOR.get(), (be, side) -> side==Direction.UP?be.service().port:be.output));
  }

  static void items(CreativeModeTab.Output out) {
    out.accept(BLOCK.get());
    out.accept(UNLOADER.get());
    out.accept(CONTROL.get());
    out.accept(GEO.get());
    out.accept(DRIVE.get());
    out.accept(KIT.get());
    out.accept(REMOTE.get());
    out.accept(BATTERY.get());
    out.accept(RELAY.get());
    for(var p:CrawlerService.Part.values()) out.accept(p.item());
    for (var m:CrawlerRack.Module.values()) out.accept(m.item());
  }

  private CrawlerDock() {
    super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion()
        .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
  }

  @Override protected boolean hasAnalogOutputSignal(BlockState s) { return true; }
  @Override protected int getAnalogOutputSignal(BlockState s,Level l,BlockPos pos) {
    return l.getBlockEntity(pos) instanceof CrawlerMotor m?m.cargoSignal():0;
  }

  public Class<CrawlerMotor> getBlockEntityClass() { return CrawlerMotor.class; }
  public BlockEntityType<CrawlerMotor> getBlockEntityType() { return MOTOR.get(); }
  public Direction.Axis getRotationAxis(BlockState s) { return s.getValue(HORIZONTAL_FACING).getClockWise().getAxis(); }
  public boolean hasShaftTowards(LevelReader l, BlockPos at, BlockState s, Direction side) {
    return side == s.getValue(HORIZONTAL_FACING).getClockWise();
  }
  public BlockState getStateForPlacement(BlockPlaceContext context) {
    return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection());
  }

  @Override public InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
    if (context.getLevel().getBlockEntity(context.getClickedPos()) instanceof CrawlerMotor motor
        && motor.phase() != CrawlerMotor.Phase.EMPTY) return InteractionResult.FAIL;
    return super.onWrenched(state,context);
  }

  @Override
  protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos,
      Player p, InteractionHand hand, BlockHitResult hit) {
    boolean fill=stack.is(Items.COBBLESTONE) && l.getBlockEntity(pos) instanceof CrawlerMotor m
        && m.plan().prep() && m.paused();
    boolean service=CrawlerService.accepts(stack);
    boolean part=CrawlerRack.module(stack)!=null || CrawlerRack.supply(stack)!=null
        && l.getBlockEntity(pos) instanceof CrawlerMotor dock && dock.phase()!=CrawlerMotor.Phase.EMPTY;
    if (!stack.is(BATTERY.get()) && !service && !part && !fill && !stack.is(KIT.get()) && !stack.is(REMOTE.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    if (p instanceof ServerPlayer player && l.getBlockEntity(pos) instanceof CrawlerMotor be
        && p.mayBuild() && !p.isSpectator() && l.mayInteract(p, pos)) {
      String msg = stack.is(BATTERY.get()) ? be.insertBattery(player,stack) : service ? be.service().use(player,stack) : part ? be.loadPart(player,stack) : fill ? be.supply(player,stack) : stack.is(KIT.get()) ? be.install(player, stack) : CrawlerRemote.bind(player, stack, be);
      p.displayClientMessage(Component.literal(msg), false);
    }
    return ItemInteractionResult.sidedSuccess(l.isClientSide);
  }

  @Override
  protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
    if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
    if (p instanceof ServerPlayer player && l.getBlockEntity(pos) instanceof CrawlerMotor be
        && !p.isSpectator() && l.mayInteract(p, pos))
      p.displayClientMessage(Component.literal(be.interact(player)), false);
    return InteractionResult.sidedSuccess(l.isClientSide);
  }

  @Override
  public void onRemove(BlockState old, Level l, BlockPos pos, BlockState next, boolean moved) {
    if (!old.is(next.getBlock()) && !l.isClientSide && l.getBlockEntity(pos) instanceof CrawlerMotor be)
      be.recover();
    super.onRemove(old, l, pos, next, moved);
  }

  // Only loaded machines reserve track. A restored job validates the whole route before moving.
  private static final Set<CrawlerMotor> ACTIVE = Collections.newSetFromMap(new WeakHashMap<>());
  static List<CrawlerMotor> fleet(ServerPlayer p) { return fleet(p,List.of()); }
  static List<CrawlerMotor> fleet(ServerPlayer p,List<UUID> priority) {
    var l=p.serverLevel();
    return ACTIVE.stream().filter(m->!m.isRemoved() && m.getLevel()==l && m.phase()!=CrawlerMotor.Phase.EMPTY
        && SurveyMenu.loaded(l,m.getBlockPos()) && l.getBlockEntity(m.getBlockPos())==m && m.allowed(p))
        .sorted(Comparator.comparing((CrawlerMotor m)->!priority.contains(m.machine()))
            .thenComparingDouble(m->m.getBlockPos().distToCenterSqr(p.position()))).limit(64).toList();
  }
  static void reserve(CrawlerMotor motor, boolean active) {
    if (active) ACTIVE.add(motor);
    else ACTIVE.remove(motor);
  }
  static boolean busy(ServerLevel l, Collection<BlockPos> points) {
    return busy(l,points,null);
  }
  static boolean busy(ServerLevel l, Collection<BlockPos> points, CrawlerMotor self) {
    for (var motor : ACTIVE)
      if (motor != self && !motor.isRemoved() && motor.getLevel() == l && !Collections.disjoint(motor.reserved(), points)) return true;
    return false;
  }
}
