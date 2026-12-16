/**
 * 温度点与温差角色回归测试 / Temperature point and difference role regression tests
 *
 * 验收标准 / Acceptance criteria:
 * 1. 开尔文、兰氏度是线性换算的温度**点**（isPoint = true），温差单位是独立对象。
 * 2. 温度点与温差禁止互转、互比较；点-点得到左侧温差单位；点±温差保持点。
 * 3. 点+点、温差-点失败；乘除、标量缩放和取负继续遵循既有 isAffine 限制，因此线性 Kelvin/Rankine 点仍通过单位层检查。
 *    Point + point and difference - point fail; multiplication, scalar scaling and negation retain the existing
 *    isAffine restriction, so linear Kelvin/Rankine points still pass the unit-level check.
 * 4. 整数物理量的换算、加减与比较全部走精确有理数，绝不经浮点中转或截断。
 * 5. 差值物理量的标准单位换算使用差值标准单位，不会因 SI 标准温度点是开尔文而失败。
 */
package fuookami.ospf.kotlin.quantities

import kotlin.test.*
import org.junit.jupiter.api.Test
import fuookami.ospf.kotlin.math.Scale
import fuookami.ospf.kotlin.math.algebra.number.*
import fuookami.ospf.kotlin.math.symbol.Symbol
import fuookami.ospf.kotlin.math.symbol.monomial.LinearMonomial
import fuookami.ospf.kotlin.math.symbol.polynomial.LinearPolynomial
import fuookami.ospf.kotlin.math.symbol.to
import fuookami.ospf.kotlin.quantities.dimension.Temperature
import fuookami.ospf.kotlin.quantities.quantity.*
import fuookami.ospf.kotlin.quantities.unit.*

private fun Flt64.assertClose(expected: Flt64, epsilon: Double = 1e-10) {
    assertTrue(
        (this - expected).abs().toDouble() < epsilon,
        "Expected $expected but was $this (diff=${(this - expected).abs().toDouble()})"
    )
}

private fun FltX.assertClose(expected: FltX, epsilon: Double = 1e-12) {
    assertTrue(
        (this - expected).abs().toDouble() < epsilon,
        "Expected $expected but was $this (diff=${(this - expected).abs().toDouble()})"
    )
}

class TemperaturePointRoleTest {

    // ========================================================================
    // 单位角色 / Unit roles
    // ========================================================================

    @Test
    fun kelvinAndRankineArePointsWithLinearConversion() {
        assertTrue(Kelvin.isPoint)
        assertTrue(Rankine.isPoint)
        assertFalse(Kelvin.isAffine)
        assertFalse(Rankine.isAffine)
    }

    @Test
    fun affineScalesArePoints() {
        assertTrue(Celsius.isPoint)
        assertTrue(Fahrenheit.isPoint)
        assertTrue(Celsius.isAffine)
        assertTrue(Fahrenheit.isAffine)
    }

    @Test
    fun differenceUnitsAreSeparateNonPointLinearUnits() {
        assertFalse(DeltaKelvin.isPoint)
        assertFalse(DeltaRankine.isPoint)
        assertFalse(DeltaCelsius.isPoint)
        assertFalse(DeltaFahrenheit.isPoint)
        for (unit in listOf(DeltaKelvin, DeltaRankine, DeltaCelsius, DeltaFahrenheit)) {
            assertFalse(unit.isAffine)
            assertEquals(Temperature, unit.quantity)
        }
        // 温差单位与温度点不是同一对象 / Difference units are not the same objects as points
        assertNotSame(Kelvin, DeltaKelvin)
        assertNotSame(Rankine, DeltaRankine)
        assertFalse(Kelvin == DeltaKelvin)
        assertFalse(Rankine == DeltaRankine)
    }

    @Test
    fun differenceSymbolsAndScalesFollowTheirSources() {
        assertEquals("delta(K)", DeltaKelvin.symbol)
        assertEquals("delta(°R)", DeltaRankine.symbol)
        assertEquals("delta(°C)", DeltaCelsius.symbol)
        assertEquals("delta(°F)", DeltaFahrenheit.symbol)
        assertEquals("kelvin difference", DeltaKelvin.name)
        assertEquals("rankine difference", DeltaRankine.name)

        assertEquals(Scale(), DeltaKelvin.scale)
        assertEquals(Scale(RtnX(5, 9)), DeltaRankine.scale)
        assertEquals(Scale(), DeltaCelsius.scale)
        assertEquals(Scale(RtnX(5, 9)), DeltaFahrenheit.scale)
    }

