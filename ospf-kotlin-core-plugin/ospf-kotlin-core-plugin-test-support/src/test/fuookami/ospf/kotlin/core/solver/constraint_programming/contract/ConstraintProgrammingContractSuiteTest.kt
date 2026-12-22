package fuookami.ospf.kotlin.core.solver.constraint_programming.contract

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.core.solver.constraint_programming.FakeConstraintProgrammingSolver

class ConstraintProgrammingContractSuiteTest {
    @Test
    fun fakeProviderPassesSharedContract() = runBlocking {
        ConstraintProgrammingContractSuite.verify(
            ConstraintProgrammingBackendProvider { FakeConstraintProgrammingSolver() },
            profile = ConstraintProgrammingContractProfile(supportsFeatureFixtures = true)
        )
    }
}
