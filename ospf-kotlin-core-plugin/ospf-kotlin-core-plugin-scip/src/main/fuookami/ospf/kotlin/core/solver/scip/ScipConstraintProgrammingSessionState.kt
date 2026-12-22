/** SCIP CP session lifecycle and stable artifact registry diagnostics. / SCIP CP session 生命周期与稳定 artifact registry 诊断。 */
package fuookami.ospf.kotlin.core.solver.scip

/**
 * Lifecycle states of the plugin-internal SCIP CP session. /
 * 插件内部 SCIP CP session 的生命周期状态。
 *
 * `Created -> Compiled -> Transformed -> Solving -> Solved | Interrupted -> Closed`.
 * `Compiled` means the CP snapshot has been compiled into a native SCIP problem (including hints);
 * `Transformed` and `Solving` are recorded when SCIP reports a presolving round or node focus
 * during `SCIPsolve` (with an adapter-side fallback when SCIP transforms without emitting a node
 * event). `Solved` marks a terminal result (optimal, infeasible, unbounded or feasible with a
 * terminal reason); `Interrupted` marks limit termination, cancellation or an unknown result that
 * did not prove a terminal state. Errors raised by native calls are returned through `Ret` and do
 * not advance to a terminal state. /
 * `Compiled` 表示 CP snapshot 已编译为原生 SCIP 问题（含 hints）；`Transformed`/`Solving` 在 `SCIPsolve`
 * 期间 SCIP 报告 presolving round 或 node focus 时记录（若 SCIP 未发出 node 事件则 adapter 按阶段补记）。
 * `Solved` 表示终态结果（最优/不可行/无界/带终态原因的可行）；`Interrupted` 表示限值终止、取消或未证明终态
 * 的 Unknown。native 调用错误通过 `Ret` 返回，不进入终态。
 */
enum class ScipConstraintProgrammingSessionState {
    Created,
    Compiled,
    Transformed,
    Solving,
    Solved,
    Interrupted,
    Closed
}

/**
 * Stable artifact registry snapshot for one native transform generation. Public IDs are the CP
 * snapshot IDs and stay stable across rebuilds; native handles are recreated for every generation
 * and are never exposed. /
 * 一个原生 transform generation 的稳定 artifact registry 快照。公共 ID 为 CP snapshot ID，跨 rebuild 保持
 * 稳定；原生句柄每代重建且不对外暴露。
 *
 * @property generation 1-based native compile generation / 从 1 开始的原生编译代数
 * @property variableIds Stable CP variable IDs compiled in this generation / 本代编译的稳定 CP 变量 ID
 * @property constraintIds Stable CP constraint IDs compiled in this generation / 本代编译的稳定 CP 约束 ID
 * @property intervalIds Stable interval IDs compiled in this generation / 本代编译的稳定 interval ID
 * @property activationIds Diagnostic activation IDs / 诊断 activation ID
 * @property artifactIds Auxiliary artifact IDs (never CP member IDs) / 辅助 artifact ID（不冒充 CP 成员 ID）
 * @property artifactOrigins Artifact ID to source CP element ID, when uniquely attributable / artifact 到源 CP 元素的映射（可唯一归属时）
 */
data class ScipConstraintProgrammingArtifactRegistry(
    val generation: Int,
    val variableIds: Set<String>,
    val constraintIds: Set<String>,
    val intervalIds: Set<String>,
    val activationIds: Set<String>,
    val artifactIds: Set<String>,
    val artifactOrigins: Map<String, String?>
)

/**
 * Diagnostics of one SCIP CP session for lifecycle and stable-ID tests. /
 * 单个 SCIP CP session 的生命周期与稳定 ID 诊断信息。
 *
 * @property state Current state / 当前状态
 * @property stateHistory Ordered state transitions / 按顺序记录的状态迁移
 * @property registry Latest artifact registry generation / 最新 artifact registry 代
 * @property registryHistory All registry generations of this session / 本 session 的历代 registry
 * @property nodesFocused Number of NODE_FOCUSED events observed in the current generation (SCIP node count proxy; 0 when solved in presolving) / 当前代观察到的 NODE_FOCUSED 事件数（SCIP 节点数近似；presolve 内求解时为 0）
 * @property nativeModelReuseCount Number of solves that reused the compiled native model (same compile inputs, previous state Solved) / 复用已编译原生模型的求解次数（compile 输入相同且上次状态为 Solved）
 */
data class ScipConstraintProgrammingSessionDiagnostics(
    val state: ScipConstraintProgrammingSessionState,
    val stateHistory: List<ScipConstraintProgrammingSessionState>,
    val registry: ScipConstraintProgrammingArtifactRegistry?,
    val registryHistory: List<ScipConstraintProgrammingArtifactRegistry>,
    val nodesFocused: Int = 0,
    val nativeModelReuseCount: Int = 0
)

/** Diagnostic surface of the plugin-internal SCIP CP session. / 插件内部 SCIP CP session 的诊断接口。 */
interface ScipConstraintProgrammingSessionDiagnosticSource {
    /** Snapshot current diagnostics. / 获取当前诊断快照。 */
    fun diagnostics(): ScipConstraintProgrammingSessionDiagnostics
}
