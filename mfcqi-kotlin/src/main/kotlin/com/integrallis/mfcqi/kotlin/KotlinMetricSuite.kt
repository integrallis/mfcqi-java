package com.integrallis.mfcqi.kotlin

import com.integrallis.mfcqi.core.Metric
import com.integrallis.mfcqi.kotlin.internal.KotlinAnalysis
import com.integrallis.mfcqi.kotlin.internal.KotlinCognitive
import com.integrallis.mfcqi.kotlin.internal.KotlinDocumentation
import com.integrallis.mfcqi.kotlin.internal.KotlinFileAnalysis
import com.integrallis.mfcqi.kotlin.internal.KotlinHalstead
import com.integrallis.mfcqi.kotlin.internal.KotlinLines
import com.integrallis.mfcqi.kotlin.internal.KotlinNodeFact
import com.integrallis.mfcqi.kotlin.internal.PmdKotlinAnalysis
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

internal abstract class KotlinDoubleMetric(
  private val metricName: String,
  private val metricWeight: Double,
) : Metric<Double>() {
  final override fun getName(): String = metricName

  final override fun getWeight(): Double = metricWeight

  override fun validateCodebase(codebase: Path): Boolean =
    Files.isDirectory(codebase) || Files.isRegularFile(codebase)

  protected fun analysis(codebase: Path): KotlinAnalysis = PmdKotlinAnalysis.analyze(codebase)
}

internal class KotlinCognitiveComplexity : KotlinDoubleMetric("Cognitive Complexity", 0.75) {
  override fun extract(codebase: Path): Double {
    val complexities =
      analysis(codebase)
        .files
        .filterNot { isInTestDirectory(codebase, it.path) }
        .flatMap(KotlinCognitive::complexities)
    return complexities.map(Int::toDouble).averageOrZero()
  }

  override fun normalize(value: Double?): Double {
    val v = value ?: 0.0
    return when {
      v <= 5.0 -> 1.0 - v / 50.0
      v <= 10.0 -> 0.9 - (v - 5.0) / 25.0
      v <= 15.0 -> 0.7 - (v - 10.0) / 16.67
      v <= 25.0 -> 0.4 - (v - 15.0) / 50.0
      else -> max(0.0, 0.2 - (v - 25.0) / 125.0)
    }
  }
}

internal class KotlinHalsteadVolume : KotlinDoubleMetric("Halstead Volume", 0.65) {
  override fun extract(codebase: Path): Double =
    analysis(codebase).files.map(KotlinHalstead::volume).averageOrZero()

  override fun normalize(value: Double?): Double {
    val v = value ?: return 1.0
    if (v <= 0.0) return 1.0
    if (v >= 5_000.0) return 0.0
    return (1.0 - tanh(v / 2_500.0)).coerceIn(0.0, 1.0)
  }
}

internal class KotlinMaintainabilityIndex : KotlinDoubleMetric("Maintainability Index", 0.5) {
  override fun extract(codebase: Path): Double {
    val values =
      analysis(codebase).files.map { file ->
        val code = KotlinLines.code(file)
        val commentsPct = if (code == 0) 0.0 else KotlinLines.comments(file) * 100.0 / code
        mi(
          KotlinHalstead.volume(file),
          totalComplexity(file),
          KotlinLines.logical(file),
          commentsPct
        )
      }
    return if (values.isEmpty()) 100.0 else values.average()
  }

  override fun normalize(value: Double?): Double {
    val v = value ?: return 0.0
    return when {
      v <= 0.0 -> 0.0
      v >= 70.0 -> 0.85 + 0.15 * min(1.0, (v - 70.0) / 30.0)
      v >= 50.0 -> 0.70 + 0.15 * (v - 50.0) / 20.0
      v >= 30.0 -> 0.50 + 0.20 * (v - 30.0) / 20.0
      v >= 20.0 -> 0.25 + 0.25 * (v - 20.0) / 10.0
      else -> 0.25 * v / 20.0
    }
  }
}

internal class KotlinDocumentationCoverage : KotlinDoubleMetric("Documentation Coverage", 0.4) {
  override fun extract(codebase: Path): Double {
    val items = analysis(codebase).files.flatMap(KotlinDocumentation::coverage)
    return if (items.isEmpty()) 0.0 else items.count { it } * 100.0 / items.size
  }

