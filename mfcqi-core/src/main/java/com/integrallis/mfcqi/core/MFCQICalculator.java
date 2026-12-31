package com.integrallis.mfcqi.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Computes a Multi-Factor Code Quality Index (MFCQI) score in {@code [0.0, 1.0]} by aggregating
 * individual {@link Metric} results with a weighted geometric mean.
 *
 * <p>This class is the framework-level orchestrator; it knows nothing about specific metrics.
 * Callers register {@code Metric} instances and the calculator applies all of them on every
 * codebase. Concrete metric implementations and the default registry live in {@code mfcqi-metrics}.
 *
 * <p>The geometric mean uses the same {@code min_threshold = 0.1} floor as the Python reference:
 * any single zero is treated as 0.1 so that a missing tool output cannot collapse the entire score.
 * This is documented in {@code mfcqi.calculator._calculate_geometric_mean}.
 */
public final class MFCQICalculator {

  private static final Logger LOG = LoggerFactory.getLogger(MFCQICalculator.class);

  /** Floor applied to each value before multiplying — matches Python reference. */
  static final double GEOMETRIC_MEAN_FLOOR = 0.1;

  private static final int MAX_LISTED_FAILURES = 5;

  private final Map<String, Metric<?>> metrics;
  private final java.util.function.Predicate<Path> analyzableSource;
  private final int parallelism;
  private final Function<Path, SourceCoverage> sourceCoverage;
  private volatile Map<String, MetricStatus> lastMetricStatuses = Collections.emptyMap();
  private volatile SourceCoverage lastSourceCoverage = SourceCoverage.NONE;

  private MFCQICalculator(Builder b) {
    this.metrics = Collections.unmodifiableMap(new LinkedHashMap<>(b.metrics));
    this.analyzableSource = b.analyzableSource;
    this.parallelism = b.parallelism;
    this.sourceCoverage = b.sourceCoverage;
  }

  /**
   * Creates a new builder for assembling a calculator from a set of metrics.
   *
   * @return a fresh {@link Builder}
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * Calculate the MFCQI score for {@code codebase}.
   *
   * @param codebase the directory (or single file) to analyze
   * @return the aggregated score in {@code [0.0, 1.0]}; {@code 0.0} if the codebase is {@code
   *     null}, has no analyzable Java source, or no metrics are registered
   */
  public double calculate(Path codebase) {
    if (codebase == null || hasNoAnalyzableSource(codebase)) {
      lastMetricStatuses = Collections.emptyMap();
      lastSourceCoverage = SourceCoverage.NONE;
      // Mirrors mfcqi/calculator.py:115 — empty codebases get 0.0, not a partial score from
      // metrics that happen to default to 1.0 on no input.
      return 0.0;
    }
    if (metrics.isEmpty()) {
      return 0.0;
    }
    return overallScore(metricScores(codebase));
  }

  /**
   * Per-metric breakdown plus the overall {@code mfcqi_score} entry, mirroring {@code
   * MFCQICalculator.get_detailed_metrics} in Python. Metrics that could not be measured are absent;
   * see {@link #unavailableMetrics()}.
   */
  public Map<String, Double> detailedMetrics(Path codebase) {
    Map<String, Double> out = new LinkedHashMap<>();
    if (codebase == null || hasNoAnalyzableSource(codebase)) {
      lastMetricStatuses = Collections.emptyMap();
      lastSourceCoverage = SourceCoverage.NONE;
      // Empty codebase: emit the standard set of metric keys with 0.0 each so the JSON/SARIF
      // schema is stable. Mirrors Python's get_detailed_metrics empty-path branch.
      for (Metric<?> m : metrics.values()) {
        out.put(m.getName(), 0.0);
      }
      out.put("mfcqi_score", 0.0);
      return out;
    }
    Map<String, Double> scores = metricScores(codebase);
    out.putAll(scores);
    out.put("mfcqi_score", overallScore(scores));
    return out;
  }

  /**
   * Per-metric outcomes of the most recent calculation on this instance, in registration order.
   * Empty before the first calculation and when the codebase had no analyzable source.
   *
   * @return an unmodifiable map from metric name to status
   */
  public Map<String, MetricStatus> lastMetricStatuses() {
    return lastMetricStatuses;
  }

  /** How much of the source the most recent calculation could parse. */
  public SourceCoverage lastSourceCoverage() {
    return lastSourceCoverage;
  }

