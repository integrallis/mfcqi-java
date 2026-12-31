package com.integrallis.mfcqi.depssecurity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A Gradle version catalog ({@code *.versions.toml}). Aliases are kept in accessor form. */
final class VersionCatalog {

  static final String SUFFIX = ".versions.toml";

  private final Map<String, String> versions = new HashMap<>();
  private final Map<String, String[]> libraries = new HashMap<>();
  private final Map<String, List<String>> bundles = new HashMap<>();

  private VersionCatalog() {}

  static VersionCatalog read(Path file) throws IOException {
    JsonNode root = new TomlMapper().readTree(Files.readString(file));
    VersionCatalog catalog = new VersionCatalog();
    root.path("versions")
        .fields()
        .forEachRemaining(e -> catalog.versions.put(accessor(e.getKey()), exact(e.getValue())));
    root.path("libraries")
        .fields()
        .forEachRemaining(
            e -> catalog.libraries.put(accessor(e.getKey()), catalog.library(e.getValue())));
    root.path("bundles")
        .fields()
        .forEachRemaining(
            e -> {
              List<String> members = new ArrayList<>();
              e.getValue().forEach(member -> members.add(accessor(member.asText())));
              catalog.bundles.put(accessor(e.getKey()), members);
            });
    return catalog;
  }

  /** Gradle turns {@code -} and {@code _} in aliases into dots. */
  static String accessor(String alias) {
    return alias.replace('-', '.').replace('_', '.');
  }

  /** The version called {@code name}, or {@code null}. */
  String version(String name) {
    return versions.get(accessor(name));
  }

  /**
   * Adds the library or {@code bundles.} entry that {@code reference} names, ignoring trailing
   * calls such as {@code .get}.
   *
   * @return whether the catalog has it
   */
  boolean addTo(DeclaredDependencies out, String reference) {
    for (String name = accessor(reference); ; name = name.substring(0, name.lastIndexOf('.'))) {
      if (libraries.containsKey(name)) {
        String[] library = libraries.get(name);
        out.add(library[0], library[1]);
        return true;
      }
      if (name.startsWith("bundles.") && bundles.containsKey(name.substring("bundles.".length()))) {
        bundles.get(name.substring("bundles.".length())).forEach(member -> addTo(out, member));
        return true;
      }
      if (name.indexOf('.') < 0) {
        return false;
      }
    }
  }

  private String[] library(JsonNode node) {
    if (node.isTextual()) {
      String[] parts = node.asText().split(":", 3);
      return new String[] {
        parts[0] + ":" + (parts.length > 1 ? parts[1] : ""), parts.length > 2 ? parts[2] : null
      };
    }
    String module =
        node.has("module")
            ? node.get("module").asText()
            : node.path("group").asText() + ":" + node.path("name").asText();
    JsonNode version = node.path("version");
    return new String[] {
      module, version.has("ref") ? version(version.get("ref").asText()) : exact(version)
    };
  }

  /** The version of a plain or rich declaration; {@code null} if there is none. */
  private static String exact(JsonNode version) {
    if (version.isTextual()) {
      return version.asText();
    }
    for (String key : new String[] {"strictly", "require", "prefer"}) {
      if (version.has(key)) {
        return version.get(key).asText();
      }
    }
    return null;
  }
}
