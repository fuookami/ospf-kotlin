package fuookami.ospf.kotlin.core.solver.gurobi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.ZERO
import kotlinx.coroutines.runBlocking
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.utils.functional.ok
import fuookami.ospf.kotlin.math.algebra.number.Flt64
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.BooleanLiteral
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.Cumulative
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalId
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalVariable
import fuookami.ospf.kotlin.core.model.constraint_programming.NoOverlap
import fuookami.ospf.kotlin.core.model.mechanism.LinearInequalityConstraint
import fuookami.ospf.kotlin.core.model.mechanism.LinearMetaModel
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSession
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolveOptions
import fuookami.ospf.kotlin.core.solver.constraint_programming.ConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.MipBackedConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.constraint_programming.lowering.ConstraintProgrammingLoweringPolicy
import fuookami.ospf.kotlin.core.solver.constraint_programming.lowering.ConstraintProgrammingToLinearModelLowerer
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingInfeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.solver.report.VariableId
import fuookami.ospf.kotlin.core.solver.report.ObjectiveId
import fuookami.ospf.kotlin.core.solver.scip.ScipConstraintProgrammingSolver
import fuookami.ospf.kotlin.core.solver.toSolveReport
import fuookami.ospf.kotlin.core.solver.value.IntoValue
import fuookami.ospf.kotlin.core.variable.BinVar
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.framework.solver.BendersCutKind
import fuookami.ospf.kotlin.framework.solver.BendersCutValidity
import fuookami.ospf.kotlin.framework.solver.BendersMasterProblemSolver
import fuookami.ospf.kotlin.framework.solver.BendersProofMode
import fuookami.ospf.kotlin.framework.solver.BinaryBendersVariable
import fuookami.ospf.kotlin.framework.solver.BinaryBendersVariableBinding
import fuookami.ospf.kotlin.framework.solver.ConstraintProgrammingValueSource
import fuookami.ospf.kotlin.framework.solver.LogicBasedBendersEngine
import fuookami.ospf.kotlin.framework.solver.LogicBasedBendersOptions
import fuookami.ospf.kotlin.framework.solver.LogicBasedBendersReport

/**
 * J911 exhaustive-oracle cross-check for assumptions, interval, NoOverlap, Cumulative, optional and
 * variable-duration intervals, and Logic-Based Benders cut validity. Each fixture enumerates all
 * small-domain assignments in plain Kotlin (independent oracle) and compares the resulting
 * status/objective/solution semantics with the SCIP native reference and/or the Gurobi 10
 * MIP-backed CP solver. /
 * J911 穷举 oracle 交叉验证：assumptions、interval、NoOverlap、Cumulative、optional/variable-duration
 * interval 与 Logic-Based Benders 割有效性。每个 fixture 用纯 Kotlin 枚举小值域赋值（独立 oracle），并与
 * SCIP native 参考和/或 Gurobi 10 MIP-backed CP 求解器的状态/目标/解语义比较。
 */
class Gurobi10ConstraintProgrammingOracleIT {
    private data class Oracle(val objective: Long?, val feasibleCount: Int)

    private fun oracle(
        assignments: Iterable<Map<VariableId, Int64>>,
        accept: (Map<VariableId, Int64>) -> Boolean,
        objective: (Map<VariableId, Int64>) -> Long
    ): Oracle {
        val feasible = assignments.filter(accept)
        return Oracle(feasible.minOfOrNull(objective), feasible.size)
    }

    private fun assertOracleObjective(label: String, output: ConstraintProgrammingSolverOutput, oracle: Oracle) {
        if (oracle.objective == null) {
            assertIs<ConstraintProgrammingInfeasibleOutput>(output, "$label must be infeasible per exhaustive oracle")
        } else {
            val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(output, "$label must be feasible per exhaustive oracle")
            assertEquals(SolverStatus.Optimal, feasible.status, "$label status")
            assertEquals(Int64(oracle.objective), feasible.exactObjective, "$label exact objective vs oracle (${oracle.feasibleCount} feasible assignments)")
        }
    }

