package fuookami.ospf.kotlin.core.solver.gurobi11

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingFeature
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSupportLevel
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.report.SolverModelType

class Gurobi11ConstraintProgrammingCapabilityTest {
    @Test
    fun mipBackedCpExposesOnlyDeclaredBackendCapabilities() {
        val linearSolver = GurobiLinearSolver()
        val cpSolver = MipBackedConstraintProgrammingSolver(linearSolver)

        assertTrue(SolverModelType.MIP in linearSolver.descriptor.capabilities.modelTypes)
        assertFalse(linearSolver.descriptor.capabilities.interrupt)
        assertEquals(setOf(SolverModelType.CP), cpSolver.descriptor.capabilities.modelTypes)
        assertFalse(cpSolver.descriptor.capabilities.interrupt)
        assertEquals(
            ConstraintProgrammingSupportLevel.ExactLowering,
            cpSolver.descriptor.capabilities.constraintProgrammingFeatures[ConstraintProgrammingFeature.SolutionHint]
        )
    }
}
