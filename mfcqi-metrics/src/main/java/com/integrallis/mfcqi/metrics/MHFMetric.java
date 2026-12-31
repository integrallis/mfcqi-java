package com.integrallis.mfcqi.metrics;

import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.integrallis.mfcqi.core.Metric;
import com.integrallis.mfcqi.metrics.internal.ClassMembers;
import com.integrallis.mfcqi.metrics.internal.OoTypes;
import com.integrallis.mfcqi.metrics.internal.ParsedFile;
import com.integrallis.mfcqi.metrics.internal.ParsedSources;
import java.nio.file.Path;

/**
 * Method Hiding Factor (MHF): the share of private methods over all classes together, as defined by
 * the MOOD metrics suite (Brito e Abreu &amp; Carapuca, 1994). Port of {@code
 * mfcqi/metrics/mhf.py:MHFMetric}.
 *
 * <p>Python's {@code _name} convention maps to the {@code private} modifier. {@code protected} is
 * not counted as hidden. Declared constructors count towards the total, like Python's {@code
 * __init__}. Interfaces and test cases are left out because their methods cannot be hidden.
 */
public final class MHFMetric extends Metric<Double> {

  /** Lower end of the 8-25% range suggested for MHF; hiding more earns nothing extra. */
  public static final double TARGET_MHF = 0.08;

  /**
   * Score when nothing is hidden. Small, well-designed classes often have only public methods, so
   * this is weak evidence of a problem, not a failure.
   */
  public static final double ALL_PUBLIC_SCORE = 0.7;

  @Override
  protected boolean validateCodebase(Path codebase) {
    return codebase != null
        && (java.nio.file.Files.isDirectory(codebase)
            || java.nio.file.Files.isRegularFile(codebase));
  }

  @Override
  public Double extract(Path codebase) {
    int total = 0;
    int hidden = 0;
    for (ParsedFile file : ParsedSources.parseAll(codebase)) {
      for (TypeDeclaration<?> cls : OoTypes.in(file)) {
        if (cls instanceof ClassOrInterfaceDeclaration
            && ((ClassOrInterfaceDeclaration) cls).isInterface()) {
          continue;
        }
        total += cls.getConstructors().size();
        for (MethodDeclaration method : ClassMembers.methodsOf(cls)) {
          total++;
          if (method.isPrivate()) {
            hidden++;
          }
        }
      }
    }
    return total == 0 ? 0.0 : (double) hidden / total;
  }

  @Override
  public double normalize(Double value) {
    double mhf = value == null ? 0.0 : Math.max(0.0, value);
    return ALL_PUBLIC_SCORE + (1.0 - ALL_PUBLIC_SCORE) * Math.min(1.0, mhf / TARGET_MHF);
  }

  @Override
  public double getWeight() {
    return 0.55;
  }

  @Override
  public String getName() {
    return "mhf";
  }
}
