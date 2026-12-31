package com.integrallis.mfcqi.depssecurity;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The dependencies a codebase declares: those with a known version, and those that cannot be
 * checked because their version is unknown, for example because it comes from an external BOM.
 */
public final class DeclaredDependencies {

  private static final Pattern FIXED_VERSION = Pattern.compile("(?=.*\\d)\\w[\\w.+-]*(?<!\\+)");

  private final Set<Dependency> resolved = new LinkedHashSet<>();
  private final Set<String> unresolved = new LinkedHashSet<>();

  DeclaredDependencies() {}

  /** Records {@code module}, as unresolved unless {@code version} is one exact version. */
  void add(String module, String version) {
    if (version != null && FIXED_VERSION.matcher(version).matches()) {
      resolved.add(new Dependency("Maven", module, version));
    } else {
      unresolved.add(module);
    }
  }

  void addUnresolved(String description) {
    unresolved.add(description);
  }

  /** Dependencies with a known version, without duplicates. */
  public List<Dependency> resolved() {
    return List.copyOf(resolved);
  }

  /** Declarations whose version could not be determined anywhere in the codebase. */
  public List<String> unresolved() {
    Set<String> out = new LinkedHashSet<>(unresolved);
    resolved.forEach(dependency -> out.remove(dependency.packageName()));
    return List.copyOf(out);
  }
}
