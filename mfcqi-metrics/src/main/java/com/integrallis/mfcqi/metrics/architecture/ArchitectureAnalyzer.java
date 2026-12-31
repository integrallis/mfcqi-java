package com.integrallis.mfcqi.metrics.architecture;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.TypeParameter;
import com.integrallis.mfcqi.metrics.internal.ParsedFile;
import com.integrallis.mfcqi.metrics.internal.ParsedSources;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Measures dependency cycles and propagation cost between Java source files and packages.
 * Counterpart of {@code mfcqi/architecture/analyzer.py}.
 *
 * <p>The results are informational: they are reported next to the MFCQI score but are not part of
 * it, because thresholds have not been calibrated against reference projects.
 *
 * <p>Types are resolved by name from imports, the file's own package, and wildcard imports. Kotlin
 * sources are not analyzed.
 */
public final class ArchitectureAnalyzer {

  /** Fully qualified top-level type name to the name of the file declaring it. */
  private final Map<String, String> moduleByType = new HashMap<>();

  private ArchitectureAnalyzer() {}

  /**
   * Analyzes the Java sources under a directory.
   *
   * @param codebase the directory to analyze
   * @return the report, or empty if {@code codebase} is not a directory containing Java types
   */
  public static Optional<ArchitectureReport> analyze(Path codebase) {
    if (codebase == null || !Files.isDirectory(codebase)) {
      return Optional.empty();
    }
    return new ArchitectureAnalyzer().analyze(ParsedSources.parseAll(codebase));
  }

  private Optional<ArchitectureReport> analyze(List<ParsedFile> files) {
    DependencyGraph modules = new DependencyGraph();
    DependencyGraph packages = new DependencyGraph();
    for (ParsedFile file : files) {
      CompilationUnit unit = file.compilationUnit();
      for (TypeDeclaration<?> type : unit.getTypes()) {
        moduleByType.putIfAbsent(
            qualify(packageOf(unit), type.getNameAsString()), moduleName(file));
      }
      if (!unit.getTypes().isEmpty()) {
        modules.addNode(moduleName(file));
        packages.addNode(packageLabel(packageOf(unit)));
      }
    }
    if (moduleByType.isEmpty()) {
      return Optional.empty();
    }
    for (ParsedFile file : files) {
      CompilationUnit unit = file.compilationUnit();
      if (unit.getTypes().isEmpty()) {
        continue; // package-info.java and module-info.java
      }
      for (String type : usedTypes(unit)) {
        modules.addDependency(moduleName(file), moduleByType.get(type));
        packages.addDependency(packageLabel(packageOf(unit)), packageLabel(parentOf(type)));
      }
    }
    return Optional.of(new ArchitectureReport(modules.summarize(), packages.summarize()));
  }

  /** Fully qualified names of the analyzed top-level types that a file refers to. */
  private Set<String> usedTypes(CompilationUnit unit) {
    Set<String> used = new HashSet<>();
    // Names that cannot mean a type of the same package or of a wildcard import.
    Set<String> taken = new HashSet<>();
    unit.findAll(TypeDeclaration.class).forEach(t -> taken.add(t.getNameAsString()));
    unit.findAll(TypeParameter.class).forEach(t -> taken.add(t.getNameAsString()));

    Set<String> visiblePackages = new HashSet<>();
    visiblePackages.add(packageOf(unit));
    for (ImportDeclaration declaration : unit.getImports()) {
      String name = declaration.getNameAsString();
      resolveQualified(name).ifPresent(used::add);
      if (!declaration.isAsterisk()) {
        taken.add(name.substring(name.lastIndexOf('.') + 1));
      } else if (!declaration.isStatic()) {
        visiblePackages.add(name);
      }
    }

    for (String name : referencedNames(unit)) {
      int dot = name.indexOf('.');
      String first = dot < 0 ? name : name.substring(0, dot);
      if (dot > 0) {
        resolveQualified(name).ifPresent(used::add);
      }
      if (!taken.contains(first)) {
        for (String visible : visiblePackages) {
          String candidate = qualify(visible, first);
          if (moduleByType.containsKey(candidate)) {
            used.add(candidate);
          }
        }
      }
    }
    return used;
  }

  /** Simple or dotted names that may denote types: declared types, annotations, static scopes. */
  private static Set<String> referencedNames(CompilationUnit unit) {
    Set<String> names = new HashSet<>();
    unit.findAll(ClassOrInterfaceType.class).forEach(t -> names.add(t.getNameWithScope()));
    unit.findAll(AnnotationExpr.class).forEach(a -> names.add(a.getNameAsString()));
    unit.findAll(NameExpr.class).forEach(n -> names.add(n.getNameAsString()));
    unit.findAll(FieldAccessExpr.class).stream()
        .map(FieldAccessExpr::toString)
        .filter(text -> text.matches("[\\w.]+"))
        .forEach(names::add);
    return names;
  }

  /** Finds the analyzed type a dotted name refers to: itself, or the type enclosing a member. */
  private Optional<String> resolveQualified(String name) {
    for (String prefix = name; !prefix.isEmpty(); prefix = parentOf(prefix)) {
      if (moduleByType.containsKey(prefix)) {
        return Optional.of(prefix);
      }
    }
    return Optional.empty();
  }

  private static String moduleName(ParsedFile file) {
    Path fileName = file.path().getFileName();
    String stem = fileName == null ? "" : fileName.toString().replaceFirst("\\.java$", "");
    return qualify(packageOf(file.compilationUnit()), stem);
  }

  private static String packageOf(CompilationUnit unit) {
    return unit.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
  }

  private static String packageLabel(String name) {
    return name.isEmpty() ? "(top level)" : name;
  }

  private static String parentOf(String name) {
    return name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "";
  }

  private static String qualify(String packageName, String name) {
    return packageName.isEmpty() ? name : packageName + "." + name;
  }
}
