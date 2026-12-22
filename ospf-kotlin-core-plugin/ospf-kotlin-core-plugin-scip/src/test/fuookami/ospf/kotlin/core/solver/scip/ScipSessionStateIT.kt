package fuookami.ospf.kotlin.core.solver.scip

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.math.algebra.number.Flt64
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.solver.config.SCIPSolverConfig
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSession
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolution
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingUnknownOutput
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.report.ConstraintId
import fuookami.ospf.kotlin.core.solver.report.ObjectiveId
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.solver.report.VariableId
import fuookami.ospf.kotlin.core.solver.report.SolveHandle
import fuookami.ospf.kotlin.core.variable.BinVar
import fuookami.ospf.kotlin.core.variable.IntVar

/**
 * Lifecycle state machine, stable artifact registry and resource-release evidence for the
 * plugin-internal SCIP CP session. /
 * 插件内部 SCIP CP session 的生命周期状态机、稳定 artifact registry 与资源释放证据。
 */
class ScipSessionStateIT {
    private class Fixture : AutoCloseable {
        val model = ConstraintProgrammingModel("scip-session-state", ObjectCategory.Maximum)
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

    private fun diagnosticsOf(session: ConstraintProgrammingSession): ScipConstraintProgrammingSessionDiagnostics {
        val source = assertIs<ScipConstraintProgrammingSessionDiagnosticSource>(session)
        return source.diagnostics()
    }

