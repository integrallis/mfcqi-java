package com.integrallis.mfcqi.depssecurity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Reads dependencies from a Maven {@code pom.xml}. Properties and managed versions are taken from
 * the file and its parents on disk; parents that would have to be downloaded are not followed.
 */
final class MavenDependencies {

  private static final Pattern PROPERTY = Pattern.compile("\\$\\{([^}]+)\\}");
  private static final int MAX_PARENTS = 10;
  private static final int MAX_NESTING = 5;

  /** Nearest definition wins, so entries are only added if absent. */
  private final Map<String, String> properties = new HashMap<>();

  private final Map<String, String> managedVersions = new HashMap<>();

  private MavenDependencies() {}

  static void read(Path pom, DeclaredDependencies out) throws IOException {
    MavenDependencies reader = new MavenDependencies();
    Element project = parse(pom);
    reader.readProperties(project);
    Map<Element, Path> parents = new java.util.LinkedHashMap<>();
    Path file = pom;
    Element current = project;
    while (parents.size() < MAX_PARENTS && (file = parentOf(file, current)) != null) {
      current = parse(file);
      parents.put(current, file);
      reader.readProperties(current);
    }
    reader.readManagedVersions(project);
    parents.keySet().forEach(reader::readManagedVersions);

    NodeList dependencies = project.getElementsByTagName("dependency");
    for (int i = 0; i < dependencies.getLength(); i++) {
      Element dependency = (Element) dependencies.item(i);
      String module = reader.moduleOf(dependency);
      String version = reader.resolve(childText(dependency, "version"));
      if (version == null) {
        version = reader.managedVersions.get(module);
      }
      // Modules of the same project are not third-party dependencies.
      if (version != null || !module.startsWith(reader.properties.get("project.groupId") + ":")) {
        out.add(module, version);
      }
    }
  }

  private static Element parse(Path pom) throws IOException {
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      // Mitigate XXE — we only need plain-text traversal.
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
      factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
      factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
      factory.setXIncludeAware(false);
      factory.setExpandEntityReferences(false);
      Document document = factory.newDocumentBuilder().parse(pom.toFile());
      return document.getDocumentElement();
    } catch (ParserConfigurationException | SAXException e) {
      throw new IOException("Cannot parse " + pom, e);
    }
  }

  private static Path parentOf(Path pom, Element project) {
    Element parent = child(project, "parent");
    if (parent == null) {
      return null;
    }
    String relative = childText(parent, "relativePath");
    if (relative == null) {
      // An empty <relativePath/> means: look the parent up in the repository.
      relative = child(parent, "relativePath") == null ? "../pom.xml" : "";
    }
    Path file = pom.resolveSibling(relative).normalize();
    if (Files.isDirectory(file) && !relative.isEmpty()) {
      file = file.resolve("pom.xml");
    }
    return Files.isRegularFile(file) && !file.equals(pom) ? file : null;
  }

  private void readProperties(Element project) {
    Element parent = child(project, "parent");
    for (String name : new String[] {"groupId", "version"}) {
      String own = childText(project, name);
      String inherited = parent == null ? null : childText(parent, name);
      putIfKnown("project." + name, own != null ? own : inherited);
      putIfKnown("project.parent." + name, inherited);
    }
    Element declared = child(project, "properties");
    for (Node n = declared == null ? null : declared.getFirstChild();
        n != null;
        n = n.getNextSibling()) {
      if (n instanceof Element) {
        putIfKnown(n.getNodeName(), n.getTextContent().trim());
      }
    }
  }

  private void putIfKnown(String name, String value) {
    if (value != null) {
      properties.putIfAbsent(name, value);
    }
  }

  private void readManagedVersions(Element project) {
    Element management = child(project, "dependencyManagement");
    if (management == null) {
      return;
    }
    NodeList managed = management.getElementsByTagName("dependency");
    for (int i = 0; i < managed.getLength(); i++) {
      Element dependency = (Element) managed.item(i);
      String version = resolve(childText(dependency, "version"));
      if (version != null) {
        managedVersions.putIfAbsent(moduleOf(dependency), version);
      }
    }
  }

  private String moduleOf(Element dependency) {
    return resolve(childText(dependency, "groupId"))
        + ":"
        + resolve(childText(dependency, "artifactId"));
  }

  /** Replaces properties in {@code text}; {@code null} if one is unknown. */
  private String resolve(String text) {
    String value = text;
    for (int i = 0; value != null && value.contains("${"); i++) {
      if (i == MAX_NESTING) {
        return null;
      }
      Matcher m = PROPERTY.matcher(value);
      if (!m.find() || !properties.containsKey(m.group(1))) {
        return null;
      }
      value = value.replace(m.group(), properties.get(m.group(1)));
    }
    return value;
  }

  private static Element child(Element parent, String tag) {
    for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (n instanceof Element && n.getNodeName().equals(tag)) {
        return (Element) n;
      }
    }
    return null;
  }

  private static String childText(Element parent, String tag) {
    Element child = child(parent, tag);
    String text = child == null ? "" : child.getTextContent().trim();
    return text.isEmpty() ? null : text;
  }
}
