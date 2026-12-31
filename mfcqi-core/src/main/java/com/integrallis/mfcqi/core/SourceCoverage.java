package com.integrallis.mfcqi.core;

import com.github.javaparser.ParseProblemException;
import com.github.javaparser.Problem;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * How much of a codebase could be parsed, so a partial analysis is never mistaken for a full one.
 */
public final class SourceCoverage {

  /** No source files at all. */
  public static final SourceCoverage NONE = new SourceCoverage(0, List.of());

  private final int discovered;
  private final List<ParseFailure> failures;

  /**
   * Creates a coverage summary.
   *
   * @param discovered number of source files found
   * @param failures the files among them that could not be parsed
   */
  public SourceCoverage(int discovered, List<ParseFailure> failures) {
    this.discovered = discovered;
    this.failures = List.copyOf(failures);
  }

  /** Parses every Java file the metrics analyze and records the ones that fail. */
  public static SourceCoverage ofJava(Path codebase) {
    List<Path> files = JavaSourceFiles.findAll(codebase);
    List<ParseFailure> failures = new ArrayList<>();
    for (Path file : files) {
      try {
        JavaSourceParser.parse(Files.readString(file, StandardCharsets.UTF_8));
      } catch (ParseProblemException e) {
        failures.add(syntaxFailure(relativeName(codebase, file), e));
      } catch (IOException | RuntimeException e) {
        failures.add(new ParseFailure(relativeName(codebase, file), 0, "unreadable: " + e));
      }
    }
    return new SourceCoverage(files.size(), failures);
  }

  /** Name of {@code file} below {@code codebase}, with forward slashes. */
  public static String relativeName(Path codebase, Path file) {
    Path name = file.equals(codebase) ? file.getFileName() : codebase.relativize(file);
    return String.valueOf(name).replace('\\', '/');
  }

  private static ParseFailure syntaxFailure(String file, ParseProblemException e) {
    if (e.getProblems().isEmpty()) {
      return new ParseFailure(file, 0, "syntax error");
    }
    Problem problem = e.getProblems().get(0);
    int line =
        problem
            .getLocation()
            .flatMap(range -> range.getBegin().getRange())
            .map(range -> range.begin.line)
            .orElse(0);
    // JavaParser goes on to list every token it would have accepted.
    String reason = problem.getMessage().split(", expected one of|\\R", 2)[0];
    return new ParseFailure(file, line, reason);
  }

  /** Combines the coverage of two languages or paths. */
  public SourceCoverage plus(SourceCoverage other) {
    List<ParseFailure> all = new ArrayList<>(failures);
    all.addAll(other.failures);
    return new SourceCoverage(discovered + other.discovered, all);
  }

  /** Number of source files found. */
  public int discovered() {
    return discovered;
  }

  /** Number of files that contribute to the score. */
  public int parsed() {
    return discovered - failures.size();
  }

  /** The files that could not be parsed. */
  public List<ParseFailure> failures() {
    return failures;
  }
}
