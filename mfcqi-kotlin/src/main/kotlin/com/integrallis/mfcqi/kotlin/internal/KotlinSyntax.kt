package com.integrallis.mfcqi.kotlin.internal

private val VISIBILITY = setOf("private", "protected", "internal")

/** Children without newline tokens. */
internal fun KotlinNodeFact.parts(): List<KotlinNodeFact> =
  children.filterNot(KotlinNodeFact::isNewline)

internal fun KotlinNodeFact.child(type: String): KotlinNodeFact? = children.find { it.type == type }

/** All descendants, parents first. */
internal fun KotlinNodeFact.descendants(): Sequence<KotlinNodeFact> =
  children.asSequence().flatMap { sequenceOf(it) + it.descendants() }

/** Name of a class, object, or function declaration. */
internal fun KotlinNodeFact.declaredName(): String = child("SimpleIdentifier")?.text.orEmpty()

/** Modifier keywords and annotations of a declaration. */
internal fun KotlinNodeFact.modifiers(): List<KotlinNodeFact> =
  child("Modifiers")?.children.orEmpty()

internal fun KotlinNodeFact.hasModifier(keyword: String): Boolean =
  modifiers().any { it.type == "Modifier" && it.text.trim() == keyword }

internal fun KotlinNodeFact.isPublic(): Boolean = VISIBILITY.none(::hasModifier)

/** Simple names of a declaration's annotations. */
internal fun KotlinNodeFact.annotationNames(): List<String> =
  modifiers()
    .filter { it.type == "Annotation" }
    .mapNotNull { annotation ->
      annotation.descendants().lastOrNull { it.type == "SimpleUserType" }?.declaredName()
    }

/** Members declared directly in a class or object, including those of its companion object. */
internal fun KotlinNodeFact.members(): List<KotlinNodeFact> {
  val body = child("ClassBody") ?: child("EnumClassBody")
  return body?.child("ClassMemberDeclarations")?.children.orEmpty().flatMap {
    val member = it.child("Declaration")?.children?.firstOrNull() ?: it.children.firstOrNull()
    when (member?.type) {
      null -> emptyList()
      "CompanionObject" -> member.members()
      else -> listOf(member)
    }
  }
}

/** A call, with the simple name of what is called and the number of arguments in parentheses. */
internal data class KotlinCall(val name: String, val receiver: String?, val arguments: Int)

/** Calls such as `f(x)`, `a.b(x)`, and `f { }` in this node's subtree. */
internal fun KotlinNodeFact.calls(): Sequence<KotlinCall> =
  descendants()
    .filter { it.type == "PostfixUnaryExpression" }
    .flatMap { expression ->
      val parts = expression.parts()
      parts.zipWithNext().mapIndexedNotNull { i, (target, suffix) ->
        val call = suffix.child("CallSuffix") ?: return@mapIndexedNotNull null
        val navigation = target.child("NavigationSuffix")
        KotlinCall(
          name = navigation?.children?.last()?.text ?: target.text,
          receiver = if (navigation != null && i == 1) parts[0].text else null,
          arguments =
            call.child("ValueArguments")?.children.orEmpty().count { it.type == "ValueArgument" }
        )
      }
    }
