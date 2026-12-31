package com.integrallis.mfcqi.core;

import java.util.Objects;

/** A source file that could not be parsed, and so is missing from the score. */
public final class ParseFailure {

  private final String file;
  private final int line;
  private final String reason;

  /**
   * Creates a failure.
   *
   * @param file path relative to the analyzed root, with forward slashes
   * @param line 1-based line of the first problem, or {@code 0} if unknown
   * @param reason what went wrong
   */
  public ParseFailure(String file, int line, String reason) {
    this.file = Objects.requireNonNull(file, "file");
    this.line = line;
    this.reason = Objects.requireNonNull(reason, "reason");
  }

  /** Path relative to the analyzed root, with forward slashes. */
  public String file() {
    return file;
  }

  /** 1-based line of the first problem, or {@code 0} if unknown. */
  public int line() {
    return line;
  }

  /** What went wrong. */
  public String reason() {
    return reason;
  }

  /** {@code file:line: reason}, without the line when it is unknown. */
  @Override
  public String toString() {
    return file + (line > 0 ? ":" + line : "") + ": " + reason;
  }
}
