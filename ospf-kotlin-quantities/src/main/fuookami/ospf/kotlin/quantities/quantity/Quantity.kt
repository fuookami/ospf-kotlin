/**
 * 物理量类 / Physical Quantity Class
 *
 * 核心物理量类，包含值和单位，支持量纲检查和单位转换。 / Core quantity class containing value and unit, supporting dimension checking and unit conversion.
 *
 * 提供完整的算术运算支持，包括加减乘除、比较、单位转换等。 / Provides complete arithmetic operation support including addition, subtraction,
 * multiplication, division, comparison, and unit conversion.
 *
 * 支持的数值类型 / Supported number types:
 * - Int64, IntX (有符号整数 / Signed integers)
 * - UInt64, UIntX (无符号整数 / Unsigned integers)
 * - Flt64, FltX (浮点数 / Floating-point numbers)
*/
package fuookami.ospf.kotlin.quantities.quantity

import java.math.*
import fuookami.ospf.kotlin.math.algebra.concept.*
import fuookami.ospf.kotlin.math.algebra.number.*
import fuookami.ospf.kotlin.math.operator.*
import fuookami.ospf.kotlin.quantities.unit.*
import fuookami.ospf.kotlin.utils.error.*
import fuookami.ospf.kotlin.utils.functional.*

/**
 * 物理量类 / Physical Quantity Class
 *
 * 包含值和单位，支持量纲检查和单位转换。 / Contains value and unit, supporting dimension checking and unit conversion.
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Quantity(Flt64(100.0), Meter)
 * val time = Flt64(10.0) * Second  // 使用扩展运算符 / Using extension operator
 * val speed = distance / time  // Quantity(Flt64(10.0), Meter/Second)
 * ```
 *
 * @param V 值类型 / Value type
 * @property value 物理量的值 / The value of the quantity
 * @property unit 物理量的单位 / The unit of the quantity
*/
data class Quantity<out V>(
    val value: V,
    val unit: PhysicalUnit
)

/**
 * 创建指定值的物理量 / Create a quantity with specified value
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Meter.of(Flt64(100.0))
 * ```
 *
 * @param amount 值 / The value amount
 * @return 物理量 / The quantity
*/
fun <V> PhysicalUnit.of(amount: V): Quantity<V> {
    return Quantity(amount, this)
}

/**
 * 量纲不匹配异常 / Dimension Mismatch Exception
 *
 * 当物理量运算时量纲不匹配时抛出。 / Thrown when dimensions don't match during quantity operations.
 *
 * @param expected 期望的量纲符号 / Expected dimension symbol
 * @param actual 实际的量纲符号 / Actual dimension symbol
 * @param operation 操作名称 / Operation name
*/
class DimensionMismatchException(
    expected: String,
    actual: String,
    operation: String
) : Exception("Dimension mismatch: expected $expected, got $actual for $operation")

/**
 * 单位转换异常 / Unit Conversion Exception
 *
 * 当单位转换失败时抛出。 / Thrown when unit conversion fails.
 *
 * @param message 异常信息 / Exception message
*/
class UnitConversionException(message: String) : Exception(message)

/**
 * 根据值类型尝试单位转换 / Try unit conversion based on value type
 *
 * 内部方法，根据值的实际类型调用对应的转换函数。 / Internal method that calls the appropriate conversion function based on the actual value type.
 *
 * @param unit 目标单位 / Target unit
 * @return 转换后的物理量，或 null 如果无法转换 / Converted quantity, or null if conversion failed
*/
private fun <V> Quantity<V>.tryConvertByValueType(unit: PhysicalUnit): Quantity<V>? {
    return when (value) {
        is Int64 -> convertKnownValueType<V, Int64>(unit) { target -> to(target) }
        is UInt64 -> convertKnownValueType<V, UInt64>(unit) { target -> to(target) }
        is IntX -> convertKnownValueType<V, IntX>(unit) { target -> to(target) }
        is Flt64 -> convertKnownValueType<V, Flt64>(unit) { target -> to(target) }
        is FltX -> convertKnownValueType<V, FltX>(unit) { target -> to(target) }
        else -> if (this.unit == unit) {
            Quantity(this.value, unit)
        } else {
            null
        }
    }
}

/**
 * 转换已知值类型的物理量 / Convert quantity with known value type
 *
 * 内部方法，通过类型擦除转换调用具体的类型化转换函数。 / Internal method that delegates to typed conversion function via type erasure.
 *
 * @param unit 目标单位 / Target unit
 * @param convert 类型化转换函数 / Typed conversion function
 * @return 转换后的物理量，或 null 如果无法转换 / Converted quantity, or null if conversion failed
*/
@Suppress("UNCHECKED_CAST")
private fun <V, T> Quantity<V>.convertKnownValueType(
    unit: PhysicalUnit,
    convert: Quantity<T>.(PhysicalUnit) -> Quantity<T>?
): Quantity<V>? {
    // 调用方已在 when(value) 分支确认 V 的运行时值类型是 T。
    // The caller has checked value in a when branch, so V's runtime value type is T here.
    return (this as Quantity<T>).convert(unit) as Quantity<V>?
}

/**
 * 构建物理量运算失败消息 / Build quantity operation failure message
 *
 * @param lhs 左操作数单位 / Left operand unit
 * @param rhs 右操作数单位 / Right operand unit
 * @param operation 操作名称 / Operation name
 * @return 失败消息字符串 / Failure message string
*/
private fun quantityOperationFailureMessage(lhs: PhysicalUnit, rhs: PhysicalUnit, operation: String): String {
    return if (lhs.quantity != rhs.quantity) {
        "物理量量纲不匹配，无法执行$operation：期望 ${lhs.quantity.dimensionSymbol()}，实际 ${rhs.quantity.dimensionSymbol()}。 / " +
                "Quantity dimension mismatch for $operation: expected ${lhs.quantity.dimensionSymbol()}, got ${rhs.quantity.dimensionSymbol()}."
    } else if (lhs.isPoint != rhs.isPoint) {
        "物理量温度点/温差角色不匹配，无法执行$operation。 / Quantity point/difference role mismatch for $operation."
    } else if (lhs.isAffine || rhs.isAffine) {
        "仿射单位不支持此物理量$operation。 / Affine units are not supported for quantity $operation."
    } else {
        "物理量单位转换失败，无法执行$operation。 / Quantity unit conversion failed for $operation."
    }
}

/** 物理量二元安全运算 / Quantity binary safe operation */
private fun <V> Quantity<V>.quantityBinarySafe(
    other: Quantity<V>,
    operation: String,
    value: Quantity<V>?
): Ret<Quantity<V>> {
    return value?.let { ok(it) }
        ?: Failed(ErrorCode.IllegalArgument, quantityOperationFailureMessage(this.unit, other.unit, operation))
}

private val affineFlt64Tolerance = Flt64(1e-10)
private val affineFltXTolerance = FltX("1e-12")

/**
 * 将值转换为标准单位值 / Convert value to standard unit value
 *
 * @param value 要转换的值 / Value to convert
 * @return 标准单位值，或 null 如果无法转换 / Standard unit value, or null if conversion failed
*/
private fun PhysicalUnit.toStandardValue(value: FltX): FltX? {
    return when (val rule = conversionRule) {
        is UnitConversionRule.Linear -> value * (rule.scale.value ?: return null)
        is UnitConversionRule.Affine -> value * (rule.scale.value ?: return null) + rule.offset
    }
}

/**
 * 转换线性差值为标准单位 / Convert linear difference value to standard unit
 *
 * @param value 要转换的值 / Value to convert
 * @param unit 目标单位 / Target unit
 * @return 转换后的值，或 null 如果无法转换 / Converted value, or null if conversion failed
*/
private fun PhysicalUnit.convertLinearDifferenceValue(value: FltX, unit: PhysicalUnit): FltX? {
    if (quantity != unit.quantity) return null
    val sourceScale = scale.value ?: return null
    val targetScale = unit.scale.value ?: return null
    return value * sourceScale / targetScale
}

// ============================================================================
// 精确有理换算 / Exact rational conversion
// 整数物理量不允许经过浮点中转，比例、偏移与结果都用精确有理数计算。
// Integer quantities never go through floating point: scales, offsets and results are exact rationals.
// ============================================================================

/** 精确比例指数上限，超出后精确幂次代价过大 / Upper bound of exact scale exponents; beyond it exact powers cost too much */
private const val MaxExactScaleExponent = 64

/** 无符号 64 位上界 / Upper bound of unsigned 64-bit integers */
private val UInt64MaxBigInteger: BigInteger = BigInteger("18446744073709551615")

private val Int64MaxBigInteger: BigInteger = BigInteger.valueOf(Long.MAX_VALUE)

private val Int64MinBigInteger: BigInteger = BigInteger.valueOf(Long.MIN_VALUE)

/**
 * 把有限小数精确展开为有理数 / Expand a finite decimal into an exact rational
 *
 * FltX 内部是 BigDecimal，因此总能精确表示为有理数。 / FltX wraps a BigDecimal, so it always has an exact rational value.
 *
 * @return 精确有理数，无法构造时返回 null / Exact rational, or null when it cannot be constructed
 */
private fun BigDecimal.exactRationalOrNull(): RtnX? {
    val unscaled = unscaledValue()
    return if (scale() >= 0) {
        RtnX.ofOrNull(
            num = IntX(unscaled.toString()),
            den = IntX(BigInteger.TEN.pow(scale()).toString())
        )
    } else {
        RtnX.ofOrNull(
            num = IntX(unscaled.multiply(BigInteger.TEN.pow(-scale())).toString()),
            den = IntX.one
        )
    }
}

