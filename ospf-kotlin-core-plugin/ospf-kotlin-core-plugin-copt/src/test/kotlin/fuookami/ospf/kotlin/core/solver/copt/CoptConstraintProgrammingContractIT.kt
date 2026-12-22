package fuookami.ospf.kotlin.core.solver.copt

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.ZERO
import kotlinx.coroutines.runBlocking
import copt.COPT
import copt.get
import copt.set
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
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSupportLevel
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingUnknownOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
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

/** COPT MIP-backed CP shared contract. / COPT MIP-backed CP 共享契约。 */
class CoptConstraintProgrammingContractIT {
    @Test
    fun coptMipBackedProviderPassesSharedContract() = runBlocking {
        ConstraintProgrammingContractSuite.verify(
            provider = ConstraintProgrammingBackendProvider {
                MipBackedConstraintProgrammingSolver(
                    CoptLinearSolver(
                        callBack = CoptLinearSolverCallBack().configuration { _, copt, _, _ ->
                            copt.set(COPT.IntParam.Presolve, 0)
                            copt.set(COPT.IntParam.CutLevel, 0)
                            copt.set(COPT.IntParam.RootCutLevel, 0)
                            copt.set(COPT.IntParam.TreeCutLevel, 0)
                            copt.set(COPT.IntParam.HeurLevel, 0)
                            copt.set(COPT.IntParam.RoundingHeurLevel, 0)
                            copt.set(COPT.IntParam.DivingHeurLevel, 0)
                            copt.set(COPT.IntParam.FAPHeurLevel, 0)
                            copt.set(COPT.IntParam.SubMipHeurLevel, 0)
                            ok
                        }
                    )
                )
            },
            profile = ConstraintProgrammingContractProfile(
                supportsThreadCount = true,
                supportsNodeLimit = true,
                expectsNodeLimitTermination = true,
                invalidNodeLimit = UInt64(2_147_483_648UL),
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
    fun coptDefaultLowererRejectsCumulativeAsStructuredUnsupported() = runBlocking {
        val model = ConstraintProgrammingModel("copt-cumulative-negative", ObjectCategory.Minimum)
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
            val solver = MipBackedConstraintProgrammingSolver(CoptLinearSolver())
            val level = solver.descriptor.capabilities.constraintProgrammingFeatures[
                ConstraintProgrammingFeature.Cumulative
            ]
            assertTrue(
                level == null || level == ConstraintProgrammingSupportLevel.Unsupported,
                "default COPT MIP-backed lowerer must not declare Cumulative"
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
    fun coptInterruptsRunningMipWhenCancellationIsRequested() = runBlocking {
        val model = ConstraintProgrammingModel("copt-live-cancellation", ObjectCategory.Maximum)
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

            val callBack = CoptLinearSolverCallBack(
                nativeCallback = {
                    callbackEntered.countDown()
                    callbackCanContinue.await(10, TimeUnit.SECONDS)
                }
            ).configuration { _, coptModel, _, _ ->
                coptModel.set(COPT.IntParam.Presolve, 0)
                coptModel.set(COPT.IntParam.CutLevel, 0)
                coptModel.set(COPT.IntParam.RootCutLevel, 0)
                coptModel.set(COPT.IntParam.TreeCutLevel, 0)
                coptModel.set(COPT.IntParam.HeurLevel, 0)
                coptModel.set(COPT.IntParam.RoundingHeurLevel, 0)
                coptModel.set(COPT.IntParam.DivingHeurLevel, 0)
                coptModel.set(COPT.IntParam.FAPHeurLevel, 0)
                coptModel.set(COPT.IntParam.SubMipHeurLevel, 0)
                ok
            }
            val solver = MipBackedConstraintProgrammingSolver(CoptLinearSolver(callBack = callBack))
            val solveTask = executor.submit<Ret<ConstraintProgrammingSolverOutput>> {
                runBlocking {
                    solver.solve(model, ConstraintProgrammingSolveOptions(cancellationToken = handle.token))
                }
            }
            solveFuture = solveTask
            check(callbackEntered.await(15, TimeUnit.SECONDS)) {
                "COPT native MIP callback must run before live cancellation"
            }
            val cancelFuture = executor.submit<Try> { handle.cancel(reason = "COPT live cancellation fixture") }
            callbackCanContinue.countDown()
            val cancellationResult = cancelFuture.get(15, TimeUnit.SECONDS)
            check(cancellationResult is Ok<*, *, *>) {
                "COPT native interrupt listener must complete successfully: $cancellationResult"
            }
            val result = solveTask.get(30, TimeUnit.SECONDS)
            check(result is Ok<*, *, *>) { "COPT cancellation fixture must return a solve report" }
            val output = result.value as ConstraintProgrammingSolverOutput
            val report = when (output) {
                is ConstraintProgrammingFeasibleOutput -> output.report
                is ConstraintProgrammingUnknownOutput -> output.report
                else -> null
            } ?: error("COPT cancellation fixture must preserve its report")
            check(report.terminationReason == TerminationReason.Cancelled) {
                "native COPT interruption must map to Cancelled, got ${report.terminationReason}"
            }
            check(report.proof.status == ProofStatus.None) {
                "cancelled COPT output must not claim a proof"
            }
        } finally {
            callbackCanContinue.countDown()
            handle.cancel(reason = "COPT cancellation fixture cleanup")
            solveFuture?.let { runCatching { it.get(15, TimeUnit.SECONDS) } }
            executor.shutdownNow()
            model.close()
        }
    }

    @Test
    fun coptAppliesPerCallLogEnabledOption() = runBlocking {
        val model = ConstraintProgrammingModel("copt-per-call-log-enabled", ObjectCategory.Minimum)
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(
                ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one).value!!
            )
            model.minimize(expression)

            var configuredLogToConsole: Int? = null
            val callBack = CoptLinearSolverCallBack().configuration { _, coptModel, _, _ ->
                configuredLogToConsole = coptModel.get(COPT.IntParam.LogToConsole)
                ok
            }
            val result = MipBackedConstraintProgrammingSolver(CoptLinearSolver(callBack = callBack)).solve(
                model,
                ConstraintProgrammingSolveOptions(logEnabled = true)
            )
            check(result is Ok) { "COPT log-enabled option fixture must solve successfully" }
            check(configuredLogToConsole == 1) {
                "per-call logEnabled=true must set COPT LogToConsole=1, got $configuredLogToConsole"
            }

            val logDisabled = MipBackedConstraintProgrammingSolver(
                CoptLinearSolver(callBack = callBack)
            ).solve(
                model,
                ConstraintProgrammingSolveOptions(logEnabled = false)
            )
            check(logDisabled is Ok) { "COPT log-disabled option fixture must solve successfully" }
            check(configuredLogToConsole == 0) {
                "per-call logEnabled=false must set COPT LogToConsole=0, got $configuredLogToConsole"
            }
            check(logDisabled.value.report?.provenance?.effectiveParameters?.get("logEnabled") == "false") {
                "per-call logEnabled=false must be recorded in effective solver configuration"
            }
            check(logDisabled.value.report?.provenance?.configuration?.parameters?.any { it.name == "perCall.logEnabled" } == true) {
                "per-call logEnabled=false must be included in the effective configuration snapshot"
            }
            check(logDisabled.value.report?.fingerprints?.configuration == logDisabled.value.report?.provenance?.configuration?.fingerprint()) {
                "configuration fingerprint must include per-call logEnabled=false"
            }

            val unsupportedSolutionLimit = MipBackedConstraintProgrammingSolver(CoptLinearSolver()).solve(
                model,
                ConstraintProgrammingSolveOptions(solutionLimit = UInt64.one)
            )
            check(unsupportedSolutionLimit is Failed) {
                "COPT must reject solutionLimit because the installed SDK has no native solution-limit parameter"
            }

            val unsupportedRandomSeed = MipBackedConstraintProgrammingSolver(CoptLinearSolver()).solve(
                model,
                ConstraintProgrammingSolveOptions(randomSeed = 37L)
            )
            check(unsupportedRandomSeed is Failed) {
                "COPT must reject randomSeed because this contract has no verified native mapping"
            }

            val unsupportedDeterministic = MipBackedConstraintProgrammingSolver(CoptLinearSolver()).solve(
                model,
                ConstraintProgrammingSolveOptions(deterministic = true)
            )
            check(unsupportedDeterministic is Failed) {
                "COPT must reject deterministic because this contract has no verified native mapping"
            }

        } finally {
            model.close()
        }
    }

    @Test
    fun coptTimeLimitWithoutIncumbentReturnsUnknown() = runBlocking {
        val model = ConstraintProgrammingModel("copt-time-limit-without-incumbent", ObjectCategory.Maximum)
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
            // 硬等式子集和：禁用启发式后零时限无法产生 incumbent。/
            // Hard equality subset-sum: with heuristics disabled, zero time yields no incumbent.
            model.addConstraint(ConstraintProgrammingConstraint.equal(weight, Int64(target)).value!!)
            model.maximize(objective)

            var nativeMipStatus: Int? = null
            var nativePoolSols: Int? = null
            var presolve: Int? = null
            var heurLevel: Int? = null
            val callBack = CoptLinearSolverCallBack().configuration { _, coptModel, _, _ ->
                // 测试专属禁用预处理/割/启发式配置（同 coptMipBackedProviderPassesSharedContract），
                // 不改变生产默认。/
                // Test-only disabled presolve/cuts/heuristics configuration (same as
                // coptMipBackedProviderPassesSharedContract); production defaults are unchanged.
                coptModel.set(COPT.IntParam.Presolve, 0)
                coptModel.set(COPT.IntParam.CutLevel, 0)
                coptModel.set(COPT.IntParam.RootCutLevel, 0)
                coptModel.set(COPT.IntParam.TreeCutLevel, 0)
                coptModel.set(COPT.IntParam.HeurLevel, 0)
                coptModel.set(COPT.IntParam.RoundingHeurLevel, 0)
                coptModel.set(COPT.IntParam.DivingHeurLevel, 0)
                coptModel.set(COPT.IntParam.FAPHeurLevel, 0)
                coptModel.set(COPT.IntParam.SubMipHeurLevel, 0)
                presolve = coptModel.get(COPT.IntParam.Presolve)
                heurLevel = coptModel.get(COPT.IntParam.HeurLevel)
                ok
            }.afterFailure { _, coptModel, _, _ ->
                nativeMipStatus = coptModel.get(COPT.IntAttr.MipStatus)
                nativePoolSols = coptModel.get(COPT.IntAttr.PoolSols)
                ok
            }.analyzingSolution { _, coptModel, _, _ ->
                nativeMipStatus = coptModel.get(COPT.IntAttr.MipStatus)
                nativePoolSols = coptModel.get(COPT.IntAttr.PoolSols)
                ok
            }
            val result = MipBackedConstraintProgrammingSolver(
                CoptLinearSolver(callBack = callBack)
            ).solve(model, ConstraintProgrammingSolveOptions(timeLimit = ZERO))
            check(result is Ok<*, *, *>) { "COPT time-limit fixture must return a solve report" }
            val output = result.value as ConstraintProgrammingSolverOutput
            check(output is ConstraintProgrammingUnknownOutput) {
                "COPT time-limit fixture must return unknown output, got ${output::class.simpleName}"
            }
            val report = output.report ?: error("COPT time-limit fixture must preserve its report")
            check(presolve == 0) { "COPT time-limit fixture must disable presolve, got $presolve" }
            check(heurLevel == 0) { "COPT time-limit fixture must disable heuristics, got $heurLevel" }
            check(nativeMipStatus == COPT.Status.TimeOut.value) {
                "COPT native mip status must be TimeOut, got $nativeMipStatus"
            }
            check(nativePoolSols == 0) {
                "COPT time-limit fixture must have no pool solution, got $nativePoolSols"
            }
            check(output.terminationReason == TerminationReason.TimeLimit) {
                "COPT time-limit output termination must be TimeLimit, got ${output.terminationReason}"
            }
            check(report.terminationReason == TerminationReason.TimeLimit) {
                "COPT time-limit report termination must be TimeLimit, got ${report.terminationReason}"
            }
            check(report.problemStatus == ProblemStatus.Unknown) {
                "COPT time-limit fixture must report ProblemStatus.Unknown, got ${report.problemStatus}"
            }
            check(report.solutionPresence == SolutionPresence.None) {
                "COPT time-limit fixture must report SolutionPresence.None, got ${report.solutionPresence}"
            }
            check(report.solution == null) {
                "COPT time-limit fixture must not carry an incumbent"
            }
            check(report.proof.status == ProofStatus.None) {
                "COPT time-limit fixture must not claim a proof, got ${report.proof.status}"
            }
        } finally {
            model.close()
        }
    }
}
