package com.integrallis.mfcqi.depssecurity;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads dependency declarations from a Gradle script without running it. Versions may be literals,
 * version catalog entries, or variables set to a literal in this script, in {@code
 * gradle.properties}, or in a script of an enclosing project.
 */
final class GradleDependencies {

  private static final String STRING =
      "(?:\"((?:\\$\\{[^}]*+\\}|\\\\.|[^\"\\\\])*+)\"|'((?:\\\\.|[^'\\\\])*+)')";

  private static final Pattern COMMENT_OR_STRING =
      Pattern.compile(STRING + "|//[^\\n]*+|/\\*(?s:.*?)\\*/");

  private static final Pattern CONFIGURATION =
      Pattern.compile(
          "(?<![\\w.$])[\"']?(?:\\w*(?:[iI]mplementation|[aA]pi|[cC]ompileOnly|[rR]untimeOnly"
              + "|[aA]nnotationProcessor)|compile|runtime|testCompile|testRuntime|kapt\\w*|ksp\\w*"
              + "|coreLibraryDesugaring)[\"']?(?:\\s*[(,]\\s*|[ \\t]+)");

  private static final Pattern WRAPPERS =
      Pattern.compile("(?:(?:[\\w.]+\\.)?(?:enforcedPlatform|platform|testFixtures)\\s*\\(\\s*)*");

  private static final Pattern STRING_ARGUMENT = Pattern.compile(STRING);
  private static final Pattern NEXT_ARGUMENT = Pattern.compile("\\s*\\)*\\s*,\\s*");

  private static final Pattern MAP_ARGUMENT =
      Pattern.compile(
          "group\\s*[:=]\\s*"
              + STRING
              + "\\s*,\\s*name\\s*[:=]\\s*"
              + STRING
              + "(?:\\s*,\\s*version\\s*[:=]\\s*(?:"
              + STRING
              + "|([\\w.]+)))?");

  /** A catalog accessor, or a constant such as {@code Deps.jackson}. */
  private static final Pattern REFERENCE = Pattern.compile("([a-zA-Z]\\w*)\\.([\\w.]+)");

  private static final Pattern FIND_IN_CATALOG =
      Pattern.compile("\\.find(Library|Bundle)\\(\\s*\"([^\"]+)\"");

  private static final Pattern COORDINATES =
      Pattern.compile("([\\w.-]+:[\\w.-]+)(?::(.*))?", Pattern.DOTALL);

  private static final Pattern ASSIGNMENT =
      Pattern.compile(
          "(?:\\bset\\(\\s*[\"']([\\w.-]+)[\"']\\s*,"
              + "|([\\w.-]+)(?:[\"']?\\]|\\s*:\\s*String)?\\s*(?:[:=]|by\\s+extra\\s*\\())\\s*"
              + STRING);

  private static final Pattern INTERPOLATION =
      Pattern.compile("\\$\\{([^}]*)\\}|\\$([a-zA-Z_]\\w*(?:\\.[a-zA-Z_]\\w*)*)");

  private static final Pattern CATALOG_VERSION =
      Pattern.compile("(\\w+)\\.versions\\.([\\w.]+?)(?:\\.get)?(?:\\(\\))?(?:\\.toString\\(\\))?");

  private static final Pattern VARIABLE = Pattern.compile("([\\w.-]+)[\"')\\]\\s]*(?:as String)?$");

  private static final int MAX_NESTING = 5;

  private final Map<String, String> variables = new HashMap<>();
  private final Map<String, VersionCatalog> catalogs = new HashMap<>();
  private final DeclaredDependencies out;

  private GradleDependencies(DeclaredDependencies out) {
    this.out = out;
  }

  static boolean isScript(String fileName) {
    return fileName.endsWith(".gradle") || fileName.endsWith(".gradle.kts");
  }

  /**
   * Adds the dependencies {@code script} declares.
   *
   * @param root the analyzed directory; enclosing directories count only if they belong to the same
   *     Gradle build
   */
  static void read(Path script, Path root, DeclaredDependencies out) throws IOException {
    GradleDependencies reader = new GradleDependencies(out);
    for (Path directory : enclosingProjects(script.getParent(), root)) {
      reader.readDirectory(directory);
      if (Files.isDirectory(directory.resolve("gradle"))) {
        reader.readDirectory(directory.resolve("gradle"));
      }
    }
    String source = withoutComments(Files.readString(script));
    reader.readVariables(source);
    reader.readDeclarations(source);
  }

  /** The directory and its parents in the same build, outermost first. */
  private static Deque<Path> enclosingProjects(Path directory, Path root) {
    Deque<Path> below = new ArrayDeque<>();
    Deque<Path> above = new ArrayDeque<>();
    for (Path dir = directory; dir != null; dir = dir.getParent()) {
      boolean inside = dir.startsWith(root);
      (inside ? below : above).push(dir);
      boolean hasSettings =
          Files.exists(dir.resolve("settings.gradle"))
              || Files.exists(dir.resolve("settings.gradle.kts"));
      if (hasSettings && (!inside || dir.equals(root))) {
        above.addAll(below);
        return above;
      }
    }
    return below;
  }