/**
 * 把单位比例折叠为精确有理数 / Fold the unit scale into an exact rational
 *
 * 逐项读取 `Scale.scales`：`Either.Left` 的 FltX 底数按有限小数精确展开，`Either.Right` 的 RtnX 底数直接使用；
 * 只接受整数指数，无法精确求值时返回 null，绝不近似。
 * Reads `Scale.scales` entry by entry: `Either.Left` FltX bases expand exactly as finite decimals and `Either.Right`
 * RtnX bases are used directly; only integer exponents are accepted and any inexact case returns null instead of approximating.
 *
 * @return 精确比例，或 null 表示无法精确表示 / Exact scale, or null when it is not exactly representable
 */
private fun PhysicalUnit.exactScaleOrNull(): RtnX? {
    var result = RtnX.one
    for ((base, exponent) in scale.scales) {
        val exponentDecimal = exponent.toDecimal().stripTrailingZeros()
        // 指数必须是整数 / The exponent must be an integer
        if (exponentDecimal.scale() > 0 || exponentDecimal.precision() > 9) return null
        val index = exponentDecimal.toBigInteger().toInt()
        if (index < -MaxExactScaleExponent || index > MaxExactScaleExponent) return null

        val baseRational = when (base) {
            is Either.Left -> base.value.toDecimal().exactRationalOrNull()
            is Either.Right -> base.value
        } ?: return null

        // 零底数的负指数没有精确值 / A zero base with a negative exponent has no exact value
        if (index < 0 && (baseRational partialOrd RtnX.zero) is Order.Equal) return null
        result *= baseRational.pow(index)
    }
    return result
}

/**
 * 读取单位的精确仿射偏移量 / Read the unit's exact affine offset
 *
 * 优先使用显式 [UnitConversionRule.Affine.exactOffset]，否则把浮点偏移量按有限小数精确展开；
 * 线性单位没有偏移量，返回零。
 * Prefers an explicit [UnitConversionRule.Affine.exactOffset] and otherwise expands the floating offset exactly as a
 * finite decimal; linear units have no offset and yield zero.
 *
 * @return 精确偏移量，或 null 表示无法精确表示 / Exact offset, or null when it is not exactly representable
 */
private fun PhysicalUnit.exactOffsetOrNull(): RtnX? {
    return when (val rule = conversionRule) {
        is UnitConversionRule.Linear -> RtnX.zero
        is UnitConversionRule.Affine -> rule.exactOffset ?: rule.offset.toDecimal().exactRationalOrNull()
    }
}

/**
 * 把单位值精确换算为标准单位值 / Convert a unit value into the standard unit value exactly
 *
 * @param value 此单位下的精确值 / Exact value in this unit
 * @return 标准单位下的精确值，或 null / Exact standard value, or null
 */
private fun PhysicalUnit.exactStandardValueOrNull(value: RtnX): RtnX? {
    val unitScale = exactScaleOrNull() ?: return null
    val offset = exactOffsetOrNull() ?: return null
    return value * unitScale + offset
}

/**
 * 把标准单位值精确换回本单位 / Convert a standard unit value back into this unit exactly
 *
 * @param standard 标准单位下的精确值 / Exact value in the standard unit
 * @return 此单位下的精确值，或 null / Exact value in this unit, or null
 */
private fun PhysicalUnit.exactValueFromStandardOrNull(standard: RtnX): RtnX? {
    val unitScale = exactScaleOrNull() ?: return null
    if ((unitScale partialOrd RtnX.zero) is Order.Equal) return null
    val offset = exactOffsetOrNull() ?: return null
    return (standard - offset) / unitScale
}

/**
 * 把精确有理数收窄为整数 / Narrow an exact rational into an integer
 *
 * @return 整数值，若存在非零小数部分则返回 null / Integer value, or null when a non-zero fractional part exists
 */
private fun RtnX.toBigIntegerOrNull(): BigInteger? {
    val integral = intDiv(RtnX.one)
    if ((integral partialOrd this) !is Order.Equal) return null
    return BigInteger((num / den).toString())
}

/** Int64 的精确有理值 / Exact rational value of an Int64 */
private fun Int64.exactRationalValue(): RtnX? {
    return RtnX.ofOrNull(IntX(toString()), IntX.one)
}

/** UInt64 的精确有理值 / Exact rational value of a UInt64 */
private fun UInt64.exactRationalValue(): RtnX? {
    return RtnX.ofOrNull(IntX(toString()), IntX.one)
}

/** IntX 的精确有理值 / Exact rational value of an IntX */
private fun IntX.exactRationalValue(): RtnX? {
    return RtnX.ofOrNull(this, IntX.one)
}

/** UIntX 的精确有理值 / Exact rational value of a UIntX */
private fun UIntX.exactRationalValue(): RtnX? {
    return RtnX.ofOrNull(toIntX(), IntX.one)
}

/** 任意数值的精确整数值（仅整数类型）/ Exact integer value of an arbitrary value (integer types only) */
private fun Any?.exactRationalValueOrNull(): RtnX? {
    return when (this) {
        is Int64 -> exactRationalValue()
        is UInt64 -> exactRationalValue()
        is IntX -> exactRationalValue()
        is UIntX -> exactRationalValue()
        else -> null
    }
}

/** 把精确整数写回 Int64，越界返回 null / Wrap an exact integer into Int64, returning null on overflow */
private fun exactIntegerToInt64(integer: BigInteger): Int64? {
    return if (integer >= Int64MinBigInteger && integer <= Int64MaxBigInteger) {
        Int64(integer.toLong())
    } else {
        null
    }
}

/** 把精确整数写回 UInt64，越界或负数返回 null / Wrap an exact integer into UInt64, returning null on overflow or negativity */
private fun exactIntegerToUInt64(integer: BigInteger): UInt64? {
    return if (integer >= BigInteger.ZERO && integer <= UInt64MaxBigInteger) {
        // BigInteger.toLong 对大无符号值会回绕，再按无符号重新解释即可还原
        // BigInteger.toLong wraps for large unsigned values; reinterpreting the result as unsigned restores the value
        UInt64(integer.toLong().toULong())
    } else {
        null
    }
}

/** 把精确整数写回 IntX / Wrap an exact integer into IntX */
private fun exactIntegerToIntX(integer: BigInteger): IntX? {
    return IntX(integer.toString())
}

/**
 * 把精确标准值写回指定单位，要求结果为精确整数 / Write an exact standard value back into a unit as an exact integer
 *
 * @param unit 目标单位 / Target unit
 * @param standard 标准单位下的精确值 / Exact value in the standard unit
 * @param wrap 整数写回函数 / Integer wrapping function
 * @return 结果物理量，或 null 表示非整数或越界 / Result quantity, or null when non-integral or out of range
 */
private fun <V> wrapExactStandardValue(
    unit: PhysicalUnit,
    standard: RtnX,
    wrap: (BigInteger) -> V?
): Quantity<V>? {
    val value = unit.exactValueFromStandardOrNull(standard) ?: return null
    val integer = value.toBigIntegerOrNull() ?: return null
    val wrapped = wrap(integer) ?: return null
    return Quantity(wrapped, unit)
}

/**
 * 整数物理量的精确单位转换 / Exact unit conversion for integer quantities
 *
 * 点与差值角色必须一致，换算结果必须恰好是目标类型可表示的整数。
 * Point and difference roles must match, and the result must be exactly an integer representable by the target type.
 *
 * @param unit 目标单位 / Target unit
 * @param read 整数读取函数 / Integer reading function
 * @param wrap 整数写回函数 / Integer wrapping function
 * @return 转换后的物理量，或 null / Converted quantity, or null
 */
private fun <V> Quantity<V>.toIntegerExactly(
    unit: PhysicalUnit,
    read: (V) -> RtnX?,
    wrap: (BigInteger) -> V?
): Quantity<V>? {
    if (this.unit.quantity != unit.quantity || this.unit.isPoint != unit.isPoint) return null
    if (this.unit == unit) return Quantity(this.value, unit)
    val value = read(this.value) ?: return null
    val standard = this.unit.exactStandardValueOrNull(value) ?: return null
    return wrapExactStandardValue(unit, standard, wrap)
}

/**
 * 整数物理量的精确加减 / Exact addition and subtraction for integer quantities
 *
 * 全程使用精确有理数，绝不回绕或截断；越界即失败。同时处理点/温差角色：
 * 点 + 点、差值 - 点失败；点 - 点得到左操作数的线性差值单位；点 ± 差值保持点；差值 ± 差值保持差值。
 * Every step uses exact rationals, never wrapping or truncating; an out-of-range result fails. The point/difference
 * roles are honoured too: point + point and difference - point fail, point - point yields the left operand's linear
 * difference unit, point ± difference stays a point and difference ± difference stays a difference.
 *
 * @param other 另一个物理量 / Another quantity
 * @param subtract 是否执行减法 / Whether to subtract
 * @param read 整数读取函数 / Integer reading function
 * @param wrap 整数写回函数 / Integer wrapping function
 * @return 结果物理量，或 null / Result quantity, or null
 */
