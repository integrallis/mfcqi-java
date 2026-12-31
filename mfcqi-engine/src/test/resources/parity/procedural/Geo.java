package geo;

/** Geometry helpers. */
public final class Geo {
  private Geo() {}

  /** Return area. */
  public static double area(double w, double h) {
    if (w < 0 || h < 0) {
      throw new IllegalArgumentException("negative");
    }
    return w * h;
  }

  /** Scale a width. */
  public static double scale(double w, double k) {
    return w * k;
  }

  /** Clamp a value. */
  public static double clamp(double v, double lo, double hi) {
    if (v < lo) {
      return lo;
    }
    if (v > hi) {
      return hi;
    }
    return v;
  }
}
