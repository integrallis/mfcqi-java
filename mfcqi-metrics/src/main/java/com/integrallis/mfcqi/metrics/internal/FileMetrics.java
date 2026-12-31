package com.integrallis.mfcqi.metrics.internal;

import com.github.javaparser.JavaToken;
import com.github.javaparser.Position;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.comments.Comment;
import com.github.javaparser.ast.nodeTypes.NodeWithRange;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.stmt.EmptyStmt;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.stmt.LabeledStmt;
import com.github.javaparser.ast.stmt.LocalClassDeclarationStmt;
import com.github.javaparser.ast.stmt.LocalRecordDeclarationStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.SwitchEntry;
import com.github.javaparser.ast.stmt.TryStmt;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * File-level inputs to the Maintainability Index, matching what radon's {@code mi_parameters} feeds
 * {@code mi_compute}: logical lines of code, and comment lines as a percentage of code lines. Using
 * physical lines instead would penalize Java for closing braces and for its Javadoc.
 */
public final class FileMetrics {

  private FileMetrics() {}

  /** Physical lines holding at least one code token (radon's {@code raw.sloc}). */
  public static int codeLines(ParsedFile file) {
    Set<Integer> lines = new HashSet<>();
    file.compilationUnit()
        .getTokenRange()
        .ifPresent(
            tokens -> {
              for (JavaToken token : tokens) {
                if (!token.getCategory().isWhitespaceOrComment()) {
                  token.getRange().ifPresent(r -> lines.add(r.begin.line));
                }
              }
            });
    return lines.size();
  }

  /** Logical lines: statements, clauses, and declarations (radon's {@code raw.lloc}). */
  public static int logicalLines(ParsedFile file) {
    int[] count = {0};
    file.compilationUnit().walk(node -> count[0] += logicalLinesOf(node));
    return count[0];
  }

  private static int logicalLinesOf(Node node) {
    if (node instanceof BlockStmt
        || node instanceof EmptyStmt
        || node instanceof LabeledStmt
        || node instanceof LocalClassDeclarationStmt
        || node instanceof LocalRecordDeclarationStmt) {
      return 0; // Pure containers: their contents are counted.
    }
    if (node instanceof IfStmt) {
      // "else if" is the nested IfStmt; a plain "else" is a logical line of its own.
      boolean plainElse =
          ((IfStmt) node).getElseStmt().filter(e -> !(e instanceof IfStmt)).isPresent();
      return plainElse ? 2 : 1;
    }
    if (node instanceof TryStmt) {
      return ((TryStmt) node).getFinallyBlock().isPresent() ? 2 : 1;
    }
    boolean counted =
        node instanceof Statement
            || node instanceof CatchClause
            || node instanceof SwitchEntry
            || node instanceof BodyDeclaration
            || node instanceof ImportDeclaration;
    return counted ? 1 : 0;
  }

  /**
   * Distinct lines covered by line and block comments. Javadoc is excluded, like docstrings in the
   * Python reference ({@code mi_visit(multi=False)}); it is scored by Documentation Coverage.
   */
  public static int commentLines(ParsedFile file) {
    Set<Integer> lines = new HashSet<>();
    for (Comment c : file.compilationUnit().getAllComments()) {
      if (!c.isJavadocComment()) {
        addRange(c, lines);
      }
    }
    return lines.size();
  }

  /** Total cyclomatic complexity across every executable unit in the file. */
  public static int totalCyclomaticComplexity(ParsedFile file) {
    int total = 0;
    for (int cc : CyclomaticUnits.complexitiesIn(file)) {
      total += cc;
    }
    return total;
  }

  private static void addRange(NodeWithRange<?> node, Set<Integer> out) {
    Optional<Position> begin = node.getRange().map(r -> r.begin);
    Optional<Position> end = node.getRange().map(r -> r.end);
    if (!begin.isPresent() || !end.isPresent()) {
      return;
    }
    for (int line = begin.get().line; line <= end.get().line; line++) {
      out.add(line);
    }
  }
}
