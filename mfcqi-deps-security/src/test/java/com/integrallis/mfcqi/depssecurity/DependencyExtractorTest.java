package com.integrallis.mfcqi.depssecurity;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
class DependencyExtractorTest {

  @Test
  void extractAll_findsMavenAndGradleDependencies(@TempDir Path tmp) throws Exception {
    Files.writeString(
        tmp.resolve("pom.xml"),
        "<?xml version=\"1.0\"?><project><dependencies>"
            + "<dependency>"
            + "<groupId>org.slf4j</groupId>"
            + "<artifactId>slf4j-api</artifactId>"
            + "<version>2.0.16</version>"
            + "</dependency>"
            + "</dependencies></project>");

    Path sub = Files.createDirectories(tmp.resolve("module"));
    Files.writeString(
        sub.resolve("build.gradle.kts"),
        "dependencies {\n"
            + "  implementation(\"com.fasterxml.jackson.core:jackson-databind:2.18.2\")\n"
            + "  testImplementation(\"org.junit.jupiter:junit-jupiter:5.11.4\")\n"
            + "}");

    List<Dependency> deps = DependencyExtractor.extractAll(tmp);
    assertThat(deps)
        .containsExactlyInAnyOrder(
            new Dependency("Maven", "org.slf4j:slf4j-api", "2.0.16"),
            new Dependency("Maven", "com.fasterxml.jackson.core:jackson-databind", "2.18.2"),
            new Dependency("Maven", "org.junit.jupiter:junit-jupiter", "5.11.4"));
  }

  @Test
  void extract_keepsUnknownVersionsApart(@TempDir Path tmp) throws Exception {
    Files.writeString(
        tmp.resolve("pom.xml"),
        "<project><dependencies>"
            + "<dependency><groupId>g</groupId><artifactId>a</artifactId><version>${ver}</version></dependency>"
            + "<dependency><groupId>g2</groupId><artifactId>a2</artifactId><version>1.0.0</version></dependency>"
            + "</dependencies></project>");
    DeclaredDependencies deps = DependencyExtractor.extract(tmp);
    assertThat(deps.resolved()).containsExactly(new Dependency("Maven", "g2:a2", "1.0.0"));
    assertThat(deps.unresolved()).containsExactly("g:a");
  }

  @Test
  void extractAll_handlesGroovyDsl(@TempDir Path tmp) throws Exception {
    Files.writeString(
        tmp.resolve("build.gradle"),
        "dependencies {\n"
            + "  api 'com.google.guava:guava:33.4.0-jre'\n"
            + "  implementation 'org.apache.commons:commons-lang3:3.17.0'\n"
            + "}");
    List<Dependency> deps = DependencyExtractor.extractAll(tmp);
    assertThat(deps)
        .containsExactlyInAnyOrder(
            new Dependency("Maven", "com.google.guava:guava", "33.4.0-jre"),
            new Dependency("Maven", "org.apache.commons:commons-lang3", "3.17.0"));
  }

  @Test
  void extractAll_emptyDirectoryYieldsNoDeps(@TempDir Path tmp) {
    assertThat(DependencyExtractor.extractAll(tmp)).isEmpty();
  }

