package fuookami.ospf.kotlin.quantities

import kotlin.test.*
import org.junit.jupiter.api.Test
import fuookami.ospf.kotlin.math.Scale
import fuookami.ospf.kotlin.math.algebra.number.*
import fuookami.ospf.kotlin.quantities.unit.*
import fuookami.ospf.kotlin.quantities.quantity.*
import fuookami.ospf.kotlin.quantities.dimension.*

class UnitTagsTest {
    @Test
    fun customTagsDoNotChangeUnitEqualityOrHashCodes() {
        val affiliation = UnitAffiliation("local-system")
        val applicableDomain = UnitDomainTag("local-domain")
        val untagged = AnonymousPhysicalUnit(Meter.quantity, Meter.conversionRule)
        val tagged = untagged.copy(
            affiliations = setOf(affiliation),
            applicableDomains = setOf(applicableDomain)
        )

        assertTrue(UnitAffiliation("local-system") in tagged.affiliations)
        assertTrue(UnitDomainTag("local-domain") in tagged.applicableDomains)
        assertEquals(untagged, tagged)
        assertEquals(untagged.hashCode(), tagged.hashCode())

        val plainCount = QuantityUnit("count", "ct")
        val taggedCount = plainCount.copy(
            affiliations = setOf(affiliation),
            applicableDomains = setOf(applicableDomain)
        )
        assertEquals(plainCount, taggedCount)
        assertEquals(plainCount.hashCode(), taggedCount.hashCode())
        assertNotEquals(plainCount, taggedCount.copy(name = "other count"))
        assertNotEquals(plainCount, taggedCount.copy(symbol = "other"))
    }

    @Test
    fun affiliationsDistinguishConvertibilityAndBritishAndAmericanUnits() {
        val meters = assertNotNull(Foot.convertValue(FltX(1.0), Meter))
        assertTrue(kotlin.math.abs(meters.toDouble() - 0.3048) < 1e-12)
        assertTrue(UnitAffiliations.Imperial in Foot.affiliations)
        assertTrue(UnitAffiliations.USCustomary in Foot.affiliations)
        assertFalse(UnitAffiliations.SI in Foot.affiliations)
        assertTrue(UnitAffiliations.SI in Meter.affiliations)
        assertFalse(UnitAffiliations.MKS in Kelvin.affiliations)
        assertFalse(UnitAffiliations.MKS in Celsius.affiliations)

        for (unit in listOf(UKGallon, UKFluidOunce)) {
            assertTrue(UnitAffiliations.Imperial in unit.affiliations)
            assertFalse(UnitAffiliations.USCustomary in unit.affiliations)
            assertNotNull(unit.to(CubicMeter))
        }
        for (unit in listOf(USGallon, USFluidOunce)) {
            assertTrue(UnitAffiliations.USCustomary in unit.affiliations)
            assertFalse(UnitAffiliations.Imperial in unit.affiliations)
            assertNotNull(unit.to(CubicMeter))
        }
        val ukGallonInLiters = assertNotNull(UKGallon.convertValue(FltX(1.0), Liter))
        val usGallonInLiters = assertNotNull(USGallon.convertValue(FltX(1.0), Liter))
        assertTrue(kotlin.math.abs(ukGallonInLiters.toDouble() - 4.54609) < 1e-12)
        assertTrue(kotlin.math.abs(usGallonInLiters.toDouble() - 3.78541178) < 1e-12)
        assertNotEquals(ukGallonInLiters, usGallonInLiters)
    }

