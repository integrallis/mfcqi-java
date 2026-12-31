package com.integrallis.mfcqi.depssecurity;

import com.integrallis.mfcqi.core.Metric;
import com.integrallis.mfcqi.core.MetricUnavailableException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Dependency Security metric — counts CVE-impacted dependencies, weighted, then exponentially
 * normalized.
 *
 * <p>Direct port of {@code mfcqi/metrics/dependency_security.py:DependencySecurityMetric}. The
 * Python implementation walks all dependency files (requirements.txt, pyproject.toml, etc.), scans
 * each via {@code pip-audit}, and assigns a uniform weight of 2.0 per vulnerability before applying
 * {@code exp(-count/5.0)}. Java equivalence:
 *
 * <ul>
 *   <li>Dependency discovery: Maven {@code pom.xml} + Gradle scripts and version catalogs via
 *       {@link DependencyExtractor}. A dependency several modules declare counts once
 *   <li>Vulnerability lookup: pluggable {@link VulnerabilityScanner}; defaults to {@link
 *       OsvVulnerabilityScanner} so the metric actually scans dependencies via the public OSV.dev
 *       API (no API key required), matching the behavior of the Python source's {@code pip-audit}
 *       integration. Use {@link OfflineNoOpScanner} explicitly for reproducible offline tests.
 *   <li>Per-vulnerability weight: 2.0 (verbatim)
 *   <li>Normalization: {@code 0 -> 1.0; else exp(-count/5.0)} (verbatim)
 *   <li>Weight: 0.75 (verbatim)
 *   <li>Name: {@code "Dependency Security"} (verbatim)
 * </ul>
 */
public final class DependencySecurityMetric extends Metric<Double> {

  /** Per-vulnerability weight — verbatim from Python's {@code MEDIUM severity weight}. */
  static final double VULN_WEIGHT = 2.0;

  /** Normalization decay constant — verbatim from Python's {@code threshold = 5.0}. */
  static final double DECAY_THRESHOLD = 5.0;

  private static final int MAX_CONSECUTIVE_FAILURES = 3;

  private static final int MAX_CONCURRENT_LOOKUPS = 8;

  private static final int MAX_LISTED = 3;

  private final VulnerabilityScanner scanner;
  private volatile List<String> warnings = List.of();

  /** Creates a metric backed by the default {@link OsvVulnerabilityScanner}. */
  public DependencySecurityMetric() {
    this(new OsvVulnerabilityScanner());
  }

  /**
   * Creates a metric backed by the supplied scanner.
   *
   * @param scanner the vulnerability scanner each dependency is dispatched to
   */
  public DependencySecurityMetric(VulnerabilityScanner scanner) {
    this.scanner = Objects.requireNonNull(scanner, "scanner");
  }

  /**
   * The {@link VulnerabilityScanner} this metric will dispatch each dependency to.
   *
   * @return the scanner
   */
  public VulnerabilityScanner scanner() {
    return scanner;
  }

  @Override
  protected boolean validateCodebase(Path codebase) {
    return codebase != null
        && (java.nio.file.Files.isDirectory(codebase)
            || java.nio.file.Files.isRegularFile(codebase));
  }

  @Override
  public Double extract(Path codebase) {
    warnings = List.of();
    DeclaredDependencies declared = DependencyExtractor.extract(codebase);
    List<Dependency> deps = declared.resolved();
    List<String> unresolved = declared.unresolved();
    if (deps.isEmpty() && !unresolved.isEmpty()) {
      throw new MetricUnavailableException(
          "no dependency has a known version: " + some(unresolved));
    }
    if (deps.isEmpty()) {
      // Mirrors Python: `if not dependency_files: return 0.0`. No deps to scan = no risk surface.
      return 0.0;
    }
    List<String> failures = new ArrayList<>();
    double weighted = VULN_WEIGHT * countVulnerabilities(deps, failures);
    List<String> problems = new ArrayList<>();
    if (!failures.isEmpty()) {
      problems.add("dependency scan failed for " + some(failures));
    }
    if (!unresolved.isEmpty()) {
      problems.add("not checked because the version is unknown: " + some(unresolved));
    }
    warnings = List.copyOf(problems);
    if (weighted == 0.0 && !failures.isEmpty()) {
      // An unfinished scan is no evidence that the dependencies are safe.
      throw new MetricUnavailableException("dependency scan failed; " + failures.get(0));
    }
    return weighted;
  }

  /** Looks the dependencies up concurrently; a scan is mostly waiting for the network. */
  private int countVulnerabilities(List<Dependency> dependencies, List<String> failures) {
    AtomicInteger consecutiveFailures = new AtomicInteger();
    ExecutorService executor =
        Executors.newFixedThreadPool(
            Math.min(MAX_CONCURRENT_LOOKUPS, dependencies.size()),
            task -> {
              Thread thread = new Thread(task, "mfcqi-dependency-scan");
              thread.setDaemon(true);
              return thread;
            });
    try {
      Map<Dependency, Future<Integer>> lookups = new LinkedHashMap<>();
      for (Dependency dependency : dependencies) {
        lookups.put(dependency, executor.submit(() -> lookUp(dependency, consecutiveFailures)));
      }
      int count = 0;
      for (Map.Entry<Dependency, Future<Integer>> lookup : lookups.entrySet()) {
        try {
          count += lookup.getValue().get();
        } catch (ExecutionException e) {
          if (!(e.getCause() instanceof VulnerabilityScanException)) {
            throw new IllegalStateException("Dependency scan crashed", e.getCause());
          }
          failures.add(lookup.getKey() + ": " + e.getCause().getMessage());
        }
      }
      return count;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new MetricUnavailableException("dependency scan was interrupted");
    } finally {
      executor.shutdownNow();
    }
  }

  private int lookUp(Dependency dependency, AtomicInteger consecutiveFailures) {
    if (consecutiveFailures.get() >= MAX_CONSECUTIVE_FAILURES) {
      // The service is down; do not wait for a timeout per dependency.
      throw new VulnerabilityScanException("skipped after repeated failures", null);
    }
    try {
      int count = scanner.scan(dependency).size();
      consecutiveFailures.set(0);
      return count;
    } catch (VulnerabilityScanException e) {
      consecutiveFailures.incrementAndGet();
      throw e;
    }
  }

  private static String some(List<String> items) {
    String shown = String.join(", ", items.subList(0, Math.min(MAX_LISTED, items.size())));
    return items.size() > MAX_LISTED
        ? shown + " (+" + (items.size() - MAX_LISTED) + " more)"
        : shown;
  }

  @Override
  public List<String> warnings() {
    return warnings;
  }

  @Override
  public double normalize(Double value) {
    // Verbatim port: `if value == 0.0: return 1.0` then `return exp(-value/5.0)`.
    if (value == null || value == 0.0) {
      return 1.0;
    }
    return Math.max(0.0, Math.min(1.0, Math.exp(-value / DECAY_THRESHOLD)));
  }

  @Override
  public double getWeight() {
    return 0.75;
  }

  @Override
  public String getName() {
    return "Dependency Security";
  }
}
