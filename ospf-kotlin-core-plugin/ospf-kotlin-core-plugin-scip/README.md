# ospf-kotlin-core-plugin-scip

:us: English | :cn: [简体中文](README_ch.md)

## Introduction

SCIP (Solving Constraint Integer Programs) solver plugin for the OSPF Kotlin framework. This module provides concrete solver implementations that bridge the core solver abstraction layer to [SCIP](https://scipopt.org), an open-source mixed-integer programming solver developed by the Zuse Institute Berlin (ZIB).

## Features

| Capability | Status |
|------------|--------|
| Linear Programming (LP) | :white_check_mark: |
| Mixed-Integer Linear Programming (MILP) | :white_check_mark: |
| Quadratic Programming (QP) | :white_check_mark: |
| Mixed-Integer Quadratic Programming (MIQP) | :white_check_mark: |
| Column Generation | :white_check_mark: |
| Benders Decomposition | :white_check_mark: |
| Concurrent Solving | :white_check_mark: |
| Constraint Programming snapshot solving | :white_check_mark: (supported subset; see capability boundary) |
| Fixed-duration interval / NoOverlap | :white_check_mark: (ExactLowering) |
| Fixed-duration/demand/capacity Cumulative | :white_check_mark: (Native) |
| Optional interval / variable duration | :x: (structured unsupported; use core MIP-backed ExactLowering) |
| Native optional interval / structured conflict / native checkpoint | :x: (not declared; conflict RejectedByEvidence, checkpoint RejectedByUpstreamApi) |
| JAR-packaged Native Library | :white_check_mark: |
| Remote Server Connection | :x: |

## Architecture

```
┌────────────────────────────────────────────────────┐
│  ScipLinearSolver / ScipQuadraticSolver            │  Public API
├────────────────────────────────────────────────────┤
│  ScipColumnGenerationSolver                        │  Column generation
│  ScipBendersDecompositionSolver                    │  Benders decomposition
├────────────────────────────────────────────────────┤
│  ScipSolverCallBack                                │  Callback management
│  ScipVariable                                      │  Type mappings
├────────────────────────────────────────────────────┤
│  ScipSolver (abstract)                             │  Base — init, solve, analyzeStatus
│                                                     │  Native library loading (JNA)
│                                                     │  Concurrent solve support
│  PluginSolverAsync                                 │  Coroutine scope
└────────────────────────────────────────────────────┘
```

## File Structure

| File | Description |
|------|-------------|
| `ScipSolver.kt` | Abstract base class — native library loading via JNA, environment initialization, concurrent solving, and status analysis |
| `ScipLinearSolver.kt` | Linear solver implementation |
| `ScipQuadraticSolver.kt` | Quadratic solver implementation |
| `ScipColumnGenerationSolver.kt` | Column generation strategy (LP relaxation with dual extraction) |
| `ScipBendersDecompositionSolver.kt` | Benders decomposition strategy |
| `ScipSolverCallBack.kt` | Callback manager — configuration, solution analysis, failure handling |
| `ScipVariable.kt` | Variable type mapping (Binary, Integer, Continuous) |
| `PluginSolverAsync.kt` | Coroutine scope for async solving |

## Usage

### Dependency

```kotlin
implementation("io.github.fuookami.ospf.kotlin.core.plugin:ospf-kotlin-core-plugin-scip:1.1.3")
```

> **Note:** The SCIP Java binding (`scip:jscip:1.0.1`, `provided` scope) must be provided separately. The runtime binding (`jscip.dll` / `libjscip.so`) must match the JAR binding version, and `libscip` must match the SCIP version it was compiled against (SCIP 9.2.4 in this line). A JAR/native/SCIP mismatch fails fast with `IllegalStateException` from `new Scip()`; only SCIP 9.2.4 is supported/verified — 8.x/10.x are unverified and not claimed (the build does not reject them).

### Native library loading

The native binding is resolved in this order:

1. `-Dospf.scip.library=<path to jscip.dll/libjscip.so>` (explicit file);
2. `JSCIP_HOME`, `java.library.path` or `PATH` through `System.loadLibrary("jscip")`;
3. `ScipSolver.loadLibraryInJar()` for a JAR that bundles the native libraries.

`libscip` (from the SCIP 9.2.4 install `bin`) must be on `PATH`/`LD_LIBRARY_PATH` or next to the binding library. In this repository `JSCIP_HOME` points at the local JSCIPOpt install and `SCIP_HOME/bin` provides `libscip.dll`.

The plugin probes the loaded binding at runtime (`ScipBindingCapabilityAssessmentProvider.current()`): reusable original model, probing, reoptimization objective-only/bounds/constraints, structured conflict and native resume are reported individually, never inferred from compilation. Against `jscip-1.0.1` it reports reusable model, probing and objective-only reoptimization available, bounds/constraints unsupported, and conflict/native-resume unavailable (`RejectedByEvidence` / `RejectedByUpstreamApi`). Against a legacy `jscip-1.0.0` binding the new APIs are reported false with explicit degradation reasons and the plugin keeps model rebuild, assumptions/shrink and portable checkpoint. Solver provenance and fingerprints include the binding version, SCIP runtime/API version, plugin version and the capability summary (no paths or sensitive parameters).

### Basic Solving

```kotlin
val solver = ScipLinearSolver(
    config = SolverConfig(time = 60.seconds)
)
val result: Ret<SolveReport<Flt64>> = solver(model)
```

### Concurrent Solving

```kotlin
val solver = ScipLinearSolver(
    config = SolverConfig(
        threadNum = UInt64(4),
        backendConfiguration = SCIPSolverConfig(presolve = true)
    )
)
```

### With Callbacks

```kotlin
val solver = ScipLinearSolver(
    config = SolverConfig(),
    callBack = ScipSolverCallBack()
        .configuration { status, scipModel, variables, constraints ->
            // Configure SCIP parameters here
            ok
        }
        .analyzingSolution { status, scipModel, variables, constraints ->
            // Post-solve analysis
            ok
        }
)
```

### Constraint Programming capability boundary

`ScipConstraintProgrammingSolver` accepts the portable CP snapshot and compiles the supported constraint family into a SCIP model. Only scalar fixed-duration intervals are accepted; `OptionalInterval` is not declared and optional intervals or variable-duration intervals return a structured unsupported error from `compileIntervals` (callers use the core MIP-backed solver, which declares them `ExactLowering`). `NoOverlap` is lowered with an auxiliary order binary and big-M linear constraints (`ExactLowering`). `Cumulative` uses SCIP's native cumulative constraint only when duration, demand and capacity are fixed non-negative constants (`Native`); otherwise it returns a structured unsupported error. The plugin does not claim SCIP-native optional intervals, variable-duration jobs, incremental JSCIP sessions, structured conflict extraction (`RejectedByEvidence`: SCIP 9.2.4 exposes conflict bounds only inside conflict-analysis context and has no public snapshot API), or native checkpoint/resume (`RejectedByUpstreamApi`: no public tree/cut-pool/pseudocost export-import API). Unsupported features return a structured capability error and retain the Fake/MIP-backed fallback where declared by core.

### SolveReport migration and follow-up scope

`Ret<SolveReport<Flt64>>` is the primary result contract. Use `SolverConfig(time = ...)`,
`threadNum`, and typed `backendConfiguration = SCIPSolverConfig(...)`; the old `timeLimit` and
`concurrentConfig` constructors are not part of the 1.1.0 source line. Other plugin migration and
capability gates are tracked in [`plans/solver_cp.md`](../../plans/solver_cp.md).

## Dependencies

| Dependency | Scope | Description |
|------------|-------|-------------|
| `ospf-kotlin-core` | compile | Solver abstraction interfaces |
| `jscip` | provided | SCIP Java binding (not bundled) |
