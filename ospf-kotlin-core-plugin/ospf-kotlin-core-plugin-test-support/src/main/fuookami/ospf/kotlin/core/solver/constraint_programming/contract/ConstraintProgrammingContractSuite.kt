/**
 * Shared CP backend contract checks. / 共享 CP 后端契约检查。
 */
package fuookami.ospf.kotlin.core.solver.constraint_programming.contract

import kotlin.time.Duration.Companion.ZERO
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.BooleanLiteral
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.Cumulative
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalId
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalVariable
import fuookami.ospf.kotlin.core.model.constraint_programming.NoOverlap
import fuookami.ospf.kotlin.core.model.constraint_programming.ReificationDirection
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingFeature
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSupportLevel
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingInfeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingUnknownOutput
import fuookami.ospf.kotlin.core.solver.report.BackendConfiguration
import fuookami.ospf.kotlin.core.solver.report.BackendParameter
import fuookami.ospf.kotlin.core.solver.report.BackendParameterValue
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolveHandle
import fuookami.ospf.kotlin.core.solver.report.SolutionPresence
import fuookami.ospf.kotlin.core.solver.report.SolverModelType
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.variable.BinVar
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.math.algebra.number.Flt64
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.math.algebra.number.UInt64
import fuookami.ospf.kotlin.utils.functional.Fatal
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Ok

/** Creates a fresh backend for each contract case. / 为每个契约用例创建全新后端。 */
fun interface ConstraintProgrammingBackendProvider {
    fun createSolver(): ConstraintProgrammingSolver
}

/**
 * Declares the part of the shared contract a backend has opted into. / 声明后端选择加入的共享契约部分。
 *
 * SDK and license decisions stay in the plugin test wrapper; this class never probes vendor APIs. /
 * SDK 与 license 决策留在插件测试包装器中，本类不探测厂商 API。
 * @property supportsNodeLimit 是否覆盖节点上限 / Whether node-limit checks are enabled
 * @property expectsNodeLimitTermination 是否断言节点上限实际触发 / Whether actual node-limit termination is asserted
 * @property invalidNodeLimit 应结构化拒绝的超范围节点值 / Out-of-range node limit that must be rejected
 * @property supportsSolutionLimit 是否覆盖解数量上限 / Whether solution-limit checks are enabled
 * @property invalidSolutionLimit 应结构化拒绝的超范围解数量值 / Out-of-range solution limit that must be rejected
 * @property supportsLogEnabled 是否覆盖单次求解日志开关 / Whether per-call log-enabled checks are enabled
 * @property supportsPerCallTimeConfiguration 是否断言时间上限的单次配置审计 / Whether per-call time-limit audit is enabled
 * @property supportsGapRejection 是否断言未验证的 gap 选项被结构化拒绝 / Whether unverified gap options are structurally rejected
 * @property supportsConfigurationRejection 是否断言未验证的 backend 配置与指纹被结构化拒绝 / Whether unverified backend configuration and fingerprints are structurally rejected
 * @property supportsFeatureFixtures 是否按 descriptor 声明运行共享 feature fixture / Whether descriptor-declared shared feature fixtures are run
 */
data class ConstraintProgrammingContractProfile(
    val requiredFeatures: Set<ConstraintProgrammingFeature> = setOf(
        ConstraintProgrammingFeature.BooleanLogic,
        ConstraintProgrammingFeature.Interval
    ),
    val supportsLimitTermination: Boolean = true,
    val supportsThreadCount: Boolean = false,
    val supportsNodeLimit: Boolean = false,
    val expectsNodeLimitTermination: Boolean = false,
    val invalidNodeLimit: UInt64? = null,
    val supportsSolutionLimit: Boolean = false,
    val invalidSolutionLimit: UInt64? = null,
    val supportsLogEnabled: Boolean = false,
    val supportsPerCallTimeConfiguration: Boolean = false,
    val supportsGapRejection: Boolean = false,
    val supportsConfigurationRejection: Boolean = false,
    val expectsInterruptCapability: Boolean = true,
    val supportsPreCancellation: Boolean = true,
    val supportsOptionalIntervals: Boolean = true,
    val supportsFeatureFixtures: Boolean = false,
    /**
     * Whether strict proof/terminal-state assertions for feasible/infeasible/limit cases are enabled. /
     * 是否启用 feasible/infeasible/limit 场景的严格 proof/终态断言。
     *
     * Default is enabled; keep it disabled only when a provider's semantics cannot satisfy the stricter contract. /
     * 默认启用，仅在某 provider 语义无法满足更严格契约时才关闭。
     */
    val strictTerminalProofChecks: Boolean = true
)

/** Reusable assertions for fake, native and MIP-backed CP providers. / 可复用于 fake、native 与 MIP-backed CP provider 的断言。 */
object ConstraintProgrammingContractSuite {
    /** Runs the shared terminal, capability, interval and lifecycle checks. / 执行共享终态、能力、interval 与生命周期检查。 */
    suspend fun verify(
        provider: ConstraintProgrammingBackendProvider,
        profile: ConstraintProgrammingContractProfile = ConstraintProgrammingContractProfile()
    ) {
        verifyDescriptor(provider.createSolver(), profile)
        verifyFeasible(provider, profile)
        verifyInfeasible(provider, profile)
        if (profile.supportsLimitTermination) {
            verifyLimitTermination(provider, profile)
        }
        if (profile.supportsThreadCount) {
            verifyThreadCount(provider)
        }
        if (profile.supportsNodeLimit) {
            verifyNodeLimit(provider, profile)
        }
        if (profile.supportsSolutionLimit) {
            verifySolutionLimit(provider, profile.invalidSolutionLimit)
        }
        if (profile.supportsLogEnabled) {
            verifyLogEnabled(provider)
        }
        if (profile.supportsGapRejection) {
            verifyGapRejection(provider)
        }
        if (profile.supportsConfigurationRejection) {
            verifyConfigurationRejection(provider)
        }
        if (profile.supportsPreCancellation) {
            verifyPreCancellation(provider)
        }
        if (profile.supportsOptionalIntervals) {
            verifyOptionalInterval(provider)
        }
        if (profile.supportsFeatureFixtures) {
            verifyFeatureFixtures(provider, profile)
        }
        verifySessionClose(provider)
    }

