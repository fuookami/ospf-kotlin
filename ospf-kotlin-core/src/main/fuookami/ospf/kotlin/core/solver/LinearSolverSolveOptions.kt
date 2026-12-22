/** 线性求解器单次调用选项 / Per-call linear solver options */
package fuookami.ospf.kotlin.core.solver

import kotlin.time.Duration
import fuookami.ospf.kotlin.math.algebra.number.Flt64
import fuookami.ospf.kotlin.math.algebra.number.UInt64
import fuookami.ospf.kotlin.core.solver.progress.SolverProgressContext
import fuookami.ospf.kotlin.core.solver.report.BackendConfiguration
import fuookami.ospf.kotlin.core.solver.report.CancellationToken
import fuookami.ospf.kotlin.core.solver.report.SolverCapabilities

/**
 * 单次线性求解的可选控制参数；后端未实现的非空参数必须返回结构化错误。 /
 * Optional controls for one linear solve; backends must return a structured error for non-null options they do not implement.
 *
 * @property timeLimit 单次求解时间上限 / Per-call time limit
 * @property nodeLimit 搜索节点上限 / Search node limit
 * @property solutionLimit 单次求解的解数量上限 / Per-call solution limit
 * @property threadCount 求解线程数 / Solver thread count
 * @property randomSeed 求解随机种子 / Solver random seed
 * @property relativeObjectiveGap 相对目标间隙 / Relative objective gap
 * @property absoluteObjectiveGap 绝对目标间隙 / Absolute objective gap
 * @property deterministic 是否要求确定性执行 / Whether deterministic execution is required
 * @property logEnabled 是否启用求解日志 / Whether solver logging is enabled
 * @property backendConfiguration 单次调用的后端配置 / Per-call backend configuration
 * @property configurationFingerprint 调用方提供的有效配置指纹 / Caller-supplied effective configuration fingerprint
 * @property progressContext 进度上报上下文 / Progress reporting context
 * @property cancellationToken 求解取消令牌 / Solve cancellation token
 */
data class LinearSolverSolveOptions(
    val timeLimit: Duration? = null,
    val nodeLimit: UInt64? = null,
    val solutionLimit: UInt64? = null,
    val threadCount: Int? = null,
    val randomSeed: Long? = null,
    val relativeObjectiveGap: Flt64? = null,
    val absoluteObjectiveGap: Flt64? = null,
    val deterministic: Boolean? = null,
    val logEnabled: Boolean? = null,
    val backendConfiguration: BackendConfiguration? = null,
    val configurationFingerprint: String? = null,
    val progressContext: SolverProgressContext? = null,
    val cancellationToken: CancellationToken? = null
)

/** Returns non-null controls this backend has not implemented. / 返回后端尚未实现的非空控制项。 */
fun LinearSolverSolveOptions.unsupportedOptionNames(
    capabilities: SolverCapabilities,
    backendHandledOptions: Set<String> = emptySet()
): List<String> = buildList {
    if (timeLimit != null && "timeLimit" !in backendHandledOptions) add("timeLimit")
    if (nodeLimit != null && "nodeLimit" !in backendHandledOptions) add("nodeLimit")
    if (solutionLimit != null && "solutionLimit" !in backendHandledOptions) add("solutionLimit")
    if (threadCount != null && "threadCount" !in backendHandledOptions) add("threadCount")
    if (randomSeed != null && "randomSeed" !in backendHandledOptions) add("randomSeed")
    if (relativeObjectiveGap != null && "relativeObjectiveGap" !in backendHandledOptions) add("relativeObjectiveGap")
    if (absoluteObjectiveGap != null && "absoluteObjectiveGap" !in backendHandledOptions) add("absoluteObjectiveGap")
    if (deterministic != null && "deterministic" !in backendHandledOptions) add("deterministic")
    if (logEnabled != null && "logEnabled" !in backendHandledOptions) add("logEnabled")
    if (backendConfiguration != null && "backendConfiguration" !in backendHandledOptions) add("backendConfiguration")
    if (configurationFingerprint != null && "configurationFingerprint" !in backendHandledOptions) add("configurationFingerprint")
    if (cancellationToken != null && !capabilities.interrupt) add("cancellationToken")
}
