package shop.orders;

import shop.billing.Invoice;
import shop.util.Money;

/** An order that knows how to bill itself. */
public class Order {
  private final Money price;

  /** Creates an order. */
  public Order(Money price) {
    this.price = price;
  }

  /** Return the price. */
  public Money price() {
    return price;
  }

  /** Create the invoice. */
  public Invoice bill() {
    return new Invoice(this);
  }
}
