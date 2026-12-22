package fuookami.ospf.kotlin.core.solver.cplex

import ilog.cplex.IloCplex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingUnknownOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolutionPresence
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.utils.functional.ok

/**
 * CPLEX native backend-failure evidence for SCP-208: force the CPLEX MIP tree-memory limit
 * (`CPXPARAM_MIP_Limits_TreeMemory`) on a hard knapsack with presolve and heuristics disabled, so the
 * native status is `MemLimInfeas`/`MemLimFeas` and the CP adapter must return a structured
 * `Unknown(BackendFailure)` report (not Infeasible or an exception). The configuration callback is
 * provider-level test setup, not a CP `backendConfiguration` option (which the CP contract rejects). /
 * SCP-208 CPLEX 原生 backend-failure 证据：在关闭预处理/启发式的困难背包上设置
 * `CPXPARAM_MIP_Limits_TreeMemory`，使原生状态为 `MemLimInfeas`/`MemLimFeas`，CP 适配器必须返回结构化
 * `Unknown(BackendFailure)` 报告（不得为 Infeasible 或异常）。配置回调属 provider 级测试设置，
 * 不是 CP `backendConfiguration` 选项（后者被 CP 契约拒绝）。
 */
class CplexBackendFailureIT {
    @Test
    fun cplexTreeMemoryLimitReturnsStructuredBackendFailure() = runBlocking {
        val model = ConstraintProgrammingModel("cplex-memory-limit-backend-failure", ObjectCategory.Maximum)
        try {
            val count = 500
            val variables = (0 until count).map { index ->
                IntVar("x$index").also { variable ->
                    assertTrue(model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!).ok)
                }
            }
            val objective = ConstraintProgrammingExpression.linear(
                variables.mapIndexed { index, variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64(((index * 37) % 97 + 1).toLong()))
                }
            ).value!!
            val weight = ConstraintProgrammingExpression.linear(
                variables.mapIndexed { index, variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64(100_000L + ((index * 7919 + 13) % 900_000).toLong()))
                }
            ).value!!
            val totalWeight = variables.indices.sumOf { index -> 100_000L + ((index * 7919 + 13) % 900_000).toLong() }
            assertTrue(
                model.addConstraint(
                    ConstraintProgrammingConstraint.lessOrEqual(weight, Int64(totalWeight / 2)).value!!
                ).ok
            )
            assertTrue(model.maximize(objective).ok)

            var nativeTerminalStatus: IloCplex.CplexStatus? = null
            var configuredTreeMemory: Double? = null
            var configuredPresolve: Boolean? = null
            var configuredHeuristic: Double? = null
            val callBack = CplexSolverCallBack()
                .configuration { _, cplex, _, _ ->
                    cplex.setParam(IloCplex.Param.Preprocessing.Presolve, false)
                    cplex.setParam(IloCplex.Param.MIP.Strategy.HeuristicEffort, 0.0)
                    cplex.setParam(IloCplex.Param.MIP.Limits.TreeMemory, 1.0)
                    // Safety cap: if the memory limit is not reached, the test fails on the native
                    // status instead of running for an unbounded time. /
                    // 安全上限：若未命中内存限制，测试会在原生状态断言处失败，而不是无限运行。
                    cplex.setParam(IloCplex.Param.TimeLimit, 30.0)
                    configuredPresolve = cplex.getParam(IloCplex.Param.Preprocessing.Presolve)
                    configuredHeuristic = cplex.getParam(IloCplex.Param.MIP.Strategy.HeuristicEffort)
                    configuredTreeMemory = cplex.getParam(IloCplex.Param.MIP.Limits.TreeMemory)
                    ok
                }
                .afterFailure { _, cplex, _, _ ->
                    nativeTerminalStatus = cplex.cplexStatus
                    ok
                }
                .analyzingSolution { _, cplex, _, _ ->
                    nativeTerminalStatus = cplex.cplexStatus
                    ok
                }
            val solver = MipBackedConstraintProgrammingSolver(CplexLinearSolver(callBack = callBack))
            val result = solver.solve(model, ConstraintProgrammingSolveOptions())
            println(
                "cplex-memory-limit nativeStatus=$nativeTerminalStatus treeMemory=$configuredTreeMemory " +
                    "presolve=$configuredPresolve heuristic=$configuredHeuristic result=$result"
            )
            val output = assertIs<ConstraintProgrammingSolverOutput>(
                assertIs<Ok<*, *, *>>(result).value
            )
            val unknown = assertIs<ConstraintProgrammingUnknownOutput>(output)
            assertEquals(TerminationReason.BackendFailure, unknown.terminationReason)
            val report = assertNotNull(unknown.report)
            assertEquals(ProblemStatus.Unknown, report.problemStatus)
            assertEquals(TerminationReason.BackendFailure, report.terminationReason)
            assertEquals(SolutionPresence.None, report.solutionPresence)
            assertEquals(ProofStatus.None, report.proof.status)
            assertTrue(report.solution == null)
            assertTrue(
                nativeTerminalStatus == IloCplex.CplexStatus.MemLimInfeas ||
                    nativeTerminalStatus == IloCplex.CplexStatus.MemLimFeas,
                "expected CPLEX MemLimInfeas/MemLimFeas, got $nativeTerminalStatus"
            )
            assertEquals(1.0, configuredTreeMemory)
            assertEquals(false, configuredPresolve)
            assertEquals(0.0, configuredHeuristic)
        } finally {
            model.close()
        }
    }
}
