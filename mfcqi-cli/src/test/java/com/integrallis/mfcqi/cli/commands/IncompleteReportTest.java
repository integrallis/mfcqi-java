package com.integrallis.mfcqi.cli.commands;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.integrallis.mfcqi.cli.Main;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import picocli.CommandLine;

@Tag("unit")
class IncompleteReportTest {

  @TempDir Path tmp;

  @BeforeEach
  void writeSources() throws Exception {
    Files.writeString(tmp.resolve("Good.java"), "class Good {}");
    Files.writeString(tmp.resolve("Not Good.java"), "class Bad {\n  int f( { }\n}\n");
  }

  private String report(String format) throws Exception {
    Path out = tmp.resolve("report.out");
    int code =
        new CommandLine(new Main())
            .execute(
                "analyze", tmp.toString(), "--skip-llm", "--format", format, "--output", "" + out);
    assertThat(code).isZero();
    return Files.readString(out);
  }

  @ParameterizedTest
  @ValueSource(strings = {"terminal", "markdown", "html"})
  void textReportsSayWhatIsMissing(String format) throws Exception {
    assertThat(report(format))
        .contains("Incomplete: 1 of 2 files could not be parsed")
        .contains("Not Good.java:2: ");
  }

  @Test
  void completeAnalysisHasNoWarning() throws Exception {
    Files.delete(tmp.resolve("Not Good.java"));
    assertThat(report("terminal")).doesNotContain("Incomplete: ");
    assertThat(report("markdown")).doesNotContain("```");
  }

  @Test
  void jsonAndSarifExposeTheFailures() throws Exception {
    JsonNode files = new ObjectMapper().readTree(report("json")).get("source_files");
    assertThat(files.get("discovered").asInt()).isEqualTo(2);
    assertThat(files.get("parsed").asInt()).isEqualTo(1);
    assertThat(files.at("/failed/0/line").asInt()).isEqualTo(2);

    JsonNode location =
        new ObjectMapper()
            .readTree(report("sarif"))
            .at("/runs/0/invocations/0/toolExecutionNotifications/0/locations/0/physicalLocation");
    assertThat(location.at("/artifactLocation/uri").asText()).isEqualTo("Not%20Good.java");
    assertThat(location.at("/region/startLine").asInt()).isEqualTo(2);
  }

  @Test
  void badgeWarnsOnStderrOnly() {
    java.io.PrintStream out = System.out;
    java.io.PrintStream err = System.err;
    java.io.ByteArrayOutputStream badge = new java.io.ByteArrayOutputStream();
    java.io.ByteArrayOutputStream warning = new java.io.ByteArrayOutputStream();
    System.setOut(new java.io.PrintStream(badge, true, java.nio.charset.StandardCharsets.UTF_8));
    System.setErr(new java.io.PrintStream(warning, true, java.nio.charset.StandardCharsets.UTF_8));
    try {
      new CommandLine(new Main()).execute("badge", tmp.toString());
    } finally {
      System.setOut(out);
      System.setErr(err);
    }
    assertThat(badge.toString(java.nio.charset.StandardCharsets.UTF_8))
        .contains("https://img.shields.io/")
        .doesNotContain("Incomplete: ");
    assertThat(warning.toString(java.nio.charset.StandardCharsets.UTF_8))
        .contains("Incomplete: 1 of 2 files could not be parsed");
  }
}
