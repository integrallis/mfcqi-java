package com.integrallis.mfcqi.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.integrallis.mfcqi.core.MFCQICalculator;
import com.integrallis.mfcqi.core.ParseFailure;
import com.integrallis.mfcqi.metrics.CyclomaticComplexity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
class IncompleteAnalysisTest {

  @Test
  void mixedCodebaseReportsBothLanguages(@TempDir Path tmp) throws Exception {
    Files.writeString(tmp.resolve("Good.java"), "class Good {}");
    Files.writeString(tmp.resolve("Bad.java"), "class {");
    Files.writeString(tmp.resolve("Bad.kt"), "package a\nclass Bad {\n  fun f( = 3\n}\n");

    MFCQICalculator calculator = MFCQIDefaults.calculatorFor(tmp);
    assertThat(calculator.calculate(tmp)).isPositive();
    assertThat(calculator.lastSourceCoverage().discovered()).isEqualTo(3);
    assertThat(
            calculator.lastSourceCoverage().failures().stream()
                .map(ParseFailure::file)
                .collect(Collectors.toList()))
        .containsExactly("Bad.java", "Bad.kt");

    String json = MetricJson.of(calculator.detailedMetrics(tmp), calculator);
    assertThat(json)
        .contains("\"mfcqi_score\": ")
        .contains("\"source_files\": {\"discovered\": 3, \"parsed\": 1, \"failed\": [{\"file\"")
        .contains("\"unavailable_metrics\": []");
  }

  @Test
  void kotlinThatDoesNotParseScoresZero(@TempDir Path tmp) throws Exception {
    Files.writeString(tmp.resolve("Bad.kt"), "class Bad {\n  fun f( = 3\n}\n");
    assertThat(MFCQIDefaults.calculatorFor(tmp).calculate(tmp)).isZero();
  }

  @Test
  void methodsInModernSyntaxAreMeasured(@TempDir Path tmp) throws Exception {
    Files.writeString(
        tmp.resolve("P.java"),
        "record P(int x) {\n"
            + "  int f(Object o) {\n"
            + "    if (o instanceof String s && !s.isEmpty()) { return 1; }\n"
            + "    return o == null ? 0 : 2;\n"
            + "  }\n"
            + "}\n");
    assertThat(new CyclomaticComplexity().extract(tmp)).isGreaterThan(2.0);
  }
}
