package com.integrallis.mfcqi.metrics;

import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.MethodReferenceExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.integrallis.mfcqi.core.Metric;
import com.integrallis.mfcqi.metrics.internal.ClassMembers;
import com.integrallis.mfcqi.metrics.internal.OoTypes;
import com.integrallis.mfcqi.metrics.internal.ParsedFile;
import com.integrallis.mfcqi.metrics.internal.ParsedSources;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lack of Cohesion of Methods (LCOM4): the number of unrelated groups of methods in a class,
 * averaged across classes. Port of {@code mfcqi/metrics/cohesion.py:LackOfCohesionOfMethods}.
 *
 * <p>Methods are related if they use a common field or one calls the other. A method that uses
 * nothing from the class is a group of its own. Left out are methods that cannot show cohesion
 * either way: {@code Object} protocol overrides, static methods, test cases, and trivial ones
 * (accessors, constants, methods without a body).
 *
 * <p>Classes with fewer than two remaining methods say nothing about cohesion and are not averaged
 * in, so that small classes cannot hide an incohesive one.
 */
public final class LackOfCohesionOfMethods extends Metric<Double> {

  private static final Set<String> PROTOCOL_METHODS =
      Set.of("toString", "equals", "hashCode", "compareTo");

  @Override
  protected boolean validateCodebase(Path codebase) {
    return codebase != null
        && (java.nio.file.Files.isDirectory(codebase)
            || java.nio.file.Files.isRegularFile(codebase));
  }

  @Override
  public Double extract(Path codebase) {
    double sum = 0.0;
    int count = 0;
    for (ParsedFile file : ParsedSources.parseAll(codebase)) {
      for (TypeDeclaration<?> cls : OoTypes.in(file)) {
        int groups = unrelatedGroups(cls, file);
        if (groups > 0) {
          sum += groups;
          count++;
        }
      }
    }
    return count == 0 ? 0.0 : sum / count;
  }

  /** Number of unrelated method groups, or {@code 0} if there are fewer than two methods. */
  private static int unrelatedGroups(TypeDeclaration<?> cls, ParsedFile file) {
    Set<String> fields = fieldsOf(cls);
    Set<String> foreignMethods = methodsNotOwned(cls, file);
    Map<String, Set<String>> usedByMethod = new LinkedHashMap<>();
    Map<String, Set<String>> usedByTrivial = new LinkedHashMap<>();
    for (MethodDeclaration method : ClassMembers.methodsOf(cls)) {
      if (method.isStatic() || PROTOCOL_METHODS.contains(method.getNameAsString())) {
        continue;
      }
      Set<String> used = usedFields(method, fields);
      used.addAll(usedMethods(method, cls, foreignMethods));
      // Overloads count as one member.
      (ClassMembers.isTrivial(method) ? usedByTrivial : usedByMethod)
          .computeIfAbsent(methodKey(method.getNameAsString()), k -> new HashSet<>())
          .addAll(used);
    }
    if (usedByMethod.size() <= 1) {
      return 0;
    }

    List<Set<String>> groups = new ArrayList<>();
    usedByMethod.forEach(
        (name, used) -> {
          // Its own name connects it to callers; an accessor stands for what it accesses.
          Set<String> group = new HashSet<>(used);
          group.add(name);
          for (String member : used) {
            group.addAll(usedByTrivial.getOrDefault(member, Set.of()));
          }
          List<Set<String>> unrelated = new ArrayList<>();
          for (Set<String> other : groups) {
            if (java.util.Collections.disjoint(other, group)) {
              unrelated.add(other);
            } else {
              group.addAll(other);
            }
          }
          groups.clear();
          groups.addAll(unrelated);
          groups.add(group);
        });
    return groups.size();
  }

  private static Set<String> fieldsOf(TypeDeclaration<?> cls) {
    Set<String> fields = new HashSet<>();
    for (FieldDeclaration field : cls.getFields()) {
      for (VariableDeclarator variable : field.getVariables()) {
        fields.add(variable.getNameAsString());
      }
    }
    if (cls instanceof RecordDeclaration) {
      for (Parameter component : ((RecordDeclaration) cls).getParameters()) {
        fields.add(component.getNameAsString());
      }
    }
    return fields;
  }

  /** Static methods of the class and static imports: calling them says nothing about cohesion. */
  private static Set<String> methodsNotOwned(TypeDeclaration<?> cls, ParsedFile file) {
    Set<String> names = new HashSet<>();
    for (ImportDeclaration declaration : file.compilationUnit().getImports()) {
      if (declaration.isStatic() && !declaration.isAsterisk()) {
        names.add(declaration.getName().getIdentifier());
      }
    }
    for (MethodDeclaration method : cls.getMethods()) {
      if (method.isStatic()) {
        names.add(method.getNameAsString());
      }
    }
    return names;
  }

  /**
   * Fields used through {@code this.field} or, as is idiomatic in Java, by bare name. Shadowing by
   * locals cannot be ruled out without symbol resolution.
   */
  private static Set<String> usedFields(MethodDeclaration method, Set<String> fields) {
    Set<String> used = new HashSet<>();
    for (FieldAccessExpr access : method.findAll(FieldAccessExpr.class)) {
      if (access.getScope() instanceof ThisExpr) {
        used.add(access.getNameAsString());
      }
    }
    for (NameExpr name : method.findAll(NameExpr.class)) {
      if (fields.contains(name.getNameAsString())) {
        used.add(name.getNameAsString());
      }
    }
    return used;
  }

  /** Own and inherited instance methods called on {@code this}, like {@code self.x()} in Python. */
  private static Set<String> usedMethods(
      MethodDeclaration method, TypeDeclaration<?> cls, Set<String> foreignMethods) {
    boolean inherits =
        cls instanceof ClassOrInterfaceDeclaration
            && !((ClassOrInterfaceDeclaration) cls).getExtendedTypes().isEmpty();
    Set<String> used = new HashSet<>();
    for (MethodCallExpr call : method.findAll(MethodCallExpr.class)) {
      String name = call.getNameAsString();
      boolean onThis = call.getScope().map(ThisExpr.class::isInstance).orElse(true);
      if (onThis
          && !foreignMethods.contains(name)
          && (inherits || !cls.getMethodsByName(name).isEmpty())) {
        used.add(methodKey(name));
      }
    }
    for (MethodReferenceExpr reference : method.findAll(MethodReferenceExpr.class)) {
      if (reference.getScope() instanceof ThisExpr) {
        used.add(methodKey(reference.getIdentifier()));
      }
    }
    return used;
  }

  /** Keeps a method distinct from a field of the same name, which Python cannot have. */
  private static String methodKey(String name) {
    return name + "()";
  }

  @Override
  public double normalize(Double value) {
    // Verbatim port of Python normalize():
    //   v <= 1  : 1.0
    //   v <= 3  : 1.0 - ((v-1)/2) * 0.3
    //   v <= 6  : 0.7 - ((v-3)/3) * 0.3
    //   else    : max(0, 0.4 - ((v-6)/6) * 0.4)
    if (value == null) {
      return 1.0;
    }
    double v = value;
    if (v <= 1.0) {
      return 1.0;
    }
    if (v <= 3.0) {
      return 1.0 - ((v - 1.0) / 2.0) * 0.3;
    }
    if (v <= 6.0) {
      return 0.7 - ((v - 3.0) / 3.0) * 0.3;
    }
    return Math.max(0.0, 0.4 - ((v - 6.0) / 6.0) * 0.4);
  }

  @Override
  public double getWeight() {
    return 0.50;
  }

  @Override
  public String getName() {
    return "Lack of Cohesion of Methods";
  }
}
