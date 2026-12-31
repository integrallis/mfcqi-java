package com.integrallis.mfcqi.kotlin.internal

import com.integrallis.mfcqi.core.ParseFailure
import com.integrallis.mfcqi.core.SourceCoverage
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import net.sourceforge.pmd.lang.LanguageProcessorRegistry
import net.sourceforge.pmd.lang.ast.Node
import net.sourceforge.pmd.lang.ast.Parser
import net.sourceforge.pmd.lang.ast.SemanticErrorReporter
import net.sourceforge.pmd.lang.document.TextDocument
import net.sourceforge.pmd.lang.document.TextFile
import net.sourceforge.pmd.lang.kotlin.KotlinLanguageModule

internal class KotlinNodeFact(
  val type: String,
  val text: String,
  val start: Int,
  val end: Int,
  val beginLine: Int,
  val children: List<KotlinNodeFact>,
) {
  fun isNewline(): Boolean = type == "T-NL"

  /** The first descendant that is a leaf or has several children; the grammar nests deeply. */
  fun unwrap(): KotlinNodeFact {
    var node = this
    while (true) node =
      node.children.filterNot(KotlinNodeFact::isNewline).singleOrNull() ?: return node
  }
}

internal data class KotlinFileAnalysis(
  val path: Path,
  val source: String,
  val nodes: List<KotlinNodeFact>,
) {
  /** The file node: facts are listed in source order, parents first. */
  val root: KotlinNodeFact
    get() = nodes.first()

  fun nodes(type: String): List<KotlinNodeFact> = nodes.filter { it.type == type }

  fun within(container: KotlinNodeFact, type: String): List<KotlinNodeFact> =
    nodes.filter {
      (type.isEmpty() || it.type == type) && it.start > container.start && it.end <= container.end
    }
}

internal data class KotlinAnalysis(
  val files: List<KotlinFileAnalysis>,
  val coverage: SourceCoverage = SourceCoverage(files.size, emptyList()),
) {
  val sourceLines: Int =
    files.sumOf { file ->
      file.source.lineSequence().count { line ->
        val value = line.trim()
        value.isNotEmpty() && !value.startsWith("//")
      }
    }
}

/**
 * PMD owns Kotlin lexing/parsing. This class only turns the typed PMD tree into immutable facts
 * that can safely be shared by MFCQI's concurrently executing metrics.
 */
internal object PmdKotlinAnalysis {
  private data class CacheKey(val path: Path, val fingerprint: Long)

  private const val ERROR_NODE = "Error"

  private val cache = ConcurrentHashMap<CacheKey, KotlinAnalysis>()

  fun analyze(codebase: Path): KotlinAnalysis {
    val root = codebase.toAbsolutePath().normalize()
    val files = KotlinSourceFiles.find(root)
    val key = CacheKey(root, fingerprint(files))
    cache.keys.removeIf { it.path == root && it != key }
    return cache.computeIfAbsent(key) { parseAll(root, files) }
  }

  private fun parseAll(root: Path, files: List<Path>): KotlinAnalysis {
    val failures = ArrayList<ParseFailure>()
    val parsed =
      files.mapNotNull { file ->
        val name = SourceCoverage.relativeName(root, file)
        val result = runCatching { parse(file) }
        val analysis = result.getOrNull()
        // The parser recovers from invalid source and leaves error nodes in a truncated tree.
        val error = analysis?.nodes?.firstOrNull { it.type == ERROR_NODE }
        when {
          analysis == null ->
            failures += ParseFailure(name, 0, "unreadable: ${result.exceptionOrNull()}")
          error != null -> failures += ParseFailure(name, error.beginLine, "syntax error")
        }
        analysis?.takeIf { error == null }
      }
    return KotlinAnalysis(parsed, SourceCoverage(files.size, failures))
  }

  private fun fingerprint(files: List<Path>): Long =
    files.fold(1L) { hash, file ->
      runCatching {
          // Mixed separately: a plain sum lets a size change cancel out a time change.
          listOf(
              file.toAbsolutePath().normalize().hashCode().toLong(),
              Files.size(file),
              Files.getLastModifiedTime(file).toMillis(),
            )
            .fold(hash) { acc, part -> 31L * acc + part }
        }
        .getOrDefault(31L * hash + file.hashCode())
    }

  private fun parse(path: Path): KotlinFileAnalysis {
    val source = Files.readString(path, StandardCharsets.UTF_8)
    val language = KotlinLanguageModule.getInstance()
    val processor = language.createProcessor(language.newPropertyBundle())
    LanguageProcessorRegistry.singleton(processor).use { registry ->
      TextDocument.create(TextFile.forPath(path, StandardCharsets.UTF_8, language.defaultVersion))
        .use { document ->
          val task = Parser.ParserTask(document, SemanticErrorReporter.noop(), registry)
          val root = processor.services().parser.parse(task)
          return KotlinFileAnalysis(path, source, flatten(root, source))
        }
    }
  }

  private fun flatten(root: Node, source: String): List<KotlinNodeFact> {
    val facts = ArrayList<KotlinNodeFact>()

    // PMD gives some empty nodes a negative length, which throws when assertions are enabled.
    // They hold no source, so they are dropped.
    fun visit(node: Node): KotlinNodeFact? {
      val region =
        runCatching { node.textRegion }.getOrNull()?.takeIf { it.length >= 0 } ?: return null
      val start = region.startOffset.coerceIn(0, source.length)
      val end = region.endOffset.coerceIn(start, source.length)
      val children = ArrayList<KotlinNodeFact>(node.numChildren)
      val fact =
        KotlinNodeFact(
          type = node.getXPathNodeName(),
          text = source.substring(start, end),
          start = start,
          end = end,
          beginLine = node.beginLine,
          children = children,
        )
      facts += fact
      repeat(node.numChildren) { visit(node.getChild(it))?.let(children::add) }
      return fact
    }

    visit(root)
    return facts
  }
}
