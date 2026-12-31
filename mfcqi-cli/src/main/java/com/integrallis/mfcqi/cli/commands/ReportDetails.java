package com.integrallis.mfcqi.cli.commands;

import com.integrallis.mfcqi.core.MetricStatus;
import com.integrallis.mfcqi.core.ParseFailure;
import com.integrallis.mfcqi.core.SourceCoverage;
import com.integrallis.mfcqi.metrics.architecture.ArchitectureReport;
import com.integrallis.mfcqi.metrics.architecture.GraphSummary;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** Renders what accompanies the scores in a report: metric statuses and architecture. */
final class ReportDetails {

  private ReportDetails() {}

  /**
   * Adds {@code metric_statuses}, {@code source_files} and {@code architecture} to a JSON report
   * where available.
   */
  static void addTo(
      Map<String, Object> root,
      Map<String, MetricStatus> statuses,
      SourceCoverage coverage,
      ArchitectureReport architecture) {
    if (!statuses.isEmpty()) {
      Map<String, Object> rendered = new LinkedHashMap<>();
      statuses.forEach((name, status) -> rendered.put(name, statusJson(status)));
      root.put("metric_statuses", rendered);
    }
    if (coverage.discovered() > 0) {
      root.put("source_files", coverageJson(coverage));
    }
    if (architecture != null) {
      Map<String, Object> graphs = new LinkedHashMap<>();
      graphs.put("modules", graphJson(architecture.modules()));
      graphs.put("packages", graphJson(architecture.packages()));
      root.put("architecture", graphs);
    }
  }

  private static Map<String, Object> coverageJson(SourceCoverage coverage) {
    List<Map<String, Object>> failed = new ArrayList<>();
    for (ParseFailure failure : coverage.failures()) {
      Map<String, Object> entry = new LinkedHashMap<>();
      entry.put("file", failure.file());
      entry.put("line", failure.line() > 0 ? failure.line() : null);
      entry.put("reason", failure.reason());
      failed.add(entry);
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("discovered", coverage.discovered());
    out.put("parsed", coverage.parsed());
    out.put("failed", failed);
    return out;
  }

  /** Reports unparsed files and unmeasured metrics as SARIF tool notifications. */
  static List<Map<String, Object>> sarifNotifications(
      SourceCoverage coverage, Map<String, MetricStatus> statuses) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (ParseFailure failure : coverage.failures()) {
      Map<String, Object> location = new LinkedHashMap<>();
      location.put("artifactLocation", Map.of("uri", uri(failure.file())));
      if (failure.line() > 0) {
        location.put("region", Map.of("startLine", failure.line()));
      }
      Map<String, Object> notification =
          notification("Not in the score, could not be parsed: " + failure.reason());
      notification.put("locations", List.of(Map.of("physicalLocation", location)));
      out.add(notification);
    }
    statuses.forEach(
        (name, status) -> {
          if (status.isUnavailable()) {
            out.add(notification(name + " was not measured: " + status.error()));
          }
          status.warnings().forEach(warning -> out.add(notification(name + ": " + warning)));
        });
    return out;
  }

  private static Map<String, Object> notification(String text) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("level", "warning");
    out.put("message", Map.of("text", text));
    return out;
  }

  private static String uri(String file) {
    try {
      return new URI(null, null, file, null).toASCIIString();
    } catch (URISyntaxException e) {
      return file;
    }
  }

  /** Puts {@code lines}, each rendered by {@code format}, in front of {@code marker}. */
  static String insertBefore(
      String report, String marker, List<String> lines, UnaryOperator<String> format) {
    int at = report.indexOf(marker);
    String text = lines.stream().map(format).collect(Collectors.joining());
    return report.substring(0, at) + text + report.substring(at);
  }

  /** Wraps {@code lines} in a Markdown code block. */
  static List<String> fenced(List<String> lines) {
    List<String> out = new ArrayList<>(lines);
    out.add(0, "```");
    out.add("```\n");
    return out;
  }

  private static Map<String, Object> graphJson(GraphSummary graph) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("count", graph.count());
    out.put("dependencies", graph.dependencies());
    out.put("cycles", graph.cycles());
    out.put("propagation_cost", Math.round(graph.propagationCost() * 10_000) / 10_000.0);
    return out;
  }

  /** Plain-text dependency structure, listing the largest cycles; empty without a report. */
  static String renderArchitecture(ArchitectureReport report) {
    if (report == null) {
      return "";
    }
    StringBuilder sb = new StringBuilder();
    sb.append("\nArchitecture (informational, not part of the score):\n");
    appendGraph(sb, "Modules", report.modules());
    appendGraph(sb, "Packages", report.packages());
    return sb.toString();
  }

  private static void appendGraph(StringBuilder sb, String label, GraphSummary graph) {
    sb.append(
        String.format(
            Locale.ROOT,
            "  %s: %d, dependency cycles: %d, propagation cost: %.0f%%%n",
            label,
            graph.count(),
            graph.cycles().size(),
            graph.propagationCost() * 100));
    graph.cycles().stream()
        .limit(3)
        .forEach(
            cycle -> {
              int shown = Math.min(5, cycle.size());
              sb.append("    cycle of ").append(cycle.size()).append(": ");
              sb.append(String.join(", ", cycle.subList(0, shown)));
              if (cycle.size() > shown) {
                sb.append(" (+").append(cycle.size() - shown).append(" more)");
              }
              sb.append('\n');
            });
  }

  /** Same shape as the Python edition's {@code metric_statuses} entries. */
  private static Map<String, Object> statusJson(MetricStatus status) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("status", status.status());
    if (!status.isUnavailable()) {
      out.put("normalized_value", status.normalizedValue());
    }
    if (status.rawValue() instanceof Number) {
      out.put("raw_value", status.rawValue());
    }
    if (status.error() != null) {
      out.put("error", status.error());
    }
    if (!status.warnings().isEmpty()) {
      out.put("warnings", status.warnings());
    }
    return out;
  }
}