  private static void write(Path dir, String name, String content) throws Exception {
    Path file = dir.resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private static List<String> resolved(Path root) {
    return DependencyExtractor.extract(root).resolved().stream()
        .map(d -> d.packageName() + ":" + d.version())
        .collect(java.util.stream.Collectors.toList());
  }

  @Test
  void gradle_readsEveryNotationWithALiteralVersion(@TempDir Path tmp) throws Exception {
    write(
        tmp,
        "build.gradle.kts",
        "dependencies {\n"
            + "  \"api\"(\"g:quoted:1\")\n"
            + "  implementation(platform(\"g:bom:2\"))\n"
            + "  debugImplementation(\"g:variant:3\")\n"
            + "  add(\"implementation\", \"g:added:4\")\n"
            + "  implementation(\"g:classifier:5:linux@zip\") // implementation(\"g:comment:1\")\n"
            + "  /* api(\"g:block:1\") */\n"
            + "  implementation(group = \"g\", name = \"mapped\", version = \"6\")\n"
            + "  implementation(project(\":core\"))\n"
            + "  implementation(\"g:strict:7!!\")\n"
            + "  exclude(\"src/**\")\n"
            + "}\n");
    write(
        tmp,
        "old/build.gradle",
        "dependencies {\n"
            + "  compile 'g:first:1', 'g:second:2'\n"
            + "  testCompile group: 'g', name: 'groovy', version: '3'\n"
            + "}\n");
    assertThat(resolved(tmp))
        .containsExactlyInAnyOrder(
            "g:quoted:1",
            "g:bom:2",
            "g:variant:3",
            "g:added:4",
            "g:classifier:5",
            "g:mapped:6",
            "g:strict:7",
            "g:first:1",
            "g:second:2",
            "g:groovy:3");
    assertThat(DependencyExtractor.extract(tmp).unresolved()).isEmpty();
  }

  @Test
  void gradle_resolvesVariablesFromEnclosingProjects(@TempDir Path tmp) throws Exception {
    write(tmp, "settings.gradle", "");
    write(tmp, "gradle.properties", "propVersion = 1.0\nmajor=5\n");
    write(
        tmp,
        "build.gradle",
        "ext {\n  extVersion = '2.0'\n  set('setVersion', '3.0')\n}\n"
            + "ext.versions = [\n  jackson: '4.0',\n]\nextra[\"exVersion\"] = \"6.0\"\n");
    write(tmp, "gradle/versions.gradle", "ext.shared = \"$major.1\"\n");
    write(
        tmp,
        "app/build.gradle",
        "def local = '7.0'\nval typed: String = \"8.0\"\ndependencies {\n"
            + "  api \"g:prop:$propVersion\"\n"
            + "  api \"g:ext:${rootProject.ext.extVersion}\"\n"
            + "  api \"g:set:${setVersion}\"\n"
            + "  api \"g:map:$versions.jackson\"\n"
            + "  api(\"g:extra:${rootProject.extra[\"exVersion\"]}\")\n"
            + "  api \"g:nested:$shared\"\n"
            + "  api \"g:local:$local\"\n"
            + "  api \"g:typed:$typed\"\n"
            + "  api group: 'g', name: 'mapvar', version: local\n"
            + "}\n");
    List<String> expected =
        List.of(
            "g:prop:1.0",
            "g:ext:2.0",
            "g:set:3.0",
            "g:map:4.0",
            "g:extra:6.0",
            "g:nested:5.1",
            "g:local:7.0",
            "g:typed:8.0",
            "g:mapvar:7.0");
    assertThat(resolved(tmp)).containsExactlyInAnyOrderElementsOf(expected);
    // Analyzing one module gives the same versions.
    assertThat(resolved(tmp.resolve("app"))).containsExactlyInAnyOrderElementsOf(expected);
  }

  @Test
  void gradle_resolvesTheVersionCatalogEntriesInUse(@TempDir Path tmp) throws Exception {
    write(tmp, "settings.gradle.kts", "");
    write(
        tmp,
        "gradle/libs.versions.toml",
        "[versions]\njackson = \"2.1\"\nrich = { strictly = \"3.3\" }\n"
            + "[libraries]\n"
            + "jackson-databind = { module = \"g:jackson\", version.ref = \"jackson\" }\n"
            + "rich_lib = { group = \"g\", name = \"rich\", version.ref = \"rich\" }\n"
            + "short = \"g:short:4.0\"\n"
            + "inline = { module = \"g:inline\", version = \"5.0\" }\n"
            + "managed = { module = \"g:managed\" }\n"
            + "found = \"g:found:6.0\"\n"
            + "unused = \"g:unused:0.1\"\n"
            + "[bundles]\nall = [\"short\", \"inline\"]\n");
    write(
        tmp,
        "app/build.gradle.kts",
        "dependencies {\n"
            + "  implementation(libs.jackson.databind)\n"
            + "  implementation(platform(libs.rich.lib.get()))\n"
            + "  implementation(libs.bundles.all)\n"
            + "  implementation(libs.managed)\n"
            + "  implementation(libs.missing)\n"
            + "  implementation(Deps.constant)\n"
            + "  add(\"api\", libs.findLibrary(\"found\").get())\n"
            + "  api(\"g:literal:${libs.versions.jackson.get()}\")\n"
            + "}\n");
    assertThat(resolved(tmp.resolve("app")))
        .containsExactlyInAnyOrder(
            "g:jackson:2.1",
            "g:rich:3.3",
            "g:short:4.0",
            "g:inline:5.0",
            "g:found:6.0",
            "g:literal:2.1");
    assertThat(DependencyExtractor.extract(tmp).unresolved())
        .containsExactlyInAnyOrder("g:managed", "libs.missing", "Deps.constant");
  }

  @Test
  void gradle_reportsVersionsThatAreNotFixed(@TempDir Path tmp) throws Exception {
    write(
        tmp,
        "build.gradle",
        "dependencies {\n  api 'g:dynamic:1.+'\n  api 'g:latest:latest.release'\n"
            + "  api 'g:range:[1.0,2.0)'\n  api \"g:unknown:$nowhere\"\n  api 'g:bom'\n"
            + "  api \"g:cycle:$a\"\n  constraints { api 'g:known:1.0' }\n  api 'g:known'\n}\n"
            + "def a = \"$a\"\n");
    write(tmp, "broken/gradle/libs.versions.toml", "[libraries\n");
    write(tmp, "broken/build.gradle", "dependencies { api libs.x }\n");
    assertThat(resolved(tmp)).containsExactly("g:known:1.0");
    assertThat(DependencyExtractor.extract(tmp).unresolved())
        .containsExactlyInAnyOrder(
            "g:dynamic",
            "g:latest",
            "g:range",
            "g:unknown",
            "g:bom",
            "g:cycle",
            "everything in broken/build.gradle (unreadable)");
  }

  @Test
  void maven_resolvesPropertiesAndManagedVersionsFromParents(@TempDir Path tmp) throws Exception {
    write(
        tmp,
        "pom.xml",
        "<project><groupId>own</groupId><artifactId>p</artifactId><version>9</version>"
            + "<properties><a.version>1.0</a.version><b.version>${a.version}</b.version></properties>"
            + "<dependencyManagement><dependencies><dependency><groupId>g</groupId>"
            + "<artifactId>managed</artifactId><version>${b.version}</version></dependency>"
            + "</dependencies></dependencyManagement></project>");
    write(
        tmp,
        "app/pom.xml",
        "<project><parent><groupId>own</groupId><artifactId>p</artifactId><version>9</version>"
            + "</parent><properties><a.version>2.0</a.version></properties><dependencies>"
            + "<dependency><exclusions><exclusion><groupId>x</groupId><artifactId>y</artifactId>"
            + "</exclusion></exclusions><groupId>g</groupId><artifactId>prop</artifactId>"
            + "<version>${a.version}</version></dependency>"
            + "<dependency><groupId>g</groupId><artifactId>managed</artifactId></dependency>"
            + "<dependency><groupId>g</groupId><artifactId>external</artifactId></dependency>"
            + "<dependency><groupId>${project.groupId}</groupId><artifactId>sibling</artifactId>"
            + "</dependency></dependencies></project>");
    assertThat(resolved(tmp.resolve("app")))
        .containsExactlyInAnyOrder("g:prop:2.0", "g:managed:2.0");
    assertThat(DependencyExtractor.extract(tmp.resolve("app")).unresolved())
        .containsExactly("g:external");
  }

  @Test
  void maven_reportsAnUnreadablePom(@TempDir Path tmp) throws Exception {
    write(tmp, "pom.xml", "<project>");
    assertThat(DependencyExtractor.extract(tmp).unresolved())
        .containsExactly("everything in pom.xml (unreadable)");
  }
}
