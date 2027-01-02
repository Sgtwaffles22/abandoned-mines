package terramines;

import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Cargo stays in the saved car until a receiving vault actually accepts it. */
public final class FreightLift extends Entity {
  private static final DeferredRegister<EntityType<?>> TYPES =
      DeferredRegister.create(Registries.ENTITY_TYPE, "terra_mines");
  public static final Supplier<EntityType<FreightLift>> TYPE =
      TYPES.register(
          "freight_lift",
          () ->
              EntityType.Builder.<FreightLift>of(FreightLift::new, MobCategory.MISC)
                  .sized(2.94f, 4.93f)
                  .fireImmune()
                  .noSummon()
                  .clientTrackingRange(6)
                  .updateInterval(1)
                  .build("terra_mines:freight_lift"));

  static void register(IEventBus bus) {
    LegacyData.register(TYPES,bus);
    NeoForge.EVENT_BUS.addListener(FreightLift::click);
  }

  private static final EntityDataAccessor<Boolean> GUIDED =
      SynchedEntityData.defineId(FreightLift.class, EntityDataSerializers.BOOLEAN);
  private static final EntityDataAccessor<Boolean> BLOCKS =
      SynchedEntityData.defineId(FreightLift.class, EntityDataSerializers.BOOLEAN);

  private static final EntityDataAccessor<Boolean> GANTRY =
      SynchedEntityData.defineId(FreightLift.class, EntityDataSerializers.BOOLEAN);

  private boolean wide;
  int radius() { return wide ? 2 : 1; }

  public boolean gantry() { return entityData.get(GANTRY); }

  public boolean guided() { return entityData.get(GUIDED); }
  public boolean parkedBlocks() { return entityData.get(BLOCKS); }

  private static final EntityDataAccessor<Integer> TURN =
      SynchedEntityData.defineId(FreightLift.class, EntityDataSerializers.INT);
  private static final EntityDataAccessor<Integer> LOAD =
      SynchedEntityData.defineId(FreightLift.class, EntityDataSerializers.INT);
  private static final EntityDataAccessor<Integer> TOP =
      SynchedEntityData.defineId(FreightLift.class, EntityDataSerializers.INT);
  // Keep optional Create linkage off the vanilla class path. Each of the three
  // vault blocks on the deck mounts with Create's configured inventory size.
  private static final class Vaults {
    // Read each physical segment directly, never the merged capability (which
    // would count the same connected vault three times).
    static IItemHandlerModifiable parked(ServerLevel l, FreightLift car) {
      var parts = new IItemHandlerModifiable[3];
      for (int x = -1; x <= 1; x++) {
        var pos = car.blockPosition().offset(new BlockPos(x, 1, 0).rotate(Rotation.values()[car.turn()]));
        if (!(l.getBlockEntity(pos) instanceof com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity v))
          return null;
        parts[x + 1] = v.getInventoryOfBlock();
      }
      return new net.neoforged.neoforge.items.wrapper.CombinedInvWrapper(parts);
    }

    static IItemHandlerModifiable mount() {
      var state = MineEquipment.part("item_vault", "axis", "x");
      var block = (EntityBlock) state.getBlock();
      var parts = new IItemHandlerModifiable[3];
      for (int i = 0; i < parts.length; i++) {
        var vault = (com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity)
            block.newBlockEntity(new BlockPos(i, 0, 0), state);
        parts[i] = com.simibubi.create.content.logistics.vault.ItemVaultMountedStorage.fromVault(vault);
      }
      return new net.neoforged.neoforge.items.wrapper.CombinedInvWrapper(parts);
    }
  }

  private IItemHandlerModifiable cargo;
  private int capacity;

  private void mountStorage() {
    cargo = guided() && MineEquipment.AVAILABLE && !level().isClientSide ? Vaults.mount() : new ItemStackHandler(9);
    capacity = cargo.getSlots();
  }
  private int bottom, side, bin, dwell, nextSource, railZ;
  private Integer obstruction;
  private boolean trainPlaced;
  // Existing saves still discharge through their original rear spouts.
  private boolean platform;
  private boolean reportedFailure;
  private boolean rising;
  private double clientY;
  private int steps;

