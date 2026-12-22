package fuookami.ospf.kotlin.core.solver.scip

import java.io.File
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.utils.functional.ok
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalId
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalVariable
import fuookami.ospf.kotlin.core.model.constraint_programming.NoOverlap
import fuookami.ospf.kotlin.core.solver.config.SCIPSolverConfig
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSession
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingInfeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.progress.ProgressReporter
import fuookami.ospf.kotlin.core.solver.progress.SolverProgressContext
import fuookami.ospf.kotlin.core.solver.progress.SolverStages
import fuookami.ospf.kotlin.core.solver.report.ConstraintId
import fuookami.ospf.kotlin.core.solver.report.ObjectiveId
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.variable.BinVar
import fuookami.ospf.kotlin.core.variable.IntVar

/**
 * J912 same-machine benchmark for the plugin-internal SCIP CP session: rebuild mode (fresh solver
 * per solve) versus a single session that reuses the compiled original model when compile inputs
 * match. Records build/compile (solve entry to the MILP progress stage), MILP-to-PostProcessing
 * (SCIP solve plus solution extraction and provenance/fingerprint computation), native SCIP solving
 * time (`report.statistics.solveTime`), shrink/tail (PostProcessing to solve return), focused-node
 * count and sampled Java heap peak, then reports p50/p95 per model as JSON to stdout and to a
 * temporary file. Off-heap/native memory is not measurable here (`BMSgetMemoryUsed()` returns 0),
 * so only the sampled Java heap is recorded. /
 * J912 同机基准：rebuild（每次 solve 新建 solver）对比单 session 在 compile 输入相同时复用 original model。
 * 记录 build/compile、MILP→PostProcessing、SCIP 自报 solving time、shrink/tail、节点聚焦计数与采样 Java heap
 * 峰值，并以 p50/p95 的 JSON 输出到 stdout 与临时文件。native/off-heap 内存不可测（`BMSgetMemoryUsed()` 返回 0）。
 */
class ScipSessionBenchmarkIT {
    private data class Sample(
        val totalMs: Double,
        val buildMs: Double,
        val solveMs: Double,
        val tailMs: Double,
        val scipSolveMs: Double,
        val nodes: Long,
        val heapBytes: Long
    )

    private data class Summary(
        val mode: String,
        val model: String,
        val iterations: Int,
        val totalP50Ms: Double,
        val totalP95Ms: Double,
        val buildP50Ms: Double,
        val buildP95Ms: Double,
        val solveP50Ms: Double,
        val solveP95Ms: Double,
        val scipSolveP50Ms: Double,
        val scipSolveP95Ms: Double,
        val tailP50Ms: Double,
        val tailP95Ms: Double,
        val buildFractionP50: Double,
        val nodesMax: Long,
        val heapPeakBytes: Long,
        val nativeModelReuseCount: Int
    )

    private data class Comparison(
        val model: String,
        val rebuildTotalP50Ms: Double,
        val reuseTotalP50Ms: Double,
        val improvementP50: Double,
        val rebuildTotalP95Ms: Double,
        val reuseTotalP95Ms: Double,
        val improvementP95: Double,
        val rebuildHeapPeakBytes: Long,
        val reuseHeapPeakBytes: Long,
        val reuseCount: Int
    )

    private fun percentile(values: List<Double>, fraction: Double): Double {
        assertTrue(values.isNotEmpty(), "percentile requires samples")
        val sorted = values.sorted()
        val index = (ceil(fraction * sorted.size).toInt() - 1).coerceIn(0, sorted.size - 1)
        return sorted[index]
    }

