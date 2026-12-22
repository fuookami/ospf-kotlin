package fuookami.ospf.kotlin.core.solver.constraint_programming

import kotlin.time.Duration.Companion.seconds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.BooleanLiteral
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalId
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalValue
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalVariable
import fuookami.ospf.kotlin.core.model.intermediate.LinearTriadModelView
import fuookami.ospf.kotlin.core.solver.LinearSolver
import fuookami.ospf.kotlin.core.solver.LinearSolverSolveOptions
import fuookami.ospf.kotlin.core.solver.unsupportedOptionNames
import fuookami.ospf.kotlin.core.solver.config.SolverConfig
import fuookami.ospf.kotlin.core.solver.config.SCIPSolverConfig
import fuookami.ospf.kotlin.core.solver.progress.ProgressReporter
import fuookami.ospf.kotlin.core.solver.progress.SolverProgressContext
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingInfeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingUnknownOutput
import fuookami.ospf.kotlin.core.solver.report.SolveHandle
import fuookami.ospf.kotlin.core.solver.report.SolveReport
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolveProof
import fuookami.ospf.kotlin.core.solver.report.SolveSolution
import fuookami.ospf.kotlin.core.solver.report.SolutionPresence
import fuookami.ospf.kotlin.core.solver.report.SolverCapabilities
import fuookami.ospf.kotlin.core.solver.report.SolverDescriptor
import fuookami.ospf.kotlin.core.solver.report.SolverModelType
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.output.SolvingStatusCallBack
import fuookami.ospf.kotlin.math.algebra.number.Flt64
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.math.algebra.number.UInt64
import fuookami.ospf.kotlin.utils.error.ErrorCode
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Ret
import fuookami.ospf.kotlin.utils.functional.ok

