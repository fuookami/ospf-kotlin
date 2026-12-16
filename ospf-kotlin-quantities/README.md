# ospf-kotlin-quantities

:us: English | :cn: [简体中文](README_ch.md)

A comprehensive physical quantities and units library for OSPF Kotlin. Provides strongly-typed physical quantities, unit conversions, and dimensional analysis with a focus on type safety, correctness, and ease of use.

## Overview

`ospf-kotlin-quantities` is designed to provide a robust foundation for scientific computing, engineering applications, and any domain requiring physical quantity calculations. Key design principles include:

- **Type Safety**: Strong typing with dimensional analysis prevents invalid operations
- **Correctness**: Accurate unit conversions based on authoritative sources (NIST, BIPM)
- **Extensibility**: Easy to add new units and quantities
- **Performance**: Optimized for both compile-time and runtime efficiency


## Scope

This module covers:

1. Physical dimensions, fundamental and derived quantities.
2. Unit systems (SI, MKS, CGS) and 300+ predefined units.
3. Unit conversion with dimensional safety.
4. Quantity arithmetic and generic value types.
5. Quantity-aware symbolic helpers and geometry.
6. Duration interoperability.

Explicit non-goals:

1. Optimization solver modeling or framework orchestration.
2. Domain-specific business units unless they become general reusable units.
3. Serialization protocol ownership beyond quantity/unit data boundaries.
## Module Structure

| Package | Description | Key Types |
|---------|-------------|-----------|
| `dimension` | Physical dimensions and quantities | `FundamentalQuantity`, `DerivedQuantity`, `Dimensions`, `QuantityDomain` |
| `quantity` | Quantity types and operations | `Quantity<V>`, `DurationExtensions`, `MinMax`, `ValueRange` |
| `math/symbol` | Quantity-aware symbol helpers | `SymbolQuantity`, `DimensionedSymbol`, `SymbolDimensionRegistry`, `SymbolQuantityOps` |
| `math/geometry` | Geometry primitives with quantity support | `Axis2`, `Axis3`, `Box2`, `Box3`, `Cuboid3`, `Cylinder3`, `Placement3`, `Shape3` |
| `unit` | Physical units definitions | `PhysicalUnit`, `UnitSystem`, 300+ predefined units |

## Architecture Design

### Dimension Hierarchy

```
FundamentalQuantity (SI base quantities + supplementary)
├── Length, Mass, Time, Current
├── Temperature, SubstanceAmount, LuminousIntensity
├── PlaneAngle, SolidAngle
└── Information

DerivedQuantity (derived from fundamentals)
├── Area, Volume, Velocity, Acceleration
├── Force, Energy, Power, Pressure
├── Frequency, Momentum, Torque
├── Voltage, Resistance, ElectricCharge, Capacitance
├── Bandwidth, FlowRate, MassDensity, SurfaceDensity
└── Many more (50+ predefined in Dimensions.kt)...
```

### Unit System

```
PhysicalUnit (abstract class)
├── Base units (Meter, Kilogram, Second, ...)
├── Derived units (Newton, Joule, Watt, ...)
├── SI prefixed units (Kilometer, Megahertz, ...)
└── Non-SI units (Foot, Pound, Horsepower, ...)

UnitSystem (interface)
├── SI  - International System of Units (7 base + 3 supplementary)
├── MKS - Meter-Kilogram-Second (mechanical subset)
└── CGS - Centimeter-Gram-Second (mechanical subset)
```

### Unit Affiliation and Domain Tags

Each `PhysicalUnit` exposes two independent tag sets:

- `affiliations: Set<UnitAffiliation>` records unit families such as `Metric`, `SI`, `MKS`, `CGS`, `Imperial`, and `USCustomary`.
- `applicableDomains: Set<UnitDomainTag>` records common fields of use such as navigation, astronomy, jewelry, and computing.

Tags are descriptive and do not affect conversion or equality. Both tag types accept custom identifiers, and a unit can carry multiple values. An empty set means no affiliation or domain has been recorded, rather than proving that none exists. Scaling, nonzero powers and reciprocals preserve tags; multiplication and division intersect affiliations and union applicable domains. Only `NoneUnit` acts as a neutral element for affiliations, and a zero power returns `NoneUnit`. Named derived units may override inherited tags. `UnitSystem.deriveUnit` combines the participating base units' tags without inferring membership from the system name.

`SICompatible` covers non-SI units accepted for use with SI and their combinations. It does not mean an SI unit. Likewise, a decimal prefix or the ability to convert to SI does not establish SI membership; information units use `IEC` even though this library also selects bit as its standard information unit. Custom identifiers compare by their exact, case-sensitive `id`; namespace local values (for example, `my-org:laboratory`) to avoid collisions.

