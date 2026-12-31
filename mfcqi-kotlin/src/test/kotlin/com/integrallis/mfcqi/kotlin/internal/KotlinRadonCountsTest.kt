package com.integrallis.mfcqi.kotlin.internal

import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.log2
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class KotlinRadonCountsTest {

  @TempDir lateinit var dir: Path

  private fun parse(source: String): KotlinFileAnalysis {
    Files.writeString(dir.resolve("A.kt"), source)
    return PmdKotlinAnalysis.analyze(dir).files.single()
  }

  private fun assertVolume(body: String, length: Int, vocabulary: Int) {
    assertThat(KotlinHalstead.volume(parse("fun f(a: Int, b: Int, c: Int) {\n$body\n}")))
      .describedAs(body)
      .isCloseTo(length * log2(vocabulary.toDouble()), within(1e-9))
  }

  @Test
  fun countsOperatorExpressionsLikeRadon() {
    assertVolume("val x = a + b", 3, 3)
    assertVolume("val x = a + b - c", 6, 6) // (a + b) is a distinct operand
    assertVolume("val x = a > 1 && b < 2 && c == 3", 13, 13)
    assertVolume("val x = a ?: b ?: c", 4, 4)
    assertVolume("val x = a shl 2", 3, 3)
    assertVolume("val x = a !in b", 3, 3)
    assertVolume("val x = -a", 2, 2)
    assertVolume("a += b", 3, 3)
    assertVolume("a++\n--b", 6, 5) // a + 1, b - 1
    assertVolume("val x = this.a + (b)", 3, 3)
    assertVolume("val x = \"${'$'}{a + 1}\"", 3, 3)
  }

  @Test
  fun ignoresWhatRadonDoesNotCount() {
    assertVolume("var x = a\n x = b\n f(1, 2, 3)", 0, 1)
    assertVolume("val x = a is Int\n val y = b as Int\n val z = 1..3\n val p = a to b", 0, 1)
    assertVolume("val x = a!!", 0, 1)
  }

  @Test
  fun operandsAreDistinguishedPerFunction() {
    val volume = KotlinHalstead.volume(parse("fun f(a: Int) = a + 1\nfun g(a: Int) = a + 1"))
    assertThat(volume).isCloseTo(6 * log2(5.0), within(1e-9))
  }

  @Test
  fun countsLogicalLines() {
    fun logical(source: String) = KotlinLines.logical(parse(source))
    assertThat(logical("package p\nimport a.b\nclass A {\n}\n")).isEqualTo(2)
    assertThat(logical("fun f(): Int {\n  return 1\n}")).isEqualTo(2)
    assertThat(logical("fun f() = 1")).isEqualTo(2)
    assertThat(logical("fun f(a: Int) { if (a > 1) { g() } else if (a > 0) { g() } else { g() } }"))
      .isEqualTo(7)
    assertThat(logical("fun f(a: Int): Int { return if (a > 1) 1 else if (a > 0) 2 else 3 }"))
      .isEqualTo(2)
    assertThat(logical("fun f(a: Int) { when (a) { 1 -> g()\n else -> g() } }")).isEqualTo(6)
    assertThat(logical("fun f() { try { g() } catch (e: E) { g() } finally { g() } }")).isEqualTo(7)
  }

  @Test
  fun countsCommentLinesOutsideStringsAndKdoc() {
    val file =
      parse(
        """
        /** Documentation. */
        class A {
          // one
          val url = "https://example.com" // two
          /* three
             four */
          fun f() = 1
        }
        """
          .trimIndent()
      )
    assertThat(KotlinLines.comments(file)).isEqualTo(4)
    assertThat(KotlinLines.code(file)).isEqualTo(4)
  }
}
