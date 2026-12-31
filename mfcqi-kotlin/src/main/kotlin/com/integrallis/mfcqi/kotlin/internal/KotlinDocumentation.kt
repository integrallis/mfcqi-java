package com.integrallis.mfcqi.kotlin.internal

/**
 * What Documentation Coverage counts, as in the Java edition: every file, documented if it has any
 * KDoc, and every public type, function, and secondary constructor. Overrides inherit their
 * documentation, and local functions are not API, so neither is counted.
 */
internal object KotlinDocumentation {
  private val TYPES = setOf("ClassDeclaration", "ObjectDeclaration")

  /** Whether each documentable item in a file is documented. */
  fun coverage(file: KotlinFileAnalysis): List<Boolean> =
    listOf(KotlinLines.commentTexts(file).any(::isKdoc)) +
      declarations(file.root)
        .filter { it.isPublic() && !it.hasModifier("override") }
        .map { hasKdoc(file.source, it.start) }

  private fun declarations(node: KotlinNodeFact): List<KotlinNodeFact> =
    when (node.type) {
      "FunctionDeclaration",
      "SecondaryConstructor" -> listOf(node)
      "PropertyDeclaration" -> emptyList()
      in TYPES -> listOf(node) + node.children.flatMap(::declarations)
      else -> node.children.flatMap(::declarations)
    }

  private fun hasKdoc(source: String, offset: Int): Boolean {
    val before = source.substring(0, offset).trimEnd()
    return before.endsWith("*/") && isKdoc(before.substring(before.lastIndexOf("/*")))
  }

  fun isKdoc(comment: String): Boolean = comment.startsWith("/**") && comment != "/**/"
}