    private suspend fun solveOnce(
        solver: ConstraintProgrammingSolver,
        model: ConstraintProgrammingModel,
        options: ConstraintProgrammingSolveOptions = ConstraintProgrammingSolveOptions(),
        assumptions: List<BooleanLiteral> = emptyList()
    ): ConstraintProgrammingSolverOutput {
        val session = assertIs<Ok<*, *, *>>(solver.createSession(model, options)).value as ConstraintProgrammingSession
        try {
            return assertIs<ConstraintProgrammingSolverOutput>(
                assertIs<Ok<*, *, *>>(session.solve(assumptions = assumptions)).value
            )
        } finally {
            session.close()
        }
    }

    private fun solverList(): List<Pair<String, ConstraintProgrammingSolver>> {
        return listOf(
            "scip-native" to ScipConstraintProgrammingSolver(),
            "gurobi-mip-backed" to MipBackedConstraintProgrammingSolver(
                GurobiLinearSolver(),
                ConstraintProgrammingToLinearModelLowerer(
                    ConstraintProgrammingLoweringPolicy(allowCumulative = true)
                )
            )
        )
    }

    @Test
    fun assumptionsMatchExhaustiveOracleAndScipNative() = runBlocking {
        val model = ConstraintProgrammingModel("oracle-assumptions", ObjectCategory.Minimum)
        val flag = BinVar("flag")
        val x = IntVar("x")
        val flagId = assertNotNull(model.registerVariable(flag, IntegerDomain.boolean).value)
        val xId = assertNotNull(model.registerVariable(x, IntegerDomain.interval(0, 3).value!!).value)
        model.addConstraint(
            ConstraintProgrammingConstraint.lessOrEqual(
                ConstraintProgrammingExpression.linear(
                    listOf(
                        ConstraintProgrammingExpression.Term(x, Int64(1L)),
                        ConstraintProgrammingExpression.Term(flag, Int64(-2L))
                    )
                ).value!!,
                Int64(1L)
            ).value!!,
            id = "x-minus-2flag-le-1"
        )
        model.addConstraint(
            ConstraintProgrammingConstraint.greaterOrEqual(
                ConstraintProgrammingExpression.Variable(x),
                Int64(2L)
            ).value!!,
            id = "x-ge-2"
        )
        model.minimize(
            ConstraintProgrammingExpression.linear(
                listOf(
                    ConstraintProgrammingExpression.Term(x, Int64(1L)),
                    ConstraintProgrammingExpression.Term(flag, Int64(2L))
                )
            ).value!!,
            id = ObjectiveId("x-plus-2flag")
        )
        try {
            val allAssignments = buildList {
                for (f in 0..1) {
                    for (xv in 0..3) {
                        add(mapOf(flagId to Int64(f.toLong()), xId to Int64(xv.toLong())))
                    }
                }
            }
            val scenarios = listOf(
                "no-assumption" to emptyList<BooleanLiteral>(),
                "flag-true" to listOf(BooleanLiteral(flag)),
                "flag-false" to listOf(BooleanLiteral(flag, negated = true))
            )
            for ((scenario, assumptions) in scenarios) {
                val oracle = oracle(
                    assignments = allAssignments,
                    accept = { values ->
                        val f = values.getValue(flagId).toLong()
                        val xv = values.getValue(xId).toLong()
                        val assumptionOk = assumptions.all { literal ->
                            if (literal.isConstant) {
                                literal.constant == true
                            } else {
                                val bound = values.getValue(literal.variableId!!).toLong()
                                (bound == 1L) != literal.negated
                            }
                        }
                        assumptionOk && xv - 2 * f <= 1 && xv >= 2
                    },
                    objective = { values -> values.getValue(xId).toLong() + 2 * values.getValue(flagId).toLong() }
                )
                assertEquals(if (scenario == "flag-false") null else 4L, oracle.objective, "$scenario oracle objective")
                for ((name, solver) in solverList()) {
                    val output = solveOnce(solver, model, assumptions = assumptions)
                    assertOracleObjective("$scenario/$name", output, oracle)
                    if (output is ConstraintProgrammingFeasibleOutput) {
                        val f = output.solution.values.getValue(flagId).toLong()
                        val xv = output.solution.values.getValue(xId).toLong()
                        assertTrue(xv - 2 * f <= 1 && xv >= 2, "$scenario/$name solution violates constraints: flag=$f x=$xv")
                        assumptions.forEach { literal ->
                            if (!literal.isConstant) {
                                assertTrue(
                                    (output.solution.values.getValue(literal.variableId!!) == Int64.one) != literal.negated,
                                    "$scenario/$name solution violates assumption $literal"
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            model.close()
        }
    }

    @Test
    fun fixedIntervalNoOverlapAndCumulativeMatchExhaustiveOracle() = runBlocking {
        // Fixed duration 1, 3 jobs, starts 0..2, pairwise non-overlap: unique arrangement {0,1,2},
        // sum of starts = 3. /
        // 固定时长 1、3 个任务、start∈[0,2]、两两不重叠：唯一排列 {0,1,2}，start 之和为 3。
        val noOverlap = ConstraintProgrammingModel("oracle-nooverlap", ObjectCategory.Minimum)
        try {
            val startIds = ArrayList<VariableId>()
            val startVars = ArrayList<IntVar>()
            val intervals = List(3) { index ->
                val start = IntVar("start-$index")
                val end = IntVar("end-$index")
                startIds += assertNotNull(noOverlap.registerVariable(start, IntegerDomain.interval(0, 2).value!!).value)
                noOverlap.registerVariable(end, IntegerDomain.interval(1, 3).value!!)
                startVars += start
                IntervalVariable.fixed(
                    id = IntervalId("job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = Int64.one,
                    end = ConstraintProgrammingExpression.Variable(end)
                ).value!!.also(noOverlap::registerInterval)
            }
            noOverlap.addConstraint(NoOverlap(intervals).value!!, id = "no-overlap")
            noOverlap.minimize(
                ConstraintProgrammingExpression.linear(
                    startVars.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                ).value!!,
                id = ObjectiveId("sum-starts")
            )
            val oracle = oracle(
                assignments = buildList {
                    for (s0 in 0..2) for (s1 in 0..2) for (s2 in 0..2) {
                        add(mapOf(startIds[0] to Int64(s0.toLong()), startIds[1] to Int64(s1.toLong()), startIds[2] to Int64(s2.toLong())))
                    }
                },
                accept = { values -> (0..2).map { values.getValue(startIds[it]).toLong() }.toSet().size == 3 },
                objective = { values -> (0..2).sumOf { values.getValue(startIds[it]).toLong() } }
            )
            assertEquals(3L, oracle.objective)
            for ((name, solver) in solverList()) {
                val output = solveOnce(solver, noOverlap)
                assertOracleObjective("nooverlap/$name", output, oracle)
                val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(output)
                val starts = (0..2).map { feasible.solution.values.getValue(startIds[it]).toLong() }
                assertEquals(3, starts.toSet().size, "nooverlap/$name starts must be pairwise distinct: $starts")
            }
        } finally {
            noOverlap.close()
        }

        // Cumulative: 3 jobs size 1, demands [1,2,1], capacity 2, starts 0..2; minimize sum starts.
        // Oracle optimum: starts (0,1,0) -> 1 (demand-2 job alone at t=1). /
        // Cumulative：3 个时长 1 的任务，demand=[1,2,1]，capacity=2，start∈[0,2]；最小化 start 之和。
        // oracle 最优：starts=(0,1,0) → 1（demand=2 的任务在 t=1 独占）。
        val cumulative = ConstraintProgrammingModel("oracle-cumulative", ObjectCategory.Minimum)
        try {
            val startIds = ArrayList<VariableId>()
            val startVars = ArrayList<IntVar>()
            val intervals = List(3) { index ->
                val start = IntVar("start-$index")
                val end = IntVar("end-$index")
                startIds += assertNotNull(cumulative.registerVariable(start, IntegerDomain.interval(0, 2).value!!).value)
                cumulative.registerVariable(end, IntegerDomain.interval(1, 3).value!!)
                startVars += start
                IntervalVariable.fixed(
                    id = IntervalId("job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = Int64.one,
                    end = ConstraintProgrammingExpression.Variable(end)
                ).value!!.also(cumulative::registerInterval)
            }
            val demands = longArrayOf(1L, 2L, 1L)
            cumulative.addConstraint(
                Cumulative(
                    intervals = intervals,
                    demands = demands.map { ConstraintProgrammingExpression.Constant(Int64(it)) },
                    capacity = ConstraintProgrammingExpression.Constant(Int64(2L))
                ).value!!,
                id = "capacity"
            )
            cumulative.minimize(
                ConstraintProgrammingExpression.linear(
                    startVars.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                ).value!!,
                id = ObjectiveId("sum-starts")
            )
            val oracle = oracle(
                assignments = buildList {
                    for (s0 in 0..2) for (s1 in 0..2) for (s2 in 0..2) {
                        add(mapOf(startIds[0] to Int64(s0.toLong()), startIds[1] to Int64(s1.toLong()), startIds[2] to Int64(s2.toLong())))
                    }
                },
                accept = { values ->
                    val s = (0..2).map { values.getValue(startIds[it]).toLong() }
                    (0..2).all { time -> (0..2).filter { s[it] == time.toLong() }.sumOf { demands[it] } <= 2L }
                },
                objective = { values -> (0..2).sumOf { values.getValue(startIds[it]).toLong() } }
            )
            assertEquals(1L, oracle.objective)
            for ((name, solver) in solverList()) {
                val output = solveOnce(solver, cumulative)
                assertOracleObjective("cumulative/$name", output, oracle)
                val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(output)
                val starts = (0..2).map { feasible.solution.values.getValue(startIds[it]).toLong() }
                val capacityOk = (0..2).all { time ->
                    (0..2).filter { starts[it] == time.toLong() }.sumOf { demands[it] } <= 2L
                }
                assertTrue(capacityOk, "cumulative/$name solution exceeds capacity: starts=$starts")
            }
        } finally {
            cumulative.close()
        }
    }

    @Test
    fun optionalAndVariableDurationIntervalsMatchOracleWithScipUnsupportedBoundary() = runBlocking {
        val options = ConstraintProgrammingSolveOptions()
        val gurobi = MipBackedConstraintProgrammingSolver(GurobiLinearSolver())
        val scip = ScipConstraintProgrammingSolver()

        // Optional fixed-duration intervals: 2 jobs size 1, starts 0..2, presence binary.
        // Objective start1 + start2 - 3*p1 - 3*p2; both present on distinct starts 0,1 -> -5. /
        // Optional 固定时长 interval：2 个 size=1 任务，start∈[0,2]，presence 二值；
        // 目标 start1+start2-3*p1-3*p2；两者 present 且 start 为 0,1 时最优 -5。
        val optional = ConstraintProgrammingModel("oracle-optional", ObjectCategory.Minimum)
        try {
            val presence = List(2) { index -> BinVar("presence-$index") }
            val presenceIds = presence.map { assertNotNull(optional.registerVariable(it, IntegerDomain.boolean).value) }
            val startIds = ArrayList<VariableId>()
            val startVars = ArrayList<IntVar>()
            val intervals = List(2) { index ->
                val start = IntVar("start-$index")
                val end = IntVar("end-$index")
                startIds += assertNotNull(optional.registerVariable(start, IntegerDomain.interval(0, 2).value!!).value)
                optional.registerVariable(end, IntegerDomain.interval(0, 3).value!!)
                startVars += start
                IntervalVariable.fixed(
                    id = IntervalId("optional-job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = Int64.one,
                    end = ConstraintProgrammingExpression.Variable(end),
                    presence = BooleanLiteral(presence[index])
                ).value!!.also(optional::registerInterval)
            }
            optional.addConstraint(NoOverlap(intervals).value!!, id = "optional-no-overlap")
            optional.minimize(
                ConstraintProgrammingExpression.linear(
                    buildList {
                        startVars.forEach { add(ConstraintProgrammingExpression.Term(it, Int64.one)) }
                        presence.forEach { add(ConstraintProgrammingExpression.Term(it, Int64(-3L))) }
                    }
                ).value!!,
                id = ObjectiveId("cost")
            )
            val oracle = oracle(
                assignments = buildList {
                    for (p0 in 0..1) for (p1 in 0..1) for (s0 in 0..2) for (s1 in 0..2) {
                        add(
                            mapOf(
                                presenceIds[0] to Int64(p0.toLong()),
                                presenceIds[1] to Int64(p1.toLong()),
                                startIds[0] to Int64(s0.toLong()),
                                startIds[1] to Int64(s1.toLong())
                            )
                        )
                    }
                },
                accept = { values ->
                    val p = (0..1).map { values.getValue(presenceIds[it]).toLong() == 1L }
                    val s = (0..1).map { values.getValue(startIds[it]).toLong() }
                    !(p[0] && p[1] && s[0] == s[1])
                },
                objective = { values ->
                    val p = (0..1).count { values.getValue(presenceIds[it]).toLong() == 1L }
                    val s = (0..1).sumOf { values.getValue(startIds[it]).toLong() }
                    s - 3L * p
                }
            )
            assertEquals(-5L, oracle.objective)
            val gurobiOutput = solveOnce(gurobi, optional, options)
            assertOracleObjective("optional/gurobi-mip-backed", gurobiOutput, oracle)
            val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(gurobiOutput)
            val p = (0..1).map { feasible.solution.values.getValue(presenceIds[it]).toLong() == 1L }
            val s = (0..1).map { feasible.solution.values.getValue(startIds[it]).toLong() }
            assertTrue(!(p[0] && p[1] && s[0] == s[1]), "optional/gurobi-mip-backed present intervals overlap: starts=$s presence=$p")
            // SCIP native CP compiler does not support optional intervals: structured failure. /
            // SCIP native CP 编译器不支持 optional interval：结构化失败。
            val scipResult = scip.solve(optional, options)
            val scipFailure = assertIs<Failed<*, *, *>>(scipResult)
            assertTrue(
                scipFailure.error.message?.contains("optional", ignoreCase = true) == true ||
                    scipFailure.error.message?.contains("不支持", ignoreCase = true) == true,
                "SCIP native optional interval must fail with structured unsupported error: ${scipFailure.error.message}"
            )
        } finally {
            optional.close()
        }

        // Variable-duration intervals: 2 jobs, start∈[0,2], size∈[1,2], end = start + size;
        // NoOverlap; minimize end1 + end2 -> 3 (0+1 and 1+1). /
        // 可变时长 interval：2 个任务，start∈[0,2]、size∈[1,2]、end=start+size；NoOverlap；
        // 最小化 end1+end2 → 3（0+1 与 1+1）。
        val variableDuration = ConstraintProgrammingModel("oracle-variable-duration", ObjectCategory.Minimum)
        try {
            val startIds = ArrayList<VariableId>()
            val sizeIds = ArrayList<VariableId>()
            val endIds = ArrayList<VariableId>()
            val endVars = ArrayList<IntVar>()
            val intervals = List(2) { index ->
                val start = IntVar("start-$index")
                val size = IntVar("size-$index")
                val end = IntVar("end-$index")
                startIds += assertNotNull(variableDuration.registerVariable(start, IntegerDomain.interval(0, 2).value!!).value)
                sizeIds += assertNotNull(variableDuration.registerVariable(size, IntegerDomain.interval(1, 2).value!!).value)
                endIds += assertNotNull(variableDuration.registerVariable(end, IntegerDomain.interval(1, 4).value!!).value)
                endVars += end
                IntervalVariable(
                    id = IntervalId("variable-job-$index"),
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = ConstraintProgrammingExpression.Variable(size),
                    end = ConstraintProgrammingExpression.Variable(end)
                ).value!!.also(variableDuration::registerInterval)
            }
            variableDuration.addConstraint(NoOverlap(intervals).value!!, id = "variable-no-overlap")
            variableDuration.minimize(
                ConstraintProgrammingExpression.linear(
                    endVars.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                ).value!!,
                id = ObjectiveId("sum-ends")
            )
            val oracle = oracle(
                assignments = buildList {
                    for (s0 in 0..2) for (d0 in 1..2) for (s1 in 0..2) for (d1 in 1..2) {
                        val e0 = s0 + d0
                        val e1 = s1 + d1
                        if (e0 <= 4 && e1 <= 4) {
                            add(
                                mapOf(
                                    startIds[0] to Int64(s0.toLong()),
                                    sizeIds[0] to Int64(d0.toLong()),
                                    endIds[0] to Int64(e0.toLong()),
                                    startIds[1] to Int64(s1.toLong()),
                                    sizeIds[1] to Int64(d1.toLong()),
                                    endIds[1] to Int64(e1.toLong())
                                )
                            )
                        }
                    }
                },
                accept = { values ->
                    val s0 = values.getValue(startIds[0]).toLong()
                    val d0 = values.getValue(sizeIds[0]).toLong()
                    val s1 = values.getValue(startIds[1]).toLong()
                    val d1 = values.getValue(sizeIds[1]).toLong()
                    s0 + d0 <= s1 || s1 + d1 <= s0
                },
                objective = { values -> values.getValue(endIds[0]).toLong() + values.getValue(endIds[1]).toLong() }
            )
            assertEquals(3L, oracle.objective)
            val gurobiOutput = solveOnce(gurobi, variableDuration, options)
            assertOracleObjective("variable-duration/gurobi-mip-backed", gurobiOutput, oracle)
            val feasible = assertIs<ConstraintProgrammingFeasibleOutput>(gurobiOutput)
            val ends = (0..1).map { feasible.solution.values.getValue(endIds[it]).toLong() }
            val starts = (0..1).map { feasible.solution.values.getValue(startIds[it]).toLong() }
            val sizes = (0..1).map { feasible.solution.values.getValue(sizeIds[it]).toLong() }
            (0..1).forEach { index ->
                assertEquals(starts[index] + sizes[index], ends[index], "variable-duration/gurobi-mip-backed end[$index] must equal start+size")
            }
            assertTrue(
                starts[0] + sizes[0] <= starts[1] || starts[1] + sizes[1] <= starts[0],
                "variable-duration/gurobi-mip-backed intervals overlap: start=$starts size=$sizes"
            )
            val scipResult = scip.solve(variableDuration, options)
            assertTrue(scipResult is Failed, "SCIP native must reject variable-duration intervals")
        } finally {
            variableDuration.close()
        }
    }

    private data class BendersFixture(
        val master: LinearMetaModel<Flt64>,
        val subproblem: ConstraintProgrammingModel,
        val binding: BinaryBendersVariableBinding
    )

    private fun bendersFixture(): BendersFixture {
        val y1 = BinVar("y1")
        val y2 = BinVar("y2")
        val master = LinearMetaModel(name = "oracle-benders-master", converter = IntoValue.Identity)
        master.add(y1)
        master.add(y2)
        val s1 = BinVar("s1")
        val s2 = BinVar("s2")
        val subproblem = ConstraintProgrammingModel("oracle-benders-subproblem")
        val s1Id = assertNotNull(subproblem.registerVariable(s1, IntegerDomain.boolean).value)
        val s2Id = assertNotNull(subproblem.registerVariable(s2, IntegerDomain.boolean).value)
        subproblem.addConstraint(
            ConstraintProgrammingConstraint.greaterOrEqual(
                ConstraintProgrammingExpression.linear(
                    listOf(
                        ConstraintProgrammingExpression.Term(s1, Int64.one),
                        ConstraintProgrammingExpression.Term(s2, Int64.one)
                    )
                ).value!!,
                Int64.one
            ).value!!,
            id = "at-least-one"
        )
        return BendersFixture(
            master = master,
            subproblem = subproblem,
            binding = BinaryBendersVariableBinding(
                listOf(
                    BinaryBendersVariable("y1", y1, s1, s1Id.value),
                    BinaryBendersVariable("y2", y2, s2, s2Id.value)
                )
            )
        )
    }

    private fun masterAssignments(): List<List<Flt64>> {
        return listOf(
            listOf(Flt64.zero, Flt64.zero),
            listOf(Flt64.one, Flt64.zero),
            listOf(Flt64.zero, Flt64.one),
            listOf(Flt64.one, Flt64.one)
        )
    }

    private fun masterCost(values: List<Flt64>): Flt64 {
        return Flt64(values[0].toDouble() + 2.0 * values[1].toDouble())
    }

    private fun masterFeasible(values: List<Flt64>): Boolean {
        // Exhaustive subproblem oracle: s1 + s2 >= 1 with s1=y1, s2=y2. /
        // 穷举子问题 oracle：s1+s2>=1，且 s1=y1、s2=y2。
        return values[0] == Flt64.one || values[1] == Flt64.one
    }

    @Test
    fun bendersCutsAreValidAgainstExhaustiveMasterOracle() = runBlocking {
        val oracleOptimalCost = masterAssignments().filter(::masterFeasible).minOf(::masterCost)
        assertEquals(Flt64(1.0), oracleOptimalCost, "exhaustive Benders oracle: y1=1,y2=0 cost 1")

        // Gurobi MIP-backed reports feasible CP subproblems with proofStatus=Claimed (its backend
        // "Optimal" maps to Claimed), which Exact mode rejects as `benders-subproblem-not-proven`;
        // it therefore runs in Heuristic mode (final proof Claimed) while SCIP native runs Exact
        // (final proof Verified). The cuts themselves are oracle-validated in both modes. /
        // Gurobi MIP-backed 的可行 CP 子问题 proofStatus=Claimed（后端 Optimal 映射为 Claimed），
        // Exact 模式会以 `benders-subproblem-not-proven` 拒绝；因此它走 Heuristic 模式（最终 proof Claimed），
        // SCIP native 走 Exact（最终 proof Verified）。两种模式下割本身都经穷举 oracle 校验。
        val subproblemSolvers = listOf(
            Triple("gurobi-mip-backed", MipBackedConstraintProgrammingSolver(GurobiLinearSolver()), BendersProofMode.Heuristic),
            Triple("scip-native", ScipConstraintProgrammingSolver(), BendersProofMode.Exact)
        )
        for ((name, subproblemSolver, proofMode) in subproblemSolvers) {
            val fixture = bendersFixture()
            try {
                val masterSolver = BendersMasterProblemSolver { model ->
                    val feasible = masterAssignments().filter { values ->
                        model.relationConstraints.all { constraint ->
                            LinearInequalityConstraint(constraint.inequality, constraint.converter).isTrue(values, model.tokens, true) == true
                        }
                    }
                    val best = feasible.minByOrNull(::masterCost)
                    if (best == null) {
                        ok(
                            SolverStatus.Infeasible.toSolveReport(
                                objective = Flt64.zero,
                                values = emptyList(),
                                solveTime = ZERO,
                                bestBound = Flt64.zero,
                                gap = Flt64.zero
                            )
                        )
                    } else {
                        val cost = masterCost(best)
                        ok(
                            SolverStatus.Optimal.toSolveReport(
                                objective = cost,
                                values = best,
                                solveTime = ZERO,
                                bestBound = cost,
                                gap = Flt64.zero
                            )
                        )
                    }
                }
                val engine = LogicBasedBendersEngine(
                    masterSolver = masterSolver,
                    subproblemSolver = subproblemSolver,
                    binding = fixture.binding,
                    options = LogicBasedBendersOptions(
                        proofMode = proofMode,
                        maxIterations = 8,
                        masterSolutionSource = { result ->
                            ok(
                                ConstraintProgrammingValueSource.of(
                                    mapOf(
                                        "y1" to result.values[0],
                                        "y2" to result.values[1]
                                    )
                                )
                            )
                        }
                    )
                )
                val report = assertIs<Ok<LogicBasedBendersReport, *, *>>(engine.solve(fixture.master, fixture.subproblem)).value
                assertEquals(ProblemStatus.Feasible, report.problemStatus, "$name: Benders status")
                assertEquals(
                    if (proofMode == BendersProofMode.Exact) ProofStatus.Verified else ProofStatus.Claimed,
                    report.proof.status,
                    "$name: Benders proof"
                )
                assertTrue(report.cuts.isNotEmpty(), "$name: Benders must generate at least one cut")
                assertEquals(
                    oracleOptimalCost,
                    report.masterOutput?.solution?.objective,
                    "$name: master objective must match exhaustive oracle"
                )
                assertEquals(
                    listOf(Flt64.one, Flt64.zero),
                    report.masterOutput?.solution?.values,
                    "$name: master assignment must be oracle optimum (y1=1,y2=0)"
                )
                val feasibleMaster = masterAssignments().filter(::masterFeasible)
                for (cut in report.cuts) {
                    assertEquals(BendersCutValidity.Global, cut.validity, "$name: cut validity")
                    assertEquals(ProofStatus.Verified, cut.proofStatus, "$name: cut proof")
                    assertTrue(cut.kind == BendersCutKind.NoGood || cut.kind == BendersCutKind.Conflict, "$name: cut kind ${cut.kind}")
                    val inequalities = listOf(cut.inequality) + cut.additionalInequalities
                    for (values in feasibleMaster) {
                        for (inequality in inequalities) {
                            val satisfied = LinearInequalityConstraint(inequality, IntoValue.Identity).isTrue(values, fixture.master.tokens, true)
                            assertTrue(
                                satisfied == true,
                                "$name: accepted cut ${cut.source} cuts off an oracle-feasible master assignment $values"
                            )
                        }
                    }
                }
                val infeasibleAssignment = listOf(Flt64.zero, Flt64.zero)
                val excluded = report.cuts.any { cut ->
                    (listOf(cut.inequality) + cut.additionalInequalities).any { inequality ->
                        LinearInequalityConstraint(inequality, IntoValue.Identity).isTrue(infeasibleAssignment, fixture.master.tokens, true) == false
                    }
                }
                assertTrue(excluded, "$name: at least one cut must exclude the oracle-infeasible assignment (0,0)")
            } finally {
                fixture.subproblem.close()
                fixture.master.close()
            }
        }

        // Boundary evidence: Gurobi MIP-backed under Exact mode stops with Unknown/BackendFailure
        // (`benders-subproblem-not-proven`) after the first oracle-valid no-good cut. /
        // 边界证据：Gurobi MIP-backed 在 Exact 模式下生成首个 oracle 有效 no-good 割后，
        // 因无 verified 子问题证明而返回 Unknown/BackendFailure（`benders-subproblem-not-proven`）。
        val fixture = bendersFixture()
        try {
            val masterSolver = BendersMasterProblemSolver { model ->
                val feasible = masterAssignments().filter { values ->
                    model.relationConstraints.all { constraint ->
                        LinearInequalityConstraint(constraint.inequality, constraint.converter).isTrue(values, model.tokens, true) == true
                    }
                }
                val best = feasible.minByOrNull(::masterCost) ?: masterAssignments().first()
                val cost = masterCost(best)
                ok(
                    SolverStatus.Optimal.toSolveReport(
                        objective = cost,
                        values = best,
                        solveTime = ZERO,
                        bestBound = cost,
                        gap = Flt64.zero
                    )
                )
            }
            val engine = LogicBasedBendersEngine(
                masterSolver = masterSolver,
                subproblemSolver = MipBackedConstraintProgrammingSolver(GurobiLinearSolver()),
                binding = fixture.binding,
                options = LogicBasedBendersOptions(
                    proofMode = BendersProofMode.Exact,
                    maxIterations = 8,
                    masterSolutionSource = { result ->
                        ok(ConstraintProgrammingValueSource.of(mapOf("y1" to result.values[0], "y2" to result.values[1])))
                    }
                )
            )
            val exactReport = assertIs<Ok<LogicBasedBendersReport, *, *>>(engine.solve(fixture.master, fixture.subproblem)).value
            assertEquals(ProblemStatus.Unknown, exactReport.problemStatus)
            assertEquals(TerminationReason.BackendFailure, exactReport.terminationReason)
            assertEquals(ProofStatus.None, exactReport.proof.status)
            assertTrue(exactReport.diagnostics.any { it.code == "benders-subproblem-not-proven" }, "expected benders-subproblem-not-proven diagnostic")
            assertTrue(exactReport.cuts.isNotEmpty(), "the first no-good cut must still be recorded")
        } finally {
            fixture.subproblem.close()
            fixture.master.close()
        }
    }
}
