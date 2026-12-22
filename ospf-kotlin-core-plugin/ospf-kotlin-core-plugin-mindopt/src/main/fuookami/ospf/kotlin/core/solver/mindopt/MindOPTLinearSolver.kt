/** MindOPT 线性求解器 / MindOPT Linear Solver */
@file:OptIn(kotlin.time.ExperimentalTime::class)
package fuookami.ospf.kotlin.core.solver.mindopt

import fuookami.ospf.kotlin.core.solver.report.*
import kotlin.math.min
import fuookami.ospf.kotlin.core.solver.report.*
import kotlin.time.Duration
import fuookami.ospf.kotlin.core.solver.report.*
import kotlin.time.Duration.Companion.seconds
import fuookami.ospf.kotlin.core.solver.report.*
import kotlin.time.DurationUnit
import fuookami.ospf.kotlin.core.solver.report.*
import kotlinx.coroutines.*
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.core.model.basic.nonNullConstraintPriorityAmount
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.core.model.basic.ObjectCategory
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.core.model.intermediate.LinearTriadModelView
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.core.solver.*
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.core.solver.config.SolverConfig
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.core.solver.output.*
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.core.solver.value.toSolverDouble
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.math.algebra.number.Flt64
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.math.algebra.number.UInt64
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.utils.concept.copyIfNotNullOr
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.utils.error.Err
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.utils.error.ErrorCode
import fuookami.ospf.kotlin.core.solver.report.*
import fuookami.ospf.kotlin.utils.functional.*
import fuookami.ospf.kotlin.core.solver.report.*
import com.alibaba.damo.mindopt.*

