package fuookami.ospf.kotlin.core.solver.cplex

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingSolution
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.solver.report.VariableId
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Fatal
import fuookami.ospf.kotlin.utils.functional.Ok

/** CPLEX CP session resource and lifecycle checks. / CPLEX CP 会话资源与生命周期检查。 */
class CplexConstraintProgrammingResourceIT {
    @Test
    fun cplexRepeatedSessionLifecycleReleasesNativeResources() = runBlocking {
        val model = ConstraintProgrammingModel("cplex-cp-resource-lifecycle", ObjectCategory.Minimum)
        try {
            val x = IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 2).value!!)
            val expression = ConstraintProgrammingExpression.Variable(x)
            model.addConstraint(
                ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one).value!!
            )
            model.minimize(expression)

            val solver = MipBackedConstraintProgrammingSolver(CplexLinearSolver())
            repeat(25) { round ->
                val session = when (
                    val created = solver.createSession(model, ConstraintProgrammingSolveOptions(threadCount = 1))
                ) {
                    is Ok -> created.value
                    is Failed -> error("CPLEX session creation failed at round $round: ${created.error.message}")
                    is Fatal -> error("CPLEX session creation failed at round $round: ${created.errors.joinToString { it.message }}")
                }
                try {
                    val output = when (val result = session.solve()) {
                        is Ok -> result.value
                        is Failed -> error("CPLEX session solve failed at round $round: ${result.error.message}")
                        is Fatal -> error("CPLEX session solve failed at round $round: ${result.errors.joinToString { it.message }}")
                    }
                    val feasible = output as? ConstraintProgrammingFeasibleOutput
                        ?: error("CPLEX round $round returned ${output::class.simpleName}")
                    check(feasible.exactObjective == Int64.one) {
                        "CPLEX round $round returned unexpected objective ${feasible.exactObjective}"
                    }
                    check(feasible.report?.terminationReason == TerminationReason.Completed) {
                        "CPLEX round $round did not complete: ${feasible.report?.terminationReason}"
                    }
                } finally {
                    // close() 必须幂等，且正常/失败路径都必须释放 native 会话资源。/
                    // close() must be idempotent and release native session resources on success and failure paths.
                    session.close()
                    session.close()
                }
                check(session.isClosed) {
                    "CPLEX session must report isClosed after close()"
                }
            }
        } finally {
            model.close()
        }
    }

    @Test
    fun cplexAcceptsHintsFixedValuesAndReleasesAfterFailure() = runBlocking {
        val model = ConstraintProgrammingModel("cplex-cp-session-options", ObjectCategory.Minimum)
        try {
            val x = IntVar("x")
            model.registerVariable(x, IntegerDomain.interval(0, 2).value!!)
            val expression = ConstraintProgrammingExpression.Variable(x)
            model.addConstraint(
                ConstraintProgrammingConstraint.greaterOrEqual(expression, Int64.one).value!!
            )
            model.minimize(expression)

            val solver = MipBackedConstraintProgrammingSolver(CplexLinearSolver())
            val session = when (
                val created = solver.createSession(model, ConstraintProgrammingSolveOptions(threadCount = 1))
            ) {
                is Ok -> created.value
                is Failed -> error("CPLEX session creation failed: ${created.error.message}")
                is Fatal -> error("CPLEX session creation failed: ${created.errors.joinToString { it.message }}")
            }
            try {
                val xId = VariableId("${x.identifier}:${x.index}")
                val hinted = when (
                    val result = session.solve(
                        hints = ConstraintProgrammingSolution(values = mapOf(xId to Int64(2)))
                    )
                ) {
                    is Ok -> result.value
                    is Failed -> error("CPLEX hinted solve failed: ${result.error.message}")
                    is Fatal -> error("CPLEX hinted solve failed: ${result.errors.joinToString { it.message }}")
                }
                val hintedFeasible = hinted as? ConstraintProgrammingFeasibleOutput
                    ?: error("CPLEX hinted solve returned ${hinted::class.simpleName}")
                check(hintedFeasible.exactObjective == Int64.one) {
                    "CPLEX hinted solve must still optimize to 1, got ${hintedFeasible.exactObjective}"
                }

                val fixed = when (
                    val result = session.solve(fixedValues = mapOf(xId to Int64(2)))
                ) {
                    is Ok -> result.value
                    is Failed -> error("CPLEX fixed-value solve failed: ${result.error.message}")
                    is Fatal -> error("CPLEX fixed-value solve failed: ${result.errors.joinToString { it.message }}")
                }
                val fixedFeasible = fixed as? ConstraintProgrammingFeasibleOutput
                    ?: error("CPLEX fixed-value solve returned ${fixed::class.simpleName}")
                check(fixedFeasible.exactObjective == Int64(2)) {
                    "CPLEX fixedValues must be respected, got ${fixedFeasible.exactObjective}"
                }

                val invalid = session.solve(
                    hints = ConstraintProgrammingSolution(values = mapOf(xId to Int64(99)))
                )
                check(invalid is Failed<*, *, *>) {
                    "CPLEX out-of-domain hint must be rejected, got $invalid"
                }
            } finally {
                session.close()
                session.close()
            }
            check(session.isClosed) {
                "CPLEX session must report isClosed after close()"
            }
            val afterClose = session.solve()
            check(afterClose is Failed<*, *, *>) {
                "CPLEX solve after close must fail, got $afterClose"
            }
        } finally {
            model.close()
        }
    }
}
