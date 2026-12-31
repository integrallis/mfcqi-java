package com.integrallis.mfcqi.metrics.internal;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.AnnotationDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The type declarations the OO metrics treat as classes: classes, interfaces, enums, and records.
 * Python's {@code ast.ClassDef} covers all of these (dataclasses and {@code Enum} subclasses are
 * plain classes), so restricting the Java side to {@code class}/{@code interface} skewed scores.
 */
public final class OoTypes {

  private OoTypes() {}

  /** Every class-like declaration in the file, including nested ones. */
  public static List<TypeDeclaration<?>> in(ParsedFile file) {
    List<TypeDeclaration<?>> out = new ArrayList<>();
    for (TypeDeclaration<?> type : file.compilationUnit().findAll(TypeDeclaration.class)) {
      if (!(type instanceof AnnotationDeclaration)) {
        out.add(type);
      }
    }
    return out;
  }

  /** True if the nearest enclosing type declaration of {@code node} is {@code type}. */
  public static boolean directlyEncloses(TypeDeclaration<?> type, Node node) {
    Optional<Node> parent = node.getParentNode();
    while (parent.isPresent()) {
      if (parent.get() instanceof TypeDeclaration) {
        return parent.get() == type;
      }
      parent = parent.get().getParentNode();
    }
    return false;
  }
}