    private fun json(summary: Summary): String {
        return buildString {
            append('{')
            append("\"mode\":\"${summary.mode}\",")
            append("\"model\":\"${summary.model}\",")
            append("\"iterations\":${summary.iterations},")
            append("\"totalP50Ms\":${"%.3f".format(summary.totalP50Ms)},")
            append("\"totalP95Ms\":${"%.3f".format(summary.totalP95Ms)},")
            append("\"buildP50Ms\":${"%.3f".format(summary.buildP50Ms)},")
            append("\"buildP95Ms\":${"%.3f".format(summary.buildP95Ms)},")
            append("\"solveP50Ms\":${"%.3f".format(summary.solveP50Ms)},")
            append("\"solveP95Ms\":${"%.3f".format(summary.solveP95Ms)},")
            append("\"scipSolveP50Ms\":${"%.3f".format(summary.scipSolveP50Ms)},")
            append("\"scipSolveP95Ms\":${"%.3f".format(summary.scipSolveP95Ms)},")
            append("\"tailP50Ms\":${"%.3f".format(summary.tailP50Ms)},")
            append("\"tailP95Ms\":${"%.3f".format(summary.tailP95Ms)},")
            append("\"buildFractionP50\":${"%.4f".format(summary.buildFractionP50)},")
            append("\"nodesMax\":${summary.nodesMax},")
            append("\"heapPeakBytes\":${summary.heapPeakBytes},")
            append("\"nativeModelReuseCount\":${summary.nativeModelReuseCount}")
            append('}')
        }
    }

    private fun json(comparison: Comparison): String {
        return buildString {
            append('{')
            append("\"model\":\"${comparison.model}\",")
            append("\"rebuildTotalP50Ms\":${"%.3f".format(comparison.rebuildTotalP50Ms)},")
            append("\"reuseTotalP50Ms\":${"%.3f".format(comparison.reuseTotalP50Ms)},")
            append("\"improvementP50\":${"%.4f".format(comparison.improvementP50)},")
            append("\"rebuildTotalP95Ms\":${"%.3f".format(comparison.rebuildTotalP95Ms)},")
            append("\"reuseTotalP95Ms\":${"%.3f".format(comparison.reuseTotalP95Ms)},")
            append("\"improvementP95\":${"%.4f".format(comparison.improvementP95)},")
            append("\"rebuildHeapPeakBytes\":${comparison.rebuildHeapPeakBytes},")
            append("\"reuseHeapPeakBytes\":${comparison.reuseHeapPeakBytes},")
            append("\"reuseCount\":${comparison.reuseCount}")
            append('}')
        }
    }

