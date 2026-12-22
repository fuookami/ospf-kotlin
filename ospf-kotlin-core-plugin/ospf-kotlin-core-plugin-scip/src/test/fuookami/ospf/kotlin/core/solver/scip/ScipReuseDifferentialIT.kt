package fuookami.ospf.kotlin.core.solver.scip

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.math.algebra.number.Flt64
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.BooleanLiteral
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.solver.config.SCIPSolverConfig
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSession
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolution
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingInfeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingUnknownOutput
import fuookami.ospf.kotlin.core.solver.report.ConstraintId
import fuookami.ospf.kotlin.core.solver.report.ObjectiveId
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolveHandle
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.solver.report.VariableId
import fuookami.ospf.kotlin.core.variable.BinVar
import fuookami.ospf.kotlin.core.variable.IntVar

/**
 * J910 differential: plugin-internal original-model reuse versus a fresh rebuild on the same
 * snapshot/options/assumptions/fixedValues/hints. Compares output type, status, objective, solution
 * values (stable VariableId order), best bound, gap, proof, conflict, diagnostics, fingerprints,
 * provenance and node count; cancellation and reoptimization capability boundaries are checked
 * separately. /
 * J910 差分：插件内部 original-model reuse 与同 snapshot/options/assumptions/fixedValues/hints 的全新
 * rebuild 对比。比较输出类型、状态、目标、解值（稳定 VariableId 顺序）、best bound、gap、proof、conflict、
 * diagnostics、fingerprints、provenance 与节点数；取消与 reoptimization 能力边界另见用例。
 */
class ScipReuseDifferentialIT {
    private class Fixture : AutoCloseable {
        val model = ConstraintProgrammingModel("scip-reuse-diff", ObjectCategory.Maximum)
        val x = IntVar("x")
        val y = IntVar("y")

        init {
            model.registerVariable(x, IntegerDomain.interval(0, 10).value!!)
            model.registerVariable(y, IntegerDomain.interval(0, 10).value!!)
            model.addConstraint(
                ConstraintProgrammingConstraint.lessOrEqual(
                    ConstraintProgrammingExpression.linear(
                        listOf(
                            ConstraintProgrammingExpression.Term(x, Int64.one),
                            ConstraintProgrammingExpression.Term(y, Int64.one)
                        )
                    ).value!!,
                    Int64(4)
                ).value!!,
                id = ConstraintId("c1")
            )
            model.addConstraint(
                ConstraintProgrammingConstraint.lessOrEqual(
                    ConstraintProgrammingExpression.linear(
                        listOf(
                            ConstraintProgrammingExpression.Term(x, Int64.one),
                            ConstraintProgrammingExpression.Term(y, Int64(3))
                        )
                    ).value!!,
                    Int64(6)
                ).value!!,
                id = ConstraintId("c2")
            )
            model.maximize(
                ConstraintProgrammingExpression.linear(
                    listOf(
                        ConstraintProgrammingExpression.Term(x, Int64(3)),
                        ConstraintProgrammingExpression.Term(y, Int64(2))
                    )
                ).value!!,
                id = ObjectiveId("profit")
            )
        }

        override fun close() {
            model.close()
        }
    }