    @Test
    fun unitHelpersRejectRoleMixing() {
        // 点与温差之间既不转换也不可比较 / Points and differences neither convert nor compare
        assertFalse(Kelvin.canConvertTo(DeltaKelvin))
        assertFalse(DeltaKelvin.canConvertTo(Kelvin))
        assertFalse(Celsius.canConvertTo(DeltaCelsius))
        assertNull(Kelvin.to(DeltaKelvin))
        assertNull(DeltaKelvin.to(Kelvin))
        assertNull(Celsius.convertValue(FltX(0.0), DeltaCelsius))
        assertNull(DeltaCelsius.convertValue(FltX(0.0), Celsius))

        // 同类之间仍可换算 / Same-role units still convert
        assertTrue(Kelvin.canConvertTo(Rankine))
        assertNotNull(Kelvin.to(Rankine))
        assertTrue(DeltaKelvin.canConvertTo(DeltaRankine))
        assertNotNull(DeltaKelvin.to(DeltaRankine))
        assertNotNull(DeltaCelsius.to(DeltaFahrenheit))
    }

    @Test
    fun unitScalingAndPowerPreservePointRole() {
        assertTrue((Kelvin * Scale.kilo).isPoint)
        assertTrue((Kelvin / Scale.kilo).isPoint)
        assertTrue((Kelvin * 2).isPoint)
        assertTrue((Kelvin / 2).isPoint)
        assertTrue((Kelvin * FltX(2.0)).isPoint)
        assertTrue((Kelvin / FltX(2.0)).isPoint)
        assertTrue((Kelvin * RtnX(2, 1)).isPoint)
        assertTrue((Kelvin / RtnX(2, 1)).isPoint)
        assertTrue((Kelvin * 2.0).isPoint)
        assertTrue((Kelvin / 2.0).isPoint)
        // 一次幂保持原单位，避免角色丢失 / The first power keeps the original unit so the role is not lost
        assertSame(Kelvin, Kelvin.pow(1))
        // 零次幂仍然是无量纲中性单位 / The zero power is still the neutral dimensionless unit
        assertSame(NoneUnit, Kelvin.pow(0))
    }

    // ========================================================================
    // 单位转换 / Unit conversion
    // ========================================================================

    @Test
    fun pointsConvertToOtherPoints() {
        val celsiusZero = Flt64(0.0) * Celsius
        val kelvinValue = assertNotNull(celsiusZero.to(Kelvin))
        kelvinValue.value.assertClose(Flt64(273.15))
        assertEquals(Kelvin, kelvinValue.unit)

        val zeroKelvin = Flt64(273.15) * Kelvin
        val rankine = assertNotNull(zeroKelvin.to(Rankine))
        rankine.value.assertClose(Flt64(491.67), 1e-8)

        val fahrenheit = assertNotNull(kelvinValue.to(Fahrenheit))
        fahrenheit.value.assertClose(Flt64(32.0))
    }

    @Test
    fun differencesConvertToOtherDifferences() {
        val tenDeltaCelsius = Flt64(10.0) * DeltaCelsius
        val deltaFahrenheit = assertNotNull(tenDeltaCelsius.to(DeltaFahrenheit))
        deltaFahrenheit.value.assertClose(Flt64(18.0))
        assertEquals(DeltaFahrenheit, deltaFahrenheit.unit)

        val nineDeltaFahrenheit = Flt64(9.0) * DeltaFahrenheit
        val deltaKelvin = assertNotNull(nineDeltaFahrenheit.to(DeltaKelvin))
        deltaKelvin.value.assertClose(Flt64(5.0))
        assertEquals(DeltaKelvin, deltaKelvin.unit)
    }

