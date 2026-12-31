package com.integrallis.mfcqi.metrics.internal;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.LiteralExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.UnaryExpr;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Computes Halstead Volume {@code V = (N1 + N2) * log2(n1 + n2)} for a parsed Java file using the
 * same counting rules as radon's {@code HalsteadVisitor}, which backs the Python reference.
 *
 * <p>Radon counts only operator expressions and their direct operands:
 *
 * <ul>
 *   <li>arithmetic, bitwise, and comparison: one operator, two operands
 *   <li>a same-operator boolean chain ({@code a && b && c}): one operator, one operand per term
 *   <li>unary: one operator, one operand
 *   <li>compound assignment: one operator, two operands; {@code i++} counts as {@code i += 1}, the
 *       only way to write it in Python
 * </ul>
 *
 * <p>Operands are distinguished per enclosing method, and a compound operand is always distinct.
 * Counting the same constructs as radon puts volumes on the same scale, so the Python-calibrated
 * curves apply unchanged and no language correction factor is needed.
 */
public final class HalsteadCounter {

  private final Set<String> uniqueOperators = new HashSet<>();
  private final Set<List<Object>> uniqueOperands = new HashSet<>();
  private long operators;
  private long operands;

  private HalsteadCounter() {}

  /** Compute volume for a parsed file; {@code 0.0} if it contains no operator expressions. */
  public static double volume(ParsedFile file) {
    HalsteadCounter counter = new HalsteadCounter();
    file.compilationUnit().walk(counter::count);
    int vocabulary = counter.uniqueOperators.size() + counter.uniqueOperands.size();
    if (vocabulary <= 1) {
      return 0.0;
    }
    return (counter.operators + counter.operands) * (Math.log(vocabulary) / Math.log(2.0));
  }

  private void count(Node node) {
    if (node instanceof BinaryExpr) {
      countBinary((BinaryExpr) node);
    } else if (node instanceof UnaryExpr) {
      countUnary((UnaryExpr) node);
    } else if (node instanceof AssignExpr) {
      AssignExpr assign = (AssignExpr) node;
      // Plain "=" is not an operator to radon.
      assign
          .getOperator()
          .toBinaryOperator()
          .ifPresent(
              op ->
                  record(
                      node, op.asString(), Arrays.asList(assign.getTarget(), assign.getValue())));
    }
  }

  private void countBinary(BinaryExpr expr) {
    if (!isLogical(expr)) {
      record(expr, expr.getOperator().asString(), Arrays.asList(expr.getLeft(), expr.getRight()));
      return;
    }
    Node parent = expr.getParentNode().orElse(null);
    if (parent instanceof BinaryExpr
        && ((BinaryExpr) parent).getOperator() == expr.getOperator()
        && ((BinaryExpr) parent).getLeft() == expr) {
      return; // Continuation of a chain already recorded at its topmost node.
    }
    List<Object> terms = new ArrayList<>();
    Expression current = expr;
    while (current instanceof BinaryExpr
        && ((BinaryExpr) current).getOperator() == expr.getOperator()) {
      terms.add(((BinaryExpr) current).getRight());
      current = ((BinaryExpr) current).getLeft();
    }
    terms.add(current);
    record(expr, expr.getOperator().asString(), terms);
  }

  private void countUnary(UnaryExpr expr) {
    switch (expr.getOperator()) {
      case PREFIX_INCREMENT:
      case POSTFIX_INCREMENT:
        record(expr, "+", Arrays.asList(expr.getExpression(), "1"));
        break;
      case PREFIX_DECREMENT:
      case POSTFIX_DECREMENT:
        record(expr, "-", Arrays.asList(expr.getExpression(), "1"));
        break;
      default:
        record(
            expr,
            "unary" + expr.getOperator().asString(),
            Collections.singletonList(expr.getExpression()));
        break;
    }
  }

  private static boolean isLogical(BinaryExpr expr) {
    return expr.getOperator() == BinaryExpr.Operator.AND
        || expr.getOperator() == BinaryExpr.Operator.OR;
  }

  private void record(Node at, String operator, List<?> operandNodes) {
    uniqueOperators.add(operator);
    operators++;
    String context = enclosingCallable(at);
    for (Object operand : operandNodes) {
      operands++;
      uniqueOperands.add(Arrays.asList(context, operandKey(operand)));
    }
  }

  private static String enclosingCallable(Node node) {
    Node current = node.getParentNode().orElse(null);
    while (current != null) {
      if (current instanceof CallableDeclaration) {
        return ((CallableDeclaration<?>) current).getNameAsString();
      }
      current = current.getParentNode().orElse(null);
    }
    return "";
  }

  /** Name or literal text; anything compound is keyed by position so it is always distinct. */
  private static Object operandKey(Object operand) {
    Object current = operand;
    while (current instanceof EnclosedExpr) {
      current = ((EnclosedExpr) current).getInner();
    }
    if (current instanceof NameExpr) {
      return ((NameExpr) current).getNameAsString();
    }
    if (current instanceof FieldAccessExpr) {
      return ((FieldAccessExpr) current).getNameAsString();
    }
    if (current instanceof LiteralExpr || current instanceof String) {
      return current.toString();
    }
    return ((Node) current).getRange().<Object>map(range -> range).orElse(current);
  }
}
