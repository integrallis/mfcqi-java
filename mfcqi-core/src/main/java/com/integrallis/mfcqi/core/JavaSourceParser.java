package com.integrallis.mfcqi.core;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;

/**
 * Single entry point for parsing Java source at a modern language level.
 *
 * <p>JavaParser's {@code StaticJavaParser} defaults to an older language level, which rejects
 * records, text blocks, switch expressions, pattern matching, and sealed types. Because metrics
 * skip unparseable files, those files silently dropped out of the score. Every module parses
 * through this class so they all agree on what is analyzable.
 */
public final class JavaSourceParser {

  /** Newest language level fully supported by the bundled JavaParser. */
  static final ParserConfiguration.LanguageLevel LANGUAGE_LEVEL =
      ParserConfiguration.LanguageLevel.JAVA_21;

  private JavaSourceParser() {}

  /**
   * Parses Java source text.
   *
   * @param source the source of one compilation unit
   * @return the parsed compilation unit
   * @throws ParseProblemException if the source is not valid Java
   */
  public static CompilationUnit parse(String source) {
    ParserConfiguration configuration = new ParserConfiguration().setLanguageLevel(LANGUAGE_LEVEL);
    ParseResult<CompilationUnit> result = new JavaParser(configuration).parse(source);
    if (!result.isSuccessful() || result.getResult().isEmpty()) {
      throw new ParseProblemException(result.getProblems());
    }
    return result.getResult().get();
  }
}
