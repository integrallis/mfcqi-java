package com.integrallis.mfcqi.core;

/** Outcome of evaluating one metric, distinguishing a genuine low score from a failed metric. */
public final class MetricStatus {

  private final Object rawValue;
  private final double normalizedValue;
  private final String error;

  private MetricStatus(Object rawValue, double normalizedValue, String error) {
    this.rawValue = rawValue;
    this.normalizedValue = normalizedValue;
    this.error = error;
  }

  static MetricStatus ok(Object rawValue, double normalizedValue) {
    return new MetricStatus(rawValue, normalizedValue, null);
  }

  static MetricStatus failed(Throwable cause) {
    String message = cause.getMessage();
    return new MetricStatus(null, 0.0, message == null ? cause.getClass().getName() : message);
  }

  /** {@code "ok"} or {@code "failed"}. */
  public String status() {
    return error == null ? "ok" : "failed";
  }

  /** The value before normalization, or {@code null} if the metric failed. */
  public Object rawValue() {
    return rawValue;
  }

  /** The score in {@code [0.0, 1.0]}; {@code 0.0} if the metric failed. */
  public double normalizedValue() {
    return normalizedValue;
  }

  /** The failure message, or {@code null} if the metric succeeded. */
  public String error() {
    return error;
  }
}