  override fun normalize(value: Double?): Double = ((value ?: 0.0) / 100.0).coerceIn(0.0, 1.0)
}

internal class KotlinSecurityMetric : KotlinDoubleMetric("security", 0.7) {
  override fun extract(codebase: Path): Double {
    val data = analysis(codebase)
    val findings =
      data.files.sumOf { file ->
        SECURITY_PATTERNS.count { pattern -> pattern.containsMatchIn(file.source) }
      }
    return if (data.sourceLines == 0) 0.0 else findings * 8.0 / data.sourceLines
  }

  override fun normalize(value: Double?): Double = exp(-((value ?: 0.0) / 0.03))
}

internal class KotlinRFCMetric : KotlinDoubleMetric("rfc", 0.65) {
  override fun extract(codebase: Path): Double {
    val values =
      analysis(codebase).files.flatMap { file ->
        file.nodes("ClassDeclaration").map { cls ->
          val methods = file.within(cls, "FunctionDeclaration").size
          val calls = file.within(cls, "CallSuffix").map { it.text }.toSet().size
          (methods + calls).toDouble()
        }
      }
    // Weighted by size, as in Java and Python, so tiny classes cannot hide a god class.
    val total = values.sum()
    return if (total == 0.0) 0.0 else values.sumOf { it * it } / total
  }

  override fun normalize(value: Double?): Double {
    val v = value ?: return 1.0
    return when {
      v <= 15.0 -> 1.0
      v <= 50.0 -> 1.0 - 0.25 * (v - 15.0) / 35.0
      v <= 100.0 -> 0.75 - 0.40 * (v - 50.0) / 50.0
      v <= 120.0 -> 0.35 - 0.35 * (v - 100.0) / 20.0
      else -> 0.0
    }
  }
}

internal class KotlinDITMetric : KotlinDoubleMetric("dit", 0.6) {
  override fun extract(codebase: Path): Double {
    val parents = mutableMapOf<String, String?>()
    analysis(codebase)
      .files
      .flatMap { it.nodes("ClassDeclaration") }
      .forEach { cls ->
        val match = CLASS_HEADER.find(cls.text) ?: return@forEach
        parents[match.groupValues[1]] =
          match.groupValues
            .getOrNull(2)
            ?.substringBefore('(')
            ?.substringBefore(',')
            ?.trim()
            ?.takeIf(String::isNotEmpty)
      }
    fun depth(name: String, seen: Set<String> = emptySet()): Int {
      if (name in seen) return 0
      val parent = parents[name] ?: return 0
      return 1 + if (parent in parents) depth(parent, seen + name) else 0
    }
    return parents.keys.maxOfOrNull(::depth)?.toDouble() ?: 0.0
  }

  override fun normalize(value: Double?): Double {
    val v = value ?: return 1.0
    return when {
      v <= 3.0 -> 1.0
      v <= 6.0 -> 1.0 - 0.30 * (v - 3.0) / 3.0
      v <= 10.0 -> 0.70 - 0.30 * (v - 6.0) / 4.0
      else -> max(0.0, 0.40 - 0.40 * (v - 10.0) / 5.0)
    }
  }
}

internal class KotlinMHFMetric : KotlinDoubleMetric("mhf", 0.55) {
  override fun extract(codebase: Path): Double {
    val methods =
      analysis(codebase).files.flatMap { it.nodes("FunctionDeclaration") }.filterNot(::isTestCase)
    return if (methods.isEmpty()) 0.0
    else
      methods
        .count {
          PRIVATE_MODIFIER.containsMatchIn(it.text.substringBefore('{').substringBefore('='))
        }
        .toDouble() / methods.size
  }

  /** Same curve as Java and Python: 0.7 when nothing is hidden, rising to 1.0 at the target. */
  override fun normalize(value: Double?): Double =
    0.7 + 0.3 * ((value ?: 0.0) / 0.08).coerceIn(0.0, 1.0)
}

