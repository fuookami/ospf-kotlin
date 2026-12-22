# ospf-kotlin-core-plugin

:us: [English](README.md) | :cn: 简体中文

## 简介

ospf-kotlin-core-plugin 是 OSPF（Open Solver Platform Framework）Kotlin 项目的**求解器插件模块**。它提供了具体的求解器实现，将核心求解器抽象层桥接到商业和开源优化求解器，以及元启发式算法。

所有插件遵循 `ospf-kotlin-core` 中定义的统一接口契约，支持在不修改优化模型的情况下透明切换求解器。

## 架构概览

```
┌────────────────────────────────────────────────────────────────────────────┐
│                           用户应用层                                       │
├────────────────────────────────────────────────────────────────────────────┤
│  ospf-kotlin-core  │  求解器抽象（LinearSolver, QuadraticSolver）          │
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

## 插件模块

### 数学规划求解器

| 模块 | 求解器 | 状态 | 线性 | 二次 | 列生成 | Benders 分解 |
|------|--------|------|------|------|--------|--------------|
| `ospf-kotlin-core-plugin-gurobi` | Gurobi 10+ | :white_check_mark: | 是 | 是 | 是 | 是 |
| `ospf-kotlin-core-plugin-gurobi11` | Gurobi 11+ | :white_check_mark: | 是 | 是 | 是 | 是 |
| `ospf-kotlin-core-plugin-copt` | COPT（杉数） | :white_check_mark: | 是 | 是 | 是 | 是 |
| `ospf-kotlin-core-plugin-cplex` | CPLEX | :white_check_mark: | 是 | 是 | 是 | 是 |
| `ospf-kotlin-core-plugin-hexaly` | Hexaly | :white_check_mark: | 是 | 是 | 是 | — |
| `ospf-kotlin-core-plugin-scip` | SCIP | :white_check_mark: | 是 | 是 | 是 | 是 |
| `ospf-kotlin-core-plugin-mindopt` | MindOPT（达摩院） | :white_check_mark: | 是 | 是 | 是 | 是 |
| `ospf-kotlin-core-plugin-mosek` | MOSEK | :construction: | 是 | — | — | — |
| `ospf-kotlin-core-plugin-lingo` | LINGO | :construction: | — | — | — | — |
| `ospf-kotlin-core-plugin-optverse` | OPTVerse | :construction: | — | — | — | — |

### CP 与不可行诊断能力矩阵

| 插件 | 原生 CP | 精确 MIP-backed CP | 原生 IIS | LP Farkas |
| --- | --- | --- | --- | --- |
| SCIP | 整数逻辑、table、固定 duration interval、no-overlap、cumulative | 注入线性求解器后使用 core lowerer | — | 是 |
| Gurobi | — | 通过 `MipBackedConstraintProgrammingSolver` | 是（LP/MIP/QP） | 是（连续 LP） |
| Gurobi 11 | — | 已接入 `MipBackedConstraintProgrammingSolver`；真实运行需要 Gurobi 11 license（本机缺失，跳过）。Gurobi 10 版本对照通过旧差分与共享差分（各 1/1） | — | — |
| COPT | — | 共享 contract（含 SCP-004 feature fixtures）、单次 time/thread/node/log 选项、运行中取消、终态/proof 断言、SCIP 差分、CP golden replay（`CoptCpGoldenReplayIT` 2/2）、无 incumbent 时限（测试专属禁用搜索）与资源/生命周期 IT 已验证；backend failure 原生路径待补（COPT Java 参数无内存上限，NUMERICAL/IMPRECISE/UNFINISHED 无法在无故障注入下确定性触发） | — | — |
| CPLEX MIP | — | 共享 contract（含 SCP-004 feature fixtures）、单次 time/thread/node/solution/random-seed/deterministic/log 选项、运行中取消、终态/proof 断言、SCIP 差分、CP golden replay（`CplexCpGoldenReplayIT` 2/2）、无 incumbent 时限/节点限制（测试专属禁用启发式）、资源/生命周期 IT 与 backend failure 原生路径已验证（`CplexBackendFailureIT`：500 变量背包设置 `CPXPARAM_MIP_Limits_TreeMemory=1 MB` → 原生 `MemLimInfeas` → 结构化 `Unknown(BackendFailure)` 报告）；数值失败未单独验证 | — | — |
| MindOPT | — | 已接入共享 contract；本机因 license 无效跳过 | — | — |
| Mosek | — | 基础 MIO solver 尚未实现 | — | — |
| Hexaly | 仅状态映射单测；原生 CP 路线未验证 | — | — | — |
| Lingo / OPTVerse | 基础线性求解器尚未实现 | — | — | — |
| Heuristic | — | 尚无 CP snapshot adapter | — | — |

Optional interval 和 variable duration 在 MIP-backed 路径上是精确支持；SCIP native 对这些 formulation 返回结构化 unsupported 结果。

当前只有 SCIP 与 Gurobi 通过 `plans/solver_cp.md` 的完整 CP 验收门禁；COPT 与 CPLEX MIP 已关闭共享 contract、终态/proof、SCIP 差分、无 incumbent 限制终止与资源/生命周期门禁。CPLEX MIP 现已补充 backend failure 原生证据（内存上限状态 `MemLimInfeas` → 带报告的 `Unknown(BackendFailure)`），但数值失败路径尚未验证；COPT 无内存上限参数，其 `NUMERICAL`/`IMPRECISE`/`UNFINISHED` 状态无法在无故障注入下确定性触发，因此两者仍处于进行中。其余插件受 SDK/license/differential/资源门禁阻塞。未验证能力不会在运行时声明为支持，插件 CP 能力在这些门禁关闭前不得路由到生产或远程求解器选择。

### CP 求解器 SDK、license 与平台前置条件

| 求解器 | SDK / native | 本机 license / 环境 | 已验证平台 | 前置条件 | CP 状态 |
| --- | --- | --- | --- | --- | --- |
| SCIP（原生 CP 参考） | JSCIPOpt 1.0.1（binding）+ SCIP 9.2.4（唯一支持/验证版本；SCIP 8.x/10.x 未验证且不作声明，构建不拒绝） | 无厂商 license；`PATH` 含 `JSCIP_HOME` 与 `SCIP_HOME/bin` | Windows 10 x64 | `scip:jscip:1.0.1`；`jscip.dll` + `libscip.dll` | 已验证参考（J9/J10：原生 CP、original-model reuse、probing/reoptimization 边界、穷举 oracle/Gurobi 对照） |
| Gurobi 10 | Gurobi 10.0.1（`gurobi.jar`，provided） | 本机 `VERSION=10` license 有效 | Windows 10 x64 | `GUROBI_HOME` + license | MIP-backed CP 版本对照（`Gurobi10ConstraintProgrammingDifferentialIT`/`OracleIT`）；旧 `gurobi` 插件 |
| Gurobi 11 | `gurobi11` 模块的 Gurobi 11 JAR/native | 需要 v11 license；本机为 v10 → 跳过（`No Gurobi license found`） | 未运行 | Gurobi 11 license + `GUROBI_HOME` | BlockedByLicense（contract IT 已接入并跳过；以 Gurobi 10 作版本对照） |
| COPT | COPT 8.0.3 Java API + native | 本机无 license 文件 → 非商业 2000 变量/约束限规模式 | Windows 10 x64 | `copt.jar` + native 库 | 进行中：contract 5/5、differential 1/1、资源/运行中取消/无 incumbent 已验证；backend-failure 原生路径阻塞（无内存上限参数；`NUMERICAL`/`IMPRECISE`/`UNFINISHED` 无法无故障注入确定性触发） |
| CPLEX MIP | CPLEX 12.10（`ilog:cplex:1.0.0`，provided） | 本机 CPLEX 12.10 license 有效 | Windows 10 x64 | `cplex.jar` + native 库 | 进行中：contract 7/7、differential 1/1、backend-failure 原生 1/1（`MemLimInfeas` → `Unknown(BackendFailure)`）、资源/运行中取消/无 incumbent 已验证；数值失败证据缺失；所声明依赖 `ilog:cplex:1.0.0` 无原生 CP Optimizer `IloCP` → 该路线 BlockedBySDK |
| MindOPT | MindOPT Java API + native | 本机 license 无效（`License is not valid.`） | 未运行 | 有效 MindOPT license | BlockedByLicense（contract IT 已接入并跳过） |
| Mosek | 已安装 Mosek 10.2（`mosek.jar` 在 `CLASSPATH`） | 无 license 文件（`env.checkoutlicense` → `err_missing_license_file(1008)`） | 未运行 | 有效 Mosek license | 基础 MIO/CP 求解器未实现（占位返回未实现；不归因于 license） |
| Hexaly | 已安装 Hexaly 13.0（`HX_HOME`、`HX_LICENSE_PATH`） | `license.dat` 缺失 → `HexalyOptimizer()` 抛 `HxException: Cannot open file [...license.dat]` | 未运行 | 有效 `license.dat` | BlockedByLicense：仅状态映射单测；原生 API/proof/CP 无法探测 |
| Lingo / OPTVerse | 已安装 LINGO 21（`lingo210`、`Lingo21.jar`，未发现 `.lic`）；OPTVerse 仅 Maven 云 SDK，无本地安装/凭证 | Lingo license 未验证；OPTVerse 需华为云凭证与网络 | 未运行 | Lingo license / OPTVerse 凭证 | 基础线性求解器为空占位（未实现）；OPTVerse 云端路线 BlockedBySDK |
| Heuristic | — | — | — | — | 尚无 CP snapshot adapter |

### CP 验收汇总

完整细节、日志与残留缺口记录在 `plans/solver_cp.md` 6.0.2 节。摘要：

- **SCIP 原生**（参考）：共享 contract 1/1（含 feature fixtures：Boolean/Reification/SparseDomain/AllDifferent/Element/Table/Interval+NoOverlap/Cumulative）、differential 套件、session/reuse 差分 5/5、Gurobi 10 穷举 oracle 对照 4/4、rebuild-vs-reuse 基准门禁（`defaultEnableGate=true`：build 占比 59.5–61.0%，中位改善 27.6–37.5%，p95 在容忍内）、原生取消/限时 IT；跳过/未验证：optional/variable-duration interval 返回结构化 unsupported；SCIP 仅支持并验证 9.2.4（8.x/10.x 未验证且不作声明，构建不拒绝；9.2.4 build + 12 个 examples 直接运行通过）；无 CI workflow（原项目无 CI 配置、按用户要求未改动；分支未 push）。
- **Gurobi 10**：MIP-backed CP 共享 differential 1/1、旧 differential 1/1、oracle IT 4/4（assumptions、interval/NoOverlap、显式启用 `allowCumulative=true` 的 Cumulative、optional/variable-duration interval、Benders 割有效性）；模块全量 IT 58 run / 1 既有 criticality-profile 失败 + 旧 differential 1/1；耗时约 1–3 秒；该版本对照模块未设资源/生命周期 IT。
- **COPT**：contract 5/5（含默认 lowerer 的 Cumulative 负向用例）、differential 1/1、CP golden replay 2/2、数值安全 2/2、运行中取消、无 incumbent 时限、资源 2/2；模块全量 IT 14/14；原生 backend-failure 与数值失败未验证（见矩阵）；非商业限规模式。
- **CPLEX MIP**：contract 7/7（含 Cumulative 负向用例）、differential 1/1、CP golden replay 2/2、数值安全 2/2、运行中取消、无 incumbent 时限/节点限制、资源 2/2、backend-failure 原生 1/1；模块全量 IT 17/17；数值失败未验证；原生 CP Optimizer 路线 BlockedBySDK。
- **Gurobi 11 / MindOPT**：contract IT 被发现并以明确 license 消息跳过，不计入已验证。
- **Mosek / Hexaly / Lingo / OPTVerse / Heuristic**：无已验证 CP 路线（未实现或证据阻塞）。
- **原生诊断**：仅 SCIP（Farkas analyzer；`nativeIIS=false`）与 Gurobi 10（`NativeIIS` + Farkas）接入原生 analyzer。COPT 8.0.3（`computeIIS`/`get*IIS`/`writeIIS`）与 CPLEX 12.10（`refineConflict`/`getConflict`/`writeConflict`）有原生 IIS/冲突 API，但适配器未接入：`diagnosticAnalyzers()` 为空、descriptor 保持 `nativeIIS=false`/`farkas=false`，core 使用 legacy fallback；`CoptDiagnosticCapabilityTest` / `CplexDiagnosticCapabilityTest`（各 1/1）锁定该保守行为。
- **资源/生命周期与内存趋势**：COPT/CPLEX `*ConstraintProgrammingResourceIT` 覆盖 25 轮 createSession→solve→close（double close 幂等、`isClosed`、hint/fixedValues/越界 hint/关闭后 solve、失败后 close）；运行中取消 IT 覆盖 callback 中断。独立 JVM 外部进程内存采样 100/500/1000 轮（每次 solve 使用 fresh session 并 finally close）：全部求解成功；工作集中位 COPT 167→174MB、CPLEX 166→172MB；私有内存中位 COPT 273→280MB、CPLEX 270→275MB；100→1000 轮无线性增长。边界：进程级采样包含 JVM/JIT/共享页，非逐对象 native 内存计量；无内建故障注入。
- **数值输入安全**：Mip-backed CP lowerer 与 SCIP 原生 CP 编译器均在 2^53 精确性校验之后执行 ±1e12 数值安全上限；超过 ±1e12 的系数/RHS/常量/边界返回结构化 `Failed`（SCIP 亦对派生的 Big-M/辅助整数/Reservoir/fixed-value 边界应用该上限）。原因：可行 band 模型（`A*x+y>=A`、`A*x+y<=A+1`，x,y∈[0,2]，min y → 最优 (1,0)/0）在 A=9e15 时，COPT 与 CPLEX 因行缩放抹掉 1/A 差异而返回 `Infeasible` + `Verified`，而 Fake 穷举（以及加守卫前的 SCIP native）正确求解；CPLEX 在 1e15..1e12、COPT 在 1e15..1e9 正常。回归：核心 lowerer 用例（9e15 拒绝、999,999,999,999 接受）、`CoptNumericalSafetyIT` 2/2、`CplexNumericalSafetyIT` 2/2、`ScipNumericalSafetyIT` 2/2（9e15 结构化拒绝、安全尺度最优 0）。此外，共享 core `ConstraintProgrammingSolutionRevalidation` 会在 `MipBackedConstraintProgrammingSolver` 与 SCIP native 普通求解发布任何 Feasible/Optimal 报告前执行（SCIP 诊断 `collectConflict`/`conflictActivationIds` shrink 模式除外，因它们会有意关闭约束并放宽值域）：变量值域、interval 求值/一致性以及全部约束 `isSatisfied`；违反则返回 `Failed(ORSolutionInvalid)`，而不是发布错误的 Verified 报告（`MipBackedConstraintProgrammingSolverTest` 19/19；COPT/CPLEX contract+golden+safety 回归 9/9、11/11；SCIP 全量 IT 51 run/1 既有 criticality-profile 失败，assumption-conflict/shrink 测试通过）。数值失败状态（`Unknown`/`NumericalFailure`）本身仍未触发/未验证；这些检查是输入边界保护与最终解复验，不是全量数值稳健性声明。
- **Shared core**：`MipBackedConstraintProgrammingSolver` 单测 17/17（选项转发/拒绝、取消、终态/proof 映射、backend failure 报告映射、1e-6 整性容差）；fake contract 1/1 + `FakeConstraintProgrammingSolverTest` 6/6。逐插件公共合同差距表与 `LinearSolver` 能力审计见 `plans/solver_cp.md` 6.0.4/6.0.5 节（SCIP/Gurobi 10/COPT/CPLEX 已验证；Gurobi 11/MindOPT/Hexaly 受 license 阻塞；Mosek/Lingo/OPTVerse 未实现或无 `LinearSolver`；Mosek/Hexaly 未覆盖 `descriptor`）。
- **全仓验证（SCP-706）**：`mvn clean compile test-compile -T 0.75C` 122/122 模块编译通过；全量 `mvn test` 运行 83 个含测试模块（5076 run / 0 failures / 35 errors / 19 skipped），唯一测试错误为既有 `ospf-kotlin-quantities` 温度测试（`AffineConversionTest`、`TemperaturePointRoleTest`，根因 `Fahrenheit`/`TemperatureKt` 静态初始化在 `PhysicalUnit.getConversionRule()` 处 NPE）。移除插件 POM 中显式 `<include>**/*IT.class</include>` 后 failsafe 默认发现 `*IT`；默认 IT 运行：SCIP 49 tests（48 通过；既有 `ScipCriticalConstraintAnalysisIT` 失败）、COPT 10/10、CPLEX 13/13、Gurobi 10 59 tests（58 通过；既有 `GurobiCriticalConstraintAnalysisIT` 失败）。细节与日志见 `plans/solver_cp.md` SCP-706。

### 元启发式算法

下面每个算法都是「一条生命周期骨架 + 无状态算子」的**组合**，均通过 `ComposedSolvers`
（以及 `MultiObjectiveSolvers` / `MemeticSolvers`）提供。

| 模块 | 算法 | 求解器名 | 说明 |
|------|------|----------|------|
| `ospf-kotlin-core-plugin-heuristic` | GA | `genetic` | 遗传算法——交叉、变异、精英保留 |
| | 岛模型 GA | `island-ga` | 多子种群 + 迁移 |
| | PSO | `pso` | 粒子群优化——惯性权重、学习因子 |
| | APSO | `apso` | 自适应 PSO——权重随迭代变化 |
| | CLPSO | `clpso` | 综合学习 PSO——分维度学习 |
| | GWO | `gwo` | 灰狼优化器——alpha/beta/delta 层次 |
| | SCA | `sca` | 正弦余弦算法 |
| | MVO | `mvo` | 多元宇宙优化器——白洞/虫洞穿越 |
| | DE | `de` | 差分进化 |
| | HS | `hs` | 和声搜索 |
| | WCA | `wca` | 水循环算法 |
| | SOA | `soa` | 海鸥优化算法 |
| | NS | `ns` | 邻域搜索 |
| | WarSO | `warso` | 战争策略优化 |
| | EVO | `evo` | 能量谷优化器 |
| | GCO | `gco` | 生发中心优化器 |
| | WOA | `woa` | 鲸鱼优化算法 |
| | HHO | `hho` | 哈里斯鹰优化 |
| | AOA | `aoa` | 算术优化算法 |
| | TLBO | `tlbo` | 教与学优化 |
| | SSA | `ssa` | 樽海鞘群算法 |
| | GSA | `gsa` | 引力搜索算法 |
| | FA | `fa` | 萤火虫算法 |
| | CS | `cs` | 布谷鸟搜索 |
| | BA | `ba` | 蝙蝠算法 |
| | MFO | `mfo` | 飞蛾扑火优化 |
| | GOA | `goa` | 蚱蜢优化算法 |
| | SHADE | `shade` | 成功历史自适应差分进化 |
| | L-SHADE | `l-shade` | 带线性种群缩减的 SHADE |
| | CMA-ES | `cma-es` | 协方差矩阵自适应演化策略 |
| | SA | `simulated-annealing` | 模拟退火——Metropolis 判据 |
| | HC | `hill-climbing` | 爬山算法 |
| | RW | `random-walk` | 随机游走 |
| | Q 学习 | `q-learning` | Q 学习驱动的算子选择 |

多目标求解器（NSGA-II、NSGA-III）位于 `MultiObjectiveSolvers`；记忆型变体位于 `MemeticSolvers`。

### ONNX 模型插件

`ospf-kotlin-core-plugin-onnx` 不是求解器插件。它通过两条独立路径把 ONNX 模型接入 OSPF：
一条用 ONNX Runtime 推理并适配为回调模型的目标与约束，另一条把支持的图降阶为
`IntermediateSymbol` 表达式参与 LP/QP 建模。支持的算子子集与示例见
[README_ch](ospf-kotlin-core-plugin-onnx/README_ch.md)。

## 通用插件架构

每个数学规划求解器插件遵循相同的分层结构：

```
┌──────────────────────────────────────────────────────┐
│  {Solver}LinearSolver / {Solver}QuadraticSolver     │  公共 API（实现核心求解器接口）
├──────────────────────────────────────────────────────┤
│  {Solver}ColumnGenerationSolver                      │  列生成策略
│  {Solver}BendersDecompositionSolver                  │  Benders 分解策略
├──────────────────────────────────────────────────────┤
│  {Solver}SolverCallBack                              │  回调管理（配置、解分析）
│  {Solver}Variable                                    │  变量类型映射（Binary/Integer/Continuous）
│  {Solver}Constraint                                  │  约束符号映射（适用时）
├──────────────────────────────────────────────────────┤
│  {Solver}Solver (abstract)                           │  基类——init、solve、analyzeStatus、close
│  PluginSolverAsync                                   │  异步求解协程作用域
└──────────────────────────────────────────────────────┘
```

### 求解器生命周期

每个求解器插件遵循一致的生命周期：

1. **Init** — 创建求解器环境和模型（本地或远程服务器）
2. **Dump** — 将变量、约束和目标转换为求解器原生格式
3. **Configure** — 通过回调钩子应用求解器参数
4. **Solve** — 执行优化
5. **AnalyzeStatus** — 将求解器原生状态映射为 `SolverStatus`
6. **AnalyzeSolution** — 提取变量值、目标值和界
7. **Close** — 释放求解器资源

### 回调系统

每个求解器提供回调管理器（`{Solver}SolverCallBack`），支持在求解过程的多个时机插入钩子：

| 时机 | 说明 |
|------|------|
| `AfterModeling` | 模型构建完成后、求解前 |
| `Configuration` | 求解器参数配置阶段 |
| `AnalyzingSolution` | 求解后解分析阶段 |
| `AfterFailure` | 求解失败后 |

## 启发式算法架构

启发式模块通过**生命周期骨架 + 无状态算子**组合出算法：

```
┌────────────────────────────────────────────┐
│  ComposedSolvers / {算法}门面               │  组装层
│    └─ 算法 = 骨架 + 算子                    │  无算法专属循环
├────────────────────────────────────────────┤
│  AbstractRunner（runner/）                  │  生命周期骨架
│    ├─ initialize / advance / membersOf     │  三个钩子
│    └─ 迭代、档案、终止判据、回调             │  由骨架持有
├────────────────────────────────────────────┤
│  operator/（17 族）                         │  步进算子
│    └─ update · survivor · topology · …     │  无状态、可共享
├────────────────────────────────────────────┤
│  Individual<ObjValue, V>                   │  公共接口
└────────────────────────────────────────────┘
```

新增算法要么挑选已有算子（`ComposedSolvers`），要么在循环形态确实不同时继承 `AbstractRunner`
——复制既有循环不是推荐做法。

所有启发式算法支持：
- **泛型值类型** — 适用于任何 `RealNumber<V>` + `NumberField<V>`
- **单目标和多目标** — 单目标求解器共享一个档案，多目标使用基于 Pareto 的骨架
- **迭代和时间限制** — 可配置的停止准则
- **运行回调** — 每次迭代观察进度
- **内存压力处理** — 迭代间自动清理

## 使用

### 添加求解器插件依赖

```kotlin
// build.gradle.kts
implementation("io.github.fuookami.ospf.kotlin.core.plugin:ospf-kotlin-core-plugin-gurobi:1.1.3")
```

### 使用求解器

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

### 使用启发式算法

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

## 依赖

- `ospf-kotlin-core` — 求解器抽象接口和模型类型
- `ospf-kotlin-math` — 数学类型（Flt64、UInt64、代数概念）
- `ospf-kotlin-utils` — 函数式工具（Ret、Try、Order）

## 测试

```bash
# 测试所有插件
mvn -pl ospf-kotlin-core-plugin test -DskipITs

# 测试特定插件
mvn -pl ospf-kotlin-core-plugin/ospf-kotlin-core-plugin-gurobi test -DskipITs
mvn -pl ospf-kotlin-core-plugin/ospf-kotlin-core-plugin-heuristic test -DskipITs
```

## 注意事项

- **Gurobi 10 与 Gurobi 11**：`gurobi` 模块使用 `gurobi.*` 导入（Gurobi 10 API），`gurobi11` 使用 `com.gurobi.gurobi.*`（Gurobi 11+ API，重定位包）。请选择与您的 Gurobi 安装匹配的模块。
- **SCIP 原生库**：SCIP 插件通过 JNA 加载原生库。JAR 部署时使用 `ScipSolver.loadLibraryInJar()`。
- **远程求解**：Gurobi 和 COPT 插件支持带认证的远程服务器连接。
- **求解器许可证**：每个商业求解器需要各自的许可证。框架不捆绑求解器二进制文件。
