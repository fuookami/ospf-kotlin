# ospf-kotlin-core-plugin

:us: English | :cn: [简体中文](README_ch.md)

## Introduction

ospf-kotlin-core-plugin is the **solver plugin module** of the OSPF (Open Solver Platform Framework) Kotlin project. It provides concrete solver implementations that bridge the core solver abstraction layer to commercial and open-source optimization solvers, as well as metaheuristic algorithms.

All plugins follow a unified interface contract defined in `ospf-kotlin-core`, enabling transparent solver switching without modifying the optimization model.

## Architecture Overview

```
┌────────────────────────────────────────────────────────────────────────────┐
│                          User Application                                  │
├────────────────────────────────────────────────────────────────────────────┤
│  ospf-kotlin-core  │  Solver abstraction (LinearSolver, QuadraticSolver)  │
├────────────────────────────────────────────────────────────────────────────┤
│                     ospf-kotlin-core-plugin                                │
│  ┌─────────┐ ┌──────────┐ ┌────────┐ ┌──────┐ ┌───────┐ ┌──────┐        │
│  │ Gurobi  │ │ Gurobi11 │ │  COPT  │ │CPLEX │ │Hexaly │ │ SCIP │        │
│  └─────────┘ └──────────┘ └────────┘ └──────┘ └───────┘ └──────┘        │
│  ┌─────────┐ ┌──────────┐ ┌────────┐ ┌────────────┐ ┌─────────────────┐  │
│  │MindOPT  │ │  MOSEK   │ │ LINGO  │ │  OPTVerse  │ │   Heuristic     │  │
│  └─────────┘ └──────────┘ └────────┘ └────────────┘ │ GA PSO GWO SCA  │  │
│                                                       │ SAA MVO ...     │  │
│                                                       └─────────────────┘  │
├────────────────────────────────────────────────────────────────────────────┤
│  ospf-kotlin-math  │  ospf-kotlin-utils  │  ospf-kotlin-core             │
└────────────────────────────────────────────────────────────────────────────┘
```

## Plugin Modules

### Mathematical Programming Solvers

| Module | Solver | Status | Linear | Quadratic | Column Generation | Benders Decomposition |
|--------|--------|--------|--------|-----------|-------------------|-----------------------|
| `ospf-kotlin-core-plugin-gurobi` | Gurobi 10+ | :white_check_mark: | Yes | Yes | Yes | Yes |
| `ospf-kotlin-core-plugin-gurobi11` | Gurobi 11+ | :white_check_mark: | Yes | Yes | Yes | Yes |
| `ospf-kotlin-core-plugin-copt` | COPT (杉数) | :white_check_mark: | Yes | Yes | Yes | Yes |
| `ospf-kotlin-core-plugin-cplex` | CPLEX | :white_check_mark: | Yes | Yes | Yes | Yes |
| `ospf-kotlin-core-plugin-hexaly` | Hexaly | :white_check_mark: | Yes | Yes | Yes | — |
| `ospf-kotlin-core-plugin-scip` | SCIP | :white_check_mark: | Yes | Yes | Yes | Yes |
| `ospf-kotlin-core-plugin-mindopt` | MindOPT (达摩院) | :white_check_mark: | Yes | Yes | Yes | Yes |
| `ospf-kotlin-core-plugin-mosek` | MOSEK | :construction: | Yes | — | — | — |
| `ospf-kotlin-core-plugin-lingo` | LINGO | :construction: | — | — | — | — |
| `ospf-kotlin-core-plugin-optverse` | OPTVerse | :construction: | — | — | — | — |

### CP and infeasibility capability matrix

