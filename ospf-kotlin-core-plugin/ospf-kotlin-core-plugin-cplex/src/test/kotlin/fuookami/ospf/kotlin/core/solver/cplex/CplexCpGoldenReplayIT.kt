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
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingInfeasibleOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.report.ObjectiveId
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolutionPresence
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.utils.functional.Ok

/**
 * SCP-010 CPLEX MIP-backed CP golden/replay matrix: two independent solves of the same snapshot must
 * preserve state, objective, solution, proof and model/configuration/solver fingerprints. /
 * SCP-010 CPLEX MIP-backed CP golden/replay 矩阵：同一快照的两次独立求解必须保持状态、目标、解、proof 与
 * model/configuration/solver 指纹一致。
 */
class CplexCpGoldenReplayIT {
    private fun feasibleModel(): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("cplex-cp-golden-feasible", ObjectCategory.Minimum)
        val x = IntVar("x")
        val y = IntVar("y")
        model.registerVariable(x, IntegerDomain.interval(0, 2).value!!)
        model.registerVariable(y, IntegerDomain.interval(0, 2).value!!)
        model.addConstraint(
            ConstraintProgrammingConstraint.greaterOrEqual(
                ConstraintProgrammingExpression.linear(
                    listOf(
                        ConstraintProgrammingExpression.Term(x, Int64.one),
                        ConstraintProgrammingExpression.Term(y, Int64.one)
                    )
                ).value!!,
                Int64(2L)
            ).value!!,
            id = "x+y>=2"
        )
        model.minimize(
            ConstraintProgrammingExpression.linear(
                listOf(
                    ConstraintProgrammingExpression.Term(x, Int64(2L)),
                    ConstraintProgrammingExpression.Term(y, Int64(3L))
                )
            ).value!!,
            id = ObjectiveId("2x+3y")
        )
        return model
    }

    private fun infeasibleModel(): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("cplex-cp-golden-infeasible", ObjectCategory.Minimum)
        val x = IntVar("x")
        model.registerVariable(x, IntegerDomain.interval(0, 2).value!!)
        model.addConstraint(
            ConstraintProgrammingConstraint.greaterOrEqual(
                ConstraintProgrammingExpression.Variable(x),
                Int64.one
            ).value!!,
            id = "x>=1"
        )
        model.addConstraint(
            ConstraintProgrammingConstraint.lessOrEqual(
                ConstraintProgrammingExpression.Variable(x),
                Int64.zero
            ).value!!,
            id = "x<=0"
        )
        return model
    }

    private suspend fun solve(model: ConstraintProgrammingModel): ConstraintProgrammingSolverOutput {
        val result = MipBackedConstraintProgrammingSolver(CplexLinearSolver()).solve(model)
        return assertIs<Ok<*, *, *>>(result).value as ConstraintProgrammingSolverOutput
    }

    @Test
    fun cplexFeasibleCpGoldenReplayPreservesStateObjectiveAndFingerprints() = runBlocking {
        val model = feasibleModel()
        try {
            val first = assertIs<ConstraintProgrammingFeasibleOutput>(solve(model))
            val second = assertIs<ConstraintProgrammingFeasibleOutput>(solve(model))
            assertEquals(SolverStatus.Optimal, first.status)
            assertEquals(SolverStatus.Optimal, second.status)
            assertEquals(Int64(4L), first.exactObjective)
            assertEquals(first.exactObjective, second.exactObjective)
            assertEquals(first.bestBound, second.bestBound)
            assertEquals(first.proofStatus, second.proofStatus)
            assertTrue(
                first.proofStatus == ProofStatus.Claimed || first.proofStatus == ProofStatus.Verified,
                "golden optimal proof must be Claimed or Verified, got ${first.proofStatus}"
            )
            assertEquals(first.solution.values, second.solution.values)
            val firstReport = assertNotNull(first.report)
            val secondReport = assertNotNull(second.report)
            assertEquals(ProblemStatus.Feasible, firstReport.problemStatus)
            assertEquals(TerminationReason.Completed, firstReport.terminationReason)
            assertEquals(SolutionPresence.Optimal, firstReport.solutionPresence)
            assertEquals(firstReport.problemStatus, secondReport.problemStatus)
            assertEquals(firstReport.terminationReason, secondReport.terminationReason)
            assertEquals(firstReport.solutionPresence, secondReport.solutionPresence)
            assertEquals(firstReport.fingerprints, secondReport.fingerprints)
            assertNotNull(firstReport.fingerprints?.model)
            assertNotNull(firstReport.fingerprints?.configuration)
            assertNotNull(firstReport.fingerprints?.solver)
            assertEquals(firstReport.provenance?.descriptor, secondReport.provenance?.descriptor)
            assertEquals("cplex-mip", firstReport.provenance?.descriptor?.solverId)
        } finally {
            model.close()
        }
    }

    @Test
    fun cplexInfeasibleCpGoldenReplayPreservesStateProofAndFingerprints() = runBlocking {
        val model = infeasibleModel()
        try {
            val first = assertIs<ConstraintProgrammingInfeasibleOutput>(solve(model))
            val second = assertIs<ConstraintProgrammingInfeasibleOutput>(solve(model))
            assertEquals(first.proofStatus, second.proofStatus)
            assertTrue(
                first.proofStatus == ProofStatus.Claimed || first.proofStatus == ProofStatus.Verified,
                "golden infeasible proof must be Claimed or Verified, got ${first.proofStatus}"
            )
            val firstReport = assertNotNull(first.report)
            val secondReport = assertNotNull(second.report)
            assertEquals(ProblemStatus.Infeasible, firstReport.problemStatus)
            assertEquals(TerminationReason.Completed, firstReport.terminationReason)
            assertEquals(SolutionPresence.None, firstReport.solutionPresence)
            assertTrue(firstReport.solution == null)
            assertEquals(firstReport.problemStatus, secondReport.problemStatus)
            assertEquals(firstReport.fingerprints, secondReport.fingerprints)
            assertEquals(firstReport.provenance?.descriptor, secondReport.provenance?.descriptor)
        } finally {
            model.close()
        }
    }
}