    @Test
    fun pointsAndDifferencesNeverConvertToEachOther() {
        val celsius = Flt64(0.0) * Celsius
        assertNull(celsius.to(DeltaCelsius))
        assertNull(celsius.to(DeltaKelvin))
        assertNull(celsius.convertTo(DeltaCelsius))

        val delta = Flt64(10.0) * DeltaCelsius
        assertNull(delta.to(Celsius))
        assertNull(delta.to(Kelvin))
        assertNull(delta.convertTo(Celsius))
    }

    // ========================================================================
    // 比较 / Comparison
    // ========================================================================

    @Test
    fun pointsCompareAcrossScales() {
        val zeroC = Flt64(0.0) * Celsius
        val zeroF = Flt64(32.0) * Fahrenheit
        val kelvin273 = Flt64(273.15) * Kelvin

        assertTrue(zeroC eq zeroF)
        assertTrue(zeroC eq kelvin273)
        assertTrue(kelvin273 eq zeroF)
        assertEquals(true, zeroC leq kelvin273)
        assertEquals(false, zeroC ls kelvin273)
        assertEquals(true, kelvin273 geq zeroF)
    }

    @Test
    fun differencesCompareAcrossScales() {
        val oneDeltaCelsius = Flt64(1.0) * DeltaCelsius
        val oneDeltaFahrenheit = Flt64(1.0) * DeltaFahrenheit

        // 1 delta(°F) = 5/9 delta(°C)，因此严格小于 1 delta(°C)
        // 1 delta(°F) = 5/9 delta(°C), so it is strictly less than 1 delta(°C)
        assertEquals(true, oneDeltaFahrenheit ls oneDeltaCelsius)
        assertFalse(oneDeltaFahrenheit eq oneDeltaCelsius)
        assertEquals(true, oneDeltaCelsius gr oneDeltaFahrenheit)
    }

    @Test
    fun pointsAndDifferencesNeverCompareToEachOther() {
        val celsius = Flt64(0.0) * Celsius
        val deltaCelsius = Flt64(0.0) * DeltaCelsius
        val kelvin = Flt64(273.15) * Kelvin
        val deltaKelvin = Flt64(0.0) * DeltaKelvin

        assertFalse(celsius eq deltaCelsius)
        assertTrue(celsius neq deltaCelsius)
        assertNull(celsius partialOrd deltaCelsius)
        assertNull(celsius.ls(deltaCelsius))
        assertNull(celsius.leq(deltaCelsius))
        assertNull(celsius.gr(deltaCelsius))
        assertNull(celsius.geq(deltaCelsius))

        assertFalse(kelvin eq deltaKelvin)
        assertNull(kelvin partialOrd deltaKelvin)
        assertNull(min(kelvin, deltaKelvin))
        assertNull(max(kelvin, deltaKelvin))
    }

    // ========================================================================
    // 加减 / Addition and subtraction
    // ========================================================================

    @Test
    fun pointMinusPointYieldsLeftDifferenceUnit() {
        val thirty = Flt64(30.0) * Celsius
        val ten = Flt64(10.0) * Celsius
        val difference = assertNotNull(thirty - ten)
        difference.value.assertClose(Flt64(20.0))
        assertEquals(DeltaCelsius, difference.unit)
        assertFalse(difference.unit.isPoint)

        // 跨温标点相减同样得到左操作数的温差单位 / Cross-scale point subtraction still yields the left difference unit
        val hundredC = Flt64(100.0) * Celsius
        val freezingF = Flt64(32.0) * Fahrenheit
        val span = assertNotNull(hundredC - freezingF)
        span.value.assertClose(Flt64(100.0))
        assertEquals(DeltaCelsius, span.unit)

        // 开尔文点相减得到 delta(K) / Subtracting Kelvin points yields delta(K)
        val k350 = Flt64(350.0) * Kelvin
        val k300 = Flt64(300.0) * Kelvin
        val kSpan = assertNotNull(k350 - k300)
        kSpan.value.assertClose(Flt64(50.0))
        assertEquals(DeltaKelvin, kSpan.unit)
        assertFalse(kSpan.unit.isPoint)
    }