  private FreightLift(EntityType<? extends FreightLift> type, Level l) {
    super(type, l);
    cargo = new ItemStackHandler(9);
    capacity = 9;
    noPhysics = true;
    setInvulnerable(true);
  }

  @Override
  protected void defineSynchedData(SynchedEntityData.Builder b) {
    b.define(GANTRY, false);
    b.define(GUIDED, false);
    b.define(BLOCKS, false);
    b.define(TURN, 0);
    b.define(LOAD, 0);
    b.define(TOP, 0);
  }

  public int turn() {
    return entityData.get(TURN);
  }

  public int load() {
    return entityData.get(LOAD);
  }

  public int top() {
    return entityData.get(TOP);
  }

  @Override
  public boolean canBeCollidedWith() {
    return !guided();
  }

  @Override
  public boolean isPickable() {
    return !gantry() && !parkedBlocks();
  }

  @Override
  protected boolean canAddPassenger(Entity passenger) {
    return false;
  }

  @Override
  public InteractionResult interact(
      net.minecraft.world.entity.player.Player p, InteractionHand hand) {
    if (p instanceof ServerPlayer sp) report(sp);
    return InteractionResult.SUCCESS;
  }

  public void park(MineWorks.Site s) {
    wide = MineEquipment.AVAILABLE;
    entityData.set(GUIDED, MineEquipment.AVAILABLE);
    entityData.set(BLOCKS, MineEquipment.AVAILABLE);
    platform = true;
    side = s.freightSide();
    railZ = s.kind() == MineWorks.Kind.COPPER ? 5 : 7;
    bottom = s.bottom();
    entityData.set(TOP, s.top() + 5);
    entityData.set(TURN, s.rotation().ordinal());
    var pos = s.at(20 * side, top(), 0);
    moveTo(pos.getX() + .5, top(), pos.getZ() + .5, 0, 0);
    rising = true;
  }

  private void refresh() {
    int count = 0;
    for (int i = 0; i < cargo.getSlots(); i++) count += cargo.getStackInSlot(i).getCount();
    entityData.set(LOAD, count);
  }

  @Override
  protected void addAdditionalSaveData(CompoundTag tag) {
    tag.putBoolean("WideCar", wide);
    tag.putBoolean("CreateGantry", gantry());
    tag.putBoolean("GirderDrive", guided());
    tag.putBoolean("ParkedBlocks", parkedBlocks());
    tag.putBoolean("Platform", platform);
    tag.putBoolean("Express", trainPlaced);
    tag.putInt("Top", top());
    tag.putInt("Turn", turn());
    tag.putInt("Bottom", bottom);
    tag.putInt("RailZ", railZ);
    tag.putInt("Side", side);
    tag.putInt("Bin", bin);
    tag.putBoolean("Up", rising);
    tag.putInt("NextSource", nextSource);
    tag.putInt("Dwell", dwell);
    if (gantry()) {
      tag.putInt("DisplayLoad", load());
      return; // Only Create serializes the actual mounted inventories.
    }
    if (parkedBlocks()) return; // World vaults own their contents while parked.
    // Retain the original flat save format so pre-vault trips resume intact.
    var saved = new ItemStackHandler(cargo.getSlots());
    for (int i = 0; i < cargo.getSlots(); i++) saved.setStackInSlot(i, cargo.getStackInSlot(i));
    tag.put("Cargo", saved.serializeNBT(registryAccess()));
  }

