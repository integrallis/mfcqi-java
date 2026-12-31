package com.integrallis.mfcqi.metrics.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class ArchitectureAnalyzerTest {

  @TempDir Path root;

  private static GraphSummary graph(String... edges) {
    DependencyGraph graph = new DependencyGraph();
    for (String edge : edges) {
      graph.addDependency(edge.substring(0, 1), edge.substring(1));
    }
    return graph.summarize();
  }

  private void write(String path, String source) throws Exception {
    Path file = root.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, source);
  }

  private ArchitectureReport analyze() {
    return ArchitectureAnalyzer.analyze(root).orElseThrow();
  }

  @Test
  void graph_chainHasNoCycle() {
    GraphSummary summary = graph("ab", "bc");
    assertThat(summary.cycles()).isEmpty();
    assertThat(summary.propagationCost()).isCloseTo(6.0 / 9, within(1e-9));
  }

  @Test
  void graph_separateAndNestedCyclesAreGrouped() {
    GraphSummary summary = graph("ab", "bc", "ca", "bd", "db", "ce", "ef", "fe", "gg");
    assertThat(summary.cycles()).containsExactly(List.of("a", "b", "c", "d"), List.of("e", "f"));
    assertThat(summary.dependencies()).isEqualTo(8);
    assertThat(summary.propagationCost()).isCloseTo((4 * 6 + 2 * 2 + 1) / 49.0, within(1e-9));
  }

  @Test
  void graph_longChainDoesNotOverflow() {
    DependencyGraph graph = new DependencyGraph();
    for (int i = 0; i < 20_000; i++) {
      graph.addDependency("n" + i, "n" + (i + 1));
    }
    assertThat(graph.summarize().cycles()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "import q.B; class A { B b; }",
        "import q.*; class A { B b; }",
        "class A { q.B b; }",
        "import static q.B.run; class A {}",
        "import static q.B.*; class A {}",
        "import q.B.Inner; class A {}",
        "import q.*; class A { void f() { B.run(); } }",
        "import q.*; @B class A {}",
        "class A { Object o = q.B.RUN; }"
      })
  void analyze_resolvesEveryWayToReferToAType(String source) throws Exception {
    write("p/A.java", "package p; " + source);
    write("q/B.java", "package q; class B { p.A a; }");
    assertThat(analyze().modules().cycles()).containsExactly(List.of("p.A", "q.B"));
    assertThat(analyze().packages().cycles()).containsExactly(List.of("p", "q"));
  }

  @Test
  void analyze_samePackageTypesNeedNoImport() throws Exception {
    write("p/A.java", "package p; class A { B b; }");
    write("p/B.java", "package p; class B { A a; }");
    assertThat(analyze().modules().cycles()).containsExactly(List.of("p.A", "p.B"));
    assertThat(analyze().packages().count()).isEqualTo(1);
    assertThat(analyze().packages().cycles()).isEmpty();
  }

  @Test
  void analyze_shadowedNamesAreNotDependencies() throws Exception {
    write("p/B.java", "package p; class B {}");
    write("p/Imported.java", "package p; import java.util.B; class Imported { B b; }");
    write("p/Nested.java", "package p; class Nested { B b; class B {} }");
    write("p/Generic.java", "package p; class Generic<B> { B b; }");
    assertThat(analyze().modules().dependencies()).isZero();
  }

  @Test
  void analyze_packageCycleWithoutModuleCycle() throws Exception {
    write("p/A.java", "package p; class A { q.B b; }");
    write("p/C.java", "package p; class C {}");
    write("q/B.java", "package q; class B { p.C c; }");
    write("q/package-info.java", "package q;");
    assertThat(analyze().modules().cycles()).isEmpty();
    assertThat(analyze().modules().count()).isEqualTo(3);
    assertThat(analyze().packages().cycles()).containsExactly(List.of("p", "q"));
  }

  @Test
  void analyze_defaultPackageAndMissingSources() throws Exception {
    assertThat(ArchitectureAnalyzer.analyze(root)).isEmpty();
    assertThat(ArchitectureAnalyzer.analyze(null)).isEmpty();
    write("A.java", "class A {}");
    assertThat(analyze().modules().propagationCost()).isZero();
    assertThat(ArchitectureAnalyzer.analyze(root.resolve("A.java"))).isEmpty();
  }
}
