package fuookami.ospf.kotlin.core.solver.cplex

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
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolutionPresence
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Ok

/**
 * SCP-208 numerical-safety regression: the feasible band model `A*x + y >= A`, `A*x + y <= A+1`,
 * x,y∈[0,2], min y has the exact optimum (1,0)/0. At A=9e15 (near the exact Flt64 integer limit)
 * COPT / CPLEX row scaling rounded away the 1/A gap and reported `Infeasible` with `Verified`
 * proof. The core lowerer now rejects values above ±1e12 structurally; A=1e12 remains solvable.
 *
 * SCP-208 数值安全回归：可行 band 模型 `A*x + y >= A`、`A*x + y <= A+1`（x,y∈[0,2]，min y）精确最优为
 * (1,0)/0。A=9e15（接近 Flt64 精确整数上限）时 COPT/CPLEX 行缩放抹掉 1/A 差异并给出 `Infeasible` +
 * `Verified`。core lowerer 现在对超过 ±1e12 的输入结构化拒绝；A=1e12 仍可求解。
 */
class CplexNumericalSafetyIT {
    private fun band(scale: Long): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("cplex-numerical-safety-$scale", ObjectCategory.Minimum)
        val x = IntVar("x")
        val y = IntVar("y")
        model.registerVariable(x, IntegerDomain.interval(0, 2).value!!)
        model.registerVariable(y, IntegerDomain.interval(0, 2).value!!)
        val expression = ConstraintProgrammingExpression.linear(
            listOf(
                ConstraintProgrammingExpression.Term(x, Int64(scale)),
                ConstraintProgrammingExpression.Term(y, Int64.one)
            )
        ).value!!
        model.addConstraint(
            ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64(scale)).value!!,
            id = "A*x+y>=A"
        )
        model.addConstraint(
            ConstraintProgrammingConstraint.lessOrEqual(expression, Int64(scale + 1)).value!!,
            id = "A*x+y<=A+1"
        )
        model.minimize(ConstraintProgrammingExpression.Variable(y))
        return model
    }

    @Test
    fun cplexRejectsNearExactLimitScaleInsteadOfReportingVerifiedInfeasible() = runBlocking {
        val model = band(9_000_000_000_000_000L)
        try {
            val result = MipBackedConstraintProgrammingSolver(CplexLinearSolver())
                .solve(model, ConstraintProgrammingSolveOptions())
            val failure = assertIs<Failed<*, *, *>>(result)
            assertTrue(
                failure.error.message?.contains("数值安全范围") == true,
                "expected numerical-safety rejection, got: ${failure.error.message}"
            )
        } finally {
            model.close()
        }
    }

    @Test
    fun cplexSolvesSafeScaleBandModelToOptimum() = runBlocking {
        val model = band(999_999_999_999L)
        try {
            val result = MipBackedConstraintProgrammingSolver(CplexLinearSolver())
                .solve(model, ConstraintProgrammingSolveOptions())
            val output = assertIs<Ok<*, *, *>>(result).value as ConstraintProgrammingSolverOutput
            val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(output)
            assertEquals(SolverStatus.Optimal, feasible.status)
            assertEquals(Int64(0L), feasible.exactObjective)
            assertTrue(
                feasible.proofStatus == ProofStatus.Claimed || feasible.proofStatus == ProofStatus.Verified,
                "safe-scale optimal proof must be Claimed or Verified, got ${feasible.proofStatus}"
            )
            val report = assertNotNull(feasible.report)
            assertEquals(ProblemStatus.Feasible, report.problemStatus)
            assertEquals(TerminationReason.Completed, report.terminationReason)
            assertEquals(SolutionPresence.Optimal, report.solutionPresence)
        } finally {
            model.close()
        }
    }
}
