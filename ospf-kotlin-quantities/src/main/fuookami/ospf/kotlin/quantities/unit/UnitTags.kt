/**
 * 单位归属和适用领域标签 / Unit affiliation and applicable-domain tags
 *
 * 标签使用开放标识符，调用方可添加本地标签，不受内置词表限制。
 * Tags use open identifiers, so callers can add local values beyond the built-in vocabulary.
 */
package fuookami.ospf.kotlin.quantities.unit

/**
 * 单位归属标识 / Unit affiliation identifier
 *
 * 归属表示单位所属或常用于的单位体系，不代表与其他体系的换算能力。
 * Affiliation describes the systems a unit belongs to or is used in, not its convertibility.
 *
 * @property id 稳定标识符 / Stable identifier
 */
data class UnitAffiliation(
    val id: String
)

/**
 * 内置单位归属 / Built-in unit affiliations
 *
 * [Imperial] 表示英国英制；美国习惯单位单独使用 [USCustomary]。
 * [Imperial] denotes the British Imperial system; use [USCustomary] for US customary units.
 */
object UnitAffiliations {
    val Metric = UnitAffiliation("metric")
    val SI = UnitAffiliation("si")
    val IEC = UnitAffiliation("iec")
    val MKS = UnitAffiliation("mks")
    val MKSA = UnitAffiliation("mksa")
    val CGS = UnitAffiliation("cgs")
    val MTS = UnitAffiliation("mts")
    val FPS = UnitAffiliation("fps")
    val TechnicalMetric = UnitAffiliation("technical-metric")
    val GravitationalMetric = UnitAffiliation("gravitational-metric")
    val Imperial = UnitAffiliation("imperial")
    val USCustomary = UnitAffiliation("us-customary")
    val USSurvey = UnitAffiliation("us-survey")
    val Avoirdupois = UnitAffiliation("avoirdupois")
    val Troy = UnitAffiliation("troy")
    /** 与 SI 并用的非 SI 单位及其组合 / Non-SI units accepted for use with SI and their combinations */
    val SICompatible = UnitAffiliation("si-compatible")
    val Natural = UnitAffiliation("natural")
    val Atomic = UnitAffiliation("atomic")
    val Planck = UnitAffiliation("planck")
    val Stoney = UnitAffiliation("stoney")
    val Hartree = UnitAffiliation("hartree")
    val Rydberg = UnitAffiliation("rydberg")
    val Gaussian = UnitAffiliation("gaussian")
    val CGSElectrostatic = UnitAffiliation("cgs-electrostatic")
    val CGSElectromagnetic = UnitAffiliation("cgs-electromagnetic")
    val HeavisideLorentz = UnitAffiliation("heaviside-lorentz")
    val Traditional = UnitAffiliation("traditional")
}

/**
 * 单位适用领域标识 / Unit applicable-domain identifier
 *
 * 适用领域描述单位的常见用途，不限制其物理量纲或换算。
 * Applicable domains describe common use, without restricting dimension or conversion.
 *
 * @property id 稳定标识符 / Stable identifier
 */
data class UnitDomainTag(
    val id: String
)

/** 内置适用领域 / Built-in applicable domains */
object UnitDomains {
    val Nautical = UnitDomainTag("nautical")
    val Maritime = UnitDomainTag("maritime")
    val Navigation = UnitDomainTag("navigation")
    val Aviation = UnitDomainTag("aviation")
    val Surveying = UnitDomainTag("surveying")
    val Geodesy = UnitDomainTag("geodesy")
    val Cartography = UnitDomainTag("cartography")
    val Astronomy = UnitDomainTag("astronomy")
    val Astrophysics = UnitDomainTag("astrophysics")
    val Spaceflight = UnitDomainTag("spaceflight")
    val Jewelry = UnitDomainTag("jewelry")
    val Cooking = UnitDomainTag("cooking")
    val FoodIndustry = UnitDomainTag("food-industry")
    val Nutrition = UnitDomainTag("nutrition")
    val Agriculture = UnitDomainTag("agriculture")
    val Commerce = UnitDomainTag("commerce")
    val InformationTechnology = UnitDomainTag("information-technology")
    val Telecommunications = UnitDomainTag("telecommunications")
    val ElectricalEngineering = UnitDomainTag("electrical-engineering")
    val MechanicalEngineering = UnitDomainTag("mechanical-engineering")
    val CivilEngineering = UnitDomainTag("civil-engineering")
    val Construction = UnitDomainTag("construction")
    val Manufacturing = UnitDomainTag("manufacturing")
    val Mining = UnitDomainTag("mining")
    val Transportation = UnitDomainTag("transportation")
    val Automotive = UnitDomainTag("automotive")
    val Chemistry = UnitDomainTag("chemistry")
    val Medicine = UnitDomainTag("medicine")
    val Pharmacology = UnitDomainTag("pharmacology")
    val Meteorology = UnitDomainTag("meteorology")
    val Hydrology = UnitDomainTag("hydrology")
    val Geophysics = UnitDomainTag("geophysics")
    val Physics = UnitDomainTag("physics")
    val Laboratory = UnitDomainTag("laboratory")
    val Optics = UnitDomainTag("optics")
    val Photometry = UnitDomainTag("photometry")
    val Acoustics = UnitDomainTag("acoustics")
    val Energy = UnitDomainTag("energy")
    val Thermodynamics = UnitDomainTag("thermodynamics")
    val Textile = UnitDomainTag("textile")
    val Printing = UnitDomainTag("printing")
    val Sports = UnitDomainTag("sports")
    val Photography = UnitDomainTag("photography")
    val Computing = UnitDomainTag("computing")
    val Historical = UnitDomainTag("historical")
}
