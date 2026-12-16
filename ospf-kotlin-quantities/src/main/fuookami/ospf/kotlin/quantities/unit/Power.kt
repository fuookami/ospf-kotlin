/**
 * 功率单位 / Power units
 *
 * 用于测量能量转换速率的单位。 / Units for measuring the rate of energy conversion.
 *
 * 单位常量来源 / Unit constant sources:
 * - Watt: SI导出单位，定义为焦耳每秒 / SI derived unit, defined as joule per second
 * - Horsepower: 1 hp = 745.69987158 W（机械马力）/ 1 hp = 745.69987158 W (mechanical horsepower)
 * - MetricHorsepower: 1 ps = 735.49875 W（公制马力）/ 1 ps = 735.49875 W (metric horsepower)
 * - UKHorsepower: 与 Horsepower 同值同名的公开入口 / A public entry equal to Horsepower
*/
package fuookami.ospf.kotlin.quantities.unit

import fuookami.ospf.kotlin.math.Scale
import fuookami.ospf.kotlin.quantities.dimension.Power

/**
 * 瓦特 / Watt
 *
 * 功率的SI导出单位，定义为每秒转换一焦耳能量。 / The SI derived unit of power, defined as one joule of energy converted per second.
 *
 * 符号 / Symbol: W
 * 换算关系 / Conversion: 1 W = 1 J/s = 1 N·m/s = 1 kg·m²/s³
*/
object Watt : DerivedPhysicalUnit(Newton * MeterPerSecond) {

    /** 单位名称：watt / Unit name: watt */
    override val name = "watt"

    /** 单位符号：W / Unit symbol: W */
    override val symbol = "W"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 千瓦 / Kilowatt
 *
 * 一千瓦。 / One thousand watts.
 *
 * 符号 / Symbol: kW
 * 换算关系 / Conversion: 1 kW = 10³ W = 1000 W
*/
object Kilowatt : DerivedPhysicalUnit(Watt * Scale.kilo, Watt.affiliations + UnitAffiliations.MTS) {

    /** 单位名称：kilowatt / Unit name: kilowatt */
    override val name = "kilowatt"

    /** 单位符号：kW / Unit symbol: kW */
    override val symbol = "kW"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 兆瓦 / Megawatt
 *
 * 一百万瓦。 / One million watts.
 *
 * 符号 / Symbol: MW
 * 换算关系 / Conversion: 1 MW = 10⁶ W = 1000000 W
*/
object Megawatt : DerivedPhysicalUnit(Watt * Scale.mega) {

    /** 单位名称：megawatt / Unit name: megawatt */
    override val name = "megawatt"

    /** 单位符号：MW / Unit symbol: MW */
    override val symbol = "MW"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 毫瓦 / Milliwatt
 *
 * 千分之一瓦。 / One thousandth of a watt.
 *
 * 符号 / Symbol: mW
 * 换算关系 / Conversion: 1 mW = 10⁻³ W = 0.001 W
*/
object Milliwatt : DerivedPhysicalUnit(Watt * Scale.milli) {

    /** 单位名称：milliwatt / Unit name: milliwatt */
    override val name = "milliwatt"

    /** 单位符号：mW / Unit symbol: mW */
    override val symbol = "mW"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 焦耳每秒 / Joule per second
 *
 * 等价于瓦特。 / Equivalent to watt.
 *
 * 符号 / Symbol: J/s
 * 换算关系 / Conversion: 1 J/s = 1 W
*/
object JoulePerSecond : DerivedPhysicalUnit(Watt) {

    /** 单位名称：Joule per second / Unit name: Joule per second */
    override val name = "Joule per second"

    /** 单位符号：J/s / Unit symbol: J/s */
    override val symbol = "J/s"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 牛顿米每秒 / Newton meter per second
 *
 * 等价于瓦特。 / Equivalent to watt.
 *
 * 符号 / Symbol: Nm/s
 * 换算关系 / Conversion: 1 Nm/s = 1 W
*/
object NewtonMeterPerSecond : DerivedPhysicalUnit(Watt) {

    /** 单位名称：Newton meter per second / Unit name: Newton meter per second */
    override val name = "Newton meter per second"

    /** 单位符号：Nm/s / Unit symbol: Nm/s */
    override val symbol = "Nm/s"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 机械马力 / Mechanical horsepower
 *
 * 英美通用的马力，1 hp = 550 ft·lbf/s = 745.69987158 W。 / The mechanical horsepower used in the UK and the US,
 * 1 hp = 550 ft·lbf/s = 745.69987158 W.
 *
 * 符号 / Symbol: hp
 * 换算关系 / Conversion: 1 hp = 745.69987158 W
*/
object Horsepower : DerivedPhysicalUnit(
    unit = Watt * 745.69987158,
    affiliations = setOf(UnitAffiliations.Imperial, UnitAffiliations.FPS),
    applicableDomains = setOf(UnitDomains.MechanicalEngineering)
) {

    /** 单位名称：horsepower / Unit name: horsepower */
    override val name = "horsepower"

    /** 单位符号：hp / Unit symbol: hp */
    override val symbol = "hp"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 公制马力 / Metric horsepower
 *
 * 欧洲常用的马力，1 ps = 735.49875 W。 / The metric horsepower used in Europe, 1 ps = 735.49875 W.
 *
 * 符号 / Symbol: PS
 * 换算关系 / Conversion: 1 PS = 735.49875 W
*/
object MetricHorsepower : DerivedPhysicalUnit(
    unit = Watt * 735.49875,
    affiliations = setOf(UnitAffiliations.Metric, UnitAffiliations.Traditional),
    applicableDomains = setOf(UnitDomains.MechanicalEngineering)
) {

    /** 单位名称：metric horsepower / Unit name: metric horsepower */
    override val name = "metric horsepower"

    /** 单位符号：PS / Unit symbol: PS */
    override val symbol = "PS"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}

/**
 * 英制马力 / UK Horsepower
 *
 * 与 [Horsepower] 同值同名的公开入口，定义直接委托给 [Horsepower]，
 * 保留 object 形式以免既有类型用法失效，也避免再写一遍那个常数。
 * A public entry equal to [Horsepower] that delegates its definition to it; staying an object keeps existing
 * type usages working and avoids writing that constant a second time.
 *
 * 符号 / Symbol: hp
 * 换算关系 / Conversion: 1 hp = 745.69987158 W
*/
object UKHorsepower : DerivedPhysicalUnit(Horsepower) {
    /** 单位名称：horsepower / Unit name: horsepower */
    override val name = "horsepower"

    /** 单位符号：hp / Unit symbol: hp */
    override val symbol = "hp"

    /** 对应物理量：功率 / Corresponding quantity: Power */
    override val quantity = Power
}
