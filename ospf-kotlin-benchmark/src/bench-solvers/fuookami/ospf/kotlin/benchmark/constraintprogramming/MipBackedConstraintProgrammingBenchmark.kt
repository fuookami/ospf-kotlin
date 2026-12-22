package fuookami.ospf.kotlin.benchmark.constraintprogramming

import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.BenchmarkMode
import org.openjdk.jmh.annotations.Fork
import org.openjdk.jmh.annotations.Level
import org.openjdk.jmh.annotations.Measurement
import org.openjdk.jmh.annotations.Mode
import org.openjdk.jmh.annotations.OutputTimeUnit
import org.openjdk.jmh.annotations.Param
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.annotations.Threads
import org.openjdk.jmh.annotations.TearDown
import org.openjdk.jmh.annotations.Warmup
import fuookami.ospf.kotlin.utils.functional.*
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.math.algebra.number.UInt64
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.BooleanLiteral
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalId
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalVariable
import fuookami.ospf.kotlin.core.model.constraint_programming.NoOverlap
import fuookami.ospf.kotlin.core.solver.constraint_programming.*
import fuookami.ospf.kotlin.core.solver.constraint_programming.lowering.ConstraintProgrammingLoweredLinearModel
import fuookami.ospf.kotlin.core.solver.constraint_programming.lowering.ConstraintProgrammingToLinearModelLowerer
import fuookami.ospf.kotlin.core.solver.config.SCIPSolverConfig
import fuookami.ospf.kotlin.core.solver.config.SolverConfig
import fuookami.ospf.kotlin.core.solver.scip.ScipLinearSolver
import fuookami.ospf.kotlin.core.variable.BinVar
import fuookami.ospf.kotlin.core.variable.IntVar

