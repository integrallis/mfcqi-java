# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.9.0] - 2026-12-31

**Dependency Security drops for many projects**: most Gradle builds were hardly scanned before.
**A quality gate on it now fails if the scan cannot run**, for example in offline CI. Review quality
gates and `--min-score` when upgrading. Released together with the Python edition 0.0.8.

### Added
- Reports list source files that could not be parsed, with line and reason, instead of silently
  leaving them out of the score. JSON has `source_files`; SARIF has tool notifications.
  Kotlin files with syntax errors are now detected; their readable parts used to be scored.
- Releases include an Intel macOS binary built by CI, also served by Homebrew.

### Changed
- A dependency scan that fails, for example offline, no longer gets a perfect score. Dependency
  Security has the status `unavailable` and is left out of the score, and a quality gate on it fails.
  If other dependencies are known to be vulnerable, the metric is still scored, with a warning.
- A codebase in which no file can be parsed scores 0.0.
- API: `VulnerabilityScanner.scan` throws `VulnerabilityScanException` if a lookup fails, and
  `MetricUnavailableException` lets a metric report that it could not be measured.

### Fixed
- Dependency Security ignores `pom.xml` and Gradle files in build output.
- Dependency Security resolves versions from Gradle version catalogs, variables and
  `gradle.properties`, and from Maven properties, parent POMs and `dependencyManagement`. It also
  reads quoted, custom and map-style Gradle configurations and all `*.gradle(.kts)` scripts. All of
  these were ignored, so such projects got a perfect score without a scan.
- Dependencies whose version is unknown, for example managed by an external BOM, are listed instead
  of passing as safe. If no version is known, the metric is `unavailable`.
- A dependency declared in several modules counts once.
- The `badge` command and tasks warn about incomplete analyses.

### Security
- Jackson is upgraded to 2.18.13 and Pebble to 3.2.4, which fixes 14 published vulnerabilities.

## [0.8.0] - 2026-12-31

**Scores change for most code, mostly upward. Review `--min-score` and quality gate thresholds when
upgrading.** Released together with the Python edition 0.0.7, which uses the same scoring.

### Added
- Architecture analysis: dependency cycles and propagation cost for modules and packages, in terminal
  and JSON output. Informational only; it does not affect the score.
- JSON output includes `metric_statuses` (status, raw value, error), as in the Python edition, so a
  failed metric is distinguishable from a genuine zero. API: `MFCQICalculator.lastMetricStatuses()`.
- Cross-language parity tests: Java translations of small Python programs are scored against the
  Python edition's results.

### Fixed
- Files using records, text blocks, switch expressions, pattern matching, or sealed types are now
  analyzed. They previously failed to parse and were silently left out of the score.
- Quality gates written with snake_case keys (`cyclomatic_complexity`), including three of the four
  defaults, are now enforced. They previously matched no metric and were ignored.
- Scores no longer depend on parent directory names: a project under `build/` scored 0.0, one under
  `test*/` got a perfect cognitive score, and `test_*/` disabled secret detection.
- Secret detection skips build output, dependencies, `.git` and IDE files. Analyzing a built project
  from its root (`analyze .`) reported hashes in generated files as secrets and scored 0.0 for
  secrets. Hidden files such as `.env` are still scanned.
- Placeholders in URLs, such as `https://user:${TOKEN}@host`, are no longer reported as secrets.

### Changed
- The score now uses the metric weights, as `README.md` describes. They were defined but ignored, so
  every metric counted equally.
- LCOM counts methods that share nothing with the rest of their class; such classes used to get a
  perfect score. Direct calls relate methods, and accessors, constants, static methods, and test
  cases are left out. Small classes no longer dilute incohesive ones.
- MHF is measured over all classes together instead of taking the best class (Kotlin already did).
  Hiding nothing scores 0.7 instead of 0.0, and 8% private methods is enough for 1.0.
- RFC is the average over all classes, weighted by each class's size, instead of the largest class
  alone. One large class no longer sets the score, and tiny classes cannot hide a god class.
- Kotlin Halstead counts the same constructs as Java and Python instead of every token, and Kotlin
  Maintainability Index uses logical lines and excludes KDoc. Both now use the shared curves without
  a x5 correction, so Kotlin scores change.
- Kotlin duplication, documentation, code smells, and cognitive complexity follow the same rules as
  Java, which raises most Kotlin scores: duplication compares lines instead of runs of 10 tokens;
  a private constructor property no longer hides a class from documentation coverage; `when` with a
  subject is free, as `switch` is; and god classes, deep inheritance, high coupling, and test smells
  are detected.
