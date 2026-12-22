package fuookami.ospf.kotlin.core.solver.scip

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingBackendProvider
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractProfile
import fuookami.ospf.kotlin.core.solver.constraint_programming.contract.ConstraintProgrammingContractSuite

/** Runs the shared CP contract against the real SCIP provider. / 使用真实 SCIP provider 执行共享 CP 契约。 */
class ScipSharedConstraintProgrammingContractIT {
    @Test
    fun scipProviderPassesSharedContract() = runBlocking {
        ConstraintProgrammingContractSuite.verify(
            provider = ConstraintProgrammingBackendProvider { ScipConstraintProgrammingSolver() },
            profile = ConstraintProgrammingContractProfile(
                supportsOptionalIntervals = false,
                supportsFeatureFixtures = true
            )
        )
    }
}
