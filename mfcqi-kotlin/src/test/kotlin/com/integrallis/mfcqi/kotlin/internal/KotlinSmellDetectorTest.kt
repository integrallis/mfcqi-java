package com.integrallis.mfcqi.kotlin.internal

import java.nio.file.Files
import java.nio.file.Path
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class KotlinSmellDetectorTest {

  @TempDir lateinit var dir: Path

  private fun smells(source: String): List<String> {
    Files.writeString(dir.resolve("A.kt"), source)
    return (KotlinSmellDetector().detect(dir) + KotlinTestSmellDetector().detect(dir)).map {
      it.id()
    }
  }

  private fun repeat(count: Int, separator: String = "\n", line: (Int) -> String) =
    (1..count).joinToString(separator, transform = line)

  @Test
  fun findsLongMethodsAndParameterLists() {
    assertThat(smells("fun f() {\n${repeat(45) { "g($it)" }}\n}")).containsExactly("LONG_METHOD")
    val parameters = repeat(6, ", ") { "val p$it: Int" }
    assertThat(smells("fun f(${parameters.replace("val ", "")}) {}"))
      .containsExactly("LONG_PARAMETER_LIST")
    assertThat(smells("class A($parameters)")).containsExactly("LONG_PARAMETER_LIST")
    assertThat(smells("data class A($parameters)")).isEmpty()
  }

  @Test
  fun findsGodClasses() {
    assertThat(smells("class A {\n${repeat(21) { "fun f$it() = $it" }}\n}"))
      .containsExactly("GOD_CLASS")
    assertThat(smells("class A {\n${repeat(16) { "val f$it = $it" }}\n}"))
      .containsExactly("GOD_CLASS")
    assertThat(smells("class A {\n${repeat(16) { "val f$it get() = $it" }}\n}")).isEmpty()
    assertThat(smells("enum class A { ${repeat(30, ", ") { "E$it" }} }")).isEmpty()
  }

  @Test
  fun findsDeepInheritanceButIgnoresInterfaces() {
    val chain = repeat(4) { "open class C$it : C${it - 1}()" }
    assertThat(smells(chain)).containsExactly("DEEP_INHERITANCE")
    assertThat(smells(repeat(9) { "class C$it : C${it - 1}" })).isEmpty()
  }

  @Test
  fun couplingIgnoresLibraryTypes() {
    val functions = repeat(11) { "fun f(a: T$it) {}" }
    assertThat(smells("class A {\n$functions\n}")).containsExactly("HIGH_COUPLING")
    val imports = repeat(11) { "import java.x.T$it" }
    assertThat(smells("$imports\nclass A {\n$functions\n}")).isEmpty()
  }

  @Test
  fun findsTestSmells() {
    fun test(body: String) = smells("class A { @Test fun `it works`() { $body } }")
    assertThat(test("run()")).containsExactly("EMPTY_TEST")
    assertThat(test("assertEquals(1, f())")).isEmpty()
    assertThat(test("f() shouldBe 1")).isEmpty()
    assertThat(test("verify { f() }")).isEmpty()
    assertThat(test("Thread.sleep(1); println(1); assertTrue(f())"))
      .containsExactly("SLEEPY_TEST", "REDUNDANT_PRINT")
    assertThat(test(repeat(4, ";") { "assertTrue(f($it))" })).containsExactly("ASSERTION_ROULETTE")
    assertThat(test(repeat(4, ";") { "assertTrue(f($it), \"why\")" })).isEmpty()
  }
}