    @Test
    fun scalingPowersAndReciprocalsPreserveTagsExceptForZeroPower() {
        val unit = AnonymousPhysicalUnit(
            quantity = Meter.quantity,
            conversionRule = Meter.conversionRule,
            affiliations = setOf(UnitAffiliation("local-system")),
            applicableDomains = setOf(UnitDomainTag("local-domain"))
        )
        val transformed = listOf(
            unit * 2,
            unit / 2,
            unit * 2.0,
            unit / 2.0,
            unit * FltX(2.0),
            unit / FltX(2.0),
            unit * RtnX(2, 1),
            unit / RtnX(2, 1),
            unit * Scale(2),
            unit / Scale(2),
            unit.pow(2),
            unit.pow(-2),
            unit.reciprocal()
        )
        for (result in transformed) {
            assertEquals(unit.affiliations, result.affiliations)
            assertEquals(unit.applicableDomains, result.applicableDomains)
        }
        val zeroPower = unit.pow(0)
        assertSame(NoneUnit, zeroPower)
        assertTrue(zeroPower.affiliations.isEmpty())
        assertTrue(zeroPower.applicableDomains.isEmpty())
    }

    @Test
    fun multiplicationAndDivisionIntersectAffiliationsAndUnionDomains() {
        val common = UnitAffiliation("common-system")
        val left = AnonymousPhysicalUnit(
            quantity = Meter.quantity,
            conversionRule = Meter.conversionRule,
            affiliations = setOf(common, UnitAffiliation("left-system")),
            applicableDomains = setOf(UnitDomains.Surveying)
        )
        val right = AnonymousPhysicalUnit(
            quantity = Second.quantity,
            conversionRule = Second.conversionRule,
            affiliations = setOf(common, UnitAffiliation("right-system")),
            applicableDomains = setOf(UnitDomains.Aviation)
        )
        for (result in listOf(left * right, right * left, left / right, right / left)) {
            assertEquals(setOf(common), result.affiliations)
            assertEquals(setOf(UnitDomains.Surveying, UnitDomains.Aviation), result.applicableDomains)
        }
        val untagged = AnonymousPhysicalUnit(Second.quantity, Second.conversionRule)
        for (result in listOf(left * untagged, left / untagged)) {
            assertTrue(result.affiliations.isEmpty())
            assertEquals(left.applicableDomains, result.applicableDomains)
        }
    }

    @Test
    fun onlyNoneUnitIsNeutralAndDimensionlessTagsComposeSymmetrically() {
        val common = UnitAffiliation("common-system")
        val first = QuantityUnit(
            name = "first",
            affiliations = setOf(common, UnitAffiliation("first-system")),
            applicableDomains = setOf(UnitDomains.Commerce)
        )
        val second = QuantityUnit(
            name = "second",
            affiliations = setOf(common, UnitAffiliation("second-system")),
            applicableDomains = setOf(UnitDomains.Manufacturing)
        )
        for (result in listOf(NoneUnit * first, first * NoneUnit, NoneUnit / first, first / NoneUnit)) {
            assertEquals(first.affiliations, result.affiliations)
            assertEquals(first.applicableDomains, result.applicableDomains)
        }
        for (result in listOf(first * second, second * first, first / second, second / first)) {
            assertEquals(setOf(common), result.affiliations)
            assertEquals(setOf(UnitDomains.Commerce, UnitDomains.Manufacturing), result.applicableDomains)
        }
    }

    @Test
    fun derivedUnitsInheritTagsUnlessExplicitlyOverridden() {
        val base = AnonymousPhysicalUnit(
            quantity = Meter.quantity,
            conversionRule = Meter.conversionRule,
            affiliations = setOf(UnitAffiliation("local-system")),
            applicableDomains = setOf(UnitDomainTag("local-domain"))
        )
        val inherited: PhysicalUnit = object : DerivedPhysicalUnit(base * 2) {
            override val name = "inherited"
            override val symbol = "i"
        }
        val overridden = object : DerivedPhysicalUnit(
            unit = base * 2,
            affiliations = setOf(UnitAffiliations.Imperial),
            applicableDomains = setOf(UnitDomains.Navigation)
        ) {
            override val name = "overridden"
            override val symbol = "o"
        }
        assertEquals(base.affiliations, inherited.affiliations)
        assertEquals(base.applicableDomains, inherited.applicableDomains)
        assertEquals(setOf(UnitAffiliations.Imperial), overridden.affiliations)
        assertEquals(setOf(UnitDomains.Navigation), overridden.applicableDomains)
        assertEquals(inherited, overridden)
        assertEquals(inherited.hashCode(), overridden.hashCode())
    }

