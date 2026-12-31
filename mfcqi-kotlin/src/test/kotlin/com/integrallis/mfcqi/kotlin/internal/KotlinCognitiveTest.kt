package com.integrallis.mfcqi.kotlin.internal

import java.nio.file.Files
import java.nio.file.Path
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class KotlinCognitiveTest {

  @TempDir lateinit var dir: Path

  private fun complexity(body: String): Int {
    Files.writeString(dir.resolve("A.kt"), "fun f(a: Int, b: Int) {\n$body\n}")
    return KotlinCognitive.complexities(PmdKotlinAnalysis.analyze(dir).files.single()).first()
  }

  @Test
  fun nestingCostsMore() {
    assertThat(complexity("if (a > 1) g()")).isEqualTo(1)
    assertThat(complexity("for (i in 0..a) { if (i > b) g() }")).isEqualTo(3)
    assertThat(complexity("while (a > b) { try { g() } catch (e: E) { g() } }")).isEqualTo(3)
    assertThat(complexity("run { if (a > 1) g() }")).isEqualTo(2)
  }

  @Test
  fun elseIfChainsStayFlat() {
    assertThat(complexity("if (a > 1) g() else g()")).isEqualTo(2)
    assertThat(complexity("if (a > 1) { g() } else if (a > 0) { g() } else { g() }")).isEqualTo(3)
  }

  @Test
  fun whenIsAChainOrASwitch() {
    assertThat(complexity("when { a > 1 -> g()\n a > 0 -> g()\n else -> g() }")).isEqualTo(3)
    assertThat(complexity("when (a) { 1 -> g()\n 2 -> g()\n else -> g() }")).isEqualTo(0)
  }

  @Test
  fun conditionalValuesCostLikeATernary() {
    assertThat(complexity("val x = if (a > b) a else b")).isEqualTo(1)
  }

  @Test
  fun booleanSequencesRecursionAndNullSafety() {
    assertThat(complexity("val x = a > 1 && b > 1 && a > b")).isEqualTo(1)
    assertThat(complexity("val x = a > 1 && b > 1 || a > b")).isEqualTo(2)
    assertThat(complexity("f(a - 1, b)")).isEqualTo(1)
    assertThat(complexity("val x = g()?.h ?: b")).isEqualTo(0)
  }
}
