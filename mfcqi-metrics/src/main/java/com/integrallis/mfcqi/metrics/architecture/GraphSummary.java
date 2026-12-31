package com.integrallis.mfcqi.metrics.architecture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Measurements of one dependency graph (modules or packages). */
public final class GraphSummary {

  private final int count;
  private final int dependencies;
  private final List<List<String>> cycles;
  private final double propagationCost;

  GraphSummary(int count, int dependencies, List<List<String>> cycles, double propagationCost) {
    this.count = count;
    this.dependencies = dependencies;
    this.cycles = Collections.unmodifiableList(new ArrayList<>(cycles));
    this.propagationCost = propagationCost;
  }

  /** Number of nodes. */
  public int count() {
    return count;
  }

  /** Number of distinct directed dependencies between nodes. */
  public int dependencies() {
    return dependencies;
  }

  /**
   * Groups of nodes that all depend on each other, directly or indirectly (strongly connected
   * components of two or more), largest first.
   */
  public List<List<String>> cycles() {
    return cycles;
  }

  /**
   * Average fraction of nodes reachable from a node, counting itself: the share of the system a
   * change can touch. {@code 0.0} for fewer than two nodes.
   */
  public double propagationCost() {
    return propagationCost;
  }
}