  @Override
  protected void readAdditionalSaveData(CompoundTag tag) {
    wide = tag.getBoolean("WideCar");
    entityData.set(GANTRY, tag.getBoolean("CreateGantry"));
    entityData.set(GUIDED, tag.getBoolean("GirderDrive"));
    entityData.set(BLOCKS, tag.getBoolean("ParkedBlocks"));
    platform = tag.getBoolean("Platform");
    trainPlaced = tag.getBoolean("Express");
    entityData.set(TOP, tag.getInt("Top"));
    entityData.set(TURN, tag.getInt("Turn") & 3);
    bottom = tag.getInt("Bottom");
    side = tag.getInt("Side");
    bin = Math.floorMod(tag.getInt("Bin"), 3);
    railZ = tag.getInt("RailZ");
    nextSource = Math.floorMod(tag.getInt("NextSource"), 3);
    rising = tag.getBoolean("Up");
    dwell = tag.getInt("Dwell");
    if (gantry()) {
      entityData.set(LOAD, tag.getInt("DisplayLoad"));
      return;
    }
    if (parkedBlocks()) return;
    var saved = new ItemStackHandler();
    saved.deserializeNBT(registryAccess(), tag.getCompound("Cargo"));
    mountStorage();
    // Drain excess slots if the player reduced vault capacity between sessions.
    if (saved.getSlots() > capacity)
      cargo = new net.neoforged.neoforge.items.wrapper.CombinedInvWrapper(
          cargo, new ItemStackHandler(saved.getSlots() - capacity));
    for (int i = 0; i < saved.getSlots(); i++) cargo.setStackInSlot(i, saved.getStackInSlot(i));
    refresh();
  }

  private BlockPos at(int x, int y, int z) {
    return new BlockPos(x - side * 20, y, z)
        .rotate(Rotation.values()[turn()])
        .offset(getBlockX(), 0, getBlockZ());
  }

  private static IItemHandler inventory(ServerLevel l, BlockPos pos, Direction face) {
    if (!l.hasChunkAt(pos)) return null;
    return l.getCapability(Capabilities.ItemHandler.BLOCK, pos, face);
  }

  private static boolean vault(ServerLevel l, BlockPos pos) {
    return l.hasChunkAt(pos)
        && BuiltInRegistries.BLOCK
            .getKey(l.getBlockState(pos).getBlock())
            .toString()
            .equals("create:item_vault");
  }

  private static IItemHandler core(ServerLevel l, BlockPos pos) {
    if (!l.hasChunkAt(pos) || !(vault(l, pos) || l.getBlockState(pos).is(Blocks.BARREL)))
      return null;
    return inventory(l, pos, Direction.UP);
  }

  // The hand feed is always available. Only pull from the two purpose-built
  // unloading vaults, never from the loading bay or an adjacent player's chest.
  private boolean intake(ServerLevel l, boolean simulate) {
    for (int k = 0; k < 3; k++) {
      int start = (nextSource + k) % 3;
      var pos = start == 0 ? at(16 * side, bottom + 1, 3) : at(-6 * start, bottom, railZ);
      var inv = start == 0 ? core(l, pos) : vault(l, pos) ? inventory(l, pos, Direction.UP) : null;
      if (inv == null) continue;
      for (int i = 0; i < inv.getSlots(); i++) {
        if (inv.getStackInSlot(i).isEmpty()) continue;
        if (simulate) {
          if (!inv.extractItem(i, 64, true).isEmpty()) return true;
          continue;
        }
        for (int j = 0; j < capacity; j++) {
          if (!cargo.getStackInSlot(j).isEmpty()) continue;
          var stack = inv.extractItem(i, 64, false);
          if (stack.isEmpty()) break;
          cargo.setStackInSlot(j, stack);
          break;
        }
      }
    }
    if (!simulate) {
      nextSource = (nextSource + 1) % 3;
      refresh();
    }
    return load() > 0;
  }

  private void unload(ServerLevel l) {
    for (int i = 0; i < cargo.getSlots(); i++) {
      var stack = cargo.getStackInSlot(i);
      if (stack.isEmpty()) continue;
      for (int j = 0; j < (platform ? 3 : 9); j++) {
        int lane = (bin + j) % 3;
        var target =
            core(
                l,
                platform
                    ? at(side * (-8 + 6 * lane), top() - (MineEquipment.AVAILABLE ? 0 : 3), 11)
                    : at(side * (10 + 3 * lane), top() + 1 + j / 3, -3));
        if (target == null) continue;
        var rest = ItemHandlerHelper.insertItemStacked(target, stack.copy(), false);
        cargo.setStackInSlot(i, rest);
        stack = rest;
        if (stack.isEmpty()) {
          bin = (lane + 1) % 3;
          break;
        }
      }
    }
    refresh();
  }