    private fun verifyDescriptor(
        solver: ConstraintProgrammingSolver,
        profile: ConstraintProgrammingContractProfile
    ) {
        check(SolverModelType.CP in solver.descriptor.capabilities.modelTypes) {
            "CP contract provider must declare SolverModelType.CP"
        }
        for (feature in profile.requiredFeatures) {
            check(solver.descriptor.capabilities.constraintProgrammingFeatures[feature] != null) {
                "CP contract provider must declare feature $feature"
            }
            check(solver.descriptor.capabilities.constraintProgrammingFeatures[feature] != ConstraintProgrammingSupportLevel.Unsupported) {
                "CP contract provider must not mark required feature $feature as Unsupported"
            }
        }
        if (profile.expectsInterruptCapability) {
            check(solver.descriptor.capabilities.interrupt) {
                "CP contract profile expects interrupt capability but the descriptor does not declare it"
            }
        }
        if (profile.supportsOptionalIntervals) {
            check(
                solver.descriptor.capabilities.constraintProgrammingFeatures[
                    ConstraintProgrammingFeature.OptionalInterval
                ] != null &&
                    solver.descriptor.capabilities.constraintProgrammingFeatures[
                        ConstraintProgrammingFeature.OptionalInterval
                    ] != ConstraintProgrammingSupportLevel.Unsupported
            ) {
                "CP contract provider declares optional interval checks but not OptionalInterval capability"
            }
        }
    }

