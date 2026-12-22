/**
 * Shared CP differential checks between a reference and a candidate backend. /
 * 参考 CP 后端与候选后端的共享 CP 差分检查。
 */
package fuookami.ospf.kotlin.core.solver.constraint_programming.contract

import kotlin.random.Random
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.model.constraint_programming.BooleanLiteral
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingConstraint
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingExpression
import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModel
import fuookami.ospf.kotlin.core.model.constraint_programming.IntegerDomain
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalId
import fuookami.ospf.kotlin.core.model.constraint_programming.IntervalVariable
import fuookami.ospf.kotlin.core.model.constraint_programming.NoOverlap
import fuookami.ospf.kotlin.core.model.constraint_programming.ReificationDirection
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingFeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingInfeasibleOutput
import fuookami.ospf.kotlin.core.solver.output.ConstraintProgrammingSolverOutput
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.report.ProblemStatus
import fuookami.ospf.kotlin.core.solver.report.ProofStatus
import fuookami.ospf.kotlin.core.solver.report.SolutionPresence
import fuookami.ospf.kotlin.core.solver.report.TerminationReason
import fuookami.ospf.kotlin.core.variable.BinVar
import fuookami.ospf.kotlin.core.variable.IntVar
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.utils.functional.Fatal
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.utils.functional.Ret

/**
 * Deterministic differential suite for exact MIP-backed and native CP backends. /
 * 精确 MIP-backed 与原生 CP 后端的确定性差分套件。
 *
 * Each fixture is built twice from the same model definition and solved by the reference and the
 * candidate backend; status, terminal reason, exact objective and fingerprints must agree. /
 * 每个 fixture 由同一模型定义分别交给参考后端与候选后端求解；状态、终态原因、精确目标与指纹必须一致。
 */
object ConstraintProgrammingDifferentialSuite {
    /** Deterministic seed for generated differential models. / 生成差分模型的固定随机种子。 */
    const val RANDOM_SEED: Int = 20261221

    /**
     * Runs all shared differential fixtures. [reference] is the native CP reference; [mipReference]
     * is used for formulations the native reference rejects (optional/variable-duration intervals). /
     * 运行全部共享差分 fixture。[reference] 为原生 CP 参考后端；[mipReference] 用于原生参考后端
     * 拒绝的 formulation（optional/variable-duration interval）。
     */
    suspend fun verify(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider,
        mipReference: ConstraintProgrammingBackendProvider = reference
    ) {
        verifyForbiddenTable(reference, candidate)
        verifyBooleanReifiedAllDifferentElement(reference, candidate)
        verifyNoOverlapScheduling(reference, candidate)
        verifyOptionalIntervals(mipReference, candidate)
        verifyVariableDurations(mipReference, candidate)
        verifyRandomKnapsack(reference, candidate)
        verifyInfeasible(reference, candidate)
        verifyRandomLinearModels(reference, candidate)
    }

    private suspend fun verifyForbiddenTable(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        val model = ConstraintProgrammingModel("cp-differential-forbidden-table", ObjectCategory.Minimum)
        try {
            val first = BinVar("first")
            val second = BinVar("second")
            model.registerVariable(first, IntegerDomain.boolean)
            model.registerVariable(second, IntegerDomain.boolean)
            val firstExpression = ConstraintProgrammingExpression.Variable(first)
            val secondExpression = ConstraintProgrammingExpression.Variable(second)
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.forbiddenAssignments(
                        listOf(firstExpression, secondExpression),
                        listOf(listOf(Int64.zero, Int64.zero))
                    )
                )
            )
            model.minimize(firstExpression)