internal class KotlinCouplingBetweenObjects : KotlinDoubleMetric("Coupling Between Objects", 0.65) {
  override fun extract(codebase: Path): Double {
    val values =
      analysis(codebase).files.flatMap { file ->
        file.nodes("ClassDeclaration").map { cls ->
          val self = CLASS_HEADER.find(cls.text)?.groupValues?.get(1)
          file
            .within(cls, "SimpleUserType")
            .map { it.text.substringBefore('<').trim().substringAfterLast('.') }
            .filter { it.length > 1 && it != self && it !in BUILTIN_TYPES }
            .toSet()
            .size
            .toDouble()
        }
      }
    return values.averageOrZero()
  }

  override fun normalize(value: Double?): Double {
    val v = value ?: return 1.0
    return when {
      v <= 0.0 -> 1.0
      v <= 9.0 -> 1.0 - v / 9.0 * 0.3
      v <= 20.0 -> 0.7 - (v - 9.0) / 11.0 * 0.3
      else -> max(0.0, 0.4 - (v - 20.0) / 20.0 * 0.4)
    }
  }
}

internal class KotlinLackOfCohesionOfMethods :
  KotlinDoubleMetric("Lack of Cohesion of Methods", 0.5) {
  override fun extract(codebase: Path): Double {
    val values =
      analysis(codebase).files.flatMap { file ->
        file.nodes("ClassDeclaration").map { cls -> lcom(file, cls) }.filter { it > 0.0 }
      }
    return values.averageOrZero()
  }

  override fun normalize(value: Double?): Double {
    val v = value ?: return 1.0
    return when {
      v <= 1.0 -> 1.0
      v <= 3.0 -> 1.0 - (v - 1.0) / 2.0 * 0.3
      v <= 6.0 -> 0.7 - (v - 3.0) / 3.0 * 0.3
      else -> max(0.0, 0.4 - (v - 6.0) / 6.0 * 0.4)
    }
  }
}

internal fun kotlinFunctionComplexity(
  file: KotlinFileAnalysis,
  function: KotlinNodeFact,
): Int = 1 + decisionNodes(file, function).size

private fun decisionNodes(
  file: KotlinFileAnalysis,
  function: KotlinNodeFact,
): List<KotlinNodeFact> =
  file.within(function, "").filter(::isDecision).distinctBy { Triple(it.type, it.start, it.end) }

private fun totalComplexity(file: KotlinFileAnalysis): Int =
  file.nodes("FunctionDeclaration").sumOf { kotlinFunctionComplexity(file, it) }

private fun isDecision(node: KotlinNodeFact): Boolean =
  when (node.type) {
    "IfExpression",
    "WhenEntry",
    "ForStatement",
    "WhileStatement",
    "DoWhileStatement",
    "CatchBlock" -> true
    "Elvis" -> node.text == "?:"
    else -> node.type.startsWith("T-") && (node.text == "&&" || node.text == "||")
  }

private fun mi(volume: Double, complexity: Int, sloc: Int, commentsPct: Double): Double {
  if (volume <= 0.0 || sloc <= 0) return 100.0
  val raw =
    171.0 - 5.2 * ln(volume) - 0.23 * complexity - 16.2 * ln(sloc.toDouble()) +
      50.0 * sin(sqrt(2.46 * Math.toRadians(commentsPct)))
  return (raw * 100.0 / 171.0).coerceIn(0.0, 100.0)
}

/**
 * LCOM4 with the same rules as the Java metric: methods are related if they use a common property
 * or one calls the other; test cases and trivial methods are left out; 0.0 if fewer than two
 * remain.
 */
