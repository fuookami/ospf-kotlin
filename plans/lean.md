# OSPF 与 Lean 形式化设计、动态约束生成和形式化验证计划

日期：2026-11-27

## 1. 结论与目标

OSPF 应支持 Lean，但集成目标不是在 `ospf-kotlin-core` 中包装一个通用的 Lean 推理器，而是建立一个“候选模型约束生成 + Lean 等价性证明 + OSPF 模型执行”的可信闭环。

目标流程如下：

```text
业务规则与可信前提
        ↓
LLM 生成候选形式化规则、候选模型约束和证明目标
        ↓
OSPF 解析、类型检查、权限检查、单位检查和 IR 规范化
        ↓
Lean 证明：K ⊨ (p_f ↔ p_e)
        ↓
证明通过后绑定新的 OSPF 模型和模型快照
        ↓
Lean 验证 IR 与最终模型快照一致
        ↓
求解、结果映射和证明证据保存
```

其中：

- `K` 是来自业务目录、数据域、单位系统和授权上下文的可信前提；
- `p_f` 是经过确认的形式化业务规则；
- `p_e` 是 LLM 提出的候选数学模型约束；
- Lean 验证 `p_f` 与 `p_e` 在 `K` 下的双向等价，而不是信任 LLM 的推理过程；
- 证明成功只表示模型约束符合业务谓词，不表示求解器已经得到最优解。

## 2. 典型验收目标：建议载重量约束

附件图片中的推理作为第一条端到端验收规则。对每个装载位置 `p`，可信前提包括：

```text
LA_p ∈ {0, 1}
0 ≤ z_p
z_p ≤ LW_p
LW_p ≤ MLWMax_p
```

形式化业务规则为：

```text
(LA_p = 1 → z_p = 0)
∧ (LA_p = 0 → z_p ≥ 0)
```

LLM 可以提出候选模型约束：

```text
z_p + MLWMax_p · LA_p ≤ MLWMax_p
```

Lean 必须证明：

```text
K → (
    ((LA_p = 1 → z_p = 0) ∧ (LA_p = 0 → z_p ≥ 0))
    ↔
    (z_p + MLWMax_p · LA_p ≤ MLWMax_p)
)
```

证明必须覆盖：

1. `LA_p = 0` 分支；
2. `LA_p = 1` 分支；
3. `LA_p` 不属于 `{0, 1}` 时的前提拒绝；
4. `z_p` 的下界和上界；
5. `MLW_p^Max`、`LW_p` 和 `z_p` 的单位与定义域；
6. 业务谓词到模型约束、模型约束到业务谓词两个方向；
7. 前提集合 `K` 的可满足性，避免空前提导致的真空证明。

图片中的：

```text
MLWMax_p = sup { MLW_p(ZFW) | ZFW ∈ N+ }
```

不能被当作无来源的 Big-M。首版可以把 `MLWMax_p` 作为带来源的有效上界证书输入：

```text
MaxLoadBound(
    bound = MLWMax_p,
    proves ∀ ZFW ∈ N+, MLW_p(ZFW) ≤ MLWMax_p
)
```

如果业务还要求证明它是最小上界或确实达到最大值，则另行增加有理数/实数、序关系、有限性和上确界存在性的 Lean 定理；这不是首版整数线性/CP 等价性证明的必要条件。

## 3. 可信边界

### 3.1 LLM 的职责

LLM 只生成未信任候选包，不直接修改 OSPF 模型。候选包包含：

- 候选形式化业务谓词 `p_f`；
- 候选模型约束 `p_e`；
- 变量、定义域、单位和关系符号；
- 引用的业务前提 ID；
- 目标模型类型（整数线性或 CP）；
- 证明目标和可选证明草稿；
- 生成过程、上下文和候选版本。

LLM 不得：

- 自行添加未登记的业务前提；
- 将任意 Big-M 当作有效上界；
- 把未知函数静默线性化；
- 直接生成并执行任意 Lean 源码；
- 直接调用仓储写入或正式发布接口；
- 把求解结果反向当作业务规则证明。

### 3.2 OSPF 的职责

OSPF 负责：

- 解析候选 DTO 并拒绝未知字段、整数溢出和非法结构；
- 从可信目录解析字段、变量、单位、定义域和授权；
- 只允许 LLM 引用可信前提，不能让 LLM 重写前提语义；
- 将候选转换为闭集的规范化整数线性/CP IR；
- 构造确定性的 Lean 定理陈述；
- 将验证结果绑定到 IR digest、模型 digest 和规则版本；
- 证明成功后创建全新的 OSPF 模型和变量绑定上下文；
- 验证最终模型快照与 IR 一致后才允许求解。

