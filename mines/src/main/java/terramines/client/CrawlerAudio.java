package terramines.client;

import terramines.CrawlerMotor;
import terramines.CrawlerSound;
import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;

import static terramines.CrawlerMotor.Phase.*;
import static terramines.CrawlerSound.*;

/** One mix per client-side dock. The crawler is a moving part of a block entity. */
public final class CrawlerAudio implements Runnable {
  private final CrawlerMotor motor;
  private final SoundManager manager = Minecraft.getInstance().getSoundManager();
  private final EnumMap<CrawlerSound, Voice> voices = new EnumMap<>(CrawlerSound.class);
  private boolean initialized, running, drilling, fault;
  private int contactTicks;
  private boolean hydraulic,servicing;
  private void effect(SoundEvent sound,float volume,float pitch,boolean dock) {
    var pos=dock?motor.home().relative(motor.facing(),-3.8):motor.position();
    motor.getLevel().playLocalSound(pos.x,pos.y+2,pos.z,sound,SoundSource.BLOCKS,volume,pitch,false);
  }
  private final TreadMotion treads = new TreadMotion();

  public CrawlerAudio(CrawlerMotor motor) { this.motor = motor; }

  @Override public void run() {
    var phase = motor.phase();
    boolean powered = !motor.paused() && !motor.parked() && phase != EMPTY && motor.driveSpeed() != 0;
    // Automatic excavation advances between slices. Keep the head coasting instead of restarting every row.
    boolean head = powered && (motor.spinning() || phase == ADVANCE);
    boolean alarm = motor.warning();
    if (initialized) {
      if (powered != running) {
        if (powered) shot(MOTOR_START, SHUTDOWN, .58f);
        else shot(SHUTDOWN, MOTOR_START, .49f);
      }
      if (head != drilling) {
        if (head) shot(DRILL_START, DRILL_STOP, .48f);
        else shot(DRILL_STOP, DRILL_START, .48f);
      }
      if (alarm && !fault) shot(WARNING, WARNING, .68f);
    }
    boolean ram=motor.hydraulic() && powered, repair=motor.service().busy();
    long now=motor.getLevel().getGameTime();
    if(initialized && (ram!=hydraulic || repair!=servicing))
      effect(ram || repair?SoundEvents.PISTON_EXTEND:SoundEvents.PISTON_CONTRACT,.36f,.79f,repair || servicing);
    if(repair && motor.service().arms(1)>.9f && now%12==0) effect(SoundEvents.ANVIL_USE,.15f,1.34f,true);
    if(powered && now%40==0) effect(SoundEvents.FIRE_EXTINGUISH,.075f,1.65f,false);
    if(head && motor.cuttingBlock() && now%16==0) effect(SoundEvents.CHAIN_HIT,.27f,.6f,false);
    hydraulic=ram;
    servicing=repair;
    initialized = true;
    fault = alarm;
    running = powered;
    drilling = head;

    treads.sample(powered && !motor.cuttingBlock(), motor.signedTravelDelta(), motor.turnDelta(),
        phase == RETRACE || phase == RETURN || phase == ADVANCE || phase == REJOIN);
    motor.reversing(treads.reversing());
    CrawlerLights.sample(motor);
    contactTicks = !head ? 0 : motor.cuttingBlock() ? 3 : Math.max(0,contactTicks-1);
    float pitch = Mth.clamp(.82f + Math.abs(motor.driveSpeed()) / 356f, .84f, 1.32f);
    loop(MOTOR_IDLE, powered ? .36f : 0, pitch);
    loop(TREADS, treads.volume(), treads.pitch());
    loop(BACKUP, treads.reversing() ? .56f : 0, 1);
    loop(TREAD_SCRUB, treads.scrubVolume(), treads.scrubPitch());
    loop(DRILL_SPIN, head && contactTicks == 0 ? .38f : 0, pitch);
    loop(DRILL_CUT, contactTicks > 0 ? .53f : 0, pitch);
  }

  private void shot(CrawlerSound cue, CrawlerSound opposite, float volume) {
    Voice old = voices.remove(opposite);
    if (old != null) old.finish();
    var voice = new Voice(cue,false,volume,1);
    voices.put(cue,voice);
    manager.play(voice);
  }

  private void loop(CrawlerSound cue, float level, float pitch) {
    Voice voice = voices.get(cue);
    if (voice != null && (voice.isStopped() || (++voice.age % 20 == 0 && !manager.isActive(voice)))) {
      voices.remove(cue);
      voice = null;
    }
    if (voice == null) {
      if (level == 0) return;
      voice = new Voice(cue,true,level,pitch);
      voices.put(cue,voice);
      manager.play(voice);
    }
    voice.target = level;
    voice.rate = pitch;
    voice.stale = 0;
  }

  private final class Voice extends AbstractTickableSoundInstance {
    private final boolean cutter, backup;
    private float target, rate;
    private int age, stale;
    Voice(CrawlerSound cue, boolean repeat, float gain, float speed) {
      super(cue.event(),SoundSource.BLOCKS,SoundInstance.createUnseededRandom());
      cutter = cue == DRILL_SPIN || cue == DRILL_CUT || cue == DRILL_START || cue == DRILL_STOP;
      backup = cue == BACKUP;
      looping = repeat;
      target = gain;
      volume = repeat && !backup ? .04f : gain;
      pitch = rate = speed;
      follow();
    }
    private void follow() {
      var pos = motor.position();
      if (cutter) pos = pos.add(motor.forward().scale(3.6));
      else if (backup) pos = pos.add(motor.forward().scale(-3.2));
      x = pos.x;
      y = pos.y + (cutter ? 2 : 1);
      z = pos.z;
    }
    void finish() { stop(); }
    public void tick() {
      if (motor.isRemoved() || Minecraft.getInstance().level != motor.getLevel()
          || motor.phase() == EMPTY || (looping && ++stale > 6)) {
        stop();
        return;
      }
      follow();
      pitch = Mth.lerp(.25f,pitch,rate);
      volume = Mth.approach(volume,target,backup ? .3f : .09f);
      if (volume <= 0) stop();
    }
  }
}
