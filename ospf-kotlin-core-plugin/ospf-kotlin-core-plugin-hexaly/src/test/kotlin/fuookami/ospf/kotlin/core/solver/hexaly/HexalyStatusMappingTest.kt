package fuookami.ospf.kotlin.core.solver.hexaly

import kotlin.test.Test
import kotlin.test.assertEquals
import com.hexaly.optimizer.HxSolutionStatus
import fuookami.ospf.kotlin.core.solver.output.SolverStatus

/** Verifies conservative Hexaly terminal-state mapping. / 验证 Hexaly 终态的保守映射。 */
class HexalyStatusMappingTest {
    @Test
    fun closingBeforeInitializationIsSafe() {
        UninitializedHexalySolver().close()
    }

    @Test
    fun mapsInconsistentWithoutClaimingUnbounded() {
        assertEquals(SolverStatus.InfeasibleOrUnbounded, HxSolutionStatus.Inconsistent.toSolverStatus())
    }

    @Test
    fun preservesKnownHexalyStatuses() {
        assertEquals(SolverStatus.Optimal, HxSolutionStatus.Optimal.toSolverStatus())
        assertEquals(SolverStatus.Feasible, HxSolutionStatus.Feasible.toSolverStatus())
        assertEquals(SolverStatus.Infeasible, HxSolutionStatus.Infeasible.toSolverStatus())
    }

    private class UninitializedHexalySolver : HexalySolver()
}
