package fuookami.ospf.kotlin.core.model.constraint_programming

import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import fuookami.ospf.kotlin.utils.functional.Failed
import fuookami.ospf.kotlin.math.algebra.number.Int64
import fuookami.ospf.kotlin.core.solver.report.VariableId
import fuookami.ospf.kotlin.core.solver.report.ConstraintId
import fuookami.ospf.kotlin.core.solver.report.ModelElementOrigin
import fuookami.ospf.kotlin.core.variable.IntVar

class IntervalVariableTest {
    @Test
    fun intervalShouldValidateEndAndOptionalPresence() {
        val valid = IntervalVariable(
            id = "fixed",
            start = ConstraintProgrammingExpression.Constant(Int64.zero),
            size = ConstraintProgrammingExpression.Constant(Int64(3)),
            end = ConstraintProgrammingExpression.Constant(Int64(3))
        ).value!!
        assertEquals(true, valid.evaluate(emptyMap()).value!!.present)

        val invalid = IntervalVariable(
            id = "invalid",
            start = ConstraintProgrammingExpression.Constant(Int64.zero),
            size = ConstraintProgrammingExpression.Constant(Int64(3)),
            end = ConstraintProgrammingExpression.Constant(Int64(4))
        ).value!!
        assertIs<Failed<*, *, *>>(invalid.evaluate(emptyMap()))

        val optional = IntervalVariable(
            id = "optional",
            start = ConstraintProgrammingExpression.Constant(Int64(0)),
            size = ConstraintProgrammingExpression.Constant(Int64(100)),
            end = ConstraintProgrammingExpression.Constant(Int64(100)),
            presence = BooleanLiteral.False
        ).value!!
        assertEquals(false, optional.evaluate(emptyMap()).value!!.present)
    }

    @Test
    fun noOverlapShouldRespectHalfOpenIntervalsAndOptionalIntervals() {
        val first = interval("first", 0, 3, 3)
        val second = interval("second", 3, 2, 5)
        val overlap = interval("overlap", 2, 2, 4)
        val noOverlap = NoOverlap(listOf(first, second)).value!!
        assertEquals(true, noOverlap.isSatisfied(emptyMap()).value)
        assertEquals(false, NoOverlap(listOf(first, overlap)).value!!.isSatisfied(emptyMap()).value)

        val optional = IntervalVariable(
            id = "disabled",
            start = ConstraintProgrammingExpression.Constant(Int64(1)),
            size = ConstraintProgrammingExpression.Constant(Int64(100)),
            end = ConstraintProgrammingExpression.Constant(Int64(101)),
            presence = BooleanLiteral.False
        ).value!!
        assertEquals(true, NoOverlap(listOf(first, optional)).value!!.isSatisfied(emptyMap()).value)
    }

    @Test
    fun cumulativeShouldCheckPeakLoadAndInputShape() {
        val first = interval("first", 0, 3, 3)
        val second = interval("second", 1, 2, 3)
        val demands = listOf(
            ConstraintProgrammingExpression.Constant(Int64(2)),
            ConstraintProgrammingExpression.Constant(Int64(3))
        )
        val capacity = ConstraintProgrammingExpression.Constant(Int64(4))
        val cumulative = Cumulative(listOf(first, second), demands, capacity).value!!
        assertEquals(false, cumulative.isSatisfied(emptyMap()).value)
        assertEquals(
            true,
            Cumulative(
                listOf(first, second),
                demands,
                ConstraintProgrammingExpression.Constant(Int64(5))
            ).value!!.isSatisfied(emptyMap()).value
        )
        assertIs<Failed<*, *, *>>(
            Cumulative(listOf(first), demands, capacity)
        )
    }

    @Test
    fun privateConstructorTypesShouldKeepGeneratedCopyPrivate() {
        val privateConstructorTypes = listOf(
            IntervalVariable::class.java,
            NoOverlap::class.java,
            Cumulative::class.java
        )
        for (type in privateConstructorTypes) {
            val declaredCopyMethods = type.declaredMethods.filter { isGeneratedInstanceCopyMethod(it.name) }
            assertTrue(
                declaredCopyMethods.isNotEmpty(),
                "${type.name} 应仍由 data class 生成 copy / ${type.name} should still generate the data class copy"
            )
            assertTrue(
                declaredCopyMethods.all { Modifier.isPrivate(it.modifiers) },
                "${type.name} 的 copy 不应是 public；@ConsistentCopyVisibility 应使其与私有主构造器保持一致 / " +
                    "${type.name} copy must not be public and must follow the private primary constructor"
            )
        }
    }

