/** Unrelated helpers sharing a name. */
class Toolbox {
  private var total = 0
  private var title = "none"

  /** Add to the total. */
  fun add(amount: Int) {
    total += amount
  }

  /** Return the title in capitals. */
  fun shout(): String {
    return title.uppercase()
  }

  /** Check parity. */
  fun isEven(value: Int): Boolean {
    return value % 2 == 0
  }

  /** Return the larger value. */
  fun biggest(a: Int, b: Int): Int {
    return if (a > b) a else b
  }
}
