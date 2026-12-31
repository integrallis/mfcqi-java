package com.integrallis.mfcqi.kotlin.internal

/**
 * Cognitive Complexity per function, following the rules of Python's `cognitive_complexity` library
 * and the Java edition's `CognitiveVisitor`:
 * - `if`, loops, and `catch` cost 1 plus their nesting depth; a final `else` costs 1 more
 * - an `else if` chain does not deepen nesting, except for its last branch
 * - each sequence of `&&` or `||` costs 1; direct recursion costs 1
 * - lambdas and nested functions deepen nesting without a cost of their own
 *
 * A `when` without a subject is an `else if` chain. A `when` with one is a switch, which is free.
 * Null-safety shorthands (`?.`, `?:`) are free, as Campbell's specification asks.
 */
internal object KotlinCognitive {
  private val LOOPS = setOf("ForStatement", "WhileStatement", "DoWhileStatement")
  private val NESTED = setOf("FunctionDeclaration", "LambdaLiteral", "AnonymousFunction")
  private val BOOLEAN = setOf("Conjunction", "Disjunction")

  /** Complexity of every function, constructor, initializer, and property accessor with a body. */
  fun complexities(file: KotlinFileAnalysis): List<Int> =
    file.nodes.mapNotNull { node ->
      val body =
        when (node.type) {
          "FunctionDeclaration",
          "Getter",
          "Setter" -> node.child("FunctionBody")
          "SecondaryConstructor",
          "AnonymousInitializer" -> node.child("Block")
          else -> null
        }
      body?.let { visitChildren(it, 0) + recursion(node, it) }
    }

  private fun recursion(function: KotlinNodeFact, body: KotlinNodeFact): Int {
    if (function.type != "FunctionDeclaration") return 0
    val name = function.declaredName()
    return if (body.calls().any { it.name == name }) 1 else 0
  }

  private fun visitChildren(node: KotlinNodeFact, nesting: Int): Int =
    node.children.sumOf { visit(it, nesting) }

  /** [isStatement] tells an `if` statement from one whose value is used. */
  private fun visit(node: KotlinNodeFact, nesting: Int, isStatement: Boolean = false): Int =
    when {
      node.type == "Statement" && node.unwrap().type == "IfExpression" ->
        visit(node.unwrap(), nesting, isStatement = true)
      node.type == "IfExpression" ->
        if (!isStatement && isConditionalValue(node)) nesting + 1 + visitChildren(node, nesting + 1)
        else ifChain(node, nesting)
      node.type == "WhenExpression" && node.child("WhenSubject") == null -> whenChain(node, nesting)
      node.type in LOOPS || node.type == "CatchBlock" ->
        nesting + 1 + visitChildren(node, nesting + 1)
      node.type in NESTED -> visitChildren(node, nesting + 1)
      node.type in BOOLEAN && node.parts().size > 1 -> 1 + node.descendants().count(::isBoolean)
      else -> visitChildren(node, nesting)
    }

  private fun ifChain(node: KotlinNodeFact, nesting: Int): Int {
    val elseBranch =
      node.children.dropWhile { it.text != "else" }.drop(1).firstOrNull { it.isBody() }
    return if (elseBranch?.unwrap()?.type == "IfExpression")
      maxOf(1, nesting) +
        node.children.filter { it !== elseBranch }.sumOf { visit(it, nesting) } +
        visit(elseBranch.unwrap(), nesting, isStatement = true)
    else nesting + 1 + (if (elseBranch != null) 1 else 0) + visitChildren(node, nesting + 1)
  }

  private fun whenChain(node: KotlinNodeFact, nesting: Int): Int {
    val (elses, conditions) =
      node.children.filter { it.type == "WhenEntry" }.partition { it.child("T-ELSE") != null }
    val chained = conditions.dropLast(1).sumOf { maxOf(1, nesting) + visitChildren(it, nesting) }
    val last = listOfNotNull(conditions.lastOrNull()) + elses
    return chained + nesting + last.size + last.sumOf { visitChildren(it, nesting + 1) }
  }

  private fun isBoolean(node: KotlinNodeFact) = node.type in BOOLEAN && node.parts().size > 1
}

private fun KotlinNodeFact.isBody() = type == "ControlStructureBody"

/** Whether an `if` whose value is used reads like `a ? b : c`: no branch is a block. */
internal fun isConditionalValue(node: KotlinNodeFact): Boolean =
  node.children.filter { it.isBody() }.none { it.unwrap().type == "Block" }