/**
 * Compare a prebuilt equivalent SCIP MIP with the full MIP-backed CP call path. /
 * 比较预构建的等价 SCIP MIP 与完整 MIP-backed CP 调用路径。
 *
 * @property dataset Fixture size. / 夹具规模。
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.SampleTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Threads(1)
@Warmup(iterations = 5, time = 100, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 30, time = 100, timeUnit = TimeUnit.MILLISECONDS)
@Fork(1)
open class MipBackedConstraintProgrammingBenchmark {
    @Param("small", "medium", "large")
    lateinit var dataset: String

    @Param("direct", "scheduling", "optional", "variable")
    lateinit var fixture: String

    private lateinit var cpModel: ConstraintProgrammingModel
    private lateinit var loweredModel: ConstraintProgrammingLoweredLinearModel
    private lateinit var linearSolver: ScipLinearSolver
    private lateinit var cpSolver: ConstraintProgrammingSolver
    private val lowerer = ConstraintProgrammingToLinearModelLowerer()

    /** 构建 CP 夹具并验证 direct MIP 与 CP 的目标值一致。 / Build the CP fixture and verify direct MIP and CP objectives match. */
    @Setup(Level.Trial)
    fun setup(): Unit = runBlocking {
        val variableCount = when (dataset) {
            "medium" -> 6
            "large" -> 8
            else -> 4
        }
        val intervalCount = when (dataset) {
            "medium" -> 3
            "large" -> 4
            else -> 2
        }
        cpModel = when (fixture) {
            "scheduling" -> schedulingFixture(intervalCount)
            "optional" -> optionalIntervalFixture(intervalCount)
            "variable" -> variableDurationFixture(intervalCount)
            else -> directFixture(variableCount)
        }
        linearSolver = ScipLinearSolver(
            SolverConfig(
                threadNum = UInt64.one,
                backendConfiguration = SCIPSolverConfig(randomSeed = 0L, deterministic = true)
            )
        )
        cpSolver = MipBackedConstraintProgrammingSolver(linearSolver)
        loweredModel = unwrap(lowerer.lower(unwrap(cpModel.snapshot())))
        val mipObjective = directMipSolveOnce()
        val cpOutput = unwrap(cpSolver.solve(cpModel)) as? ConstraintProgrammingFeasibleOutput
            ?: error("MIP-backed CP benchmark fixture did not produce an incumbent")
        val cpObjective = cpOutput.exactObjective?.toLong()?.toDouble()
            ?: error("MIP-backed CP benchmark fixture did not produce an exact objective")
        check(abs(mipObjective - cpObjective) <= 1.0e-6) {
            "Direct MIP and MIP-backed CP objectives differ: $mipObjective != $cpObjective"
        }
    }

    /** 释放 JMH trial 使用的 CP 模型。 / Release the CP model used by the JMH trial. */
    @TearDown(Level.Trial)
    fun tearDown() {
        loweredModel.close()
        cpModel.close()
    }

    /**
     * 测量直接求解预构建的等价线性模型。 / Measure direct solving of the prebuilt equivalent linear model.
     *
     * @return 目标值 / Objective value
     */
    @Benchmark
    fun directMipSolve(): Double = runBlocking {
        directMipSolveOnce()
    }

    /**
     * 测量 CP 降阶、报告转换和 SCIP 求解。 / Measure CP lowering, report conversion, and SCIP solving together.
     *
     * @return 目标值 / Objective value
     */
    @Benchmark
    fun mipBackedCpSolve(): Double = runBlocking {
        val output = unwrap(cpSolver.solve(cpModel)) as? ConstraintProgrammingFeasibleOutput
            ?: error("MIP-backed CP benchmark fixture did not produce an incumbent")
        output.exactObjective?.toLong()?.toDouble()
            ?: error("MIP-backed CP benchmark fixture did not produce an exact objective")
    }

    private suspend fun directMipSolveOnce(): Double {
        val mechanism = unwrap(linearSolver.dump(loweredModel.model, null, null))
        try {
            val triad = linearSolver.dump(mechanism)
            try {
                return unwrap(linearSolver.solveReport(triad, null)).solution?.objective?.toDouble()
                    ?: error("Direct MIP benchmark fixture did not produce an objective")
            } finally {
                triad.close()
            }
        } finally {
            mechanism.close()
        }
    }

    private fun directFixture(variableCount: Int): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("mip-backed-benchmark-direct", ObjectCategory.Minimum)
        val variables = List(variableCount) { index ->
            IntVar("x$index").also { variable ->
                model.registerVariable(variable, IntegerDomain.interval(0, 4).value!!)
            }
        }
        val unitTerms = variables.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
        val objectiveTerms = variables.mapIndexed { index, variable ->
            ConstraintProgrammingExpression.Term(variable, Int64((index + 1).toLong()))
        }
        model.addConstraint(
            unwrap(ConstraintProgrammingConstraint.greaterOrEqual(
                unwrap(ConstraintProgrammingExpression.linear(unitTerms)),
                Int64((variableCount * 2).toLong())
            ))
        )
        model.minimize(unwrap(ConstraintProgrammingExpression.linear(objectiveTerms)))
        return model
    }

    private fun schedulingFixture(variableCount: Int): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("mip-backed-benchmark-scheduling", ObjectCategory.Minimum)
        val intervals = List(variableCount) { index ->
            val start = IntVar("start-$index")
            val end = IntVar("end-$index")
            model.registerVariable(start, IntegerDomain.interval(0, variableCount.toLong()).value!!)
            model.registerVariable(end, IntegerDomain.interval(1, (variableCount * 2).toLong()).value!!)
            unwrap(
                IntervalVariable.fixed(
                    id = IntervalId("job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = Int64.one,
                    end = ConstraintProgrammingExpression.Variable(end)
                )
            ).also(model::registerInterval)
        }
        model.addConstraint(unwrap(NoOverlap(intervals)), id = "schedule-no-overlap")
        model.minimize(
            unwrap(
                ConstraintProgrammingExpression.linear(
                    intervals.map { interval ->
                        ConstraintProgrammingExpression.Term(
                            (interval.start as ConstraintProgrammingExpression.Variable).variable,
                            Int64.one
                        )
                    }
                )
            )
        )
        return model
    }

    private fun optionalIntervalFixture(intervalCount: Int): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("mip-backed-benchmark-optional", ObjectCategory.Minimum)
        val intervals = List(intervalCount) { index ->
            val start = IntVar("optional-start-$index")
            val end = IntVar("optional-end-$index")
            val presence = BinVar("optional-presence-$index")
            model.registerVariable(start, IntegerDomain.interval(0, 6).value!!)
            model.registerVariable(end, IntegerDomain.interval(0, 8).value!!)
            model.registerVariable(presence)
            unwrap(
                IntervalVariable.fixed(
                    id = IntervalId("optional-job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = Int64.one,
                    end = ConstraintProgrammingExpression.Variable(end),
                    presence = BooleanLiteral(presence)
                )
            ).also(model::registerInterval)
        }
        model.addConstraint(unwrap(NoOverlap(intervals)), id = "optional-no-overlap")
        model.minimize(
            unwrap(
                ConstraintProgrammingExpression.linear(
                    intervals.flatMap { interval ->
                        listOf(
                            ConstraintProgrammingExpression.Term(
                                (interval.start as ConstraintProgrammingExpression.Variable).variable,
                                Int64.one
                            ),
                            ConstraintProgrammingExpression.Term(
                                (interval.presence as BooleanLiteral.Variable).variable,
                                Int64(-10)
                            )
                        )
                    }
                )
            )
        )
        return model
    }

    private fun variableDurationFixture(intervalCount: Int): ConstraintProgrammingModel {
        val model = ConstraintProgrammingModel("mip-backed-benchmark-variable", ObjectCategory.Minimum)
        val intervals = List(intervalCount) { index ->
            val start = IntVar("variable-start-$index")
            val size = IntVar("variable-size-$index")
            val end = IntVar("variable-end-$index")
            model.registerVariable(start, IntegerDomain.interval(0, 6).value!!)
            model.registerVariable(size, IntegerDomain.interval(1, 3).value!!)
            model.registerVariable(end, IntegerDomain.interval(1, 9).value!!)
            unwrap(
                IntervalVariable(
                    id = IntervalId("variable-job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = ConstraintProgrammingExpression.Variable(size),
                    end = ConstraintProgrammingExpression.Variable(end)
                )
            ).also(model::registerInterval)
        }
        model.addConstraint(unwrap(NoOverlap(intervals)), id = "variable-no-overlap")
        model.minimize(
            unwrap(
                ConstraintProgrammingExpression.linear(
                    intervals.mapNotNull { interval ->
                        val start = interval.start as? ConstraintProgrammingExpression.Variable
                        start?.let { ConstraintProgrammingExpression.Term(it.variable, Int64.one) }
                    }
                )
            )
        )
        return model
    }

    private fun <T> unwrap(result: Ret<T>): T {
        return when (result) {
            is Ok -> result.value
            is Failed -> error(result.error.message)
            is Fatal -> error(result.errors.joinToString { it.message })
        }
    }
}