    @Test
    fun temperatureDifferencesPreserveSourceTagsForBothNumericTypes() {
        val source = AnonymousPhysicalUnit(
            quantity = Celsius.quantity,
            conversionRule = Celsius.conversionRule,
            affiliations = setOf(UnitAffiliation("local-temperature-system")),
            applicableDomains = setOf(UnitDomainTag("local-temperature-domain"))
        )
        val difference64 = assertNotNull((Flt64(30.0) * source) - (Flt64(10.0) * source))
        val differenceX = assertNotNull((FltX(30.0) * source) - (FltX(10.0) * source))

        assertEquals(Flt64(20.0), difference64.value)
        assertTrue(kotlin.math.abs(differenceX.value.toDouble() - 20.0) < 1e-12)
        for (unit in listOf(difference64.unit, differenceX.unit)) {
            assertFalse(unit.isAffine)
            assertEquals(source.affiliations, unit.affiliations)
            assertEquals(source.applicableDomains, unit.applicableDomains)
        }
    }

    @Test
    fun unitSystemsDeriveTagsFromTheirBaseUnits() {
        val common = UnitAffiliation("local-system")
        val length = AnonymousPhysicalUnit(
            quantity = Meter.quantity,
            conversionRule = Meter.conversionRule,
            affiliations = setOf(common, UnitAffiliation("length-system")),
            applicableDomains = setOf(UnitDomains.Surveying)
        )
        val time = AnonymousPhysicalUnit(
            quantity = Second.quantity,
            conversionRule = Second.conversionRule,
            affiliations = setOf(common, UnitAffiliation("time-system")),
            applicableDomains = setOf(UnitDomains.Aviation)
        )
        val system = UnitSystemBuilder("local")
            .withBaseUnit(StandardFundamentalQuantityDimension.Length, length)
            .withBaseUnit(StandardFundamentalQuantityDimension.Time, time)
            .build()
        val velocity = assertNotNull(system.unitForDimension(Velocity))
        val area = assertNotNull(system.unitForDimension(Area))

        assertEquals(setOf(common), velocity.affiliations)
        assertEquals(setOf(UnitDomains.Surveying, UnitDomains.Aviation), velocity.applicableDomains)
        assertEquals(length.affiliations, area.affiliations)
        assertEquals(length.applicableDomains, area.applicableDomains)
        assertSame(velocity, system.unitForDimension(Velocity))
        assertSame(length, system.unitForDimension(Length))

        val restricted = UnitSystemBuilder("restricted", system)
            .withDerivedUnitAffiliations(emptySet())
            .build()
        val restrictedVelocity = assertNotNull(restricted.unitForDimension(Velocity))
        assertTrue(restrictedVelocity.affiliations.isEmpty())
        assertEquals(velocity.applicableDomains, restrictedVelocity.applicableDomains)
        val inheritedRestriction = UnitSystemBuilder("inherited", restricted).build()
        assertTrue(assertNotNull(inheritedRestriction.unitForDimension(Area)).affiliations.isEmpty())

        val cgsForce = assertNotNull(CGS.unitForDimension(Force))
        assertTrue(UnitAffiliations.CGS in cgsForce.affiliations)
        assertFalse(UnitAffiliations.SI in cgsForce.affiliations)
        assertTrue(UnitAffiliations.CGS in Dyne.affiliations)
        assertFalse(UnitAffiliations.SI in Dyne.affiliations)
        assertFalse(UnitAffiliations.SI in Bit.affiliations)
        assertFalse(UnitAffiliations.SI in BitPerSecond.affiliations)
        assertTrue(UnitAffiliations.IEC in BitPerSecond.affiliations)
    }
}