    @Test
    fun pointPlusOrMinusDifferenceStaysPoint() {
        val thirtyC = Flt64(30.0) * Celsius
        val tenDeltaC = Flt64(10.0) * DeltaCelsius
        val fortyC = assertNotNull(thirtyC + tenDeltaC)
        fortyC.value.assertClose(Flt64(40.0))
        assertEquals(Celsius, fortyC.unit)

        val twentyC = assertNotNull(thirtyC - tenDeltaC)
        twentyC.value.assertClose(Flt64(20.0))
        assertEquals(Celsius, twentyC.unit)

        // 温差 + 点得到点 / difference + point yields a point
        val reversed = assertNotNull(tenDeltaC + thirtyC)
        reversed.value.assertClose(Flt64(40.0))
        assertEquals(Celsius, reversed.unit)

        // 跨温标的温差可以加到点上 / A difference in another scale still adds to the point
        val eighteenDeltaF = Flt64(18.0) * DeltaFahrenheit
        val fortyFromFahrenheit = assertNotNull(thirtyC + eighteenDeltaF)
        fortyFromFahrenheit.value.assertClose(Flt64(40.0), 1e-8)
        assertEquals(Celsius, fortyFromFahrenheit.unit)
    }

    @Test
    fun invalidPointArithmeticFails() {
        val tenC = Flt64(10.0) * Celsius
        val twentyC = Flt64(20.0) * Celsius
        assertNull(tenC + twentyC)
        assertTrue(tenC.plusSafe(twentyC).failed)

        val tenDeltaC = Flt64(10.0) * DeltaCelsius
        assertNull(tenDeltaC - tenC)
        assertTrue(tenDeltaC.minusSafe(tenC).failed)

        val kelvin = Flt64(300.0) * Kelvin
        val celsius = Flt64(30.0) * Celsius
        // 两个不同温标的点相加同样失败 / Adding two points of different scales also fails
        assertNull(kelvin + celsius)
    }

    @Test
    fun pointsAndDifferencesFollowSameRulesForFltX() {
        val thirtyX = FltX(30.0) * Celsius
        val tenX = FltX(10.0) * Celsius
        val differenceX = assertNotNull(thirtyX - tenX)
        differenceX.value.assertClose(FltX(20.0))
        assertEquals(DeltaCelsius, differenceX.unit)

        val tenDeltaX = FltX(10.0) * DeltaCelsius
        val fortyX = assertNotNull(thirtyX + tenDeltaX)
        fortyX.value.assertClose(FltX(40.0))
        assertEquals(Celsius, fortyX.unit)

        assertNull(thirtyX + tenX)
        assertNull(tenDeltaX - thirtyX)
        assertNull(thirtyX.to(DeltaCelsius))
        assertNull(tenDeltaX.to(Celsius))
        assertNull(thirtyX partialOrd tenDeltaX)
    }

    // ========================================================================
    // 乘除、标量与负号 / Multiplication, division, scalars and negation
    // ========================================================================

    @Test
    fun affinePointsStillRejectScalarAndQuantityMultiplication() {
        // 乘除、标量缩放与负号保持既有 isAffine 边界，与 C# 库一致；温度点语义只收紧 To、比较与加减。
        // Multiplication, division, scalar scaling and negation keep the existing isAffine boundary to stay aligned
        // with the C# library; point semantics only tighten To, comparison and addition/subtraction.
        val celsius = Flt64(30.0) * Celsius
        assertNull(celsius * Flt64(2.0))
        assertTrue(celsius.timesSafe(Flt64(2.0)).failed)
        assertNull(celsius / Flt64(2.0))
        assertTrue(celsius.divSafe(Flt64(2.0)).failed)
        assertNull(celsius * celsius)
        assertNull(-celsius)
        assertTrue(celsius.unaryMinusSafe().failed)
    }

    @Test
    fun differencesAllowScalarScalingAndNegation() {
        val tenDeltaC = Flt64(10.0) * DeltaCelsius
        val doubled = assertNotNull(tenDeltaC * Flt64(2.0))
        doubled.value.assertClose(Flt64(20.0))
        assertEquals(DeltaCelsius, doubled.unit)

        val halved = assertNotNull(tenDeltaC / Flt64(2.0))
        halved.value.assertClose(Flt64(5.0))

        val negated = assertNotNull(-tenDeltaC)
        negated.value.assertClose(Flt64(-10.0))
        assertEquals(DeltaCelsius, negated.unit)

        // 温差之间可以相除 / Differences may divide each other
        val twentyDeltaC = Flt64(20.0) * DeltaCelsius
        assertNotNull(twentyDeltaC / tenDeltaC)
    }

