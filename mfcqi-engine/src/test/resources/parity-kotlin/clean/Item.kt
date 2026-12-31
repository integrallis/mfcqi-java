package shop

/** An item that can be stocked. */
class Item(private val sku: String, private val price: Double) {
  /** Returns the sku. */
  fun sku(): String {
    return sku
  }

  /** Return the price after a discount. */
  fun discounted(rate: Double): Double {
    if (rate < 0 || rate > 1) {
      throw IllegalArgumentException("bad rate")
    }
    return price * (1 - rate)
  }
}
