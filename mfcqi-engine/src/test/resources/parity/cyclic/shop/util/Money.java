package shop.util;

/** An amount in cents. */
public class Money {
  private final int cents;

  /** Creates an amount. */
  public Money(int cents) {
    this.cents = cents;
  }

  /** Return a larger amount. */
  public Money plus(int cents) {
    return new Money(this.cents + cents);
  }
}
