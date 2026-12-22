package fuookami.ospf.kotlin.core.solver.gurobi

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingBackendProvider
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingDifferentialSuite
import fuookami.ospf.kotlin.core.solver.scip.ScipConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.scip.ScipLinearSolver

/**
 * Gurobi 10 MIP-backed CP differential against the SCIP reference backend. /
 * Gurobi 10 MIP-backed CP 对 SCIP 参考后端的差分检查。
 *
 * This is the version reference for MIP-backed CP: it validates the shared differential suite on a
 * second real vendor backend while Gurobi 11 still requires a v11 license. /
 * 该测试作为 MIP-backed CP 的版本对照：在 Gurobi 11 仍需 v11 license 期间，以第二个真实厂商后端校验共享差分套件。
 */
class Gurobi10ConstraintProgrammingDifferentialIT {
    @Test
    fun gurobi10MipBackedAgreesWithScipReference() = runBlocking {
        ConstraintProgrammingDifferentialSuite.verify(
            reference = ConstraintProgrammingBackendProvider { ScipConstraintProgrammingSolver() },
            mipReference = ConstraintProgrammingBackendProvider {
                MipBackedConstraintProgrammingSolver(ScipLinearSolver())
            },
            candidate = ConstraintProgrammingBackendProvider {
                MipBackedConstraintProgrammingSolver(GurobiLinearSolver())
            }
        )
    }
}
