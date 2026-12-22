package fuookami.ospf.kotlin.core.solver.cplex

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingBackendProvider
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingDifferentialSuite
import fuookami.ospf.kotlin.core.solver.scip.ScipConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.scip.ScipLinearSolver

/** CPLEX MIP-backed CP differential against SCIP reference. / CPLEX MIP-backed CP 对 SCIP 参考后端的差分检查。 */
class CplexConstraintProgrammingDifferentialIT {
    @Test
    fun cplexMipBackedAgreesWithScipReference() = runBlocking {
        ConstraintProgrammingDifferentialSuite.verify(
            reference = ConstraintProgrammingBackendProvider { ScipConstraintProgrammingSolver() },
            mipReference = ConstraintProgrammingBackendProvider {
                MipBackedConstraintProgrammingSolver(ScipLinearSolver())
            },
            candidate = ConstraintProgrammingBackendProvider {
                MipBackedConstraintProgrammingSolver(CplexLinearSolver())
            }
        )
    }
}