    // ========================================================================
    // 整数精确换算 / Exact integer conversion
    // ========================================================================

    @Test
    fun integerPointConversionIsExactOrFails() {
        // 273 K 是整数，但 273 K = -0.15 °C 非整数，因此摄氏点换算必须失败而不是截断。
        // 273 K is integral, but 273 K = -0.15 °C is not, so the Celsius point conversion must fail instead of truncating.
        val kelvin273 = Int64(273L) * Kelvin
        assertNull(kelvin273.to(Celsius))
        assertEquals(Int64(273L), assertNotNull(kelvin273.to(Kelvin)).value)

        // 27315 K = 27041.85 °C 仍非整数；偏移量 5463/20 使整数开尔文点永远得不到整数摄氏点。
        // 27315 K = 27041.85 °C is still not integral: the 5463/20 offset makes an integral Kelvin point never
        // produce an integral Celsius point.
        assertNull((Int64(27315L) * Kelvin).to(Celsius))

        // 0 °C <-> 32 °F 都是整数点，依赖 exactOffset 保证精确 / 0 °C <-> 32 °F are both integral points and rely on exactOffset
        val celsiusZero = Int64(0L) * Celsius
        val fahrenheitPoint = assertNotNull(celsiusZero.to(Fahrenheit))
        assertEquals(Int64(32L), fahrenheitPoint.value)
        assertEquals(Int64(0L), assertNotNull(fahrenheitPoint.to(Celsius)).value)

        // 100 °C <-> 212 °F 同样精确 / 100 °C <-> 212 °F is exact as well
        val celsius100 = Int64(100L) * Celsius
        assertEquals(Int64(212L), assertNotNull(celsius100.to(Fahrenheit)).value)
        assertEquals(Int64(100L), assertNotNull((Int64(212L) * Fahrenheit).to(Celsius)).value)
    }

    @Test
    fun integerPointDifferenceSubtractionIsExact() {
        val thirty = Int64(30L) * Celsius
        val ten = Int64(10L) * Celsius
        val difference = assertNotNull(thirty - ten)
        assertEquals(Int64(20L), difference.value)
        assertEquals(DeltaCelsius, difference.unit)

        // 跨温标点相减：30 °C - 32 °F 是两个温度点之差，换算到 delta(°C) 后为 30 delta(°C)，结果必须是精确整数。
        // Cross-scale subtraction: 30 °C - 32 °F is the interval between two points, which is 30 delta(°C) in Celsius
        // units, and the result must be an exact integer.
        val thirtyC = Int64(30L) * Celsius
        val freezingF = Int64(32L) * Fahrenheit
        assertEquals(Int64(30L), assertNotNull(thirtyC - freezingF).value)

        // 点 + 点失败 / point + point fails
        assertNull(thirtyC + ten)

        // 点 + 温差保持点 / point + difference stays a point
        val tenDeltaC = Int64(10L) * DeltaCelsius
        val fortyC = assertNotNull(thirtyC + tenDeltaC)
        assertEquals(Int64(40L), fortyC.value)
        assertEquals(Celsius, fortyC.unit)
    }

    @Test
    fun integerConversionUsesExactRationalsWithoutTruncation() {
        val hundredCm: Quantity<Int64> = Int64(100L) * Centimeter
        val inMeter = assertNotNull(hundredCm.to(Meter))
        assertEquals(Int64.one, inMeter.value)

        // 1 cm -> m 的非整数结果仍然失败，绝不截断成 0 / 1 cm -> m stays a failure and never truncates to 0
        assertNull((Int64.one * Centimeter).to(Meter))

        // IntX 无界，非整数结果同样失败 / IntX is unbounded but non-integral results still fail
        assertNull((IntX(1L) * Centimeter).to(Meter))
        assertEquals(IntX(1L), assertNotNull((IntX(100L) * Centimeter).to(Meter)).value)

        // UInt64 下溢必须返回 null 而不是回绕 / UInt64 underflow must return null instead of wrapping
        val smallU = UInt64(1UL) * Meter
        assertNull(smallU.minus(UInt64(10UL) * Meter))
    }

