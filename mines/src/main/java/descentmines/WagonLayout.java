package descentmines;

/** Symmetric Pit Pony and ore cars. Distances are in rail blocks, measured from bogey centers. */
public enum WagonLayout {
  ORIGINAL(1), LONG(2);

  public final int axle, end, pitch, stop;

  WagonLayout(int axle) {
    this.axle = axle;
    end = axle + 1;
    pitch = 2 * end + 2; // One empty block between bodies.
    // The leading bogey stops one block behind the station. The middle
    // carriage always docks here, including when backing into a stop.
    stop = 1 + axle + pitch;
  }

  public int[] docks() {
    return new int[] {stop - pitch, stop, stop + pitch};
  }
}
