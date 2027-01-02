package terramines;

import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public enum CrawlerSound {
  MOTOR_IDLE, TREADS, TREAD_SCRUB, BACKUP, DRILL_SPIN, DRILL_CUT, MOTOR_START, SHUTDOWN,
  DRILL_START, DRILL_STOP, WARNING, DOCK_LOCK, UNLOAD, REMOTE_LINK;

  private Supplier<SoundEvent> event;

  static void register(IEventBus bus) {
    var sounds = DeferredRegister.create(Registries.SOUND_EVENT, "terra_mines");
    for (var cue : values()) {
      String path = "xl8." + cue.name().toLowerCase(Locale.ROOT);
      var key = ResourceLocation.fromNamespaceAndPath("terra_mines",path);
      cue.event = sounds.register(path, () -> SoundEvent.createVariableRangeEvent(key));
    }
    LegacyData.register(sounds,bus);
  }

  public SoundEvent event() { return event.get(); }

  void atDock(CrawlerMotor motor, float volume) {
    var level = motor.getLevel();
    if (level != null && !level.isClientSide)
      level.playSound(null, motor.getBlockPos(), event(), SoundSource.BLOCKS, volume, 1);
  }
}