private fun <V> Quantity<V>.integerExactBinaryOrNull(
    other: Quantity<V>,
    subtract: Boolean,
    read: (V) -> RtnX?,
    wrap: (BigInteger) -> V?
): Quantity<V>? {
    if (this.unit.quantity != other.unit.quantity) return null
    val thisValue = read(this.value) ?: return null
    val otherValue = read(other.value) ?: return null
    val thisIsPoint = this.unit.isPoint
    val otherIsPoint = other.unit.isPoint

    // 点与差值角色决定结果语义；点 + 点、差值 - 点没有物理意义。
    // The point/difference roles decide the result semantics; point + point and difference - point are meaningless.
    if (!subtract && thisIsPoint && otherIsPoint) return null
    if (subtract && !thisIsPoint && otherIsPoint) return null

    // 同单位直接整数加减，不经过比例换算，因此不会因为比例不可精确表示而误判失败。
    // Same units add and subtract directly as integers, without scale conversion, so an inexactly representable
    // scale never causes a spurious failure.
    if (this.unit == other.unit) {
        val combined = if (subtract) thisValue - otherValue else thisValue + otherValue
        val resultUnit = if (subtract && thisIsPoint) this.unit.linearDifferenceUnit() else this.unit
        return wrapExactRational(combined, resultUnit, wrap)
    }

    val thisStandard = this.unit.exactStandardValueOrNull(thisValue) ?: return null
    val otherStandard = other.unit.exactStandardValueOrNull(otherValue) ?: return null
    val combinedStandard = if (subtract) thisStandard - otherStandard else thisStandard + otherStandard

    return when {
        subtract && thisIsPoint -> wrapExactStandardValue(this.unit.linearDifferenceUnit(), combinedStandard, wrap)
        thisIsPoint -> wrapExactStandardValue(this.unit, combinedStandard, wrap)
        otherIsPoint -> wrapExactStandardValue(other.unit, combinedStandard, wrap)
        // 两种差值单位相加时沿用浮点路径的“偏向较小比例单位”规则，减少缩放误差。
        // Adding two difference units follows the floating path's "prefer the smaller scale" rule to limit scaling loss.
        subtract -> wrapExactStandardValue(this.unit, combinedStandard, wrap)
        else -> {
            val resultUnit = preferredExactResultUnit(lhs = this.unit, rhs = other.unit) ?: this.unit
            wrapExactStandardValue(resultUnit, combinedStandard, wrap)
        }
    }
}

/**
 * 把精确有理值直接写回指定单位，要求结果为精确整数 / Wrap an exact rational into a unit as an exact integer
 *
 * 用于同单位的整数加减：值已经是该单位的整数，无需再做比例换算。
 * Used by integer addition and subtraction within one unit: the value already is an integer in that unit, so no
 * scale conversion is needed.
 *
 * @param value 该单位下的精确值 / Exact value in that unit
 * @param unit 结果单位 / Result unit
 * @param wrap 整数写回函数 / Integer wrapping function
 * @return 结果物理量，或 null / Result quantity, or null
 */
private fun <V> wrapExactRational(value: RtnX, unit: PhysicalUnit, wrap: (BigInteger) -> V?): Quantity<V>? {
    val integer = value.toBigIntegerOrNull() ?: return null
    val wrapped = wrap(integer) ?: return null
    return Quantity(wrapped, unit)
}

/**
 * 选择精度损失较小的结果单位 / Choose the result unit with the smaller precision loss
 *
 * @param lhs 左操作数单位 / Left operand unit
 * @param rhs 右操作数单位 / Right operand unit
 * @return 比例较小的一方，无法精确比较时返回 null / The unit with the smaller scale, or null when it cannot be compared exactly
 */
private fun preferredExactResultUnit(lhs: PhysicalUnit, rhs: PhysicalUnit): PhysicalUnit? {
    val lhsScale = lhs.exactScaleOrNull() ?: return null
    val rhsScale = rhs.exactScaleOrNull() ?: return null
    return if ((lhsScale partialOrd rhsScale) is Order.Greater) rhs else lhs
}

/**
 * 两个整数物理量的精确比较 / Exact comparison of two integer quantities
 *
 * 比较标准单位下的精确有理值，而不是先换算到目标单位，因此 `1 delta(°F)` 与 `1 delta(°C)` 也能精确比较。
 * Compares exact rational standard-unit values instead of converting into the target unit first, so
 * `1 delta(°F)` and `1 delta(°C)` still compare exactly.
 *
 * @param lhs 左操作数 / Left operand
 * @param rhs 右操作数 / Right operand
 * @return 序关系，或 null 表示无法精确比较 / Order relation, or null when it cannot be compared exactly
 */
private fun <V> exactIntegerOrderOrNull(lhs: Quantity<V>, rhs: Quantity<V>): Order? {
    val lhsValue = lhs.value.exactRationalValueOrNull() ?: return null
    val rhsValue = rhs.value.exactRationalValueOrNull() ?: return null
    val lhsStandard = lhs.unit.exactStandardValueOrNull(lhsValue) ?: return null
    val rhsStandard = rhs.unit.exactStandardValueOrNull(rhsValue) ?: return null
    return lhsStandard partialOrd rhsStandard
}

/**
 * 比较两个 Flt64 值的仿射序关系 / Compare affine order relation of two Flt64 values
 *
 * @param lhs 左操作数 / Left operand
 * @param rhs 右操作数 / Right operand
 * @return 序关系 / Order relation
*/
private fun affineOrder(lhs: Flt64, rhs: Flt64): Order {
    val diff = lhs - rhs
    return if (diff.abs() <= affineFlt64Tolerance) {
        Order.Equal
    } else if (diff < Flt64.zero) {
        Order.Less()
    } else {
        Order.Greater()
    }
}

/**
 * 比较两个 FltX 值的仿射序关系 / Compare affine order relation of two FltX values
 *
 * @param lhs 左操作数 / Left operand
 * @param rhs 右操作数 / Right operand
 * @return 序关系 / Order relation
*/
private fun affineOrder(lhs: FltX, rhs: FltX): Order {
    val diff = lhs - rhs
    return if (diff.abs() <= affineFltXTolerance) {
        Order.Equal
    } else if (diff < FltX.zero) {
        Order.Less()
    } else {
        Order.Greater()
    }
}

/**
 * 比较两个点/仿射物理量的序关系 / Compare order relation of two point or affine quantities
 *
 * 温度点（摄氏、华氏、开尔文、兰氏度）之间通过标准温度比较；温差之间走普通线性路径。
 * Temperature points (Celsius, Fahrenheit, Kelvin, Rankine) compare through the standard temperature,
 * while temperature differences take the ordinary linear path.
 *
 * @param lhs 左操作数 / Left operand
 * @param rhs 右操作数 / Right operand
 * @return 序关系，或 null 如果无法比较 / Order relation, or null if incomparable
 */
private fun affineOrderOf(lhs: Quantity<*>, rhs: Quantity<*>): Order? {
    if (lhs.unit.quantity != rhs.unit.quantity) return null
    // 点与差值角色不同则不可比较 / A point and a difference are never comparable
    if (lhs.unit.isPoint != rhs.unit.isPoint) return null
    if (!lhs.unit.isPoint && !lhs.unit.isAffine && !rhs.unit.isAffine) return null

    val lhsValue = lhs.value
    val rhsValue = rhs.value
    return when {
        lhsValue is Flt64 && rhsValue is Flt64 -> {
            val converted = rhs.unit.convertValue(rhsValue.toFltX(), lhs.unit)?.toFlt64() ?: return null
            affineOrder(lhsValue, converted)
        }

        lhsValue is FltX && rhsValue is FltX -> {
            val converted = rhs.unit.convertValue(rhsValue, lhs.unit) ?: return null
            affineOrder(lhsValue, converted)
        }

        else -> null
    }
}

/**
 * 构建仿射运算失败消息（单参数） / Build affine operation failure message (single param)
 *
 * @param unit 物理单位 / Physical unit
 * @param operation 操作名称 / Operation name
 * @return 失败消息字符串 / Failure message string
*/
private fun quantityAffineOperationFailureMessage(unit: PhysicalUnit, operation: String): String {
    return "仿射单位不支持此物理量$operation：$unit。请使用线性差值单位。 / " +
            "Affine unit is not supported for quantity $operation: $unit. Use a linear difference unit instead."
}

/**
 * 构建仿射运算失败消息（双参数） / Build affine operation failure message (dual param)
 *
 * @param lhs 左操作数单位 / Left operand unit
 * @param rhs 右操作数单位 / Right operand unit
 * @param operation 操作名称 / Operation name
 * @return 失败消息字符串 / Failure message string
*/
private fun quantityAffineOperationFailureMessage(lhs: PhysicalUnit, rhs: PhysicalUnit, operation: String): String {
    return "仿射单位不支持此物理量$operation：$lhs 与 $rhs。请使用线性差值单位。 / " +
            "Affine units are not supported for quantity $operation: $lhs and $rhs. Use linear difference units instead."
}

/** 物理量一元安全运算 / Quantity unary safe operation */
private fun <V> quantityUnarySafe(
    unit: PhysicalUnit,
    operation: String,
    value: Quantity<V>?
): Ret<Quantity<V>> {
    return value?.let { ok(it) }
        ?: Failed(ErrorCode.IllegalArgument, quantityAffineOperationFailureMessage(unit, operation))
}

/** 物理量维度二元安全运算 / Quantity dimension binary safe operation */
private fun <V> quantityDimensionBinarySafe(
    lhs: PhysicalUnit,
    rhs: PhysicalUnit,
    operation: String,
    value: Quantity<V>?
): Ret<Quantity<V>> {
    return value?.let { ok(it) }
        ?: Failed(ErrorCode.IllegalArgument, quantityAffineOperationFailureMessage(lhs, rhs, operation))
}

/**
 * 点/仿射感知的双单位操作分派 / Dispatch a point- or affine-aware binary operation
 *
 * 只有两侧都是普通线性差值时才走线性路径；任一侧是点（含仿射温标点与零偏移温标点）都走点感知路径。
 * Only two ordinary linear differences take the linear path; any point (an affine scale point or a zero-offset
 * scale point) takes the point-aware path.
 *
 * @param other 另一个物理量 / Another quantity
 * @return 若需要点感知处理返回 true / True when point-aware handling is required
 */
