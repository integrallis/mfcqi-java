package com.integrallis.mfcqi.metrics.architecture;

/** Dependency structure of a codebase at source-file ("module") and package level. */
public final class ArchitectureReport {

  private final GraphSummary modules;
  private final GraphSummary packages;

  ArchitectureReport(GraphSummary modules, GraphSummary packages) {
    this.modules = modules;
    this.packages = packages;
  }

  /** Dependencies between source files; a Java file corresponds to a Python module. */
  public GraphSummary modules() {
    return modules;
  }

  /** Dependencies between packages. */
  public GraphSummary packages() {
    return packages;
  }
}
