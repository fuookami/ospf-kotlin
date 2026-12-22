package fuookami.ospf.kotlin.core.solver.mindopt

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingBackendProvider
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractProfile
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractSuite

/** MindOPT MIP-backed CP shared contract. / MindOPT MIP-backed CP 共享契约。 */
class MindoptConstraintProgrammingContractIT {
    @Test
    fun mindoptMipBackedProviderPassesSharedContract() = runBlocking {
        try {
            ConstraintProgrammingContractSuite.verify(
                provider = ConstraintProgrammingBackendProvider {
                    MipBackedConstraintProgrammingSolver(MindOPTLinearSolver())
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
            assumeTrue(
                !message.contains("License is not valid", ignoreCase = true),
                "MindOPT CP contract skipped: $message"
            )
            throw error
        }
    }
}