private fun lcom(file: KotlinFileAnalysis, cls: KotlinNodeFact): Double {
  val nested =
    listOf("ClassDeclaration", "ObjectDeclaration", "CompanionObject", "FunctionDeclaration")
      .flatMap { file.within(cls, it) }
  fun direct(node: KotlinNodeFact) =
    nested.none { it !== node && it.start <= node.start && it.end >= node.end }

  val properties =
    (file.within(cls, "PropertyDeclaration") + file.within(cls, "ClassParameter"))
      .filter(::direct)
      .mapNotNull { PROPERTY_NAME.find(it.text)?.groupValues?.get(1) }
      .toSet()
  val bodies = mutableMapOf<String, String>()
  file
    .within(cls, "FunctionDeclaration")
    .filter { direct(it) && !isTestCase(it) }
    .forEach { function ->
      val name = FUNCTION_NAME.find(function.text)?.groupValues?.get(1) ?: return@forEach
      val body = file.within(function, "FunctionBody").minByOrNull { it.start }?.text ?: ""
      if (name !in PROTOCOL_METHODS) bodies.merge(name, body) { a, b -> "$a\n$b" }
    }
  fun used(body: String): Set<String> =
    properties.filter { Regex("""\b$it\b""").containsMatchIn(body) }.toSet() +
      bodies.keys
        .filter { Regex("""(?:(?<![\w.])|\bthis\.)$it\s*\(""").containsMatchIn(body) }
        .map { "$it()" }

  val (trivial, relevant) = bodies.entries.partition { TRIVIAL_BODY.matches(it.value.trim()) }
  if (relevant.size <= 1) return 0.0
  val usedByTrivial = trivial.associate { "${it.key}()" to used(it.value) }
  var groups = emptyList<Set<String>>()
  for ((name, body) in relevant) {
    val members = used(body)
    val group = members + "$name()" + members.flatMap { usedByTrivial[it].orEmpty() }
    val (related, unrelated) = groups.partition { it.intersect(group).isNotEmpty() }
    groups = unrelated + listOf(group + related.flatten())
  }
  return groups.size.toDouble()
}

/** Whether a file is in a test source set: `test...` as in Java, or multiplatform `...Test`. */
private fun isInTestDirectory(codebase: Path, file: Path): Boolean {
  val root = codebase.toAbsolutePath().normalize()
  val parent = (if (file.startsWith(root)) root.relativize(file) else file).parent
  return parent?.any { "$it".startsWith("test") || "$it".endsWith("Test") } ?: false
}

private fun isTestCase(function: KotlinNodeFact): Boolean =
  TEST_CASE.containsMatchIn(function.text.substringBefore('{'))

private fun List<Double>.averageOrZero(): Double = if (isEmpty()) 0.0 else average()

private val CLASS_HEADER =
  Regex("""\b(?:class|interface)\s+([A-Za-z_]\w*)(?:[^{:]*:\s*([A-Za-z_][\w.<>, ]*))?""")
private val PROPERTY_NAME = Regex("""\b(?:val|var)\s+([A-Za-z_]\w*)""")
private val FUNCTION_NAME = Regex("""\bfun\s+(?:<[^>]*>\s*)?(?:[\w.<>?]+\.)?([A-Za-z_]\w*)\s*\(""")
private val TEST_CASE = Regex("""@\w*Test\b|\bfun\s+test(?:_|[A-Z0-9]|\s*\()""")
private val PROTOCOL_METHODS = setOf("toString", "equals", "hashCode", "compareTo")

/** No body, or a single constant, name, plain assignment, or throw. */
private val TRIVIAL_BODY =
  Regex(
    """|=\s*[-!]?(?:"[^"$]*"|[\w.]+)""" +
      """|\{\s*(?:(?:return\s*)?[-!]?(?:"[^"$]*"|[\w.]+)|(?:this\.)?\w+\s*=\s*(?:"[^"$]*"|[\w.]+)|throw [^\n]*)?\s*}"""
  )
private val PRIVATE_MODIFIER = Regex("""\bprivate\b""")
private val SECURITY_PATTERNS =
  listOf(
    Regex("""Runtime\s*\.\s*getRuntime\s*\(\s*\)\s*\.\s*exec\s*\("""),
    Regex("""ProcessBuilder\s*\("""),
    Regex("""createStatement\s*\(\s*\)\s*\.\s*execute(?:Query|Update)?\s*\("""),
    Regex("""MessageDigest\s*\.\s*getInstance\s*\(\s*["'](?:MD5|SHA-?1)["']"""),
    Regex("""TrustAll|ALLOW_ALL_HOSTNAME_VERIFIER""", RegexOption.IGNORE_CASE),
  )
private val BUILTIN_TYPES =
  setOf(
    "Any",
    "Boolean",
    "Byte",
    "Char",
    "Double",
    "Float",
    "Int",
    "Long",
    "Nothing",
    "Short",
    "String",
    "Unit",
    "List",
    "Map",
    "Set",
    "MutableList",
    "MutableMap",
    "MutableSet",
  )