  /** Metrics the most recent calculation could not measure, and so left out of the score. */
  public Set<String> unavailableMetrics() {
    Set<String> names = new LinkedHashSet<>();
    lastMetricStatuses.forEach(
        (name, status) -> {
          if (status.isUnavailable()) {
            names.add(name);
          }
        });
    return names;
  }

  /**
   * Describes what the most recent score is missing: files that could not be parsed and metrics
   * that could not be measured. Empty when the analysis was complete.
   *
   * @return lines of plain text, ready to print
   */
  public List<String> incompleteAnalysis() {
    List<String> lines = new ArrayList<>();
    List<ParseFailure> failures = lastSourceCoverage.failures();
    if (!failures.isEmpty()) {
      lines.add(
          String.format(
              Locale.ROOT,
              "Incomplete: %d of %d files could not be parsed and are not in the score",
              failures.size(),
              lastSourceCoverage.discovered()));
      failures.stream().limit(MAX_LISTED_FAILURES).forEach(failure -> lines.add("  " + failure));
      if (failures.size() > MAX_LISTED_FAILURES) {
        lines.add("  (+" + (failures.size() - MAX_LISTED_FAILURES) + " more)");
      }
    }
    lastMetricStatuses.forEach(
        (name, status) -> {
          if (status.isUnavailable()) {
            lines.add(
                "Incomplete: "
                    + name
                    + " was not measured and is not in the score: "
                    + status.error());
          }
          status.warnings().forEach(warning -> lines.add("Incomplete: " + name + ": " + warning));
        });
    return lines;
  }

  private Map<String, Double> metricScores(Path codebase) {
    lastSourceCoverage = sourceCoverage.apply(codebase);
    Map<String, MetricStatus> statuses = evaluate(codebase);
    lastMetricStatuses = Collections.unmodifiableMap(statuses);
    Map<String, Double> out = new LinkedHashMap<>();
    statuses.forEach(
        (name, status) -> {
          if (!status.isUnavailable()) {
            out.put(name, status.normalizedValue());
          }
        });
    return out;
  }

  private Map<String, MetricStatus> evaluate(Path codebase) {
    Map<String, MetricStatus> out = new LinkedHashMap<>();
    if (parallelism <= 1 || metrics.size() <= 1) {
      for (Map.Entry<String, Metric<?>> e : metrics.entrySet()) {
        out.put(e.getKey(), safeEvaluate(e.getValue(), codebase));
      }
      return out;
    }

    ExecutorService executor = Executors.newFixedThreadPool(Math.min(parallelism, metrics.size()));
    try {
      Map<String, Future<MetricStatus>> futures = new LinkedHashMap<>();
      for (Map.Entry<String, Metric<?>> e : metrics.entrySet()) {
        Metric<?> metric = e.getValue();
        futures.put(e.getKey(), executor.submit(() -> safeEvaluate(metric, codebase)));
      }
      for (Map.Entry<String, Future<MetricStatus>> e : futures.entrySet()) {
        out.put(e.getKey(), safeGet(e.getKey(), e.getValue()));
      }
      return out;
    } finally {
      executor.shutdownNow();
    }
  }

  /** True when the codebase is a directory with no {@code .java} files anywhere underneath. */
  private boolean hasNoAnalyzableSource(Path codebase) {
    if (java.nio.file.Files.isRegularFile(codebase)) {
      // Single-file mode: caller handed us a specific file; trust they wanted it scanned.
      return false;
    }
    return !analyzableSource.test(codebase);
  }

  /** Default source detector: a directory is analyzable if it contains Java source files. */
  private static boolean javaSourcePresent(Path codebase) {
    return !JavaSourceFiles.findAll(codebase).isEmpty();
  }

  private static <T> MetricStatus safeEvaluate(Metric<T> metric, Path codebase) {
    try {
      T raw = metric.extract(codebase);
      return MetricStatus.ok(raw, clamp01(metric.normalize(raw)), metric.warnings());
    } catch (MetricUnavailableException e) {
      LOG.debug("Metric '{}' unavailable", metric.getName(), e);
      return MetricStatus.unavailable(e);
    } catch (RuntimeException e) {
      LOG.debug("Metric '{}' failed; using 0.0", metric.getName(), e);
      return MetricStatus.failed(e);
    }
  }

  private static MetricStatus safeGet(String metricName, Future<MetricStatus> future) {
    try {
      return future.get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      LOG.debug("Metric '{}' interrupted; using 0.0", metricName, e);
      return MetricStatus.failed(e);
    } catch (ExecutionException e) {
      LOG.debug("Metric '{}' failed; using 0.0", metricName, e);
      return MetricStatus.failed(e);
    }
  }