    private suspend fun measure(
        mode: String,
        name: String,
        solver: ScipConstraintProgrammingSolver,
        model: ConstraintProgrammingModel,
        options: ConstraintProgrammingSolveOptions,
        warmup: Int = 6,
        iterations: Int = 24,
        verify: (ConstraintProgrammingSolverOutput) -> Unit
    ): Summary {
        val reuseMode = mode == "reuse"
        val samples = ArrayList<Sample>()
        var heapPeak = 0L
        var milpAt = -1L
        var postAt = -1L
        val progress = SolverProgressContext(
            reporter = ProgressReporter { snapshot ->
                val now = System.nanoTime()
                if (snapshot.stage == SolverStages.MILP && milpAt < 0) {
                    milpAt = now
                }
                if (snapshot.stage == SolverStages.PostProcessing && postAt < 0) {
                    postAt = now
                }
                ok
            }
        )
        val session: ConstraintProgrammingSession? =
            if (reuseMode) {
                assertIs<Ok<*, *, *>>(
                    solver.createSession(model, options.copy(progressContext = progress))
                ).value as ConstraintProgrammingSession
            } else {
                null
            }
        try {
            repeat(warmup + iterations) { index ->
                milpAt = -1L
                postAt = -1L
                val startedAt = System.nanoTime()
                val output: ConstraintProgrammingSolverOutput =
                    if (session != null) {
                        assertIs<ConstraintProgrammingSolverOutput>(
                            assertIs<Ok<*, *, *>>(session.solve()).value
                        )
                    } else {
                        assertIs<ConstraintProgrammingSolverOutput>(
                            assertIs<Ok<*, *, *>>(
                                solver.solve(model, options.copy(progressContext = progress))
                            ).value
                        )
                    }
                val endedAt = System.nanoTime()
                if (index >= warmup) {
                    verify(output)
                    val report = output.report
                    val scipSolveMs = (report?.statistics?.solveTime?.inWholeMicroseconds ?: 0L) / 1000.0
                    val nodes = report?.statistics?.nodes?.toLong() ?: 0L
                    val totalMs = (endedAt - startedAt) / 1_000_000.0
                    val buildMs = if (milpAt > 0) (milpAt - startedAt) / 1_000_000.0 else 0.0
                    val solveMs = if (milpAt > 0 && postAt > 0) (postAt - milpAt) / 1_000_000.0 else 0.0
                    val tailMs = if (postAt > 0) (endedAt - postAt) / 1_000_000.0 else 0.0
                    val heap = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
                    heapPeak = maxOf(heapPeak, heap)
                    samples += Sample(totalMs, buildMs, solveMs, tailMs, scipSolveMs, nodes, heap)
                }
            }
        } finally {
            session?.close()
        }
        val reuseCount = (session as? ScipConstraintProgrammingSessionDiagnosticSource)
            ?.diagnostics()?.nativeModelReuseCount ?: 0
        assertEquals(iterations, samples.size, "$mode/$name must collect $iterations samples")
        val totalValues = samples.map { it.totalMs }
        val buildValues = samples.map { it.buildMs }
        val solveValues = samples.map { it.solveMs }
        val scipSolveValues = samples.map { it.scipSolveMs }
        val tailValues = samples.map { it.tailMs }
        val totalP50 = percentile(totalValues, 0.50)
        val buildP50 = percentile(buildValues, 0.50)
        return Summary(
            mode = mode,
            model = name,
            iterations = iterations,
            totalP50Ms = totalP50,
            totalP95Ms = percentile(totalValues, 0.95),
            buildP50Ms = buildP50,
            buildP95Ms = percentile(buildValues, 0.95),
            solveP50Ms = percentile(solveValues, 0.50),
            solveP95Ms = percentile(solveValues, 0.95),
            scipSolveP50Ms = percentile(scipSolveValues, 0.50),
            scipSolveP95Ms = percentile(scipSolveValues, 0.95),
            tailP50Ms = percentile(tailValues, 0.50),
            tailP95Ms = percentile(tailValues, 0.95),
            buildFractionP50 = if (totalP50 > 0.0) buildP50 / totalP50 else 0.0,
            nodesMax = samples.maxOf { it.nodes },
            heapPeakBytes = heapPeak,
            nativeModelReuseCount = reuseCount
        )
    }

