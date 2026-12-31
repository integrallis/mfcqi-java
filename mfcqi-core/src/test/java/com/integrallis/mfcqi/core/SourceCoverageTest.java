package com.integrallis.mfcqi.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class SourceCoverageTest {

  @ParameterizedTest
  @ValueSource(
      strings = {
        "record P(int x) { P { x = Math.abs(x); } }",
        "sealed interface S permits A, B {} final class A implements S {} non-sealed class B implements S {}",
        "class C { int f(int i) { return switch (i) { case 1, 2 -> 3; default -> { yield 4; } }; } }",
        "class C { boolean f(Object o) { return o instanceof String s && !s.isEmpty(); } }",
        "class C { int f(Object o) { return switch (o) { case String s when s.isEmpty() -> 0;"
            + " case Integer i -> i; default -> 1; }; } }",
        "record P(int x) { static int f(Object o) { return o instanceof P(int y) ? y : 0; } }",
        "class C { void f(AutoCloseable r) throws Exception { try (r) { r.hashCode(); } } }"
      })
  void acceptsModernSyntax(String source, @TempDir Path tmp) throws Exception {
    Files.writeString(tmp.resolve("C.java"), source);
    assertThat(SourceCoverage.ofJava(tmp).failures()).isEmpty();
  }

  @Test
  void listsFileLineAndReason(@TempDir Path tmp) throws Exception {
    Files.writeString(tmp.resolve("Good.java"), "class Good {}");
    Path pkg = Files.createDirectories(tmp.resolve("pkg"));
    Files.writeString(pkg.resolve("Bad.java"), "class Bad {\n  int f( { }\n}\n");

    SourceCoverage coverage = SourceCoverage.ofJava(tmp);
    assertThat(coverage.discovered()).isEqualTo(2);
    assertThat(coverage.parsed()).isEqualTo(1);
    ParseFailure failure = coverage.failures().get(0);
    assertThat(failure.file()).isEqualTo("pkg/Bad.java");
    assertThat(failure.line()).isEqualTo(2);
    assertThat(failure.reason()).isEqualTo("Parse error. Found \"{\"");
    assertThat(failure).hasToString("pkg/Bad.java:2: " + failure.reason());
  }

  @Test
  void undecodableFileIsAFailureWithoutALine(@TempDir Path tmp) throws Exception {
    Path file = tmp.resolve("Latin.java");
    Files.write(file, new byte[] {'c', (byte) 0xff});

    ParseFailure failure = SourceCoverage.ofJava(file).failures().get(0);
    assertThat(failure.line()).isZero();
    assertThat(failure.toString()).startsWith("Latin.java: unreadable");
  }

  @Test
  void plusAddsCountsAndFailures() {
    SourceCoverage one = new SourceCoverage(3, List.of(new ParseFailure("a", 1, "x")));
    SourceCoverage sum = one.plus(new SourceCoverage(2, List.of(new ParseFailure("b", 0, "y"))));
    assertThat(sum.discovered()).isEqualTo(5);
    assertThat(sum.parsed()).isEqualTo(3);
  }
}
