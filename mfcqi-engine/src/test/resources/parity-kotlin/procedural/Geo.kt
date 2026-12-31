/** Geometry helpers. */
package geo

/** Return area. */
fun area(w: Double, h: Double): Double {
  if (w < 0 || h < 0) {
    throw IllegalArgumentException("negative")
  }
  return w * h
}

/** Scale a width. */
fun scale(w: Double, k: Double): Double {
  return w * k
}

/** Clamp a value. */
fun clamp(v: Double, lo: Double, hi: Double): Double {
  if (v < lo) {
    return lo
  }
  if (v > hi) {
    return hi
  }
  return v
}
