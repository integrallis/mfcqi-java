package com.integrallis.mfcqi.kotlin.internal

import com.integrallis.mfcqi.smells.Smell
import com.integrallis.mfcqi.smells.SmellCategory
import com.integrallis.mfcqi.smells.SmellDetector
import com.integrallis.mfcqi.smells.SmellSeverity
import java.nio.file.Path

/**
 * Test smells, with the smell types and thresholds of the Java edition's `JavaTestSmellDetector`.
 * Assertions are calls named `assert...`, `should...`, or `verify...`, including infix ones, so
 * kotlin.test, JUnit, AssertJ, Kotest, and MockK tests are recognized.
 */
internal class KotlinTestSmellDetector : SmellDetector {

  override fun name(): String = "kotlin-test-smells"

  override fun detect(codebase: Path): List<Smell> =
    PmdKotlinAnalysis.analyze(codebase).files.flatMap { file ->
      file
        .nodes("FunctionDeclaration")
        .filter { function -> function.annotationNames().any { it in TEST_ANNOTATIONS } }
        .flatMap { smells(it, "${file.path}:${it.beginLine}") }
    }

  private fun smells(test: KotlinNodeFact, location: String): List<Smell> {
    val body = test.child("FunctionBody") ?: return emptyList()
    val calls = body.calls().toList()
    val assertions = calls.filter { isAssertion(it.name) }
    val infix =
      body.descendants().count { call ->
        call.type == "InfixFunctionCall" && call.children.any { isAssertion(it.text) }
      }
    val count = assertions.size + infix
    val lines = body.text.lineSequence().count()
    fun smell(name: String, severity: SmellSeverity, detail: String) =
      Smell(
        name.uppercase().replace(' ', '_'),
        name,
        SmellCategory.TEST,
        severity,
        location,
        name(),
        "Test '${test.declaredName()}' $detail.",
      )

    return listOfNotNull(
      smell("Assertion Roulette", SmellSeverity.MEDIUM, "has $count assertions, most unexplained")
        .takeIf { count >= ROULETTE_ASSERTIONS && assertions.count(::hasMessage) < count / 2 },
      smell("Empty Test", SmellSeverity.HIGH, "has no assertions").takeIf { count == 0 },
      smell("Long Test", SmellSeverity.MEDIUM, "is $lines lines long").takeIf {
        lines >= LONG_TEST_LINES
      },
      smell("Sleepy Test", SmellSeverity.HIGH, "calls sleep").takeIf {
        calls.any { it.name == "sleep" }
      },
      smell("Redundant Print", SmellSeverity.LOW, "prints").takeIf {
        calls.any { it.name == "print" || it.name == "println" }
      },
    )
  }

  private fun isAssertion(name: String): Boolean = ASSERTION_PREFIXES.any(name::startsWith)

  private fun hasMessage(call: KotlinCall): Boolean =
    call.arguments >= if (call.name in SINGLE_VALUE_ASSERTIONS) 2 else 3

  private companion object {
    const val ROULETTE_ASSERTIONS = 4
    const val LONG_TEST_LINES = 50
    val TEST_ANNOTATIONS = setOf("Test", "ParameterizedTest", "RepeatedTest")
    val ASSERTION_PREFIXES = listOf("assert", "should", "verify")
    val SINGLE_VALUE_ASSERTIONS = setOf("assertTrue", "assertFalse", "assertNull", "assertNotNull")
  }
}
