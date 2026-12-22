package fuookami.ospf.kotlin.core.solver.cplex

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.ZERO
import kotlinx.coroutines.runBlocking
import ilog.cplex.IloCplex
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.Cumulative
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalId
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalVariable
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingFeature
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingUnknownOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSupportLevel
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingBackendProvider
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractProfile
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractSuite
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolveHandle
import fuookami.ospf.kotlin.core.solver.report.SolutionPresence
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.math.algebra.number.UInt64
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.utils.functional.Ret
import fuookami.ospf.kotlin.utils.functional.Try
import fuookami.ospf.kotlin.utils.functional.ok

/** CPLEX MIP-backed CP shared contract. / CPLEX MIP-backed CP 共享契约。 */
class CplexConstraintProgrammingContractIT {
    @Test
    fun cplexMipBackedProviderPassesSharedContract() = runBlocking {
        ConstraintProgrammingContractSuite.verify(
            provider = ConstraintProgrammingBackendProvider {
                MipBackedConstraintProgrammingSolver(CplexLinearSolver())
            },
            profile = ConstraintProgrammingContractProfile(
                supportsThreadCount = true,
                supportsNodeLimit = true,
                expectsNodeLimitTermination = true,
                invalidNodeLimit = UInt64(Long.MAX_VALUE.toULong() + 1UL),
                supportsSolutionLimit = true,
                invalidSolutionLimit = UInt64(Long.MAX_VALUE.toULong() + 1UL),
                supportsPerCallTimeConfiguration = true,
                supportsLogEnabled = true,
                supportsGapRejection = true,
                supportsConfigurationRejection = true,
                expectsInterruptCapability = true,
                supportsPreCancellation = true,
                supportsFeatureFixtures = true
            )
        )
    }