private fun <V> Quantity<V>.requiresPointAware(other: Quantity<V>): Boolean {
    return this.unit.isPoint || other.unit.isPoint || this.unit.isAffine || other.unit.isAffine
}

/**
 * Flt64 点感知加法 / Flt64 point-aware addition
 *
 * 点 + 点失败；点 ± 差值得到点；差值 + 点得到点。
 * Point + point fails; point ± difference stays a point; difference + point yields a point.
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，或 null 如果无法执行 / Sum quantity, or null when it is invalid
 */
private fun Quantity<Flt64>.plusPointAwareFlt64(other: Quantity<Flt64>): Quantity<Flt64>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (this.unit.isPoint && other.unit.isPoint) return null

    return if (this.unit.isPoint) {
        if (other.unit.isAffine) return null
        val delta = other.unit.convertLinearDifferenceValue(other.value.toFltX(), this.unit) ?: return null
        Quantity(this.value + delta.toFlt64(), this.unit)
    } else if (other.unit.isPoint) {
        if (this.unit.isAffine) return null
        val delta = this.unit.convertLinearDifferenceValue(this.value.toFltX(), other.unit) ?: return null
        Quantity(other.value + delta.toFlt64(), other.unit)
    } else {
        // 两侧都是仿射而没有点角色，说明是非法构造，直接失败。
        // Both sides affine without a point role means an invalid construction, so fail.
        null
    }
}

/**
 * FltX 点感知加法 / FltX point-aware addition
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，或 null 如果无法执行 / Sum quantity, or null when it is invalid
 */
private fun Quantity<FltX>.plusPointAwareFltX(other: Quantity<FltX>): Quantity<FltX>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (this.unit.isPoint && other.unit.isPoint) return null

    return if (this.unit.isPoint) {
        if (other.unit.isAffine) return null
        val delta = other.unit.convertLinearDifferenceValue(other.value, this.unit) ?: return null
        Quantity(this.value + delta, this.unit)
    } else if (other.unit.isPoint) {
        if (this.unit.isAffine) return null
        val delta = this.unit.convertLinearDifferenceValue(this.value, other.unit) ?: return null
        Quantity(other.value + delta, other.unit)
    } else {
        null
    }
}

/**
 * Flt64 点感知减法 / Flt64 point-aware subtraction
 *
 * 点 - 点得到左操作数的线性温差单位；点 - 差值得到点；差值 - 点失败。
 * Point - point yields the left operand's linear difference unit; point - difference stays a point;
 * difference - point fails.
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，或 null 如果无法执行 / Difference quantity, or null when it is invalid
 */
private fun Quantity<Flt64>.minusPointAwareFlt64(other: Quantity<Flt64>): Quantity<Flt64>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (!this.unit.isPoint && other.unit.isPoint) return null

    return if (this.unit.isPoint && other.unit.isPoint) {
        val lhsStandard = this.unit.toStandardValue(this.value.toFltX()) ?: return null
        val rhsStandard = other.unit.toStandardValue(other.value.toFltX()) ?: return null
        val difference = lhsStandard - rhsStandard
        val differenceUnit = this.unit.linearDifferenceUnit()
        val differenceScale = differenceUnit.scale.value ?: return null
        Quantity((difference / differenceScale).toFlt64(), differenceUnit)
    } else if (this.unit.isPoint) {
        if (other.unit.isAffine) return null
        val delta = other.unit.convertLinearDifferenceValue(other.value.toFltX(), this.unit) ?: return null
        Quantity(this.value - delta.toFlt64(), this.unit)
    } else {
        // 两侧都是普通差值或无点的仿射值，由调用方保证不会进入这里。
        // Both sides are plain differences or pointless affine values; callers never route them here.
        null
    }
}

/**
 * FltX 点感知减法 / FltX point-aware subtraction
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，或 null 如果无法执行 / Difference quantity, or null when it is invalid
 */
private fun Quantity<FltX>.minusPointAwareFltX(other: Quantity<FltX>): Quantity<FltX>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (!this.unit.isPoint && other.unit.isPoint) return null

    return if (this.unit.isPoint && other.unit.isPoint) {
        val lhsStandard = this.unit.toStandardValue(this.value) ?: return null
        val rhsStandard = other.unit.toStandardValue(other.value) ?: return null
        val difference = lhsStandard - rhsStandard
        val differenceUnit = this.unit.linearDifferenceUnit()
        val differenceScale = differenceUnit.scale.value ?: return null
        Quantity(difference / differenceScale, differenceUnit)
    } else if (this.unit.isPoint) {
        if (other.unit.isAffine) return null
        val delta = other.unit.convertLinearDifferenceValue(other.value, this.unit) ?: return null
        Quantity(this.value - delta, this.unit)
    } else {
        null
    }
}

/** 物理量线性二元运算（返回 null）/ Quantity linear binary operation (returns null) */
private fun <V> Quantity<V>.linearQuantityBinaryOrNull(
    other: Quantity<V>,
    convert: Quantity<V>.(PhysicalUnit) -> Quantity<V>?,
    combine: (V, V) -> V
): Quantity<V>? {
    // 点与仿射值不走线性路径，避免把温度点当成可自由缩放的差值。
    // Points and affine values never take the linear path, so a temperature point is not treated as a scalable difference.
    if (this.unit.isPoint || other.unit.isPoint || this.unit.isAffine || other.unit.isAffine) return null
    if (this.unit.quantity != other.unit.quantity) return null
    return if (this.unit == other.unit) {
        Quantity(combine(this.value, other.value), this.unit)
    } else if (this.unit.quantity == other.unit.quantity) {
        val thisScale = this.unit.scale.value ?: return null
        val otherScale = other.unit.scale.value ?: return null
        if (thisScale leq otherScale) {
            val converted = other.convert(this.unit) ?: return null
            Quantity(combine(this.value, converted.value), this.unit)
        } else {
            val converted = this.convert(other.unit) ?: return null
            Quantity(combine(converted.value, other.value), other.unit)
        }
    } else {
        null
    }
}

/**
 * 用指定值创建物理量 / Create quantity with specified value
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Meter.withValue(Flt64(100.0))
 * ```
 *
 * @param value 值 / The value
 * @return 物理量 / The quantity
*/
fun <V> PhysicalUnit.withValue(value: V): Quantity<V> {
    return Quantity(value, this)
}

/**
 * 创建零值物理量 / Create zero quantity
 *
 * 示例 / Example:
 * ```kotlin
 * val zero = Meter.zero(Flt64.constants)
 * ```
 *
 * @param constants 算术常量 / Arithmetic constants
 * @return 零值物理量 / Zero quantity
*/
fun <V> PhysicalUnit.zero(constants: ArithmeticConstants<V>): Quantity<V> {
    return Quantity(constants.zero, this)
}

/**
 * 创建一值物理量 / Create one quantity
 *
 * 示例 / Example:
 * ```kotlin
 * val one = Meter.one(Flt64.constants)
 * ```
 *
 * @param constants 算术常量 / Arithmetic constants
 * @return 一值物理量 / One quantity
*/
fun <V> PhysicalUnit.one(constants: ArithmeticConstants<V>): Quantity<V> {
    return Quantity(constants.one, this)
}

/**
 * 创建二值物理量 / Create two quantity
 *
 * 示例 / Example:
 * ```kotlin
 * val two = Meter.two(Flt64.constants)
 * ```
 *
 * @param constants 实数常量 / Real number constants
 * @return 二值物理量 / Two quantity
*/
fun <V : RealNumber<V>> PhysicalUnit.two(constants: RealNumberConstants<V>): Quantity<V> {
    return Quantity(constants.two, this)
}

/**
 * 创建三值物理量 / Create three quantity
 *
 * @param constants 实数常量 / Real number constants
 * @return 三值物理量 / Three quantity
*/
fun <V : RealNumber<V>> PhysicalUnit.three(constants: RealNumberConstants<V>): Quantity<V> {
    return Quantity(constants.three, this)
}

/**
 * 创建五值物理量 / Create five quantity
 *
 * @param constants 实数常量 / Real number constants
 * @return 五值物理量 / Five quantity
*/
fun <V : RealNumber<V>> PhysicalUnit.five(constants: RealNumberConstants<V>): Quantity<V> {
    return Quantity(constants.five, this)
}

/**
 * 创建十值物理量 / Create ten quantity
 *
 * @param constants 实数常量 / Real number constants
 * @return 十值物理量 / Ten quantity
*/
fun <V : RealNumber<V>> PhysicalUnit.ten(constants: RealNumberConstants<V>): Quantity<V> {
    return Quantity(constants.ten, this)
}

/**
 * 创建 pi 值物理量 / Create pi quantity
 *
 * @param constants 浮点数常量 / Floating number constants
 * @return pi 值物理量 / Pi quantity
*/
fun <V : FloatingNumber<V>> PhysicalUnit.pi(constants: FloatingNumberConstants<V>): Quantity<V> {
    return Quantity(constants.pi, this)
}

/**
 * 创建 e 值物理量 / Create e quantity
 *
 * @param constants 浮点数常量 / Floating number constants
 * @return e 值物理量 / e quantity
*/
fun <V : FloatingNumber<V>> PhysicalUnit.e(constants: FloatingNumberConstants<V>): Quantity<V> {
    return Quantity(constants.e, this)
}

// ============================================================================
// 比较操作 / Comparison operations
// 比较操作需要相同单位 / Comparison requires same unit
// 同量纲异单位会尝试单位转换 / Same dimension different units will try unit conversion
// 不同量纲返回 false/null / Different dimensions return false/null
// ============================================================================

