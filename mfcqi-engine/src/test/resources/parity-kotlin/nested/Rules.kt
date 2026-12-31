package a
class Rules {
  fun rule0(a: Int, b: Int, c: Int): Int {
    var r = 0
    for (i in 0 until a) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 0 || r == a) {
            r += 2
          } else {
            r += 1
          }
        }
      } else if (i == b) {
        r -= 1
      }
    }
    return r
  }
  fun rule1(a: Int, b: Int, c: Int): Int {
    var r = 0
    for (i in 0 until a) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 1 || r == a) {
            r += 2
          } else {
            r += 1
          }
        }
      } else if (i == b) {
        r -= 1
      }
    }
    return r
  }
  fun rule2(a: Int, b: Int, c: Int): Int {
    var r = 0
    for (i in 0 until a) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 2 || r == a) {
            r += 2
          } else {
            r += 1
          }
        }
      } else if (i == b) {
        r -= 1
      }
    }
    return r
  }
  fun rule3(a: Int, b: Int, c: Int): Int {
    var r = 0
    for (i in 0 until a) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 3 || r == a) {
            r += 2
          } else {
            r += 1
          }
        }
      } else if (i == b) {
        r -= 1
      }
    }
    return r
  }
  fun rule4(a: Int, b: Int, c: Int): Int {
    var r = 0
    for (i in 0 until a) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 4 || r == a) {
            r += 2
          } else {
            r += 1
          }
        }
      } else if (i == b) {
        r -= 1
      }
    }
    return r
  }
  fun rule5(a: Int, b: Int, c: Int): Int {
    var r = 0
    for (i in 0 until a) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 5 || r == a) {
            r += 2
          } else {
            r += 1
          }
        }
      } else if (i == b) {
        r -= 1
      }
    }
    return r
  }
}
