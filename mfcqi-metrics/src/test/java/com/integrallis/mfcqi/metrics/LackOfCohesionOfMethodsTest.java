package com.integrallis.mfcqi.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
class LackOfCohesionOfMethodsTest {

  private final LackOfCohesionOfMethods metric = new LackOfCohesionOfMethods();

  @Test
  void weightAndNameMatchPythonReference() {
    assertThat(metric.getWeight()).isEqualTo(0.50);
    assertThat(metric.getName()).isEqualTo("Lack of Cohesion of Methods");
  }

  @Test
  void normalize_followsPythonPiecewise() {
    assertThat(metric.normalize(1.0)).isEqualTo(1.0);
    assertThat(metric.normalize(3.0)).isCloseTo(0.7, within(1e-9));
    assertThat(metric.normalize(6.0)).isCloseTo(0.4, within(1e-9));
    assertThat(metric.normalize(12.0)).isEqualTo(0.0);
  }

  @Test
  void extract_emptyCodebaseHasZero(@TempDir Path tmp) {
    assertThat(metric.extract(tmp)).isEqualTo(0.0);
  }

  @Test
  void extract_singleMethodClassHasZeroLcom(@TempDir Path tmp) throws Exception {
    Path src = Files.createDirectories(tmp.resolve("src/main/java"));
    Files.writeString(src.resolve("A.java"), "public class A { public int v() { return 1; } }");
    // Python: <=1 method => return 0.0 (perfect cohesion).
    assertThat(metric.extract(tmp)).isEqualTo(0.0);
  }

  private static final String RELATED = "int a() { return x + 1; } int b() { return x + 2; }\n";
  private static final String UNRELATED =
      "int c() { return y + 1; } int d(int v) { return v + 1; }\n";

  private double lcom(Path tmp, String body) throws Exception {
    Files.writeString(tmp.resolve("A.java"), "class A { int x; int y;\n" + body + "}");
    return metric.extract(tmp);
  }

  @Test
  void extract_methodsSharingAFieldAreOneGroup(@TempDir Path tmp) throws Exception {
    assertThat(lcom(tmp, RELATED)).isEqualTo(1.0);
  }

  @Test
  void extract_methodsSharingNothingAreSeparateGroups(@TempDir Path tmp) throws Exception {
    assertThat(lcom(tmp, UNRELATED)).isEqualTo(2.0);
    assertThat(lcom(tmp, RELATED + UNRELATED)).isEqualTo(3.0);
  }

  @Test
  void extract_callingAMethodRelatesCallerAndCallee(@TempDir Path tmp) throws Exception {
    assertThat(lcom(tmp, "int a() { return b(1); } int b(int v) { return v + 1; }")).isEqualTo(1.0);
    assertThat(lcom(tmp, "Object a() { return f(this::b); } int b(int v) { return v + 1; }"))
        .isEqualTo(1.0);
  }

  @Test
  void extract_groupsMergeWhenALaterMethodJoinsThem(@TempDir Path tmp) throws Exception {
    assertThat(lcom(tmp, RELATED + "int c() { return y + 1; } int d() { return x + y; }"))
        .isEqualTo(1.0);
  }

  @Test
  void extract_accessorsRelateMethodsButAreNotGroups(@TempDir Path tmp) throws Exception {
    String accessors = "int getX() { return x; } void setY(int y) { this.y = y; }";
    assertThat(lcom(tmp, accessors + "int a() { return getX() + 1; } int b() { return x + 2; }"))
        .isEqualTo(1.0);
  }

  @Test
  void extract_ignoresMethodsWithoutBearingOnCohesion(@TempDir Path tmp) throws Exception {
    String ignored =
        "String name() { return \"a\"; } void stub() { throw new RuntimeException(); }\n"
            + "void empty() {} abstract void none(); static int s(int v) { return v + 1; }\n"
            + "public String toString() { return 1 + \"\"; } @Test void checks() { s(1 + 1); }\n";
    assertThat(lcom(tmp, RELATED + ignored)).isEqualTo(1.0);
  }

  @Test
  void extract_inheritedMethodsRelateTheirCallers(@TempDir Path tmp) throws Exception {
    Files.writeString(
        tmp.resolve("A.java"),
        "class A extends B { int a() { return up() + 1; } int b() { return up() + 2; } }");
    assertThat(metric.extract(tmp)).isEqualTo(1.0);
  }

  @Test
  void extract_smallClassesDoNotDiluteAnIncohesiveOne(@TempDir Path tmp) throws Exception {
    for (int i = 0; i < 9; i++) {
      Files.writeString(
          tmp.resolve("S" + i + ".java"), "class S" + i + " { int a() { return 1 + 1; } }");
    }
    assertThat(lcom(tmp, UNRELATED)).isEqualTo(2.0);
  }
}