    private fun schedulingModel(jobs: Int): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("scip-bench-scheduling", ObjectCategory.Minimum)
        val intervals = List(jobs) { index ->
            val start = IntVar("start-$index")
            val end = IntVar("end-$index")
            model.registerVariable(start, IntegerDomain.interval(0, jobs.toLong()).value!!)
            model.registerVariable(end, IntegerDomain.interval(1, (jobs * 2).toLong()).value!!)
            val interval = IntervalVariable.fixed(
                id = IntervalId("job-$index"),
                start = ConstraintProgrammingExpression.Variable(start),
                size = Int64.one,
                end = ConstraintProgrammingExpression.Variable(end)
            ).value!!
            model.registerInterval(interval)
            interval
        }
        model.addConstraint(NoOverlap(intervals).value!!, id = ConstraintId("no-overlap"))
        return model
    }

    private fun knapsackModel(): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("scip-bench-knapsack", ObjectCategory.Maximum)
        val count = 16
        val variables = List(count) { index -> BinVar("x$index") }
        val weights = LongArray(count) { index -> ((index * 53) % 89 + 10).toLong() }
        val totalWeight = weights.sum()
        variables.forEach { variable -> model.registerVariable(variable, IntegerDomain.interval(0, 1).value!!) }
        model.maximize(
            ConstraintProgrammingExpression.linear(
                variables.mapIndexed { index, variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64(((index * 37) % 97 + 1).toLong()))
                }
            ).value!!,
            id = ObjectiveId("value")
        )
        model.addConstraint(
            ConstraintProgrammingConstraint.lessOrEqual(
                ConstraintProgrammingExpression.linear(
                    variables.mapIndexed { index, variable ->
                        ConstraintProgrammingExpression.Term(variable, Int64(weights[index]))
                    }
                ).value!!,
                Int64(totalWeight / 2)
            ).value!!,
            id = ConstraintId("capacity")
        )
        return model
    }

    private fun shrinkModel(): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("scip-bench-shrink", ObjectCategory.Minimum)
        val value = IntVar("bounded-value")
        model.registerVariable(value, IntegerDomain.interval(1, 3).value!!)
        model.addConstraint(
            ConstraintProgrammingConstraint.lessOrEqual(
                ConstraintProgrammingExpression.Variable(value),
                Int64.zero
            ).value!!,
            id = ConstraintId("force-at-most-zero")
        )
        return model
    }

    @Test
    fun sessionRebuildAndReuseBenchmarkRecordsPercentilesMemoryAndGateDecision() = runBlocking {
        val solver = ScipConstraintProgrammingSolver()
        val scheduling = schedulingModel(8)
        val knapsack = knapsackModel()
        val shrink = shrinkModel()
        val rebuild = ArrayList<Summary>()
        val reuse = ArrayList<Summary>()
        try {
            val schedulingOptions = ConstraintProgrammingSolveOptions(
                logEnabled = false,
                deterministic = true,
                backendConfiguration = SCIPSolverConfig(presolve = true)
            )
            val knapsackOptions = schedulingOptions
            val shrinkOptions = ConstraintProgrammingSolveOptions(
                logEnabled = false,
                deterministic = true,
                collectConflict = true,
                shrinkConflict = true,
                backendConfiguration = SCIPSolverConfig(presolve = false)
            )
            val verifyScheduling: (ConstraintProgrammingSolverOutput) -> Unit = { output ->
                val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(output)
                assertEquals(SolverStatus.Optimal, feasible.status)
            }
            val verifyKnapsack: (ConstraintProgrammingSolverOutput) -> Unit = { output ->
                val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(output)
                assertEquals(SolverStatus.Optimal, feasible.status)
            }
            val verifyShrink: (ConstraintProgrammingSolverOutput) -> Unit = { output ->
                val infeasible = assertIs<ConstraintProgrammingInfeasibleOutput>(output)
                assertEquals(ProofStatus.Verified, infeasible.proofStatus)
            }
            val models = listOf(
                Triple("scheduling-nooverlap-8jobs", scheduling, schedulingOptions) to verifyScheduling,
                Triple("knapsack-16bins", knapsack, knapsackOptions) to verifyKnapsack,
                Triple("infeasible-shrink", shrink, shrinkOptions) to verifyShrink
            )
            for ((entry, verify) in models) {
                val (name, model, options) = entry
                rebuild += measure("rebuild", name, solver, model, options, verify = verify)
                reuse += measure("reuse", name, solver, model, options, verify = verify)
            }
        } finally {
            scheduling.close()
            knapsack.close()
            shrink.close()
        }

        val comparisons = rebuild.zip(reuse).map { (rebuildSummary, reuseSummary) ->
            Comparison(
                model = rebuildSummary.model,
                rebuildTotalP50Ms = rebuildSummary.totalP50Ms,
                reuseTotalP50Ms = reuseSummary.totalP50Ms,
                improvementP50 = if (rebuildSummary.totalP50Ms > 0.0) {
                    (rebuildSummary.totalP50Ms - reuseSummary.totalP50Ms) / rebuildSummary.totalP50Ms
                } else {
                    0.0
                },
                rebuildTotalP95Ms = rebuildSummary.totalP95Ms,
                reuseTotalP95Ms = reuseSummary.totalP95Ms,
                improvementP95 = if (rebuildSummary.totalP95Ms > 0.0) {
                    (rebuildSummary.totalP95Ms - reuseSummary.totalP95Ms) / rebuildSummary.totalP95Ms
                } else {
                    0.0
                },
                rebuildHeapPeakBytes = rebuildSummary.heapPeakBytes,
                reuseHeapPeakBytes = reuseSummary.heapPeakBytes,
                reuseCount = reuseSummary.nativeModelReuseCount
            )
        }
        for (summary in rebuild + reuse) {
            assertTrue(summary.totalP50Ms > 0.0, "${summary.mode}/${summary.model}: total p50 must be positive")
            assertTrue(summary.buildFractionP50 in 0.0..1.0, "${summary.mode}/${summary.model}: build fraction out of range")
            assertTrue(summary.totalP95Ms >= summary.totalP50Ms, "${summary.mode}/${summary.model}: p95 must be >= p50")
            println("BENCHMARK ${json(summary)}")
        }
        for (comparison in comparisons) {
            assertTrue(comparison.reuseCount >= 0)
            println("REUSE_COMPARISON ${json(comparison)}")
        }
        val applicable = comparisons.filter { it.reuseCount > 0 }
        val baseline = comparisons.filter { it.reuseCount == 0 }
        val maxBuildFraction = rebuild.maxOf { it.buildFractionP50 }
        val maxImprovementP50 = applicable.maxOfOrNull { it.improvementP50 } ?: 0.0
        val worstP95Improvement = applicable.minOfOrNull { it.improvementP95 } ?: 0.0
        val baselineWorstP95Improvement = baseline.minOfOrNull { it.improvementP95 } ?: 0.0
        // Sampled Java heap has no GC control: infeasible-shrink (reuseCount=0, same rebuild path in
        // both modes) still shows ~15% peak variation, so the gate tolerates <25% sampled-heap
        // growth; native/off-heap memory is not measurable (BMSgetMemoryUsed() returns 0). /
        // 采样 Java heap 无 GC 控制：infeasible-shrink（reuseCount=0，两种模式均为重建路径）仍出现约 15%
        // 峰值波动，因此门禁容忍 <25% 的采样 heap 增长；native/off-heap 内存不可测（BMSgetMemoryUsed() 返回 0）。
        val heapTolerance = 1.25
        val heapRegressed = applicable.any { it.reuseHeapPeakBytes > it.rebuildHeapPeakBytes * heapTolerance }
        val buildGateMet = maxBuildFraction >= 0.20
        val improvementGateMet = applicable.isNotEmpty() && maxImprovementP50 >= 0.15
        val p95GateMet = applicable.isNotEmpty() && worstP95Improvement >= 0.0
        val gateMet = buildGateMet && improvementGateMet && p95GateMet && !heapRegressed
        println(
            "BENCHMARK_DECISION maxBuildFractionP50=${"%.4f".format(maxBuildFraction)} " +
                "maxReuseImprovementP50=${"%.4f".format(maxImprovementP50)} " +
                "worstP95Improvement=${"%.4f".format(worstP95Improvement)} " +
                "reuseApplicableModels=${applicable.size} baselineNoiseModels=${baseline.size} " +
                "baselineWorstP95Improvement=${"%.4f".format(baselineWorstP95Improvement)} " +
                "heapRegressed=$heapRegressed heapTolerance=$heapTolerance " +
                "buildGate=$buildGateMet improvementGate=$improvementGateMet p95Gate=$p95GateMet defaultEnableGate=$gateMet"
        )

        val tempPath = System.getenv("OSPF_SCIP_BENCHMARK_OUTPUT")?.takeUnless { it.isBlank() }
            ?: File(System.getProperty("java.io.tmpdir"), "ospf-scip-session-benchmark.json").path
        val target = File(tempPath)
        target.parentFile?.mkdirs()
        target.writeText(
            buildString {
                append("{\n")
                append("\"rebuild\":[\n")
                append(rebuild.joinToString(separator = ",\n") { json(it) })
                append("\n],\n\"reuse\":[\n")
                append(reuse.joinToString(separator = ",\n") { json(it) })
                append("\n],\n\"comparisons\":[\n")
                append(comparisons.joinToString(separator = ",\n") { json(it) })
                append("\n]\n}\n")
            }
        )
        println("BENCHMARK_FILE ${target.absolutePath}")
        assertTrue(target.isFile && target.length() > 0, "benchmark JSON must be written")
    }
}
