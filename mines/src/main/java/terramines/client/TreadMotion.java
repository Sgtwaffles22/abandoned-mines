package terramines.client;

/** Estimate belt travel from the last four client ticks, including coalesced poses on a server. */
final class TreadMotion {
  private final float[] distance = new float[4], angle = new float[4];
  private int cursor, samples, reverseTicks;
  private float speed, turn;

  void sample(boolean enabled, float blocks, float degrees, boolean continuous) {
    if (!enabled) {
      samples = cursor = reverseTicks = 0;
      speed = turn = 0;
      return;
    }
    // Retracing a route can mean moving forward. Use actual travel along the chassis.
    // Keep the beep cadence across three missing poses, but cancel on a pivot or forward step.
    if (blocks < -1e-6f) reverseTicks = 4;
    else if (blocks > 1e-6f || degrees > 0) reverseTicks = 0;
    else if (reverseTicks > 0) reverseTicks--;
    distance[cursor] = Math.abs(blocks);
    angle[cursor] = degrees;
    cursor = (cursor+1) % distance.length;
    samples = Math.min(samples+1,distance.length);
    float travel = 0, pivot = 0;
    for (int i=0;i<samples;i++) {
      travel += distance[i];
      pivot += angle[i];
    }
    // An automatic advance or return can span a gap between position packets.
    if (continuous && travel == 0 && pivot == 0 && speed > 0) return;
    // At 64 RPM manual travel is 0.1 block/tick and a pivot is 2.5 degrees/tick.
    // Both belts move in a pivot, even with no net change in position.
    turn = Math.min(1.5f,pivot / (2.5f*samples));
    speed = Math.min(2f,Math.max(travel / (.1f*samples),turn*.8f));
    if (speed == 0) samples = cursor = 0;
  }

  boolean reversing() { return reverseTicks > 0; }
  float volume() { return speed == 0 ? 0 : .25f + .18f*Math.min(speed,1.35f) - .06f*turn; }
  float pitch() { return Math.clamp(.55f + .45f*speed,.55f,1.4f); }
  float scrubVolume() { return Math.min(.34f,.30f*turn); }
  float scrubPitch() { return .78f + .2f*turn; }
}
