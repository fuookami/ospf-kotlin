package fuookami.ospf.kotlin.core.solver.copt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import fuookami.ospf.kotlin.core.solver.iis.IISConfig
import fuookami.ospf.kotlin.core.solver.report.SolverModelType

/**
 * SCP-009 probe: COPT 8.0.3 exposes native IIS APIs (`computeIIS`, `getVarLowerIIS`,
 * `getVarUpperIIS`, `getConstrLowerIIS`, `getConstrUpperIIS`, `writeIIS`), but the adapter does not
 * wire a native analyzer yet. The descriptor must not claim native IIS/Farkas and
 * `diagnosticAnalyzers` must stay empty so the core uses the accurate legacy fallback source.
 *
 * SCP-009 探针：COPT 8.0.3 有原生 IIS API（`computeIIS`、`getVarLowerIIS`、`getVarUpperIIS`、
 * `getConstrLowerIIS`、`getConstrUpperIIS`、`writeIIS`），但适配器尚未接入原生 analyzer。descriptor
 * 不得声明 native IIS/Farkas，`diagnosticAnalyzers` 必须为空，使 core 使用准确的 legacy fallback 来源。
 */
class CoptDiagnosticCapabilityTest {
    @Test
    fun coptDescriptorDoesNotClaimUnwiredNativeIisOrFarkas() {
        val solver = CoptLinearSolver()
        val capabilities = solver.descriptor.capabilities
        assertEquals(setOf(SolverModelType.LP, SolverModelType.MIP), capabilities.modelTypes)
        assertFalse(capabilities.nativeIIS, "COPT adapter must not claim native IIS before analyzer wiring")
        assertFalse(capabilities.farkas, "COPT adapter must not claim Farkas before analyzer wiring")
        assertTrue(
            solver.diagnosticAnalyzers(IISConfig()).isEmpty(),
            "COPT adapter must expose legacy fallback (empty analyzers) until native IIS is wired and verified"
        )
    }
}
