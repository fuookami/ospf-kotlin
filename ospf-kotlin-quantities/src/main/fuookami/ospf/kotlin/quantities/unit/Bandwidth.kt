/**
 * 带宽单位 / Bandwidth units
 *
 * 提供带宽度纲的单位定义，包括比特每秒、千比特每秒、兆比特每秒等。 / Provides unit definitions for bandwidth dimension, including bit per second, kilobit per second, megabit per second, etc.
*/
package fuookami.ospf.kotlin.quantities.unit

import fuookami.ospf.kotlin.quantities.dimension.Bandwidth

/**
 * 比特每秒 / Bit per second
 *
 * 带宽基本单位。 / Base unit for bandwidth.
 *
 * 定义：1 bit/s = 1 比特 / 秒 / Definition: 1 bit/s = 1 bit / second
*/
object BitPerSecond : DerivedPhysicalUnit(Bit / Second, affiliations = Bit.affiliations) {
    override val name = "bit per second"
    override val symbol = "bit/s"

    override val quantity = Bandwidth
}

/**
 * 千比特每秒 / Kilobit per second
 *
 * 定义：1 kbit/s = 10³ bit/s
 * Definition: 1 kbit/s = 10³ bit/s
*/
object KilobitPerSecond : DerivedPhysicalUnit(Kilobit / Second, affiliations = Kilobit.affiliations) {
    override val name = "kilobit per second"
    override val symbol = "kbit/s"

    override val quantity = Bandwidth
}

/**
 * 兆比特每秒 / Megabit per second
 *
 * 定义：1 Mbit/s = 10⁶ bit/s
 * Definition: 1 Mbit/s = 10⁶ bit/s
*/
object MegabitPerSecond : DerivedPhysicalUnit(Megabit / Second, affiliations = Megabit.affiliations) {
    override val name = "megabit per second"
    override val symbol = "mbit/s"

    override val quantity = Bandwidth
}

/**
 * 吉比特每秒 / Gigabit per second
 *
 * 定义：1 Gbit/s = 10⁹ bit/s
 * Definition: 1 Gbit/s = 10⁹ bit/s
*/
object GigabitPerSecond : DerivedPhysicalUnit(Gigabit / Second, affiliations = Gigabit.affiliations) {
    override val name = "gigabit per second"
    override val symbol = "gbit/s"

    override val quantity = Bandwidth
}

/**
 * 太比特每秒 / Terabit per second
 *
 * 定义：1 Tbit/s = 10¹² bit/s
 * Definition: 1 Tbit/s = 10¹² bit/s
*/
object TerabitPerSecond : DerivedPhysicalUnit(Terabit / Second, affiliations = Terabit.affiliations) {
    override val name = "terabit per second"
    override val symbol = "tbit/s"

    override val quantity = Bandwidth
}

/**
 * 拍比特每秒 / Petabit per second
 *
 * 定义：1 Pbit/s = 10¹⁵ bit/s
 * Definition: 1 Pbit/s = 10¹⁵ bit/s
*/
object PetabitPerSecond : DerivedPhysicalUnit(Petabit / Second, affiliations = Petabit.affiliations) {
    override val name = "petabit per second"
    override val symbol = "pbit/s"

    override val quantity = Bandwidth
}

/**
 * 艾比特每秒 / Exabit per second
 *
 * 定义：1 Ebit/s = 10¹⁸ bit/s
 * Definition: 1 Ebit/s = 10¹⁸ bit/s
*/
object ExabitPerSecond : DerivedPhysicalUnit(Exabit / Second, affiliations = Exabit.affiliations) {
    override val name = "exabit per second"
    override val symbol = "ebit/s"

    override val quantity = Bandwidth
}

/**
 * 字节每秒 / Byte per second
 *
 * 定义：1 B/s = 8 bit/s
 * Definition: 1 B/s = 8 bit/s
*/
object BytePerSecond : DerivedPhysicalUnit(Byte / Second, affiliations = Byte.affiliations) {
    override val name = "byte per second"
    override val symbol = "B/s"

    override val quantity = Bandwidth
}

/**
 * 千字节每秒 / Kilobyte per second
 *
 * 定义：1 KB/s = 10³ B/s = 8000 bit/s
 * Definition: 1 KB/s = 10³ B/s = 8000 bit/s
*/
object KilobytePerSecond : DerivedPhysicalUnit(Kilobyte / Second, affiliations = Kilobyte.affiliations) {
    override val name = "kilobyte per second"
    override val symbol = "KB/s"

    override val quantity = Bandwidth
}

/**
 * 兆字节每秒 / Megabyte per second
 *
 * 定义：1 MB/s = 10⁶ B/s
 * Definition: 1 MB/s = 10⁶ B/s
*/
object MegabytePerSecond : DerivedPhysicalUnit(Megabyte / Second, affiliations = Megabyte.affiliations) {
    override val name = "megabyte per second"
    override val symbol = "MB/s"

    override val quantity = Bandwidth
}