| Plugin | Native CP | Exact MIP-backed CP | Native IIS | LP Farkas |
| --- | --- | --- | --- | --- |
| SCIP | Integer logic, table, fixed-duration interval, no-overlap, cumulative | Via core lowerer when a linear solver is injected | — | Yes |
| Gurobi | — | Yes, through `MipBackedConstraintProgrammingSolver` | Yes (LP/MIP/QP) | Yes (continuous LP) |
| Gurobi 11 | — | `MipBackedConstraintProgrammingSolver` wired; native runs require a Gurobi 11 license (not available locally, skipped). Gurobi 10 version reference passes legacy and shared differentials (1/1 each) | — | — |
| COPT | — | Shared contract (including SCP-004 feature fixtures), per-call time/thread/node/log options, live cancellation, terminal/proof assertions, SCIP differential, CP golden replay (`CoptCpGoldenReplayIT` 2/2), no-incumbent time-limit (test-only disabled search) and resource/lifecycle ITs verified; backend-failure native path pending (COPT Java parameters expose no memory limit and NUMERICAL/IMPRECISE/UNFINISHED are not deterministically triggerable without fault injection) | — | — |
| CPLEX MIP | — | Shared contract (including SCP-004 feature fixtures), per-call time/thread/node/solution/random-seed/deterministic/log options, live cancellation, terminal/proof assertions, SCIP differential, CP golden replay (`CplexCpGoldenReplayIT` 2/2), no-incumbent time/node-limit (test-only disabled heuristics), resource/lifecycle ITs and backend-failure native path verified (`CplexBackendFailureIT`: `CPXPARAM_MIP_Limits_TreeMemory=1 MB` on a 500-binary knapsack → native `MemLimInfeas` → structured `Unknown(BackendFailure)` report); numerical failure not separately verified | — | — |
| MindOPT | — | Shared contract wired; local runs blocked by an invalid license (skipped) | — | — |
| Mosek | — | Base MIO solver not implemented yet | — | — |
| Hexaly | Status mapping unit only; native CP route not verified | — | — | — |
| Lingo / OPTVerse | Base linear solver not implemented yet | — | — | — |
| Heuristic | — | No CP snapshot adapter yet | — | — |

Optional intervals and variable durations are exact on the MIP-backed path. SCIP native currently rejects those formulations with a structured unsupported result.

Only SCIP and Gurobi currently pass the full CP verification gates in `plans/solver_cp.md`. COPT and CPLEX MIP have closed shared contract, terminal/proof, SCIP differential, no-incumbent limit-termination and resource/lifecycle gates. CPLEX MIP now also has native backend-failure evidence (memory-limit status `MemLimInfeas` → `Unknown(BackendFailure)` with report), but its numerical-failure path is unverified; COPT has no memory-limit parameter and its `NUMERICAL`/`IMPRECISE`/`UNFINISHED` states could not be triggered deterministically without fault injection, so both remain in progress. Other plugins are blocked by SDK/license/differential/resource gates; unverified capabilities are not declared as supported at runtime, and plugin CP capabilities must not be routed to production or remote solver selection before those gates close.

### CP solver SDK, license and platform prerequisites

| Solver | SDK / native | Local license / environment | Verified platform | Prerequisites | CP status |
| --- | --- | --- | --- | --- | --- |
| SCIP (native CP reference) | JSCIPOpt 1.0.1 (binding) + SCIP 9.2.4 (only supported/verified version; SCIP 8.x/10.x unverified and not claimed; the build does not reject them) | No vendor license; `JSCIP_HOME` and `SCIP_HOME/bin` on `PATH` | Windows 10 x64 | `scip:jscip:1.0.1`; `jscip.dll` + `libscip.dll` | Verified reference (J9/J10: native CP, original-model reuse, probing/reoptimization boundaries, oracle/Gurobi differential) |
| Gurobi 10 | Gurobi 10.0.1 (`gurobi.jar`, provided) | `VERSION=10` license valid locally | Windows 10 x64 | `GUROBI_HOME` + license | MIP-backed CP version reference (`Gurobi10ConstraintProgrammingDifferentialIT`/`OracleIT`); legacy `gurobi` plugin |
| Gurobi 11 | Gurobi 11 JAR/native via `gurobi11` module | Needs v11 license; local license is v10 → skipped (`No Gurobi license found`) | Not run | Gurobi 11 license + `GUROBI_HOME` | BlockedByLicense (contract IT wired and skipped; Gurobi 10 is the version reference) |
| COPT | COPT 8.0.3 Java API + native | No license file locally → non-commercial 2000-variable/constraint limit | Windows 10 x64 | `copt.jar` + native libraries | In progress: contract 5/5, differential 1/1, resource/live cancellation/no-incumbent verified; backend-failure native path blocked (no memory-limit parameter; `NUMERICAL`/`IMPRECISE`/`UNFINISHED` not deterministically triggerable without fault injection) |
| CPLEX MIP | CPLEX 12.10 (`ilog:cplex:1.0.0`, provided) | Local CPLEX 12.10 license valid | Windows 10 x64 | `cplex.jar` + native libraries | In progress: contract 7/7, differential 1/1, backend-failure native 1/1 (`MemLimInfeas` → `Unknown(BackendFailure)`), resource/live cancellation/no-incumbent verified; numerical-failure evidence missing; native CP Optimizer `IloCP` is absent from the declared `ilog:cplex:1.0.0` dependency → BlockedBySDK for that route |
| MindOPT | MindOPT Java API + native | Invalid license locally (`License is not valid.`) | Not run | Valid MindOPT license | BlockedByLicense (contract IT wired and skipped) |
| Mosek | Mosek 10.2 installed (`mosek.jar` on `CLASSPATH`) | No license file (`env.checkoutlicense` → `err_missing_license_file(1008)`) | Not run | Valid Mosek license | Base MIO/CP solver not implemented (placeholder returns not-implemented; not attributed to license) |
| Hexaly | Hexaly 13.0 installed (`HX_HOME`, `HX_LICENSE_PATH`) | `license.dat` missing → `HexalyOptimizer()` throws `HxException: Cannot open file [...license.dat]` | Not run | Valid `license.dat` | BlockedByLicense: status mapping unit only; native API/proof/CP cannot be probed |
| Lingo / OPTVerse | LINGO 21 installed (`lingo210`, `Lingo21.jar`, no `.lic` found); OPTVerse: Maven cloud SDK only, no local install/credentials | Lingo license unverified; OPTVerse requires Huawei Cloud credentials/network | Not run | Lingo license / OPTVerse credentials | Base linear solvers are empty placeholders (not implemented); OPTVerse cloud route BlockedBySDK |
| Heuristic | — | — | — | — | No CP snapshot adapter yet |

