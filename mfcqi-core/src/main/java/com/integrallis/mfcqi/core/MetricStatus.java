package com.integrallis.mfcqi.core;

import java.util.List;

/** Outcome of evaluating one metric, distinguishing a genuine low score from a failed metric. */
public final class MetricStatus {

  private final Object rawValue;
  private final double normalizedValue;
  private final String error;
  private final String status;
  private final List<String> warnings;

  private MetricStatus(
      String status, Object rawValue, double normalizedValue, String error, List<String> warnings) {
    this.status = status;
    this.warnings = List.copyOf(warnings);
    this.rawValue = rawValue;
    this.normalizedValue = normalizedValue;
    this.error = error;
  }

  static MetricStatus ok(Object rawValue, double normalizedValue, List<String> warnings) {
    return new MetricStatus("ok", rawValue, normalizedValue, null, warnings);
  }

  static MetricStatus unavailable(MetricUnavailableException cause) {
    return new MetricStatus("unavailable", null, 0.0, cause.getMessage(), List.of());
  }

  static MetricStatus failed(Throwable cause) {
    String message = cause.getMessage();
    return new MetricStatus(
        "failed", null, 0.0, message == null ? cause.getClass().getName() : message, List.of());
  }

  /**
   * {@code "ok"}, {@code "failed"} (scored as {@code 0.0}), or {@code "unavailable"} (not measured,
   * and left out of the score).
   */
  public String status() {
    return status;
  }

  /** Whether the metric could not be measured and therefore has no score. */
  public boolean isUnavailable() {
    return "unavailable".equals(status);
  }

  /** Problems that did not prevent a score, such as part of a scan failing. */
  public List<String> warnings() {
    return warnings;
  }

  /** The value before normalization, or {@code null} if the metric failed. */
  public Object rawValue() {
    return rawValue;
  }

  /** The score in {@code [0.0, 1.0]}; {@code 0.0} if the metric has none. */
  public double normalizedValue() {
    return normalizedValue;
  }

  /** The failure message, or {@code null} if the metric succeeded. */
  public String error() {
    return error;
  }
}
