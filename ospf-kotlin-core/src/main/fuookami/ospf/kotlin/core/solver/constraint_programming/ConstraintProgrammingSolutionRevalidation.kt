package fuookami.ospf.kotlin.core.solver.constraint_programming

import fuookami.ospf.kotlin.core.model.constraint_programming.ConstraintProgrammingModelSnapshot
import fuookami.ospf.kotlin.utils.error.ErrorCode
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.utils.functional.Fatal
import fuookami.ospf.kotlin.utils.functional.Ok
import fuookami.ospf.kotlin.utils.functional.Ret
import fuookami.ospf.kotlin.utils.functional.ok

/**
 * Final CP solution revalidation shared by exact CP providers. Backend feasibility tolerances may
 * accept an integer assignment that violates the original CP model; before publishing a feasible or
 * optimal report, the extracted solution must satisfy every original variable domain, every interval
 * definition and every CP constraint.
 *
 * 精确 CP provider 共用的最终解复验。后端可行性容差可能接受违反原始 CP 模型的整数赋值；在发布可行或
 * 最优报告前，提取出的解必须满足全部原始变量值域、interval 定义与 CP 约束。
 */
object ConstraintProgrammingSolutionRevalidation {
    fun validate(
        snapshot: ConstraintProgrammingModelSnapshot,
        solution: ConstraintProgrammingSolution
    ): Ret<Unit> {
        for (variable in snapshot.variables) {
            val value = solution.values[variable.id]
                ?: return Failed(
                    ErrorCode.ORSolutionInvalid,
                    "CP 解缺少变量值：${variable.id} / CP solution misses variable value: ${variable.id}"
                )
            if (!variable.domain.contains(value)) {
                return Failed(
                    ErrorCode.ORSolutionInvalid,
                    "CP 解变量超出值域：${variable.id}=$value / CP solution variable is outside its domain: ${variable.id}=$value"
                )
            }
        }
        for (interval in snapshot.intervals) {
            val expected = solution.intervals[interval.id]
                ?: return Failed(
                    ErrorCode.ORSolutionInvalid,
                    "CP 解缺少 interval：${interval.id} / CP solution misses interval: ${interval.id}"
                )
            when (val evaluated = interval.evaluate(solution.values)) {
                is Ok -> if (evaluated.value != expected) {
                    return Failed(
                        ErrorCode.ORSolutionInvalid,
                        "CP interval 复验不一致：${interval.id} / CP interval revalidation mismatch: ${interval.id}"
                    )
                }
                is Failed -> return Failed(
                    ErrorCode.ORSolutionInvalid,
                    "CP interval 复验失败：${interval.id}: ${evaluated.error.message} / CP interval revalidation failed: ${interval.id}"
                )
                is Fatal -> return Failed(
                    ErrorCode.ORSolutionInvalid,
                    "CP interval 复验失败：${interval.id}: ${evaluated.errors.joinToString { it.message }} / CP interval revalidation failed: ${interval.id}"
                )
            }
        }
        for (constraint in snapshot.constraints) {
            when (val checked = constraint.constraint.isSatisfied(solution.values)) {
                is Ok -> if (checked.value != true) {
                    return Failed(
                        ErrorCode.ORSolutionInvalid,
                        "CP 解违反约束：${constraint.id}（${constraint.name}） / CP solution violates constraint: ${constraint.id} (${constraint.name})"
                    )
                }
                is Failed -> return Failed(
                    ErrorCode.ORSolutionInvalid,
                    "CP 约束复验失败：${constraint.id}: ${checked.error.message} / CP constraint revalidation failed: ${constraint.id}"
                )
                is Fatal -> return Failed(
                    ErrorCode.ORSolutionInvalid,
                    "CP 约束复验失败：${constraint.id}: ${checked.errors.joinToString { it.message }} / CP constraint revalidation failed: ${constraint.id}"
                )
            }
        }
        return ok(Unit)
    }
}