### CP verification summary

Full details, logs and residual gaps are recorded in `plans/solver_cp.md` section 6.0.2. Summary:

- **SCIP native** (reference): shared contract 1/1 with feature fixtures (Boolean/Reification/SparseDomain/AllDifferent/Element/Table/Interval+NoOverlap/Cumulative), differential suite, session/reuse differential 5/5, exhaustive-oracle comparison via Gurobi 10 (4/4), rebuild-vs-reuse benchmark gate (`defaultEnableGate=true`: build fraction 59.5–61.0%, median improvement 27.6–37.5%, p95 within tolerance), native cancellation/time-limit ITs; skipped: optional/variable-duration interval rejected with structured unsupported result; SCIP 9.2.4 is the only supported/verified baseline (8.x/10.x unverified and not claimed, not rejected by the build; 9.2.4 build + 12 examples run directly all pass); no CI workflow is added (upstream has no CI; branch not pushed).
- **Gurobi 10**: MIP-backed CP shared differential 1/1, legacy differential 1/1 and oracle IT 4/4 (assumptions, interval/NoOverlap, Cumulative with `allowCumulative=true`, optional/variable-duration intervals, Benders cut validity); full module ITs 58 run / 1 pre-existing criticality-profile failure plus legacy differential 1/1; CPU time and heap are small (oracle IT 4 tests ≈ 1–3 s); no resource/lifecycle IT on this version-reference module.
- **COPT**: contract 5/5 (incl. default-lowerer Cumulative negative path), differential 1/1, CP golden replay 2/2, numerical-safety 2/2, live cancellation, no-incumbent time limit, resource 2/2; full module ITs 14/14; native backend-failure and numerical-failure paths unverified (see matrix); non-commercial mode.
- **CPLEX MIP**: contract 7/7 (incl. default-lowerer Cumulative negative path), differential 1/1, CP golden replay 2/2, numerical-safety 2/2, live cancellation, no-incumbent time/node limits, resource 2/2, backend-failure native 1/1; full module ITs 17/17; numerical-failure path unverified; CP Optimizer native route BlockedBySDK.
- **Gurobi 11 / MindOPT**: contract ITs are discovered and skipped with explicit license messages; not counted as verified.
- **Mosek / Hexaly / Lingo / OPTVerse / Heuristic**: no verified CP route (unimplemented or evidence-blocked).
- **Native diagnostics**: only SCIP (Farkas analyzer; `nativeIIS=false`) and Gurobi 10 (`NativeIIS` + Farkas) wire native analyzers. COPT 8.0.3 (`computeIIS`/`get*IIS`/`writeIIS`) and CPLEX 12.10 (`refineConflict`/`getConflict`/`writeConflict`) expose native IIS/conflict APIs, but the adapters do not wire them: `diagnosticAnalyzers()` is empty, descriptors keep `nativeIIS=false`/`farkas=false`, and the core uses the legacy fallback; `CoptDiagnosticCapabilityTest` / `CplexDiagnosticCapabilityTest` (1/1 each) lock this conservative behavior.
- **Resource/lifecycle and memory trend**: COPT/CPLEX `*ConstraintProgrammingResourceIT` cover 25 createSession→solve→close rounds (idempotent double close, `isClosed`, hints/fixedValues/out-of-range hint/solve-after-close, failure-then-close); live cancellation ITs cover callback interrupt. External process memory sampling over 100/500/1000 independent per-solve sessions (fresh session per solve, closed in `finally`): all rounds solved; working-set medians COPT 167→174 MB, CPLEX 166→172 MB; private-memory medians COPT 273→280 MB, CPLEX 270→275 MB; no linear growth across 100→1000 rounds. Boundary: process-level sampling includes JVM/JIT/shared pages and is not per-object native memory; no built-in fault injection.
- **Numerical input safety**: both the Mip-backed CP lowerer and the SCIP native CP compiler reject coefficients/RHS/constants/bounds with magnitude above ±1e12 as a structured `Failed` (after the exact-Flt64 2^53 check; SCIP also applies the limit to derived Big-M/auxiliary/reservoir/fixed-value bounds). Reason: on a feasible band model (`A*x+y>=A`, `A*x+y<=A+1`, x,y∈[0,2], min y → optimum (1,0)/0), COPT and CPLEX returned `Infeasible` with `Verified` proof at A=9e15 because row scaling rounded away the 1/A gap, while fake exhaustive (and SCIP native before the guard) solved it; CPLEX solved 1e15..1e12 and COPT 1e15..1e9 normally. Regression: core lowerer test (9e15 rejected, 999,999,999,999 accepted), `CoptNumericalSafetyIT` 2/2, `CplexNumericalSafetyIT` 2/2 and `ScipNumericalSafetyIT` 2/2 (9e15 rejected, safe scale optimal 0). In addition, the shared core `ConstraintProgrammingSolutionRevalidation` runs before any Feasible/Optimal report is published by `MipBackedConstraintProgrammingSolver` and by the SCIP native solver for normal solves (SCIP diagnostic `collectConflict`/`conflictActivationIds` shrink modes are excluded because they intentionally relax constraints and widen domains): variable domains, interval evaluation/consistency and every constraint's `isSatisfied`; a violation returns `Failed(ORSolutionInvalid)` instead of a wrong Verified report (`MipBackedConstraintProgrammingSolverTest` 19/19; COPT/CPLEX contract+golden+safety regressions 9/9 and 11/11; SCIP full ITs 51 run / 1 pre-existing criticality-profile failure, assumption-conflict/shrink tests pass). Numerical-failure status (`Unknown`/`NumericalFailure`) itself remains untriggered/unverified; these checks are input-boundary protection and final-solution revalidation, not a full numerical-robustness claim.
- **Shared core**: `MipBackedConstraintProgrammingSolver` contract/unit 17/17 (option forwarding/rejection, cancellation, proof/terminal mapping, backend-failure report mapping, 1e-6 integrality tolerance); fake contract 1/1 + `FakeConstraintProgrammingSolverTest` 6/6. The per-plugin public-contract gap table and the `LinearSolver` capability audit are recorded in `plans/solver_cp.md` sections 6.0.4 and 6.0.5 (SCIP/Gurobi 10/COPT/CPLEX verified; Gurobi 11/MindOPT/Hexaly license-blocked; Mosek/Lingo/OPTVerse unimplemented or no `LinearSolver`; Mosek/Hexaly do not override `descriptor`).
- **Full repository (SCP-706)**: `mvn clean compile test-compile -T 0.75C` compiles 122/122 modules; full `mvn test` runs 83 modules with tests (5076 run / 0 failures / 35 errors / 19 skipped); the only test errors are the pre-existing `ospf-kotlin-quantities` temperature tests (`AffineConversionTest`, `TemperaturePointRoleTest`, root cause `Fahrenheit`/`TemperatureKt` static-init NPE on `PhysicalUnit.getConversionRule()`). Failsafe now discovers `*IT` classes by default after removing the explicit `<include>**/*IT.class</include>` entries in plugin POMs; default IT runs: SCIP 49 tests (48 pass; pre-existing `ScipCriticalConstraintAnalysisIT` failure), COPT 10/10, CPLEX 13/13, Gurobi 10 59 tests (58 pass; pre-existing `GurobiCriticalConstraintAnalysisIT` failure). Details and logs are in `plans/solver_cp.md` SCP-706.