/**
 * 判断两个物理量是否相等 / Check if two quantities are equal
 *
 * 同单位比较值；同量纲异单位尝试转换后比较；异量纲或点/温差角色不一致返回 false。
 * Compares values for the same unit; tries conversion for the same dimension in different units;
 * returns false for different dimensions or mismatched point/difference roles.
 *
 * 示例 / Example:
 * ```kotlin
 * val a = Flt64(1000.0) * Meter
 * val b = Flt64(1.0) * Kilometer
 * val result = a eq b  // true
 * ```
 *
 * @param other 另一个物理量 / Another quantity
 * @return 是否相等 / Whether equal
*/
infix fun <V> Quantity<V>.eq(other: Quantity<V>): Boolean where V : Eq<V> {
    // 温度点与温差永不相等，即使量纲相同。 / A temperature point never equals a temperature difference, even in the same dimension.
    if (this.unit.isPoint != other.unit.isPoint) return false
    return if (this.unit == other.unit) {
        this.value eq other.value
    } else if (this.unit.quantity == other.unit.quantity) {
        affineOrderOf(this, other)?.let { return it is Order.Equal }
        val converted = other.tryConvertByValueType(this.unit) ?: return false
        this.value eq converted.value
    } else {
        false
    }
}

/**
 * 判断两个物理量是否不相等 / Check if two quantities are not equal
 *
 * @param other 另一个物理量 / Another quantity
 * @return 是否不相等 / Whether not equal
*/
infix fun <V> Quantity<V>.neq(other: Quantity<V>): Boolean where V : Eq<V> {
    // neq 始终是 eq 的逻辑补，点与温差角色不一致时必然不相等。
    // neq is always the logical complement of eq; a mismatched point/difference role is necessarily unequal.
    if (this.unit.isPoint != other.unit.isPoint) return true
    return if (this.unit == other.unit) {
        this.value neq other.value
    } else if (this.unit.quantity == other.unit.quantity) {
        affineOrderOf(this, other)?.let { return it !is Order.Equal }
        val converted = other.tryConvertByValueType(this.unit) ?: return true
        this.value neq converted.value
    } else {
        true
    }
}

/**
 * 比较两个物理量的部分序关系 / Compare partial order of two quantities
 *
 * 返回 Order.Less、Order.Equal、Order.Greater 或 null（无法比较）。
 * Returns Order.Less, Order.Equal, Order.Greater, or null (incomparable).
 *
 * @param other 另一个物理量 / Another quantity
 * @return 序关系，或 null 如果无法比较 / Order relation, or null if incomparable
*/
infix fun <V> Quantity<V>.partialOrd(other: Quantity<V>): Order? where V : PartialOrd<V> {
    if (this.unit.isPoint != other.unit.isPoint) return null
    if (this.unit.quantity != other.unit.quantity) return null
    exactIntegerOrderOrNull(this, other)?.let { return it }
    return if (this.unit == other.unit) {
        this.value partialOrd other.value
    } else {
        affineOrderOf(this, other)?.let { return it }
        val converted = other.tryConvertByValueType(this.unit) ?: return null
        this.value partialOrd converted.value
    }
}

/**
 * 判断是否小于 / Check if less than
 *
 * @param other 另一个物理量 / Another quantity
 * @return 是否小于，或 null 如果无法比较 / Whether less than, or null if incomparable
*/
infix fun <V> Quantity<V>.ls(other: Quantity<V>): Boolean? where V : Ord<V> {
    return partialOrd(other)?.let { it is Order.Less }
}

/**
 * 判断是否小于等于 / Check if less than or equal
 *
 * @param other 另一个物理量 / Another quantity
 * @return 是否小于等于，或 null 如果无法比较 / Whether less than or equal, or null if incomparable
*/
infix fun <V> Quantity<V>.leq(other: Quantity<V>): Boolean? where V : Ord<V> {
    return partialOrd(other)?.let { it is Order.Less || it is Order.Equal }
}

/**
 * 判断是否大于 / Check if greater than
 *
 * @param other 另一个物理量 / Another quantity
 * @return 是否大于，或 null 如果无法比较 / Whether greater than, or null if incomparable
*/
infix fun <V> Quantity<V>.gr(other: Quantity<V>): Boolean? where V : Ord<V> {
    return partialOrd(other)?.let { it is Order.Greater }
}

/**
 * 判断是否大于等于 / Check if greater than or equal
 *
 * @param other 另一个物理量 / Another quantity
 * @return 是否大于等于，或 null 如果无法比较 / Whether greater than or equal, or null if incomparable
*/
infix fun <V> Quantity<V>.geq(other: Quantity<V>): Boolean? where V : Ord<V> {
    return partialOrd(other)?.let { it is Order.Greater || it is Order.Equal }
}

// ============================================================================
// 数值类型转换 / Number type conversions
// ============================================================================

/**
 * 转换为 Int64 物理量 / Convert to Int64 quantity
 *
 * @return Int64 物理量 / Int64 quantity
*/
fun <V : RealNumber<V>> Quantity<V>.toInt64(): Quantity<Int64> {
    return Quantity(this.value.toInt64(), this.unit)
}

/**
 * 转换为 UInt64 物理量 / Convert to UInt64 quantity
 *
 * @return UInt64 物理量 / UInt64 quantity
*/
fun <V : RealNumber<V>> Quantity<V>.toUInt64(): Quantity<UInt64> {
    return Quantity(this.value.toUInt64(), this.unit)
}

/**
 * 转换为 IntX 物理量 / Convert to IntX quantity
 *
 * @return IntX 物理量 / IntX quantity
*/
fun <V : RealNumber<V>> Quantity<V>.toIntX(): Quantity<IntX> {
    return Quantity(this.value.toIntX(), this.unit)
}

/**
 * 转换为 Flt64 物理量 / Convert to Flt64 quantity
 *
 * @return Flt64 物理量 / Flt64 quantity
*/
fun <V : RealNumber<V>> Quantity<V>.toFlt64(): Quantity<Flt64> {
    return Quantity(this.value.toFlt64(), this.unit)
}

/**
 * 转换为 FltX 物理量 / Convert to FltX quantity
 *
 * @return FltX 物理量 / FltX quantity
*/
fun <V : RealNumber<V>> Quantity<V>.toFltX(): Quantity<FltX> {
    return Quantity(this.value.toFltX(), this.unit)
}

/**
 * 向下取整 / Floor the value
 *
 * @return 取整后的物理量 / Floored quantity
*/
fun <F : FloatingImpl<F>> Quantity<F>.floor(): Quantity<F> {
    return Quantity(value.floor(), unit)
}

/**
 * 向上取整 / Ceil the value
 *
 * @return 取整后的物理量 / Ceiled quantity
*/
fun <F : FloatingImpl<F>> Quantity<F>.ceil(): Quantity<F> {
    return Quantity(value.ceil(), unit)
}

/**
 * 四舍五入 / Round the value
 *
 * @return 取整后的物理量 / Rounded quantity
*/
fun <F : FloatingImpl<F>> Quantity<F>.round(): Quantity<F> {
    return Quantity(value.round(), unit)
}

// ============================================================================
// 单位转换 / Unit conversion
// 整数类型：非整数转换因子返回 null（请使用 Flt64 进行精确转换）
// Integer types: exact rational conversion succeeds only when the result is an integer
// ============================================================================

/**
 * Int64 物理量的单位转换 / Unit conversion for Int64 quantity
 *
 * 全部通过精确有理数换算（比例与仿射偏移量都不经过浮点中转），只有结果恰好是可表示的 Int64 时成功。
 * 温度点与温差禁止互转；点之间可跨温标精确换算，结果非整数时返回 null，例如 0 °C → 32 °F 成功、0 °C → K 失败。
 * Every step uses exact rationals (scales and affine offsets never go through floating point) and succeeds only
 * when the result is exactly a representable Int64. Temperature points never convert to differences; point
 * conversions can cross scales, for example 0 °C → 32 °F succeeds while 0 °C → K is non-integral and returns null.
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Int64(1000) * Meter
 * val km = distance.to(Kilometer)  // Quantity(Int64(1), Kilometer)
 *
 * val time = Int64(1) * Minute
 * val seconds = time.to(Second)  // Quantity(Int64(60), Second)
 *
 * val hours = time.to(Hour)  // null (结果 1/60 不是整数 / result 1/60 is not an integer)
 * ```
 *
 * @param unit 目标单位 / Target unit
 * @return 转换后的物理量，或 null 如果无法精确转换 / Converted quantity, or null when it cannot be converted exactly
*/
@JvmName("convertQuantityInt64")
fun Quantity<Int64>.to(unit: PhysicalUnit): Quantity<Int64>? {
    return toIntegerExactly(
        unit = unit,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToInt64
    )
}

/**
 * UInt64 物理量的单位转换 / Unit conversion for UInt64 quantity
 *
 * 精确换算；结果必须是非负且可表示的 UInt64，否则返回 null。 / Exact conversion; the result must be a
 * non-negative representable UInt64, otherwise null.
 *
 * @param unit 目标单位 / Target unit
 * @return 转换后的物理量，或 null 如果无法精确转换 / Converted quantity, or null when it cannot be converted exactly
*/
@JvmName("convertQuantityUInt64")
fun Quantity<UInt64>.to(unit: PhysicalUnit): Quantity<UInt64>? {
    return toIntegerExactly(
        unit = unit,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToUInt64
    )
}

