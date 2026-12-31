package shop

/** Tracks stock levels for items. */
class Inventory(private val capacity: Int) {
  private val stock = mutableMapOf<String, Int>()

  /** Add stock for an item. */
  fun add(item: Item, quantity: Int) {
    check(quantity)
    val current = stock.getOrDefault(item.sku(), 0)
    stock.put(item.sku(), current + quantity)
  }

  /** Remove stock for an item. */
  fun remove(item: Item, quantity: Int) {
    check(quantity)
    val current = stock.getOrDefault(item.sku(), 0)
    if (current < quantity) {
      throw IllegalArgumentException("insufficient stock")
    }
    stock.put(item.sku(), current - quantity)
  }

  /** Return total units held. */
  fun total(): Int {
    var result = 0
    for (quantity in stock.values) {
      result += quantity
    }
    return result
  }

  private fun check(quantity: Int) {
    if (quantity <= 0 || quantity > capacity) {
      throw IllegalArgumentException("bad quantity")
    }
  }
}