/**
 * MindOPT linear solver
 *
 * MindOPT 线性求解器
 *
 * @property callBack 线性求解器回调 / Linear solver callback
*/
class MindOPTLinearSolver(
    override val config: SolverConfig = SolverConfig(),
    private val callBack: MindOPTLinearSolverCallBack? = null,
) : LinearSolver {
    override val name = "mindopt"
    override val descriptor = SolverDescriptor(
        solverId = "mindopt-mip",
        backendName = "MindOPT MIP",
        capabilities = SolverCapabilities(
            modelTypes = setOf(SolverModelType.LP, SolverModelType.MIP),
            warmStart = false,
            interrupt = false
        )
    )

    override suspend operator fun invoke(
        model: LinearTriadModelView,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<SolveReport<Flt64>> {
        when (val validation = model.identityValidation) {
            is Ok -> {}
            is Failed -> return Failed(validation.error)
            is Fatal -> return Fatal(validation.errors)
        }
        return MindOPTLinearSolverImpl(
            config = config,
            callBack = callBack,
            statusCallBack = solvingStatusCallBack
        ).use { impl ->
            val result = impl(model)
            cleanupAfterSolverRun()
            result
        }
    }

    override suspend fun invoke(
        model: LinearTriadModelView,
        solutionAmount: UInt64,
        solvingStatusCallBack: SolvingStatusCallBack?
    ): Ret<Pair<SolveReport<Flt64>, List<List<Flt64>>>> {
        when (val validation = model.identityValidation) {
            is Ok -> {}
            is Failed -> return Failed(validation.error)
            is Fatal -> return Fatal(validation.errors)
        }
        return if (solutionAmount leq UInt64.one) {
            this(model).map { it to emptyList() }
        } else {
            val results = ArrayList<List<Flt64>>()
            MindOPTLinearSolverImpl(
                config = config,
                callBack = callBack
                    .copyIfNotNullOr { MindOPTLinearSolverCallBack() }
                    .configuration { _, mindopt, _, _ ->
                        if (solutionAmount gr UInt64.one) {
                            mindopt.set(MDO.IntParam.MIP_SolutionPoolSize, solutionAmount.toInt())
                        }
                        ok
                    }
                    .analyzingSolution { _, mindopt, variables, _ ->
                        for (i in 0 until min(solutionAmount.toInt(), mindopt.get(MDO.IntAttr.SolCount))) {
                            mindopt.set(MDO.IntParam.MIP_SolutionNumber, i)
                            val thisResults = variables.map { Flt64(it.get(MDO.DoubleAttr.Xn)) }
                            if (!results.any { it.toTypedArray() contentEquals thisResults.toTypedArray() }) {
                                results.add(thisResults)
                            }
                        }
                        ok
                    },
                statusCallBack = solvingStatusCallBack
            ).use { impl ->
                val result = impl(model).map { it to results }
                cleanupAfterSolverRun()
                result
            }
        }
    }
}

/**
 * MindOPT linear solver internal implementation
 *
 * MindOPT 线性求解器内部实现
 *
 * @property config 求解器配置 / Solver configuration
 * @property callBack 线性求解器回调 / Linear solver callback
 * @property statusCallBack 求解状态回调 / Solving status callback
*/
private class MindOPTLinearSolverImpl(
    private val config: SolverConfig,
    private val callBack: MindOPTLinearSolverCallBack? = null,
    private val statusCallBack: SolvingStatusCallBack? = null,
) : MindOPTSolver() {
    private var mip: Boolean = false

    private lateinit var mindoptVars: List<MDOVar>
    private lateinit var mindoptConstraints: List<MDOConstr>
    private lateinit var output: SolveReport<Flt64>

    private var initialBestObj: Flt64? = null
    private var bestObj: Flt64? = null
    private var bestBound: Flt64? = null
    private var bestTime: Duration = Duration.ZERO

    suspend operator fun invoke(model: LinearTriadModelView): Ret<SolveReport<Flt64>> {
        mip = model.containsNotBinaryInteger

        val processes = arrayOf(
            { it.init(model.name, callBack?.creatingEnvironmentFunction) },
            { it.dump(model) },
            { it.configure(model) },
            MindOPTLinearSolverImpl::solve,
            MindOPTLinearSolverImpl::analyzeStatus,
            MindOPTLinearSolverImpl::analyzeSolution
        )
        for (process in processes) {
            when (val result = process(this)) {
                is Failed -> {
                    return Failed(result.error)
                }

                is Fatal -> {
                    return Fatal(result.errors)
                }

                else -> {}
            }
        }
        return Ok(output)
    }

    /**
     * Dump linear model into MindOPT solver
     *
     * 将线性模型导出到 MindOPT 求解器
     *
     * @param model 线性三元组模型视图 / Linear triad model view
     * @return 操作结果 / Operation result
    */
    private suspend fun dump(model: LinearTriadModelView): Try {
        return try {
            warnIgnoredConstraintPriority("mindopt", model.nonNullConstraintPriorityAmount())

            mindoptVars = model.variables.map {
                mindoptModel.addVar(
                    it.lowerBound.toSolverDouble("linear.variables[${it.name}].lowerBound"),
                    it.upperBound.toSolverDouble("linear.variables[${it.name}].upperBound"),
                    0.0,
                    MindOPTVariable(it.type).toMindOPTVar(),
                    it.name
                )
            }

            for ((col, variable) in model.variables.withIndex()) {
                variable.initialResult?.let {
                    mindoptVars[col].set(
                        MDO.DoubleAttr.Start,
                        it.toSolverDouble("linear.variables[$col].initialResult")
                    )
                }
            }

            val constraints = coroutineScope {
                if (Runtime.getRuntime().availableProcessors() > 2 && model.constraints.size > Runtime.getRuntime()
                        .availableProcessors()
                ) {
                    val segment = computeConstraintSegmentSize(model.constraints.size)
                    val chunkAmount = (model.constraints.size + segment - 1) / segment
                    val promises = (0 until chunkAmount).map { i ->
                        async(Dispatchers.Default) {
                            val from = i * segment
                            val to = minOf(model.constraints.size, from + segment)
                            val constraints = (from until to).map { ii ->
                                val lhs = MDOLinExpr()
                                model.constraints.sparseLhs.forEachEntry(ii) { colIndex, coefficient ->
                                    lhs.addTerm(
                                        coefficient.toSolverDouble("linear.constraints.lhs[$ii][$colIndex].coefficient"),
                                        mindoptVars[colIndex]
                                    )
                                }
                                ii to lhs
                            }
                            cleanupOnSolverMemoryPressure()
                            constraints
                        }
                    }
                    promises.flatMap { promise ->
                        val result = promise.await().map {
                            mindoptModel.addConstr(
                                it.second,
                                MindOPTConstraintSign(model.constraints.signs[it.first]).toMindOPTConstraintSign(),
                                model.constraints.rhs[it.first].toSolverDouble("linear.constraints.rhs[${it.first}]"),
                                model.constraints.names[it.first]
                            )
                        }
                        cleanupOnSolverMemoryPressure()
                        result
                    }
                } else {
                    model.constraints.indices.map { i ->
                        val lhs = MDOLinExpr()
                        model.constraints.sparseLhs.forEachEntry(i) { colIndex, coefficient ->
                            lhs.addTerm(
                                coefficient.toSolverDouble("linear.constraints.lhs[$i][$colIndex].coefficient"),
                                mindoptVars[colIndex]
                            )
                        }
                        mindoptModel.addConstr(
                            lhs,
                            MindOPTConstraintSign(model.constraints.signs[i]).toMindOPTConstraintSign(),
                            model.constraints.rhs[i].toSolverDouble("linear.constraints.rhs[$i]"),
                            model.constraints.names[i]
                        )
                    }
                }
            }
            cleanupAfterSolverRun()
            mindoptConstraints = constraints

            val obj = MDOLinExpr()
            for (cell in model.objective.objective) {
                obj.addTerm(
                    cell.coefficient.toSolverDouble("linear.objective.cells[${cell.colIndex}].coefficient"),
                    mindoptVars[cell.colIndex]
                )
            }
            obj.addConstant(model.objective.constant.toSolverDouble("linear.objective.constant"))
            mindoptModel.setObjective(
                obj,
                when (model.objective.category) {
                    ObjectCategory.Minimum -> {
                        MDO.MINIMIZE
                    }

                    ObjectCategory.Maximum -> {
                        MDO.MAXIMIZE
                    }
                }
            )

            when (val result = callBack?.execIfContain(
                point = Point.AfterModeling,
                status = null,
                mindopt = mindoptModel,
                variables = mindoptVars,
                constraints = mindoptConstraints
            )) {
                is Failed -> {
                    return Failed(result.error)
                }

                is Fatal -> {
                    return Fatal(result.errors)
                }

                else -> {}
            }
            ok
        } catch (e: MDOException) {
            solverModelingException(e.message)
        } catch (e: Exception) {
            solverModelingException()
        }
    }

    /**
     * Configure MindOPT solver parameters
     *
     * 配置 MindOPT 求解器参数
     *
     * @param model 线性三元组模型视图 / Linear triad model view
     * @return 操作结果 / Operation result
    */
    private suspend fun configure(model: LinearTriadModelView): Try {
        return try {
            mindoptModel.set(MDO.DoubleParam.MaxTime, config.time.toDouble(DurationUnit.SECONDS))
            mindoptModel.set(MDO.DoubleParam.MIP_GapAbs, config.gap.toSolverDouble("linear.config.gap"))
            mindoptModel.set(MDO.IntParam.NumThreads, config.threadNum.toInt())

            if (config.notImprovementTime != null || callBack?.nativeCallback != null || statusCallBack != null) {
                mindoptModel.setCallback(object : MDOCallback() {
                    override fun callback() {
                        callBack?.nativeCallback?.invoke(this)

                        if (where == MDO.CB_MIPNODE) {
                            val currentObj = Flt64(getDoubleInfo(MDO.CB_MIP_OBJBST))
                            val currentBound = Flt64(getDoubleInfo(MDO.CB_MIP_OBJBND))
                            val currentTime = mindoptModel.get(MDO.DoubleAttr.SolverTime).seconds
                            val currentBestSolution = this.getSolution(mindoptVars.toTypedArray()).map { Flt64(it) }

                            if (config.notImprovementTime != null) {
                                if (bestObj == null
                                    || bestBound == null
                                    || (currentObj - bestObj!!).abs() geq config.improveThreshold
                                    || (currentBound - bestBound!!).abs() geq config.improveThreshold
                                ) {
                                    bestObj = currentObj
                                    bestBound = currentBound
                                    bestTime = currentTime
                                } else if (currentTime - bestTime >= config.notImprovementTime!!
                                    && config.interruptibleTime?.let { currentTime >= it } ?: true
                                    && config.interruptibleGap?.let { (currentObj - currentBound).abs() ls it } ?: true
                                ) {
                                    abort()
                                }
                            }

                            statusCallBack?.let {
                                when (it(
                                    SolvingStatus(
                                        solver = "mindopt",
                                        solverConfig = config,
                                        intermediateModel = model,
                                        solverModel = mindoptModel,
                                        solverCallBack = this,
                                        objectCategory = when (mindoptModel.get(MDO.IntAttr.ModelSense)) {
                                            MDO.MINIMIZE -> {
                                                ObjectCategory.Minimum
                                            }

                                            MDO.MAXIMIZE -> {
                                                ObjectCategory.Maximum
                                            }

                                            else -> {
                                                null
                                            }
                                        },
                                        time = currentTime,
                                        obj = currentObj,
                                        possibleBestObj = currentBound,
                                        bestBound = currentBound,
                                        initialBestObj = initialBestObj ?: currentObj,
                                        gap = (currentObj - currentBound + Flt64.decimalPrecision) / (currentObj + Flt64.decimalPrecision),
                                        currentBestSolution = currentBestSolution
                                    )
                                )) {
                                    is Ok -> {}

                                    is Failed -> {
                                        abort()
                                    }

                                    is Fatal -> {
                                        abort()
                                    }
                                }
                            }
                        }
                    }
                })
            }

            when (val result = callBack?.execIfContain(
                point = Point.Configuration,
                status = null,
                mindopt = mindoptModel,
                variables = mindoptVars,
                constraints = mindoptConstraints
            )) {
                is Failed -> {
                    return Failed(result.error)
                }

                is Fatal -> {
                    return Fatal(result.errors)
                }

                else -> {}
            }
            ok
        } catch (e: MDOException) {
            solverModelingException(e.message)
        } catch (e: Exception) {
            solverModelingException()
        }
    }

    /**
     * Analyze linear solving result and extract solution
     *
     * 分析线性求解结果并提取解
     *
     * @return 操作结果 / Operation result
    */
    private suspend fun analyzeSolution(): Try {
        return try {
            if (status.succeeded) {
                val results = ArrayList<Flt64>()
                for (mindoptVar in mindoptVars) {
                    results.add(Flt64(mindoptVar.get(MDO.DoubleAttr.X)))
                }
                output = status.toSolveReport(
                    objective = Flt64(mindoptModel.get(MDO.DoubleAttr.ObjVal)),
                    values = results,
                    solveTime = mindoptModel.get(MDO.DoubleAttr.SolverTime).seconds,
                    bestBound = Flt64(
                        if (mip) {
                            mindoptModel.get(MDO.DoubleAttr.DualObjVal)
                        } else {
                            mindoptModel.get(MDO.DoubleAttr.ObjVal)
                        }
                    ),
                    gap = Flt64(
                        if (mip) {
                            mindoptModel.get(MDO.DoubleAttr.MIP_GapAbs)
                        } else {
                            0.0
                        }
                    )
                )
                when (val result = callBack?.execIfContain(
                    point = Point.AnalyzingSolution,
                    status = status,
                    mindopt = mindoptModel,
                    variables = mindoptVars,
                    constraints = mindoptConstraints
                )) {
                    is Failed -> {
                        return Failed(result.error)
                    }

                    is Fatal -> {
                        return Fatal(result.errors)
                    }

                    else -> {}
                }
                ok
            } else {
                when (val result = callBack?.execIfContain(
                    point = Point.AfterFailure,
                    status = status,
                    mindopt = mindoptModel,
                    variables = mindoptVars,
                    constraints = mindoptConstraints
                )) {
                    is Failed -> {
                        return Failed(result.error)
                    }

                    is Fatal -> {
                        return Fatal(result.errors)
                    }

                    else -> {}
                }
                failByStatus(status)
            }
        } catch (e: MDOException) {
            solverSolvingException(e.message)
        } catch (e: Exception) {
            solverSolvingException()
        }
    }
}