/**
 * IntX 物理量的单位转换 / Unit conversion for IntX quantity
 *
 * 精确换算；IntX 无界，只要结果是整数就总能表示。 / Exact conversion; IntX is unbounded, so any integral result fits.
 *
 * @param unit 目标单位 / Target unit
 * @return 转换后的物理量，或 null 如果无法精确转换 / Converted quantity, or null when it cannot be converted exactly
*/
fun Quantity<IntX>.to(unit: PhysicalUnit): Quantity<IntX>? {
    return toIntegerExactly(
        unit = unit,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToIntX
    )
}

/**
 * Flt64 物理量的单位转换 / Unit conversion for Flt64 quantity
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(1000.0) * Meter
 * val km = distance.to(Kilometer)  // Quantity(Flt64(1.0), Kilometer)
 * ```
 *
 * @param unit 目标单位 / Target unit
 * @return 转换后的物理量，或 null 如果无法转换 / Converted quantity, or null if conversion failed
*/
@JvmName("convertQuantityFlt64")
fun Quantity<Flt64>.to(unit: PhysicalUnit): Quantity<Flt64>? {
    // 点与温差角色必须一致 / The point and difference roles must match
    if (this.unit.quantity != unit.quantity || this.unit.isPoint != unit.isPoint) return null
    return if (this.unit == unit) {
        Quantity(this.value, unit)
    } else if (this.unit.isAffine || unit.isAffine) {
        // 仿射转换需要完整的值转换，不能只用比例因子
        // Affine conversion requires full value conversion, not just a scale factor
        this.unit.convertValue(this.value.toFltX(), unit)?.let {
            Quantity(it.toFlt64(), unit)
        }
    } else {
        this.unit.to(unit)?.value?.let {
            Quantity(it.toFlt64() * this.value, unit)
        }
    }
}

/**
 * FltX 物理量的单位转换 / Unit conversion for FltX quantity
 *
 * @param unit 目标单位 / Target unit
 * @return 转换后的物理量，或 null 如果无法转换 / Converted quantity, or null if conversion failed
*/
@JvmName("convertQuantityFltX")
fun Quantity<FltX>.to(unit: PhysicalUnit): Quantity<FltX>? {
    // 点与温差角色必须一致 / The point and difference roles must match
    if (this.unit.quantity != unit.quantity || this.unit.isPoint != unit.isPoint) return null
    return if (this.unit == unit) {
        Quantity(this.value, unit)
    } else if (this.unit.isAffine || unit.isAffine) {
        // 仿射转换需要完整的值转换，不能只用比例因子
        // Affine conversion requires full value conversion, not just a scale factor
        this.unit.convertValue(this.value, unit)?.let {
            Quantity(it, unit)
        }
    } else {
        this.unit.to(unit)?.value?.let {
            Quantity(it.toFltX() * this.value, unit)
        }
    }
}

// ============================================================================
// 物理量创建运算符 / Quantity creation operators
// ============================================================================

/**
 * 数值与单位的乘法运算符 / Multiplication operator for number and unit
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(100.0) * Meter
 * ```
 *
 * @param unit 单位 / Unit
 * @return 物理量 / Quantity
*/
operator fun <V : Arithmetic<V>> V.times(unit: PhysicalUnit): Quantity<V> {
    return Quantity(this, unit)
}

/**
 * Int 与单位的乘法运算符（转换为 Int64） / Multiplication operator for Int and unit (converts to Int64)
 *
 * 示例 / Example:
 * ```kotlin
 * val count = 5 * Meter  // Quantity(Int64(5), Meter)
 * ```
 *
 * @param unit 单位 / Unit
 * @return Int64 物理量 / Int64 quantity
*/
operator fun Int.times(unit: PhysicalUnit): Quantity<Int64> {
    return Quantity(Int64(this.toLong()), unit)
}

/**
 * UInt 与单位的乘法运算符（转换为 UInt64） / Multiplication operator for UInt and unit (converts to UInt64)
 *
 * @param unit 单位 / Unit
 * @return UInt64 物理量 / UInt64 quantity
*/
operator fun UInt.times(unit: PhysicalUnit): Quantity<UInt64> {
    return Quantity(UInt64(this.toULong()), unit)
}

/**
 * BigInteger 与单位的乘法运算符（转换为 IntX） / Multiplication operator for BigInteger and unit (converts to IntX)
 *
 * @param unit 单位 / Unit
 * @return IntX 物理量 / IntX quantity
*/
operator fun BigInteger.times(unit: PhysicalUnit): Quantity<IntX> {
    return Quantity(IntX(this), unit)
}

/**
 * Double 与单位的乘法运算符（转换为 Flt64） / Multiplication operator for Double and unit (converts to Flt64)
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = 100.0 * Meter  // Quantity(Flt64(100.0), Meter)
 * ```
 *
 * @param unit 单位 / Unit
 * @return Flt64 物理量 / Flt64 quantity
*/
operator fun Double.times(unit: PhysicalUnit): Quantity<Flt64> {
    return Quantity(Flt64(this), unit)
}

/**
 * BigDecimal 与单位的乘法运算符（转换为 FltX） / Multiplication operator for BigDecimal and unit (converts to FltX)
 *
 * @param unit 单位 / Unit
 * @return FltX 物理量 / FltX quantity
*/
operator fun BigDecimal.times(unit: PhysicalUnit): Quantity<FltX> {
    return Quantity(FltX(this), unit)
}

// ============================================================================
// 加法运算 / Addition operations
// 同单位直接相加；同量纲异单位转换后相加；失败返回 null 或 Ret 失败
// Same unit adds directly; same dimension different units converts then adds;
// failures return null or Ret failure
// ============================================================================

/**
 * Int64 物理量的加法 / Addition for Int64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityInt64")
operator fun Quantity<Int64>.plus(other: Quantity<Int64>): Quantity<Int64>? {
    return plusOrNull(other)
}

/**
 * Int64 物理量的安全加法 / Safe addition for Int64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量结果 / Sum quantity result
*/
@JvmName("plusQuantityInt64Safe")
fun Quantity<Int64>.plusSafe(other: Quantity<Int64>): Ret<Quantity<Int64>> {
    return quantityBinarySafe(other, "addition", plusOrNull(other))
}

/**
 * Int64 物理量的可空加法 / Nullable addition for Int64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityInt64OrNull")
fun Quantity<Int64>.plusOrNull(other: Quantity<Int64>): Quantity<Int64>? {
    // 整数加法始终走精确路径：既不回绕也不截断，越界即失败，并处理点/温差角色。
    // Integer addition always uses the exact path: it neither wraps nor truncates, an out-of-range result fails, and
    // the point/difference roles are honoured.
    return integerExactBinaryOrNull(
        other = other,
        subtract = false,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToInt64
    )
}

/**
 * UInt64 物理量的加法 / Addition for UInt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityUInt64")
operator fun Quantity<UInt64>.plus(other: Quantity<UInt64>): Quantity<UInt64>? {
    return plusOrNull(other)
}

/**
 * UInt64 物理量的安全加法 / Safe addition for UInt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量结果 / Sum quantity result
*/
@JvmName("plusQuantityUInt64Safe")
fun Quantity<UInt64>.plusSafe(other: Quantity<UInt64>): Ret<Quantity<UInt64>> {
    return quantityBinarySafe(other, "addition", plusOrNull(other))
}

/**
 * UInt64 物理量的可空加法 / Nullable addition for UInt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityUInt64OrNull")
fun Quantity<UInt64>.plusOrNull(other: Quantity<UInt64>): Quantity<UInt64>? {
    return integerExactBinaryOrNull(
        other = other,
        subtract = false,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToUInt64
    )
}

/**
 * IntX 物理量的加法 / Addition for IntX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityIntX")
operator fun Quantity<IntX>.plus(other: Quantity<IntX>): Quantity<IntX>? {
    return plusOrNull(other)
}

/**
 * IntX 物理量的安全加法 / Safe addition for IntX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量结果 / Sum quantity result
*/
@JvmName("plusQuantityIntXSafe")
fun Quantity<IntX>.plusSafe(other: Quantity<IntX>): Ret<Quantity<IntX>> {
    return quantityBinarySafe(other, "addition", plusOrNull(other))
}

/**
 * IntX 物理量的可空加法 / Nullable addition for IntX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityIntXOrNull")
fun Quantity<IntX>.plusOrNull(other: Quantity<IntX>): Quantity<IntX>? {
    return integerExactBinaryOrNull(
        other = other,
        subtract = false,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToIntX
    )
}

/**
 * Flt64 物理量的加法 / Addition for Flt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityFlt64")
operator fun Quantity<Flt64>.plus(other: Quantity<Flt64>): Quantity<Flt64>? {
    return plusOrNull(other)
}

/**
 * Flt64 物理量的安全加法 / Safe addition for Flt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量结果 / Sum quantity result
*/
@JvmName("plusQuantityFlt64Safe")
fun Quantity<Flt64>.plusSafe(other: Quantity<Flt64>): Ret<Quantity<Flt64>> {
    return quantityBinarySafe(other, "addition", plusOrNull(other))
}

/**
 * Flt64 物理量的可空加法 / Nullable addition for Flt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityFlt64OrNull")
fun Quantity<Flt64>.plusOrNull(other: Quantity<Flt64>): Quantity<Flt64>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (requiresPointAware(other)) {
        return plusPointAwareFlt64(other)
    }
    return linearQuantityBinaryOrNull(other, { unit -> to(unit) }) { lhs, rhs -> lhs + rhs }
}

/**
 * FltX 物理量的加法 / Addition for FltX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityFltX")
operator fun Quantity<FltX>.plus(other: Quantity<FltX>): Quantity<FltX>? {
    return plusOrNull(other)
}

/**
 * FltX 物理量的安全加法 / Safe addition for FltX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量结果 / Sum quantity result
*/
@JvmName("plusQuantityFltXSafe")
fun Quantity<FltX>.plusSafe(other: Quantity<FltX>): Ret<Quantity<FltX>> {
    return quantityBinarySafe(other, "addition", plusOrNull(other))
}

