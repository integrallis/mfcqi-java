package shop;

import java.util.HashMap;
import java.util.Map;

/** Tracks stock levels for items. */
public class Inventory {
  private final int capacity;
  private final Map<String, Integer> stock = new HashMap<>();

  /** Creates an inventory. */
  public Inventory(int capacity) {
    this.capacity = capacity;
  }

  /** Add stock for an item. */
  public void add(Item item, int quantity) {
    check(quantity);
    int current = stock.getOrDefault(item.sku(), 0);
    stock.put(item.sku(), current + quantity);
  }

  /** Remove stock for an item. */
  public void remove(Item item, int quantity) {
    check(quantity);
    int current = stock.getOrDefault(item.sku(), 0);
    if (current < quantity) {
      throw new IllegalArgumentException("insufficient stock");
    }
    stock.put(item.sku(), current - quantity);
  }

  /** Return total units held. */
  public int total() {
    int result = 0;
    for (int quantity : stock.values()) {
      result += quantity;
    }
    return result;
  }

  private void check(int quantity) {
    if (quantity <= 0 || quantity > capacity) {
      throw new IllegalArgumentException("bad quantity");
    }
  }
}
