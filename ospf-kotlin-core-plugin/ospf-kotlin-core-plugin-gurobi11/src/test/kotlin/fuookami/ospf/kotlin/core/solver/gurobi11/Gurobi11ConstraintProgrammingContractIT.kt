package fuookami.ospf.kotlin.core.solver.gurobi11

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import fuookami.ospf.kotlin.core.solver.config.SolverConfig
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingBackendProvider
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractProfile
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractSuite
import fuookami.ospf.kotlin.math.algebra.number.UInt64

/**
 * Gurobi 11 MIP-backed CP contract. The test is skipped when the vendor license is unavailable. /
 * Gurobi 11 MIP-backed CP 契约；厂商 license 不可用时显式跳过。
 */
class Gurobi11ConstraintProgrammingContractIT {
    @Test
    fun gurobi11MipBackedProviderPassesSharedContract() = runBlocking {
        try {
            ConstraintProgrammingContractSuite.verify(
                provider = ConstraintProgrammingBackendProvider {
                    MipBackedConstraintProgrammingSolver(
                        GurobiLinearSolver(
                            config = SolverConfig(threadNum = UInt64.one)
                        )
                    )
                },
                profile = ConstraintProgrammingContractProfile(
                    supportsLimitTermination = false,
                    expectsInterruptCapability = false,
                    supportsPreCancellation = false,
                    supportsFeatureFixtures = true
                )
            )
        } catch (error: IllegalStateException) {
            val message = error.message.orEmpty()
            val unavailable = message.contains("No Gurobi license found", ignoreCase = true)
            assumeTrue(!unavailable, "Gurobi 11 CP contract skipped: $message")
            throw error
        }
    }
}