/**
 * FltX 物理量的可空加法 / Nullable addition for FltX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相加后的物理量，失败时返回 null / Sum quantity, or null on failure
*/
@JvmName("plusQuantityFltXOrNull")
fun Quantity<FltX>.plusOrNull(other: Quantity<FltX>): Quantity<FltX>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (requiresPointAware(other)) {
        return plusPointAwareFltX(other)
    }
    return linearQuantityBinaryOrNull(other, { unit -> to(unit) }) { lhs, rhs -> lhs + rhs }
}

// ============================================================================
// 减法运算 / Subtraction operations
// ============================================================================

/**
 * Int64 物理量的减法 / Subtraction for Int64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityInt64")
operator fun Quantity<Int64>.minus(other: Quantity<Int64>): Quantity<Int64>? {
    return minusOrNull(other)
}

/**
 * Int64 物理量的安全减法 / Safe subtraction for Int64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量结果 / Difference quantity result
*/
@JvmName("minusQuantityInt64Safe")
fun Quantity<Int64>.minusSafe(other: Quantity<Int64>): Ret<Quantity<Int64>> {
    return quantityBinarySafe(other, "subtraction", minusOrNull(other))
}

/**
 * Int64 物理量的可空减法 / Nullable subtraction for Int64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityInt64OrNull")
fun Quantity<Int64>.minusOrNull(other: Quantity<Int64>): Quantity<Int64>? {
    return integerExactBinaryOrNull(
        other = other,
        subtract = true,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToInt64
    )
}

/**
 * UInt64 物理量的减法 / Subtraction for UInt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityUInt64")
operator fun Quantity<UInt64>.minus(other: Quantity<UInt64>): Quantity<UInt64>? {
    return minusOrNull(other)
}

/**
 * UInt64 物理量的安全减法 / Safe subtraction for UInt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量结果 / Difference quantity result
*/
@JvmName("minusQuantityUInt64Safe")
fun Quantity<UInt64>.minusSafe(other: Quantity<UInt64>): Ret<Quantity<UInt64>> {
    return quantityBinarySafe(other, "subtraction", minusOrNull(other))
}

/**
 * UInt64 物理量的可空减法 / Nullable subtraction for UInt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityUInt64OrNull")
fun Quantity<UInt64>.minusOrNull(other: Quantity<UInt64>): Quantity<UInt64>? {
    return integerExactBinaryOrNull(
        other = other,
        subtract = true,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToUInt64
    )
}

/**
 * IntX 物理量的减法 / Subtraction for IntX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityIntX")
operator fun Quantity<IntX>.minus(other: Quantity<IntX>): Quantity<IntX>? {
    return minusOrNull(other)
}

/**
 * IntX 物理量的安全减法 / Safe subtraction for IntX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量结果 / Difference quantity result
*/
@JvmName("minusQuantityIntXSafe")
fun Quantity<IntX>.minusSafe(other: Quantity<IntX>): Ret<Quantity<IntX>> {
    return quantityBinarySafe(other, "subtraction", minusOrNull(other))
}

/**
 * IntX 物理量的可空减法 / Nullable subtraction for IntX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityIntXOrNull")
fun Quantity<IntX>.minusOrNull(other: Quantity<IntX>): Quantity<IntX>? {
    return integerExactBinaryOrNull(
        other = other,
        subtract = true,
        read = { it.exactRationalValue() },
        wrap = ::exactIntegerToIntX
    )
}

/**
 * Flt64 物理量的减法 / Subtraction for Flt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityFlt64")
operator fun Quantity<Flt64>.minus(other: Quantity<Flt64>): Quantity<Flt64>? {
    return minusOrNull(other)
}

/**
 * Flt64 物理量的安全减法 / Safe subtraction for Flt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量结果 / Difference quantity result
*/
@JvmName("minusQuantityFlt64Safe")
fun Quantity<Flt64>.minusSafe(other: Quantity<Flt64>): Ret<Quantity<Flt64>> {
    return quantityBinarySafe(other, "subtraction", minusOrNull(other))
}

/**
 * Flt64 物理量的可空减法 / Nullable subtraction for Flt64 quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityFlt64OrNull")
fun Quantity<Flt64>.minusOrNull(other: Quantity<Flt64>): Quantity<Flt64>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (requiresPointAware(other)) {
        return minusPointAwareFlt64(other)
    }
    return linearQuantityBinaryOrNull(other, { unit -> to(unit) }) { lhs, rhs -> lhs - rhs }
}

/**
 * FltX 物理量的减法 / Subtraction for FltX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityFltX")
operator fun Quantity<FltX>.minus(other: Quantity<FltX>): Quantity<FltX>? {
    return minusOrNull(other)
}

/**
 * FltX 物理量的安全减法 / Safe subtraction for FltX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量结果 / Difference quantity result
*/
@JvmName("minusQuantityFltXSafe")
fun Quantity<FltX>.minusSafe(other: Quantity<FltX>): Ret<Quantity<FltX>> {
    return quantityBinarySafe(other, "subtraction", minusOrNull(other))
}

/**
 * FltX 物理量的可空减法 / Nullable subtraction for FltX quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相减后的物理量，失败时返回 null / Difference quantity, or null on failure
*/
@JvmName("minusQuantityFltXOrNull")
fun Quantity<FltX>.minusOrNull(other: Quantity<FltX>): Quantity<FltX>? {
    if (this.unit.quantity != other.unit.quantity) return null
    if (requiresPointAware(other)) {
        return minusPointAwareFltX(other)
    }
    return linearQuantityBinaryOrNull(other, { unit -> to(unit) }) { lhs, rhs -> lhs - rhs }
}

// ============================================================================
// 乘法运算 / Multiplication operations
// 物理量相乘产生新的量纲（例如：距离 * 时间 = 距离*时间）
// Multiplying quantities produces new dimension (e.g., distance * time = distance*time)
// ============================================================================