    private fun infeasibleBoundModel(): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("scip-reuse-diff-infeasible", ObjectCategory.Minimum)
        val value = IntVar("bounded-value")
        model.registerVariable(value, IntegerDomain.interval(1, 3).value!!)
        model.addConstraint(
            ConstraintProgrammingConstraint.lessOrEqual(
                ConstraintProgrammingExpression.Variable(value),
                Int64.zero
            ).value!!,
            id = ConstraintId("force-at-most-zero")
        )
        return model
    }

    private suspend fun freshSessionSolve(
        solver: ScipConstraintProgrammingSolver,
        model: ConstraintProgrammingModel,
        options: ConstraintProgrammingSolveOptions,
        assumptions: List<BooleanLiteral> = emptyList(),
        fixedValues: Map<VariableId, Int64> = emptyMap(),
        hints: ConstraintProgrammingSolution? = null
    ): ConstraintProgrammingSolverOutput {
        val session = assertIs<Ok<*, *, *>>(solver.createSession(model, options)).value as ConstraintProgrammingSession
        try {
            return assertIs<ConstraintProgrammingSolverOutput>(
                assertIs<Ok<*, *, *>>(session.solve(assumptions, fixedValues, hints)).value
            )
        } finally {
            session.close()
        }
    }

    private fun compareOutputs(
        label: String,
        reuse: ConstraintProgrammingSolverOutput,
        rebuild: ConstraintProgrammingSolverOutput,
        compareNodes: Boolean = true
    ) {
        assertEquals(rebuild::class, reuse::class, "$label: output type")
        val reuseReport = assertNotNull(reuse.report, "$label: reuse report")
        val rebuildReport = assertNotNull(rebuild.report, "$label: rebuild report")
        assertEquals(rebuildReport.problemStatus, reuseReport.problemStatus, "$label: problemStatus")
        assertEquals(rebuildReport.terminationReason, reuseReport.terminationReason, "$label: terminationReason")
        assertEquals(rebuildReport.solutionPresence, reuseReport.solutionPresence, "$label: solutionPresence")
        assertEquals(rebuildReport.proof, reuseReport.proof, "$label: proof")
        assertEquals(rebuildReport.diagnostics, reuseReport.diagnostics, "$label: diagnostics")
        assertEquals(rebuildReport.fingerprints, reuseReport.fingerprints, "$label: fingerprints")
        assertEquals(rebuildReport.statistics?.bestBound, reuseReport.statistics?.bestBound, "$label: bestBound")
        assertEquals(rebuildReport.statistics?.gap, reuseReport.statistics?.gap, "$label: gap")
        if (compareNodes) {
            assertEquals(rebuildReport.statistics?.nodes, reuseReport.statistics?.nodes, "$label: nodes")
        }
        // Stable public identity: report solution values keep snapshot VariableId order. /
        // 稳定公共身份：报告解值保持 snapshot VariableId 顺序。
        assertEquals(rebuildReport.solution?.values, reuseReport.solution?.values, "$label: report solution values")
        assertEquals(rebuildReport.solution?.objective, reuseReport.solution?.objective, "$label: report objective")
        assertEquals(rebuildReport.provenance?.nativeVersion, reuseReport.provenance?.nativeVersion, "$label: nativeVersion")
        assertEquals(rebuildReport.provenance?.effectiveParameters, reuseReport.provenance?.effectiveParameters, "$label: effectiveParameters")
        assertEquals(rebuildReport.provenance?.threadCount, reuseReport.provenance?.threadCount, "$label: threadCount")
        assertEquals(rebuildReport.provenance?.randomSeed, reuseReport.provenance?.randomSeed, "$label: randomSeed")
        assertEquals(rebuildReport.provenance?.deterministic, reuseReport.provenance?.deterministic, "$label: deterministic")
        assertEquals(rebuildReport.provenance?.environmentSummary, reuseReport.provenance?.environmentSummary, "$label: environmentSummary")
        when (reuse) {
            is ConstraintProgrammingFeasibleOutput -> {
                val expected = assertIs<ConstraintProgrammingFeasibleOutput>(rebuild)
                assertEquals(expected.status, reuse.status, "$label: status")
                assertEquals(expected.exactObjective, reuse.exactObjective, "$label: exactObjective")
                assertEquals(expected.objective, reuse.objective, "$label: objective")
                assertEquals(expected.bestBound, reuse.bestBound, "$label: bestBound field")
                assertEquals(expected.proofStatus, reuse.proofStatus, "$label: proofStatus")
                assertEquals(expected.solution.values, reuse.solution.values, "$label: solution values")
                assertEquals(expected.solution.intervals, reuse.solution.intervals, "$label: solution intervals")
            }

            is ConstraintProgrammingInfeasibleOutput -> {
                val expected = assertIs<ConstraintProgrammingInfeasibleOutput>(rebuild)
                assertEquals(expected.proofStatus, reuse.proofStatus, "$label: proofStatus")
                assertEquals(expected.conflict, reuse.conflict, "$label: conflict")
            }

            is ConstraintProgrammingUnknownOutput -> {
                val expected = assertIs<ConstraintProgrammingUnknownOutput>(rebuild)
                assertEquals(expected.terminationReason, reuse.terminationReason, "$label: terminationReason field")
            }
        }
    }

    private fun diagnosticsOf(session: ConstraintProgrammingSession): ScipConstraintProgrammingSessionDiagnostics {
        return assertIs<ScipConstraintProgrammingSessionDiagnosticSource>(session).diagnostics()
    }

    @Test
    fun optimalReuseWithHintsMatchesFreshRebuild() = runBlocking {
        val fixture = Fixture()
        try {
            val solver = ScipConstraintProgrammingSolver()
            val options = ConstraintProgrammingSolveOptions(
                logEnabled = false,
                deterministic = true,
                backendConfiguration = SCIPSolverConfig(presolve = false)
            )
            val session = assertIs<Ok<*, *, *>>(solver.createSession(fixture.model, options)).value as ConstraintProgrammingSession
            try {
                val first = assertIs<ConstraintProgrammingSolverOutput>(
                    assertIs<Ok<*, *, *>>(session.solve()).value
                )
                compareOutputs(
                    "first",
                    first,
                    freshSessionSolve(solver, fixture.model, options)
                )
                val xId = VariableId("${fixture.x.identifier}:${fixture.x.index}")
                val yId = VariableId("${fixture.y.identifier}:${fixture.y.index}")
                val hintA = ConstraintProgrammingSolution(values = mapOf(xId to Int64(3), yId to Int64.zero))
                val hintB = ConstraintProgrammingSolution(values = mapOf(xId to Int64(2), yId to Int64.one))
                val second = assertIs<ConstraintProgrammingSolverOutput>(
                    assertIs<Ok<*, *, *>>(session.solve(hints = hintA)).value
                )
                compareOutputs("hintA", second, freshSessionSolve(solver, fixture.model, options, hints = hintA))
                val third = assertIs<ConstraintProgrammingSolverOutput>(
                    assertIs<Ok<*, *, *>>(session.solve(hints = hintB)).value
                )
                compareOutputs("hintB", third, freshSessionSolve(solver, fixture.model, options, hints = hintB))
                val reuseDiagnostics = diagnosticsOf(session)
                assertEquals(2, reuseDiagnostics.nativeModelReuseCount, "hint-only solves must reuse the compiled model")
                assertEquals(1, assertNotNull(reuseDiagnostics.registry).generation)
                assertEquals(ScipConstraintProgrammingSessionState.Solved, reuseDiagnostics.state)
            } finally {
                session.close()
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun fixedValuesRebuildMatchesFreshRebuildAndNextSolveReuses() = runBlocking {
        val fixture = Fixture()
        try {
            val solver = ScipConstraintProgrammingSolver()
            val options = ConstraintProgrammingSolveOptions(
                logEnabled = false,
                deterministic = true,
                backendConfiguration = SCIPSolverConfig(presolve = false)
            )
            val xId = VariableId("${fixture.x.identifier}:${fixture.x.index}")
            val fixed = mapOf(xId to Int64.one)
            val session = assertIs<Ok<*, *, *>>(solver.createSession(fixture.model, options)).value as ConstraintProgrammingSession
            try {
                assertIs<Ok<*, *, *>>(session.solve()).value
                val rebuilt = assertIs<ConstraintProgrammingSolverOutput>(
                    assertIs<Ok<*, *, *>>(session.solve(fixedValues = fixed)).value
                )
                compareOutputs(
                    "fixedValues rebuild",
                    rebuilt,
                    freshSessionSolve(solver, fixture.model, options, fixedValues = fixed)
                )
                val reused = assertIs<ConstraintProgrammingSolverOutput>(
                    assertIs<Ok<*, *, *>>(session.solve(fixedValues = fixed)).value
                )
                compareOutputs(
                    "fixedValues reuse",
                    reused,
                    freshSessionSolve(solver, fixture.model, options, fixedValues = fixed)
                )
                val diagnostics = diagnosticsOf(session)
                assertEquals(1, diagnostics.nativeModelReuseCount, "only the repeated fixedValues solve may reuse")
                assertEquals(2, assertNotNull(diagnostics.registry).generation)
            } finally {
                session.close()
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun infeasibleConflictReuseAndShrinkRebuildMatchFreshRebuild() = runBlocking {
        val model = infeasibleBoundModel()
        try {
            val solver = ScipConstraintProgrammingSolver()
            // No shrink: infeasible solve keeps the native model, so the repeated solve reuses and
            // must produce the same conflict/diagnostics/proof as a fresh rebuild. /
            // 不 shrink：不可行求解保留原生模型，重复 solve 复用且 conflict/diagnostics/proof 与全新 rebuild 一致。
            val noShrinkOptions = ConstraintProgrammingSolveOptions(
                logEnabled = false,
                deterministic = true,
                collectConflict = true,
                shrinkConflict = false
            )
            val noShrinkSession = assertIs<Ok<*, *, *>>(solver.createSession(model, noShrinkOptions)).value as ConstraintProgrammingSession
            try {
                val first = assertIs<Ok<*, *, *>>(noShrinkSession.solve()).value
                assertIs<ConstraintProgrammingInfeasibleOutput>(first)
                val second = assertIs<ConstraintProgrammingSolverOutput>(
                    assertIs<Ok<*, *, *>>(noShrinkSession.solve()).value
                )
                compareOutputs(
                    "infeasible no-shrink",
                    second,
                    freshSessionSolve(solver, model, noShrinkOptions)
                )
                assertIs<ConstraintProgrammingInfeasibleOutput>(second)
                assertEquals(1, diagnosticsOf(noShrinkSession).nativeModelReuseCount)
            } finally {
                noShrinkSession.close()
            }

            // Shrink: shrinkConflict closes the native model, so the repeated solve rebuilds and
            // must still match a fresh rebuild field by field. /
            // shrink：shrinkConflict 关闭原生模型，重复 solve 重建，仍须逐字段匹配全新 rebuild。
            val shrinkOptions = ConstraintProgrammingSolveOptions(
                logEnabled = false,
                deterministic = true,
                collectConflict = true,
                shrinkConflict = true
            )
            val shrinkSession = assertIs<Ok<*, *, *>>(solver.createSession(model, shrinkOptions)).value as ConstraintProgrammingSession
            try {
                val first = assertIs<Ok<*, *, *>>(shrinkSession.solve()).value
                val second = assertIs<Ok<*, *, *>>(shrinkSession.solve()).value
                val infeasible = assertIs<ConstraintProgrammingInfeasibleOutput>(second)
                assertEquals(ProofStatus.Verified, infeasible.proofStatus)
                compareOutputs("infeasible shrink", second, freshSessionSolve(solver, model, shrinkOptions))
                assertIs<ConstraintProgrammingInfeasibleOutput>(first)
                assertEquals(0, diagnosticsOf(shrinkSession).nativeModelReuseCount)
                assertEquals(2, assertNotNull(diagnosticsOf(shrinkSession).registry).generation)
            } finally {
                shrinkSession.close()
            }
        } finally {
            model.close()
        }
    }

    @Test
    fun assumptionConflictReuseAndShrinkMatchFreshRebuild() = runBlocking {
        val model = ConstraintProgrammingModel("scip-reuse-diff-assumption", ObjectCategory.Minimum)
        val required = BinVar("required")
        val redundant = BinVar("redundant")
        model.registerVariable(required, IntegerDomain.boolean)
        model.registerVariable(redundant, IntegerDomain.boolean)
        model.addConstraint(
            ConstraintProgrammingConstraint.equal(
                ConstraintProgrammingExpression.Variable(required),
                Int64.zero
            ).value!!,
            id = ConstraintId("force-required-zero")
        )
        try {
            val solver = ScipConstraintProgrammingSolver()
            val assumptions = listOf(BooleanLiteral(required), BooleanLiteral(redundant))
            for (shrink in listOf(false, true)) {
                val options = ConstraintProgrammingSolveOptions(
                    logEnabled = false,
                    deterministic = true,
                    collectConflict = true,
                    shrinkConflict = shrink
                )
                val session = assertIs<Ok<*, *, *>>(solver.createSession(model, options)).value as ConstraintProgrammingSession
                try {
                    val first = assertIs<Ok<*, *, *>>(session.solve(assumptions = assumptions)).value
                    val second = assertIs<Ok<*, *, *>>(session.solve(assumptions = assumptions)).value
                    val infeasible = assertIs<ConstraintProgrammingInfeasibleOutput>(second)
                    val conflict = assertNotNull(infeasible.conflict)
                    assertEquals(ProofStatus.Verified, infeasible.proofStatus)
                    if (shrink) {
                        assertEquals(listOf(BooleanLiteral(required)), conflict.assumptions)
                    }
                    compareOutputs(
                        "assumption shrink=$shrink",
                        second,
                        freshSessionSolve(solver, model, options, assumptions = assumptions)
                    )
                    assertIs<ConstraintProgrammingInfeasibleOutput>(first)
                } finally {
                    session.close()
                }
            }
        } finally {
            model.close()
        }
    }

    @Test
    fun preCancelledReuseSessionMatchesFreshRebuildAndReoptimizationStaysObjectiveOnly() = runBlocking {
        val fixture = Fixture()
        try {
            val handle = SolveHandle.create()
            handle.cancel()
            val options = ConstraintProgrammingSolveOptions(
                logEnabled = false,
                deterministic = true,
                cancellationToken = handle.token,
                backendConfiguration = SCIPSolverConfig(presolve = false)
            )
            val solver = ScipConstraintProgrammingSolver()
            val session = assertIs<Ok<*, *, *>>(solver.createSession(fixture.model, options)).value as ConstraintProgrammingSession
            try {
                val reuseOutput = assertIs<Ok<*, *, *>>(session.solve()).value
                val rebuildOutput = freshSessionSolve(solver, fixture.model, options)
                val unknown = assertIs<ConstraintProgrammingUnknownOutput>(reuseOutput)
                assertEquals(TerminationReason.Cancelled, unknown.terminationReason)
                // Pre-cancel returns before any native model exists; both reuse and rebuild produce
                // the same Unknown(Cancelled) output without a report. /
                // 预取消在任何原生模型创建前返回；reuse 与 rebuild 均产生相同的 Unknown(Cancelled) 输出且无 report。
                val rebuiltUnknown = assertIs<ConstraintProgrammingUnknownOutput>(rebuildOutput)
                assertEquals(rebuildOutput::class, reuseOutput::class)
                assertEquals(rebuiltUnknown.terminationReason, unknown.terminationReason)
                assertEquals(rebuildOutput.report, reuseOutput.report)
                val diagnostics = diagnosticsOf(session)
                assertEquals(ScipConstraintProgrammingSessionState.Interrupted, diagnostics.state)
                assertEquals(0, diagnostics.nativeModelReuseCount)
            } finally {
                session.close()
            }

            // J908/J910 reoptimization boundary: the plugin's solve path never enables reoptimization;
            // the runtime probe declares only objective-only reoptimization (bounds/constraints false),
            // so reuse differential is the only applicable reuse/reoptimization differential here. /
            // J908/J910 reoptimization 边界：插件 solve 路径从不启用 reoptimization；运行时探测只声明
            // objective-only（bounds/constraints 为 false），因此本差分只覆盖 reuse。
            val assessment = ScipBindingCapabilityAssessmentProvider.current()
            assertTrue(assessment.reoptimizationObjectiveOnly)
            assertTrue(!assessment.reoptimizationBounds)
            assertTrue(!assessment.reoptimizationConstraints)
            assertTrue(!assessment.conflictGraph)
            assertTrue(!assessment.nativeResume)
        } finally {
            fixture.close()
        }
    }
}