    @Test
    fun integerDifferenceComparisonIsExactWithoutConversion() {
        val oneDeltaF = Int64(1L) * DeltaFahrenheit
        val oneDeltaC = Int64(1L) * DeltaCelsius

        // 1 delta(°F) = 5/9 delta(°C)：比较走精确归一化，而不是先 to(unit)（后者会因非整数转换失败）
        // 1 delta(°F) = 5/9 delta(°C): comparison uses exact normalization instead of to(unit), which would fail
        assertEquals(true, oneDeltaF ls oneDeltaC)
        assertFalse(oneDeltaF eq oneDeltaC)
        assertNull(oneDeltaF.to(DeltaCelsius))
    }

    // ========================================================================
    // 标准单位换算 / Standard unit conversion
    // ========================================================================

    @Test
    fun differenceStandardUnitUsesDifferenceUnit() {
        // SI 的温度标准单位是开尔文点；差值必须换到 delta(K) 而不是失败。
        // The SI temperature standard is the Kelvin point, so a difference must convert to delta(K) rather than fail.
        val tenDeltaC = Flt64(10.0) * DeltaCelsius
        val standard = assertNotNull(tenDeltaC.toStandardUnit(SI))
        standard.value.assertClose(Flt64(10.0))
        assertEquals(DeltaKelvin, standard.unit)
        assertFalse(standard.unit.isPoint)

        val tenDeltaF = Flt64(10.0) * DeltaFahrenheit
        val standardF = assertNotNull(tenDeltaF.toStandardUnit(SI))
        standardF.value.assertClose(Flt64(5.5555555555555556))
        assertEquals(DeltaKelvin, standardF.unit)

        // 温度点仍然换到开尔文点 / Temperature points still convert to the Kelvin point
        val celsiusZero = Flt64(0.0) * Celsius
        val standardPoint = assertNotNull(celsiusZero.toStandardUnit(SI))
        standardPoint.value.assertClose(Flt64(273.15))
        assertEquals(Kelvin, standardPoint.unit)
        assertTrue(standardPoint.unit.isPoint)

        // 普通线性单位不受影响 / Ordinary linear units are unaffected
        val distance = Flt64(1000.0) * Meter
        assertEquals(Meter, assertNotNull(distance.toStandardUnit(SI)).unit)
    }

    @Test
    fun differenceStandardUnitIsExactForIntegers() {
        // 1 mK 温差 = 10^-3 K，1000 mK 恰好是精确的 1 K 温差 / 1 mK difference is 10^-3 K, so 1000 mK is exactly 1 K
        val thousandDeltaMilliKelvin = Int64(1000L) * (DeltaKelvin * Scale.milli)
        val standard = assertNotNull(thousandDeltaMilliKelvin.toStandardUnit(SI))
        assertEquals(Int64(1L), standard.value)
        assertEquals(DeltaKelvin, standard.unit)
    }

    // ========================================================================
    // 其它调用方 / Other call sites
    // ========================================================================

    @Test
    fun symbolPolynomialQuantitiesRejectPointUnits() {
        val x = object : Symbol {
            override val name = "x"
            override val displayName = "x"
        }
        val polynomial = LinearPolynomial(
            monomials = listOf(LinearMonomial(FltX(1.0), x)),
            constant = FltX.zero
        )

        val celsiusPoint: Quantity<LinearPolynomial<FltX>> = Quantity(polynomial, Celsius)
        assertNull(celsiusPoint.to(DeltaCelsius))
        assertEquals(Celsius, assertNotNull(celsiusPoint.to(Celsius)).unit)

        val deltaQuantity: Quantity<LinearPolynomial<FltX>> = Quantity(polynomial, DeltaCelsius)
        assertNotNull(deltaQuantity.to(DeltaFahrenheit))
        assertNull(deltaQuantity.to(Celsius))
    }
}
