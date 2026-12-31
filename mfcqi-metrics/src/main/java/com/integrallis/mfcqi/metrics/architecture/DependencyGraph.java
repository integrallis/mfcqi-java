package com.integrallis.mfcqi.metrics.architecture;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Directed graph of named nodes with cycle detection and propagation cost. Port of {@code
 * mfcqi/architecture/graph.py}. Self-dependencies are ignored.
 */
final class DependencyGraph {

  private final Map<String, Set<String>> edges = new LinkedHashMap<>();

  void addNode(String node) {
    edges.computeIfAbsent(node, k -> new LinkedHashSet<>());
  }

  void addDependency(String source, String target) {
    addNode(source);
    addNode(target);
    if (!source.equals(target)) {
      edges.get(source).add(target);
    }
  }

  GraphSummary summarize() {
    List<List<String>> components = stronglyConnectedComponents();
    List<List<String>> cycles = new ArrayList<>();
    for (List<String> component : components) {
      if (component.size() > 1) {
        List<String> cycle = new ArrayList<>(component);
        cycle.sort(Comparator.naturalOrder());
        cycles.add(cycle);
      }
    }
    cycles.sort(
        Comparator.<List<String>>comparingInt(cycle -> -cycle.size())
            .thenComparing(cycle -> cycle.get(0)));
    int count = edges.size();
    int dependencies = edges.values().stream().mapToInt(Set::size).sum();
    double cost = count > 1 ? reachablePairs(components) / ((double) count * count) : 0.0;
    return new GraphSummary(count, dependencies, cycles, cost);
  }

  /**
   * Counts (source, target) pairs connected by a path, each node reaching itself. Relies on
   * components being ordered dependencies-first.
   */
  private long reachablePairs(List<List<String>> components) {
    Map<String, Integer> bit = new HashMap<>();
    for (String node : edges.keySet()) {
      bit.put(node, bit.size());
    }
    Map<String, BitSet> reachable = new HashMap<>();
    long pairs = 0;
    for (List<String> component : components) {
      BitSet members = new BitSet(edges.size());
      for (String node : component) {
        members.set(bit.get(node));
        for (String target : edges.get(node)) {
          BitSet known = reachable.get(target);
          if (known != null) {
            members.or(known);
          }
        }
      }
      for (String node : component) {
        reachable.put(node, members);
      }
      pairs += (long) component.size() * members.cardinality();
    }
    return pairs;
  }

  /** Tarjan's algorithm, iterative so that long dependency chains cannot overflow the stack. */
  private List<List<String>> stronglyConnectedComponents() {
    Map<String, Integer> index = new HashMap<>();
    Map<String, Integer> low = new HashMap<>();
    Deque<String> open = new ArrayDeque<>();
    Set<String> isOpen = new LinkedHashSet<>();
    List<List<String>> components = new ArrayList<>();

    for (String root : edges.keySet()) {
      if (index.containsKey(root)) {
        continue;
      }
      Deque<String> path = new ArrayDeque<>();
      Deque<Iterator<String>> pending = new ArrayDeque<>();
      path.push(root);
      while (!path.isEmpty()) {
        String node = path.peek();
        if (!index.containsKey(node)) {
          low.put(node, index.size());
          index.put(node, index.size());
          open.push(node);
          isOpen.add(node);
          pending.push(edges.get(node).iterator());
        }
        Iterator<String> targets = pending.peek();
        boolean descended = false;
        while (targets.hasNext() && !descended) {
          String target = targets.next();
          if (!index.containsKey(target)) {
            path.push(target);
            descended = true;
          } else if (isOpen.contains(target)) {
            low.merge(node, index.get(target), Math::min);
          }
        }
        if (descended) {
          continue;
        }
        path.pop();
        pending.pop();
        if (!path.isEmpty()) {
          low.merge(path.peek(), low.get(node), Math::min);
        }
        if (low.get(node).equals(index.get(node))) {
          List<String> component = new ArrayList<>();
          String member;
          do {
            member = open.pop();
            isOpen.remove(member);
            component.add(member);
          } while (!member.equals(node));
          components.add(component);
        }
      }
    }
    return components;
  }
}