  // Output is opt-in. With nothing connected the inventory stays in the bin.
  private static boolean discharge(ServerLevel l, BlockPos spout, ServerPlayer player) {
    var target =
        player == null
            ? inventory(l, spout.below(), Direction.UP)
            : new net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper(player.getInventory());
    if (target == null) return false;
    for (int y = 3; y <= 5; y++) {
      var src = core(l, spout.above(y));
      if (src == null) continue;
      for (int slot = 0; slot < src.getSlots(); slot++) {
        if (src.getStackInSlot(slot).isEmpty()) continue;
        var offer = src.extractItem(slot, 64, true);
        if (offer.isEmpty()) continue;
        int n =
            offer.getCount()
                - ItemHandlerHelper.insertItemStacked(target, offer.copy(), true).getCount();
        if (n == 0) continue;
        var taken = src.extractItem(slot, n, false);
        var rest = ItemHandlerHelper.insertItemStacked(target, taken, false);
        if (!rest.isEmpty()) {
          var returned = src.insertItem(slot, rest, false);
          if (!returned.isEmpty())
            Containers.dropItemStack(
                l, spout.getX() + .5, spout.getY() - .25, spout.getZ() + .5, returned);
        }
        return true;
      }
    }
    return false;
  }

  private Rotation rotation() { return Rotation.values()[turn()]; }

  private boolean guidePath(ServerLevel l, double next) {
    int low = (int)Math.floor(Math.min(getY(), next)) + 4;
    int high = (int)Math.ceil(Math.max(getY(), next)) + 4;
    for (int h = low; h <= high; h++)
      if (!GirderDrive.supported(l, blockPosition(), rotation(), h, radius())) {
        obstruction = h;
        return false;
      }
    return true;
  }

  private boolean connect(ServerLevel l) {
    if (!MineEquipment.AVAILABLE || GirderDrive.missing(l, blockPosition(), rotation(), true, radius()) != null)
      return false;
    var connected = Vaults.parked(l, this);
    if (connected == null) return false;
    cargo = connected;
    capacity = cargo.getSlots();
    refresh();
    return true;
  }

  private boolean depart(ServerLevel l) {
    if (!connect(l) || !guidePath(l, getY())) return false;
    String error = GirderMotion.dispatch(this, rotation(), rising ? top() : bottom);
    if (error != null) {
      assemblyError = error;
      return false;
    }
    assemblyError = null;
    cargo = null;
    entityData.set(GANTRY, true);
    entityData.set(BLOCKS, false);
    return true;
  }

  private String assemblyError;

  void followGantry(double floor) {
    setPos(getX(), floor, getZ());
    obstruction = null;
  }

  void blocked(int y) { obstruction = y; }

  void parkGantry(int floor) {
    followGantry(floor);
    entityData.set(BLOCKS, true);
    entityData.set(GANTRY, false);
    dwell = 30;
    level().playSound(null, blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, .7f, 1.15f);
  }

  private boolean dock(ServerLevel l) {
    if (!MineEquipment.AVAILABLE || !guidePath(l, getY()) || !GirderDrive.empty(l, blockPosition(), rotation(), true))
      return false;
    // If a config change shrank the vaults, keep excess cargo mounted until
    // the car can discharge it at the top.
    for (int i = capacity; i < cargo.getSlots(); i++)
      if (!cargo.getStackInSlot(i).isEmpty()) return false;
    GirderDrive.blocks(l, blockPosition(), rotation(), true, true);
    var physical = Vaults.parked(l, this);
    if (physical == null || physical.getSlots() != capacity) {
      GirderDrive.blocks(l, blockPosition(), rotation(), true, false);
      return false;
    }
    for (int i = 0; i < capacity; i++) physical.setStackInSlot(i, cargo.getStackInSlot(i));
    cargo = physical;
    entityData.set(BLOCKS, true);
    refresh();
    return true;
  }

  private boolean stopped(ServerLevel l) {
    var brake = at(15 * side, bottom + 1, 3);
    if (!l.hasChunkAt(brake)) return true;
    var state = l.getBlockState(brake);
    if (state.is(Blocks.LEVER)) return state.getValue(LeverBlock.POWERED);
    var lever = MineEquipment.part("analog_lever");
    return lever == null || !state.is(lever.getBlock()) || l.getBlockEntity(brake) == null
        || state.getSignal(l, brake, Direction.UP) > 0;
  }