    @Test
    fun registeredIntervalAndSchedulingConstraintsKeepStableBindingInSnapshot() {
        val model = ConstraintProgrammingModel(
            name = "interval-stable-binding",
            identityNamespace = "fixture-cp",
            identitySchemaVersion = "1.0"
        )
        try {
            val startA = IntVar("stable-interval-a")
            val startB = IntVar("stable-interval-b")
            val startAId = VariableId("variable:stable-interval-a")
            val startBId = VariableId("variable:stable-interval-b")
            assertTrue(
                model.registerVariable(
                    id = startAId,
                    variable = startA,
                    domain = IntegerDomain.interval(0, 5).value!!,
                    scope = "STABLE",
                    origin = "legacy/interval-a"
                ).ok
            )
            assertTrue(
                model.registerVariable(
                    id = startBId,
                    variable = startB,
                    domain = IntegerDomain.interval(0, 5).value!!,
                    scope = "STABLE",
                    origin = "legacy/interval-b"
                ).ok
            )

            fun interval(name: String, start: IntVar, origin: String): IntervalVariable {
                return IntervalVariable(
                    id = "interval:$name",
                    start = ConstraintProgrammingExpression.Variable(start),
                    size = ConstraintProgrammingExpression.Constant(Int64(2)),
                    end = ConstraintProgrammingExpression.Linear(
                        terms = listOf(ConstraintProgrammingExpression.Term(start, Int64.one)),
                        constant = Int64(2)
                    ),
                    scope = "STABLE",
                    origin = origin
                ).value!!
            }

            val intervalA = interval("a", startA, "legacy/interval-a")
            val intervalB = interval("b", startB, "legacy/interval-b")
            assertTrue(model.registerInterval(intervalA).ok)
            assertTrue(model.registerInterval(intervalB).ok)
            assertTrue(
                model.addConstraint(
                    NoOverlap(listOf(intervalA, intervalB)).value!!,
                    id = "constraint:no-overlap"
                ).ok
            )
            assertTrue(
                model.addConstraint(
                    Cumulative(
                        intervals = listOf(intervalA, intervalB),
                        demands = listOf(
                            ConstraintProgrammingExpression.Variable(startA),
                            ConstraintProgrammingExpression.Variable(startB)
                        ),
                        capacity = ConstraintProgrammingExpression.Variable(startB)
                    ).value!!,
                    id = "constraint:cumulative"
                ).ok
            )

            val snapshot = model.snapshot().value!!
            assertEquals(
                listOf(IntervalId("interval:a"), IntervalId("interval:b")),
                snapshot.intervals.map { it.id }
            )
            val boundIntervalA = snapshot.intervals[0]
            val boundIntervalB = snapshot.intervals[1]
            assertEquals("stable", boundIntervalA.scope)
            assertEquals("stable", boundIntervalB.scope)
            assertEquals(setOf(startAId), boundIntervalA.variables)
            assertEquals(setOf(startBId), boundIntervalB.variables)
            assertEquals(
                listOf(ModelElementOrigin("legacy-origin", "legacy/interval-a")),
                boundIntervalA.identityProvenance
            )
            assertEquals(
                listOf(ModelElementOrigin("legacy-origin", "legacy/interval-b")),
                boundIntervalB.identityProvenance
            )

            val boundNoOverlap = assertIs<NoOverlap>(
                snapshot.constraints.single { it.id == ConstraintId("constraint:no-overlap") }.constraint
            )
            assertEquals(
                listOf(IntervalId("interval:a"), IntervalId("interval:b")),
                boundNoOverlap.intervals.map { it.id }
            )
            assertEquals(setOf(startAId), boundNoOverlap.intervals[0].variables)
            assertEquals(setOf(startBId), boundNoOverlap.intervals[1].variables)
            assertEquals(intervalA.scope, boundNoOverlap.intervals[0].scope)
            assertEquals(intervalB.scope, boundNoOverlap.intervals[1].scope)

            val boundCumulative = assertIs<Cumulative>(
                snapshot.constraints.single { it.id == ConstraintId("constraint:cumulative") }.constraint
            )
            assertEquals(
                listOf(IntervalId("interval:a"), IntervalId("interval:b")),
                boundCumulative.intervals.map { it.id }
            )
            assertEquals(
                listOf(setOf(startAId), setOf(startBId)),
                boundCumulative.demands.map { it.variables }
            )
            assertEquals(setOf(startBId), boundCumulative.capacity.variables)
        } finally {
            model.close()
        }
    }

    /**
     * 判断 JVM 方法是否属于 data class 生成的实例 copy 方法。 / Whether a JVM method is the generated data-class instance `copy`.
     *
     * value class 参数会把方法名修饰成 `copy-STrk0UI`；默认参数桥接 `copy$default` 属于实现细节，不参与本断言。 /
     * Value-class parameters mangle the name to `copy-STrk0UI`; the `copy$default` bridge is an implementation detail and is ignored here.
     */
    private fun isGeneratedInstanceCopyMethod(methodName: String): Boolean {
        if (methodName.endsWith("\$default")) {
            return false
        }
        return methodName == "copy" || methodName.startsWith("copy-")
    }

    private fun interval(id: String, start: Long, size: Long, end: Long): IntervalVariable {
        return IntervalVariable(
            id = id,
            start = ConstraintProgrammingExpression.Constant(Int64(start)),
            size = ConstraintProgrammingExpression.Constant(Int64(size)),
            end = ConstraintProgrammingExpression.Constant(Int64(end))
        ).value!!
    }
}
