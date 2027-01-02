package terramines.client;

import terramines.internal.terracore.Curves;

/** Position-based so reversing, stopping, and resuming from a save have no clock drift. */
public final class DriveKinematics {
  private DriveKinematics() {}

  // The nose starts at -10.1 px. At a joint it stops at -2.85, just
  // inside the 3 px margin between the collar and the block boundary.
  static final double STROKE = 7.25 / 16;

  static double gear(double y) {
    // One large tooth per block so the teeth remain readable at full speed.
    return Math.IEEEremainder(y, 8) * (Math.PI / 4);
  }

  static double pinion(double gearAngle) {
    // The shaft centers lie about 48 degrees apart from vertical. Offset the
    // pinion by three times the difference from the 45-degree tooth center.
    return Math.toRadians(9) - 2 * gearAngle;
  }

  // Smoothly withdraw before the swept block overlaps a joint. A transverse I-beam
  // spans all 16 pixels, so widening the grip alone cannot clear it.
  static double retract(double distance) {
    return Curves.smooth(2 - Math.abs(distance));
  }

  // Two-pixel rolling radius. Opposite rollers have opposite contact normals.
  static double angle(double y) {
    return Math.IEEEremainder(y * 8, Math.PI * 2);
  }

  // Keep an octagonal roller tangent even when a corner is facing the guide.
  static double runout(double angle) {
    double a = Math.abs(Math.IEEEremainder(angle, Math.PI / 4));
    return 2 * (Math.cos(a) + (Math.sqrt(2) - 1) * Math.sin(a) - 1);
  }
}