  void report(ServerPlayer p) {
    String state =
        getY() == top()
            ? (load() > 0 ? "Waiting for bin space" : "Ready at surface")
            : getY() == bottom ? "Loading" : rising ? "Ascending" : "Descending";
    if (obstruction != null) state = "Check shaft and girders at Y " + obstruction;
    if (parkedBlocks() && !connect(p.serverLevel())) state = "Check car, drives and vaults";
    if (assemblyError != null) state = assemblyError;
    if (stopped(p.serverLevel())) state += " • Brake on";
    p.displayClientMessage(
        Component.literal(
            "Ore hoist • " + state + " • Y " + getBlockY() + " • " + load() + " items"),
        true);
  }

  private static void click(PlayerInteractEvent.RightClickBlock e) {
    if (e.getHand() != InteractionHand.MAIN_HAND) return;
    var pos = e.getPos();
    var block = e.getLevel().getBlockState(pos);
    // Vaults have no chest GUI. Offer the held stack to this one intake only,
    // leaving sneak-use available for attaching funnels and other equipment.
    if (!e.getItemStack().isEmpty()) {
      if (!(e.getEntity() instanceof ServerPlayer p) || p.isShiftKeyDown() || p.isSpectator()
          || !p.mayBuild() || !p.canInteractWithBlock(pos, 1) || !p.serverLevel().mayInteract(p, pos)
          || !vault(p.serverLevel(), pos)) return;
      var l = p.serverLevel();
      var site = MineWorks.at(l, pos);
      if (site == null || !pos.equals(site.at(16 * site.freightSide(), site.bottom() + 1, 3))) return;
      var input = inventory(l, pos, Direction.UP);
      if (input == null) return;
      var held = e.getItemStack();
      var rest = ItemHandlerHelper.insertItemStacked(input, held.copy(), false);
      int accepted = held.getCount() - rest.getCount();
      if (!p.isCreative()) held.shrink(accepted);
      p.displayClientMessage(Component.literal(accepted == 0 ? "Input vault full" : "Ore hoist • Deposited " + accepted), true);
      e.setCancellationResult(InteractionResult.SUCCESS);
      e.setCanceled(true);
      return;
    }
    boolean outlet = block.is(FoundryPart.DISCHARGE_SPOUT.state(Direction.SOUTH).getBlock());
    if (!outlet
        && !block.is(MineEquipment.stock("brass_casing", Blocks.WAXED_CHISELED_COPPER).getBlock())
        && !block.is(FoundryPart.CROSS_PLATE.state(Direction.SOUTH).getBlock())) return;
    if (!(e.getEntity() instanceof ServerPlayer p)
        || p.isSpectator()
        || !p.mayBuild()
        || !p.serverLevel().mayInteract(p, pos)) return;
    var l = p.serverLevel();
    var s = MineWorks.at(l, pos);
    if (s == null) return;
    var local = s.local(pos);
    int x = local.getX() * s.freightSide();
    if (!outlet
        && x == 16
        && local.getY() == s.top() + 1
        && local.getZ() == 11
        && MineEquipment.AVAILABLE) {
      p.displayClientMessage(Component.literal(SurfaceTrain.click(p, s)), true);
    } else if (outlet) {
      if (local.getZ() != -3 || local.getY() != s.top() + 3 || (x != 10 && x != 13 && x != 16))
        return;
      if (!discharge(l, pos, p))
        p.displayClientMessage(Component.literal("Bin empty or inventory full"), true);
    } else {
      if (!(x == 17 && local.getZ() == 3 && local.getY() == s.bottom() + 1)
          && !(x == 18 && local.getZ() == 4 && local.getY() == s.top() + 1)) return;
      var center = s.at(20 * s.freightSide(), s.bottom(), 0);
      var cars =
          l.getEntitiesOfClass(
              FreightLift.class,
              new AABB(center).expandTowards(0, s.top() + 12 - s.bottom(), 0).inflate(1));
      if (!cars.isEmpty()) cars.getFirst().report(p);
      else p.displayClientMessage(Component.literal("Ore hoist offline"), true);
    }
    e.setCancellationResult(InteractionResult.SUCCESS);
    e.setCanceled(true);
  }

