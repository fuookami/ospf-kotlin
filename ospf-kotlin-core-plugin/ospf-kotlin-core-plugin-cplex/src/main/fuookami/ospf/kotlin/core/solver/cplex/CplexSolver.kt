package fuookami.ospf.kotlin.core.solver.cplex

import ilog.concert.IloException
import ilog.cplex.IloCplex
import fuookami.ospf.kotlin.utils.functional.ok
import fuookami.ospf.kotlin.utils.functional.Try
import fuookami.ospf.kotlin.core.solver.output.SolverStatus
import fuookami.ospf.kotlin.core.solver.environmentLost
import fuookami.ospf.kotlin.core.solver.report.TerminationReason

/** CPLEX 求解器抽象基类，提供环境初始化和状态分析的通用实现 / CPLEX solver abstract base class, provides common implementation for environment initialization and status analysis */
abstract class CplexSolver : AutoCloseable {
    protected lateinit var cplex: IloCplex
    protected lateinit var status: SolverStatus
    protected var terminationReason: TerminationReason? = null

    /** 关闭 CPLEX 模型和环境，释放资源 / Close CPLEX model and environment, release resources */
    override fun close() {
        if (!::cplex.isInitialized) {
            return
        }
        try {
            cplex.endModel()
        } finally {
            cplex.end()
        }
    }

    /**
     * 初始化 CPLEX 求解器 / Initialize CPLEX solver
     *
     * @param name 模型名称 / model name
     * @return 操作结果 / operation result
     */
    protected suspend fun init(name: String): Try {
        return try {
            cplex = IloCplex()
            cplex.name = name
            ok
        } catch (error: IloException) {
            environmentLost(
                "CPLEX 环境初始化失败：${error.message ?: error::class.simpleName} / " +
                    "CPLEX environment initialization failed: ${error.message ?: error::class.simpleName}"
            )
        } catch (error: LinkageError) {
            environmentLost(
                "CPLEX 本地库不可用：${error.message ?: error::class.simpleName} / " +
                    "CPLEX native library is unavailable: ${error.message ?: error::class.simpleName}"
            )
        }
    }

    /**
     * 分析 CPLEX 求解状态 / Analyze CPLEX solving status
     *
     * @return 操作结果 / operation result
     */
    protected suspend fun analyzeStatus(): Try {
        terminationReason = when (cplex.cplexStatus) {
            IloCplex.CplexStatus.AbortTimeLim,
            IloCplex.CplexStatus.AbortDetTimeLim -> TerminationReason.TimeLimit
            IloCplex.CplexStatus.AbortItLim -> TerminationReason.IterationLimit
            IloCplex.CplexStatus.AbortObjLim -> TerminationReason.ObjectiveLimit
            IloCplex.CplexStatus.SolLim,
            IloCplex.CplexStatus.PopulateSolLim -> TerminationReason.SolutionLimit
            IloCplex.CplexStatus.NodeLimFeas,
            IloCplex.CplexStatus.NodeLimInfeas -> TerminationReason.NodeLimit
            IloCplex.CplexStatus.AbortUser -> TerminationReason.Interrupted
            IloCplex.CplexStatus.MemLimFeas,
            IloCplex.CplexStatus.MemLimInfeas -> TerminationReason.BackendFailure
            else -> null
        }
        status = when (cplex.status) {
            IloCplex.Status.Optimal -> {
                SolverStatus.Optimal
            }

            IloCplex.Status.Feasible -> {
                SolverStatus.Feasible
            }

            IloCplex.Status.Unbounded -> {
                SolverStatus.Unbounded
            }

            IloCplex.Status.Infeasible -> {
                SolverStatus.Infeasible
            }

            IloCplex.Status.InfeasibleOrUnbounded -> {
                SolverStatus.InfeasibleOrUnbounded
            }

            else -> {
                if (cplex.solnPoolNsolns > 0) {
                    SolverStatus.Feasible
                } else {
                    SolverStatus.SolvingException
                }
            }
        }
        return ok
    }
}
