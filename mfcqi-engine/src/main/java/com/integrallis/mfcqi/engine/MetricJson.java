package com.integrallis.mfcqi.engine;

import com.integrallis.mfcqi.core.MFCQICalculator;
import com.integrallis.mfcqi.core.SourceCoverage;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Minimal JSON serialization for the metric map, shared by the Gradle and Maven plugins. */
public final class MetricJson {

  private MetricJson() {}

  /** Serialize a metric-name → score map as a stable JSON object. */
  public static String of(Map<String, Double> metrics) {
    StringBuilder sb = new StringBuilder("{\n");
    int i = 0;
    for (Map.Entry<String, Double> entry : metrics.entrySet()) {
      sb.append("  \"")
          .append(escape(entry.getKey()))
          .append("\": ")
          .append(String.format(Locale.ROOT, "%.6f", entry.getValue()));
      if (++i < metrics.size()) {
        sb.append(',');
      }
      sb.append('\n');
    }
    return sb.append("}\n").toString();
  }

  /**
   * Serialize the scores with what they are missing: {@code source_files} counts and failures, and
   * {@code unavailable_metrics}.
   */
  public static String of(Map<String, Double> metrics, MFCQICalculator calculator) {
    SourceCoverage coverage = calculator.lastSourceCoverage();
    String failed =
        coverage.failures().stream()
            .map(
                failure ->
                    String.format(
                        Locale.ROOT,
                        "{\"file\": \"%s\", \"line\": %s, \"reason\": \"%s\"}",
                        escape(failure.file()),
                        failure.line() > 0 ? String.valueOf(failure.line()) : "null",
                        escape(failure.reason())))
            .collect(Collectors.joining(", ", "[", "]"));
    String unavailable =
        calculator.unavailableMetrics().stream()
            .map(name -> '"' + escape(name) + '"')
            .collect(Collectors.joining(", ", "[", "]"));
    String scores = of(metrics);
    return scores.substring(0, scores.lastIndexOf("\n}"))
        + String.format(
            Locale.ROOT,
            ",%n  \"source_files\": {\"discovered\": %d, \"parsed\": %d, \"failed\": %s},%n",
            coverage.discovered(),
            coverage.parsed(),
            failed)
        + "  \"unavailable_metrics\": "
        + unavailable
        + "\n}\n";
  }

  private static String escape(String value) {
    StringBuilder out = new StringBuilder();
    for (char c : value.toCharArray()) {
      if (c == '"' || c == '\\') {
        out.append('\\').append(c);
      } else if (c < ' ') {
        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
      } else {
        out.append(c);
      }
    }
    return out.toString();
  }
}
