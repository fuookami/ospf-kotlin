# ospf-kotlin

[![GitHub license](https://img.shields.io/badge/license-Apache%20License%202.0-green.svg?style=flat)](http://www.apache.org/licenses/LICENSE-2.0)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.fuookami.ospf.kotlin/ospf-kotlin)](https://mvnrepository.com/artifact/io.github.fuookami.ospf.kotlin/ospf-kotlin)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.20-yellow.svg?logo=kotlin)](http://kotlinlang.org)

## Introduction

ospf-kotlin is the Kotlin/JVM implementation version of ospf. For more detailed information, documentation or examples, please refer to the main repository and documentation page:

ospf: https://github.com/fuookami/ospf

documentation: https://fuookami.github.io/ospf/

:us: English | :cn: [简体中文](README_ch.md)

## Architecture Overview

The workspace follows a layered shape:

1. `utils`, `multiarray`, `math`, and `quantities` provide reusable foundations.
2. `core` owns optimization modeling primitives and solver-facing model conversion.
3. `framework` adds solver orchestration, pipeline abstractions, shadow prices, persistence contracts, and remote solving.
4. Domain framework modules assemble reusable business-domain modeling contexts around `MetaModel`.
5. `example` demonstrates current public flows and compatibility paths.

Framework domain modules should keep optimization semantics in context / aggregation / model component / pipeline layers. Application services coordinate solver selection, lifecycle, trace/KPI/render assembly, and recovery boundaries.
## Module Documentation

Top-level Maven modules now follow the same bilingual README convention: English documentation in `README.md`, Simplified Chinese documentation in `README_ch.md`, and language links in both files.

| Module | Purpose | README |
| --- | --- | --- |
| `ospf-kotlin-dependencies` | Repository dependency-management BOM | [EN](ospf-kotlin-dependencies/README.md) / [中文](ospf-kotlin-dependencies/README_ch.md) |
| `ospf-kotlin-parent` | Shared Maven parent and build defaults | [EN](ospf-kotlin-parent/README.md) / [中文](ospf-kotlin-parent/README_ch.md) |
| `ospf-kotlin-utils` | Common utilities and functional result types | [EN](ospf-kotlin-utils/README.md) / [中文](ospf-kotlin-utils/README_ch.md) |
| `ospf-kotlin-multiarray` | Multi-dimensional array foundation | [EN](ospf-kotlin-multiarray/README.md) / [中文](ospf-kotlin-multiarray/README_ch.md) |
| `ospf-kotlin-math` | Math, algebra, geometry, and symbolic expressions | [EN](ospf-kotlin-math/README.md) / [中文](ospf-kotlin-math/README_ch.md) |
| `ospf-kotlin-quantities` | Physical quantities and unit system | [EN](ospf-kotlin-quantities/README.md) / [中文](ospf-kotlin-quantities/README_ch.md) |
| `ospf-kotlin-core` | Optimization modeling core | [EN](ospf-kotlin-core/README.md) / [中文](ospf-kotlin-core/README_ch.md) |
| `ospf-kotlin-framework` | Shared framework abstractions | [EN](ospf-kotlin-framework/README.md) / [中文](ospf-kotlin-framework/README_ch.md) |
| `ospf-kotlin-core-plugin` | Solver backend plugins | [EN](ospf-kotlin-core-plugin/README.md) / [中文](ospf-kotlin-core-plugin/README_ch.md) |
| `ospf-kotlin-framework-plugin` | Framework infrastructure plugins | [EN](ospf-kotlin-framework-plugin/README.md) / [中文](ospf-kotlin-framework-plugin/README_ch.md) |
| `ospf-kotlin-framework-geometry2d` | Shared unit-aware 2D geometry | [EN](ospf-kotlin-framework-geometry2d/README.md) / [中文](ospf-kotlin-framework-geometry2d/README_ch.md) |
| `ospf-kotlin-framework-bpp` | Shared discrete loading and partition column generation | [EN](ospf-kotlin-framework-bpp/README.md) / [中文](ospf-kotlin-framework-bpp/README_ch.md) |
| `ospf-kotlin-framework-bpp1d` | 1D bin packing, MILP and column generation | [EN](ospf-kotlin-framework-bpp1d/README.md) / [中文](ospf-kotlin-framework-bpp1d/README_ch.md) |
| `ospf-kotlin-framework-bpp2d` | 2D rectangular/circular bin packing and column generation | [EN](ospf-kotlin-framework-bpp2d/README.md) / [中文](ospf-kotlin-framework-bpp2d/README_ch.md) |
| `ospf-kotlin-framework-bpp3d` | 3D bin packing framework | [EN](ospf-kotlin-framework-bpp3d/README.md) / [中文](ospf-kotlin-framework-bpp3d/README_ch.md) |
| `ospf-kotlin-framework-csp1d` | 1D cutting stock framework | [EN](ospf-kotlin-framework-csp1d/README.md) / [中文](ospf-kotlin-framework-csp1d/README_ch.md) |
| `ospf-kotlin-framework-csp2d` | Sheet/coil cutting stock with freeform and guillotine patterns | [EN](ospf-kotlin-framework-csp2d/README.md) / [中文](ospf-kotlin-framework-csp2d/README_ch.md) |
| `ospf-kotlin-framework-gantt-scheduling` | Gantt and finite-domain activity scheduling with temporal inventory | [EN](ospf-kotlin-framework-gantt-scheduling/README.md) / [中文](ospf-kotlin-framework-gantt-scheduling/README_ch.md) |
| `ospf-kotlin-framework-network-scheduling` | Standalone network optimization and VRPTW Branch-and-Price | [EN](ospf-kotlin-framework-network-scheduling/README.md) / [中文](ospf-kotlin-framework-network-scheduling/README_ch.md) |
| `ospf-kotlin-starters` | Starter dependency bundles | [EN](ospf-kotlin-starters/README.md) / [中文](ospf-kotlin-starters/README_ch.md) |
| `ospf-kotlin-example` | Examples and compatibility tests | [EN](ospf-kotlin-example/README.md) / [中文](ospf-kotlin-example/README_ch.md) |
| `ospf-kotlin-benchmark` | JMH benchmark smoke and reports | [EN](ospf-kotlin-benchmark/README.md) / [中文](ospf-kotlin-benchmark/README_ch.md) |

For new module documentation, use [docs/README_TEMPLATE.md](docs/README_TEMPLATE.md) and [docs/README_TEMPLATE_ch.md](docs/README_TEMPLATE_ch.md).

## Installation

Requirements:

* JDK: 25+ or 8+
* maven: 3+

ospf-kotlin has been released to the maven central repository. Therefore, if you are using maven, you only need to add a dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

If you need to use the bpp1d development package, add the dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-bpp1d</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-bpp1d-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

If you need to use the bpp2d development package, add the dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-bpp2d</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-bpp2d-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

If you need to use the bpp3d development package, add the dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-bpp3d</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-bpp3d-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

If you need to use the csp1d development package, add the dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-csp1d</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-csp1d-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

If you need to use the csp2d development package, add the dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-csp2d</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-csp2d-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

If you need to use the gantt scheduling development package, add the dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-gantt-scheduling</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-gantt-scheduling-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

If you need to use the network scheduling development package, add the dependency in the pom.xml file:

```xml
<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-network-scheduling</artifactId>
    <version>1.1.3</version>
</dependency>

<dependency>
    <groupId>io.github.fuookami.ospf.kotlin</groupId>
    <artifactId>ospf-kotlin-starter-network-scheduling-jdk8</artifactId>
    <version>1.1.3</version>
</dependency>
```

## Constraint Programming Boundary

`ospf-kotlin-core` exposes an integer-domain constraint-programming model with immutable snapshots, stable IDs, source verification, and a unified solver report. The generic MIP lowerer uses checked arithmetic internally and only crosses the existing floating-point solver boundary when every integer coefficient, bound, and generated Big-M is exactly representable.

The SCIP CP entry point is a strict finite MIP-backed facade. It is not a native SCIP/CIP CP backend. The declared CP capability scope is complete: generic MIP lowering returns verified exact lowering for the supported finite subset and structured unsupported errors for `Cumulative`, `Circuit`, `Automaton`, and `Reservoir`; raw cumulative FFI is a conditional research probe, and true incremental CP sessions remain unsupported. Snapshot-rebuild sessions are correct but must not be described as native incremental resume. The fake CP solver is for contract tests and small exhaustive oracles, not production search.
## Publishing to Maven Central

Publishing runs through `central-publishing-maven-plugin` declared in the root POM. Every
deployed file needs a `.asc` signature plus `.md5` and `.sha1` checksums; `.sha256` and
`.sha512` are optional. This repository disables the two optional checksums via
`<checksums>required</checksums>`, cutting the sidecar files per artifact from five
(`.asc` + four checksums) to three (`.asc` + `.md5` + `.sha1`).

Publish command:

```powershell
mvn -B -ntp deploy
```

`tests.jar` is neither built nor uploaded by default (`ospf.test-jar.phase` defaults to `none`),
so no extra flag is needed.

Pom-packaged aggregator and BOM modules produce no jar at all, and Maven Central only requires a
javadoc jar for non-pom packaging, so the parent skips their javadoc placeholder jar
automatically and uploads the `.pom` only.

See [ospf-kotlin-parent](ospf-kotlin-parent/README.md) for the default value and purpose of
`ospf.test-jar.phase`.

## Changelog

The current release version is **1.1.3**. See the [1.1.3 release notes](changelog/1.1.3.md)
for constraint-programming verification and numerical safety, physical-unit tags and
temperature-point semantics, DuckDB persistence, and build/release migration notes.

Previous releases: [1.1.2](changelog/1.1.2.md) / [1.1.1](changelog/1.1.1.md) / [1.1.0](changelog/1.1.0.md).

## Benchmark Baseline

Benchmark baseline module: `ospf-kotlin-benchmark` (JMH 1.37), currently covering `multiarray` / `math` / `core` and `core-plugin dump` hot paths.

Compile benchmark module:

```bash
mvn --% -pl ospf-kotlin-benchmark -am -Pbench -DskipTests compile
```

Run a `small` smoke benchmark (example):

```bash
mvn --% -pl ospf-kotlin-benchmark -Pbench -DskipTests exec:java -Dexec.args=".*MultiArrayHotPathBenchmark.blockGetAndContains.* small 1 1 1 json ospf-kotlin-benchmark/target/benchmark-results/ci-smoke.json"
```

Run a `core-plugin dump` smoke benchmark (example):

```bash
mvn --% -pl ospf-kotlin-benchmark -Pbench -DskipTests exec:java -Dexec.args=".*CorePluginDumpBenchmark.prepareVariableDumpingDataHotPath.* small 1 1 1"
```

The `small`/`medium`/`large` dataset parameter is available. `medium`/`large` are intended for manual trend comparison, not default CI gates.

Benchmark result files are written to:

1. default path: `ospf-kotlin-benchmark/target/benchmark-results/*.json`
2. custom path (optional): `-Dexec.args="... json target/benchmark-results/custom.json"`

CI uploads `ospf-kotlin-benchmark/target/benchmark-results/` as an artifact for retention only, including `ci-smoke.json`, `baseline-smoke.json`, `current-smoke.json`, and `trend-smoke.md`; it is not a performance gate.

Compare two JMH JSON result files and write a Markdown trend report:

```powershell
pwsh.exe -File .\ospf-kotlin-benchmark\scripts\compare-benchmark-results.ps1 `
  -Baseline .\ospf-kotlin-benchmark\target\benchmark-results\baseline-small.json `
  -Current .\ospf-kotlin-benchmark\target\benchmark-results\current-small.json
```

If `-Output` is omitted and file naming follows `baseline-<dataset>.json` / `current-<dataset>.json`, the script writes `trend-<dataset>.md` to the same directory by default.

You can also use directory mode:

```powershell
pwsh.exe -File .\ospf-kotlin-benchmark\scripts\compare-benchmark-results.ps1 `
  -ResultsDir .\ospf-kotlin-benchmark\target\benchmark-results `
  -Dataset small
```

If the directory contains exactly one matched `baseline-*.json` / `current-*.json` pair, `-Dataset` can be omitted.

You can still pass explicit output path when needed:

```powershell
pwsh.exe -File .\ospf-kotlin-benchmark\scripts\compare-benchmark-results.ps1 `
  -Baseline .\ospf-kotlin-benchmark\target\benchmark-results\baseline-small.json `
  -Current .\ospf-kotlin-benchmark\target\benchmark-results\current-small.json `
  -Output .\ospf-kotlin-benchmark\target\benchmark-results\trend-small.md
```

The comparison script is report-only. It avoids performance hard-gating because JMH scores are machine-sensitive.

Lightweight CI smoke for benchmark runnable validation (without comparing absolute scores):

```powershell
mvn --% -pl ospf-kotlin-benchmark -am -Pbench -DskipTests compile
mvn --% -pl ospf-kotlin-benchmark -Pbench -DskipTests exec:java -Dexec.args=".*MultiArrayHotPathBenchmark.blockGetAndContains.* small 1 1 1 json ospf-kotlin-benchmark/target/benchmark-results/ci-smoke.json"
```

Baseline environment used in P21-1:

1. JDK: 25+
2. Maven: Apache Maven 3.9.16
3. OS: Windows (PowerShell)
4. JVM opts recommendation (for frequent CodeHeap warnings):
   - PowerShell (current session):
     - ``$env:MAVEN_OPTS="-XX:ReservedCodeCacheSize=512m -XX:NonProfiledCodeHeapSize=192m -XX:ProfiledCodeHeapSize=192m"``
   - Windows persistent user variable:
     - ``setx MAVEN_OPTS "-XX:ReservedCodeCacheSize=512m -XX:NonProfiledCodeHeapSize=192m -XX:ProfiledCodeHeapSize=192m"``
   - bash/zsh:
     - `export MAVEN_OPTS="-XX:ReservedCodeCacheSize=512m -XX:NonProfiledCodeHeapSize=192m -XX:ProfiledCodeHeapSize=192m"`

## License

The ospf-kotlin is licensed under the terms of the Apache License 2.0.

See [LICENSE](LICENSE) for more information.
