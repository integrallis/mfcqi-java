package a;
public class Rules {
  public int rule0(int a, int b, int c) {
    int r = 0;
    for (int i = 0; i < a; i++) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 0 || r == a) {
            r += 2;
          } else {
            r += 1;
          }
        }
      } else if (i == b) {
        r -= 1;
      }
    }
    return r;
  }
  public int rule1(int a, int b, int c) {
    int r = 0;
    for (int i = 0; i < a; i++) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 1 || r == a) {
            r += 2;
          } else {
            r += 1;
          }
        }
      } else if (i == b) {
        r -= 1;
      }
    }
    return r;
  }
  public int rule2(int a, int b, int c) {
    int r = 0;
    for (int i = 0; i < a; i++) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 2 || r == a) {
            r += 2;
          } else {
            r += 1;
          }
        }
      } else if (i == b) {
        r -= 1;
      }
    }
    return r;
  }
  public int rule3(int a, int b, int c) {
    int r = 0;
    for (int i = 0; i < a; i++) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 3 || r == a) {
            r += 2;
          } else {
            r += 1;
          }
        }
      } else if (i == b) {
        r -= 1;
      }
    }
    return r;
  }
  public int rule4(int a, int b, int c) {
    int r = 0;
    for (int i = 0; i < a; i++) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 4 || r == a) {
            r += 2;
          } else {
            r += 1;
          }
        }
      } else if (i == b) {
        r -= 1;
      }
    }
    return r;
  }
  public int rule5(int a, int b, int c) {
    int r = 0;
    for (int i = 0; i < a; i++) {
      if (i > b && i < c) {
        while (r < c) {
          if (r == 5 || r == a) {
            r += 2;
          } else {
            r += 1;
          }
        }
      } else if (i == b) {
        r -= 1;
      }
    }
    return r;
  }
}