    private suspend fun verifyFeasible(
        provider: ConstraintProgrammingBackendProvider,
        profile: ConstraintProgrammingContractProfile
    ) {
        val model = ConstraintProgrammingModel("shared-cp-contract-feasible", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 2).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one)))
            model.minimize(expression)

            val output = solve(provider, model)
            val feasible = checkType<ConstraintProgrammingFeasibleOutput>(output, "feasible")
            check(feasible.solution.value(variable).value == Int64.one) {
                "shared CP feasible fixture returned an unexpected incumbent"
            }
            check(feasible.exactObjective == Int64.one) {
                "shared CP feasible fixture returned an unexpected objective"
            }
            if (profile.strictTerminalProofChecks) {
                // Strict terminal-state and proof assertions for feasible optimal case. /
                // feasible 最优场景的严格终态与 proof 断言。
                check(feasible.status == SolverStatus.Optimal) {
                    "feasible output must report SolverStatus.Optimal, got ${feasible.status}"
                }
                check(feasible.proofStatus == ProofStatus.Claimed || feasible.proofStatus == ProofStatus.Verified) {
                    "feasible output proof must be Claimed or Verified (not None), got ${feasible.proofStatus}"
                }
                val report = feasible.report
                check(report != null) {
                    "feasible fixture must preserve its solve report"
                }
                check(report.problemStatus == ProblemStatus.Feasible) {
                    "feasible report must have ProblemStatus.Feasible, got ${report.problemStatus}"
                }
                check(report.solutionPresence == SolutionPresence.Optimal) {
                    "feasible report must have SolutionPresence.Optimal, got ${report.solutionPresence}"
                }
                check(report.terminationReason == TerminationReason.Completed) {
                    "feasible report must have TerminationReason.Completed, got ${report.terminationReason}"
                }
                check(report.proof.status == ProofStatus.Claimed || report.proof.status == ProofStatus.Verified) {
                    "feasible report proof must be Claimed or Verified (not None), got ${report.proof.status}"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyInfeasible(
        provider: ConstraintProgrammingBackendProvider,
        profile: ConstraintProgrammingContractProfile
    ) {
        val model = ConstraintProgrammingModel("shared-cp-contract-infeasible")
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.singleton(Int64.zero))
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.equal(expression, Int64.one)))

            val infeasible = checkType<ConstraintProgrammingInfeasibleOutput>(solve(provider, model), "infeasible")
            if (profile.strictTerminalProofChecks) {
                // Strict terminal-state and proof assertions for infeasible case. /
                // infeasible 场景的严格终态与 proof 断言。
                // Native/fake providers prove infeasibility (Verified); MIP-backed CP currently maps
                // the linear solver's infeasible status to a Claimed proof, so accept both strengths. /
                // 原生/fake provider 证明不可行（Verified）；MIP-backed CP 目前将线性求解器的不可行状态映射为
                // Claimed proof，因此两种强度都接受。
                check(infeasible.proofStatus == ProofStatus.Claimed || infeasible.proofStatus == ProofStatus.Verified) {
                    "infeasible output proof must be Claimed or Verified, got ${infeasible.proofStatus}"
                }
                val report = infeasible.report
                // MIP-backed CP currently returns a reportless InfeasibleOutput when the linear backend
                // reports Failed(ORModelInfeasible); validate every field whenever a report is present. /
                // 线性后端返回 Failed(ORModelInfeasible) 时，MIP-backed CP 目前给出不带 report 的
                // InfeasibleOutput；只要 report 存在就逐字段校验。
                if (report != null) {
                    check(report.problemStatus == ProblemStatus.Infeasible) {
                        "infeasible report must have ProblemStatus.Infeasible, got ${report.problemStatus}"
                    }
                    check(report.solutionPresence == SolutionPresence.None) {
                        "infeasible report must have SolutionPresence.None, got ${report.solutionPresence}"
                    }
                    check(report.terminationReason == TerminationReason.Completed) {
                        "infeasible report must have TerminationReason.Completed, got ${report.terminationReason}"
                    }
                    check(report.proof.status == infeasible.proofStatus) {
                        "infeasible report proof must match output proof (${infeasible.proofStatus}), got ${report.proof.status}"
                    }
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyThreadCount(provider: ConstraintProgrammingBackendProvider) {
        val model = ConstraintProgrammingModel("shared-cp-contract-thread-count", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 2).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one)))
            model.minimize(expression)

            val feasible = checkType<ConstraintProgrammingFeasibleOutput>(
                solve(provider, model, ConstraintProgrammingSolveOptions(threadCount = 1)),
                "thread count"
            )
            check(feasible.report?.provenance?.threadCount == 1) {
                "thread count per-call option must be recorded in solve provenance"
            }
            check(feasible.report?.provenance?.effectiveParameters?.get("threadNum") == "1") {
                "thread count per-call option must update the effective solver configuration"
            }
            check(feasible.report?.provenance?.effectiveParameters?.get("threadCount") == "1") {
                "thread count per-call option must be recorded separately from the base configuration"
            }
            check(feasible.report?.provenance?.configuration?.parameters?.any { it.name == "perCall.threadCount" } == true) {
                "per-call thread count must be included in the effective configuration snapshot"
            }
            check(feasible.report?.fingerprints?.configuration == feasible.report?.provenance?.configuration?.fingerprint()) {
                "configuration fingerprint must include the per-call thread count"
            }

            val invalid = provider.createSolver().solve(
                model,
                ConstraintProgrammingSolveOptions(threadCount = -1)
            )
            check(invalid is Failed) {
                "negative thread count must return a structured failure"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyNodeLimit(provider: ConstraintProgrammingBackendProvider, profile: ConstraintProgrammingContractProfile) {
        val model = ConstraintProgrammingModel("shared-cp-contract-node-limit", ObjectCategory.Maximum)
        try {
            val variables = (0 until 96).map { index ->
                IntVar("x$index").also { variable ->
                    model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
                }
            }
            val objectiveTerms = variables.mapIndexed { index, variable ->
                ConstraintProgrammingExpression.Term(variable, Int64(((index * 37) % 97 + 1).toLong()))
            }
            val weightTerms = variables.mapIndexed { index, variable ->
                ConstraintProgrammingExpression.Term(variable, Int64(((index * 53) % 89 + 10).toLong()))
            }
            val totalWeight = weightTerms.sumOf { it.coefficient.toLong() }
            val objective = unwrap(ConstraintProgrammingExpression.linear(objectiveTerms))
            val weight = unwrap(ConstraintProgrammingExpression.linear(weightTerms))
            model.addConstraint(
                unwrap(ConstraintProgrammingConstraint.lessOrEqual(weight, Int64(totalWeight / 2)))
            )
            model.maximize(objective)

            val output = solve(
                provider,
                model,
                ConstraintProgrammingSolveOptions(
                    threadCount = if (profile.supportsThreadCount) 1 else null,
                    nodeLimit = UInt64.one
                )
            )
            check(output !is ConstraintProgrammingInfeasibleOutput) {
                "feasible node-limit fixture must not be reported as infeasible"
            }
            val report = output.report ?: error("node-limit fixture must preserve its solve report")
            // Node-limit termination must not carry a proof. / 节点上限终止不得携带证明。
            check(report.proof.status == ProofStatus.None) {
                "node-limit report must have ProofStatus.None, got ${report.proof.status}"
            }
            // Presence semantics for node-limit. / 节点上限的 presence 语义。
            when (output) {
                is ConstraintProgrammingFeasibleOutput -> {
                    check(output.status == SolverStatus.Feasible) {
                        "node-limit feasible output must have SolverStatus.Feasible, got ${output.status}"
                    }
                    check(output.proofStatus == ProofStatus.None) {
                        "node-limit feasible proof must be None, got ${output.proofStatus}"
                    }
                    check(report.problemStatus == ProblemStatus.Feasible) {
                        "node-limit feasible report must have ProblemStatus.Feasible, got ${report.problemStatus}"
                    }
                    check(report.solutionPresence == SolutionPresence.Incumbent) {
                        "node-limit feasible report must have SolutionPresence.Incumbent, got ${report.solutionPresence}"
                    }
                }
                is ConstraintProgrammingUnknownOutput -> {
                    check(report.problemStatus == ProblemStatus.Unknown) {
                        "node-limit unknown report must have ProblemStatus.Unknown, got ${report.problemStatus}"
                    }
                    check(report.solutionPresence == SolutionPresence.None) {
                        "node-limit unknown report must have SolutionPresence.None, got ${report.solutionPresence}"
                    }
                }
                else -> error("node-limit fixture returned unexpected type ${output::class.simpleName}")
            }
            check(report.provenance?.effectiveParameters?.get("nodeLimit") == "1") {
                "per-call node limit must be recorded in solve provenance"
            }
            check(report.provenance?.configuration?.parameters?.any { it.name == "perCall.nodeLimit" } == true) {
                "per-call node limit must be included in the effective configuration snapshot"
            }
            check(report.fingerprints?.configuration == report.provenance?.configuration?.fingerprint()) {
                "configuration fingerprint must include the per-call node limit"
            }

            if (profile.expectsNodeLimitTermination) {
                check(report.terminationReason == TerminationReason.NodeLimit) {
                    "nodeLimit must map the native stop to NodeLimit, got ${report.terminationReason}"
                }
            }

            if (profile.invalidNodeLimit != null) {
                val invalid = provider.createSolver().solve(
                    model,
                    ConstraintProgrammingSolveOptions(nodeLimit = profile.invalidNodeLimit)
                )
                check(invalid is Failed) {
                    "backend-unrepresentable node limit must return a structured failure"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifySolutionLimit(provider: ConstraintProgrammingBackendProvider, invalidSolutionLimit: UInt64?) {
        val model = ConstraintProgrammingModel("shared-cp-contract-solution-limit", ObjectCategory.Minimum)
        try {
            val x = IntVar("x")
            val y = IntVar("y")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            model.registerVariable(y, IntegerDomain.interval(0, 1).value!!)
            val xExpression = ConstraintProgrammingExpression.Variable(x)
            val yExpression = ConstraintProgrammingExpression.Variable(y)
            val sum = unwrap(ConstraintProgrammingExpression.sum(listOf(xExpression, yExpression)))
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.greaterOrEqual(sum, Int64.one)))
            model.minimize(sum)

            val output = solve(provider, model, ConstraintProgrammingSolveOptions(solutionLimit = UInt64.one))
            check(output is ConstraintProgrammingFeasibleOutput) {
                "solution-limit fixture must return its incumbent as feasible, got ${output::class.simpleName}"
            }
            val report = output.report ?: error("solution-limit fixture must preserve its solve report")
            check(report.terminationReason == TerminationReason.SolutionLimit) {
                "solutionLimit=1 must map the native stop to SolutionLimit, got ${report.terminationReason}"
            }
            check(report.proof.status == ProofStatus.None) {
                "solution-limit incumbent must not be reported with a verified proof, got ${report.proof.status}"
            }
            check(output.status == SolverStatus.Feasible) {
                "solution-limit feasible output must have SolverStatus.Feasible, got ${output.status}"
            }
            check(output.proofStatus == ProofStatus.None) {
                "solution-limit feasible proof must be None, got ${output.proofStatus}"
            }
            check(report.problemStatus == ProblemStatus.Feasible) {
                "solution-limit feasible report must have ProblemStatus.Feasible, got ${report.problemStatus}"
            }
            check(report.solutionPresence == SolutionPresence.Incumbent) {
                "solution-limit feasible report must have SolutionPresence.Incumbent, got ${report.solutionPresence}"
            }
            check(report.provenance?.effectiveParameters?.get("solutionLimit") == "1") {
                "per-call solution limit must be recorded in solve provenance"
            }
            check(report.provenance?.configuration?.parameters?.any { it.name == "perCall.solutionLimit" } == true) {
                "per-call solution limit must be included in the effective configuration snapshot"
            }
            check(report.fingerprints?.configuration == report.provenance?.configuration?.fingerprint()) {
                "configuration fingerprint must include the per-call solution limit"
            }

            if (invalidSolutionLimit != null) {
                val invalid = provider.createSolver().solve(
                    model,
                    ConstraintProgrammingSolveOptions(solutionLimit = invalidSolutionLimit)
                )
                check(invalid is Failed) {
                    "backend-unrepresentable solution limit must return a structured failure"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyLogEnabled(provider: ConstraintProgrammingBackendProvider) {
        val model = ConstraintProgrammingModel("shared-cp-contract-log-enabled", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 2).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one)))
            model.minimize(expression)

            val output = solve(provider, model, ConstraintProgrammingSolveOptions(logEnabled = true))
            check(output !is ConstraintProgrammingInfeasibleOutput) {
                "feasible log-enabled fixture must not be reported as infeasible"
            }
            val report = output.report ?: error("log-enabled fixture must preserve its solve report")
            check(report.provenance?.effectiveParameters?.get("logEnabled") == "true") {
                "per-call log-enabled option must be recorded in solve provenance"
            }
            check(report.provenance?.configuration?.parameters?.any { it.name == "perCall.logEnabled" } == true) {
                "per-call log-enabled option must be included in the effective configuration snapshot"
            }
            check(report.fingerprints?.configuration == report.provenance?.configuration?.fingerprint()) {
                "configuration fingerprint must include the per-call log-enabled option"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyGapRejection(provider: ConstraintProgrammingBackendProvider) {
        val model = ConstraintProgrammingModel("shared-cp-contract-gap-rejection", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one)))
            model.minimize(expression)

            val result = provider.createSolver().solve(
                model,
                ConstraintProgrammingSolveOptions(
                    relativeObjectiveGap = Flt64(0.01),
                    absoluteObjectiveGap = Flt64(0.5)
                )
            )
            val failure = result as? Failed<*, *, *> ?: error(
                "unverified per-call gap controls must return a structured failure"
            )
            check(failure.error.message.contains("relativeObjectiveGap")) {
                "gap rejection must identify relativeObjectiveGap"
            }
            check(failure.error.message.contains("absoluteObjectiveGap")) {
                "gap rejection must identify absoluteObjectiveGap"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyConfigurationRejection(provider: ConstraintProgrammingBackendProvider) {
        val model = ConstraintProgrammingModel("shared-cp-contract-configuration-rejection", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one)))
            model.minimize(expression)

            val configuration = object : BackendConfiguration {
                override val type: String = "shared-test"

                override fun parameters(): List<BackendParameter> {
                    return listOf(
                        BackendParameter(
                            name = "fixture",
                            value = BackendParameterValue.Text("value")
                        )
                    )
                }
            }
            val result = provider.createSolver().solve(
                model,
                ConstraintProgrammingSolveOptions(
                    backendConfiguration = configuration,
                    configurationFingerprint = "shared-test-fingerprint"
                )
            )
            val failure = result as? Failed<*, *, *> ?: error(
                "unverified backend configuration controls must return a structured failure"
            )
            check(failure.error.message.contains("backendConfiguration")) {
                "configuration rejection must identify backendConfiguration"
            }
            check(failure.error.message.contains("configurationFingerprint")) {
                "configuration rejection must identify configurationFingerprint"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyLimitTermination(
        provider: ConstraintProgrammingBackendProvider,
        profile: ConstraintProgrammingContractProfile
    ) {
        val model = ConstraintProgrammingModel("shared-cp-contract-limit", ObjectCategory.Maximum)
        try {
            val variables = (0 until 96).map { index ->
                IntVar("x$index").also { variable ->
                    model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
                }
            }
            val objectiveTerms = variables.mapIndexed { index, variable ->
                ConstraintProgrammingExpression.Term(variable, Int64(((index * 37) % 97 + 1).toLong()))
            }
            val weightTerms = variables.mapIndexed { index, variable ->
                ConstraintProgrammingExpression.Term(variable, Int64(((index * 53) % 89 + 10).toLong()))
            }
            val totalWeight = weightTerms.sumOf { it.coefficient.toLong() }
            val objective = unwrap(ConstraintProgrammingExpression.linear(objectiveTerms))
            val weight = unwrap(ConstraintProgrammingExpression.linear(weightTerms))
            model.addConstraint(
                unwrap(ConstraintProgrammingConstraint.lessOrEqual(weight, Int64(totalWeight / 2)))
            )
            model.maximize(objective)

            val output = solve(provider, model, ConstraintProgrammingSolveOptions(timeLimit = ZERO))
            val report = output.report ?: error("time-limit fixture must preserve its solve report")
            val terminationReason = when (output) {
                is ConstraintProgrammingUnknownOutput -> output.terminationReason
                is ConstraintProgrammingFeasibleOutput -> report.terminationReason
                else -> error("shared CP limit fixture returned ${output::class.simpleName}")
            }
            check(terminationReason == TerminationReason.TimeLimit) {
                "a zero time limit must be reported as TimeLimit, got $terminationReason"
            }
            if (profile.strictTerminalProofChecks) {
                // Time-limit termination must not carry a proof and must keep presence semantics. /
                // 超时终止不得携带 proof，且必须保留 solution presence 语义。
                check(report.proof.status == ProofStatus.None) {
                    "time-limit report must have ProofStatus.None, got ${report.proof.status}"
                }
                when (output) {
                    is ConstraintProgrammingFeasibleOutput -> {
                        check(output.status == SolverStatus.Feasible) {
                            "time-limit feasible output must have SolverStatus.Feasible, got ${output.status}"
                        }
                        check(output.proofStatus == ProofStatus.None) {
                            "time-limit feasible proof must be None, got ${output.proofStatus}"
                        }
                        check(report.problemStatus == ProblemStatus.Feasible) {
                            "time-limit feasible report must have ProblemStatus.Feasible, got ${report.problemStatus}"
                        }
                        check(report.solutionPresence == SolutionPresence.Incumbent) {
                            "time-limit feasible report must have SolutionPresence.Incumbent, got ${report.solutionPresence}"
                        }
                    }
                    is ConstraintProgrammingUnknownOutput -> {
                        check(report.problemStatus == ProblemStatus.Unknown) {
                            "time-limit unknown report must have ProblemStatus.Unknown, got ${report.problemStatus}"
                        }
                        check(report.solutionPresence == SolutionPresence.None) {
                            "time-limit unknown report must have SolutionPresence.None, got ${report.solutionPresence}"
                        }
                    }
                    else -> error("shared CP limit fixture returned ${output::class.simpleName}")
                }
            }
            if (profile.supportsPerCallTimeConfiguration) {
                check(report.provenance?.effectiveParameters?.get("timeLimit") == ZERO.toString()) {
                    "time limit per-call option must be recorded separately from the base configuration"
                }
                check(report.provenance?.configuration?.parameters?.any { it.name == "perCall.timeLimit" } == true) {
                    "per-call time limit must be included in the effective configuration snapshot"
                }
                check(report.fingerprints?.configuration == report.provenance?.configuration?.fingerprint()) {
                    "configuration fingerprint must include the per-call time limit"
                }
            }
        } finally {
            model.close()
        }
    }

    /** Checks an already-cancelled request; live native interruption needs provider-specific coverage. /
     * 检查调用前已取消的请求；运行中 native interrupt 需由 provider 集成测试覆盖。
     */
    private suspend fun verifyPreCancellation(provider: ConstraintProgrammingBackendProvider) {
        val model = ConstraintProgrammingModel("shared-cp-contract-cancel")
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
            val handle = SolveHandle.create()
            check(handle.cancel(reason = "shared contract pre-cancel").ok)
            val output = checkType<ConstraintProgrammingUnknownOutput>(
                solve(provider, model, ConstraintProgrammingSolveOptions(cancellationToken = handle.token)),
                "cancellation"
            )
            check(output.terminationReason == TerminationReason.Cancelled) {
                "pre-cancelled CP solve must report Cancelled"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyOptionalInterval(provider: ConstraintProgrammingBackendProvider) {
        val model = ConstraintProgrammingModel("shared-cp-contract-optional-interval")
        try {
            val start = IntVar("start")
            val end = IntVar("end")
            model.registerVariable(start, IntegerDomain.interval(0, 2).value!!)
            model.registerVariable(end, IntegerDomain.interval(0, 3).value!!)
            val interval = unwrap(
                IntervalVariable.fixed(
                    id = IntervalId("optional"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = Int64.one,
                    end = ConstraintProgrammingExpression.Variable(end),
                    presence = BooleanLiteral.False
                )
            )
            model.registerInterval(interval)

            val output = checkType<ConstraintProgrammingFeasibleOutput>(solve(provider, model), "optional interval")
            val value = output.solution.interval(IntervalId("optional"))
            check(value.ok && value.value?.present == false) {
                "optional interval fixture must preserve absence in the CP solution"
            }
        } finally {
            model.close()
        }
    }

    /**
     * Runs small feature fixtures for every CP feature the provider descriptor declares as supported
     * (non-null and not Unsupported). Cumulative is only exercised when the provider explicitly
     * declares it (e.g. SCIP native or a MIP-backed lowerer with allowCumulative=true). /
     * 对 provider descriptor 声明为支持（非 null 且非 Unsupported）的每个 CP feature 运行小型 fixture。
     * 只有显式声明 Cumulative 的 provider（如 SCIP native 或 allowCumulative=true 的 MIP-backed lowerer）才运行 Cumulative。
     */
    private suspend fun verifyFeatureFixtures(
        provider: ConstraintProgrammingBackendProvider,
        profile: ConstraintProgrammingContractProfile
    ) {
        val features = provider.createSolver().descriptor.capabilities.constraintProgrammingFeatures
        fun declared(feature: ConstraintProgrammingFeature): Boolean {
            val level = features[feature]
            return level != null && level != ConstraintProgrammingSupportLevel.Unsupported
        }
        val strict = profile.strictTerminalProofChecks
        if (declared(ConstraintProgrammingFeature.BooleanLogic)) {
            verifyBooleanFeature(provider, strict)
        }
        if (declared(ConstraintProgrammingFeature.Reification)) {
            verifyReificationFeature(provider, strict)
        }
        if (declared(ConstraintProgrammingFeature.SparseDomain)) {
            verifySparseDomainFeature(provider, strict)
        }
        if (declared(ConstraintProgrammingFeature.AllDifferent)) {
            verifyAllDifferentFeature(provider, strict)
        }
        if (declared(ConstraintProgrammingFeature.Element)) {
            verifyElementFeature(provider, strict)
        }
        if (declared(ConstraintProgrammingFeature.Table)) {
            verifyTableFeature(provider, strict)
        }
        if (declared(ConstraintProgrammingFeature.Interval) && declared(ConstraintProgrammingFeature.NoOverlap)) {
            verifyNoOverlapFeature(provider, strict)
        }
        if (declared(ConstraintProgrammingFeature.Cumulative)) {
            verifyCumulativeFeature(provider, strict)
        }
    }

    private fun checkFeasibleFixture(
        output: ConstraintProgrammingSolverOutput,
        label: String,
        objective: Int64,
        strict: Boolean
    ): ConstraintProgrammingFeasibleOutput {
        val feasible = checkType<ConstraintProgrammingFeasibleOutput>(output, label)
        check(feasible.exactObjective == objective) {
            "$label fixture expected objective $objective, got ${feasible.exactObjective}"
        }
        if (strict) {
            check(feasible.status == SolverStatus.Optimal) {
                "$label fixture must report SolverStatus.Optimal, got ${feasible.status}"
            }
            check(feasible.proofStatus == ProofStatus.Claimed || feasible.proofStatus == ProofStatus.Verified) {
                "$label fixture proof must be Claimed or Verified (not None), got ${feasible.proofStatus}"
            }
            val report = feasible.report
            check(report != null) { "$label fixture must preserve its solve report" }
            check(report.problemStatus == ProblemStatus.Feasible) {
                "$label report must have ProblemStatus.Feasible, got ${report.problemStatus}"
            }
            check(report.solutionPresence == SolutionPresence.Optimal) {
                "$label report must have SolutionPresence.Optimal, got ${report.solutionPresence}"
            }
            check(report.terminationReason == TerminationReason.Completed) {
                "$label report must have TerminationReason.Completed, got ${report.terminationReason}"
            }
            check(report.proof.status == ProofStatus.Claimed || report.proof.status == ProofStatus.Verified) {
                "$label report proof must be Claimed or Verified (not None), got ${report.proof.status}"
            }
        }
        return feasible
    }

    private fun checkInfeasibleFixture(
        output: ConstraintProgrammingSolverOutput,
        label: String,
        strict: Boolean
    ) {
        val infeasible = checkType<ConstraintProgrammingInfeasibleOutput>(output, label)
        if (strict) {
            check(infeasible.proofStatus == ProofStatus.Claimed || infeasible.proofStatus == ProofStatus.Verified) {
                "$label fixture proof must be Claimed or Verified (not None), got ${infeasible.proofStatus}"
            }
            val report = infeasible.report
            if (report != null) {
                check(report.problemStatus == ProblemStatus.Infeasible) {
                    "$label report must have ProblemStatus.Infeasible, got ${report.problemStatus}"
                }
                check(report.solutionPresence == SolutionPresence.None) {
                    "$label report must have SolutionPresence.None, got ${report.solutionPresence}"
                }
                check(report.terminationReason == TerminationReason.Completed) {
                    "$label report must have TerminationReason.Completed, got ${report.terminationReason}"
                }
            }
        }
    }

    private fun solutionValue(
        output: ConstraintProgrammingFeasibleOutput,
        variable: fuookami.ospf.kotlin.core.variable.AbstractVariableItem<*, *>,
        label: String
    ): Int64 {
        val value = output.solution.value(variable)
        check(value.ok) { "$label fixture did not return a value for ${variable.identifier}" }
        return value.value!!
    }

    private suspend fun verifyBooleanFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-boolean", ObjectCategory.Minimum)
        try {
            val flag = BinVar("b")
            model.registerVariable(flag, IntegerDomain.boolean)
            val expression = ConstraintProgrammingExpression.Variable(flag)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.equal(expression, Int64.one)))
            model.minimize(expression)
            val output = checkFeasibleFixture(solve(provider, model), "boolean", Int64.one, strict)
            check(solutionValue(output, flag, "boolean") == Int64.one) {
                "boolean fixture must set b=1"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyReificationFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-reification", ObjectCategory.Minimum)
        try {
            val flag = BinVar("flag")
            val x = IntVar("x")
            model.registerVariable(flag, IntegerDomain.boolean)
            model.registerVariable(x, IntegerDomain.interval(0, 3).value!!)
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.equal(
                        ConstraintProgrammingExpression.Variable(flag),
                        Int64.one
                    )
                )
            )
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.reified(
                        BooleanLiteral(flag),
                        unwrap(
                            ConstraintProgrammingConstraint.greaterOrEqual(
                                ConstraintProgrammingExpression.Variable(x),
                                Int64(2L)
                            )
                        ),
                        ReificationDirection.Implies
                    )
                )
            )
            model.minimize(ConstraintProgrammingExpression.Variable(x))
            val output = checkFeasibleFixture(solve(provider, model), "reification", Int64(2L), strict)
            check(solutionValue(output, x, "reification") == Int64(2L)) {
                "reification fixture must set x=2 with flag=1"
            }
            check(solutionValue(output, flag, "reification") == Int64.one) {
                "reification fixture must set flag=1"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifySparseDomainFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-sparse-domain", ObjectCategory.Minimum)
        try {
            val x = IntVar("x")
            model.registerVariable(
                x,
                IntegerDomain.sparse(listOf(Int64(1L), Int64(4L), Int64(7L))).value!!
            )
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.greaterOrEqual(
                        ConstraintProgrammingExpression.Variable(x),
                        Int64(4L)
                    )
                )
            )
            model.minimize(ConstraintProgrammingExpression.Variable(x))
            val output = checkFeasibleFixture(solve(provider, model), "sparse-domain", Int64(4L), strict)
            check(solutionValue(output, x, "sparse-domain") == Int64(4L)) {
                "sparse-domain fixture must select the sparse value 4"
            }
        } finally {
            model.close()
        }

        val infeasibleModel = ConstraintProgrammingModel("shared-cp-contract-sparse-domain-infeasible", ObjectCategory.Minimum)
        try {
            val x = IntVar("x")
            infeasibleModel.registerVariable(
                x,
                IntegerDomain.sparse(listOf(Int64(1L), Int64(4L), Int64(7L))).value!!
            )
            infeasibleModel.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.equal(
                        ConstraintProgrammingExpression.Variable(x),
                        Int64(5L)
                    )
                )
            )
            checkInfeasibleFixture(
                solve(provider, infeasibleModel),
                "sparse-domain-infeasible",
                strict
            )
        } finally {
            infeasibleModel.close()
        }
    }

    private suspend fun verifyAllDifferentFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-all-different", ObjectCategory.Minimum)
        try {
            val variables = (0..2).map { index ->
                IntVar("x$index").also { variable ->
                    model.registerVariable(variable, IntegerDomain.interval(0, 2).value!!)
                }
            }
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.allDifferent(
                        variables.map { ConstraintProgrammingExpression.Variable(it) }
                    )
                )
            )
            model.minimize(
                unwrap(
                    ConstraintProgrammingExpression.linear(
                        variables.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                    )
                )
            )
            val output = checkFeasibleFixture(solve(provider, model), "all-different", Int64(3L), strict)
            val values = variables.map { solutionValue(output, it, "all-different").toLong() }
            check(values.toSet().size == 3) {
                "all-different fixture must assign distinct values, got $values"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyElementFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-element", ObjectCategory.Minimum)
        try {
            val index = IntVar("index")
            val target = IntVar("target")
            model.registerVariable(index, IntegerDomain.interval(0, 2).value!!)
            model.registerVariable(target, IntegerDomain.interval(0, 10).value!!)
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.greaterOrEqual(
                        ConstraintProgrammingExpression.Variable(index),
                        Int64.one
                    )
                )
            )
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.element(
                        ConstraintProgrammingExpression.Variable(index),
                        listOf(Int64(3L), Int64(7L), Int64(5L)),
                        ConstraintProgrammingExpression.Variable(target)
                    )
                )
            )
            model.minimize(ConstraintProgrammingExpression.Variable(target))
            val output = checkFeasibleFixture(solve(provider, model), "element", Int64(5L), strict)
            check(solutionValue(output, index, "element") == Int64(2L)) {
                "element fixture must select index=2 (value 5)"
            }
            check(solutionValue(output, target, "element") == Int64(5L)) {
                "element fixture must set target=5"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyTableFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-table", ObjectCategory.Minimum)
        try {
            val x = IntVar("x")
            val y = IntVar("y")
            model.registerVariable(x, IntegerDomain.interval(0, 2).value!!)
            model.registerVariable(y, IntegerDomain.interval(0, 2).value!!)
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.allowedAssignments(
                        listOf(
                            ConstraintProgrammingExpression.Variable(x),
                            ConstraintProgrammingExpression.Variable(y)
                        ),
                        listOf(
                            listOf(0L, 1L),
                            listOf(1L, 2L),
                            listOf(2L, 0L)
                        )
                    )
                )
            )
            model.minimize(
                unwrap(
                    ConstraintProgrammingExpression.linear(
                        listOf(
                            ConstraintProgrammingExpression.Term(x, Int64.one),
                            ConstraintProgrammingExpression.Term(y, Int64.one)
                        )
                    )
                )
            )
            val output = checkFeasibleFixture(solve(provider, model), "table", Int64.one, strict)
            val xv = solutionValue(output, x, "table")
            val yv = solutionValue(output, y, "table")
            check((xv == Int64.zero && yv == Int64.one) || (xv == Int64.one && yv == Int64(2L)) || (xv == Int64(2L) && yv == Int64.zero)) {
                "table fixture solution ($xv,$yv) is not an allowed tuple"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyNoOverlapFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-no-overlap", ObjectCategory.Minimum)
        try {
            val starts = ArrayList<IntVar>()
            val intervals = List(3) { index ->
                val start = IntVar("start-$index")
                val end = IntVar("end-$index")
                model.registerVariable(start, IntegerDomain.interval(0, 2).value!!)
                model.registerVariable(end, IntegerDomain.interval(1, 3).value!!)
                starts += start
                unwrap(
                    IntervalVariable.fixed(
                        id = IntervalId("job-$index"),
                        start = ConstraintProgrammingExpression.Variable(start),
                        size = Int64.one,
                        end = ConstraintProgrammingExpression.Variable(end)
                    )
                ).also(model::registerInterval)
            }
            model.addConstraint(unwrap(NoOverlap(intervals)), id = "no-overlap")
            model.minimize(
                unwrap(
                    ConstraintProgrammingExpression.linear(
                        starts.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                    )
                )
            )
            val output = checkFeasibleFixture(solve(provider, model), "no-overlap", Int64(3L), strict)
            val values = starts.map { solutionValue(output, it, "no-overlap").toLong() }
            check(values.toSet().size == 3) {
                "no-overlap fixture must assign distinct starts, got $values"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyCumulativeFeature(provider: ConstraintProgrammingBackendProvider, strict: Boolean) {
        val model = ConstraintProgrammingModel("shared-cp-contract-cumulative", ObjectCategory.Minimum)
        try {
            val starts = ArrayList<IntVar>()
            val intervals = List(3) { index ->
                val start = IntVar("start-$index")
                val end = IntVar("end-$index")
                model.registerVariable(start, IntegerDomain.interval(0, 2).value!!)
                model.registerVariable(end, IntegerDomain.interval(1, 3).value!!)
                starts += start
                unwrap(
                    IntervalVariable.fixed(
                        id = IntervalId("job-$index"),
                        start = ConstraintProgrammingExpression.Variable(start),
                        size = Int64.one,
                        end = ConstraintProgrammingExpression.Variable(end)
                    )
                ).also(model::registerInterval)
            }
            val demands = longArrayOf(1L, 2L, 1L)
            model.addConstraint(
                unwrap(
                    Cumulative(
                        intervals = intervals,
                        demands = demands.map { ConstraintProgrammingExpression.Constant(Int64(it)) },
                        capacity = ConstraintProgrammingExpression.Constant(Int64(2L))
                    )
                ),
                id = "capacity"
            )
            model.minimize(
                unwrap(
                    ConstraintProgrammingExpression.linear(
                        starts.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                    )
                )
            )
            val output = checkFeasibleFixture(solve(provider, model), "cumulative", Int64.one, strict)
            val values = starts.map { solutionValue(output, it, "cumulative").toLong() }
            (0..2).all { time ->
                (0..2).filter { values[it] == time.toLong() }.sumOf { demands[it] } <= 2L
            }.let { ok ->
                check(ok) { "cumulative fixture solution exceeds capacity: starts=$values" }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifySessionClose(provider: ConstraintProgrammingBackendProvider) {
        val model = ConstraintProgrammingModel("shared-cp-contract-session")
        try {
            val session = unwrap(provider.createSolver().createSession(model))
            session.close()
            check(session.isClosed) { "closed CP session must expose isClosed=true" }
            check(session.solve() is Failed<*, *, *>) {
                "solving a closed CP session must return a structured failure"
            }
        } finally {
            model.close()
        }
    }

    private suspend fun solve(
        provider: ConstraintProgrammingBackendProvider,
        model: ConstraintProgrammingModel,
        options: ConstraintProgrammingSolveOptions = ConstraintProgrammingSolveOptions()
    ): ConstraintProgrammingSolverOutput {
        return when (val result = provider.createSolver().solve(model, options)) {
            is Ok -> result.value
            is Failed -> error("CP provider returned Failed: ${result.error.message}")
            is Fatal -> error("CP provider returned Fatal: ${result.errors.joinToString { it.message }}")
        }
    }

    private inline fun <reified T : ConstraintProgrammingSolverOutput> checkType(
        output: ConstraintProgrammingSolverOutput,
        label: String
    ): T {
        check(output is T) { "shared CP $label fixture returned ${output::class.simpleName}" }
        return output
    }

    private fun <T> unwrap(result: fuookami.ospf.kotlin.utils.functional.Ret<T>): T {
        return when (result) {
            is Ok -> result.value
            is Failed -> error(result.error.message)
            is Fatal -> error(result.errors.joinToString { it.message })
        }
    }
}