### Metaheuristic Algorithms

Every algorithm below is a **composition** of one lifecycle skeleton and stateless operators, and is
reachable through `ComposedSolvers` (or `MultiObjectiveSolvers` / `MemeticSolvers`).

| Module | Algorithm | Solver name | Description |
|--------|-----------|-------------|-------------|
| `ospf-kotlin-core-plugin-heuristic` | GA | `genetic` | Genetic Algorithm — crossover, mutation, elitist survivor |
| | Island GA | `island-ga` | Island model — N sub-populations with migration |
| | PSO | `pso` | Particle Swarm Optimization — inertia weight, learning factors |
| | APSO | `apso` | Adaptive PSO — weights varying with iteration |
| | CLPSO | `clpso` | Comprehensive Learning PSO — per-dimension learning |
| | GWO | `gwo` | Grey Wolf Optimizer — alpha/beta/delta hierarchy |
| | SCA | `sca` | Sine Cosine Algorithm |
| | MVO | `mvo` | Multi-Verse Optimizer — white/wormhole traversal |
| | DE | `de` | Differential Evolution |
| | HS | `hs` | Harmony Search |
| | WCA | `wca` | Water Cycle Algorithm |
| | SOA | `soa` | Seagull Optimization Algorithm |
| | NS | `ns` | Neighborhood Search |
| | WarSO | `warso` | War Strategy Optimization |
| | EVO | `evo` | Energy Valley Optimizer |
| | GCO | `gco` | Germinal Center Optimization |
| | WOA | `woa` | Whale Optimization Algorithm |
| | HHO | `hho` | Harris Hawks Optimization |
| | AOA | `aoa` | Arithmetic Optimization Algorithm |
| | TLBO | `tlbo` | Teaching–Learning-Based Optimization |
| | SSA | `ssa` | Salp Swarm Algorithm |
| | GSA | `gsa` | Gravitational Search Algorithm |
| | FA | `fa` | Firefly Algorithm |
| | CS | `cs` | Cuckoo Search |
| | BA | `ba` | Bat Algorithm |
| | MFO | `mfo` | Moth–Flame Optimization |
| | GOA | `goa` | Grasshopper Optimization Algorithm |
| | SHADE | `shade` | Success-History based Adaptive DE |
| | L-SHADE | `l-shade` | SHADE with linear population size reduction |
| | CMA-ES | `cma-es` | Covariance Matrix Adaptation Evolution Strategy |
| | SA | `simulated-annealing` | Simulated Annealing — Metropolis criterion |
| | HC | `hill-climbing` | Hill Climbing |
| | RW | `random-walk` | Random Walk |
| | Q-learning | `q-learning` | Q-learning driven operator selection |

