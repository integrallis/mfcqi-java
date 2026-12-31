package com.integrallis.mfcqi.kotlin.internal

import com.integrallis.mfcqi.smells.JavaSmellDetector
import com.integrallis.mfcqi.smells.Smell
import com.integrallis.mfcqi.smells.SmellCategory
import com.integrallis.mfcqi.smells.SmellDetector
import com.integrallis.mfcqi.smells.SmellSeverity
import java.nio.file.Path

/** Production code smells, with the smell types and thresholds of [JavaSmellDetector]. */
internal class KotlinSmellDetector : SmellDetector {

  override fun name(): String = "kotlin-smells"

  override fun detect(codebase: Path): List<Smell> =
    PmdKotlinAnalysis.analyze(codebase).files.flatMap { file ->
      functionSmells(file) + classSmells(file)
    }

  private fun functionSmells(file: KotlinFileAnalysis): List<Smell> =
    file.nodes("FunctionDeclaration").flatMap { function ->
      val lines = function.child("FunctionBody")?.text?.lineSequence()?.count() ?: 0
      listOfNotNull(
        smell(
            "Long Method",
            SmellCategory.IMPLEMENTATION,
            SmellSeverity.MEDIUM,
            file,
            function,
            "has $lines lines",
          )
          .takeIf { lines >= JavaSmellDetector.DEFAULT_LONG_METHOD_LINES },
        longParameterList(file, function, parameters(function, "FunctionValueParameter")),
      )
    } +
      file.nodes("SecondaryConstructor").mapNotNull {
        longParameterList(file, it, parameters(it, "FunctionValueParameter"))
      }

  private fun parameters(callable: KotlinNodeFact, type: String): Int =
    (callable.child("FunctionValueParameters") ?: callable.child("ClassParameters"))
      ?.children
      .orEmpty()
      .count { it.type == type }

  private fun longParameterList(file: KotlinFileAnalysis, node: KotlinNodeFact, count: Int) =
    smell(
        "Long Parameter List",
        SmellCategory.IMPLEMENTATION,
        SmellSeverity.LOW,
        file,
        node,
        "takes $count parameters",
      )
      .takeIf { count > JavaSmellDetector.DEFAULT_LONG_PARAMETER_LIST }

  private fun classSmells(file: KotlinFileAnalysis): List<Smell> {
    val types =
      (file.nodes("ClassDeclaration") + file.nodes("ObjectDeclaration")).filterNot {
        it.hasModifier("enum")
      }
    val superclasses = types.associate { it.declaredName() to superclass(it) }
    val library = libraryNames(file)
    return types.flatMap { type ->
      val constructor = type.child("PrimaryConstructor")
      val constructorProperties =
        constructor?.child("ClassParameters")?.children.orEmpty().count {
          it.child("T-VAL") != null || it.child("T-VAR") != null
        }
      // A property that only computes a value is a method: it is a getter in Java.
      val (computed, stored) =
        type
          .members()
          .filter { it.type == "PropertyDeclaration" }
          .partition { it.child("Getter") != null && it.child("T-ASSIGNMENT") == null }
      val methods = type.members().count { it.type == "FunctionDeclaration" } + computed.size
      val fields = stored.size + constructorProperties
      val depth = depth(type.declaredName(), superclasses, emptySet())
      val coupling = (coupledNames(type) - library - type.declaredName()).size
      fun design(name: String, severity: SmellSeverity, detail: String) =
        smell(name, SmellCategory.DESIGN, severity, file, type, detail)

      listOfNotNull(
        // The parameters of a data class are its fields, as in a Java record.
        constructor
          ?.takeUnless { type.hasModifier("data") }
          ?.let { longParameterList(file, type, parameters(it, "ClassParameter")) },
        design("God Class", SmellSeverity.HIGH, "has $methods methods and $fields fields").takeIf {
          methods > JavaSmellDetector.DEFAULT_GOD_CLASS_METHODS ||
            fields > JavaSmellDetector.DEFAULT_GOD_CLASS_FIELDS
        },
        design("Deep Inheritance", SmellSeverity.MEDIUM, "has inheritance depth $depth").takeIf {
          depth >= JavaSmellDetector.DEFAULT_DEEP_INHERITANCE
        },
        design("High Coupling", SmellSeverity.MEDIUM, "references $coupling external types")
          .takeIf { coupling > JavaSmellDetector.DEFAULT_HIGH_COUPLING },
      )
    }
  }

  /** The class a type extends: the supertype it constructs or, for an interface, the first one. */
  private fun superclass(type: KotlinNodeFact): String? {
    val supertypes = type.child("DelegationSpecifiers") ?: return null
    val extended =
      if (type.child("T-INTERFACE") != null) supertypes
      else supertypes.descendants().find { it.type == "ConstructorInvocation" }
    val name = extended?.descendants()?.find { it.type == "UserType" } ?: return null
    return name.children.last { it.type == "SimpleUserType" }.declaredName()
  }

  /** Inheritance depth within the file; a superclass declared elsewhere counts as one level. */
  private fun depth(name: String, superclasses: Map<String, String?>, seen: Set<String>): Int {
    val parent = superclasses[name]
    if (parent == null || name in seen) return 0
    return 1 + depth(parent, superclasses, seen + name)
  }

  /** Types named in a class, and objects or classes whose members it calls. */
  private fun coupledNames(type: KotlinNodeFact): Set<String> =
    (type.descendants().filter { it.type == "SimpleUserType" }.map { it.declaredName() } +
        type.calls().mapNotNull { it.receiver })
      .filter { it.firstOrNull()?.isUpperCase() == true }
      .toSet()

  /** Standard-library names: imported ones, the ones Kotlin imports by default, type parameters. */
  private fun libraryNames(file: KotlinFileAnalysis): Set<String> =
    file
      .nodes("ImportHeader")
      .mapNotNull { header -> header.child("Identifier")?.text?.trim() }
      .filter { it.substringBefore('.') in LIBRARY_ROOTS }
      .map { it.substringAfterLast('.') }
      .toSet() + file.nodes("TypeParameter").map { it.declaredName() } + DEFAULT_IMPORTS

  private fun smell(
    name: String,
    category: SmellCategory,
    severity: SmellSeverity,
    file: KotlinFileAnalysis,
    node: KotlinNodeFact,
    detail: String,
  ) =
    Smell(
      name.uppercase().replace(' ', '_'),
      name,
      category,
      severity,
      "${file.path}:${node.beginLine}",
      name(),
      "'${node.declaredName()}' $detail.",
    )

  private companion object {
    val LIBRARY_ROOTS = setOf("java", "javax", "jakarta", "kotlin", "kotlinx")
    val DEFAULT_IMPORTS =
      ("Any Array Boolean BooleanArray Byte ByteArray Char CharArray CharSequence Class Collection " +
          "Comparable Comparator Deprecated Double DoubleArray Enum Error Exception Float FloatArray " +
          "Function HashMap HashSet IllegalArgumentException IllegalStateException Int IntArray " +
          "Integer Iterable Iterator JvmField JvmOverloads JvmStatic Lazy LinkedHashMap " +
          "LinkedHashSet List Long LongArray Map Math MutableCollection MutableIterable " +
          "MutableIterator MutableList MutableMap MutableSet Nothing Number Object OptIn Override " +
          "Pair Result Regex Runnable RuntimeException Sequence Set Short String StringBuilder " +
          "Suppress System Thread Throwable Throws Triple UByte UInt ULong UShort Unit")
        .split(' ')
        .toSet()
  }
}
