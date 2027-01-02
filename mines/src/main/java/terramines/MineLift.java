package terramines;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** One server-authoritative cage per shaft. Every landing lies in the same chunk. */
public final class MineLift extends Entity {
  private static final DeferredRegister<EntityType<?>> ENTITIES =
      DeferredRegister.create(Registries.ENTITY_TYPE, "terra_mines");
  public static final Supplier<EntityType<MineLift>> TYPE =
      ENTITIES.register(
          "mine_lift",
          () ->
              EntityType.Builder.<MineLift>of(MineLift::new, MobCategory.MISC)
                  .sized(2.8f, 2.9f)
                  .passengerAttachments(.8f)
                  .fireImmune()
                  .noSummon()
                  .clientTrackingRange(6)
                  .updateInterval(1)
                  .build("terra_mines:mine_lift"));
  private static final EntityDataAccessor<Boolean> GUIDED =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.BOOLEAN);
  private static final EntityDataAccessor<Boolean> BLOCKS =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.BOOLEAN);

  private static final EntityDataAccessor<Boolean> GANTRY =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.BOOLEAN);

  private static final EntityDataAccessor<Boolean> WIDE =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.BOOLEAN);

  int radius() { return entityData.get(WIDE) ? 2 : 1; }

  public boolean gantry() { return entityData.get(GANTRY); }

  public boolean guided() { return entityData.get(GUIDED); }
  public boolean parkedBlocks() { return entityData.get(BLOCKS); }

  private static final EntityDataAccessor<Integer> STYLE =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.INT);

  public static final String[] NAMES = {
    "Surface", "Maintenance", "Supply depot", "Cave-in", "Mine"
  };
  private static final Block[] LIGHTS = {
    Blocks.WAXED_COPPER_BULB,
    Blocks.WAXED_EXPOSED_COPPER_BULB,
    Blocks.WAXED_WEATHERED_COPPER_BULB,
    Blocks.WAXED_OXIDIZED_COPPER_BULB
  };
  private static final EntityDataAccessor<Integer> TURN =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.INT);
  // Entity IDs are stable for a ride, even when a passenger leaves or a client
  // starts tracking the cage midway through the trip. Never index by seat order.
  private static final EntityDataAccessor<CompoundTag> DECK =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.COMPOUND_TAG);

  private static String key(Entity rider) {
    return Integer.toString(rider.getId());
  }

  private static void offset(CompoundTag deck, Entity rider, double x, double z) {
    var position = new CompoundTag();
    position.putDouble("x", x);
    position.putDouble("z", z);
    deck.put(key(rider), position);
  }

  @Override
  public boolean shouldRiderSit() {
    return false;
  }

  private void walk(ServerPlayer p, CompoundTag deck) {
    double left = p.xxa, ahead = p.zza;
    double yaw = Math.toRadians(p.getYRot());
    if (!Double.isFinite(left + ahead + yaw)) return;
    double speed = 0.17 / Math.max(1, Math.hypot(left, ahead));
    double dx = (left * Math.cos(yaw) - ahead * Math.sin(yaw)) * speed;
    double dz = (ahead * Math.cos(yaw) + left * Math.sin(yaw)) * speed;
    double edge = Math.max(0, 19.0 / 16 - p.getBbWidth() / 2);
    var pos = deck.getCompound(key(p));
    offset(
        deck,
        p,
        Math.clamp(pos.getDouble("x") + dx, -edge, edge),
        Math.clamp(pos.getDouble("z") + dz, -edge, edge));
  }

  private void walkPassengers() {
    CompoundTag next = null;
    for (var rider : getPassengers()) {
      if (!(rider instanceof ServerPlayer p) || (p.xxa == 0 && p.zza == 0)) continue;
      // SynchedEntityData requires a new value to detect and broadcast changes.
      if (next == null) next = entityData.get(DECK).copy();
      walk(p, next);
    }
    if (next != null) entityData.set(DECK, next);
  }

  @Override
  protected void positionRider(Entity rider, Entity.MoveFunction move) {
    if (!hasPassenger(rider)) return;
    var deck = entityData.get(DECK);
    // The passenger packet can precede the offsets. Never default to the center of the cage.
    if (!deck.contains(key(rider))) return;
    var pos = deck.getCompound(key(rider));
    move.accept(rider, getX() + pos.getDouble("x"), getY() + (guided() ? 0 : 3.0 / 16), getZ() + pos.getDouble("z"));
    rider.resetFallDistance();
  }

  private static final EntityDataAccessor<Boolean> MOVING =
      SynchedEntityData.defineId(MineLift.class, EntityDataSerializers.BOOLEAN);

  public boolean moving() {
    return entityData.get(MOVING);
  }

  // Track only players who actually boarded. Create handles position and collision.
  private final Set<UUID> aboard = new HashSet<>();
  private int origin, target;
  // The client interpolates the last movement over two ticks. Keep riders attached until
  // that movement AND their last walking offsets have been broadcast with the gate closed.
  private static final int DOCK_TICKS = 3;
  private int docking, returnHeld;
  private boolean enginePlaced;
  private int tryAt;

  public Rotation rotation() {
    return Rotation.values()[entityData.get(TURN) & 3];
  }

  @Override
  public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
    super.onSyncedDataUpdated(key);
    if ((TURN.equals(key) || GUIDED.equals(key)) && solids != null)
      for (var part : solids) part.follow(getX(), getY(), getZ());
  }

  private double clientY;
  private int lerp;

  private MineLift(EntityType<? extends MineLift> type, Level world) {
    super(type, world);
    noPhysics = true;
    setId(ENTITY_COUNTER.getAndAdd(solids.length + 1) + 1);
    setPos(getX(), getY(), getZ());
  }

  // PartEntity supplies independent solid volumes to both client and server physics.
  // Dimensions in the same 1/16 block units as the renderer.
  private final Solid[] solids = {
    new Solid(this, -24, 0, -24, 24, 3, 24),
    new Solid(this, -24, 42, -24, 24, 46, 24),
    new Solid(this, -24, 3, -24, -19, 42, 24),
    new Solid(this, 19, 3, -24, 24, 42, 24),
    new Solid(this, -19, 3, -24, 19, 42, -19),
    new Solid(this, -19, 3, 19, 19, 42, 24, true)
  };

  private static final class Solid extends net.neoforged.neoforge.entity.PartEntity<MineLift> {
    private final AABB local;
    private final boolean gate;

    Solid(MineLift car, int a, int b, int c, int d, int e, int f) {
      this(car, a, b, c, d, e, f, false);
    }

    Solid(MineLift car, int a, int b, int c, int d, int e, int f, boolean gate) {
      super(car);
      local = new AABB(a / 16., b / 16., c / 16., d / 16., e / 16., f / 16.);
      this.gate = gate;
      noPhysics = true;
    }

    void follow(double x, double y, double z) {
      setPosRaw(x, y, z);
      var box =
          switch (getParent().rotation()) {
            case NONE -> local;
            case CLOCKWISE_90 ->
                new AABB(-local.maxZ, local.minY, local.minX, -local.minZ, local.maxY, local.maxX);
            case CLOCKWISE_180 ->
                new AABB(
                    -local.maxX, local.minY, -local.maxZ, -local.minX, local.maxY, -local.minZ);
            case COUNTERCLOCKWISE_90 ->
                new AABB(local.minZ, local.minY, -local.maxX, local.maxZ, local.maxY, -local.minX);
          };
      if (getParent().guided()) {
        double low = local.minY == 0 ? -1 : local.minY > 2 ? 3 : 0;
        double high = local.minY == 0 ? 0 : local.minY > 2 ? 4 : 3;
        box = new AABB(box.minX, low, box.minZ, box.maxX, high, box.maxZ);
      }
      setBoundingBox(box.move(x, y, z));
    }

    @Override
    public boolean canBeCollidedWith() {
      return !getParent().gantry() && !getParent().isRemoved() && !getParent().parkedBlocks() && (!gate || getParent().moving());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
  }

  @Override
  public boolean isMultipartEntity() {
    return true;
  }

  @Override
  public net.neoforged.neoforge.entity.PartEntity<?>[] getParts() {
    return solids;
  }

  @Override
  public void setId(int id) {
    super.setId(id);
    if (solids != null) for (int i = 0; i < solids.length; i++) solids[i].setId(id + 1 + i);
  }

  @Override
  public void setPos(double x, double y, double z) {
    super.setPos(x, y, z);
    if (solids != null) for (var part : solids) part.follow(x, y, z);
  }

  @Override
  public boolean isPickable() {
    return !guided();
  }

  @Override
  public InteractionResult interact(
      net.minecraft.world.entity.player.Player player, InteractionHand hand) {
    if (hand != InteractionHand.MAIN_HAND || player.isPassenger() || player.isSpectator())
      return InteractionResult.PASS;
    if (player instanceof ServerPlayer p) {
      if (moving()) tell(p, "Hoist in motion");
      else operate(p, -1);
    }
    return InteractionResult.sidedSuccess(level().isClientSide);
  }

  public static void register(IEventBus bus) {
    LiftMenu.register(bus);
    LegacyData.register(ENTITIES,bus);
    NeoForge.EVENT_BUS.addListener(MineLift::click);
    NeoForge.EVENT_BUS.addListener(MineLift::fall);
  }

  // Create may process several client movement packets before the next server tick.
  // A descending deck can accumulate fall distance between contact reports.
  private static void fall(net.neoforged.neoforge.event.entity.living.LivingFallEvent event) {
    if (!(event.getEntity() instanceof ServerPlayer player) || !MineEquipment.AVAILABLE) return;
    for (var lift : player.level().getEntitiesOfClass(MineLift.class, player.getBoundingBox().inflate(3))) {
      if (lift.gantry() && lift.aboard.contains(player.getUUID()) && lift.nearDeck(player)) {
        player.resetFallDistance();
        event.setCanceled(true);
        return;
      }
    }
  }

  @Override
  protected void defineSynchedData(SynchedEntityData.Builder data) {
    data.define(GANTRY, false);
    data.define(WIDE, false);
    data.define(GUIDED, false);
    data.define(BLOCKS, false);
    data.define(STYLE, 0);
    data.define(MOVING, false);
    data.define(TURN, 0);
    data.define(DECK, new CompoundTag());
  }

  public int style() {
    return entityData.get(STYLE);
  }

  @Override
  protected void addAdditionalSaveData(CompoundTag n) {
    if (gantry()) n.putLongArray("Riders", aboard.stream().flatMapToLong(id ->
        java.util.stream.LongStream.of(id.getMostSignificantBits(), id.getLeastSignificantBits())).toArray());
    n.putBoolean("WideCar", entityData.get(WIDE));
    n.putBoolean("CreateGantry", gantry());
    n.putBoolean("GirderDrive", guided());
    n.putBoolean("ParkedBlocks", parkedBlocks());
    n.putInt("From", origin);
    n.putInt("To", target);
    n.putInt("Style", style());
    n.putInt("Turn", rotation().ordinal());
    n.putBoolean("EnginePlaced", enginePlaced);
    n.putBoolean("Moving", moving());
  }

  @Override
  protected void readAdditionalSaveData(CompoundTag n) {
    aboard.clear();
    long[] riders = n.getLongArray("Riders");
    for (int i = 0; i + 1 < riders.length; i += 2) aboard.add(new UUID(riders[i], riders[i + 1]));
    entityData.set(WIDE, n.getBoolean("WideCar"));
    entityData.set(GANTRY, n.getBoolean("CreateGantry"));
    entityData.set(GUIDED, n.getBoolean("GirderDrive"));
    entityData.set(BLOCKS, n.getBoolean("ParkedBlocks"));
    origin = n.getInt("From");
    target = n.getInt("To");
    entityData.set(STYLE, n.getInt("Style"));
    entityData.set(TURN, n.getInt("Turn") & 3);
    enginePlaced = n.getBoolean("EnginePlaced");
    entityData.set(MOVING, n.contains("Moving") ? n.getBoolean("Moving") : origin != target);
  }

  @Override
  public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
    if (Math.abs(y - getY()) > 5 || Math.abs(x - getX()) > .1 || Math.abs(z - getZ()) > .1) {
      setPos(x, y, z);
      lerp = 0;
    } else {
      clientY = y;
      lerp = 2;
    }
  }

  // The marker pair also distinguishes old copper-bulb panels in saved worlds.
  static final class Panel {
    static final Block CALL = MineEquipment.stock("brass_casing", Blocks.LODESTONE).getBlock();
    static final Block ID = MineEquipment.stock("railway_casing", Blocks.CHISELED_DEEPSLATE).getBlock();
    static final BlockState BELL = MineEquipment.part("desk_bell", "facing", "south");
    static final BlockState[] STATUS = {
      MineEquipment.part("refined_radiance_casing"),
      MineEquipment.part("andesite_casing"),
      MineEquipment.part("copper_casing"),
      MineEquipment.part("industrial_iron_block")
    };
  }

  private static boolean modern(BlockState state) {
    return MineEquipment.AVAILABLE && state.is(Panel.CALL);
  }

  private static boolean pair(BlockState right, BlockState left) {
    return modern(right) && left.is(Panel.ID)
        || right.is(Blocks.LODESTONE) && left.is(Blocks.CHISELED_DEEPSLATE);
  }

  private static BlockState status(boolean create, int damage) {
    if (create) return Panel.STATUS[damage];
    return indicator(damage).defaultBlockState()
        .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, damage == 0);
  }

  public static Block indicator(int damage) {
    return LIGHTS[damage];
  }

  public static BlockPos control(MineWorks.Site s, int y) {
    return s.at(2, y + 1, 3);
  }

  public static boolean panel(BlockGetter l, MineWorks.Site s, int y) {
    return MineEquipment.AVAILABLE && l.getBlockState(s.at(0, y - 1, 3))
        .is(MineEquipment.part("elevator_contact").getBlock())
        || pair(l.getBlockState(control(s, y)), l.getBlockState(s.at(-2, y + 1, 3)));
  }

  public static BlockPos button(MineWorks.Site site, int y) {
    return site.at(2, y + 1, 4);
  }

  private static void click(PlayerInteractEvent.RightClickBlock event) {
    if (event.getHand() != InteractionHand.MAIN_HAND) return;
    var pos = event.getPos();
    var state = event.getLevel().getBlockState(pos);
    if ((event.getItemStack().isEmpty() || event.getItemStack().is(Items.IRON_INGOT))
        && !event.getEntity().isShiftKeyDown() && MineEquipment.AVAILABLE) {
      for (var lift : event.getLevel().getEntitiesOfClass(MineLift.class, new AABB(pos).inflate(2, 4, 2))) {
        var d = pos.subtract(lift.blockPosition());
        if (!lift.parkedBlocks() || Math.abs(d.getX()) > lift.radius() || Math.abs(d.getZ()) > lift.radius()
            || d.getY() < -1 || d.getY() > 3) continue;
        if (event.getEntity() instanceof ServerPlayer p) lift.operate(p, -1);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        return;
      }
    }
    boolean desk = Panel.BELL != null && state.is(Panel.BELL.getBlock());
    boolean button = desk || state.is(Blocks.BAMBOO_BUTTON) || state.is(Blocks.STONE_BUTTON);
    if (!button && !state.is(Blocks.LODESTONE)) return;
    // Never intercept an unrelated Create bell or a player's button.
    boolean marker = false;
    for (var turn : Rotation.values()) {
      var base = pos.subtract(new BlockPos(2, 1, button ? 4 : 3).rotate(turn));
      if ((base.getX() & 15) != 8 || (base.getZ() & 15) != 8) continue;
      var right = event.getLevel().getBlockState(base.offset(new BlockPos(2, 1, 3).rotate(turn)));
      var left = event.getLevel().getBlockState(base.offset(new BlockPos(-2, 1, 3).rotate(turn)));
      if (desk == modern(right) && pair(right, left)) {
        marker = true;
        break;
      }
    }
    if (!marker) return;
    if (event.getEntity() instanceof ServerPlayer p) {
      var l = p.serverLevel();
      if (p.isSpectator()
          || p.isPassenger()
          || !p.mayBuild()
          || !l.mayInteract(p, pos)
          || !p.canInteractWithBlock(pos, 1)) return;
      var site = MineWorks.at(l, pos);
      int h = pos.getY() - 1;
      if (site == null
          || !panel(l, site, h)
          || !Arrays.stream(site.previousLevels()).anyMatch(stop -> stop == h)) return;
      if (button) {
        if (!pos.equals(button(site, h))) return;
        if (desk) state.useWithoutItem(l, p, event.getHitVec());
        else if (!state.getValue(ButtonBlock.POWERED))
          ((ButtonBlock) state.getBlock()).press(state, l, pos, p);
      } else if (!site.legacy() || !pos.equals(control(site, h))) return;
      call(p, site, h);
    }
    event.setCanceled(true);
    event.setCancellationResult(InteractionResult.SUCCESS);
  }

  private static void call(ServerPlayer p, MineWorks.Site s, int h) {
    var l = p.serverLevel();
    var cars =
        l.getEntitiesOfClass(
            MineLift.class,
            new AABB(s.x(), s.bottom() - 1, s.z(), s.x() + 1, s.top() + 3, s.z() + 1));
    if (cars.size() != 1) {
      tell(p, "No available cage in this shaft");
      return;
    }
    var car = cars.getFirst();
    if (car.moving() || car.isVehicle()) {
      tell(p, "Hoist in use");
      return;
    }
    if (car.getBlockY() == h) {
      tell(p, "Lift here • Click the cage to repair or select a floor");
      return;
    }
    // A legacy jammed cage may be below ground. Allow only an empty recovery to the surface.
    boolean create = modern(l.getBlockState(control(s, h)));
    if (!l.getBlockState(control(s, h).below()).is(status(create, 0).getBlock()) && !(s.legacy() && h == s.top())) {
      tell(p, "Repair the cage at the surface first");
      return;
    }
    car.send(p, s, h, false);
  }

  private static void tell(ServerPlayer p, String msg) {
    p.displayClientMessage(Component.literal(msg), true);
  }

  private static void bell(ServerLevel level, BlockPos pos) {
    level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, .8f, .8f);
  }

  public boolean onDeck(net.minecraft.world.entity.player.Player p) {
    double margin = radius() + 3.0 / 16 - p.getBbWidth() / 2;
    return Math.abs(p.getY() - getY() - (guided() ? 0 : 3.0 / 16)) < .08
        && Math.abs(p.getX() - getX()) <= margin + .001
        && Math.abs(p.getZ() - getZ()) <= margin + .001;
  }

  boolean operate(ServerPlayer p, int next) {
    var l = p.serverLevel();
    if (level() != l
        || !isAlive()
        || moving()
        || isVehicle()
        || p.isPassenger()
        || p.isSpectator()
        || !p.canInteractWithEntity(this, 0)
        || !p.mayBuild()) return false;
    var s = MineWorks.at(l, blockPosition());
    if (s == null || s.x() != getBlockX() || s.z() != getBlockZ()) return false;
    int y = getBlockY();
    var pos = control(s, y);
    int[] old = s.previousLevels();
    int[] stops = panel(p.level(),s,old[1]) ? old : s.levels();
    int here = -1;
    for (int i = 0; i < stops.length; i++) if (stops[i] == y) here = i;
    if (here < 0 || !panel(l, s, y)) return false;
    if (!l.mayInteract(p, pos) || !p.mayBuild()) return true;
    var status = l.getBlockState(pos.below());
    boolean create = modern(l.getBlockState(pos));
    if (!status.is(status(create, 0).getBlock())) {
      if (next != -1) return false;
      int level = s.damage();
      if (level == 0 || !status.is(status(create, level).getBlock())) {
        tell(p, create ? "Missing hoist indicator. Check the casing below the bell."
            : "Missing hoist indicator. Replace the waxed copper bulb.");
        return true;
      }
      int iron = 4 * level, copper = 2 * level, dust = level;
      if (p.getMainHandItem().is(Items.IRON_INGOT)
          && (p.isCreative()
              || has(p, Items.IRON_INGOT, iron)
                  && has(p, Items.COPPER_INGOT, copper)
                  && has(p, Items.REDSTONE, dust))) {
        if (!p.isCreative()) {
          take(p, Items.IRON_INGOT, iron);
          take(p, Items.COPPER_INGOT, copper);
          take(p, Items.REDSTONE, dust);
          p.getInventory().setChanged();
        }
        for (int h : stops) {
          var control = control(s, h);
          boolean nativePanel = modern(l.getBlockState(control));
          if (panel(l, s, h) && l.getBlockState(control.below()).is(status(nativePanel, level).getBlock()))
            l.setBlock(control.below(), status(nativePanel, 0), 2);
        }
        l.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, .65f, 1.1f);
        tell(p, "Hoist repaired • Step inside and click the cage");
      } else
        tell(
            p,
            new String[] {"", "Damaged winch", "Jammed brake", "Broken drive"}[level]
                + " • Use iron in hand with "
                + iron
                + " iron, "
                + copper
                + " copper and "
                + dust
                + " redstone");
      return true;
    }
    if (next == -1) {
      LiftMenu.open(p, s, this, here, stops);
      return true;
    }
    if (next < 0 || next >= stops.length || next == here) return false;
    return send(p, s, stops[next], onDeck(p));
  }

  private boolean send(ServerPlayer p, MineWorks.Site s, int dest, boolean ride) {
    var l = p.serverLevel();
    int y = getBlockY();
    if (moving() || isVehicle() || dest == y) return false;
    if (!l.isPositionEntityTicking(blockPosition())) {
      tell(p, "Lift still loading • Try again in a moment");
      return true;
    }
    if (!panel(l, s, dest) || !safe(l, s.at(0, dest, 3)) || !safe(l, s.at(0, origin, 3))) {
      tell(p, "Check both landing platforms and controls.");
      return true;
    }
    if (guided() && !MineEquipment.AVAILABLE) {
      tell(p, "This lift requires Create");
      return true;
    }
    if (guided()) {
      var missing = GirderDrive.missing(l, blockPosition(), rotation(), false, radius());
      if (!parkedBlocks() || missing != null) {
        tell(p, "Check cabin blocks and Girder Drives" + (missing == null ? "" : " at " + missing.toShortString()));
        return true;
      }
    }
    int low = Math.min(y, dest), high = Math.max(y, dest);
    for (int h = low - (guided() ? 1 : 0); h <= high + (guided() ? 3 : 2); h++) {
      if (guided()) {
        if (h >= low + 3 && !GirderDrive.supported(l, blockPosition(), rotation(), h, radius())) {
          tell(p, "Replace missing vertical Create Metal Girder at Y " + h);
          return true;
        }
        if (h >= y - 1 && h <= y + 3) continue;
      }
      if (!clear(l, s.x(), h, s.z(), radius())) {
        tell(p, "Clear the shaft at Y " + h);
        return true;
      }
    }
    var sweep =
        new AABB(
            s.x() - radius(), Math.min(y, dest), s.z() - radius(),
            s.x() + radius() + 1, Math.max(y, dest) + 3, s.z() + radius() + 1);
    // Only a selection made from inside may carry passengers. Remote calls
    // and empty dispatches must never take somebody standing in the cage.
    var riders = new ArrayList<ServerPlayer>();
    if (ride) riders.add(p);
    for (var who : l.getEntitiesOfClass(ServerPlayer.class, sweep, who -> !who.isSpectator())) {
      if (ride && who == p) continue;
      if (!ride || !who.isAlive() || who.isPassenger() || !onDeck(who)) {
        tell(
            p,
            !ride && onDeck(who)
                ? "Cage occupied"
                : "Stand fully inside the cage or clear of the shaft");
        return true;
      }
      riders.add(who);
    }

    if (panel(l, s, y)) origin = y;
    if (guided()) {
      String error = GirderMotion.dispatch(this, rotation(), dest);
      if (error != null) {
        tell(p, error);
        return true;
      }
      target = dest;
      aboard.clear();
      for (var rider : riders) aboard.add(rider.getUUID());
      returnHeld = 0;
      entityData.set(GANTRY, true);
      entityData.set(BLOCKS, false);
      entityData.set(MOVING, true);
      bell(l, blockPosition());
      for (var rider : riders) if (rider.containerMenu instanceof LiftMenu) rider.closeContainer();
      return true;
    }
    // Prepare every offset before startRiding, which immediately positions each
    // player. If a mount event is vetoed, nobody can leave without the group.
    var deck = new CompoundTag();
    for (var rider : riders)
      offset(deck, rider, rider.getX() - getX(), rider.getZ() - getZ());
    entityData.set(DECK, deck);
    for (var rider : riders) {
      if (rider.isPassenger() || !rider.startRiding(this, true)) {
        ejectPassengers();
        entityData.set(DECK, new CompoundTag());
        tell(p, "Could not board the whole group");
        return true;
      }
    }
    target = dest;
    docking = returnHeld = 0;
    entityData.set(MOVING, true);
    bell(l, blockPosition());
    if (!ride) tell(p, "Empty cage travelling to Y " + dest);
    for (var rider : riders) {
      if (rider.containerMenu instanceof LiftMenu) rider.closeContainer();
      rider.setPlayerInput(0, 0, false, false);
      tell(rider, "Riding to Y " + dest + (riders.size() > 1
          ? " • Everyone hold sneak to return" : " • Hold sneak to return"));
    }
    return true;
  }

  @Override
  protected void removePassenger(Entity passenger) {
    super.removePassenger(passenger);
    if (level().isClientSide) return;
    var deck = entityData.get(DECK).copy();
    deck.remove(key(passenger));
    entityData.set(DECK, deck);
    // Only the last passenger leaving mid-trip recalls the empty car.
    if (!isVehicle() && moving() && getBlockY() != target) target = origin;
  }

  private void tellPassengers(String message) {
    for (var passenger : getPassengers()) if (passenger instanceof ServerPlayer p) tell(p, message);
  }

  private static boolean has(ServerPlayer p, Item item, int n) {
    for (var stack : p.getInventory().items) if (stack.is(item)) n -= stack.getCount();
    return n <= 0;
  }

  private static void take(ServerPlayer p, Item item, int n) {
    for (var stack : p.getInventory().items)
      if (stack.is(item)) {
        int k = Math.min(n, stack.getCount());
        stack.shrink(k);
        n -= k;
        if (n == 0) return;
      }
  }

  void park(MineWorks.Site s, int y) {
    entityData.set(WIDE, MineEquipment.AVAILABLE);
    entityData.set(GUIDED, MineEquipment.AVAILABLE);
    entityData.set(BLOCKS, MineEquipment.AVAILABLE);
    entityData.set(STYLE, s.kind().ordinal());
    entityData.set(TURN, s.rotation().ordinal());
    entityData.set(DECK, new CompoundTag());
    origin = target = y;
    moveTo(s.x() + .5, y, s.z() + .5, 0, 0);
  }

  private static boolean safe(ServerLevel l, BlockPos foot) {
    return l.getBlockState(foot.below()).isFaceSturdy(l, foot.below(), Direction.UP)
        && l.getBlockState(foot).isAir()
        && l.getBlockState(foot.above()).isAir();
  }

  private static boolean clear(ServerLevel l, int x, int y, int z, int r) {
    var at = new BlockPos.MutableBlockPos();
    for (int i = -r; i <= r; i++)
      for (int j = -r; j <= r; j++)
        if (!l.getBlockState(at.set(x + i, y, z + j)).isAir()) return false;
    return true;
  }

  @Override
  public Vec3 getDismountLocationForPassenger(LivingEntity p) {
    // Riders walk out through the gate themselves, including after a cancelled boarding.
    return p.position();
  }

  private boolean nearDeck(ServerPlayer p) {
    return Math.abs(p.getX() - getX()) < radius() + .5
        && Math.abs(p.getZ() - getZ()) < radius() + .5 && Math.abs(p.getY() - getY()) <= 3;
  }

  boolean followGantry(double floor) {
    setPos(getX(), floor, getZ());
    boolean allSneaking = !aboard.isEmpty();
    for (var id : aboard) {
      if (!(((ServerLevel) level()).getEntity(id) instanceof ServerPlayer player) || !nearDeck(player)) {
        allSneaking = false;
        continue;
      }
      player.resetFallDistance();
      if (!player.isShiftKeyDown()) allSneaking = false;
    }
    returnHeld = allSneaking ? returnHeld + 1 : 0;
    return returnHeld >= 6;
  }

  void parkGantry(int floor) {
    followGantry(floor);
    aboard.clear();
    origin = target = floor;
    entityData.set(BLOCKS, true);
    entityData.set(GANTRY, false);
    entityData.set(MOVING, false);
    bell((ServerLevel) level(), blockPosition());
  }

  private void dock(ServerLevel level) {
    if (isVehicle() && docking++ < DOCK_TICKS) return;
    if (guided() && !parkedBlocks()) {
      if (!GirderDrive.supported(level, blockPosition(), rotation(), target + 3, radius())) {
        if (tickCount % 40 == 0) tellPassengers("Replace girder at Y " + (target + 3));
        return;
      }
      if (!GirderDrive.empty(level, blockPosition(), rotation(), false)) {
        if (tickCount % 40 == 0) tellPassengers("Clear the landing to dock");
        return;
      }
      GirderDrive.blocks(level, blockPosition(), rotation(), false, true);
      entityData.set(BLOCKS, true);
    }
    entityData.set(MOVING, false);
    bell(level, blockPosition());
    var arrivals = getPassengers();
    ejectPassengers();
    for (var rider : arrivals)
      if (rider instanceof ServerPlayer p) {
        p.resetFallDistance();
        p.setShiftKeyDown(false);
        tell(p, "Landing Y " + target + " • Walk out or select another floor");
      }
    origin = target;
  }

  @Override
  public void tick() {
    super.tick();
    if (level().isClientSide) {
      if (lerp > 0) setPos(getX(), getY() + (clientY - getY()) / lerp--, getZ());
      return;
    }
    ServerLevel l = (ServerLevel) level();
    if (!enginePlaced && tickCount >= tryAt && MineTrack.get().narrow()) {
      tryAt = tickCount + 80;
      var site = MineWorks.at(l, blockPosition());
      if (site != null
          && site.x() == getBlockX()
          && site.z() == getBlockZ()
          && panel(l, site, site.bottom())) {
        var driver = l.getNearestPlayer(site.x() + .5, site.bottom(), site.z() + .5, 48, false);
        if (driver != null && !driver.isSpectator()) {
          try {
            enginePlaced = MineEngine.place(l, site, driver.getUUID());
          } catch (LinkageError | RuntimeException e) {
            tryAt = Integer.MAX_VALUE;
            com.mojang.logging.LogUtils.getLogger()
                .warn("Mine locomotive unavailable at {}", site, e);
          }
        }
      }
    }
    if (gantry() || !moving() || guided() && !MineEquipment.AVAILABLE) return;
    if (getY() == target) {
      dock(l);
      return;
    }
    // The car itself makes the return trip. One player cannot drop out into the shaft
    // or divert a group still travelling to its selected floor.
    if (target != origin && isVehicle() && getPassengers().stream().allMatch(Entity::isShiftKeyDown)) {
      if (++returnHeld >= 6) {
        target = origin;
        tellPassengers("Returning to Y " + origin);
      }
    } else returnHeld = 0;
    walkPassengers();
    int step = Double.compare(target, getY());
    int h = getBlockY() + step;
    int entry = step < 0 ? h - (guided() ? 1 : 0) : h + (guided() ? 3 : 2);
    boolean lostGuide = guided() && !GirderDrive.supported(l, blockPosition(), rotation(), h + 3, radius());
    if (step != 0 && (lostGuide || !clear(l, getBlockX(), entry, getBlockZ(), radius()))) {
      if (target != origin) {
        target = origin;
        tellPassengers((lostGuide ? "Missing girder at Y " + (h + 3) : "Shaft obstructed") + " • Returning to Y " + origin);
      } else if (tickCount % 40 == 0) {
        tellPassengers(lostGuide ? "Brake held • Replace girder at Y " + (h + 3) : "Brake held • Clear the shaft at Y " + entry);
      }
      // A blocked return path holds the cage closed until the obstruction clears.
      return;
    }
    setPos(getX(), h, getZ());
    if (h == target) {
      for (var rider : getPassengers()) positionRider(rider);
      dock(l);
    } else if (tickCount % 40 == 0) {
      l.playSound(null, blockPosition(), SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, .5f, .7f);
      tellPassengers("Y " + h + "   →   " + target + "    •    " + Math.abs(h - target) + " m");
    }
  }
}