  private void readDirectory(Path directory) throws IOException {
    try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, Files::isRegularFile)) {
      for (Path file : files) {
        String name = String.valueOf(file.getFileName());
        if (name.endsWith(VersionCatalog.SUFFIX)) {
          String catalog = name.substring(0, name.length() - VersionCatalog.SUFFIX.length());
          catalogs.put(catalog, VersionCatalog.read(file));
        } else if (name.equals("gradle.properties")) {
          Properties properties = new Properties();
          properties.load(new StringReader(Files.readString(file)));
          properties.forEach((key, value) -> variables.put("" + key, ("" + value).trim()));
        } else if (isScript(name)) {
          readVariables(withoutComments(Files.readString(file)));
        }
      }
    }
  }

  private void readVariables(String source) {
    Matcher m = ASSIGNMENT.matcher(source);
    while (m.find()) {
      String name = either(m, 1);
      variables.put(name, either(m, 3));
      variables.put(name.substring(name.lastIndexOf('.') + 1), either(m, 3)); // ext.name = "..."
    }
  }

  private void readDeclarations(String source) {
    Matcher configuration = CONFIGURATION.matcher(source);
    while (configuration.find()) {
      int position = configuration.end();
      while (position >= 0) {
        position = readArgument(source, position);
      }
    }
    Matcher lookup = FIND_IN_CATALOG.matcher(source);
    while (lookup.find()) {
      String reference = ("Bundle".equals(lookup.group(1)) ? "bundles." : "") + lookup.group(2);
      if (catalogs.values().stream().noneMatch(catalog -> catalog.addTo(out, reference))) {
        out.addUnresolved("catalog entry " + lookup.group(2));
      }
    }
  }

  /** Reads one argument at {@code start}; returns where the next one starts, or {@code -1}. */
  private int readArgument(String source, int start) {
    int position = matchAt(WRAPPERS, source, start).end();
    Matcher map = matchAt(MAP_ARGUMENT, source, position);
    if (map != null) {
      String version =
          map.group(7) != null ? resolve(map.group(7), 0) : interpolate(either(map, 5));
      out.add(either(map, 1) + ":" + either(map, 3), version);
      return -1;
    }
    Matcher string = matchAt(STRING_ARGUMENT, source, position);
    if (string == null) {
      readReference(matchAt(REFERENCE, source, position));
      return -1;
    }
    Matcher coordinates = COORDINATES.matcher(either(string, 1));
    if (coordinates.matches()) {
      String version = interpolate(coordinates.group(2));
      // Drop a classifier, an extension, and the marker for strict versions.
      out.add(coordinates.group(1), version == null ? null : version.split("[:@]|!!", 2)[0]);
    }
    Matcher next = matchAt(NEXT_ARGUMENT, source, string.end());
    return next == null ? -1 : next.end();
  }

  private void readReference(Matcher reference) {
    if (reference == null || reference.group(2).startsWith("find")) {
      return;
    }
    VersionCatalog catalog = catalogs.get(reference.group(1));
    if (catalog != null) {
      if (!catalog.addTo(out, reference.group(2))) {
        out.addUnresolved(reference.group());
      }
    } else if (reference.group(1).equals("libs")
        || Character.isUpperCase(reference.group(1).charAt(0))) {
      out.addUnresolved(reference.group());
    }
  }

  /** Replaces variables in {@code text}; {@code null} if one is unknown. */
  private String interpolate(String text) {
    return interpolate(text, 0);
  }

  private String interpolate(String text, int depth) {
    if (text == null || text.indexOf('$') < 0) {
      return text;
    }
    StringBuilder result = new StringBuilder();
    Matcher m = INTERPOLATION.matcher(text);
    while (m.find()) {
      String value = resolve(either(m, 1).trim(), depth);
      if (value == null) {
        return null;
      }
      m.appendReplacement(result, Matcher.quoteReplacement(value));
    }
    return m.appendTail(result).toString();
  }

  /** Value of a variable expression such as {@code rootProject.extra["v"]}, or {@code null}. */
  private String resolve(String expression, int depth) {
    Matcher version = CATALOG_VERSION.matcher(expression);
    if (version.matches() && catalogs.containsKey(version.group(1))) {
      return catalogs.get(version.group(1)).version(version.group(2));
    }
    Matcher variable = VARIABLE.matcher(expression);
    if (depth == MAX_NESTING || !variable.find()) {
      return null;
    }
    String name = variable.group(1);
    String value = variables.get(name);
    if (value == null) {
      value = variables.get(name.substring(name.lastIndexOf('.') + 1));
    }
    return interpolate(value, depth + 1);
  }

  private static String withoutComments(String source) {
    return COMMENT_OR_STRING
        .matcher(source)
        .replaceAll(m -> m.group().startsWith("/") ? " " : Matcher.quoteReplacement(m.group()));
  }

  private static Matcher matchAt(Pattern pattern, String source, int start) {
    Matcher matcher = pattern.matcher(source).region(start, source.length());
    return matcher.lookingAt() ? matcher : null;
  }

  /** The value of whichever of two adjacent alternative groups matched. */
  private static String either(Matcher matcher, int group) {
    return matcher.group(group) != null ? matcher.group(group) : matcher.group(group + 1);
  }
}
