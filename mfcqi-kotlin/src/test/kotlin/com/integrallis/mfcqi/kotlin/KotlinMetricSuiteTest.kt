package com.integrallis.mfcqi.kotlin

import java.nio.file.Files
import java.nio.file.Path
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class KotlinMetricSuiteTest {

  @Test
  fun extractsAllMetricCategoriesFromIdiomaticKotlin(@TempDir dir: Path) {
    Files.writeString(
      dir.resolve("Service.kt"),
      """
      package demo

      /** Coordinates repository work. */
      class Service(private val repository: Repository) : BaseService() {
        private val cache = mutableMapOf<String, String>()

        /** Loads and caches a value. */
        fun load(key: String, fallback: String, enabled: Boolean): String {
          if (enabled && key.isNotBlank()) {
            return cache.getOrPut(key) { repository.find(key) ?: fallback }
          }
          return fallback
        }

        private fun clear() {
          cache.clear()
        }
      }

      open class BaseService
      interface Repository {
        fun find(key: String): String?
      }
      """
        .trimIndent()
    )

    val rawValues = KotlinMetrics.all().associate { it.name to it.calculate(dir).rawValue() }

    assertThat(rawValues.keys).hasSize(13)
    assertThat(rawValues["Cognitive Complexity"] as Double).isGreaterThan(0.0)
    assertThat(rawValues["Halstead Volume"] as Double).isGreaterThan(0.0)
    assertThat(rawValues["Maintainability Index"] as Double).isBetween(0.0, 100.0)
    assertThat(rawValues["Documentation Coverage"] as Double).isGreaterThan(0.0)
    assertThat(rawValues["rfc"] as Double).isGreaterThan(0.0)
    assertThat(rawValues["dit"] as Double).isEqualTo(1.0)
    assertThat(rawValues["mhf"] as Double).isEqualTo(1.0 / 3.0)
    assertThat(rawValues["Coupling Between Objects"] as Double).isGreaterThan(0.0)
    assertThat(rawValues["Lack of Cohesion of Methods"] as Double).isGreaterThan(0.0)

    val normalized =
      KotlinMetrics.all().associate { it.name to it.calculate(dir).normalizedValue() }
    assertThat(normalized["Cognitive Complexity"]).isBetween(0.0, 1.0)
    assertThat(normalized["Code Smell Density"]).isGreaterThan(0.0)
  }

  @Test
  fun securityMetricDetectsKotlinCommandExecution(@TempDir dir: Path) {
    Files.writeString(
      dir.resolve("Danger.kt"),
      """
      fun run(command: String) {
        Runtime.getRuntime().exec(command)
      }
      """
        .trimIndent()
    )

    val security = KotlinMetrics.all().single { it.name == "security" }

    assertThat(security.calculate(dir).normalizedValue()).isLessThan(1.0)
  }

  @Test
  fun duplicationMetricPenalizesRepeatedKotlinBlocks(@TempDir dir: Path) {
    val repeated =
      """
      fun first(input: Int): Int {
        val adjusted = input + 1
        val doubled = adjusted * 2
        return doubled
      }
      """
        .trimIndent()
    Files.writeString(dir.resolve("First.kt"), repeated)
    Files.writeString(dir.resolve("Second.kt"), repeated.replace("first", "second"))

    val duplication = KotlinMetrics.all().single { it.name == "Code Duplication" }

    assertThat(duplication.calculate(dir).normalizedValue()).isLessThan(1.0)
  }

  private fun raw(dir: Path, metric: String, source: String): Double {
    Files.writeString(dir.resolve("A.kt"), source)
    return KotlinMetrics.all().single { it.name == metric }.calculate(dir).rawValue() as Double
  }

  @Test
  fun lcomCountsUnrelatedMethodGroups(@TempDir dir: Path) {
    val lcom = "Lack of Cohesion of Methods"
    val related = "fun a() = x + 1\n fun b(): Int { return x + 2 }\n"
    val unrelated = "fun c() = y + 1\n fun d(v: Int): Int { return v + 1 }\n"
    fun cls(body: String) = "class A(private var x: Int) {\n var y = 0\n $body }"

    assertThat(raw(dir, lcom, cls(related))).isEqualTo(1.0)
    assertThat(raw(dir, lcom, cls(related + unrelated))).isEqualTo(3.0)
    assertThat(raw(dir, lcom, cls("fun a() = b(1)\n fun b(v: Int) = v + 1"))).isEqualTo(1.0)
    assertThat(raw(dir, lcom, cls("fun getIt() = x\n fun a() = getIt() + 1\n fun b() = x + 2")))
      .isEqualTo(1.0)
    val ignored =
      """
      fun label() = "a"
      fun set(v: Int) { this.y = v }
      fun stub() { }
      override fun toString() = "a" + 1
      @Test fun checks() { println(1 + 1) }
      companion object { fun make() = A(1 + 1) }
      """
    assertThat(raw(dir, lcom, cls(related + ignored))).isEqualTo(1.0)
  }

  @Test
  fun hidingNothingIsNotAFailure(@TempDir dir: Path) {
    assertThat(raw(dir, "mhf", "class A { fun a() = 1\n @Test fun t() = 2 }")).isEqualTo(0.0)
    val mhf = KotlinMetrics.all().single { it.name == "mhf" }
    assertThat(mhf.calculate(dir).normalizedValue()).isEqualTo(0.7)
  }
}
