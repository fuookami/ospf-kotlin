/**
 * 温度单位 / Temperature units
 *
 * 提供温度量纲的单位定义，包括开尔文、摄氏度、华氏度、兰氏度等。 / Provides unit definitions for temperature dimension, including kelvin, celsius, fahrenheit, rankine, etc.
 *
 * 来源：SI 基本单位及常用温度单位定义 / Source: SI base unit and common temperature unit definitions
 * - Kelvin: SI base unit for thermodynamic temperature
 * - Celsius: °C = K - 273.15 (仿射单位 / Affine unit)
 * - Fahrenheit: °F = °C × 9/5 + 32 (仿射单位 / Affine unit)
 * - Rankine: °R = K × 9/5 (线性单位 / Linear unit)
*/
package fuookami.ospf.kotlin.quantities.unit

import fuookami.ospf.kotlin.math.algebra.number.*
import fuookami.ospf.kotlin.math.Scale
import fuookami.ospf.kotlin.quantities.dimension.Temperature

private val fahrenheitLinearScaleValue = FltX(5L) / FltX(9L)
private val fahrenheitLinearScale = Scale(RtnX(5, 9))
private val fahrenheitAffineOffset = FltX(273.15) - FltX(32L) * fahrenheitLinearScaleValue

/**
 * 开尔文（SI 基本单位） / Kelvin (SI base unit)
 *
 * 名称：开尔文 / Name: kelvin
 *
 * 符号：K / Symbol: K
 *
 * 定义：热力学温度的基本单位，水的三相点热力学温度的 1/273.16 / Definition: Base unit of thermodynamic temperature, 1/273.16 of the thermodynamic temperature
 * of the triple point of water
 *
 * 温度点/温差：开尔文是线性换算（比例 1、无偏移），但表示温度**点**，`isPoint = true`；
 * 温差请使用 [DeltaKelvin]（同一比例、`isPoint = false` 的独立单位）。
 * Point role: kelvin converts linearly (scale 1, no offset) but denotes an absolute temperature **point**,
 * so `isPoint = true`; use [DeltaKelvin] (same scale, `isPoint = false`, a separate unit) for temperature differences.
 *
 * 来源：SI 七个基本单位之一 / Source: One of the seven SI base units
*/
object Kelvin : PhysicalUnit() {
    override val name: String = "kelvin"
    override val symbol: String = "K"

    override val quantity = Temperature
    override val affiliations = setOf(UnitAffiliations.Metric, UnitAffiliations.SI)
    override val conversionRule = UnitConversionRule.Linear(Scale())
    override val isPoint: Boolean = true
}

/**
 * 摄氏度（仿射单位） / Celsius (Affine unit)
 *
 * 名称：摄氏度 / Name: celsius
 *
 * 符号：°C / Symbol: °C
 *
 * 定义：t/°C = T/K - 273.15
 * Definition: t/°C = T/K - 273.15
 *
 * 转换规则：仿射转换，offset = 273.15 / Conversion rule: Affine conversion, offset = 273.15
 *
 * 精确偏移量 5463/20（= 273.15）供整数物理量换算使用，保证 °C 与 °F 之间的整数结果精确。
 * The exact offset 5463/20 (= 273.15) serves integer quantity conversion so integer results across °C and °F stay exact.
 *
 * 来源：常用温度单位，基于水的冰点（0°C）和沸点（100°C） / Source: Common temperature unit, based on water's freezing point (0°C) and boiling point (100°C)
*/
object Celsius : PhysicalUnit() {
    override val name: String = "celsius"
    override val symbol: String = "°C"

    override val quantity = Temperature
    override val affiliations = setOf(UnitAffiliations.Metric, UnitAffiliations.SI)
    override val conversionRule = UnitConversionRule.Affine(
        scale = Scale(),
        offset = FltX(273.15),
        exactOffset = RtnX(5463, 20)
    )
}

/**
 * 华氏度（仿射单位） / Fahrenheit (Affine unit)
 *
 * 名称：华氏度 / Name: fahrenheit
 *
 * 符号：°F / Symbol: °F
 *
 * 定义：t/°F = t/°C × 9/5 + 32
 * Definition: t/°F = t/°C × 9/5 + 32
 *
 * 转换规则：仿射转换，scale = 5/9（相对于 K），offset = 255.372222...
 * (标准单位值 = °F × 5/9 + 255.372222...，即 °F × 5/9 + (273.15 - 32 × 5/9)) / Conversion rule: Affine conversion, scale = 5/9 (relative to K), offset = 255.372222...
 * (standard = °F × 5/9 + 255.372222..., i.e., °F × 5/9 + (273.15 - 32 × 5/9))
 *
 * 精确偏移量 45967/180（= 273.15 − 32 × 5/9）供整数物理量换算使用。
 * The exact offset 45967/180 (= 273.15 - 32 × 5/9) serves integer quantity conversion.
 *
 * 来源：常用温度单位，主要使用于美国 / Source: Common temperature unit, primarily used in the United States
*/
object Fahrenheit : PhysicalUnit() {
    override val name: String = "fahrenheit"
    override val symbol: String = "°F"

