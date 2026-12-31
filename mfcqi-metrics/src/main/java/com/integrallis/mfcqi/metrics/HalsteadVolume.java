package com.integrallis.mfcqi.metrics;

import com.integrallis.mfcqi.core.Metric;
import com.integrallis.mfcqi.metrics.internal.HalsteadCounter;
import com.integrallis.mfcqi.metrics.internal.ParsedFile;
import com.integrallis.mfcqi.metrics.internal.ParsedSources;
import java.nio.file.Path;
import java.util.List;

/**
 * Halstead Volume averaged across files. {@code V = (N1 + N2) * log2(n1 + n2)} where {@code Nk} is
 * the total count of operators/operands and {@code nk} is the unique count.
 *
 * <p>Port of {@code mfcqi/metrics/complexity.py:HalsteadComplexity}. {@link HalsteadCounter} counts
 * the same constructs as radon, so the Python normalization curve ({@code 1 - tanh(V/2500)}, cutoff
 * 5000) is used unchanged.
 */
public final class HalsteadVolume extends Metric<Double> {

  @Override
  protected boolean validateCodebase(Path codebase) {
    return codebase != null
        && (java.nio.file.Files.isDirectory(codebase)
            || java.nio.file.Files.isRegularFile(codebase));
  }

  @Override
  public Double extract(Path codebase) {
    List<ParsedFile> files = ParsedSources.parseAll(codebase);
    if (files.isEmpty()) {
      // Default to minimal volume if no functions found — matches Python `return 0.0`.
      return 0.0;
    }
    double sum = 0.0;
    for (ParsedFile file : files) {
      sum += HalsteadCounter.volume(file);
    }
    return sum / files.size();
  }

  @Override
  public double normalize(Double value) {
    // Verbatim port of the Python curve:
    //   if value <= 0:     return 1.0
    //   elif value >= 5000: return 0.0
    //   else: normalized = 1.0 - tanh(value / 2500.0); clamp [0, 1]
    if (value == null) {
      return 1.0;
    }
    double v = value;
    if (v <= 0.0) {
      return 1.0;
    }
    if (v >= 5000.0) {
      return 0.0;
    }
    double normalized = 1.0 - Math.tanh(v / 2500.0);
    return Math.max(0.0, Math.min(1.0, normalized));
  }

  @Override
  public double getWeight() {
    return 0.65;
  }

  @Override
  public String getName() {
    return "Halstead Volume";
  }
}