    @Test
    fun cplexDefaultLowererRejectsCumulativeAsStructuredUnsupported() = runBlocking {
        val model = ConstraintProgrammingModel("cplex-cumulative-negative", ObjectCategory.Minimum)
        try {
            val starts = ArrayList<IntVar>()
            val intervals = List(3) { index ->
                val start = IntVar("start-$index")
                val end = IntVar("end-$index")
                assertTrue(model.registerVariable(start, IntegerDomain.interval(0, 2).value!!).ok)
                assertTrue(model.registerVariable(end, IntegerDomain.interval(1, 3).value!!).ok)
                starts += start
                IntervalVariable.fixed(
                    id = IntervalId("job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = Int64.one,
                    end = ConstraintProgrammingExpression.Variable(end)
                ).value!!.also(model::registerInterval)
            }
            val demands = longArrayOf(1L, 2L, 1L)
            assertTrue(
                model.addConstraint(
                    Cumulative(
                        intervals = intervals,
                        demands = demands.map { ConstraintProgrammingExpression.Constant(Int64(it)) },
                        capacity = ConstraintProgrammingExpression.Constant(Int64(2L))
                    ).value!!,
                    id = "capacity"
                ).ok
            )
            assertTrue(
                model.minimize(
                    ConstraintProgrammingExpression.linear(
                        starts.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                    ).value!!
                ).ok
            )
            val solver = MipBackedConstraintProgrammingSolver(CplexLinearSolver())
            val level = solver.descriptor.capabilities.constraintProgrammingFeatures[
                ConstraintProgrammingFeature.Cumulative
            ]
            assertTrue(
                level == null || level == ConstraintProgrammingSupportLevel.Unsupported,
                "default CPLEX MIP-backed lowerer must not declare Cumulative"
            )
            val result = solver.solve(model)
            val failure = assertIs<Failed<*, *, *>>(result)
            assertTrue(
                failure.error.message?.contains("cumulative", ignoreCase = true) == true,
                "expected structured cumulative unsupported failure, got: ${failure.error.message}"
            )
        } finally {
            model.close()
        }
    }

    @Test
    fun cplexInterruptsRunningMipWhenCancellationIsRequested() = runBlocking {
        val model = ConstraintProgrammingModel("cplex-live-cancellation", ObjectCategory.Maximum)
        val callbackEntered = CountDownLatch(1)
        val callbackCanContinue = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        val handle = SolveHandle.create()
        var solveFuture: Future<Ret<ConstraintProgrammingSolverOutput>>? = null
        try {
            val variables = (0 until 96).map { index ->
                IntVar("x$index").also { variable ->
                    model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
                }
            }
            val objective = ConstraintProgrammingExpression.linear(
                variables.mapIndexed { index, variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64(((index * 37) % 97 + 1).toLong()))
                }
            ).value!!
            val weight = ConstraintProgrammingExpression.linear(
                variables.mapIndexed { index, variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64(((index * 53) % 89 + 10).toLong()))
                }
            ).value!!
            val totalWeight = variables.indices.sumOf { index -> ((index * 53) % 89 + 10).toLong() }
            model.addConstraint(
                ConstraintProgrammingConstraint.lessOrEqual(weight, Int64(totalWeight / 2)).value!!
            )
            model.maximize(objective)

            var nativeTerminalStatus: IloCplex.CplexStatus? = null
            val callBack = CplexSolverCallBack(
                nativeCallback = {
                    callbackEntered.countDown()
                    callbackCanContinue.await(10, TimeUnit.SECONDS)
                }
            ).configuration { _, cplex, _, _ ->
                // 关闭预处理，确保 CPLEX 进入 MIP 信息回调以验证运行中取消。/
                // Disable presolve so CPLEX enters MIP info callbacks and live cancellation can be exercised.
                cplex.setParam(IloCplex.Param.Preprocessing.Presolve, false)
                ok
            }.afterFailure { _, cplex, _, _ ->
                nativeTerminalStatus = cplex.cplexStatus
                ok
            }.analyzingSolution { _, cplex, _, _ ->
                nativeTerminalStatus = cplex.cplexStatus
                ok
            }
            val solver = MipBackedConstraintProgrammingSolver(CplexLinearSolver(callBack = callBack))
            val solveTask = executor.submit<Ret<ConstraintProgrammingSolverOutput>> {
                runBlocking {
                    solver.solve(model, ConstraintProgrammingSolveOptions(cancellationToken = handle.token))
                }
            }
            solveFuture = solveTask
            check(callbackEntered.await(15, TimeUnit.SECONDS)) {
                "CPLEX native MIP callback must run before live cancellation"
            }
            val cancelFuture = executor.submit<Try> { handle.cancel(reason = "CPLEX live cancellation fixture") }
            val cancellationResult = cancelFuture.get(15, TimeUnit.SECONDS)
            check(cancellationResult is Ok<*, *, *>) {
                "CPLEX cancellation listener must complete successfully: $cancellationResult"
            }
            callbackCanContinue.countDown()
            val result = solveTask.get(30, TimeUnit.SECONDS)
            check(result is Ok<*, *, *>) { "CPLEX cancellation fixture must return a solve report" }
            val output = result.value as ConstraintProgrammingSolverOutput
            val report = when (output) {
                is ConstraintProgrammingFeasibleOutput -> output.report
                is ConstraintProgrammingUnknownOutput -> output.report
                else -> null
            } ?: error("CPLEX cancellation fixture must preserve its report")
            check(report.terminationReason == TerminationReason.Cancelled) {
                "native CPLEX interruption must map to Cancelled, got ${report.terminationReason}"
            }
            check(report.proof.status == ProofStatus.None) {
                "cancelled CPLEX output must not claim a proof"
            }
            check(nativeTerminalStatus == IloCplex.CplexStatus.AbortUser) {
                "CPLEX callback abort must end in native AbortUser status, got $nativeTerminalStatus"
            }
        } finally {
            callbackCanContinue.countDown()
            handle.cancel(reason = "CPLEX cancellation fixture cleanup")
            solveFuture?.let { runCatching { it.get(15, TimeUnit.SECONDS) } }
            executor.shutdownNow()
            model.close()
        }
    }

    @Test
    fun cplexAppliesPerCallRandomSeedAndDeterminism() = runBlocking {
        val model = ConstraintProgrammingModel("cplex-per-call-random-seed", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(
                ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one).value!!
            )
            model.minimize(expression)

            var configuredRandomSeed: Int? = null
            var configuredParallelMode: Int? = null
            var configuredLogDisplay: Int? = null
            val callBack = CplexSolverCallBack().configuration { _, cplex, _, _ ->
                configuredRandomSeed = cplex.getParam(IloCplex.Param.RandomSeed)
                configuredParallelMode = cplex.getParam(IloCplex.Param.Parallel)
                configuredLogDisplay = cplex.getParam(IloCplex.Param.MIP.Display)
                ok
            }
            val result = MipBackedConstraintProgrammingSolver(CplexLinearSolver(callBack = callBack)).solve(
                model,
                ConstraintProgrammingSolveOptions(randomSeed = 37L, deterministic = true, logEnabled = true)
            )
            check(result is Ok) { "CPLEX random-seed fixture must solve successfully" }
            check(configuredRandomSeed == 37) {
                "per-call randomSeed=37 must set CPLEX RandomSeed=37, got $configuredRandomSeed"
            }
            check(configuredParallelMode == 1) {
                "per-call deterministic=true must set CPLEX Parallel=1, got $configuredParallelMode"
            }
            check(configuredLogDisplay == 1) {
                "per-call logEnabled=true must set CPLEX MIP.Display=1, got $configuredLogDisplay"
            }
            check(result.value.report?.provenance?.randomSeed == 37L) {
                "per-call randomSeed must be retained in solve provenance"
            }
            check(result.value.report?.provenance?.effectiveParameters?.get("randomSeed") == "37") {
                "per-call randomSeed must be recorded in effective solver configuration"
            }
            check(result.value.report?.provenance?.deterministic == true) {
                "per-call deterministic must be retained in solve provenance"
            }
            check(result.value.report?.provenance?.effectiveParameters?.get("deterministic") == "true") {
                "per-call deterministic must be recorded in effective solver configuration"
            }
            check(result.value.report?.provenance?.effectiveParameters?.get("logEnabled") == "true") {
                "per-call logEnabled must be recorded in effective solver configuration"
            }
            check(result.value.report?.provenance?.configuration?.parameters?.any { it.name == "perCall.randomSeed" } == true) {
                "per-call randomSeed must be included in the effective configuration snapshot"
            }
            check(result.value.report?.provenance?.configuration?.parameters?.any { it.name == "perCall.deterministic" } == true) {
                "per-call deterministic must be included in the effective configuration snapshot"
            }
            check(result.value.report?.provenance?.configuration?.parameters?.any { it.name == "perCall.logEnabled" } == true) {
                "per-call logEnabled must be included in the effective configuration snapshot"
            }
            check(result.value.report?.fingerprints?.configuration == result.value.report?.provenance?.configuration?.fingerprint()) {
                "configuration fingerprint must include the per-call randomSeed"
            }

            val invalid = MipBackedConstraintProgrammingSolver(CplexLinearSolver()).solve(
                model,
                ConstraintProgrammingSolveOptions(randomSeed = Long.MAX_VALUE)
            )
            check(invalid is Failed) {
                "CPLEX randomSeed outside the native 32-bit range must return a structured failure"
            }

        } finally {
            model.close()
        }
    }

    @Test
    fun cplexAppliesPerCallLogDisabled() = runBlocking {
        val model = ConstraintProgrammingModel("cplex-per-call-log-disabled", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(
                ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one).value!!
            )
            model.minimize(expression)

            var configuredLogDisplay: Int? = null
            val callBack = CplexSolverCallBack().configuration { _, cplex, _, _ ->
                configuredLogDisplay = cplex.getParam(IloCplex.Param.MIP.Display)
                ok
            }
            val result = MipBackedConstraintProgrammingSolver(CplexLinearSolver(callBack = callBack)).solve(
                model,
                ConstraintProgrammingSolveOptions(logEnabled = false)
            )
            check(result is Ok) { "CPLEX log-disabled fixture must solve successfully" }
            check(configuredLogDisplay == 0) {
                "per-call logEnabled=false must set CPLEX MIP.Display=0, got $configuredLogDisplay"
            }
            check(result.value.report?.provenance?.effectiveParameters?.get("logEnabled") == "false") {
                "per-call logEnabled=false must be recorded in effective solver configuration"
            }
            check(result.value.report?.provenance?.configuration?.parameters?.any { it.name == "perCall.logEnabled" } == true) {
                "per-call logEnabled=false must be included in the effective configuration snapshot"
            }
            check(result.value.report?.fingerprints?.configuration == result.value.report?.provenance?.configuration?.fingerprint()) {
                "configuration fingerprint must include per-call logEnabled=false"
            }
        } finally {
            model.close()
        }
    }

    @Test
    fun cplexTimeLimitWithoutIncumbentReturnsUnknown() = runBlocking {
        assertCplexNoIncumbentLimit(
            name = "cplex-time-limit-without-incumbent",
            options = ConstraintProgrammingSolveOptions(timeLimit = ZERO),
            expectedTermination = TerminationReason.TimeLimit,
            expectedNativeStatus = IloCplex.CplexStatus.AbortTimeLim
        )
    }

    @Test
    fun cplexNodeLimitWithoutIncumbentReturnsUnknown() = runBlocking {
        assertCplexNoIncumbentLimit(
            name = "cplex-node-limit-without-incumbent",
            options = ConstraintProgrammingSolveOptions(nodeLimit = UInt64.one),
            expectedTermination = TerminationReason.NodeLimit,
            expectedNativeStatus = IloCplex.CplexStatus.NodeLimInfeas
        )
    }

    private suspend fun assertCplexNoIncumbentLimit(
        name: String,
        options: ConstraintProgrammingSolveOptions,
        expectedTermination: TerminationReason,
        expectedNativeStatus: IloCplex.CplexStatus
    ) {
        val model = ConstraintProgrammingModel(name, ObjectCategory.Maximum)
        try {
            val count = 64
            val variables = (0 until count).map { index ->
                IntVar("x$index").also { variable ->
                    model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
                }
            }
            val weights = variables.indices.map { index -> 100000L + ((index * 7919L + 13) % 900000L) }
            val target = weights.sum() / 2
            val objective = ConstraintProgrammingExpression.linear(
                variables.mapIndexed { index, variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64(((index * 37) % 1000 + 1).toLong()))
                }
            ).value!!
            val weight = ConstraintProgrammingExpression.linear(
                variables.mapIndexed { index, variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64(weights[index]))
                }
            ).value!!
            // 硬等式子集和：关闭启发式后零时限与单节点均无法产生 incumbent。/
            // Hard equality subset-sum: with heuristics disabled, neither zero time nor a single node yields an incumbent.
            model.addConstraint(ConstraintProgrammingConstraint.equal(weight, Int64(target)).value!!)
            model.maximize(objective)

            var nativeTerminalStatus: IloCplex.CplexStatus? = null
            var heuristicEffort: Double? = null
            var presolve: Boolean? = null
            val callBack = CplexSolverCallBack().configuration { _, cplex, _, _ ->
                // 测试专属配置：仅用于确定性触发无 incumbent 的限制终止，不改变生产默认。/
                // Test-only configuration to deterministically trigger limit termination without an
                // incumbent; production defaults are unchanged.
                cplex.setParam(IloCplex.Param.MIP.Strategy.HeuristicEffort, 0.0)
                cplex.setParam(IloCplex.Param.Preprocessing.Presolve, false)
                heuristicEffort = cplex.getParam(IloCplex.Param.MIP.Strategy.HeuristicEffort)
                presolve = cplex.getParam(IloCplex.Param.Preprocessing.Presolve)
                ok
            }.afterFailure { _, cplex, _, _ ->
                nativeTerminalStatus = cplex.cplexStatus
                ok
            }.analyzingSolution { _, cplex, _, _ ->
                nativeTerminalStatus = cplex.cplexStatus
                ok
            }
            val result = MipBackedConstraintProgrammingSolver(
                CplexLinearSolver(callBack = callBack)
            ).solve(model, options)
            check(result is Ok<*, *, *>) { "CPLEX $name must return a solve report" }
            val output = result.value as ConstraintProgrammingSolverOutput
            check(output is ConstraintProgrammingUnknownOutput) {
                "CPLEX $name must return unknown output, got ${output::class.simpleName}"
            }
            val report = output.report ?: error("CPLEX $name must preserve its report")
            check(heuristicEffort == 0.0) {
                "CPLEX $name must configure HeuristicEffort=0, got $heuristicEffort"
            }
            check(presolve == false) {
                "CPLEX $name must disable presolve, got $presolve"
            }
            check(nativeTerminalStatus == expectedNativeStatus) {
                "CPLEX $name native terminal status must be $expectedNativeStatus, got $nativeTerminalStatus"
            }
            check(output.terminationReason == expectedTermination) {
                "CPLEX $name output termination must be $expectedTermination, got ${output.terminationReason}"
            }
            check(report.terminationReason == expectedTermination) {
                "CPLEX $name report termination must be $expectedTermination, got ${report.terminationReason}"
            }
            check(report.problemStatus == ProblemStatus.Unknown) {
                "CPLEX $name must report ProblemStatus.Unknown, got ${report.problemStatus}"
            }
            check(report.solutionPresence == SolutionPresence.None) {
                "CPLEX $name must report SolutionPresence.None, got ${report.solutionPresence}"
            }
            check(report.solution == null) {
                "CPLEX $name must not carry an incumbent"
            }
            check(report.proof.status == ProofStatus.None) {
                "CPLEX $name limit termination must not claim a proof, got ${report.proof.status}"
            }
        } finally {
            model.close()
        }
    }
}