  @Override
  public void lerpTo(double x, double y, double z, float yaw, float pitch, int ticks) {
    if (Math.abs(y - getY()) > 6) {
      setPos(x, y, z);
      steps = 0;
    } else {
      clientY = y;
      steps = 2;
    }
  }

  // A late cave feature or a player block can obstruct either end of the car.
  // Sweep every newly entered row even at cruise speed, then wait for clearance.
  private boolean clear(ServerLevel level, double next) {
    int low = (int) Math.floor(rising ? getY() + 4.93 : next);
    int high = (int) Math.floor(rising ? next + 4.93 : getY());
    for (int y = low; y <= high; y++)
      for (int x = -1; x <= 1; x++)
        for (int z = -1; z <= 1; z++) {
          var pos = new BlockPos(getBlockX() + x, y, getBlockZ() + z);
          var state = level.getBlockState(pos);
          if (!state.isAir() && (guided() || !state.getCollisionShape(level, pos).isEmpty())) {
            obstruction = y;
            return false;
          }
        }
    obstruction = null;
    return true;
  }

  @Override
  public void tick() {
    super.tick();
    if (level().isClientSide) {
      if (steps > 0) setPos(getX(), getY() + (clientY - getY()) / steps--, getZ());
      return;
    }
    if (Math.abs(side) != 1 || bottom >= top()) return;
    var l = (ServerLevel) level();
    if (!trainPlaced && MineEquipment.AVAILABLE && tickCount % 60 == 1) {
      var driver = l.getNearestPlayer(getX(), top() - 5, getZ(), 64, false);
      var post = at(side * 17, top() - 4, 11);
      if (driver != null
          && !driver.isSpectator()
          && l.hasChunkAt(post)
          && l.getBlockEntity(post) != null) {
        var s = MineWorks.at(l, post);
        try {
          if (s != null && post.equals(SurfaceTrain.station(s)))
            trainPlaced = SurfaceTrain.place(l, s, driver.getUUID());
        } catch (LinkageError | RuntimeException error) {
          if (!reportedFailure)
            com.mojang.logging.LogUtils.getLogger().warn("Ore Express assembly at {}", post, error);
          reportedFailure = true;
        }
      }
    }
    if (!platform && tickCount % 20 == 0) {
      for (int x : new int[] {10, 13, 16}) {
        var pos = at(side * x, top() - 2, -3);
        if (l.hasChunkAt(pos)
            && l.getBlockState(pos)
                .is(FoundryPart.DISCHARGE_SPOUT.state(Direction.SOUTH).getBlock()))
          discharge(l, pos, null);
      }
    }
    if (gantry()) return;
    if (dwell > 0) {
      dwell--;
      return;
    }
    int dest = rising ? top() : bottom;
    if (getY() != dest) {
      double delta = dest - getY();
      double speed =
          Math.min(
              1.5,
              .18 + Math.min(Math.abs(delta), Math.abs(getY() - (rising ? bottom : top()))) * .12);
      double next = getY() + Math.copySign(Math.min(speed, Math.abs(delta)), delta);
      if (guided() && parkedBlocks()) {
        if (!depart(l)) dwell = 19;
        return;
      }
      if (guided() && !guidePath(l, next)) {
        dwell = 19;
        return;
      }
      if (!clear(l, next)) {
        dwell = 19;
        return;
      }
      setPos(getX(), next, getZ());
      if (getY() == dest) {
        l.playSound(null, blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, .7f, 1.15f);
        dwell = 30;
      }
      return;
    }
    if (tickCount % 20 != 0) return;
    if (guided()) {
      if (!parkedBlocks() && !dock(l)) {
        if (rising && load() > 0) unload(l);
        return;
      }
      if (!connect(l)) return;
    }
    if (rising) {
      if (load() > 0) {
        unload(l);
        dwell = 20;
        return;
      }
      if (!stopped(l) && intake(l, true)) rising = false;
    } else if (!stopped(l)) {
      intake(l, false);
      rising = true;
      dwell = 30;
    }
  }
}
