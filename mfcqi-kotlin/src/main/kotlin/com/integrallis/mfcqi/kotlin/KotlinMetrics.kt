package com.integrallis.mfcqi.kotlin

import com.integrallis.mfcqi.core.Metric
import com.integrallis.mfcqi.core.SourceCoverage
import com.integrallis.mfcqi.duplication.CodeDuplication
import com.integrallis.mfcqi.kotlin.internal.KotlinSmellDetector
import com.integrallis.mfcqi.kotlin.internal.KotlinSourceFiles
import com.integrallis.mfcqi.kotlin.internal.KotlinTestSmellDetector
import com.integrallis.mfcqi.kotlin.internal.PmdKotlinAnalysis
import com.integrallis.mfcqi.smells.CodeSmellDensity
import java.nio.file.Path

/**
 * Entry point for Kotlin analysis: the metric set and the source detector the calculator uses to
 * recognize a Kotlin codebase. Java callers (the CLI) consume these as static methods.
 */
object KotlinMetrics {

  /** Kotlin-aware implementations of every Java source metric category. */
  @JvmStatic
  fun all(): List<Metric<*>> =
    listOf(
      KotlinCyclomaticComplexity(),
      KotlinCognitiveComplexity(),
      KotlinHalsteadVolume(),
      KotlinMaintainabilityIndex(),
      CodeDuplication(KotlinSourceFiles::find),
      KotlinDocumentationCoverage(),
      KotlinSecurityMetric(),
      CodeSmellDensity(
        listOf(KotlinSmellDetector(), KotlinTestSmellDetector()),
        KotlinSourceFiles::find
      ),
      KotlinRFCMetric(),
      KotlinDITMetric(),
      KotlinMHFMetric(),
      KotlinCouplingBetweenObjects(),
      KotlinLackOfCohesionOfMethods(),
    )

  /**
   * True if [codebase] contains any Kotlin source — the calculator's analyzable-source detector.
   */
  @JvmStatic fun hasSource(codebase: Path): Boolean = KotlinSourceFiles.find(codebase).isNotEmpty()

  /** Which Kotlin files under [codebase] could be parsed. */
  @JvmStatic
  fun coverage(codebase: Path): SourceCoverage = PmdKotlinAnalysis.analyze(codebase).coverage
}