Multi-objective solvers (NSGA-II, NSGA-III) live in `MultiObjectiveSolvers`; memetic variants in
`MemeticSolvers`.

### ONNX model plugin

`ospf-kotlin-core-plugin-onnx` is not a solver plugin. It brings ONNX models into OSPF through two
independent paths: ONNX Runtime inference adapted into call-back objectives/constraints, and an
LP/QP lowering path that turns supported graphs into `IntermediateSymbol` expressions. See
[README](ospf-kotlin-core-plugin-onnx/README.md) for the supported operator subset and examples.

## Common Plugin Architecture

Each mathematical programming solver plugin follows the same layered structure:

```
┌──────────────────────────────────────────────────────┐
│  {Solver}LinearSolver / {Solver}QuadraticSolver     │  Public API (implements core solver interface)
├──────────────────────────────────────────────────────┤
│  {Solver}ColumnGenerationSolver                      │  Column generation strategy
│  {Solver}BendersDecompositionSolver                  │  Benders decomposition strategy
├──────────────────────────────────────────────────────┤
│  {Solver}SolverCallBack                              │  Callback management (configuration, solution analysis)
│  {Solver}Variable                                    │  Variable type mapping (Binary/Integer/Continuous)
│  {Solver}Constraint                                  │  Constraint sign mapping (where applicable)
├──────────────────────────────────────────────────────┤
│  {Solver}Solver (abstract)                           │  Base class — init, solve, analyzeStatus, close
│  PluginSolverAsync                                   │  Coroutine scope for async solving
└──────────────────────────────────────────────────────┘
```

### Solver Lifecycle

Every solver plugin follows a consistent lifecycle:

