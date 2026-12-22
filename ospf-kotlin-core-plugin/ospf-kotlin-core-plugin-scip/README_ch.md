# ospf-kotlin-core-plugin-scip

:us: [English](README.md) | :cn: 简体中文

## 简介

OSPF Kotlin 框架的 SCIP（求解约束整数规划）求解器插件模块。本模块提供了将核心求解器抽象层桥接到柏林 Zuse 研究所（ZIB）开发的开源混合整数规划求解器 [SCIP](https://scipopt.org) 的具体实现。

## 功能特性

| 能力 | 状态 |
|------|------|
| 线性规划 (LP) | :white_check_mark: |
| 混合整数线性规划 (MILP) | :white_check_mark: |
| 二次规划 (QP) | :white_check_mark: |
| 混合整数二次规划 (MIQP) | :white_check_mark: |
| 列生成 | :white_check_mark: |
| Benders 分解 | :white_check_mark: |
| 并发求解 | :white_check_mark: |
| 约束规划 snapshot 求解 | :white_check_mark:（已支持子集；见能力边界） |
| 固定时长 interval / NoOverlap | :white_check_mark:（ExactLowering） |
| 固定 duration/demand/capacity 的 Cumulative | :white_check_mark:（Native） |
| Optional interval / variable duration | :x:（结构化 unsupported；使用 core MIP-backed ExactLowering） |
| Native optional interval / 结构化 conflict / native checkpoint | :x:（未声明；conflict RejectedByEvidence，checkpoint RejectedByUpstreamApi） |
| JAR 打包原生库 | :white_check_mark: |
| 远程服务器连接 | :x: |

## 架构

```
┌────────────────────────────────────────────────────┐
│  ScipLinearSolver / ScipQuadraticSolver            │  公共 API
├────────────────────────────────────────────────────┤
│  ScipColumnGenerationSolver                        │  列生成
│  ScipBendersDecompositionSolver                    │  Benders 分解
├────────────────────────────────────────────────────┤
│  ScipSolverCallBack                                │  回调管理
│  ScipVariable                                      │  类型映射
├────────────────────────────────────────────────────┤
│  ScipSolver (abstract)                             │  基类——init、solve、analyzeStatus
│                                                     │  原生库加载（JNA）
│                                                     │  并发求解支持
│  PluginSolverAsync                                 │  协程作用域
└────────────────────────────────────────────────────┘
```

## 文件结构

| 文件 | 说明 |
|------|------|
| `ScipSolver.kt` | 抽象基类——通过 JNA 加载原生库、环境初始化、并发求解和状态分析 |
| `ScipLinearSolver.kt` | 线性求解器实现 |
| `ScipQuadraticSolver.kt` | 二次求解器实现 |
| `ScipColumnGenerationSolver.kt` | 列生成策略（LP 松弛 + 对偶解提取） |
| `ScipBendersDecompositionSolver.kt` | Benders 分解策略 |
| `ScipSolverCallBack.kt` | 回调管理器——配置、解分析、失败处理 |
| `ScipVariable.kt` | 变量类型映射（Binary、Integer、Continuous） |
| `PluginSolverAsync.kt` | 异步求解协程作用域 |

## 使用

### 依赖

```kotlin
implementation("io.github.fuookami.ospf.kotlin.core.plugin:ospf-kotlin-core-plugin-scip:1.1.2")
```

> **注意：** SCIP Java 绑定（`scip:jscip:1.0.1`，`provided` 作用域）需要单独提供。运行时 binding（`jscip.dll` / `libjscip.so`）必须与 JAR binding 版本一致，`libscip` 必须与其编译时的 SCIP 版本一致（本源码线为 SCIP 9.2.4）。JAR/native/SCIP 不匹配时 `new Scip()` 快速失败并抛 `IllegalStateException`；仅 SCIP 9.2.4 支持并验证，8.x/10.x 未验证且不作声明（构建不拒绝它们）。

### 原生库加载

原生 binding 按以下顺序解析：

1. `-Dospf.scip.library=<jscip.dll/libjscip.so 路径>`（显式文件）；
2. `JSCIP_HOME`、`java.library.path` 或 `PATH`，经 `System.loadLibrary("jscip")`；
3. 打包了原生库的 JAR 使用 `ScipSolver.loadLibraryInJar()`。

`libscip`（SCIP 9.2.4 安装目录 `bin`）必须在 `PATH`/`LD_LIBRARY_PATH` 中或与 binding 库同目录。本仓库中 `JSCIP_HOME` 指向本地 JSCIPOpt 安装，`SCIP_HOME/bin` 提供 `libscip.dll`。

插件在运行时逐项探测已加载 binding（`ScipBindingCapabilityAssessmentProvider.current()`）：reusable original model、probing、reoptimization objective-only/bounds/constraints、结构化 conflict 与 native resume 分别声明，不从编译结果推断。对 `jscip-1.0.1` 报告 reusable model、probing 与 objective-only reoptimization 可用，bounds/constraints 不支持，conflict/native-resume 不可用（`RejectedByEvidence` / `RejectedByUpstreamApi`）。对 legacy `jscip-1.0.0` binding，新 API 报告 false 并给出明确降级原因，插件保持 model rebuild、assumptions/shrink 与 portable checkpoint。求解器 provenance/fingerprint 纳入 binding 版本、SCIP runtime/API 版本、插件版本与能力摘要（不含路径或敏感参数）。

### 基本求解

```kotlin
val solver = ScipLinearSolver(
    config = SolverConfig(time = 60.seconds)
)
val result: Ret<SolveReport<Flt64>> = solver(model)
```

### 并发求解

```kotlin
val solver = ScipLinearSolver(
    config = SolverConfig(
        threadNum = UInt64(4),
        backendConfiguration = SCIPSolverConfig(presolve = true)
    )
)
```

### 使用回调

```kotlin
val solver = ScipLinearSolver(
    config = SolverConfig(),
    callBack = ScipSolverCallBack()
        .configuration { status, scipModel, variables, constraints ->
            // 在此配置 SCIP 参数
            ok
        }
        .analyzingSolution { status, scipModel, variables, constraints ->
            // 求解后分析
            ok
        }
)
```

### 约束规划能力边界

`ScipConstraintProgrammingSolver` 接收 portable CP snapshot，并将已支持的约束族编译到 SCIP 模型。只接受标量固定时长 interval；`OptionalInterval` 未声明，optional interval 或 variable-duration interval 由 `compileIntervals` 返回结构化 unsupported 错误（调用方使用 core MIP-backed 求解器，其声明为 `ExactLowering`）。`NoOverlap` 用辅助 order 二元变量与 big-M 线性约束 lower（`ExactLowering`）。`Cumulative` 仅在 duration、demand 和 capacity 均为固定非负常量时使用 SCIP 原生 cumulative 约束（`Native`），否则返回结构化 unsupported 错误。本插件不声明 SCIP 原生 optional interval、variable-duration job、JSCIP 增量 session、结构化 conflict 提取（`RejectedByEvidence`：SCIP 9.2.4 仅在 conflict 分析上下文中暴露 conflict bound，且无公开 snapshot API）或 native checkpoint/resume（`RejectedByUpstreamApi`：无公开 tree/cut pool/pseudocost 导入导出 API）。超出能力边界时返回结构化 capability 错误，core 已声明的场景仍可使用 Fake/MIP-backed fallback。

### SolveReport 迁移与后续范围

`Ret<SolveReport<Flt64>>` 是主结果契约。请使用 `SolverConfig(time = ...)`、`threadNum` 和类型化的
`backendConfiguration = SCIPSolverConfig(...)`；`timeLimit` 与 `concurrentConfig` 构造参数不属于
1.1.0 源码线。其余插件迁移和能力门禁见 [`plans/solver_cp.md`](../../plans/solver_cp.md)。

## 依赖

| 依赖 | 作用域 | 说明 |
|------|--------|------|
| `ospf-kotlin-core` | compile | 求解器抽象接口 |
| `jscip` | provided | SCIP Java 绑定（未捆绑） |