### 3.3 Lean 的职责

Lean 负责：

- 检查整数域、布尔域、线性表达式和关系的语义；
- 证明 `K ⊨ (p_f ↔ p_e)`；
- 检查前提集合 `K` 可满足；
- 检查规范化 IR 与 OSPF 模型快照的语义保持；
- 对失败返回未解决目标、反例或结构化错误；
- 对成功生成可回放的 proof artifact 和 kernel 版本信息。

Lean 不负责从自然语言判断业务人员的真实意图。自然语言到 `p_f` 的解释必须由受限 DSL、已审核规则模板或人工确认完成。

## 4. 组件和模块结构

### 4.1 `ospf-kotlin-formal-api`

新增独立模块，位于 `ospf-kotlin-core` 之后，不依赖 Lean native runtime。

公共类型至少包括：

```kotlin
@JvmInline
value class RuleId(val value: String)

@JvmInline
value class RuleVersion(val value: String)

enum class VerificationRequirement {
    Required,
    Advisory
}

enum class VerificationScope {
    ConstraintEquivalence,
    ModelBinding
}

data class FormalVerificationPolicy(
    val requirement: VerificationRequirement,
    val scopes: Set<VerificationScope>,
    val timeoutMillis: Long,
    val maxAttempts: Int
)

data class FormalVerificationRequest(
    val ruleId: RuleId,
    val ruleVersion: RuleVersion,
    val premises: CanonicalPremiseSet,
    val businessPredicate: CanonicalPredicate,
    val candidateConstraint: CanonicalConstraintIr,
    val modelSnapshot: ConstraintProgrammingModelSnapshot?,
    val policy: FormalVerificationPolicy
)

data class FormalVerificationReceipt(
    val ruleId: RuleId,
    val ruleVersion: RuleVersion,
    val scopes: Set<VerificationScope>,
    val status: ProofStatus,
    val premiseDigest: String,
    val predicateDigest: String,
    val constraintDigest: String,
    val modelDigest: String?,
    val proofDigest: String?,
    val kernelVersion: String?,
    val schemaVersion: String,
    val diagnostics: List<FormalDiagnostic>
)

interface FormalVerifier {
    fun verify(request: FormalVerificationRequest): Ret<FormalVerificationReceipt>
}
```

实际实现中，`CanonicalPredicate`、`CanonicalPremiseSet` 和 `CanonicalConstraintIr` 必须是闭集类型，不能直接使用 `String`、反射对象或任意 Kotlin lambda 表示公式。

### 4.2 `ospf-kotlin-core-plugin-lean`

新增可选插件，放入现有 `ospf-kotlin-core-plugin` 聚合模块中。

- 提供 Lean 原生验证器的 JNI 适配；
- native 侧使用稳定 C ABI；
- 请求和响应使用版本化、确定性编码；
- 支持超时、取消、内存和递归深度限制；
- 不在 `ospf-kotlin-core` 中加载 Lean library；
- native library 路径和版本必须显式配置；
- 不支持 JNI 的平台可实现同一协议的进程适配器，但不能改变证明语义。

JNI 入口只做证明服务调用，不让 LLM 直接调用 Lean API。Lean 接收的是由 OSPF 规范化后的定理输入和候选证明工件。

### 4.3 `ospf-kotlin-framework` 动态约束编排

在 framework 层提供动态约束执行入口：

```text
UntrustedCandidate
    → Decoder
    → Authorization/Unit/Domain Validator
    → Canonical IR Compiler
    → Lean Verification Attempt
    → Fresh Model Binding
    → Snapshot Verification
    → VerifiedConstraintPipeline
    → Solver
```

约束只有在 `Required` 策略下验证成功，或在 `Advisory` 策略下明确标记为未证明时，才能进入后续流程。验证失败不得静默放宽约束、删除未知表达式或切换到未经证明的近似模型。

## 5. Lean 证明和动态修正流程

### 5.1 首选流程：LLM 生成，Lean 验证

1. 应用提供已授权的业务规则、上下文、变量目录和约束能力目录。
2. LLM 生成一个或多个候选形式化规则和候选模型约束。
3. OSPF 严格解码并规范化候选，检查所有前提是否来自可信目录。
4. OSPF 根据规范 AST 生成 Lean 定理陈述，禁止 LLM 修改定理的前提集合。
5. Lean 尝试证明 `K → (p_f ↔ p_e)` 和 `SAT(K)`。
6. 证明成功后保存 proof artifact、定理摘要和所有输入摘要。
7. OSPF 把候选约束编译到新的 CP/整数线性模型。
8. 生成模型快照，再由 Lean 验证 IR 与快照一致。
9. 只有两层验证通过后才调用求解器。