1. **Init** — Create solver environment and model (local or remote server)
2. **Dump** — Translate variables, constraints, and objectives into solver-native format
3. **Configure** — Apply solver parameters via callback hooks
4. **Solve** — Execute optimization
5. **AnalyzeStatus** — Map solver-native status to `SolverStatus`
6. **AnalyzeSolution** — Extract variable values, objective, and bound
7. **Close** — Release solver resources

### Callback System

Each solver provides a callback manager (`{Solver}SolverCallBack`) that supports hooking into the solving process at multiple points:

| Point | Description |
|-------|-------------|
| `AfterModeling` | After model construction, before solving |
| `Configuration` | Solver parameter configuration phase |
| `AnalyzingSolution` | Post-solve solution analysis |
| `AfterFailure` | After solving failure |

## Heuristic Algorithm Architecture

The heuristic module composes algorithms from a **lifecycle skeleton plus stateless operators**:

```
┌────────────────────────────────────────────┐
│  ComposedSolvers / {Algorithm} facade      │  Composition layer
│    └─ algorithm = skeleton + operators     │  No algorithm-specific loop
├────────────────────────────────────────────┤
│  AbstractRunner (runner/)                  │  Lifecycle skeleton
│    ├─ initialize / advance / membersOf     │  Three hooks
│    └─ iteration, archive, stopping, callback│  Owned by the skeleton
├────────────────────────────────────────────┤
│  operator/ (17 families)                   │  Step operators
│    └─ update · survivor · topology · …     │  Stateless, shareable
├────────────────────────────────────────────┤
│  Individual<ObjValue, V>                   │  Common interface
└────────────────────────────────────────────┘
```

A new algorithm either picks existing operators (`ComposedSolvers`) or, when its loop genuinely
differs, extends `AbstractRunner` — copying an existing loop is not the intended path.

All heuristic algorithms support:
- **Generic value types** — works with any `RealNumber<V>` + `NumberField<V>`
- **Single- and multi-objective** — single-objective solvers share one archive, multi-objective ones use Pareto-based runners
- **Iteration and time limits** — configurable stopping criteria
- **Running callbacks** — observe progress at each iteration
- **Memory pressure handling** — automatic cleanup between iterations

## Usage

### Adding a Solver Plugin Dependency

```kotlin
// build.gradle.kts
implementation("io.github.fuookami.ospf.kotlin.core.plugin:ospf-kotlin-core-plugin-gurobi:1.1.3")
```

### Using a Solver

```kotlin
val solver = GurobiLinearSolver(
    config = SolverConfig(timeLimit = 60.seconds),
    callBack = GurobiLinearSolverCallBack().configuration { status, gurobi, variables, constraints ->
        gurobi.set(GRB.IntParam.Threads, 4)
        ok
    }
)
val result = solver(model)
```

### Using a Heuristic Algorithm

```kotlin
val ga = GA(
    population = listOf(
        PopulationBuilder(
            eliteAmount = UInt64(2),
            densityRange = ValueRange(UInt64(20), UInt64(50)),
            mutationRateRange = ValueRange(Flt64(0.01), Flt64(0.1)),
            parentAmountRange = ValueRange(UInt64(2), UInt64(4))
        )
    ),
    migrationPeriod = UInt64(10),
    policy = GAPolicy(...)
)
val bestSolutions = ga(model)
```

## Dependencies

- `ospf-kotlin-core` — Solver abstraction interfaces and model types
- `ospf-kotlin-math` — Mathematical types (Flt64, UInt64, algebra concepts)
- `ospf-kotlin-utils` — Functional utilities (Ret, Try, Order)

## Testing

```bash
# Test all plugins
mvn -pl ospf-kotlin-core-plugin test -DskipITs

# Test a specific plugin
mvn -pl ospf-kotlin-core-plugin/ospf-kotlin-core-plugin-gurobi test -DskipITs
mvn -pl ospf-kotlin-core-plugin/ospf-kotlin-core-plugin-heuristic test -DskipITs
```

## Notes

- **Gurobi 10 vs Gurobi 11**: The `gurobi` module uses `gurobi.*` imports (Gurobi 10 API), while `gurobi11` uses `com.gurobi.gurobi.*` (Gurobi 11+ API with relocated package). Choose the module matching your Gurobi installation.
- **SCIP Native Library**: The SCIP plugin loads native libraries via JNA. Use `ScipSolver.loadLibraryInJar()` for JAR-packaged deployments.
- **Remote Solving**: Gurobi and COPT plugins support remote server connections with authentication.
- **Solver Licenses**: Each commercial solver requires its own license. The framework does not bundle solver binaries.