            val referenceOutput = solve(reference, model, "forbidden-table/reference")
            val candidateOutput = solve(candidate, model, "forbidden-table/candidate")
            val (referenceFeasible, candidateFeasible) =
                feasibleAgreement("forbidden-table", referenceOutput, candidateOutput)
            check(referenceFeasible.exactObjective == Int64.zero) {
                "forbidden-table reference must find objective 0, got ${referenceFeasible.exactObjective}"
            }
            check(candidateFeasible.exactObjective == Int64.zero) {
                "forbidden-table candidate must find objective 0, got ${candidateFeasible.exactObjective}"
            }
            for (feasible in listOf(referenceFeasible, candidateFeasible)) {
                check(feasible.solution.value(first).value == Int64.zero) {
                    "forbidden-table must assign first=0"
                }
                check(feasible.solution.value(second).value == Int64.one) {
                    "forbidden-table must assign second=1"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyBooleanReifiedAllDifferentElement(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        val model = ConstraintProgrammingModel("cp-differential-core-lowering", ObjectCategory.Minimum)
        try {
            val x = IntVar("x")
            val y = IntVar("y")
            val index = IntVar("index")
            val target = IntVar("target")
            val flag = BinVar("flag")
            model.registerVariable(x, IntegerDomain.interval(0, 2).value!!)
            model.registerVariable(y, IntegerDomain.interval(0, 2).value!!)
            model.registerVariable(index, IntegerDomain.interval(0, 1).value!!)
            model.registerVariable(target, IntegerDomain.interval(1, 2).value!!)
            model.registerVariable(flag, IntegerDomain.boolean)
            val xExpression = ConstraintProgrammingExpression.Variable(x)
            val yExpression = ConstraintProgrammingExpression.Variable(y)
            val indexExpression = ConstraintProgrammingExpression.Variable(index)
            val targetExpression = ConstraintProgrammingExpression.Variable(target)
            val flagLiteral = BooleanLiteral(flag)
            model.addConstraint(
                unwrap(ConstraintProgrammingConstraint.allDifferent(listOf(xExpression, yExpression))),
                id = "all-different"
            )
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.element(
                        indexExpression,
                        listOf(Int64.one, Int64(2)),
                        targetExpression
                    )
                ),
                id = "element"
            )
            model.addConstraint(
                unwrap(
                    ConstraintProgrammingConstraint.reified(
                        flagLiteral,
                        unwrap(ConstraintProgrammingConstraint.equal(xExpression, Int64.one)),
                        direction = ReificationDirection.Implies
                    )
                ),
                id = "reified"
            )
            model.minimize(
                unwrap(
                    ConstraintProgrammingExpression.linear(
                        listOf(
                            ConstraintProgrammingExpression.Term(x, Int64.one),
                            ConstraintProgrammingExpression.Term(y, Int64.one),
                            ConstraintProgrammingExpression.Term(target, Int64.one)
                        )
                    )
                )
            )

            val referenceOutput = solve(reference, model, "core-lowering/reference")
            val candidateOutput = solve(candidate, model, "core-lowering/candidate")
            val (referenceFeasible, candidateFeasible) =
                feasibleAgreement("core-lowering", referenceOutput, candidateOutput)
            check(referenceFeasible.exactObjective == Int64(2)) {
                "core-lowering reference must find objective 2, got ${referenceFeasible.exactObjective}"
            }
            check(candidateFeasible.exactObjective == Int64(2)) {
                "core-lowering candidate must find objective 2, got ${candidateFeasible.exactObjective}"
            }
            for (feasible in listOf(referenceFeasible, candidateFeasible)) {
                val xValue = feasible.solution.value(x).value!!
                val yValue = feasible.solution.value(y).value!!
                val indexValue = feasible.solution.value(index).value!!
                val targetValue = feasible.solution.value(target).value!!
                val flagValue = feasible.solution.value(flag).value!!
                check(xValue.toLong() in 0..2) { "core-lowering x out of domain: $xValue" }
                check(yValue.toLong() in 0..2) { "core-lowering y out of domain: $yValue" }
                check(indexValue.toLong() in 0..1) { "core-lowering index out of domain: $indexValue" }
                check(targetValue.toLong() in 1..2) { "core-lowering target out of domain: $targetValue" }
                check(flagValue.toLong() in 0..1) { "core-lowering flag out of domain: $flagValue" }
                check(xValue != yValue) { "core-lowering AllDifferent violated: x=$xValue y=$yValue" }
                check(targetValue == if (indexValue == Int64.zero) Int64.one else Int64(2)) {
                    "core-lowering Element violated: index=$indexValue target=$targetValue"
                }
                if (flagValue == Int64.one) {
                    check(xValue == Int64.one) {
                        "core-lowering Reification violated: flag=1 but x=$xValue"
                    }
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyNoOverlapScheduling(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        val model = ConstraintProgrammingModel("cp-differential-no-overlap", ObjectCategory.Minimum)
        try {
            val jobs = 3
            val starts = ArrayList<IntVar>(jobs)
            val intervals = (0 until jobs).map { index ->
                val start = IntVar("start-$index")
                val end = IntVar("end-$index")
                model.registerVariable(start, IntegerDomain.interval(0, jobs.toLong()).value!!)
                model.registerVariable(end, IntegerDomain.interval(1, (jobs + 1).toLong()).value!!)
                starts += start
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
                        starts.map { start -> ConstraintProgrammingExpression.Term(start, Int64.one) }
                    )
                )
            )

            val referenceOutput = solve(reference, model, "no-overlap/reference")
            val candidateOutput = solve(candidate, model, "no-overlap/candidate")
            val (referenceFeasible, candidateFeasible) =
                feasibleAgreement("no-overlap", referenceOutput, candidateOutput)
            check(referenceFeasible.exactObjective == Int64(jobs.toLong() * (jobs - 1) / 2)) {
                "no-overlap reference must find objective 3, got ${referenceFeasible.exactObjective}"
            }
            check(candidateFeasible.exactObjective == Int64(jobs.toLong() * (jobs - 1) / 2)) {
                "no-overlap candidate must find objective 3, got ${candidateFeasible.exactObjective}"
            }
            for (feasible in listOf(referenceFeasible, candidateFeasible)) {
                val startsValue = starts.map { feasible.solution.value(it).value!! }
                check(startsValue.distinct().size == jobs) {
                    "no-overlap must place starts on distinct slots, got $startsValue"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyOptionalIntervals(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        val model = ConstraintProgrammingModel("cp-differential-optional", ObjectCategory.Minimum)
        try {
            val jobs = 2
            val starts = ArrayList<IntVar>(jobs)
            val presences = ArrayList<BinVar>(jobs)
            val intervals = (0 until jobs).map { index ->
                val start = IntVar("optional-start-$index")
                val end = IntVar("optional-end-$index")
                val presence = BinVar("optional-presence-$index")
                model.registerVariable(start, IntegerDomain.interval(0, 6).value!!)
                model.registerVariable(end, IntegerDomain.interval(0, 8).value!!)
                model.registerVariable(presence, IntegerDomain.boolean)
                starts += start
                presences += presence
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
                        starts.map { ConstraintProgrammingExpression.Term(it, Int64.one) } +
                            presences.map { ConstraintProgrammingExpression.Term(it, Int64(-10)) }
                    )
                )
            )

            val referenceOutput = solve(reference, model, "optional/reference")
            val candidateOutput = solve(candidate, model, "optional/candidate")
            val (referenceFeasible, candidateFeasible) =
                feasibleAgreement("optional", referenceOutput, candidateOutput)
            check(referenceFeasible.exactObjective == Int64(-19)) {
                "optional reference must find objective -19, got ${referenceFeasible.exactObjective}"
            }
            check(candidateFeasible.exactObjective == Int64(-19)) {
                "optional candidate must find objective -19, got ${candidateFeasible.exactObjective}"
            }
            for (feasible in listOf(referenceFeasible, candidateFeasible)) {
                val startsValue = starts.map { feasible.solution.value(it).value!! }
                val presenceValues = presences.map { feasible.solution.value(it).value!! }
                check(presenceValues.all { it == Int64.one }) {
                    "optional fixture optimum must keep both intervals present, got $presenceValues"
                }
                check(startsValue.distinct().size == jobs) {
                    "optional fixture must place present intervals on distinct starts, got $startsValue"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyVariableDurations(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        val model = ConstraintProgrammingModel("cp-differential-variable-duration", ObjectCategory.Minimum)
        try {
            val jobs = 2
            val starts = ArrayList<IntVar>(jobs)
            val intervals = (0 until jobs).map { index ->
                val start = IntVar("variable-start-$index")
                val size = IntVar("variable-size-$index")
                val end = IntVar("variable-end-$index")
                model.registerVariable(start, IntegerDomain.interval(0, 6).value!!)
                model.registerVariable(size, IntegerDomain.interval(1, 3).value!!)
                model.registerVariable(end, IntegerDomain.interval(1, 9).value!!)
                starts += start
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
                        starts.map { ConstraintProgrammingExpression.Term(it, Int64.one) }
                    )
                )
            )

            val referenceOutput = solve(reference, model, "variable-duration/reference")
            val candidateOutput = solve(candidate, model, "variable-duration/candidate")
            val (referenceFeasible, candidateFeasible) =
                feasibleAgreement("variable-duration", referenceOutput, candidateOutput)
            check(referenceFeasible.exactObjective == Int64.one) {
                "variable-duration reference must find objective 1, got ${referenceFeasible.exactObjective}"
            }
            check(candidateFeasible.exactObjective == Int64.one) {
                "variable-duration candidate must find objective 1, got ${candidateFeasible.exactObjective}"
            }
            for (feasible in listOf(referenceFeasible, candidateFeasible)) {
                val startsValue = starts.map { feasible.solution.value(it).value!! }
                check(startsValue.distinct().size == jobs) {
                    "variable-duration fixture must place intervals on distinct starts, got $startsValue"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyRandomKnapsack(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        val model = ConstraintProgrammingModel("cp-differential-random-knapsack", ObjectCategory.Maximum)
        try {
            val count = 16
            val variables = (0 until count).map { index ->
                BinVar("x$index").also { variable -> model.registerVariable(variable, IntegerDomain.boolean) }
            }
            val weights = variables.indices.map { index -> ((index * 53) % 89 + 10).toLong() }
            val values = variables.indices.map { index -> ((index * 37) % 97 + 1).toLong() }
            val capacity = weights.sum() / 2
            val objective = unwrap(
                ConstraintProgrammingExpression.linear(
                    variables.mapIndexed { index, variable ->
                        ConstraintProgrammingExpression.Term(variable, Int64(values[index]))
                    }
                )
            )
            val weight = unwrap(
                ConstraintProgrammingExpression.linear(
                    variables.mapIndexed { index, variable ->
                        ConstraintProgrammingExpression.Term(variable, Int64(weights[index]))
                    }
                )
            )
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.lessOrEqual(weight, Int64(capacity))))
            model.maximize(objective)

            val referenceOutput = solve(reference, model, "random-knapsack/reference")
            val candidateOutput = solve(candidate, model, "random-knapsack/candidate")
            val (referenceFeasible, candidateFeasible) =
                feasibleAgreement("random-knapsack", referenceOutput, candidateOutput)
            for ((label, feasible) in listOf("reference" to referenceFeasible, "candidate" to candidateFeasible)) {
                val chosen = variables.indices.sumOf { index ->
                    feasible.solution.value(variables[index]).value!!.toLong() * weights[index]
                }
                check(chosen <= capacity) {
                    "random-knapsack $label exceeds capacity: $chosen > $capacity"
                }
            }
        } finally {
            model.close()
        }
    }

    private suspend fun verifyInfeasible(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        val model = ConstraintProgrammingModel("cp-differential-infeasible")
        try {
            val variable = IntVar("x")
            model.registerVariable(variable, IntegerDomain.singleton(Int64.zero))
            val expression = ConstraintProgrammingExpression.Variable(variable)
            model.addConstraint(unwrap(ConstraintProgrammingConstraint.equal(expression, Int64.one)))

            val referenceOutput = solve(reference, model, "infeasible/reference")
            val candidateOutput = solve(candidate, model, "infeasible/candidate")
            infeasibleAgreement("infeasible", referenceOutput, candidateOutput)
        } finally {
            model.close()
        }
    }

    private suspend fun verifyRandomLinearModels(
        reference: ConstraintProgrammingBackendProvider,
        candidate: ConstraintProgrammingBackendProvider
    ) {
        for (seed in 0 until 3) {
            val model = ConstraintProgrammingModel("cp-differential-random-$seed", ObjectCategory.Minimum)
            try {
                val random = Random(RANDOM_SEED + seed)
                val count = 6
                val variables = (0 until count).map { index ->
                    IntVar("x$index").also { variable ->
                        model.registerVariable(variable, IntegerDomain.interval(0, 3).value!!)
                    }
                }
                val objectiveTerms = variables.map { variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64((1 + random.nextInt(5)).toLong()))
                }
                val unitTerms = variables.map { variable ->
                    ConstraintProgrammingExpression.Term(variable, Int64.one)
                }
                model.addConstraint(
                    unwrap(
                        ConstraintProgrammingConstraint.greaterOrEqual(
                            unwrap(ConstraintProgrammingExpression.linear(unitTerms)),
                            Int64(4)
                        )
                    )
                )
                model.addConstraint(
                    unwrap(
                        ConstraintProgrammingConstraint.lessOrEqual(
                            unwrap(
                                ConstraintProgrammingExpression.linear(
                                    listOf(
                                        ConstraintProgrammingExpression.Term(variables[0], Int64.one),
                                        ConstraintProgrammingExpression.Term(variables[1], Int64.one)
                                    )
                                )
                            ),
                            Int64(5)
                        )
                    )
                )
                model.addConstraint(
                    unwrap(
                        ConstraintProgrammingConstraint.greaterOrEqual(
                            unwrap(
                                ConstraintProgrammingExpression.linear(
                                    listOf(
                                        ConstraintProgrammingExpression.Term(variables[4], Int64.one),
                                        ConstraintProgrammingExpression.Term(variables[5], Int64.one)
                                    )
                                )
                            ),
                            Int64.one
                        )
                    )
                )
                model.minimize(unwrap(ConstraintProgrammingExpression.linear(objectiveTerms)))

                val referenceOutput = solve(reference, model, "random-$seed/reference")
                val candidateOutput = solve(candidate, model, "random-$seed/candidate")
                feasibleAgreement("random-$seed", referenceOutput, candidateOutput)
            } finally {
                model.close()
            }
        }
    }

    private suspend fun solve(
        provider: ConstraintProgrammingBackendProvider,
        model: ConstraintProgrammingModel,
        label: String
    ): ConstraintProgrammingSolverOutput {
        return when (val result = provider.createSolver().solve(model)) {
            is Ok -> result.value
            is Failed -> error("$label CP solver returned Failed: ${result.error.code}: ${result.error.message}")
            is Fatal -> error("$label CP solver returned Fatal: ${result.errors.joinToString { it.message }}")
        }
    }

    private fun feasibleAgreement(
        label: String,
        reference: ConstraintProgrammingSolverOutput,
        candidate: ConstraintProgrammingSolverOutput
    ): Pair<ConstraintProgrammingFeasibleOutput, ConstraintProgrammingFeasibleOutput> {
        val referenceFeasible = reference as? ConstraintProgrammingFeasibleOutput
            ?: error("$label reference CP solver returned ${reference::class.simpleName}, expected feasible output")
        val candidateFeasible = candidate as? ConstraintProgrammingFeasibleOutput
            ?: error("$label candidate CP solver returned ${candidate::class.simpleName}, expected feasible output")
        check(referenceFeasible.status == SolverStatus.Optimal) {
            "$label reference CP solver must prove optimality, got ${referenceFeasible.status}"
        }
        check(candidateFeasible.status == SolverStatus.Optimal) {
            "$label candidate CP solver must prove optimality, got ${candidateFeasible.status}"
        }
        val referenceReport = referenceFeasible.report
            ?: error("$label reference CP output must preserve its report")
        val candidateReport = candidateFeasible.report
            ?: error("$label candidate CP output must preserve its report")
        check(referenceReport.problemStatus == ProblemStatus.Feasible) {
            "$label reference report must have ProblemStatus.Feasible, got ${referenceReport.problemStatus}"
        }
        check(candidateReport.problemStatus == ProblemStatus.Feasible) {
            "$label candidate report must have ProblemStatus.Feasible, got ${candidateReport.problemStatus}"
        }
        check(referenceReport.terminationReason == TerminationReason.Completed) {
            "$label reference report must have TerminationReason.Completed, got ${referenceReport.terminationReason}"
        }
        check(candidateReport.terminationReason == TerminationReason.Completed) {
            "$label candidate report must have TerminationReason.Completed, got ${candidateReport.terminationReason}"
        }
        check(referenceFeasible.exactObjective != null) {
            "$label reference CP output must record the exact objective"
        }
        check(candidateFeasible.exactObjective == referenceFeasible.exactObjective) {
            "$label exact objective differs: reference=${referenceFeasible.exactObjective}, " +
                "candidate=${candidateFeasible.exactObjective}"
        }
        check(referenceReport.fingerprints.model != null) {
            "$label reference CP report must record the model fingerprint"
        }
        check(candidateReport.fingerprints.model != null) {
            "$label candidate CP report must record the model fingerprint"
        }
        check(candidateReport.fingerprints.solver != null) {
            "$label candidate CP report must record the solver fingerprint"
        }
        return referenceFeasible to candidateFeasible
    }

    private fun infeasibleAgreement(
        label: String,
        reference: ConstraintProgrammingSolverOutput,
        candidate: ConstraintProgrammingSolverOutput
    ) {
        val referenceInfeasible = reference as? ConstraintProgrammingInfeasibleOutput
            ?: error("$label reference CP solver returned ${reference::class.simpleName}, expected infeasible output")
        val candidateInfeasible = candidate as? ConstraintProgrammingInfeasibleOutput
            ?: error("$label candidate CP solver returned ${candidate::class.simpleName}, expected infeasible output")
        check(
            referenceInfeasible.proofStatus == ProofStatus.Verified ||
                referenceInfeasible.proofStatus == ProofStatus.Claimed
        ) {
            "$label reference infeasible proof must be Claimed or Verified, got ${referenceInfeasible.proofStatus}"
        }
        check(
            candidateInfeasible.proofStatus == ProofStatus.Verified ||
                candidateInfeasible.proofStatus == ProofStatus.Claimed
        ) {
            "$label candidate infeasible proof must be Claimed or Verified, got ${candidateInfeasible.proofStatus}"
        }
        // 不可行场景必须保留统一报告；MIP-backed 线性后端需以 Ok(report) 返回不可行而非仅错误码。/
        // Infeasible cases must preserve the unified report; MIP-backed linear backends must return
        // an infeasible report rather than only an error code.
        val candidateReport = candidateInfeasible.report
            ?: error("$label candidate infeasible output must preserve its report")
        check(candidateReport.problemStatus == ProblemStatus.Infeasible) {
            "$label candidate report must have ProblemStatus.Infeasible, got ${candidateReport.problemStatus}"
        }
        check(candidateReport.solutionPresence == SolutionPresence.None) {
            "$label candidate report must have SolutionPresence.None, got ${candidateReport.solutionPresence}"
        }
        check(candidateReport.terminationReason == TerminationReason.Completed) {
            "$label candidate report must have TerminationReason.Completed, got ${candidateReport.terminationReason}"
        }
        check(candidateReport.proof.status == candidateInfeasible.proofStatus) {
            "$label candidate report proof must match output proof (${candidateInfeasible.proofStatus}), " +
                "got ${candidateReport.proof.status}"
        }
        val referenceReport = referenceInfeasible.report
            ?: error("$label reference infeasible output must preserve its report")
        check(referenceReport.problemStatus == ProblemStatus.Infeasible) {
            "$label reference report must have ProblemStatus.Infeasible, got ${referenceReport.problemStatus}"
        }
        check(referenceReport.solutionPresence == SolutionPresence.None) {
            "$label reference report must have SolutionPresence.None, got ${referenceReport.solutionPresence}"
        }
        check(referenceReport.terminationReason == TerminationReason.Completed) {
            "$label reference report must have TerminationReason.Completed, got ${referenceReport.terminationReason}"
        }
        check(referenceReport.proof.status == referenceInfeasible.proofStatus) {
            "$label reference report proof must match output proof (${referenceInfeasible.proofStatus}), " +
                "got ${referenceReport.proof.status}"
        }
    }

    private fun <T> unwrap(result: Ret<T>): T {
        return when (result) {
            is Ok -> result.value
            is Failed -> error(result.error.message)
            is Fatal -> error(result.errors.joinToString { it.message })
        }
    }
}