### 5.2 失败反馈和反例驱动修正

如果 Lean 无法完成证明：

- 返回未解决目标、反例或失败阶段；
- 保留候选 ID、父候选 ID、证明尝试次数和资源消耗；
- 将结构化诊断反馈给 LLM；
- LLM 只能生成新的候选版本，不能修改原候选的历史事实；
- 达到最大尝试次数或预算后，按 `Required`/`Advisory` 策略停止。

这形成一个 CEGAR 风格的闭环，但每轮候选仍必须经过相同的类型、权限、单位和 Lean 验证门禁。

### 5.3 受限模板综合

对于有限模板，可以增加不依赖 LLM 的候选搜索：

```text
候选模板：a · LA_p + b · z_p ≤ c
搜索：a、b、c 的有限精确整数域
验证：Lean 证明模板与业务谓词等价
```

模板综合只作为补充路径，适用于系数、Big-M 或边界参数可在有限域搜索的情况。任意新结构仍使用 LLM 候选加 Lean 证明，不能把有限模板搜索冒充通用自动建模。

## 6. 首版可证明范围

首版只支持精确整数语义：

- 有限整数区间、布尔域、有限离散值域；
- 整数常量、变量和整数线性组合；
- `EQ`、`LE`、`GE`；
- 布尔文字、合取、析取、异或、蕴含和有限表；
- 参数化边界、上下界和有效 Big-M 证书；
- OSPF CP snapshot 与 canonical IR 的确定性映射。

首版不直接声明支持：

- 未知业务函数或任意 DSL；
- 未证明的浮点线性化；
- 任意二次、非线性或实数优化公式；
- 仅由求解器返回的 `Optimal`、`Feasible` 或 IIS 作为 Lean 证明；
- 没有来源和上界证明的 Big-M；
- 未经确认的自然语言业务解释。

如果重量等业务量必须使用连续实数，应优先归一化到精确的最小业务单位。无法归一化时，再增加有理数/实数和物理量语义的 Lean 层，不与首版整数证明混用。

## 7. 证据和身份协议

每次证明和每次动态模型执行必须保存：

- 规则 ID、版本、所有者和来源；
- 前提集合及其 digest；
- 业务谓词和候选约束的 canonical digest；
- IR schema、编译器版本和适配器版本；
- 模型快照 digest、变量/约束稳定 ID 和 provenance；
- Lean kernel/compiler 版本；
- proof artifact digest 和存储引用；
- 验证范围、状态、错误、耗时和资源限制；
- LLM 候选父子关系、尝试次数和反例引用。

现有 `ProofStatus` 只能表示基础三态；新增证据必须区分：

- 约束语义等价证明；
- IR 到 OSPF 模型绑定证明；
- 求解器可行性或最优性声明；
- 不可行性、冲突或切割有效性证明。

不能因为求解器报告 `Optimal` 就把整个动态约束标记为 Lean `Verified`。

## 8. 分阶段实施

### Phase L0：契约和最小形式化核心

- 新增 `ospf-kotlin-formal-api` 模块和 Maven 聚合配置；
- 定义闭集 canonical IR、规则身份、证明请求、策略和收据；
- 定义确定性编码、digest 和 schema 版本；
- 复用 `ConstraintProgrammingExpression`、`ConstraintProgrammingConstraint`、`ConstraintProgrammingModelSnapshot`；
- 增加 `SAT(K)`、前提来源和有效边界证书的数据结构。

### Phase L1：Lean 语义库

- 建立独立 Lean 工程，源文件和证明定理纳入版本控制；
- 定义整数域、有限域、布尔逻辑、整数线性表达式和关系语义；
- 定义 OSPF canonical IR 的 Lean 表示和编码一致性；
- 实现业务谓词与候选线性约束的双向等价证明接口；
- 完成图片中的建议载重量推导；
- 增加证明失败、前提不可满足、边界缺失和单位不一致的反例。

### Phase L2：LLM 候选和反例反馈

- 定义未信任候选 DTO；
- 实现严格解码、未知字段拒绝、整数溢出和集合大小限制；
- 实现可信前提引用检查，禁止 LLM 自行扩大或缩小前提；
- 实现 Lean 证明尝试、超时、取消和反例回传；
- 保存候选版本、父候选和每轮诊断；
- 加入 Required/Advisory 两种运行策略。

### Phase L3：JNI/native 验证插件

- 新增 `ospf-kotlin-core-plugin-lean`；
- 实现稳定 C ABI、JNI 适配、显式 native library 加载和版本检查；
- 实现资源限制、取消、错误映射和 proof artifact digest 校验；
- 为缺少 native runtime 的环境提供明确 `Unavailable`，不得伪造 `Verified`。

