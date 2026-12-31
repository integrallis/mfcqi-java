package com.integrallis.mfcqi.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.integrallis.mfcqi.metrics.architecture.ArchitectureAnalyzer;
import com.integrallis.mfcqi.metrics.architecture.ArchitectureReport;
import com.integrallis.mfcqi.metrics.architecture.GraphSummary;
import java.net.URL;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Scores Java translations of small Python programs and compares them with the Python edition's
 * scores for the originals. {@code parity/expected.json} is a verbatim copy of the file generated
 * by {@code tests/test_cross_language_parity.py} in mfcqi-python.
 */
@Tag("unit")
class CrossLanguageParityTest {

  private static final double TOTAL_TOLERANCE = 0.03;
  private static final double METRIC_TOLERANCE = 0.15;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "clean",
        "cyclic",
        "godclass",
        "hier",
        "incohesive",
        "insecure",
        "nested",
        "split",
        "stdlib"
      })
  void equivalentCodeScoresAlike(String name) throws Exception {
    JsonNode expected = expected(name);
    Map<String, Double> actual = score(name);
    assertThat(actual).hasSize(expected.size());
    assertMetricsAgree(expected, actual);
    assertThat(actual.get("mfcqi_score"))
        .isCloseTo(expected.get("mfcqi_score").asDouble(), within(TOTAL_TOLERANCE));
  }

  /**
   * Kotlin translations; only the metrics that count the same constructs in all three languages.
   */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "clean",
        "godclass",
        "hier",
        "incohesive",
        "insecure",
        "nested",
        "procedural",
        "split",
        "stdlib"
      })
  void kotlinVolumeAndMaintainabilityAgree(String name) throws Exception {
    JsonNode expected = expected(name);
    Path source =
        Path.of(CrossLanguageParityTest.class.getResource("/parity-kotlin/" + name).toURI());
    Map<String, Double> actual = MFCQIDefaults.kotlinCalculator().detailedMetrics(source);
    for (String metric : List.of("Halstead Volume", "Maintainability Index")) {
      assertThat(actual.get(metric))
          .as(metric)
          .isCloseTo(expected.get(pythonKey(metric)).asDouble(), within(0.05));
    }
  }

  /**
   * Python drops the OO metrics for procedural code while Java always applies all fifteen, so the
   * totals differ by design. The metrics both editions apply must still agree.
   */
  @ParameterizedTest
  @ValueSource(strings = "procedural")
  void sharedMetricsAgreeForProceduralCode(String name) throws Exception {
    assertMetricsAgree(expected(name), score(name));
  }

  /** Names differ only in case: a Java file {@code Order} is a Python module {@code order}. */
  @Test
  void dependencyGraphsAreIdentical() throws Exception {
    JsonNode expected = new ObjectMapper().readTree(resource("architecture.json"));
    ArchitectureReport actual =
        ArchitectureAnalyzer.analyze(Path.of(resource("cyclic").toURI())).orElseThrow();
    assertGraphsEqual(expected.get("modules"), actual.modules());
    assertGraphsEqual(expected.get("packages"), actual.packages());
  }

  private static void assertGraphsEqual(JsonNode expected, GraphSummary actual) {
    assertThat(actual.count()).isEqualTo(expected.get("count").asInt());
    assertThat(actual.dependencies()).isEqualTo(expected.get("dependencies").asInt());
    assertThat(actual.cycles().toString().toLowerCase(Locale.ROOT).replace(" ", ""))
        .isEqualTo(expected.get("cycles").toString().replace("\"", ""));
    assertThat(actual.propagationCost())
        .isCloseTo(expected.get("propagation_cost").asDouble(), within(1e-4));
  }

  private static void assertMetricsAgree(JsonNode expected, Map<String, Double> actual) {
    int compared = 0;
    for (Map.Entry<String, Double> e : actual.entrySet()) {
      JsonNode python = expected.get(pythonKey(e.getKey()));
      if (python != null && !"mfcqi_score".equals(e.getKey())) {
        assertThat(e.getValue())
            .as(e.getKey())
            .isCloseTo(python.asDouble(), within(METRIC_TOLERANCE));
        compared++;
      }
    }
    assertThat(compared).isGreaterThanOrEqualTo(10);
  }

  private static JsonNode expected(String name) throws Exception {
    return new ObjectMapper().readTree(resource("expected.json")).get(name);
  }

  private static Map<String, Double> score(String name) throws Exception {
    return MFCQIDefaults.calculator().detailedMetrics(Path.of(resource(name).toURI()));
  }

  private static URL resource(String name) {
    return CrossLanguageParityTest.class.getResource("/parity/" + name);
  }

  private static String pythonKey(String javaName) {
    String key = javaName.toLowerCase(Locale.ROOT).replace(' ', '_');
    switch (key) {
      case "coupling_between_objects":
        return "cbo";
      case "lack_of_cohesion_of_methods":
        return "lcom";
      default:
        return key;
    }
  }
}