Systems can limit inherited affiliations using `derivedUnitAffiliations` or `UnitSystemBuilder.withDerivedUnitAffiliations`. The limit intersects with the shared base-unit affiliations; `null` applies no extra restriction and an empty set clears the derived affiliations. Predefined systems set this limit explicitly, so CGS force does not acquire an SI label merely because centimeter and gram also have SI prefixes. Explicitly supplied base and derived units retain their own tags.

Built-in affiliations cover `Metric`, `SI`, `IEC`, `MKS`, `MKSA`, `CGS`, `MTS`, `FPS`, `TechnicalMetric`, `GravitationalMetric`, `Imperial` (British), `USCustomary`, `USSurvey`, `Avoirdupois`, `Troy`, `SICompatible`, `Natural`, `Atomic`, `Planck`, `Stoney`, `Hartree`, `Rydberg`, `Gaussian`, `CGSElectrostatic`, `CGSElectromagnetic`, `HeavisideLorentz`, and `Traditional`. Built-in domains cover nautical and maritime use, navigation, aviation, surveying, geodesy, cartography, astronomy, astrophysics, spaceflight, jewelry, cooking, food, nutrition, agriculture, commerce, information technology, telecommunications, computing, electrical, mechanical and civil engineering, construction, manufacturing, mining, transportation, automotive, chemistry, medicine, pharmacology, meteorology, hydrology, geophysics, physics, laboratory work, optics, photometry, acoustics, energy, thermodynamics, textile, printing, sports, photography, and historical use.

```kotlin
val isMetric = UnitAffiliations.Metric in Meter.affiliations
val isNautical = UnitDomains.Nautical in Knot.applicableDomains
val customAffiliation = UnitAffiliation("my-org:laboratory-standard")
val customDomain = UnitDomainTag("my-org:quality-control")
```

### Temperature Differences

`PhysicalUnit.isPoint` identifies measurement points separately from `isAffine`; it defaults to `isAffine`. `Celsius` and `Fahrenheit` are affine points. `Kelvin` and `Rankine` have linear conversion rules, but explicitly remain absolute temperature points. Use `DeltaKelvin`, `DeltaCelsius`, `DeltaFahrenheit` and `DeltaRankine` for intervals. These are separate, non-point linear units with symbols `delta(K)`, `delta(°C)`, `delta(°F)` and `delta(°R)`.

`PhysicalUnit.linearDifferenceUnit()` removes an affine offset or drops a linear point role, while preserving the scale, quantity, value domain and both tag sets. It returns an already-linear difference unit unchanged. Each point converts only to another point, and each difference only to another difference. This role check also applies to comparisons. `toStandardUnit(SI)` maps temperature points to `Kelvin` and differences to `DeltaKelvin`. `pow(1)` returns the original unit and preserves its role; `pow(0)` returns `NoneUnit`.

For `Flt64`, `FltX`, `Int64`, `UInt64` and `IntX`, quantity addition and subtraction follow these rules:

| Operation | Result |
| --- | --- |
| point − point | difference in the left operand's scale |
| point ± difference, difference + point | point in the point operand's unit |
| difference ± difference | difference |
| point + point, difference − point | failed (`null` or `Failed`) |

Integer conversion and arithmetic use exact rational scales and offsets, without a floating-point round trip. The conversion or arithmetic succeeds only when the result is an exactly representable integer; fractional results and `Int64`/`UInt64` overflow fail. Scale exponents outside `[-64, 64]` or factors that cannot be represented exactly also fail. The Celsius and Fahrenheit offsets are represented exactly as `5463/20` and `45967/180`, so `0 °C → 32 °F` and `100 °C → 212 °F` succeed. `100 cm eq 1 m` now compares equal. Integer ordering compares exact standard-unit values directly, without requiring an intermediate integer conversion.

```kotlin
val thirty = Flt64(30.0) * Celsius
val ten = Flt64(10.0) * Celsius
val difference = (thirty - ten)!!        // 20 delta(°C)

val hundred = Flt64(100.0) * Celsius
val freezing = Flt64(32.0) * Fahrenheit
val same = (hundred - freezing)!!         // 100 delta(°C)

val kelvinPoint = Flt64(300.0) * Kelvin
val kelvinDifference = Flt64(20.0) * DeltaKelvin
val standardDifference = kelvinDifference.toStandardUnit(UnitSystem.SI) // 20 delta(K)
// kelvinPoint.to(DeltaKelvin) returns null: a point is not an interval.
```

Quantity multiplication, division, scalar scaling and negation retain their existing signatures and affine-unit restrictions. They are not all point-role-aware; in particular, linear Kelvin/Rankine point quantities still pass the unit-level affine check. Use these operations only with differences where point semantics matter.

### Unit Conventions Shared with the C# Port

Both ports use one horsepower and one Mach convention:

| Unit | Value | Symbol |
| --- | --- | --- |
| `Horsepower` | mechanical, 745.69987158 W | `hp` |
| `MetricHorsepower` | 735.49875 W | `PS` |
| `UKHorsepower` | alias of the mechanical `Horsepower` | `hp` |
| `Mach` | 340.3 m/s | `Ma` |

Kotlin's previous `Horsepower` value of 735 W is now 745.69987158 W; use `MetricHorsepower` for metric horsepower. The previous `UKHorsepower` value of 550 W is corrected to 550 ft·lbf/s = 745.69987158 W. `UKHorsepower` remains an object with the same definition, name, symbol and tags as `Horsepower`. Callers relying on the previous numbers or symbols must account for these changes.

Temperatures use the `°C`, `°F` and `°R` symbols in both ports.

## Public API

| API | Responsibility | Stability |
| --- | --- | --- |
| `Quantity<V>` | Typed physical quantity with unit and generic value. | stable |
| `PhysicalUnit` / `UnitSystem` | Unit definitions and unit systems. | stable |
| `UnitAffiliation` / `UnitDomainTag` | Extensible descriptive tags on physical units. | stable |
| `FundamentalQuantity` / `DerivedQuantity` | Physical dimension definitions. | stable |
| `Dimensions` / `QuantityDomain` | Dimension registry and quantity domain. | stable |
| `SymbolQuantity` / `SymbolDimensionRegistry` | Quantity-aware symbolic helpers. | stable |
| `duration extensions` | Kotlin Duration interoperability. | stable |
## Core Features

### Quantity Creation and Operations

```kotlin
import fuookami.ospf.kotlin.quantities.quantity.*
import fuookami.ospf.kotlin.quantities.unit.*
import fuookami.ospf.kotlin.math.algebra.number.*

// Create quantities with units
val length = Flt64(5.0) * Meter
val time = Flt64(2.0) * Second
val velocity = length / time  // 2.5 m/s

// Unit conversion
val distanceInFeet = length.to(Foot)  // Converts to feet
val timeInMinutes = time.to(Minute)   // Converts to minutes

// Arithmetic operations
val totalLength = length + Flt64(3.0) * Meter  // 8.0 m
val doubledLength = length * Flt64(2.0)        // 10.0 m
```

### Dimensional Safety

```kotlin
// Compile-time and runtime dimensional checking
val mass = Flt64(10.0) * Kilogram
val length = Flt64(5.0) * Meter

// This compiles and works (Force = Mass × Acceleration)
val acceleration = Flt64(9.81) * MeterPerSecondSquared
val force = mass * acceleration  // 98.1 N

// This would fail at runtime (dimension mismatch)
// val invalid = mass + length  // Cannot add mass to length
```

### Unit Conversion

```kotlin
// Length conversions
val meters = Flt64(1000.0) * Meter
val kilometers = meters.to(Kilometer)  // 1.0 km
val feet = meters.to(Foot)             // 3280.84 ft
val inches = meters.to(Inch)           // 39370.1 in

// Pressure conversions
val pascals = Flt64(101325.0) * Pascal
val atmospheres = pascals.to(Atmosphere)  // 1.0 atm
val bars = pascals.to(Bar)               // 1.01325 bar

// Integer quantity conversion succeeds when the exact result is an integer
val intMeters = Int64(1000) * Meter
val intKilometers = intMeters.to(Kilometer)  // 1 km (Ok)
val intFeet = intMeters.to(Foot)             // null (non-integer result)
val centimeters = Int64(100) * Centimeter
val oneMeter = centimeters.to(Meter)          // 1 m (Ok)
```

### Duration Interoperability

```kotlin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// Convert between Quantity and kotlin.time.Duration
val time = Flt64(5.0) * Second
val result = time.toDuration()
when (result) {
    is Ok -> {
        val duration: Duration = result.value  // 5 seconds
        val quantity = duration.toQuantity<Flt64>(Minute)
        // 0.0833... minutes
    }
    is Failed -> { /* handle error */ }
    is Fatal -> { /* handle fatal error */ }
}

// Convenience methods
val duration = 90.seconds
val hours = duration.toQuantityHoursFlt64()     // Ok(0.025 h)
val bestFit = duration.toQuantityBestFit<Flt64>()  // Auto-selects best unit
```

### Symbol Quantity Support

```kotlin
import fuookami.ospf.kotlin.math.symbol.*
import fuookami.ospf.kotlin.math.symbol.polynomial.*

// Quantities with symbolic values
val x = Symbol("x")
val quantity: Quantity<LinearPolynomial<Flt64>> =
    (LinearMonomial(Flt64(2.0), x) + Flt64(3.0)) * Meter

// Evaluate at specific value
val result = quantity.evaluate(mapOf(x to Flt64(5.0)))
// (2*5 + 3) m = 13 m
```

