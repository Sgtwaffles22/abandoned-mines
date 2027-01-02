package terramines.mixin;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.actors.contraptionControls.ContraptionControlsMovement.ElevatorFloorSelection;
import com.simibubi.create.content.contraptions.elevator.ElevatorContraption;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorFloorListPacket;
import net.neoforged.neoforge.network.PacketDistributor;
import terramines.GirderMotion;
import terramines.GirderElevator;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Let a girder-driven Create elevator use the gantry's vertical motion and sync. */
@Mixin(value = GantryContraptionEntity.class, remap = false)
public abstract class GirderPinion extends AbstractContraptionEntity {
  @Shadow double axisMotion;
  @Unique private int terraMines$clientTicks;
  @Unique private boolean terraMines$controlsReady;
  @Unique private static final EntityDataAccessor<Integer> terraMines$destination =
      SynchedEntityData.defineId(GantryContraptionEntity.class, EntityDataSerializers.INT);

  protected GirderPinion(EntityType<?> type, Level level) { super(type, level); }

  @Override
  protected void defineSynchedData(SynchedEntityData.Builder data) {
    super.defineSynchedData(data);
    data.define(terraMines$destination, Integer.MIN_VALUE);
  }

  @Redirect(method = "tickContraption", at = @At(value = "FIELD", ordinal = 0, shift = At.Shift.AFTER,
      target = "Lcom/simibubi/create/content/contraptions/gantry/GantryContraptionEntity;contraption:Lcom/simibubi/create/content/contraptions/Contraption;"))
  private boolean terraMines$carriage(Object car, Class<?> expected) {
    return expected.isInstance(car) || car instanceof ElevatorContraption
        && GirderMotion.driven((GantryContraptionEntity) (Object) this);
  }

  @Inject(method = "checkPinionShaft", at = @At("HEAD"), cancellable = true)
  private void terraMines$pinion(CallbackInfo ci) {
    var entity = (GantryContraptionEntity) (Object) this;
    if (!GirderMotion.driven(entity)) return;
    ci.cancel();
    if (entity.getContraption() instanceof ElevatorContraption car) {
      if (level().isClientSide) {
        // Create normally requests the stop list when a pulley attaches on the client.
        // A gantry has no pulley. Ask once after the actors initialize on each tracking
        // client, with a bounded retry if the server column was still loading.
        int age = ++terraMines$clientTicks;
        if ((age == 2 || age == 22) && car.namesList.isEmpty())
          PacketDistributor.sendToServer(new ElevatorFloorListPacket.RequestFloorList(entity));
        int goal = entityData.get(terraMines$destination);
        if (goal != Integer.MIN_VALUE) {
          car.setClientYTarget(goal);
          // A preassembled car can send its target and floor list before the
          // controls have an actor. Sync once when the selector actually exists.
          if (!terraMines$controlsReady && !car.namesList.isEmpty()) {
            for (var actor : car.getActors()) {
              if (actor.right == null || !(actor.right.temporaryData instanceof ElevatorFloorSelection)) continue;
              car.syncControlDisplays();
              terraMines$controlsReady = true;
              break;
            }
          }
          car.arrived = Math.abs(getY() + car.getContactYOffset() - goal) < .05;
        }
        return;
      }
      axisMotion = GirderElevator.speed(entity, car);
      Integer goal = car.getCurrentTargetY(level());
      if (goal != null) entityData.set(terraMines$destination, goal);
    } else if (!level().isClientSide) axisMotion = GirderMotion.speed(entity);
    if (!level().isClientSide)
      entity.setContraptionMotion(new net.minecraft.world.phys.Vec3(0, axisMotion, 0));
  }

  @Inject(method = "disassemble", at = @At("HEAD"))
  private void terraMines$release(CallbackInfo ci) {
    if (!level().isClientSide && getContraption() instanceof ElevatorContraption car)
      GirderElevator.release((GantryContraptionEntity) (Object) this, car);
  }

  @Inject(method = "disassemble", at = @At("TAIL"))
  private void terraMines$docked(CallbackInfo ci) {
    var entity = (GantryContraptionEntity) (Object) this;
    if (!entity.level().isClientSide) GirderMotion.docked(entity);
  }
}
