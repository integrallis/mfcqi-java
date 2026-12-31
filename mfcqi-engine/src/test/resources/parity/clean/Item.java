package shop;

/** An item that can be stocked. */
public class Item {
  private final String sku;
  private final double price;

  /** Creates an item. */
  public Item(String sku, double price) {
    this.sku = sku;
    this.price = price;
  }

  /** Returns the sku. */
  public String sku() {
    return sku;
  }

  /** Return the price after a discount. */
  public double discounted(double rate) {
    if (rate < 0 || rate > 1) {
      throw new IllegalArgumentException("bad rate");
    }
    return price * (1 - rate);
  }
}
