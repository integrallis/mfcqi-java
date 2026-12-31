package shop.billing;

import shop.orders.Order;
import shop.util.Money;

/** An invoice for an order. */
public class Invoice {
  private final Order order;

  /** Creates an invoice. */
  public Invoice(Order order) {
    this.order = order;
  }

  /** Return the amount due. */
  public Money total() {
    return order.price().plus(5);
  }
}