### Phase L4：OSPF 模型绑定

- 每轮动态执行创建新的 `ModelBindingContext`；
- 将验证通过的 IR 注册为 `VerifiedConstraintPipeline`；
- 生成 CP snapshot 或精确整数线性模型；
- 验证 IR digest、模型 digest、稳定 ID 和 provenance；
- 将验证证据加入本地和远程求解报告；
- 禁止把历史结果、变量索引或 solver handle 放入可缓存计划。

### Phase L5：扩展和优化

- 支持有限模板的系数综合；
- 支持列生成 Pricing/Master 定义一致性证明；
- 支持 Benders 固定变量映射和切割有效性证明；
- 视业务需求扩展有理数、实数和物理量语义；
- 再评估二次和非线性模型，不为未证明能力发布 capability。

## 9. 测试和验收

### 9.1 Lean 定理测试

- `LA = 0`、`LA = 1` 的正例和反例；
- `LA` 为非二值整数时前提拒绝；
- `z` 位于下界、内部、上界和范围外；
- `LW > MLWMax`、负重量、单位不一致；
- `MLWMax` 缺少有效上界证书；
- `SAT(K)` 成功和前提冲突；
- 业务规则到候选约束、候选约束到业务规则两个方向分别失败时的反例；
- CP AST 求值与 Lean 语义在小整数域上的穷举一致性。

### 9.2 Kotlin 和 native 测试

- 候选 DTO 未知字段、溢出、嵌套深度和数组长度限制；
- 未授权字段、错误单位、过期上下文和未知变量；
- Lean 验证成功、失败、超时、取消、native 缺失和版本不匹配；
- Required 拒绝与 Advisory 降级行为；
- 两个模型绑定同一候选时变量不会串用；
- IR 和最终模型快照的 digest、ID、系数、关系和范围一致；
- proof artifact 被替换或摘要不匹配时拒绝恢复；
- JNI 错误、资源释放和重复执行的幂等性。

### 9.3 求解器集成测试

- 图片对应的最小装载实例；
- 通用候选和修正候选的可行域对照；
- 小规模穷举结果与 OSPF CP/整数线性结果对照；
- 实际 SCIP/Gurobi 后端的可行、不可行、超时、取消和结果证据；
- 验证通过前不调用求解器；
- 求解器最优性状态不覆盖约束语义验证状态。

### 9.4 CI 和发布门禁

- Lean 工程编译和 kernel 验证必须通过；
- 证明工件 schema、digest 和版本回放必须通过；
- Kotlin 模块和 native 插件的契约测试必须通过；
- 运行全量验收：

```text
mvn clean compile test-compile -T 0.75C
mvn test -T 0.75C
```

- 构建日志、测试报告、Lean 编译产物、native 二进制和临时证明文件全部输出到 `%TEMP%` 或外部工件存储，不提交到 Git。

## 10. 风险与处理

| 风险 | 处理方式 |
| --- | --- |
| LLM 正确生成了错误的业务谓词 | `p_f` 必须来自审核模板、受限 DSL 或人工确认；Lean 只证明形式化谓词等价 |
| LLM 通过添加强前提让证明成立 | 前提只能引用可信目录，检查 `SAT(K)` 和前提来源 |
| Big-M 不是真实业务上界 | 要求有效边界证书，禁止任意大常数 |
| Lean 证明耗时不可预测 | 证明预算、超时、缓存和 Required/Advisory 策略 |
| JNI/Lean ABI 不稳定 | 稳定 C ABI、显式版本、可选进程适配器和 native capability 协商 |
| 浮点求解器改变精确语义 | 首版使用精确整数 CP；线性浮点入口必须提供可表示性和容差证据 |
| proof artifact 与模型不匹配 | 绑定规则、IR、模型快照和 proof digest，恢复前重新验证 |
| 在线新公式没有现成证明 | 允许有限次数的 LLM 修正；Required 模式下证明失败即拒绝 |

## 11. 完成标准

第一阶段只有同时满足以下条件，才可声明支持图片同类能力：

- LLM 能生成结构化候选业务谓词和模型约束；
- OSPF 能拒绝未授权、未定义域或单位错误的候选；
- Lean 能证明至少一条图片同形的双向等价定理；
- 前提可满足性和有效上界得到独立检查；
- 证明失败会产生可回传的目标或反例；
- 证明通过后才会注册 OSPF 约束；
- 最终模型快照与已证明 IR 的 digest 和语义一致；
- 证明证据可回放、可审计，并且不能被求解器状态覆盖；
- 实际 CP/整数线性求解器通过正例、负例、边界和失败路径测试。

