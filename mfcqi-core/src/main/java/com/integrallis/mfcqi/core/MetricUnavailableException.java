package com.integrallis.mfcqi.core;

/**
 * Thrown by {@link Metric#extract} when a metric could not be measured, for example because a
 * vulnerability service is unreachable. Unlike a failure, it says nothing about the code: the
 * calculator leaves the metric out of the score and reports it as {@code unavailable}.
 */
public final class MetricUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception.
   *
   * @param message why the metric could not be measured
   */
  public MetricUnavailableException(String message) {
    super(message);
  }
}
