package descentmines;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Restoration belongs to a site, never to the first person to open its ledger. */
public final class RestorationBench extends SurveyBench implements EntityBlock {
  private static final String ID = "restoration_bench";
  private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "descent_mines");
  private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
      DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "descent_mines");
  private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, "descent_mines");
  public static final Supplier<Block> BLOCK = BLOCKS.register(ID, RestorationBench::new);
  private static final Supplier<BlockEntityType<Ledger>> ENTITY =
      ENTITIES.register(ID, () -> BlockEntityType.Builder.of(Ledger::new, BLOCK.get()).build(null));
  public static final Supplier<MenuType<Menu>> MENU = MENUS.register(ID, () ->
      IMenuTypeExtension.create((id, inv, buf) -> new Menu(id, null, null)));

  static void register(IEventBus bus) {
    BLOCKS.register(bus);
    ENTITIES.register(bus);
    MENUS.register(bus);
  }

  static final String[] INSTRUCTIONS = {"RESTORATION", "Use the bench", "to reopen", "the mine"};
  public static final String[] NAMES = {"Passenger lift", "Freight lift", "Mine station", "Rail network", "Trains"};
  public static int stages() { return MineEquipment.AVAILABLE ? 5 : 4; }

  static boolean trainsReady(ServerLevel level, MineWorks.Site site) {
    // Completed sites and older saves have no restoration bench.
    return !level.getBlockState(site.bench()).is(BLOCK.get())
        || level.getBlockEntity(site.bench()) instanceof Ledger ledger && ledger.stage == stages();
  }

  public record Cost(Item item, int count, boolean wood) {
    public String name() { return wood ? "Any planks" : item.getDescription().getString(); }
    boolean matches(ItemStack stack) {
      return wood ? stack.is(ItemTags.PLANKS) : stack.is(item);
    }
  }

  private static Cost part(String name, int count) {
    return new Cost(BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:" + name)), count, false);
  }

  public static List<Cost> bill(int stage) {
    if (stage >= stages()) return List.of();
    var costs = new ArrayList<Cost>();
    costs.add(new Cost(Items.IRON_INGOT, new int[]{48,64,96,128,192}[stage], false));
    costs.add(new Cost(Items.OAK_PLANKS, new int[]{64,96,192,128,64}[stage], true));
    if (stage == 3) {
      costs.add(new Cost(MineTrack.get().east().getBlock().asItem(), 128, false));
      if (MineEquipment.AVAILABLE) costs.add(part("track", 40));
    } else if (MineEquipment.AVAILABLE) {
      switch (stage) {
        case 0 -> costs.add(part("metal_girder", 32));
        case 1 -> { costs.add(part("metal_girder", 48)); costs.add(part("item_vault", 3)); }
        case 2 -> costs.add(part("andesite_alloy", 48));
        case 4 -> { costs.add(part("railway_casing", 16)); costs.add(part("precision_mechanism", 4)); }
      }
    }
    return costs;
  }

  @Override
  public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Ledger(pos, state); }

  @Override
  protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
      Player player, BlockHitResult hit) {
    if (player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof Ledger ledger) {
      var site = MineWorks.at(p.serverLevel(), pos);
      if (site != null && site.bench().equals(pos) && ledger.valid(p))
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new Menu(id, ledger, site),
            Component.literal(site.kind().name)));
    }
    return InteractionResult.sidedSuccess(level.isClientSide);
  }

  @Override
  protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
    if (!(level.getBlockEntity(pos) instanceof Ledger ledger)) return;
    var site = MineWorks.at(level,pos);
    if (site == null || !site.bench().equals(pos)) return;
    if (ledger.stage == stages()) ledger.finish(level,site);
    else if (ledger.running) ledger.advance(level,site);
  }

  public static final class Ledger extends BlockEntity {
    private int stage, step;
    private final int[] paid = new int[4];
    private boolean running, blocked;
    private List<ChunkPos> chunks;

    Ledger(BlockPos p, BlockState s) { super(ENTITY.get(),p,s); }

    @Override
    public void onLoad() {
      super.onLoad();
      // Older builds left the completed ledger at the doorway. Wait for the chunk to tick.
      if (stage == stages() && level instanceof ServerLevel server)
        server.scheduleTick(worldPosition, BLOCK.get(), 1);
    }

    private void finish(ServerLevel level, MineWorks.Site site) {
      if (level.getBlockEntity(worldPosition) != this) return;
      var notice = site.at(-3, site.top() + 1, 7);
      var state = level.getBlockState(notice);
      if (state.is(Blocks.SPRUCE_WALL_SIGN)
          && state.getValue(WallSignBlock.FACING) == site.rotation().rotate(Direction.SOUTH)
          && level.getBlockEntity(notice) instanceof SignBlockEntity sign && originalNotice(sign))
        level.removeBlock(notice, false);
      level.removeBlock(worldPosition, false);
      for (var player : level.players())
        if (player.containerMenu instanceof Menu menu && menu.ledger == this)
          player.displayClientMessage(Component.literal("Mine restoration complete"), true);
    }

    private static boolean originalNotice(SignBlockEntity sign) {
      var front = sign.getFrontText();
      var back = sign.getBackText();
      if (!sign.isWaxed() || front.getColor() != DyeColor.YELLOW || !front.hasGlowingText()
          || back.getColor() != DyeColor.BLACK || back.hasGlowingText()) return false;
      for (int i = 0; i < INSTRUCTIONS.length; i++)
        if (!front.getMessage(i, false).equals(Component.literal(INSTRUCTIONS[i]))
            || !back.getMessage(i, false).equals(Component.empty())) return false;
      return true;
    }

    boolean valid(Player player) {
      return !isRemoved() && player.level()==level && !player.isSpectator() && player.mayBuild()
          && player.canInteractWithBlock(worldPosition,1) && level.hasChunkAt(worldPosition)
          && level.getBlockEntity(worldPosition)==this && level.mayInteract(player,worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
      super.saveAdditional(tag,regs);
      tag.putInt("Stage",stage);
      tag.putInt("Step",step);
      tag.putIntArray("Paid",paid);
      tag.putBoolean("Running",running);
      tag.putBoolean("Blocked",blocked);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
      super.loadAdditional(tag,regs);
      stage = Math.clamp(tag.getInt("Stage"),0,stages());
      step = Math.max(0,tag.getInt("Step"));
      int[] amounts = tag.getIntArray("Paid");
      for (int i=0;i<paid.length;i++) paid[i] = i<amounts.length ? Math.clamp(amounts[i],0,192) : 0;
      running = tag.getBoolean("Running") && stage < stages();
      blocked = tag.getBoolean("Blocked");
    }

    int steps(MineWorks.Site site) {
      if (stage < 2) return MineEquipment.AVAILABLE ? (site.top()-site.bottom()+11)/12 : 1;
      if (stage > 3) return 1;
      if (chunks == null) chunks = MineWorks.worksites(site);
      return chunks.size() + (stage == 2 ? site.ladderSteps() : 1);
    }

    boolean ready() {
      var bill = bill(stage);
      for (int i=0;i<bill.size();i++) if (paid[i]<bill.get(i).count) return false;
      return !bill.isEmpty();
    }

    void contribute(ServerPlayer player) {
      var bill = bill(stage);
      var inv = player.getInventory();
      boolean changed = false;
      for (int i=0;i<bill.size();i++) {
        var cost = bill.get(i);
        int left = Math.min(64,cost.count-paid[i]);
        for (var stack : inv.items) {
          if (left<=0) break;
          if (stack.isEmpty() || !cost.matches(stack)) continue;
          int take = Math.min(left,stack.getCount());
          stack.shrink(take);
          paid[i]+=take;
          left-=take;
          changed=true;
        }
      }
      if (changed) {
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();
        setChanged();
      } else player.displayClientMessage(Component.literal("Bring more of the materials listed"),true);
    }

    void advance(ServerLevel level, MineWorks.Site site) {
      int total = steps(site);
      if (!running || step>=total) return;
      if (!MineWorks.canRestore(level,site,stage,step,chunks)) {
        running=false;
        blocked=true;
      } else {
        MineWorks.restore(level,site,stage,step,chunks);
        if (++step==total) {
          step=0;
          stage++;
          Arrays.fill(paid,0);
          running=false;
          if (stage == stages()) {
            finish(level,site);
            return;
          }
        } else level.scheduleTick(worldPosition,BLOCK.get(),1);
      }
      setChanged();
    }
  }

  public static final class Menu extends AbstractContainerMenu {
    private final Ledger ledger;
    private final MineWorks.Site site;
    private final ContainerData data = new SimpleContainerData(8);

    public Menu(int id, Ledger ledger, MineWorks.Site site) {
      super(MENU.get(),id);
      this.ledger=ledger;
      this.site=site;
      sync();
      addDataSlots(data);
    }
    public int stage() { return data.get(0); }
    public int paid(int i) { return data.get(1+i); }
    public int progress() { return data.get(5); }
    public int status() { return data.get(6); }
    public boolean blocked() { return data.get(7)!=0; }
    private void sync() {
      if (ledger==null) return;
      data.set(0,ledger.stage);
      for (int i=0;i<4;i++) data.set(1+i,ledger.paid[i]);
      data.set(5,100*ledger.step/ledger.steps(site));
      data.set(6,ledger.running ? 2 : ledger.ready() ? 1 : 0);
      data.set(7,ledger.blocked ? 1 : 0);
    }
    @Override public void broadcastChanges() { sync(); super.broadcastChanges(); }
    @Override public boolean stillValid(Player p) { return ledger==null || ledger.valid(p); }
    @Override public ItemStack quickMoveStack(Player p,int index) { return ItemStack.EMPTY; }

    @Override
    public boolean clickMenuButton(Player p, int button) {
      if (!(p instanceof ServerPlayer server) || ledger==null || !ledger.valid(p)
          || ledger.running || ledger.stage>=stages() || button<0 || button/2!=ledger.stage
          || !site.bench().equals(ledger.getBlockPos())) return false;
      if (button%2==0) {
        if (ledger.ready() || server.isCreative()) return false;
        ledger.contribute(server);
      } else {
        if (!server.isCreative() && !ledger.ready()) return false;
        ledger.running=true;
        ledger.blocked=false;
        ledger.setChanged();
        server.serverLevel().scheduleTick(ledger.getBlockPos(),BLOCK.get(),1);
      }
      broadcastChanges();
      return true;
    }
  }
}
