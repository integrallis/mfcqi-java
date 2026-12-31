package com.integrallis.mfcqi.depssecurity;

import com.integrallis.mfcqi.core.JavaSourceFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the dependencies declared in a codebase's Maven {@code pom.xml} files and Gradle scripts.
 * Mirrors the file-discovery loop of the Python {@code DependencySecurityMetric}.
 *
 * <p>The build is not run, so only direct dependencies are found. Declarations whose version cannot
 * be determined are kept in {@link DeclaredDependencies#unresolved()} rather than dropped.
 */
public final class DependencyExtractor {

  private DependencyExtractor() {}

  /**
   * Finds every dependency with a known version declared under {@code root}.
   *
   * @param root the directory to search; a non-directory or {@code null} yields an empty list
   * @return the dependencies, without duplicates
   */
  public static List<Dependency> extractAll(Path root) {
    return extract(root).resolved();
  }

  /**
   * Finds every dependency declared under {@code root}.
   *
   * @param root the directory to search; a non-directory or {@code null} yields no dependencies
   * @return the dependencies, with and without a known version
   */
  public static DeclaredDependencies extract(Path root) {
    DeclaredDependencies out = new DeclaredDependencies();
    if (root == null || !Files.isDirectory(root)) {
      return out;
    }
    Path base = root.toAbsolutePath().normalize();
    for (Path file : buildFiles(base)) {
      try {
        if (file.endsWith("pom.xml")) {
          MavenDependencies.read(file, out);
        } else {
          GradleDependencies.read(file, base, out);
        }
      } catch (IOException e) {
        out.addUnresolved("everything in " + base.relativize(file) + " (unreadable)");
      }
    }
    return out;
  }

  private static List<Path> buildFiles(Path root) {
    try (Stream<Path> walk = Files.walk(root)) {
      // Build output and installed packages declare dependencies too, but not this project's.
      return walk.filter(Files::isRegularFile)
          .filter(p -> JavaSourceFiles.shouldAnalyzeFile(root.relativize(p)))
          .filter(
              p ->
                  p.endsWith("pom.xml")
                      || GradleDependencies.isScript(String.valueOf(p.getFileName())))
          .sorted()
          .collect(Collectors.toList());
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to walk " + root, e);
    }
  }
}
