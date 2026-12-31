package com.integrallis.mfcqi.kotlin.internal

import kotlin.math.log2

/**
 * Halstead Volume `(N1 + N2) * log2(n1 + n2)` for a Kotlin file, counting the same constructs as
 * radon (the Python reference) and the Java edition's `HalsteadCounter`:
 * - arithmetic, bitwise (`and`, `shl`, ...), comparison, and `in`: one operator, two operands
 * - a chain of `&&`, `||`, or `?:`: one operator, one operand per term
 * - unary: one operator, one operand
 * - compound assignment: one operator, two operands; `i++` counts as `i += 1`
 *
 * Plain `=`, type checks, casts, ranges, and calls are not operators. Operands are distinguished
 * per enclosing function, and a compound operand is always distinct. Counting the same constructs
 * puts volumes on the same scale, so the shared normalization curves need no correction factor.
 */
internal class KotlinHalstead private constructor() {
  private val uniqueOperators = mutableSetOf<String>()
  private val uniqueOperands = mutableSetOf<Pair<String, Any>>()
  private var length = 0

  private fun visit(node: KotlinNodeFact, function: String) {
    val parts = node.children.filterNot(KotlinNodeFact::isNewline)
    val scope =
      when (node.type) {
        "FunctionDeclaration" -> parts.first { it.type == "SimpleIdentifier" }.text
        "SecondaryConstructor" -> "constructor"
        else -> function
      }
    if (parts.size > 1) count(node.type, parts, scope)
    node.children.forEach { visit(it, scope) }
  }

  private fun count(type: String, parts: List<KotlinNodeFact>, function: String) {
    when (type) {
      "Conjunction",
      "Disjunction",
      "ElvisExpression" ->
        record(parts[1].text, function, parts.filterIndexed { i, _ -> i % 2 == 0 }.map(::operand))
      "AdditiveExpression",
      "MultiplicativeExpression",
      "Comparison",
      "Equality" -> countPairs(parts, function) { true }
      "InfixOperation" -> countPairs(parts, function) { it.type == "InOperator" }
      "InfixFunctionCall" -> countPairs(parts, function) { it.text in BITWISE }
      "Assignment" ->
        parts
          .find { it.type == "AssignmentAndOperator" }
          ?.let {
            val operands = listOf(operand(parts.first()), operand(parts.last()))
            record(it.text.trim().removeSuffix("="), function, operands)
          }
      "PrefixUnaryExpression" -> countUnary(parts, "UnaryPrefix", parts.last(), function)
      "PostfixUnaryExpression" -> countUnary(parts, "PostfixUnarySuffix", parts.first(), function)
    }
  }

  /** Count `a op b op c` as the nested pairs `(a op b) op c`. */
  private fun countPairs(
    parts: List<KotlinNodeFact>,
    function: String,
    isOperator: (KotlinNodeFact) -> Boolean,
  ) {
    for (i in 1 until parts.size - 1 step 2) {
      if (isOperator(parts[i])) {
        val left = if (i == 1) operand(parts[0]) else parts[0].start to parts[i - 1].end
        record(parts[i].text.trim(), function, listOf(left, operand(parts[i + 1])))
      }
    }
  }

  private fun countUnary(
    parts: List<KotlinNodeFact>,
    operatorType: String,
    target: KotlinNodeFact,
    function: String,
  ) {
    parts
      .filter { it.type == operatorType }
      .forEach {
        when (val operator = it.text.trim()) {
          "++",
          "--" -> record(operator.take(1), function, listOf(operand(target), "1"))
          "+",
          "-",
          "!" -> record("unary$operator", function, listOf(operand(target)))
        }
      }
  }

  private fun record(operator: String, function: String, operands: List<Any>) {
    uniqueOperators += operator
    operands.forEach { uniqueOperands += function to it }
    length += 1 + operands.size
  }

  companion object {
    private val BITWISE = setOf("and", "or", "xor", "shl", "shr", "ushr")

    /** Volume of a file; 0.0 if it contains no operator expressions. */
    fun volume(file: KotlinFileAnalysis): Double {
      val counter = KotlinHalstead()
      counter.visit(file.root, "")
      val vocabulary = counter.uniqueOperators.size + counter.uniqueOperands.size
      return if (vocabulary <= 1) 0.0 else counter.length * log2(vocabulary.toDouble())
    }

    /** Name or literal text; anything compound is keyed by position so it is always distinct. */
    private fun operand(node: KotlinNodeFact): Any {
      val core = node.unwrap()
      val parts = core.children.filterNot(KotlinNodeFact::isNewline)
      val last = parts.lastOrNull()
      return when {
        parts.isEmpty() -> core.text
        core.type == "ParenthesizedExpression" ->
          parts.find { it.type == "Expression" }?.let(::operand) ?: core.text
        core.type.endsWith("StringLiteral") && parts.none { it.type.endsWith("Expression") } ->
          core.text
        last?.type == "PostfixUnarySuffix" && last.unwrap().type == "NavigationSuffix" ->
          last.unwrap().children.last().text
        else -> core.start to core.end
      }
    }
  }
}
