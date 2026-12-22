package fuookami.ospf.kotlin.core.solver.cplex

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingFeature
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSupportLevel
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.report.SolverModelType

class CplexConstraintProgrammingCapabilityTest {
    @Test
    fun mipBackedCpExposesOnlyDeclaredBackendCapabilities() {
        val linearSolver = CplexLinearSolver()
        val cpSolver = MipBackedConstraintProgrammingSolver(linearSolver)

        assertEquals(setOf(SolverModelType.LP, SolverModelType.MIP), linearSolver.descriptor.capabilities.modelTypes)
        assertTrue(linearSolver.descriptor.capabilities.interrupt)
        assertEquals(setOf(SolverModelType.CP), cpSolver.descriptor.capabilities.modelTypes)
        assertTrue(cpSolver.descriptor.capabilities.interrupt)
        assertEquals(
            ConstraintProgrammingSupportLevel.ExactLowering,
            cpSolver.descriptor.capabilities.constraintProgrammingFeatures[ConstraintProgrammingFeature.SolutionHint]
        )
    }
}