  private static double clamp01(double v) {
    if (Double.isNaN(v)) {
      return 0.0;
    }
    return Math.max(0.0, Math.min(1.0, v));
  }

  private double overallScore(Map<String, Double> scores) {
    if (lastSourceCoverage.discovered() > 0 && lastSourceCoverage.parsed() == 0) {
      // Nothing was analyzed, and metrics default to perfect scores on no input.
      return 0.0;
    }
    List<Double> weights = new ArrayList<>();
    for (String name : scores.keySet()) {
      weights.add(metrics.get(name).getWeight());
    }
    return geometricMean(new ArrayList<>(scores.values()), weights);
  }

  /** Geometric mean with equal weights. */
  static double geometricMean(List<Double> values) {
    return values == null ? 0.0 : geometricMean(values, Collections.nCopies(values.size(), 1.0));
  }

  /**
   * Weighted geometric mean {@code (product of v_i^w_i)^(1 / sum of w_i)} with a 0.1 floor applied
   * per value. Returns 0.0 for an empty input or no positive weight. Matches the algorithm in
   * {@code mfcqi.calculator._calculate_geometric_mean}.
   */
  static double geometricMean(List<Double> values, List<Double> weights) {
    double logSum = 0.0;
    double totalWeight = 0.0;
    for (int i = 0; i < values.size(); i++) {
      logSum += weights.get(i) * Math.log(Math.max(values.get(i), GEOMETRIC_MEAN_FLOOR));
      totalWeight += weights.get(i);
    }
    return totalWeight <= 0.0 ? 0.0 : clamp01(Math.exp(logSum / totalWeight));
  }

  /** Fluent builder for {@link MFCQICalculator}. */
  public static final class Builder {
    private final LinkedHashMap<String, Metric<?>> metrics = new LinkedHashMap<>();
    private java.util.function.Predicate<Path> analyzableSource =
        MFCQICalculator::javaSourcePresent;
    private int parallelism = 1;
    private Function<Path, SourceCoverage> sourceCoverage = SourceCoverage::ofJava;

    private Builder() {}

    /**
     * Overrides how a directory is judged to contain analyzable source (used to short-circuit empty
     * codebases to {@code 0.0}). Defaults to "contains Java source". A Kotlin calculator supplies a
     * {@code .kt}/{@code .kts} detector here.
     *
     * @param detector returns {@code true} when the directory has analyzable source
     * @return this builder, for chaining
     */
    public Builder analyzableSource(java.util.function.Predicate<Path> detector) {
      this.analyzableSource = Objects.requireNonNull(detector, "detector");
      return this;
    }

    /**
     * Sets how to find out which source files can be parsed. Defaults to {@link
     * SourceCoverage#ofJava}.
     *
     * @param coverage measures a codebase
     * @return this builder, for chaining
     */
    public Builder sourceCoverage(Function<Path, SourceCoverage> coverage) {
      this.sourceCoverage = Objects.requireNonNull(coverage, "coverage");
      return this;
    }

    /**
     * Registers a metric, keyed by its {@link Metric#getName()}. Its {@link Metric#getWeight()}
     * determines its influence on the overall score. Re-adding a metric with the same name replaces
     * the previous one.
     *
     * @param metric the metric to add (must not be {@code null})
     * @return this builder, for chaining
     * @throws NullPointerException if {@code metric} is {@code null}
     */
    public Builder addMetric(Metric<?> metric) {
      Objects.requireNonNull(metric, "metric");
      metrics.put(metric.getName(), metric);
      return this;
    }

    /**
     * Sets the maximum number of metrics evaluated concurrently. The default is {@code 1}, which
     * preserves serial execution. Values greater than one keep output ordering deterministic by
     * collecting results in metric registration order.
     *
     * @param parallelism max metric workers; must be positive
     * @return this builder, for chaining
     * @throws IllegalArgumentException if {@code parallelism < 1}
     */
    public Builder parallelism(int parallelism) {
      if (parallelism < 1) {
        throw new IllegalArgumentException("parallelism must be positive");
      }
      this.parallelism = parallelism;
      return this;
    }

    /**
     * Builds an immutable calculator from the registered metrics.
     *
     * @return a new {@link MFCQICalculator}
     */
    public MFCQICalculator build() {
      return new MFCQICalculator(this);
    }
  }
}
