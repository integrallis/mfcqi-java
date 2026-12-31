package com.integrallis.mfcqi.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.javaparser.ParseProblemException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class JavaSourceParserTest {

  @Test
  void parse_acceptsModernSyntax() {
    String source =
        "sealed interface S permits P {}\n"
            + "record P(int x) implements S {\n"
            + "  String f(Object o) {\n"
            + "    if (o instanceof String t) { return t; }\n"
            + "    return switch (x) { case 1 -> \"a\"; default -> \"\"\"\n      b\"\"\"; };\n"
            + "  }\n"
            + "}\n";
    assertThat(JavaSourceParser.parse(source).getTypes()).hasSize(2);
  }

  @Test
  void parse_rejectsInvalidSource() {
    assertThatThrownBy(() -> JavaSourceParser.parse("not java"))
        .isInstanceOf(ParseProblemException.class);
  }
}