    @Test
    fun sessionStateMachineCoversLifecycleAndKeepsStableIdsAcrossRebuilds() = runBlocking {
        val fixture = Fixture()
        try {
            val solver = ScipConstraintProgrammingSolver()
            val session = assertIs<Ok<*, *, *>>(
                solver.createSession(
                    fixture.model,
                    ConstraintProgrammingSolveOptions(
                        logEnabled = false,
                        backendConfiguration = SCIPSolverConfig(presolve = false)
                    )
                )
            ).value as ConstraintProgrammingSession
            try {
                val initial = diagnosticsOf(session)
                assertEquals(ScipConstraintProgrammingSessionState.Created, initial.state)
                assertEquals(listOf(ScipConstraintProgrammingSessionState.Created), initial.stateHistory)
                assertNull(initial.registry)

                val first = assertIs<Ok<*, *, *>>(session.solve()).value
                val feasibleFirst = assertIs<ConstraintProgrammingFeasibleOutput>(first)
                assertEquals(SolverStatus.Optimal, feasibleFirst.status)
                assertEquals(Flt64(12.0), feasibleFirst.bestBound)
                val afterFirst = diagnosticsOf(session)
                assertEquals(ScipConstraintProgrammingSessionState.Solved, afterFirst.state)
                assertEquals(
                    listOf(
                        ScipConstraintProgrammingSessionState.Created,
                        ScipConstraintProgrammingSessionState.Compiled,
                        ScipConstraintProgrammingSessionState.Transformed,
                        ScipConstraintProgrammingSessionState.Solving,
                        ScipConstraintProgrammingSessionState.Solved
                    ),
                    afterFirst.stateHistory
                )
                val firstRegistry = assertNotNull(afterFirst.registry)
                assertEquals(1, firstRegistry.generation)
                assertEquals(setOf("c1", "c2"), firstRegistry.constraintIds)
                assertEquals(1, afterFirst.registryHistory.size)

                val xId = VariableId("${fixture.x.identifier}:${fixture.x.index}")
                val yId = VariableId("${fixture.y.identifier}:${fixture.y.index}")
                val second = assertIs<Ok<*, *, *>>(
                    session.solve(
                        hints = ConstraintProgrammingSolution(
                            values = mapOf(xId to Int64(3), yId to Int64.zero)
                        )
                    )
                ).value
                val feasibleSecond = assertIs<ConstraintProgrammingFeasibleOutput>(second)
                assertEquals(SolverStatus.Optimal, feasibleSecond.status)
                assertEquals(Flt64(12.0), feasibleSecond.bestBound)
                val afterSecond = diagnosticsOf(session)
                assertEquals(ScipConstraintProgrammingSessionState.Solved, afterSecond.state)
                // Same compile inputs (only hints changed): the original model is reused, so the
                // history has no second Compiled entry and the registry generation stays 1. /
                // compile 输入相同（仅 hints 变化）：复用 original model，历史无第二次 Compiled，generation 保持 1。
                assertEquals(
                    listOf(
                        ScipConstraintProgrammingSessionState.Created,
                        ScipConstraintProgrammingSessionState.Compiled,
                        ScipConstraintProgrammingSessionState.Transformed,
                        ScipConstraintProgrammingSessionState.Solving,
                        ScipConstraintProgrammingSessionState.Solved,
                        ScipConstraintProgrammingSessionState.Transformed,
                        ScipConstraintProgrammingSessionState.Solving,
                        ScipConstraintProgrammingSessionState.Solved
                    ),
                    afterSecond.stateHistory
                )
                val secondRegistry = assertNotNull(afterSecond.registry)
                assertEquals(1, secondRegistry.generation)
                assertEquals(1, afterSecond.registryHistory.size)
                assertEquals(1, afterSecond.nativeModelReuseCount)
                assertEquals(firstRegistry, secondRegistry)

                // Different compile inputs (fixedValues) force a rebuild: generation 2, Compiled in
                // the history, stable public IDs across generations. /
                // compile 输入变化（fixedValues）强制重建：generation 2，历史出现 Compiled，跨代公共 ID 稳定。
                val fixed = mapOf(xId to Int64.one)
                val third = assertIs<Ok<*, *, *>>(
                    session.solve(fixedValues = fixed)
                ).value
                val feasibleThird = assertIs<ConstraintProgrammingFeasibleOutput>(third)
                assertEquals(SolverStatus.Optimal, feasibleThird.status)
                assertEquals(Flt64(5.0), feasibleThird.bestBound)
                val afterThird = diagnosticsOf(session)
                assertEquals(
                    listOf(
                        ScipConstraintProgrammingSessionState.Created,
                        ScipConstraintProgrammingSessionState.Compiled,
                        ScipConstraintProgrammingSessionState.Transformed,
                        ScipConstraintProgrammingSessionState.Solving,
                        ScipConstraintProgrammingSessionState.Solved,
                        ScipConstraintProgrammingSessionState.Transformed,
                        ScipConstraintProgrammingSessionState.Solving,
                        ScipConstraintProgrammingSessionState.Solved,
                        ScipConstraintProgrammingSessionState.Compiled,
                        ScipConstraintProgrammingSessionState.Transformed,
                        ScipConstraintProgrammingSessionState.Solving,
                        ScipConstraintProgrammingSessionState.Solved
                    ),
                    afterThird.stateHistory
                )
                val thirdRegistry = assertNotNull(afterThird.registry)
                assertEquals(2, thirdRegistry.generation)
                assertEquals(2, afterThird.registryHistory.size)
                assertEquals(1, afterThird.nativeModelReuseCount)
                assertEquals(firstRegistry.variableIds, thirdRegistry.variableIds)
                assertEquals(firstRegistry.constraintIds, thirdRegistry.constraintIds)
                assertEquals(firstRegistry.intervalIds, thirdRegistry.intervalIds)
                assertEquals(firstRegistry.activationIds, thirdRegistry.activationIds)
                // fixedValues adds a fixed-value auxiliary constraint artifact; the base artifacts
                // and their origin mapping stay stable and are a subset of the rebuilt generation. /
                // fixedValues 会增加固定值辅助约束 artifact；基础 artifact 及其 origin 映射保持稳定，
                // 且为重建后 generation 的子集。
                assertTrue(thirdRegistry.artifactIds.containsAll(firstRegistry.artifactIds))
                assertTrue(thirdRegistry.artifactOrigins.entries.containsAll(firstRegistry.artifactOrigins.entries))
                assertTrue(thirdRegistry.artifactIds.any { it.startsWith("constraint:cp-fixed-") })

                // Same compile inputs again: reuse the generation-2 native model. /
                // compile 输入恢复相同：复用 generation-2 的原生模型。
                val fourth = assertIs<Ok<*, *, *>>(session.solve(fixedValues = fixed)).value
                val feasibleFourth = assertIs<ConstraintProgrammingFeasibleOutput>(fourth)
                assertEquals(SolverStatus.Optimal, feasibleFourth.status)
                assertEquals(Flt64(5.0), feasibleFourth.bestBound)
                val afterFourth = diagnosticsOf(session)
                assertEquals(ScipConstraintProgrammingSessionState.Solved, afterFourth.state)
                assertEquals(2, afterFourth.nativeModelReuseCount)
                assertEquals(2, assertNotNull(afterFourth.registry).generation)
                assertEquals(2, afterFourth.registryHistory.size)
                assertEquals(
                    listOf(
                        ScipConstraintProgrammingSessionState.Transformed,
                        ScipConstraintProgrammingSessionState.Solving,
                        ScipConstraintProgrammingSessionState.Solved
                    ),
                    afterFourth.stateHistory.takeLast(3)
                )

                session.close()
                assertTrue(session.isClosed)
                val closed = diagnosticsOf(session)
                assertEquals(ScipConstraintProgrammingSessionState.Closed, closed.state)
                assertEquals(ScipConstraintProgrammingSessionState.Closed, closed.stateHistory.last())
                session.close()
                assertEquals(closed.stateHistory, diagnosticsOf(session).stateHistory)

                val afterClose = session.solve()
                assertTrue(afterClose is Failed, "closed session must reject solve through Ret")
                assertEquals(ScipConstraintProgrammingSessionState.Closed, diagnosticsOf(session).state)
            } finally {
                session.close()
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun nodeLimitEndsInterruptedAndCloseReleasesTheNativeModel() = runBlocking {
        val model = ConstraintProgrammingModel("scip-session-node-limit", ObjectCategory.Maximum)
        try {
            // Equality subset-sum with large weights and presolve off keeps the root LP fractional
            // and unsolved after one node, so limits/nodes=1 reliably ends with NodeLimit. /
            // 大权重等式子集和与关闭 presolve 使根 LP 分数且 1 个节点内未解出，因此 limits/nodes=1
            // 稳定以 NodeLimit 结束。
            val count = 32
            val variables = List(count) { index -> BinVar("x$index") }
            variables.forEach { variable ->
                model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!)
            }
            val weights = LongArray(count) { index -> 2L * (100000L + ((index * 7919 + 13) % 900000)) }
            val totalWeight = weights.sum()
            model.maximize(
                ConstraintProgrammingExpression.linear(
                    variables.mapIndexed { index, variable ->
                        ConstraintProgrammingExpression.Term(variable, Int64(((index * 37) % 1000 + 1).toLong()))
                    }
                ).value!!,
                id = ObjectiveId("value")
            )
            model.addConstraint(
                ConstraintProgrammingConstraint.equal(
                    ConstraintProgrammingExpression.linear(
                        variables.mapIndexed { index, variable ->
                            ConstraintProgrammingExpression.Term(variable, Int64(weights[index]))
                        }
                    ).value!!,
                    Int64(totalWeight / 2)
                ).value!!,
                id = ConstraintId("subset-half")
            )

            val solver = ScipConstraintProgrammingSolver()
            val session = assertIs<Ok<*, *, *>>(
                solver.createSession(
                    model,
                    ConstraintProgrammingSolveOptions(
                        logEnabled = false,
                        nodeLimit = fuookami.ospf.kotlin.math.algebra.number.UInt64.one,
                        backendConfiguration = SCIPSolverConfig(presolve = false)
                    )
                )
            ).value as ConstraintProgrammingSession
            try {
                val limited = assertIs<ConstraintProgrammingSolverOutput>(
                    assertIs<Ok<*, *, *>>(session.solve()).value
                )
                val reason = limited.report?.terminationReason
                assertEquals(TerminationReason.NodeLimit, reason)
                val limitedDiagnostics = diagnosticsOf(session)
                assertEquals(ScipConstraintProgrammingSessionState.Interrupted, limitedDiagnostics.state)
                assertTrue(limitedDiagnostics.stateHistory.contains(ScipConstraintProgrammingSessionState.Solving))
                assertTrue(limitedDiagnostics.stateHistory.contains(ScipConstraintProgrammingSessionState.Interrupted))
            } finally {
                session.close()
            }
            assertTrue(session.isClosed)
            assertEquals(ScipConstraintProgrammingSessionState.Closed, diagnosticsOf(session).state)

            // A fresh solver with no limit rebuilds the small Fixture model and reaches the optimal
            // status; the interrupted session's state is never reused. /
            // 不限制的新求解器重新构建小型 Fixture 模型并达到最优；不会复用被中断 session 的状态。
            val simple = Fixture()
            try {
                val rebuilt = assertIs<Ok<*, *, *>>(
                    solver.solve(
                        simple.model,
                        ConstraintProgrammingSolveOptions(
                            logEnabled = false,
                            backendConfiguration = SCIPSolverConfig(presolve = false)
                        )
                    )
                ).value
                val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(rebuilt)
                assertEquals(SolverStatus.Optimal, feasible.status)
                assertEquals(Flt64(12.0), feasible.bestBound)
                assertEquals(TerminationReason.Completed, rebuilt.report?.terminationReason)
            } finally {
                simple.close()
            }
        } finally {
            model.close()
        }
    }

    @Test
    fun preCancelledSessionEndsInterruptedAndInvalidNativeParameterReturnsRet() = runBlocking {
        val fixture = Fixture()
        try {
            val handle = SolveHandle.create()
            handle.cancel()
            val solver = ScipConstraintProgrammingSolver()
            val cancelledSession = assertIs<Ok<*, *, *>>(
                solver.createSession(
                    fixture.model,
                    ConstraintProgrammingSolveOptions(
                        logEnabled = false,
                        cancellationToken = handle.token,
                        backendConfiguration = SCIPSolverConfig(presolve = false)
                    )
                )
            ).value as ConstraintProgrammingSession
            try {
                val output = assertIs<Ok<*, *, *>>(cancelledSession.solve()).value
                val unknown = assertIs<ConstraintProgrammingUnknownOutput>(output)
                assertEquals(TerminationReason.Cancelled, unknown.terminationReason)
                val diagnostics = diagnosticsOf(cancelledSession)
                assertEquals(ScipConstraintProgrammingSessionState.Interrupted, diagnostics.state)
                assertEquals(
                    listOf(
                        ScipConstraintProgrammingSessionState.Created,
                        ScipConstraintProgrammingSessionState.Interrupted
                    ),
                    diagnostics.stateHistory
                )
                assertNull(diagnostics.registry)
            } finally {
                cancelledSession.close()
            }
            assertEquals(ScipConstraintProgrammingSessionState.Closed, diagnosticsOf(cancelledSession).state)

            // An invalid native parameter is converted to a structured Ret failure at the adapter
            // boundary and the session stays closable. /
            // 无效原生参数在 adapter 边界转换为结构化 Ret 失败，session 仍可关闭。
            val bad = assertIs<Ok<*, *, *>>(
                solver.createSession(
                    fixture.model,
                    ConstraintProgrammingSolveOptions(
                        logEnabled = false,
                        backendConfiguration = SCIPSolverConfig(
                            presolve = false,
                            nativeParameters = mapOf(
                                "limits/time" to fuookami.ospf.kotlin.core.solver.report.BackendParameterValue.Text("not-a-number")
                            )
                        )
                    )
                )
            ).value as ConstraintProgrammingSession
            try {
                val result = bad.solve()
                assertTrue(result is Failed, "invalid native parameter must fail through Ret")
                assertEquals(ScipConstraintProgrammingSessionState.Created, diagnosticsOf(bad).state)
            } finally {
                bad.close()
            }
            assertEquals(ScipConstraintProgrammingSessionState.Closed, diagnosticsOf(bad).state)
        } finally {
            fixture.close()
        }
    }
}
