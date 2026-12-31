package descentmines.client;

/** Run with DriveKinematics.java on Java 21, without starting a game. */
public final class DriveTest {
  private static void check(boolean condition) {
    if (!condition) throw new AssertionError("Girder drive clearance or phase");
  }

  public static void main(String[] args) {
    // Coordinates in sixteenths. A ring occupies a full block at the joint.
    for (int step = -4096; step <= 4096; step++) {
      double distance = step / 2048.;
      double travel = DriveKinematics.retract(distance);
      check(travel >= 0 && travel <= 1 && travel == DriveKinematics.retract(-distance));
      double nose = -10.1 + travel * DriveKinematics.STROKE * 16;
      if (Math.abs(distance) <= 1) check(nose > -3);
      if (Math.abs(distance) >= 2) check(travel == 0);
      for (int direction : new int[]{-1, 1}) {
        double y = -1400 + direction * distance;
        double angle = DriveKinematics.angle(y);
        double center = 6 + DriveKinematics.runout(angle);
        double extent = 0;
        // Four intersecting bars of the Blockbench roller.
        for (int bar = 0; bar < 4; bar++) {
          double a = angle + bar * Math.PI / 4;
          extent = Math.max(extent, 2 * Math.abs(Math.cos(a)) + .82843 * Math.abs(Math.sin(a)));
        }
        check(Math.abs(center - extent - 4) < .00001);
        double wheel = DriveKinematics.gear(y);
        double pinion = DriveKinematics.pinion(wheel);
        check(Math.abs(pinion + 2 * wheel - Math.toRadians(9)) < 1e-10);
        double next = DriveKinematics.angle(y + direction / 2048.);
        check(Math.abs(Math.IEEEremainder(next - angle, 2 * Math.PI) - direction / 256.) < 1e-10);
      }
    }
    System.out.println("PASS bidirectional stroke, roller tangency and gear ratio");
  }
}
