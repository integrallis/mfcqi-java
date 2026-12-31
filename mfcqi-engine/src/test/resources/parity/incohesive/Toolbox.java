/** Unrelated helpers sharing a name. */
public class Toolbox {
  private int total;
  private String title;

  /** Creates a toolbox. */
  public Toolbox() {
    this.total = 0;
    this.title = "none";
  }

  /** Add to the total. */
  public void add(int amount) {
    total += amount;
  }

  /** Return the title in capitals. */
  public String shout() {
    return title.toUpperCase();
  }

  /** Check parity. */
  public boolean isEven(int value) {
    return value % 2 == 0;
  }

  /** Return the larger value. */
  public int biggest(int a, int b) {
    return a > b ? a : b;
  }
}