/**
 * 物理量之间的乘法 / Multiplication between quantities
 *
 * 不同量纲相乘，产生新的量纲。 / Multiplying different dimensions produces a new dimension.
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(100.0) * Meter
 * val time = Flt64(10.0) * Second
 * val speed = distance * time  // Quantity(Flt64(1000.0), Meter*Second)
 * ```
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相乘后的物理量，失败时返回 null / Product quantity, or null on failure
*/
operator fun <V> Quantity<V>.times(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Times<V, V> {
    return timesOrNull(other)
}

/**
 * 物理量之间的安全乘法 / Safe multiplication between quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相乘后的物理量结果 / Product quantity result
*/
fun <V> Quantity<V>.timesSafe(other: Quantity<V>): Ret<Quantity<V>> where V : Arithmetic<V>, V : Times<V, V> {
    return quantityDimensionBinarySafe(
        lhs = this.unit,
        rhs = other.unit,
        operation = "multiplication",
        value = timesOrNull(other)
    )
}

/**
 * 物理量之间的可空乘法 / Nullable multiplication between quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相乘后的物理量，失败时返回 null / Product quantity, or null on failure
*/
fun <V> Quantity<V>.timesOrNull(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Times<V, V> {
    // 乘除等不可失败 API 仍只看仿射角色，与 C# 保持一致的既有边界。
    // The non-failing multiplication/division APIs still gate on the affine role only, matching the existing C# boundary.
    if (this.unit.isAffine || other.unit.isAffine) return null
    // 不同量纲相乘，产生新的量纲 / Different dimensions multiply to produce new dimension
    val newUnit = this.unit * other.unit
    return Quantity(this.value * other.value, newUnit)
}

/**
 * 物理量与标量的乘法 / Multiplication between quantity and scalar
 *
 * @param other 标量值 / Scalar value
 * @return 相乘后的物理量，失败时返回 null / Product quantity, or null on failure
*/
operator fun <V> Quantity<V>.times(other: V): Quantity<V>? where V : Arithmetic<V>, V : Times<V, V> {
    return timesOrNull(other)
}

/**
 * 物理量与标量的安全乘法 / Safe multiplication between quantity and scalar
 *
 * @param other 标量值 / Scalar value
 * @return 相乘后的物理量结果 / Product quantity result
*/
fun <V> Quantity<V>.timesSafe(other: V): Ret<Quantity<V>> where V : Arithmetic<V>, V : Times<V, V> {
    return quantityUnarySafe(
        unit = this.unit,
        operation = "multiplication",
        value = timesOrNull(other)
    )
}

/**
 * 物理量与标量的可空乘法 / Nullable multiplication between quantity and scalar
 *
 * @param other 标量值 / Scalar value
 * @return 相乘后的物理量，失败时返回 null / Product quantity, or null on failure
*/
fun <V> Quantity<V>.timesOrNull(other: V): Quantity<V>? where V : Arithmetic<V>, V : Times<V, V> {
    if (this.unit.isAffine) return null
    return Quantity(this.value * other, this.unit)
}

/**
 * 标量与物理量的乘法 / Multiplication between scalar and quantity
 *
 * @param other 物理量 / Quantity
 * @return 相乘后的物理量，失败时返回 null / Product quantity, or null on failure
*/
operator fun <V> V.times(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Times<V, V> {
    return timesOrNull(other)
}

/**
 * 标量与物理量的安全乘法 / Safe multiplication between scalar and quantity
 *
 * @param other 物理量 / Quantity
 * @return 相乘后的物理量结果 / Product quantity result
*/
fun <V> V.timesSafe(other: Quantity<V>): Ret<Quantity<V>> where V : Arithmetic<V>, V : Times<V, V> {
    return quantityUnarySafe(
        unit = other.unit,
        operation = "multiplication",
        value = timesOrNull(other)
    )
}

/**
 * 标量与物理量的可空乘法 / Nullable multiplication between scalar and quantity
 *
 * @param other 物理量 / Quantity
 * @return 相乘后的物理量，失败时返回 null / Product quantity, or null on failure
*/
fun <V> V.timesOrNull(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Times<V, V> {
    if (other.unit.isAffine) return null
    return Quantity(this * other.value, other.unit)
}

// ============================================================================
// 除法运算 / Division operations
// 物理量相除产生新的量纲（例如：距离 / 时间 = 速度）
// Dividing quantities produces new dimension (e.g., distance / time = speed)
// ============================================================================

/**
 * 物理量之间的除法 / Division between quantities
 *
 * 不同量纲相除，产生新的量纲。 / Dividing different dimensions produces a new dimension.
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(100.0) * Meter
 * val time = Flt64(10.0) * Second
 * val speed = distance / time  // Quantity(Flt64(10.0), Meter/Second)
 * ```
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相除后的物理量，失败时返回 null / Quotient quantity, or null on failure
*/
operator fun <V> Quantity<V>.div(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Div<V, V> {
    return divOrNull(other)
}

/**
 * 物理量之间的安全除法 / Safe division between quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相除后的物理量结果 / Quotient quantity result
*/
fun <V> Quantity<V>.divSafe(other: Quantity<V>): Ret<Quantity<V>> where V : Arithmetic<V>, V : Div<V, V> {
    return quantityDimensionBinarySafe(
        lhs = this.unit,
        rhs = other.unit,
        operation = "division",
        value = divOrNull(other)
    )
}

/**
 * 物理量之间的可空除法 / Nullable division between quantities
 *
 * @param other 另一个物理量 / Another quantity
 * @return 相除后的物理量，失败时返回 null / Quotient quantity, or null on failure
*/
fun <V> Quantity<V>.divOrNull(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Div<V, V> {
    if (this.unit.isAffine || other.unit.isAffine) return null
    // 不同量纲相除，产生新的量纲 / Different dimensions divide to produce new dimension
    val newUnit = this.unit / other.unit
    return Quantity(this.value / other.value, newUnit)
}

/**
 * 物理量与标量的除法 / Division between quantity and scalar
 *
 * @param other 标量值 / Scalar value
 * @return 相除后的物理量，失败时返回 null / Quotient quantity, or null on failure
*/
operator fun <V> Quantity<V>.div(other: V): Quantity<V>? where V : Arithmetic<V>, V : Div<V, V> {
    return divOrNull(other)
}

/**
 * 物理量与标量的安全除法 / Safe division between quantity and scalar
 *
 * @param other 标量值 / Scalar value
 * @return 相除后的物理量结果 / Quotient quantity result
*/
fun <V> Quantity<V>.divSafe(other: V): Ret<Quantity<V>> where V : Arithmetic<V>, V : Div<V, V> {
    return quantityUnarySafe(
        unit = this.unit,
        operation = "division",
        value = divOrNull(other)
    )
}

/**
 * 物理量与标量的可空除法 / Nullable division between quantity and scalar
 *
 * @param other 标量值 / Scalar value
 * @return 相除后的物理量，失败时返回 null / Quotient quantity, or null on failure
*/
fun <V> Quantity<V>.divOrNull(other: V): Quantity<V>? where V : Arithmetic<V>, V : Div<V, V> {
    if (this.unit.isAffine) return null
    return Quantity(this.value / other, this.unit)
}

/**
 * 标量与物理量的除法 / Division between scalar and quantity
 *
 * 结果物理量的单位为原单位的倒数。 / Result quantity's unit is the reciprocal of the original unit.
 *
 * @param other 物理量 / Quantity
 * @return 相除后的物理量，失败时返回 null / Quotient quantity, or null on failure
*/
operator fun <V> V.div(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Div<V, V> {
    return divOrNull(other)
}

/**
 * 标量与物理量的安全除法 / Safe division between scalar and quantity
 *
 * @param other 物理量 / Quantity
 * @return 相除后的物理量结果 / Quotient quantity result
*/
fun <V> V.divSafe(other: Quantity<V>): Ret<Quantity<V>> where V : Arithmetic<V>, V : Div<V, V> {
    return quantityUnarySafe(
        unit = other.unit,
        operation = "division",
        value = divOrNull(other)
    )
}

/**
 * 标量与物理量的可空除法 / Nullable division between scalar and quantity
 *
 * 结果物理量的单位为原单位的倒数。 / Result quantity's unit is the reciprocal of the original unit.
 *
 * @param other 物理量 / Quantity
 * @return 相除后的物理量，失败时返回 null / Quotient quantity, or null on failure
*/
fun <V> V.divOrNull(other: Quantity<V>): Quantity<V>? where V : Arithmetic<V>, V : Div<V, V> {
    if (other.unit.isAffine) return null
    return Quantity(this / other.value, other.unit.reciprocal())
}

// ============================================================================
// 负号运算 / Negation operation
// ============================================================================

/**
 * 物理量的负号运算 / Negation of quantity
 *
 * @return 负值物理量，失败时返回 null / Negated quantity, or null on failure
*/
operator fun <V> Quantity<V>.unaryMinus(): Quantity<V>? where V : Arithmetic<V>, V : Neg<V> {
    return unaryMinusOrNull()
}

/**
 * 物理量的安全负号运算 / Safe negation of quantity
 *
 * @return 负值物理量结果 / Negated quantity result
*/
fun <V> Quantity<V>.unaryMinusSafe(): Ret<Quantity<V>> where V : Arithmetic<V>, V : Neg<V> {
    return quantityUnarySafe(
        unit = this.unit,
        operation = "negation",
        value = unaryMinusOrNull()
    )
}

/**
 * 物理量的可空负号运算 / Nullable negation of quantity
 *
 * @return 负值物理量，失败时返回 null / Negated quantity, or null on failure
*/
fun <V> Quantity<V>.unaryMinusOrNull(): Quantity<V>? where V : Arithmetic<V>, V : Neg<V> {
    if (this.unit.isAffine) return null
    return Quantity(-this.value, this.unit)
}

// ============================================================================
// 单位转换方法（带错误处理）/ Unit conversion methods (with error handling)
// ============================================================================

/**
 * 转换到另一个单位（带错误处理） / Convert to another unit (with error handling)
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(1000.0) * Meter
 * val km = distance.convertTo(Kilometer)  // Quantity(Flt64(1.0), Kilometer)
 *
 * val time = Flt64(5.0) * Second
 * val result = time.convertTo(Meter)  // null (量纲不匹配 / dimension mismatch)
 * ```
 *
 * @param unit 目标单位 / Target unit
 * @return 转换后的物理量，如果量纲不匹配返回 null / Converted quantity, or null if dimensions don't match
*/
fun <V> Quantity<V>.convertTo(unit: PhysicalUnit): Quantity<V>? {
    if (!this.unit.sameDimension(unit) || this.unit.isPoint != unit.isPoint) {
        return null
    }

    return this.tryConvertByValueType(unit)
}

/**
 * 转换到标准单位 / Convert to standard unit
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(1000.0) * Meter
 * val standard = distance.toStandardUnit(UnitSystem.SI)  // Quantity(Flt64(1000.0), Meter)
 *
 * val mass = Flt64(1.0) * Pound
 * val standardMass = mass.toStandardUnit(UnitSystem.SI)  // Quantity(Flt64(0.45359237), Kilogram)
 * ```
 *
 * @param system 单位系统 / Unit system
 * @return 转换后的物理量，如果无法转换返回 null / Converted quantity, or null if conversion failed
*/
fun <V> Quantity<V>.toStandardUnit(system: UnitSystem): Quantity<V>? {
    val pointStandardUnit = system.standardUnitForDimension(this.unit.quantity) ?: return null
    // 差值必须换到差值的标准单位：SI 的温度标准单位是开尔文**点**，直接转换会被点/温差角色检查拒绝。
    // A difference must convert into a difference standard unit: the SI temperature standard is the Kelvin
    // **point**, so converting into it directly would be rejected by the point/difference role check.
    val standardUnit = if (this.unit.isPoint) pointStandardUnit else pointStandardUnit.linearDifferenceUnit()
    return convertTo(standardUnit)
}

// ============================================================================
// 值类型映射方法 / Value type mapping methods
// ============================================================================

/**
 * 映射值类型 / Map value type
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(100.0) * Meter
 * val doubled = distance.mapValue { it * Flt64(2.0) }  // Quantity(Flt64(200.0), Meter)
 * ```
 *
 * @param f 值转换函数 / Value transformation function
 * @return 映射后的物理量 /Mapped quantity
*/
fun <V, U> Quantity<V>.mapValue(f: (V) -> U): Quantity<U> {
    return Quantity(f(this.value), this.unit)
}

/**
 * 尝试映射值类型 / Try to map value type
 *
 * 示例 / Example:
 * ```kotlin
 * val distance = Flt64(100.0) * Meter
 * val result = distance.tryMapValue { v -> v.toInt64OrNull() }  // Quantity(Int64(100), Meter) or null
 * ```
 *
 * @param f 值转换函数，可能失败 / Value transformation function that may fail
 * @return 映射后的物理量，或 null 如果转换失败 /Mapped quantity, or null if transformation failed
*/
fun <V, U> Quantity<V>.tryMapValue(f: (V) -> U?): Quantity<U>? {
    val newValue = f(this.value) ?: return null
    return Quantity(newValue, this.unit)
}