    override val quantity = Temperature
    override val affiliations = setOf(UnitAffiliations.Imperial, UnitAffiliations.USCustomary)
    override val conversionRule = UnitConversionRule.Affine(
        scale = fahrenheitLinearScale,
        offset = fahrenheitAffineOffset,
        exactOffset = RtnX(45967, 180)
    )
}

/**
 * 兰氏度（线性单位） / Rankine (Linear unit)
 *
 * 名称：兰氏度 / Name: rankine
 *
 * 符号：°R / Symbol: °R
 *
 * 定义：T/°R = T/K × 9/5
 * Definition: T/°R = T/K × 9/5
 *
 * 转换规则：线性转换，scale = 5/9（相对于 K） / Conversion rule: Linear conversion, scale = 5/9 (relative to K)
 *
 * 温度点/温差：兰氏度是线性换算的绝对温标**点**，`isPoint = true`；
 * 温差请使用 [DeltaRankine]（同一比例、`isPoint = false` 的独立单位）。
 * Point role: rankine is a linearly converted absolute-scale **point**, `isPoint = true`;
 * use [DeltaRankine] (same scale, `isPoint = false`, a separate unit) for temperature differences.
 *
 * 来源：热力学温度单位，华氏温标的绝对温标 / Source: Thermodynamic temperature unit, absolute scale of Fahrenheit
*/
object Rankine : PhysicalUnit() {
    override val name: String = "rankine"
    override val symbol: String = "°R"

    override val quantity = Temperature
    override val affiliations = setOf(UnitAffiliations.Imperial, UnitAffiliations.USCustomary)
    override val conversionRule = UnitConversionRule.Linear(
        scale = fahrenheitLinearScale
    )
    override val isPoint: Boolean = true
}

/**
 * 开尔文温差 / Kelvin temperature difference
 *
 * [Kelvin] 是温度点，因此 [linearDifferenceUnit] 会去掉点的角色，产生**独立**的线性温差单位：
 * 名称 `kelvin difference`、符号 `delta(K)`，比例仍为 1，`isPoint = false`。
 * [Kelvin] denotes a temperature point, so [linearDifferenceUnit] drops the point role and yields a **separate**
 * linear difference unit: name `kelvin difference`, symbol `delta(K)`, scale 1 and `isPoint = false`.
 *
 * 温度点与温差禁止互转、互比较，必须显式选用其一。 / Temperature points and differences never convert or compare to each other.
*/
val DeltaKelvin: PhysicalUnit = Kelvin.linearDifferenceUnit()

/**
 * 摄氏度温差 / Celsius temperature difference
 *
 * 名称：摄氏度温差 / Name: celsius difference
 *
 * 符号：delta(°C) / Symbol: delta(°C)
 *
 * 定义：摄氏度的线性差值单位；1 delta(°C) = 1 K，用于表达温差。
 * Definition: Linear difference unit of Celsius; 1 delta(°C) = 1 K, used to express temperature differences.
 *
 * 来源：由 [linearDifferenceUnit] 从 [Celsius] 导出 / Source: Derived from [Celsius] via [linearDifferenceUnit]
*/
val DeltaCelsius: PhysicalUnit = Celsius.linearDifferenceUnit()

/**
 * 华氏度温差 / Fahrenheit temperature difference
 *
 * 名称：华氏度温差 / Name: fahrenheit difference
 *
 * 符号：delta(°F) / Symbol: delta(°F)
 *
 * 定义：华氏度的线性差值单位；1 delta(°F) = 5/9 K，用于表达温差。
 * Definition: Linear difference unit of Fahrenheit; 1 delta(°F) = 5/9 K, used to express temperature differences.
 *
 * 来源：由 [linearDifferenceUnit] 从 [Fahrenheit] 导出 / Source: Derived from [Fahrenheit] via [linearDifferenceUnit]
*/
val DeltaFahrenheit: PhysicalUnit = Fahrenheit.linearDifferenceUnit()

/**
 * 兰氏度温差 / Rankine temperature difference
 *
 * [Rankine] 是温度点，因此 [linearDifferenceUnit] 会去掉点的角色，产生**独立**的线性温差单位：
 * 名称 `rankine difference`、符号 `delta(°R)`，比例仍为 5/9，`isPoint = false`。
 * [Rankine] denotes a temperature point, so [linearDifferenceUnit] drops the point role and yields a **separate**
 * linear difference unit: name `rankine difference`, symbol `delta(°R)`, scale 5/9 and `isPoint = false`.
 *
 * 温度点与温差禁止互转、互比较，必须显式选用其一。 / Temperature points and differences never convert or compare to each other.
*/
val DeltaRankine: PhysicalUnit = Rankine.linearDifferenceUnit()
