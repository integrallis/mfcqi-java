package com.integrallis.mfcqi.qualitygates;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Evaluates an analysis result against a {@link QualityGateConfig}. Direct port of {@code
 * mfcqi/quality_gates.py:QualityGateEvaluator}.
 *
 * <p>Analysis-result contract (matches Python): a {@link Map} keyed by:
 *
 * <ul>
 *   <li>{@code "mfcqi_score"} — the overall score (double)
 *   <li>{@code "metric_scores"} — a nested {@code Map<String, Double>} of per-metric scores
 *   <li>{@code "unavailable_metrics"} — optional {@code Collection<String>} of metrics that could
 *       not be measured. A gate on one of them fails: nothing shows that it meets the threshold.
 * </ul>
 */
public final class QualityGateEvaluator {

  private final QualityGateConfig config;

  /**
   * Creates an evaluator bound to the given configuration.
   *
   * @param config the gate thresholds to evaluate against
   * @throws NullPointerException if {@code config} is {@code null}
   */
  public QualityGateEvaluator(QualityGateConfig config) {
    this.config = Objects.requireNonNull(config, "config");
  }

  /**
   * Returns the configuration this evaluator was constructed with.
   *
   * @return the bound {@link QualityGateConfig}
   */
  public QualityGateConfig config() {
    return config;
  }

  /** Evaluate. Verbatim port of Python's {@code evaluate}. */
  @SuppressWarnings("unchecked")
  public QualityGateResult evaluate(Map<String, Object> analysisResult) {
    double mfcqiScore = asDouble(analysisResult.get("mfcqi_score"), 0.0);
    Map<String, Double> metricScores;
    Object scoresObj = analysisResult.get("metric_scores");
    if (scoresObj instanceof Map) {
      metricScores = coerceDoubleMap((Map<String, Object>) scoresObj);
    } else {
      metricScores = java.util.Collections.emptyMap();
    }

    Set<String> unavailable = new HashSet<>();
    Object unavailableObj = analysisResult.get("unavailable_metrics");
    if (unavailableObj instanceof Collection) {
      ((Collection<?>) unavailableObj).forEach(name -> unavailable.add(canonicalKey("" + name)));
    }

    // Overall MFCQI score gate.
    boolean overallResult = true;
    if (config.overallGates().containsKey("mfcqi_score")) {
      double threshold = config.overallGates().get("mfcqi_score");
      overallResult = mfcqiScore >= threshold;
    }

    // Other overall gates (e.g. security_score) — Python checks them against metric_scores.
    for (Map.Entry<String, Double> e : config.overallGates().entrySet()) {
      if ("mfcqi_score".equals(e.getKey())) {
        continue;
      }
      Double actual = scoreFor(e.getKey(), metricScores);
      if (unavailable.contains(canonicalKey(e.getKey()))
          || (actual != null && actual < e.getValue())) {
        overallResult = false;
      }
    }

    // Individual metric gates.
    List<QualityGateResult.MetricResult> metricResults = new ArrayList<>();
    for (Map.Entry<String, Double> e : config.metricGates().entrySet()) {
      Double actual = scoreFor(e.getKey(), metricScores);
      if (unavailable.contains(canonicalKey(e.getKey()))) {
        metricResults.add(
            new QualityGateResult.MetricResult(e.getKey(), e.getValue(), Double.NaN, false));
        continue;
      }
      if (actual == null) {
        continue;
      }
      boolean passed = actual >= e.getValue();
      metricResults.add(
          new QualityGateResult.MetricResult(e.getKey(), e.getValue(), actual, passed));
    }

    boolean allMetricsPassed = true;
    for (QualityGateResult.MetricResult r : metricResults) {
      if (!r.passed()) {
        allMetricsPassed = false;
        break;
      }
    }
    return new QualityGateResult(overallResult && allMetricsPassed, overallResult, metricResults);
  }

  /**
   * Look in {@code projectPath} for {@code .mfcqi.yaml} or {@code .mfcqi-gates.yaml}. Mirrors
   * Python's {@code find_quality_gate_config}.
   */
  public static java.util.Optional<Path> findQualityGateConfig(Path projectPath) {
    for (String name : new String[] {".mfcqi.yaml", ".mfcqi-gates.yaml"}) {
      Path candidate = projectPath.resolve(name);
      if (Files.exists(candidate)) {
        return java.util.Optional.of(candidate);
      }
    }
    return java.util.Optional.empty();
  }

  /**
   * Looks up a score by gate key. Accepts the metric's display name or its snake_case key, so one
   * {@code .mfcqi.yaml} works with both the Java and Python editions.
   */
  private static Double scoreFor(String gateKey, Map<String, Double> metricScores) {
    Double exact = metricScores.get(gateKey);
    if (exact != null) {
      return exact;
    }
    String wanted = canonicalKey(gateKey);
    for (Map.Entry<String, Double> e : metricScores.entrySet()) {
      if (canonicalKey(e.getKey()).equals(wanted)) {
        return e.getValue();
      }
    }
    return null;
  }

  private static String canonicalKey(String name) {
    String key = name.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
    switch (key) {
      case "coupling_between_objects":
        return "cbo";
      case "lack_of_cohesion_of_methods":
        return "lcom";
      default:
        return key;
    }
  }

  private static double asDouble(Object value, double fallback) {
    return value instanceof Number ? ((Number) value).doubleValue() : fallback;
  }

  private static Map<String, Double> coerceDoubleMap(Map<String, Object> raw) {
    Map<String, Double> out = new java.util.LinkedHashMap<>();
    for (Map.Entry<String, Object> e : raw.entrySet()) {
      if (e.getValue() instanceof Number) {
        out.put(e.getKey(), ((Number) e.getValue()).doubleValue());
      }
    }
    return out;
  }
}