- Scores change to agree with the Python edition on equivalent code: Halstead counts the same
  constructs as radon (replacing the x5 correction), Maintainability Index uses logical lines and
  excludes Javadoc, duplication ignores punctuation-only lines, LCOM follows helper calls, CBO
  counts `new`, MHF counts constructors, and OO metrics cover records and enums.

## [0.7.0] - 2026-07-02

### Added
- **Real bytecode SAST for security** (`mfcqi-security-bytecode`): SpotBugs + FindSecBugs analyze
  compiled bytecode for both Java and Kotlin, replacing the syntactic security heuristics. The
  Gradle and Maven plugins enable it automatically when the project is compiled
  (`mfcqi { bytecodeSecurity = true }` / `-Dmfcqi.bytecodeSecurity`); it falls back to source-based
  scanning when no classes are present. SpotBugs is kept off the native-CLI / GraalVM path.

### Changed
- `SecurityMetric` now accepts a `SecurityScanner` (source or bytecode), reusing its CVSS-density
  scoring across strategies.

## [0.6.0] - 2026-07-01

### Added
- **First-party Gradle plugin** (`com.integrallis.mfcqi`): `plugins { id("com.integrallis.mfcqi") }`
  registers `mfcqiAnalyze`, `mfcqiBadge`, and `mfcqiGate`, wrapping the calculator, badge generator,
  and `.mfcqi.yaml` quality gate, configured via an `mfcqi { }` extension. Auto-detects Java/Kotlin/mixed.
- **First-party Maven plugin** (`com.integrallis:mfcqi-maven-plugin`): the same three goals —
  `mvn mfcqi:analyze`, `mvn mfcqi:badge`, `mvn mfcqi:gate`.
- **`mfcqi-engine`** module: the shared metric registry (`MFCQIDefaults`) extracted from the CLI so
  the CLI and both plugins assemble the calculator identically.

### Changed
- `MFCQIDefaults` moved from `mfcqi-cli` to the published `mfcqi-engine` module.

## [0.5.0] - 2026-07-01

### Added
- Kotlin now implements the complete Java metric contract: 13 language-aware source metrics plus
  the shared Dependency Security and Secrets Exposure metrics.
- Mixed Java/Kotlin analysis combines corresponding source metrics under one stable 15-metric
  contract. AUTO detection, badge generation, and standalone quality gates select it when both
  languages are present.

### Changed
- Kotlin AST analysis and duplication detection now use PMD 7.24.0's official-grammar Kotlin
  frontend and CPD engine. The JitPack-only kotlinx-ast dependency and shaded publication are
  removed.
- Kotlin source discovery analyzes `.kt` files and excludes unsupported `.kts` build/general
  scripts.

### Fixed
- Kotlin analysis no longer reports only Cyclomatic Complexity and Secrets Exposure.
- Gradle Kotlin build scripts no longer emit parser diagnostics or contaminate JSON output during
  real-repository analysis.

## [0.4.0] - 2026-06-29

### Added
- **Kotlin support (v1)**: MFCQI now scores Kotlin codebases. A new `mfcqi-kotlin` module parses
  Kotlin via [kotlinx-ast](https://github.com/kotlinx/ast) (ANTLR — no Kotlin compiler, so it works
  in the **native binaries** too) and contributes a Kotlin **Cyclomatic Complexity** metric whose
  curve matches the Java metric; the language-neutral **Secrets** scan is reused. The CLI gains
  `--language java|kotlin|auto` (alias `--lang`, case-insensitive) and **auto-detects** Kotlin-only
  codebases. Kotlin ships seamlessly in every CLI distribution (native binaries, Homebrew, Scoop,
  install script, JVM zip). See [KOTLIN.md](KOTLIN.md).