class MipBackedConstraintProgrammingSolverTest {
    @Test
    fun shouldRequireDeclaredMipCapability() {
        val model = ConstraintProgrammingModel("mip-capability-gate")
        try {
            val solver = MipBackedConstraintProgrammingSolver(
                HintEchoLinearSolver(modelTypes = emptySet())
            )

            assertTrue(solver.descriptor.capabilities.modelTypes.isEmpty())
            assertTrue(solver.descriptor.capabilities.constraintProgrammingFeatures.isEmpty())
            assertTrue(solver.createSession(model) is Failed)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldForwardPerCallOptionsToLinearSolver() = runBlocking {
        val model = ConstraintProgrammingModel("mip-forward-options")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver(feasibleValues = listOf(Flt64.one))
            val handle = SolveHandle.create()
            val progress = SolverProgressContext(reporter = ProgressReporter { ok })
            val backendConfiguration = SCIPSolverConfig(randomSeed = 37, deterministic = true)
            val options = ConstraintProgrammingSolveOptions(
                timeLimit = 5.seconds,
                nodeLimit = UInt64(100),
                solutionLimit = UInt64(4),
                threadCount = 2,
                randomSeed = 37,
                cancellationToken = handle.token,
                progressContext = progress,
                deterministic = true,
                relativeObjectiveGap = Flt64(0.01),
                absoluteObjectiveGap = Flt64(0.5),
                logEnabled = true,
                backendConfiguration = backendConfiguration,
                configurationFingerprint = "cp-config-fingerprint"
            )

            val result = MipBackedConstraintProgrammingSolver(linear).solve(model, options)

            assertIs<ConstraintProgrammingFeasibleOutput>(assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(result).value)
            val forwarded = linear.lastSolveOptions!!
            assertEquals(5.seconds, forwarded.timeLimit)
            assertEquals(UInt64(100), forwarded.nodeLimit)
            assertEquals(UInt64(4), forwarded.solutionLimit)
            assertEquals(2, forwarded.threadCount)
            assertEquals(37L, forwarded.randomSeed)
            assertEquals(Flt64(0.01), forwarded.relativeObjectiveGap)
            assertEquals(Flt64(0.5), forwarded.absoluteObjectiveGap)
            assertEquals(true, forwarded.deterministic)
            assertEquals(true, forwarded.logEnabled)
            assertSame(backendConfiguration, forwarded.backendConfiguration)
            assertEquals("cp-config-fingerprint", forwarded.configurationFingerprint)
            assertSame(progress, forwarded.progressContext)
            assertSame(handle.token, forwarded.cancellationToken)

            val explicitLogDisabled = MipBackedConstraintProgrammingSolver(linear).solve(
                model,
                options.copy(logEnabled = false)
            )
            assertIs<ConstraintProgrammingFeasibleOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(explicitLogDisabled).value
            )
            assertEquals(false, linear.lastSolveOptions!!.logEnabled)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldRejectUnsupportedLinearPerCallOptions() = runBlocking {
        val model = ConstraintProgrammingModel("mip-unsupported-options")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)

            val result = MipBackedConstraintProgrammingSolver(HintEchoLinearSolver()).solve(
                model = model,
                options = ConstraintProgrammingSolveOptions(nodeLimit = UInt64(10))
            )

            val failure = assertIs<Failed<*, *, *>>(result)
            assertTrue(failure.error.message.contains("nodeLimit"))

            val unsupportedLogDisabled = MipBackedConstraintProgrammingSolver(HintEchoLinearSolver()).solve(
                model = model,
                options = ConstraintProgrammingSolveOptions(logEnabled = false)
            )
            val logFailure = assertIs<Failed<*, *, *>>(unsupportedLogDisabled)
            assertTrue(logFailure.error.message.contains("logEnabled"))
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldOnlyExemptBackendHandledPerCallOptions() {
        val capabilities = SolverCapabilities(modelTypes = setOf(SolverModelType.MIP))
        val options = LinearSolverSolveOptions(
            timeLimit = 5.seconds,
            threadCount = 2,
            nodeLimit = UInt64(10),
            cancellationToken = SolveHandle.create().token
        )

        assertEquals(
            listOf("timeLimit", "nodeLimit", "threadCount", "cancellationToken"),
            options.unsupportedOptionNames(capabilities)
        )
        assertEquals(
            listOf("nodeLimit", "cancellationToken"),
            options.unsupportedOptionNames(capabilities, setOf("timeLimit", "threadCount"))
        )
    }

    @Test
    fun shouldRejectCancellationWhenBackendCannotInterrupt() {
        val model = ConstraintProgrammingModel("mip-unsupported-cancellation")
        try {
            val handle = SolveHandle.create()
            val result = MipBackedConstraintProgrammingSolver(HintEchoLinearSolver()).createSession(
                model = model,
                options = ConstraintProgrammingSolveOptions(cancellationToken = handle.token)
            )

            val failure = assertIs<Failed<*, *, *>>(result)
            assertTrue(failure.error.message.contains("未声明可中断"))
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldReturnCancelledBeforeCallingBackend() = runBlocking {
        val model = ConstraintProgrammingModel("mip-pre-cancelled")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver()
            val handle = SolveHandle.create()
            assertTrue(handle.cancel(reason = "cancel before solve").ok)

            val result = MipBackedConstraintProgrammingSolver(linear).solve(
                model = model,
                options = ConstraintProgrammingSolveOptions(cancellationToken = handle.token)
            )

            val output = assertIs<ConstraintProgrammingUnknownOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(result).value
            )
            assertEquals(TerminationReason.Cancelled, output.terminationReason)
            assertEquals(0, linear.solveCalls)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldKeepCompletedSolutionWhenCancellationArrivesAfterReport() = runBlocking {
        val model = ConstraintProgrammingModel("mip-completed-before-cancellation")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val handle = SolveHandle.create()
            val linear = RecordingLinearSolver(feasibleValues = listOf(Flt64.one), afterSolve = {
                handle.cancel(reason = "cancel after completed report")
            })

            val result = MipBackedConstraintProgrammingSolver(linear).solve(
                model = model,
                options = ConstraintProgrammingSolveOptions(cancellationToken = handle.token)
            )

            assertIs<ConstraintProgrammingFeasibleOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(result).value
            )
            assertTrue(handle.token.isCancellationRequested)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldNotUpgradeLegacyInfeasibleFailureToVerifiedProof() = runBlocking {
        val model = ConstraintProgrammingModel("mip-legacy-infeasible")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)

            val result = MipBackedConstraintProgrammingSolver(
                RecordingLinearSolver(infeasibleFailure = true)
            ).solve(model)

            val output = assertIs<ConstraintProgrammingInfeasibleOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(result).value
            )
            assertEquals(fuookami.ospf.kotlin.core.solver.report.ProofStatus.Claimed, output.proofStatus)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldReevaluateLargeIntegerObjectiveFromExactCpSolution() = runBlocking {
        val coefficient = 1_000_000_000_000L
        val exactObjective = coefficient * 2L
        val model = ConstraintProgrammingModel("mip-large-objective", ObjectCategory.Minimum)
        try {
            val first = fuookami.ospf.kotlin.core.variable.IntVar("x")
            val second = fuookami.ospf.kotlin.core.variable.IntVar("y")
            model.registerVariable(first, IntegerDomain.interval(0, 1).value!!)
            model.registerVariable(second, IntegerDomain.interval(0, 1).value!!)
            model.minimize(
                ConstraintProgrammingExpression.linear(
                    mapOf(
                        first to Int64(coefficient),
                        second to Int64(coefficient)
                    )
                ).value!!
            )

            val result = MipBackedConstraintProgrammingSolver(
                LargeObjectiveLinearSolver(exactObjective)
            ).solve(model)
            val failureMessage = (result as? fuookami.ospf.kotlin.utils.functional.Failed<*, *, *>)
                ?.error
                ?.message
            val output = assertIs<ConstraintProgrammingFeasibleOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(result, failureMessage ?: result.toString()).value
            )
            assertEquals(Int64(exactObjective), output.report!!.solution!!.objective)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldRejectBackendSolutionThatViolatesCpConstraint() = runBlocking {
        val model = ConstraintProgrammingModel("mip-revalidate-violation")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            model.addConstraint(
                ConstraintProgrammingConstraint.greaterOrEqual(
                    ConstraintProgrammingExpression.Variable(x),
                    Int64.one
                ).value!!,
                id = "x>=1"
            )
            val linear = RecordingLinearSolver(feasibleValues = listOf(Flt64.zero))

            val result = MipBackedConstraintProgrammingSolver(linear).solve(model)

            val failure = assertIs<fuookami.ospf.kotlin.utils.functional.Failed<*, *, *>>(result)
            assertTrue(
                failure.error.message?.contains("违反约束") == true,
                "expected CP revalidation failure, got: ${failure.error.message}"
            )
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldRejectBackendSolutionOutsideVariableDomain() = runBlocking {
        val model = ConstraintProgrammingModel("mip-revalidate-domain")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver(feasibleValues = listOf(Flt64(4)))

            val result = MipBackedConstraintProgrammingSolver(linear).solve(model)

            val failure = assertIs<fuookami.ospf.kotlin.utils.functional.Failed<*, *, *>>(result)
            assertTrue(
                failure.error.message?.contains("值域") == true,
                "expected CP domain revalidation failure, got: ${failure.error.message}"
            )
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldMapLinearReportAndForwardHintsAndAssumptions() = runBlocking {
        val model = ConstraintProgrammingModel("mip-backed", ObjectCategory.Minimum)
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 5).value!!)
            val expression = ConstraintProgrammingExpression.Variable(x)
            model.addConstraint(ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.zero).value!!)
            model.minimize(expression)

            val linear = RecordingLinearSolver()
            val solver = MipBackedConstraintProgrammingSolver(linear)
            val session = assertIs<ConstraintProgrammingSession>(solver.createSession(model).value)
            try {
                val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(
                    assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(session.solve()).value
                )
                assertEquals(Int64(4), feasible.solution.value(x).value)
                assertEquals(SolverStatus.Optimal, feasible.status)

                val hinted = assertIs<ConstraintProgrammingFeasibleOutput>(
                    assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(
                        session.solve(hints = ConstraintProgrammingSolution(mapOf(
                            fuookami.ospf.kotlin.core.solver.report.VariableId("${x.identifier}:${x.index}") to Int64(2)
                        )))
                    ).value
                )
                assertEquals(Int64(4), hinted.solution.value(x).value)
                assertTrue(linear.sawHint)

                val infeasible = assertIs<ConstraintProgrammingInfeasibleOutput>(
                    assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(
                        session.solve(assumptions = listOf(BooleanLiteral.False))
                    ).value
                )
                assertEquals(fuookami.ospf.kotlin.core.solver.report.ProofStatus.Verified, infeasible.proofStatus)
                assertEquals(3, linear.solveCalls)
            } finally {
                session.close()
            }
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldMapUnknownLinearReport() = runBlocking {
        val model = ConstraintProgrammingModel("mip-unknown")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver(unknown = true)
            val output = MipBackedConstraintProgrammingSolver(linear).solve(model)
            val unknown = assertIs<ConstraintProgrammingUnknownOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(output).value
            )
            assertEquals(TerminationReason.TimeLimit, unknown.terminationReason)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldMapBackendFailureReportToUnknownBackendFailure() = runBlocking {
        val model = ConstraintProgrammingModel("mip-backend-failure")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver(backendFailure = true)
            val output = MipBackedConstraintProgrammingSolver(linear).solve(model)
            val unknown = assertIs<ConstraintProgrammingUnknownOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(output).value
            )
            assertEquals(TerminationReason.BackendFailure, unknown.terminationReason)
            val report = unknown.report
            assertTrue(report != null, "backend-failure report must be preserved")
            assertEquals(ProblemStatus.Unknown, report.problemStatus)
            assertEquals(TerminationReason.BackendFailure, report.terminationReason)
            assertEquals(SolutionPresence.None, report.solutionPresence)
            assertEquals(ProofStatus.None, report.proof.status)
            assertTrue(report.solution == null)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldMapInfeasibleOrUnboundedFailureToUnknownBackendFailure() = runBlocking {
        val model = ConstraintProgrammingModel("mip-infeasible-or-unbounded-failure")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver(failureCode = ErrorCode.ORModelInfeasibleOrUnbounded)
            val output = MipBackedConstraintProgrammingSolver(linear).solve(model)
            val unknown = assertIs<ConstraintProgrammingUnknownOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(output).value
            )
            assertEquals(TerminationReason.BackendFailure, unknown.terminationReason)
            assertTrue(unknown.report == null, "legacy infeasible-or-unbounded failure carries no report")
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldConvertThrowingLinearBackendToStructuredFailure() = runBlocking {
        val model = ConstraintProgrammingModel("mip-backend-exception")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver(throwFailure = IllegalStateException("simulated backend crash"))
            val result = MipBackedConstraintProgrammingSolver(linear).solve(model)
            val failure = assertIs<Failed<*, *, *>>(result)
            assertEquals(ErrorCode.OREngineSolvingException, failure.error.code)
            assertTrue(failure.error.message?.contains("simulated backend crash") == true)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldRoundNearIntegerLinearValuesWithinTolerance() = runBlocking {
        val model = ConstraintProgrammingModel("mip-integrality-tolerance")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            model.addConstraint(
                ConstraintProgrammingConstraint.greaterOrEqual(
                    ConstraintProgrammingExpression.Variable(x),
                    Int64.one
                ).value!!
            )
            // CPLEX may return 0.9999999999999574 for a binary variable within its integrality tolerance. /
            // CPLEX 可在整性容差内对二元变量返回 0.9999999999999574。
            val linear = RecordingLinearSolver(feasibleValues = listOf(Flt64(0.9999999999999574)))
            val output = MipBackedConstraintProgrammingSolver(linear).solve(model)
            val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(
                assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(output).value
            )
            assertEquals(Int64.one, feasible.solution.value(x).value)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldRejectNonIntegralLinearValuesBeyondTolerance() = runBlocking {
        val model = ConstraintProgrammingModel("mip-integrality-tolerance-reject")
        try {
            val x = fuookami.ospf.kotlin.core.variable.IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 1).value!!)
            val linear = RecordingLinearSolver(feasibleValues = listOf(Flt64(0.5)))
            val result = MipBackedConstraintProgrammingSolver(linear).solve(model)
            val failure = assertIs<Failed<*, *, *>>(result)
            assertEquals(ErrorCode.ORSolutionInvalid, failure.error.code)
            assertTrue(failure.error.message?.contains("not integral") == true)
        } finally {
            model.close()
        }
    }

    @Test
    fun shouldValidateAndRestoreOptionalIntervalHints() = runBlocking {
        val model = ConstraintProgrammingModel("mip-interval-hint")
        try {
            val start = fuookami.ospf.kotlin.core.variable.IntVar("hint-start")
            val end = fuookami.ospf.kotlin.core.variable.IntVar("hint-end")
            val present = fuookami.ospf.kotlin.core.variable.BinVar("hint-present")
            model.registerVariable(start, IntegerDomain.interval(0, 5).value!!)
            model.registerVariable(end, IntegerDomain.interval(0, 5).value!!)
            model.registerVariable(present, IntegerDomain.boolean)
            val interval = IntervalVariable.fixed(
                id = IntervalId("hinted"),
                start = ConstraintProgrammingExpression.Variable(start),
                size = Int64(2),
                end = ConstraintProgrammingExpression.Variable(end),
                presence = BooleanLiteral(present)
            ).value!!
            model.registerInterval(interval)

            val session = assertIs<ConstraintProgrammingSession>(
                MipBackedConstraintProgrammingSolver(HintEchoLinearSolver()).createSession(model).value
            )
            try {
                val output = assertIs<ConstraintProgrammingFeasibleOutput>(
                    assertIs<fuookami.ospf.kotlin.utils.functional.Ok<*, *, *>>(
                        session.solve(
                            hints = ConstraintProgrammingSolution(
                                intervals = mapOf(
                                    IntervalId("hinted") to IntervalValue(
                                        start = Int64(1),
                                        size = Int64(2),
                                        end = Int64(3),
                                        present = true
                                    )
                                )
                            )
                        )
                    ).value
                )
                assertEquals(
                    IntervalValue(Int64(1), Int64(2), Int64(3), present = true),
                    output.solution.interval(IntervalId("hinted")).value
                )
            } finally {
                session.close()
            }
        } finally {
            model.close()
        }
    }
}

private class RecordingLinearSolver(
    private val unknown: Boolean = false,
    private val infeasibleFailure: Boolean = false,
    private val backendFailure: Boolean = false,
    private val failureCode: ErrorCode? = null,
    private val throwFailure: Throwable? = null,
    private val feasibleValues: List<Flt64>? = null,
    private val afterSolve: () -> Unit = {}
) : LinearSolver {
    override val config: SolverConfig = SolverConfig()
    override val name: String = "recording-mip"
    override val descriptor = SolverDescriptor(
        solverId = name,
        backendName = name,
        capabilities = SolverCapabilities(
            modelTypes = setOf(SolverModelType.MIP),
            warmStart = true,
            interrupt = true
        )
    )
    var solveCalls: Int = 0
    var sawHint: Boolean = false
    var lastSolveOptions: LinearSolverSolveOptions? = null

    override suspend fun solveReport(
        model: LinearTriadModelView,
        options: LinearSolverSolveOptions
    ): Ret<SolveReport<Flt64>> {
        lastSolveOptions = options
        val result = solveReport(model, options.progressContext)
        afterSolve()
        return result
    }

    override suspend fun solveReport(
        model: LinearTriadModelView,
        progressContext: fuookami.ospf.kotlin.core.solver.progress.SolverProgressContext?
    ): Ret<SolveReport<Flt64>> {
        ++solveCalls
        sawHint = sawHint || model.variables.any { it.initialResult == Flt64(2) }
        throwFailure?.let { throw it }
        failureCode?.let { return Failed(it, "reported failure $it") }
        if (infeasibleFailure) {
            return Failed(ErrorCode.ORModelInfeasible, "reported infeasible")
        }
        if (backendFailure) {
            return ok(
                SolveReport(
                    problemStatus = ProblemStatus.Unknown,
                    terminationReason = TerminationReason.BackendFailure,
                    solutionPresence = SolutionPresence.None
                )
            )
        }
        if (unknown) {
            return ok(
                SolveReport(
                    problemStatus = ProblemStatus.Unknown,
                    terminationReason = TerminationReason.TimeLimit,
                    solutionPresence = SolutionPresence.None
                )
            )
        }
        if (model.constraints.names.any { it.startsWith("cp-assumption") }) {
            return ok(
                SolveReport(
                    problemStatus = ProblemStatus.Infeasible,
                    terminationReason = TerminationReason.Completed,
                    solutionPresence = SolutionPresence.None,
                    proof = SolveProof(fuookami.ospf.kotlin.core.solver.report.ProofStatus.Verified)
                )
            )
        }
        return ok(
            SolveReport(
                problemStatus = ProblemStatus.Feasible,
                terminationReason = TerminationReason.Completed,
                solutionPresence = SolutionPresence.Optimal,
                solution = SolveSolution(
                    values = feasibleValues ?: model.variables.indices.map { index -> if (index == 0) Flt64(4) else Flt64.zero },
                    objective = Flt64(4)
                ),
                proof = SolveProof(fuookami.ospf.kotlin.core.solver.report.ProofStatus.Verified)
            )
        )
    }

    override suspend fun invoke(
        model: LinearTriadModelView,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<SolveReport<Flt64>> {
        error("solveReport is the test boundary")
    }

    override suspend fun invoke(
        model: LinearTriadModelView,
        solutionAmount: UInt64,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<Pair<SolveReport<Flt64>, List<List<Flt64>>>> {
        error("solveReport is the test boundary")
    }
}

private class HintEchoLinearSolver(
    private val modelTypes: Set<SolverModelType> = setOf(SolverModelType.MIP)
) : LinearSolver {
    override val config: SolverConfig = SolverConfig()
    override val name: String = "hint-echo-mip"
    override val descriptor = SolverDescriptor(
        solverId = name,
        backendName = name,
        capabilities = SolverCapabilities(modelTypes = modelTypes, warmStart = true)
    )

    override suspend fun solveReport(
        model: LinearTriadModelView,
        progressContext: fuookami.ospf.kotlin.core.solver.progress.SolverProgressContext?
    ): Ret<SolveReport<Flt64>> {
        return ok(
            SolveReport(
                problemStatus = ProblemStatus.Feasible,
                terminationReason = TerminationReason.Completed,
                solutionPresence = SolutionPresence.Optimal,
                solution = SolveSolution(
                    values = model.variables.map { it.initialResult ?: Flt64.zero }
                ),
                proof = SolveProof(fuookami.ospf.kotlin.core.solver.report.ProofStatus.Verified)
            )
        )
    }

    override suspend fun invoke(
        model: LinearTriadModelView,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<SolveReport<Flt64>> {
        error("solveReport is the test boundary")
    }

    override suspend fun invoke(
        model: LinearTriadModelView,
        solutionAmount: UInt64,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<Pair<SolveReport<Flt64>, List<List<Flt64>>>> {
        error("solveReport is the test boundary")
    }
}

private class LargeObjectiveLinearSolver(
    private val exactObjective: Long
) : LinearSolver {
    override val config: SolverConfig = SolverConfig()
    override val name: String = "large-objective-mip"
    override val descriptor = SolverDescriptor(
        solverId = name,
        backendName = name,
        capabilities = SolverCapabilities(modelTypes = setOf(SolverModelType.MIP))
    )

    override suspend fun solveReport(
        model: LinearTriadModelView,
        progressContext: fuookami.ospf.kotlin.core.solver.progress.SolverProgressContext?
    ): Ret<SolveReport<Flt64>> {
        return ok(
            SolveReport(
                problemStatus = ProblemStatus.Feasible,
                terminationReason = TerminationReason.Completed,
                solutionPresence = SolutionPresence.Optimal,
                solution = SolveSolution(
                    values = model.variables.map { Flt64.one },
                    objective = Flt64(exactObjective.toDouble())
                ),
                proof = SolveProof(fuookami.ospf.kotlin.core.solver.report.ProofStatus.Verified)
            )
        )
    }

    override suspend fun invoke(
        model: LinearTriadModelView,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<SolveReport<Flt64>> {
        error("solveReport is the test boundary")
    }

    override suspend fun invoke(
        model: LinearTriadModelView,
        solutionAmount: UInt64,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<Pair<SolveReport<Flt64>, List<List<Flt64>>>> {
        error("solveReport is the test boundary")
    }
}
