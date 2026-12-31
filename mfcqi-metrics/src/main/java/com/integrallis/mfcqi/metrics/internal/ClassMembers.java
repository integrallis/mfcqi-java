package com.integrallis.mfcqi.metrics.internal;

import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.LiteralExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.github.javaparser.ast.expr.UnaryExpr;
import com.github.javaparser.ast.stmt.EmptyStmt;
import com.github.javaparser.ast.stmt.ExpressionStmt;
import com.github.javaparser.ast.stmt.ReturnStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.ThrowStmt;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Classification of class members shared by the OO metrics; the counterpart of {@code
 * mfcqi/metrics/class_members.py}.
 */
public final class ClassMembers {

  private static final Pattern TEST_NAME = Pattern.compile("test($|_|[A-Z0-9]).*");

  private ClassMembers() {}

  /**
   * Methods declared directly in {@code type}, except test cases. Test cases are independent of
   * each other and never hidden, so counting them would report every test class as badly designed.
   */
  public static List<MethodDeclaration> methodsOf(TypeDeclaration<?> type) {
    return type.getMethods().stream().filter(m -> !isTestCase(m)).collect(Collectors.toList());
  }

  private static boolean isTestCase(MethodDeclaration method) {
    return TEST_NAME.matcher(method.getNameAsString()).matches()
        || method.getAnnotations().stream()
            .anyMatch(a -> a.getName().getIdentifier().endsWith("Test"));
  }

  /** True if the method has no body, returns a constant, or only gets or sets a value. */
  public static boolean isTrivial(MethodDeclaration method) {
    if (method.getBody().isEmpty() || method.getBody().get().isEmpty()) {
      return true;
    }
    List<Statement> statements = method.getBody().get().getStatements();
    if (statements.size() > 1) {
      return false;
    }
    Statement statement = statements.get(0);
    if (statement instanceof ReturnStmt) {
      return ((ReturnStmt) statement).getExpression().map(ClassMembers::isSimple).orElse(true);
    }
    if (statement instanceof ExpressionStmt) {
      Expression expression = ((ExpressionStmt) statement).getExpression();
      return expression instanceof AssignExpr
          && ((AssignExpr) expression).getOperator() == AssignExpr.Operator.ASSIGN
          && isSimple(((AssignExpr) expression).getValue());
    }
    return statement instanceof ThrowStmt || statement instanceof EmptyStmt;
  }

  private static boolean isSimple(Expression expression) {
    Expression e = expression;
    if (e instanceof UnaryExpr) {
      e = ((UnaryExpr) e).getExpression();
    }
    if (e instanceof FieldAccessExpr) {
      e = ((FieldAccessExpr) e).getScope();
    }
    return e instanceof LiteralExpr || e instanceof NameExpr || e instanceof ThisExpr;
  }
}