- **`mfcqi-kotlin` on Maven Central**: the module is now published as a **shaded** artifact — the
  JitPack-only `kotlinx-ast` parser (+ its ANTLR-Kotlin runtime) is bundled in, and the POM lists
  only Central-resolvable dependencies, so consumers need no extra repositories. See
  [KOTLIN.md](KOTLIN.md#using-mfcqi-kotlin-as-a-library).

- **Opt-in parallel metric execution**: `mfcqi analyze --parallelism <n>` evaluates metrics
  concurrently while preserving deterministic output ordering. The default remains serial
  (`--parallelism 1`) until broader concurrency soak coverage proves a parallel default is safe.

- **Real-repository native smoke testing**: `scripts/smoke-real-repos.sh` now analyzes public Java
  and Kotlin repositories with the native CLI, including an `MFCQI_PARALLELISM` knob for parallel
  smoke runs.

### Changed
- `MFCQICalculator.Builder.analyzableSource(Predicate<Path>)` makes the empty-codebase gate
  pluggable (default unchanged — Java source detection), enabling the Kotlin calculator.

- `MFCQICalculator.detailedMetrics(Path)` now extracts each metric once and derives
  `mfcqi_score` from that same detail map instead of recomputing every metric.

### Fixed
- Native-image analysis no longer crashes on JavaParser-heavy real repositories such as Gson and
  Picocli. The native reflection config now registers JavaParser AST fields required by metamodel
  traversal.

## [0.3.0] - 2026-06-27

### Added
- **GraalVM native binaries**: the CLI now builds to a self-contained native executable (no JRE
  required) via the GraalVM native-image Gradle plugin. A CI matrix (`native.yml`) produces
  per-platform binaries — `mfcqi-linux-x86_64`, `mfcqi-macos-aarch64`, `mfcqi-windows-x86_64.exe` —
  and attaches them to the release. Reflection/resource config is
  captured under `mfcqi-cli/.../META-INF/native-image/`. Startup drops from ~140ms to ~8ms.
- **Distribution channels** for the native binary: a `curl | sh` install script (`install.sh`), an
  auto-updated **Homebrew tap** (`brew install integrallis/tap/mfcqi`), and a **Scoop bucket**
  (`scoop install mfcqi`). CI renders the formula/manifest from `packaging/` templates and pushes
  them to the tap/bucket repos on each release.

## [0.2.0] - 2026-06-26

### Added
- `analyze --timeout <seconds>` and the `MFCQI_TIMEOUT` / `CQI_LLM_TIMEOUT` env vars to raise the
  LLM request timeout (the 60s default is often too short for local Ollama models).
- A progress spinner while the LLM call runs (animated on a TTY, a single static line when piped),
  so the CLI no longer sits silently while a local model loads/generates.

### Fixed
- `analyze --provider ollama --model <name>` no longer demands an API key: a bare model name is now
  routed to Ollama (the `ollama:` prefix is applied automatically) instead of a key-based provider.
- The version is now single-sourced from `gradle.properties` (a generated resource read via
  `Version.current()`); `--version` and the SARIF report no longer carry stale `0.1.0-SNAPSHOT`
  literals, and the SARIF repository URLs point at `integrallis/mfcqi-java`.

### Changed
- README corrected for accuracy: real terminal output sample, `--recommendations` default is 50
  (not 10), removed the unsupported `OLLAMA_HOST` note, documented `--timeout`.

## [0.1.0] - 2026-06-24

First public release of the MFCQI Java edition.

### Added
- `MFCQICalculator` producing a single 0.0–1.0 quality score via a geometric mean of
  evidence-based metrics (`mfcqi-core`).
- Complexity and OO metrics — cyclomatic, cognitive, Halstead, maintainability,
  documentation, RFC, DIT, MHF, CBO, LCOM (`mfcqi-metrics`).
- Hash-based duplication detection (`mfcqi-duplication`).
- Secret detection via curated regex catalog + Shannon-entropy scanning (`mfcqi-secrets`).
- Architectural, design, implementation, and test smell detectors built on JavaParser
  (`mfcqi-smells`).
- Source-level security analysis (`mfcqi-security`).
- Dependency CVE scanning via OSV.dev with an offline fallback (`mfcqi-deps-security`).
- Optional LLM analysis engine for recommendations — Anthropic / OpenAI / Ollama
  (`mfcqi-analysis`).
- YAML-driven quality gate evaluator (`mfcqi-quality-gates`).
- shields.io badge generation (`mfcqi-badge`).
- Picocli CLI with `analyze`, `badge`, `config`, `models`, and `quality-gate` commands,
  shipped as a runnable distribution (`mfcqi-cli`).
- Self-score badge (`.github/badges/mfcqi.json`) and badge-refresh workflow.

### Fixed
- `mfcqi analyze .` returned 0.0 because the leading `.` of a relative path was treated as a
  hidden directory in source discovery; current-dir/parent-dir tokens are now ignored.
- Metric fairness for Java (parity with the Python reference): Halstead operator/operand
  classification corrected and the volume normalization recalibrated for Java's token model;
  Maintainability Index fed a radon-scale volume; RFC counts only scoped, same-class calls; CBO
  and the high-coupling smell exclude JDK/library types; the secrets scanner no longer self-matches
  its own alphabet constants and now skips Java test sources; documentation coverage excludes
  `@Override` methods (their contract is inherited). The library's self-score is 0.89.

[Unreleased]: https://github.com/integrallis/mfcqi-java/compare/v0.4.0...HEAD
[0.4.0]: https://github.com/integrallis/mfcqi-java/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/integrallis/mfcqi-java/releases/tag/v0.3.0
[0.2.0]: https://github.com/integrallis/mfcqi-java/releases/tag/v0.2.0
[0.1.0]: https://github.com/integrallis/mfcqi-java/releases/tag/v0.1.0
