package com.integrallis.mfcqi.kotlin.internal

/**
 * Line counts for the Maintainability Index, matching what radon feeds `mi_compute` and the Java
 * edition's `FileMetrics`: logical lines, and comment lines relative to code lines. Physical lines
 * would penalize Kotlin for closing braces and KDoc.
 */
internal object KotlinLines {
  private val DECLARATIONS =
    setOf(
      "ClassDeclaration",
      "ObjectDeclaration",
      "CompanionObject",
      "FunctionDeclaration",
      "PropertyDeclaration",
      "MultiVariableDeclaration",
      "SecondaryConstructor",
      "AnonymousInitializer",
      "TypeAlias",
      "EnumEntry",
      "Getter",
      "Setter",
    )
  private val CLAUSES =
    setOf("ImportHeader", "ConstructorDelegationCall", "CatchBlock", "FinallyBlock", "WhenEntry")
  private val COMMENT = Regex("""//[^\n]*|/\*(?s:.*?)\*/""")

  /** Physical lines holding at least one code token. */
  fun code(file: KotlinFileAnalysis): Int = tokens(file).map { it.beginLine }.toSet().size

  /** Physical lines covered by comments other than KDoc, which Documentation Coverage scores. */
  fun comments(file: KotlinFileAnalysis): Int =
    commentsByOffset(file)
      .filterNot { (_, text) -> KotlinDocumentation.isKdoc(text) }
      .flatMap { (offset, text) ->
        val first = lineAt(file.source, offset)
        first..first + text.count { it == '\n' }
      }
      .toSet()
      .size

  fun commentTexts(file: KotlinFileAnalysis): List<String> =
    commentsByOffset(file).map { it.second }

  /** Looking only between code tokens keeps comment markers inside string literals out. */
  private fun commentsByOffset(file: KotlinFileAnalysis): List<Pair<Int, String>> {
    val tokens = tokens(file)
    val starts = listOf(0) + tokens.map { it.end }
    val ends = tokens.map { it.start } + file.source.length
    return starts
      .zip(ends)
      .filter { (from, to) -> from < to }
      .flatMap { (from, to) ->
        COMMENT.findAll(file.source.substring(from, to)).map { from + it.range.first to it.value }
      }
  }

  /** Logical lines: statements, clauses, and declarations. */
  fun logical(file: KotlinFileAnalysis): Int = logical(file.root, conditionalValue = false)

  /**
   * [conditionalValue]: inside `if (a) b else c` used as a value, a single line like `a ? b : c`
   */
  private fun logical(node: KotlinNodeFact, conditionalValue: Boolean): Int {
    val statement = node.type == "Statement"
    val core = if (statement) node.unwrap() else node
    if (core.type == "IfExpression") {
      val value = conditionalValue || !statement
      return ifExpression(core, value) + if (statement && !conditionalValue) 1 else 0
    }
    val own =
      when {
        node.type in DECLARATIONS || node.type in CLAUSES -> 1
        statement -> if (conditionalValue || isDeclaration(node)) 0 else 1
        // "= expression" stands for "{ return expression }".
        node.type == "FunctionBody" && node.children.first().text == "=" -> 1
        else -> 0
      }
    return own + node.children.sumOf { logical(it, conditionalValue = false) }
  }

  private fun ifExpression(node: KotlinNodeFact, value: Boolean): Int {
    val branches = node.children.filter { it.type == "ControlStructureBody" }
    val conditional = value && isConditionalValue(node)
    val elseBranch = node.children.dropWhile { it.text != "else" }.find { it in branches }
    val plainElse = elseBranch != null && elseBranch.unwrap().type != "IfExpression"
    return (if (plainElse && !conditional) 1 else 0) +
      node.children.sumOf { child ->
        if (child in branches) child.children.sumOf { logical(it, conditional) }
        else logical(child, conditionalValue = false)
      }
  }

  private fun lineAt(source: String, offset: Int): Int =
    1 + (0 until offset).count { source[it] == '\n' }

  private fun isDeclaration(statement: KotlinNodeFact): Boolean =
    statement.children.any { it.type == "Declaration" }

  private fun tokens(file: KotlinFileAnalysis): List<KotlinNodeFact> =
    file.nodes.filter { it.type.startsWith("T-") && !it.isNewline() && it.text.isNotBlank() }
}