### Supported Quantities and Units

#### Base Quantities (10)
| Quantity | SI Unit | Common Units |
|----------|---------|--------------|
| Length | Meter (m) | Kilometer, Foot, Inch, Mile, NauticalMile, AU, LightYear, Parsec |
| Mass | Kilogram (kg) | Gram, Ton, Pound, Ounce |
| Time | Second (s) | Minute, Hour, Day, Year, Millisecond, Nanosecond |
| Electric Current | Ampere (A) | Milliampere, Kiloampere |
| Temperature | Kelvin (K) | Celsius, Fahrenheit |
| Amount of Substance | Mole (mol) | Millimole, Kilomole |
| Luminous Intensity | Candela (cd) | Millicandela |
| Plane Angle | Radian (rad) | Degree, ArcMinute, ArcSecond |
| Solid Angle | Steradian (sr) | - |
| Information | Bit (bit) | Byte, Kilobit, Megabit, Gigabit |

#### Derived Quantities (50+)
| Quantity | SI Unit | Examples |
|----------|---------|----------|
| Area | m² | Hectare, Acre, SquareFoot |
| Volume | m³ | Liter, Gallon, CubicYard |
| Velocity | m/s | Km/h, Mph, Knot |
| Acceleration | m/s² | Gravity, Ft/s² |
| Force | Newton (N) | Dyne, PoundForce |
| Energy | Joule (J) | Calorie, BTU, ElectronVolt |
| Power | Watt (W) | Horsepower, Megawatt |
| Pressure | Pascal (Pa) | Bar, Atmosphere, PSI |
| Frequency | Hertz (Hz) | Kilohertz, Megahertz |
| Momentum | N·s | kg·m/s |
| Torque | N·m | ft·lbf |
| Angular Velocity | rad/s | deg/s |
| Angular Acceleration | rad/s² | deg/s² |
| Catalytic Activity | Katal (kat) | Enzyme Unit |
| Voltage | Volt (V) | Millivolt, Kilovolt |
| Resistance | Ohm | Milliohm, Kiloohm |
| Electric Charge | Coulomb (C) | Ampere-hour |
| Capacitance | Farad (F) | Microfarad, Picofarad |
| Bandwidth | bit/s | Kbit/s, Mbit/s, Gbit/s |
| Flow Rate | m³/s | Liter/s, Gallon/min |
| Mass Density | kg/m³ | g/cm³ |
| Surface Density | kg/m² | - |
| Stress | Pascal (Pa) | Megapascal, Gigapascal |
| Wavenumber | m⁻¹ | cm⁻¹ |

### Error Handling

All conversion operations return `Ret<T>` for safe error handling:

```kotlin
import fuookami.ospf.kotlin.utils.functional.*

val result = quantity.toDuration()
when (result) {
    is Ok -> {
        val duration = result.value
        // Use duration
    }
    is Failed -> {
        println("Error: ${result.code} - ${result.message}")
    }
    is Fatal -> {
        println("Fatal error")
        result.errors.forEach { println(it.message) }
    }
}
```

## Performance Optimizations

| Feature | Optimization | Notes |
|---------|-------------|-------|
| Unit conversion | Cached conversion factors | Reduces repeated calculations |
| Dimension analysis | Lazy evaluation | Only computed when needed |
| Integer conversion | Exact rational conversion | Fractional or out-of-range results return null |
| Unit system | ConcurrentHashMap | Thread-safe singleton |

## Testing

```powershell
# Run all tests
mvn -pl ospf-kotlin-quantities test

# Run specific test classes
mvn -pl ospf-kotlin-quantities -Dtest=DurationExtensionsTest test

# Run with verbose output
mvn -pl ospf-kotlin-quantities test -Dsurefire.useFile=false
```

Test coverage includes:
- Unit constant correctness (NIST/BIPM values)
- Dimension analysis
- Unit conversion accuracy
- Integer type handling
- Duration interoperability
- Symbol quantity operations
- Thread safety

## Dependencies

| Module | Purpose |
|--------|---------|
| `ospf-kotlin-math` | Mathematical types (Flt64, Int64, Symbol, etc.) |
| `ospf-kotlin-utils` | Error handling (Ret, Error), Functional types |

## Unit Constants Sources

All unit conversion constants are derived from authoritative sources:
- **SI Units**: BIPM (Bureau International des Poids et Mesures)
- **Non-SI Units**: NIST Special Publication 811
- **Astronomical Units**: IAU (International Astronomical Union)

See individual unit files for specific source citations.

## Related Modules

- [ospf-kotlin-math](../ospf-kotlin-math) - Mathematical algebra and symbol system
- [ospf-kotlin-utils](../ospf-kotlin-utils) - Utility functions and error handling

## License

This module is part of the OSPF Kotlin project and is licensed under the Apache License 2.0.
